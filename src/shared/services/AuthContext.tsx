import React, { createContext, useContext, useState, useEffect } from 'react';
import { onAuthStateChanged, User } from 'firebase/auth';
import { doc, getDoc, onSnapshot, setDoc, collection, query, where, getDocs } from 'firebase/firestore';
import { auth, db } from '../firebase/config';
import { authService } from './authService';
import { TUserRole, IUser, TAuthStatus } from '../types';
import { getDashboardRoute } from '../utils/navigation';
import { normalizeAccountStatus, resolveAuthenticatedUser } from './roleResolver';

export interface IAuthContextType {
  user: IUser | null;
  role: TUserRole | null;
  tenantId: string | null;
  isLoading: boolean;
  authStatus: TAuthStatus;
  profileError: string | null;
  logout: () => Promise<void>;
  firebaseUser: User | null;
  ensureGuestAuth: () => Promise<User | null>;
  guestAuthError?: string | null;
}

const formatGuestAuthError = (err: unknown): string => {
  const code = String((err as { code?: string })?.code || '');
  const msg = String((err as { message?: string })?.message || '');
  if (
    code === 'auth/admin-restricted-operation' ||
    code === 'auth/operation-not-allowed' ||
    msg.includes('ADMIN_ONLY_OPERATION')
  ) {
    return 'Guest checkout is disabled in Firebase Auth. Please enable Anonymous Sign-In or sign in as a customer.';
  }
  if (code === 'auth/network-request-failed') {
    return 'Network error initializing your dining session. Please check your connection and try again.';
  }
  return 'Unable to initialize a verified dining session. Please refresh and try again.';
};

const AuthContext = createContext<IAuthContextType | undefined>(undefined);

// Module-level concurrency and StrictMode singleton lock
let guestAuthPromise: Promise<User | null> | null = null;
let lastGuestAuthError: string | null = null;

export const getLastGuestAuthError = (): string | null => lastGuestAuthError;

