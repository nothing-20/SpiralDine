import { 
  signInWithEmailAndPassword, 
  createUserWithEmailAndPassword, 
  signInAnonymously,
  signOut as firebaseSignOut, 
  sendEmailVerification,
  sendPasswordResetEmail,
  getIdTokenResult,
  setPersistence,
  browserSessionPersistence,
  inMemoryPersistence,
  User,
  UserCredential,
  RecaptchaVerifier,
  signInWithPhoneNumber,
  ConfirmationResult,
  ApplicationVerifier,
  linkWithPhoneNumber,
  linkWithCredential,
  EmailAuthProvider,
  PhoneAuthProvider,
  ActionCodeSettings,
  verifyPasswordResetCode as firebaseVerifyPasswordResetCode,
  confirmPasswordReset as firebaseConfirmPasswordReset,
  applyActionCode as firebaseApplyActionCode,
  checkActionCode as firebaseCheckActionCode,
  ActionCodeInfo
} from 'firebase/auth';
import { doc, setDoc, getDoc, runTransaction } from 'firebase/firestore';
import { auth, db } from './config';
import { TUserRole } from '../types';
import { detectDefaultCountryAndCurrency } from '../utils/format';

export const signIn = async (email: string, password: string, _rememberMe?: boolean): Promise<UserCredential> => {
  // Always enforce tab-isolated browserSessionPersistence so login sessions never contaminate other tabs
  try {
    await setPersistence(auth, browserSessionPersistence);
  } catch (persistErr) {
    console.warn('[AUTH signIn] Note setting session persistence:', persistErr);
  }
  return signInWithEmailAndPassword(auth, email, password);
};

export const signInAnonymousUser = async (): Promise<UserCredential> => {
  try {
    await setPersistence(auth, browserSessionPersistence);
  } catch (persistErr) {
    console.warn('[AUTH signInAnonymousUser] Session persistence unavailable, falling back to in-memory persistence:', persistErr);
    try {
      await setPersistence(auth, inMemoryPersistence);
    } catch (_memErr) {}
  }
  try {
    return await signInAnonymously(auth);
  } catch (err: any) {
    if (err?.code === 'auth/network-request-failed') {
      await new Promise((resolve) => setTimeout(resolve, 350));
      return signInAnonymously(auth);
    }
    throw err;
  }
};

export const signUpOwner = async (
  email: string, 
  password: string, 
  displayName: string, 
  restaurantName: string,
  countryInput?: string,
  currencyInput?: string,
  localeInput?: string
): Promise<UserCredential> => {
  // Always enforce tab-isolated session persistence for owner signups
  try {
    await setPersistence(auth, browserSessionPersistence);
  } catch (persistErr) {
    console.warn('[AUTH signUpOwner] Note setting session persistence:', persistErr);
  }

  const userCredential = await createUserWithEmailAndPassword(auth, email, password);
  const user = userCredential.user;

  // Determine localized settings
  const detected = detectDefaultCountryAndCurrency();
  const selectedCountry = countryInput || detected.country;
  const selectedCurrency = currencyInput || detected.currency;
  const selectedLocale = localeInput || detected.locale;
  const timezone = Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC';

  // Provision tenant, restaurant, application, and pending owner user record server-side via Admin SDK
  const token = await user.getIdToken(true);
  const registerRes = await fetch('/api/owner/register', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      'Authorization': `Bearer ${token}`
    },
    body: JSON.stringify({
      displayName: displayName.trim(),
      restaurantName: restaurantName.trim(),
      country: selectedCountry,
      currency: selectedCurrency,
      locale: selectedLocale,
      timezone
    })
  });

  const registerPayload = await registerRes.json().catch(() => ({} as Record<string, any>));
  if (!registerRes.ok || !registerPayload?.tenantId) {
    if (registerPayload?.code !== 'APPLICATION_ALREADY_EXISTS') {
      try {
        await user.delete();
      } catch (cleanupErr) {
        console.warn('[AUTH signUpOwner] Auth user cleanup note:', cleanupErr);
      }
    }
    throw new Error(registerPayload?.error || 'Failed to register restaurant application.');
  }

  const tenantId: string = registerPayload.tenantId;
  const applicationId: string = registerPayload.applicationId || tenantId;

  // Trigger asynchronous administrator notification (non-blocking)
  try {
    fetch('/api/notify-admin-registration', {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'Authorization': `Bearer ${token}`
      },
      body: JSON.stringify({
        applicationId,
        tenantId
      })
    }).catch((err) => {
      console.warn('[AUTH signUpOwner] Admin notification dispatched (status handled):', err);
    });
  } catch (notifErr) {
    console.warn('[AUTH signUpOwner] Failed to initiate admin notification fetch:', notifErr);
  }

  await user.getIdToken(true);
  return userCredential;
};