export const AuthProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [firebaseUser, setFirebaseUser] = useState<User | null>(null);
  const [user, setUser] = useState<IUser | null>(null);
  const [role, setRole] = useState<TUserRole | null>(null);
  const [tenantId, setTenantId] = useState<string | null>(null);
  const [profileError, setProfileError] = useState<string | null>(null);
  const [guestAuthError, setGuestAuthError] = useState<string | null>(null);
  const [isLoading, setIsLoading] = useState<boolean>(true);
  const [authStatus, setAuthStatus] = useState<TAuthStatus>('AUTH_LOADING');

  useEffect(() => {
    let unsubscribeUserDoc: (() => void) | null = null;

    // Subscribe to Firebase Auth state updates
    const unsubscribeAuth = onAuthStateChanged(auth, async (fUser) => {
      setFirebaseUser(fUser);

      if (unsubscribeUserDoc) {
        unsubscribeUserDoc();
        unsubscribeUserDoc = null;
      }

      if (fUser) {
        setIsLoading(true);
        setAuthStatus('PROFILE_LOADING');
        setProfileError(null);

        // Firebase Anonymous Guest Authentication: instantly authorize without querying user docs
        if (fUser.isAnonymous) {
          const guestUser: IUser = {
            uid: fUser.uid,
            email: '',
            displayName: 'Guest Diner',
            tenantId: '',
            role: 'customer',
            status: 'active',
            phoneNumber: '',
            isAnonymous: true,
            createdAt: fUser.metadata.creationTime || new Date().toISOString()
          };
          console.log('[AUTH Context] Anonymous guest diner authorized:', { uid: guestUser.uid });
          setUser(guestUser);
          setRole('customer');
          setTenantId('');
          setProfileError(null);
          setIsLoading(false);
          setAuthStatus('AUTHORIZED');
          return;
        }

        try {
          const userDocRef = doc(db, 'users', fUser.uid);
          const custDocRef = doc(db, 'customers', fUser.uid);

          // Precedence check: If an authoritative staff or owner profile exists in users/{uid},
          // it MUST take precedence over customer auto-detection (even if fUser.phoneNumber is present).
          let isStaffOrOwner = false;
          try {
            const userSnap = await getDoc(userDocRef);
            if (userSnap.exists()) {
              const uData = userSnap.data();
              if (uData.role && uData.role !== 'customer') {
                isStaffOrOwner = true;
              }
            }
          } catch (_err) {}

          let isCustomerProfile = false;
          if (!isStaffOrOwner) {
            if (fUser.phoneNumber) {
              isCustomerProfile = true;
            } else {
              try {
                const custSnap = await getDoc(custDocRef);
                if (custSnap.exists()) {
                  isCustomerProfile = true;
                }
              } catch (_err) {}
            }
          }

          const profileDocRef = isCustomerProfile ? custDocRef : userDocRef;

          // Real-time listener for user or customer profile updates
          unsubscribeUserDoc = onSnapshot(
            profileDocRef,
            async (userDoc) => {
              try {
                if (userDoc.exists() && (userDoc.data().role || isCustomerProfile)) {
                  const data = userDoc.data();
                  const roleCandidate = data.role || (isCustomerProfile ? 'customer' : null);
                  const resolvedRole = (roleCandidate === 'super-admin' ? 'super_admin' : roleCandidate) as TUserRole;
                  const resolvedUser: IUser = {
                    uid: fUser.uid,
                    email: (fUser.email || data.email || '').toLowerCase(),
                    displayName: data.fullName || data.displayName || fUser.displayName || (resolvedRole === 'customer' ? 'Customer' : 'User'),
                    tenantId: data.tenantId || data.restaurantId || '',
                    branchId: data.branchId || data.assignedBranchId || '',
                    ...(data.assignedBranchId ? { assignedBranchId: data.assignedBranchId } : {}),
                    ...(Array.isArray(data.assignedBranchIds) ? { assignedBranchIds: data.assignedBranchIds } : {}),
                    ...(Array.isArray(data.assignedBranches) ? { assignedBranches: data.assignedBranches } : {}),
                    ...(typeof data.isMultiBranch === 'boolean' ? { isMultiBranch: data.isMultiBranch } : {}),
                    ...(data.department ? { department: data.department } : {}),
                    ...(data.restaurantName ? { restaurantName: data.restaurantName } : {}),
                    role: resolvedRole,
                    status: normalizeAccountStatus(data.status),
                    phoneNumber: data.phoneNumber || data.phone || '',
                    createdAt: data.createdAt || fUser.metadata.creationTime || new Date().toISOString()
                  };

                  console.log('[AUTH Context] Profile loaded via snapshot (' + (isCustomerProfile ? 'customers' : 'users') + '):', {
                    uid: resolvedUser.uid,
                    role: resolvedUser.role,
                    tenantId: resolvedUser.tenantId
                  });

                  setUser(resolvedUser);
                  setRole(resolvedUser.role);
                  setTenantId(resolvedUser.tenantId);
                  setProfileError(null);
                  setIsLoading(false);
                  setAuthStatus('AUTHORIZED');
                } else {
                  // Document missing or role missing — call authoritative roleResolver
                  const profile = await resolveAuthenticatedUser(fUser);
                  if (profile && profile.role) {
                    const resolvedRole = (profile.role === 'super-admin' ? 'super_admin' : profile.role) as TUserRole;
                    const resolvedUser: IUser = {
                      uid: profile.uid,
                      email: profile.email,
                      displayName: profile.displayName,
                      tenantId: profile.tenantId,
                      branchId: profile.branchId || profile.assignedBranchId || '',
                      ...(profile.assignedBranchId ? { assignedBranchId: profile.assignedBranchId } : {}),
                      ...(Array.isArray(profile.assignedBranchIds) ? { assignedBranchIds: profile.assignedBranchIds } : {}),
                      ...(Array.isArray(profile.assignedBranches) ? { assignedBranches: profile.assignedBranches } : {}),
                      ...(typeof profile.isMultiBranch === 'boolean' ? { isMultiBranch: profile.isMultiBranch } : {}),
                      ...(profile.department ? { department: profile.department } : {}),
                      ...(profile.restaurantName ? { restaurantName: profile.restaurantName } : {}),
                      role: resolvedRole,
                      status: normalizeAccountStatus(profile.status),
                      phoneNumber: profile.phoneNumber || '',
                      createdAt: profile.createdAt
                    };

                    console.log('[AUTH Context] Profile resolved via roleResolver:', {
                      uid: resolvedUser.uid,
                      role: resolvedUser.role,
                      tenantId: resolvedUser.tenantId
                    });

                    setUser(resolvedUser);
                    setRole(resolvedUser.role);
                    setTenantId(resolvedUser.tenantId);
                    setProfileError(null);
                    setIsLoading(false);
                    setAuthStatus('AUTHORIZED');
                  } else {
                    console.warn('[AUTH Context] Profile missing or unassigned role for UID:', fUser.uid);
                    setUser(null);
                    setRole(null);
                    setTenantId(null);
                    setProfileError(`User profile is missing or not configured for UID: ${fUser.uid}.`);
                    setIsLoading(false);
                    setAuthStatus('PROFILE_MISSING');
                  }
                }
              } catch (snapErr: any) {
                console.error('[AUTH Context] Error parsing snapshot data:', snapErr);
                setUser(null);
                setRole(null);
                setTenantId(null);
                setProfileError('Failed to load user session profile.');
                setIsLoading(false);
                setAuthStatus('PROFILE_MISSING');
              }
            },
            (error) => {
              console.error('[AUTH Context] Database snapshot listener error:', error);
              setUser(null);
              setRole(null);
              setTenantId(null);
              if (error.code === 'permission-denied') {
                setProfileError('Permission denied reading your user profile.');
              } else {
                setProfileError('Database snapshot listener error.');
              }
              setIsLoading(false);
              setAuthStatus('PROFILE_MISSING');
            }
          );
        } catch (e: any) {
          console.error('[AUTH Context] Auth initialization error:', e);
          setUser(null);
          setRole(null);
          setTenantId(null);
          setProfileError('Failed to initialize session.');
          setIsLoading(false);
          setAuthStatus('PROFILE_MISSING');
        }
      } else {
        // Unauthenticated
        setUser(null);
        setRole(null);
        setTenantId(null);
        setProfileError(null);
        setIsLoading(false);
        setAuthStatus('UNAUTHORIZED');
      }
    });

    return () => {
      unsubscribeAuth();
      if (unsubscribeUserDoc) {
        unsubscribeUserDoc();
      }
    };
  }, []);

  const logout = async () => {
    setIsLoading(true);
    try {
      // Clear tab-isolated sessionStorage only; preserve cross-tab independent states
      sessionStorage.clear();
      
      if (auth.currentUser) {
        await authService.signOutUser();
      }
    } catch (err) {
      console.error('[AUTH Logout Error]', err);
    } finally {
      setUser(null);
      setRole(null);
      setTenantId(null);
      setFirebaseUser(null);
      setProfileError(null);
      setIsLoading(false);
      setAuthStatus('UNAUTHORIZED');
      console.log('[AUTH] Deep session logout completed.');
    }
  };

  const ensureGuestAuth = async (): Promise<User | null> => {
    // 1. Wait for Firebase initial auth resolution if still starting up
    try {
      if (typeof (auth as any).authStateReady === 'function') {
        await (auth as any).authStateReady();
      }
    } catch (_) {}

    // 2. If already authenticated (returning guest, registered customer, or staff), reuse it
    if (auth.currentUser) {
      lastGuestAuthError = null;
      setGuestAuthError(null);
      return auth.currentUser;
    }

    // 3. Concurrency & StrictMode lock: reuse in-flight anonymous sign-in promise
    if (guestAuthPromise) {
      return guestAuthPromise;
    }

    guestAuthPromise = (async () => {
      try {
        console.log('[AUTH Context] Triggering anonymous guest sign-in...');
        const cred = await authService.signInAnonymous();
        lastGuestAuthError = null;
        setGuestAuthError(null);
        return cred.user;
      } catch (err) {
        const friendlyMessage = formatGuestAuthError(err);
        lastGuestAuthError = friendlyMessage;
        setGuestAuthError(friendlyMessage);
        console.error('[AUTH Context] Failed to ensure anonymous guest auth:', err);
        return auth.currentUser || null;
      } finally {
        guestAuthPromise = null;
      }
    })();

    return guestAuthPromise;
  };

  return (
    <AuthContext.Provider value={{ user, role, tenantId, isLoading, authStatus, profileError, guestAuthError, logout, firebaseUser, ensureGuestAuth }}>
      {children}
    </AuthContext.Provider>
  );
};

export const useAuth = () => {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error('useAuth must be used within an AuthProvider');
  }
  return context;
};
export default AuthContext;