/**
 * Canonical customer profile management: ensures a customer document exists in customers/{uid}
 * and is synchronized to users/{uid} for fast resolution and Firestore rules compatibility.
 * Idempotently creates default profile if missing, or merges phone/active state if existing.
 * NEVER overwrites existing wallet balance, loyalty points, or display names.
 */
export const ensureCustomerProfile = async (
  user: User,
  extra?: {
    fullName?: string;
    displayName?: string;
    phoneNumber?: string;
    email?: string;
    wasLinked?: boolean;
  }
): Promise<any> => {
  if (!user || !user.uid) return null;
  const now = new Date().toISOString();
  const cleanPhone = extra?.phoneNumber?.trim() || user.phoneNumber || '';
  const cleanEmail = (extra?.email || user.email || '').trim().toLowerCase();
  const phoneDigits = cleanPhone.replace(/\D/g, '');
  const phoneLast4 = phoneDigits.slice(-4) || 'Diner';
  const resolvedName = (
    extra?.fullName?.trim() ||
    extra?.displayName?.trim() ||
    user.displayName?.trim() ||
    (cleanEmail ? cleanEmail.split('@')[0] : '') ||
    `Diner ${phoneLast4}`
  );

  const custDocRef = doc(db, 'customers', user.uid);
  const userDocRef = doc(db, 'users', user.uid);

  return await runTransaction(db, async (transaction) => {
    // 1. Transactional Reads
    const custSnap = await transaction.get(custDocRef);
    const userSnap = await transaction.get(userDocRef);

    // CRITICAL SECURITY GUARD:
    // If users/{uid} already exists with an authoritative non-customer role (owner, manager, waiter, chef, etc.),
    // NEVER overwrite with customer! Throw an explicit error to prevent privilege compromise.
    if (userSnap.exists()) {
      const uData = userSnap.data();
      if (uData.role && uData.role !== 'customer') {
        console.warn(`[AUTH ensureCustomerProfile] Security violation: UID ${user.uid} possesses staff/owner role "${uData.role}". Rejecting customer provisioning.`);
        throw new Error('STAFF_ACCOUNT_CANNOT_BE_CUSTOMER');
      }
    }

    let finalProfile: any;

    if (custSnap.exists()) {
      const existingCustData = custSnap.data();
      // Customer profile already exists — preserve all existing values!
      finalProfile = {
        ...existingCustData,
        uid: user.uid,
        phoneNumber: cleanPhone || existingCustData.phoneNumber || '',
        email: cleanEmail || existingCustData.email || '',
        isAnonymous: false,
        role: 'customer',
        status: existingCustData.status || 'active',
        updatedAt: now
      };

      // Atomic update to customers/{uid}
      transaction.update(custDocRef, {
        phoneNumber: finalProfile.phoneNumber,
        email: finalProfile.email,
        isAnonymous: false,
        updatedAt: now
      });
    } else {
      // New customer profile — provision canonical default structure
      finalProfile = {
        uid: user.uid,
        fullName: resolvedName,
        displayName: resolvedName,
        email: cleanEmail,
        phoneNumber: cleanPhone,
        role: 'customer' as TUserRole,
        tenantId: null,
        walletBalance: 0,
        loyaltyPoints: 0,
        status: 'active',
        isAnonymous: false,
        createdAt: now,
        updatedAt: now
      };

      transaction.set(custDocRef, finalProfile);
    }

    // 2. Synchronize to users/{uid} for consistent fast lookups and Firestore rules userExists()
    if (userSnap.exists()) {
      // Only update mutable customer profile fields allowed by Firestore security rules
      const existingUser = userSnap.data() || {};
      transaction.update(userDocRef, {
        email: finalProfile.email || existingUser.email || '',
        displayName: finalProfile.displayName || finalProfile.fullName || existingUser.displayName || 'Customer',
        fullName: finalProfile.fullName || finalProfile.displayName || existingUser.fullName || 'Customer',
        phoneNumber: finalProfile.phoneNumber || existingUser.phoneNumber || '',
        updatedAt: now
      });
    } else {
      const userProfileData = {
        uid: user.uid,
        email: finalProfile.email,
        displayName: finalProfile.displayName || finalProfile.fullName || 'Customer',
        fullName: finalProfile.fullName || finalProfile.displayName || 'Customer',
        role: 'customer' as TUserRole,
        tenantId: '',
        branchId: '',
        department: '',
        status: finalProfile.status || 'active',
        phoneNumber: finalProfile.phoneNumber || '',
        createdAt: finalProfile.createdAt || now,
        updatedAt: now
      };

      transaction.set(userDocRef, userProfileData);
    }

    return finalProfile;
  });
};

export const signUpCustomer = async (
  email: string, 
  password: string, 
  fullName: string,
  phoneNumber?: string
): Promise<UserCredential> => {
  // Always enforce tab-isolated session persistence for customer signups
  try {
    await setPersistence(auth, browserSessionPersistence);
  } catch (persistErr) {
    console.warn('[AUTH signUpCustomer] Note setting session persistence:', persistErr);
  }

  let userCredential: UserCredential;

  // If the user is currently an anonymous guest diner, link credentials to preserve UID, orders, and sessions
  if (auth.currentUser && auth.currentUser.isAnonymous) {
    try {
      const cred = EmailAuthProvider.credential(email.trim(), password.trim());
      userCredential = await linkWithCredential(auth.currentUser, cred);
      console.log('[AUTH signUpCustomer] Successfully linked anonymous account with email. Preserved UID:', userCredential.user.uid);
    } catch (linkErr: any) {
      if (linkErr.code === 'auth/email-already-in-use' || linkErr.code === 'auth/credential-already-in-use') {
        throw linkErr;
      }
      console.warn('[AUTH signUpCustomer] linkWithCredential failed, falling back to createUser:', linkErr);
      userCredential = await createUserWithEmailAndPassword(auth, email.trim(), password.trim());
    }
  } else {
    userCredential = await createUserWithEmailAndPassword(auth, email.trim(), password.trim());
  }

  const user = userCredential.user;

  // Canonical profile creation and synchronization
  await ensureCustomerProfile(user, {
    fullName,
    email,
    phoneNumber
  });

  return userCredential;
};

export const getResetActionCodeSettings = (): ActionCodeSettings => {
  const origin = typeof window !== 'undefined' && window.location.origin
    ? window.location.origin
    : 'https://dine.spiralworld.in';
  return {
    url: `${origin}/reset-password`,
    handleCodeInApp: true,
  };
};

export const resetPassword = async (
  email: string,
  actionCodeSettings?: ActionCodeSettings
): Promise<void> => {
  const cleanEmail = email.trim().toLowerCase();
  if (!cleanEmail) {
    const err = new Error('Email address is required.');
    (err as unknown as Record<string, unknown>).code = 'auth/invalid-email';
    throw err;
  }

  const effectiveSettings = actionCodeSettings || getResetActionCodeSettings();

  // 1. Primary: Attempt custom domain serverless dispatch (branded support@spiralworld.in)
  let customDispatchSucceeded = false;
  try {
    const response = await fetch('/api/auth/send-password-reset', {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({ email: cleanEmail }),
    });

    if (response.ok) {
      customDispatchSucceeded = true;
      return;
    }

    const data = (await response.json().catch(() => ({}))) as Record<string, unknown>;
    console.warn('[AUTH resetPassword] Custom domain dispatch failed, falling back to direct Firebase Auth dispatch:', data);
  } catch (fetchErr) {
    console.warn('[AUTH resetPassword] Custom endpoint unreachable, falling back to direct Firebase Auth dispatch:', fetchErr);
  }

  // 2. Resilient fallback: Direct Firebase Authentication Client SDK dispatch
  // Guarantees reliable delivery via Google Identity Toolkit email service if serverless SMTP/Resend is unconfigured or blocked.
  if (!customDispatchSucceeded) {
    try {
      await sendPasswordResetEmail(auth, cleanEmail, effectiveSettings);
    } catch (firebaseErr: unknown) {
      const code = (firebaseErr as { code?: string })?.code || '';
      // Account enumeration protection: If email does not exist in Firebase Auth,
      // silently succeed so attackers cannot probe for registered accounts.
      if (code === 'auth/user-not-found') {
        return;
      }
      // If actionCodeSettings failed due to continue URL whitelist/domain mismatch, retry without continue URL
      if (
        code === 'auth/unauthorized-continue-uri' ||
        code === 'auth/invalid-continue-uri' ||
        code === 'auth/missing-continue-uri'
      ) {
        try {
          await sendPasswordResetEmail(auth, cleanEmail);
          return;
        } catch (retryErr: unknown) {
          const retryCode = (retryErr as { code?: string })?.code || '';
          if (retryCode === 'auth/user-not-found') return;
          throw retryErr;
        }
      }
      throw firebaseErr;
    }
  }
};

export const verifyPasswordResetCode = async (actionCode: string): Promise<string> => {
  return firebaseVerifyPasswordResetCode(auth, actionCode);
};

export const confirmPasswordReset = async (actionCode: string, newPassword: string): Promise<void> => {
  return firebaseConfirmPasswordReset(auth, actionCode, newPassword);
};

export const applyActionCode = async (actionCode: string): Promise<void> => {
  return firebaseApplyActionCode(auth, actionCode);
};

export const checkActionCode = async (actionCode: string): Promise<ActionCodeInfo> => {
  return firebaseCheckActionCode(auth, actionCode);
};

export const signOut = async (): Promise<void> => {
  return firebaseSignOut(auth);
};

export const sendEmailVerificationLink = async (user: User): Promise<void> => {
  return sendEmailVerification(user);
};

export const getUserClaims = async (user: User): Promise<{ role?: TUserRole; tenantId?: string }> => {
  const tokenResult = await getIdTokenResult(user, true);
  const claims = tokenResult.claims;
  return {
    role: claims.role as TUserRole | undefined,
    tenantId: claims.tenantId as string | undefined
  };
};

export const createRecaptchaVerifier = (
  containerIdOrElement: string | HTMLElement,
  options?: {
    size?: 'invisible' | 'normal' | 'compact';
    callback?: (response: any) => void;
    'expired-callback'?: () => void;
  }
): RecaptchaVerifier => {
  return new RecaptchaVerifier(auth, containerIdOrElement, {
    size: options?.size || 'invisible',
    callback: options?.callback,
    'expired-callback': options?.['expired-callback']
  });
};

export const signInWithPhone = async (
  phoneNumber: string,
  appVerifier: ApplicationVerifier
): Promise<ConfirmationResult> => {
  try {
    await setPersistence(auth, browserSessionPersistence);
  } catch (persistErr) {
    console.warn('[AUTH signInWithPhone] Session persistence unavailable, falling back to in-memory persistence:', persistErr);
    try {
      await setPersistence(auth, inMemoryPersistence);
    } catch (_memErr) {}
  }
  return signInWithPhoneNumber(auth, phoneNumber, appVerifier);
};

export const confirmPhoneOtp = async (
  confirmationResult: ConfirmationResult,
  verificationCode: string
): Promise<UserCredential> => {
  return confirmationResult.confirm(verificationCode);
};

export const linkPhone = async (
  user: User,
  phoneNumber: string,
  appVerifier: ApplicationVerifier
): Promise<ConfirmationResult> => {
  return linkWithPhoneNumber(user, phoneNumber, appVerifier);
};

export const linkPhoneWithCredential = async (
  user: User,
  verificationId: string,
  verificationCode: string
): Promise<UserCredential> => {
  const cred = PhoneAuthProvider.credential(verificationId, verificationCode);
  return linkWithCredential(user, cred);
};


