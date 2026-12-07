import crypto from 'node:crypto';
import type { VercelRequest, VercelResponse } from '@vercel/node';
import type { DecodedIdToken } from 'firebase-admin/auth';
import {
  FirebaseAdminInitError,
  getAdminAuth,
  getAdminDb,
} from './firebaseAdmin.js';
import {
  getServiceAccountCredentials,
  lookupEmulatorAuthAccountByUid,
  lookupFirebaseAuthAccountByUid,
  type FirebaseAuthAccountState,
} from './firebaseAdminAuth.js';
import {
  assertServerProjectSafe,
  isValidServerEnvValue,
  PRODUCTION_FIREBASE_PROJECT_ID,
  resolveOptionalServerProjectId,
  resolveServerEnvironment,
} from './firebaseEnv.js';

export type AuthErrorCode =
  | 'MISSING_AUTH_HEADER'
  | 'INVALID_AUTH_HEADER'
  | 'INVALID_TOKEN'
  | 'TOKEN_EXPIRED'
  | 'TOKEN_REVOKED'
  | 'ANONYMOUS_FORBIDDEN'
  | 'USER_NOT_FOUND'
  | 'USER_INACTIVE'
  | 'INSUFFICIENT_ROLE'
  | 'SUPER_ADMIN_REQUIRED'
  | 'TENANT_ACCESS_DENIED'
  | 'BRANCH_ACCESS_DENIED'
  | 'FORBIDDEN_BILL_ACCESS'
  | 'AUTH_CONFIG_ERROR';

export class AuthError extends Error {
  public readonly statusCode: number;
  public readonly code: AuthErrorCode;

  constructor(statusCode: number, code: AuthErrorCode, message: string) {
    super(message);
    this.name = 'AuthError';
    this.statusCode = statusCode;
    this.code = code;
  }
}

export interface VerifiedAuthContext {
  uid: string;
  email: string | null;
  emailVerified: boolean;
  isAnonymous: boolean;
  signInProvider: string | null;
  role: string | null;
  tenantId: string | null;
  branchId: string | null;
  assignedBranchIds: string[];
  isSuperAdmin: boolean;
  userStatus: string | null;
  decodedToken: DecodedIdToken;
  userDoc?: Record<string, unknown> | null;
}

export interface VerifyAuthOptions {
  allowAnonymous?: boolean;
  checkRevoked?: boolean;
  loadUserProfile?: boolean;
  /**
   * Opt-in short-TTL (15s) cache for Firebase Auth revocation/disabled state lookups
   * on high-frequency read paths. High-privilege guards bypass cache automatically.
   */
  allowCachedRevocation?: boolean;
  /**
   * Strictly for onboarding notification workflows (e.g. send-email admin_registration).
   * Operational APIs leave this false so pending_approval owners fail closed.
   */
  allowPendingApproval?: boolean;
}

export interface VerifyDirectTokenOptions {
  allowCachedRevocation?: boolean;
  expectedProjectId?: string;
  checkUserState?: (uid: string) => Promise<FirebaseAuthAccountState | null>;
}

export interface AuthDependencies {
  verifyIdToken: (
    token: string,
    checkRevoked?: boolean,
    directOptions?: VerifyDirectTokenOptions
  ) => Promise<DecodedIdToken>;
  loadUserDoc: (uid: string) => Promise<Record<string, unknown> | null>;
}

export const ACTIVE_ACCOUNT_STATUSES = new Set(['active', 'approved']);

export const PENDING_APPROVAL_STATUSES = new Set(['pending_approval', 'pending_review']);

export const BLOCKED_ACCOUNT_STATUSES = new Set([
  'inactive',
  'disabled',
  'suspended',
  'revoked',
  'deleted',
  'rejected',
  'more_info_required',
  'pending_approval',
  'pending_review',
  'blocked',
  'terminated',
]);

export const DEFAULT_INACTIVE_STATUSES = BLOCKED_ACCOUNT_STATUSES;

/**
 * Evaluates authoritative account lifecycle status under one server-side policy.
 * Rejects pending_approval, rejected, more_info_required, suspended, disabled,
 * revoked, deleted, inactive, or unrecognized non-active statuses.
 */
export function isAccountStatusAllowed(
  rawStatus: unknown,
  options: { allowPendingApproval?: boolean } = {}
): boolean {
  if (rawStatus === undefined || rawStatus === null) return true;
  if (typeof rawStatus === 'string' && !rawStatus.trim()) return true;
  if (typeof rawStatus !== 'string') return false;

  const normalized = rawStatus.trim().toLowerCase();
  if (ACTIVE_ACCOUNT_STATUSES.has(normalized)) return true;
  if (options.allowPendingApproval && PENDING_APPROVAL_STATUSES.has(normalized)) return true;
  return false;
}

/**
 * Extracts normalized branch assignments (singular branchId/assignedBranchId plus arrays).
 */
export function extractAssignedBranches(userDoc?: Record<string, unknown> | null): string[] {
  if (!userDoc) return [];
  const list: string[] = [];

  const primary = normalizeStringField(userDoc.branchId) || normalizeStringField(userDoc.assignedBranchId);
  if (primary) list.push(primary);

  const rawArray = (userDoc.assignedBranchIds as unknown) ?? (userDoc.branchIds as unknown);
  if (Array.isArray(rawArray)) {
    for (const item of rawArray) {
      if (typeof item === 'string') {
        const clean = item.trim();
        if (clean && !list.includes(clean)) {
          list.push(clean);
        }
      }
    }
  }
  return list;
}

/**
 * Resolves single-branch, multi-branch (`assignedBranchIds`), universal `'all'`, and optional owner-wide access.
 */
export function resolveUserBranchAccess(
  userDoc: Record<string, unknown> | null | undefined,
  targetBranchId: string | undefined,
  normalizedRole: string | null,
  options: { allowOwnerWide?: boolean } = {}
): { isAuthorized: boolean; assignedBranches: string[]; effectiveBranchId: string } {
  if (normalizedRole === 'super_admin') {
    const effective = targetBranchId?.trim() || '*';
    return { isAuthorized: true, assignedBranches: ['*'], effectiveBranchId: effective };
  }

  if (
    options.allowOwnerWide !== false &&
    (normalizedRole === 'owner' || normalizedRole === 'restaurant_owner' || normalizedRole === 'admin')
  ) {
    const effective = targetBranchId?.trim() || '*';
    return { isAuthorized: true, assignedBranches: ['*'], effectiveBranchId: effective };
  }

  const assignedList = extractAssignedBranches(userDoc);
  const isAll = assignedList.some((b) => b.toLowerCase() === 'all');
  if (isAll) {
    const effective = targetBranchId?.trim() || assignedList[0] || 'all';
    return { isAuthorized: true, assignedBranches: assignedList, effectiveBranchId: effective };
  }

  const cleanTarget = targetBranchId?.trim();
  if (cleanTarget) {
    const hasMatch = assignedList.some((b) => b.toLowerCase() === cleanTarget.toLowerCase());
    return { isAuthorized: hasMatch, assignedBranches: assignedList, effectiveBranchId: cleanTarget };
  }

  if (assignedList.length > 0) {
    return { isAuthorized: true, assignedBranches: assignedList, effectiveBranchId: assignedList[0] };
  }

  return { isAuthorized: false, assignedBranches: [], effectiveBranchId: '' };
}

let cachedGoogleCerts: Record<string, string> | null = null;
let googleCertsExpiresAt = 0;

/**
 * Documented Auth User State Cache (for opt-in `allowCachedRevocation: true` only):
 * - Stores ONLY live non-disabled `{ disabled: false, validSinceSec }` for at most 15s (bounded at 1000 entries).
 * - Sensitive operations (super-admin, billing, default `checkRevoked: true`) bypass this cache.
 */
const REVOCATION_CACHE_TTL_MS = 15_000;
const MAX_REVOCATION_CACHE_ENTRIES = 1000;
const authRevocationStateCache = new Map<
  string,
  { state: FirebaseAuthAccountState; expiresAtMs: number }
>();

export function invalidateAuthRevocationCache(uid?: string): void {
  if (!uid) {
    authRevocationStateCache.clear();
    return;
  }
  for (const key of authRevocationStateCache.keys()) {
    if (key.endsWith(`:${uid}`)) {
      authRevocationStateCache.delete(key);
    }
  }
}

async function getGooglePublicCerts(): Promise<Record<string, string>> {
  const now = Date.now();
  if (cachedGoogleCerts && now < googleCertsExpiresAt) {
    return cachedGoogleCerts;
  }
  try {
    const res = await fetch(
      'https://www.googleapis.com/robot/v1/metadata/x509/securetoken@system.gserviceaccount.com'
    );
    if (!res.ok) {
      if (cachedGoogleCerts) return cachedGoogleCerts;
      throw new Error(`HTTP ${res.status}`);
    }
    const cacheControl = res.headers.get('cache-control') || '';
    const match = /max-age=(\d+)/i.exec(cacheControl);
    const maxAgeSeconds = match ? parseInt(match[1], 10) : 3600;
    cachedGoogleCerts = (await res.json()) as Record<string, string>;
    googleCertsExpiresAt = now + maxAgeSeconds * 1000;
    return cachedGoogleCerts;
  } catch (err) {
    if (cachedGoogleCerts) return cachedGoogleCerts;
    throw new AuthError(503, 'AUTH_CONFIG_ERROR', 'Google certificate authority is unreachable.');
  }
}

async function resolveExpectedFirebaseProjectId(overrideProjectId?: string): Promise<string> {
  if (overrideProjectId && overrideProjectId.trim()) {
    return overrideProjectId.trim();
  }
  try {
    const configured = resolveOptionalServerProjectId(process.env);
    if (configured) return configured;
  } catch (err: unknown) {
    throw new AuthError(
      500,
      'AUTH_CONFIG_ERROR',
      err instanceof Error ? err.message : 'Invalid Firebase project configuration.'
    );
  }
  return PRODUCTION_FIREBASE_PROJECT_ID;
}

function validateStandardTokenClaims(
  payload: Record<string, unknown>,
  expectedProjectId: string
): { uid: string; authTime: number } {
  const nowSec = Math.floor(Date.now() / 1000);
  const exp = Number(payload.exp);
  const iat = Number(payload.iat);
  const authTime = Number(payload.auth_time);

  if (!exp || exp <= nowSec) {
    throw new AuthError(401, 'TOKEN_EXPIRED', 'Firebase ID token has expired.');
  }
  if (!iat || iat > nowSec + 300) {
    throw new AuthError(401, 'INVALID_TOKEN', 'Token issued in the future.');
  }
  if (!authTime || authTime > nowSec + 300) {
    throw new AuthError(401, 'INVALID_TOKEN', 'Token authentication time is in the future.');
  }

  if (payload.aud !== expectedProjectId) {
    throw new AuthError(
      401,
      'INVALID_TOKEN',
      `Token audience (${payload.aud}) does not match expected project (${expectedProjectId}).`
    );
  }
  if (payload.iss !== `https://securetoken.google.com/${expectedProjectId}`) {
    throw new AuthError(
      401,
      'INVALID_TOKEN',
      `Token issuer (${payload.iss}) does not match expected issuer.`
    );
  }

  const uid =
    typeof payload.user_id === 'string' && payload.user_id.trim()
      ? payload.user_id.trim()
      : typeof payload.sub === 'string' && payload.sub.trim()
      ? payload.sub.trim()
      : '';
  if (!uid) {
    throw new AuthError(401, 'INVALID_TOKEN', 'Token subject identifier is missing.');
  }

  return { uid, authTime };
}

async function fetchLiveUserAuthState(
  uid: string,
  expectedProjectId: string,
  isEmulatorMode: boolean,
  directOptions?: VerifyDirectTokenOptions
): Promise<FirebaseAuthAccountState | null> {
  const cacheKey = `${expectedProjectId}:${uid}`;
  const useCache = Boolean(directOptions?.allowCachedRevocation);
  const nowMs = Date.now();

  if (useCache) {
    const cached = authRevocationStateCache.get(cacheKey);
    if (cached && nowMs < cached.expiresAtMs) {
      return cached.state;
    }
  }

  let state: FirebaseAuthAccountState | null;
  if (directOptions?.checkUserState) {
    state = await directOptions.checkUserState(uid);
  } else if (isEmulatorMode) {
    const emuHost = String(process.env.FIREBASE_AUTH_EMULATOR_HOST || '').trim();
    try {
      state = await lookupEmulatorAuthAccountByUid(emuHost, expectedProjectId, uid);
    } catch (err: unknown) {
      throw new AuthError(
        503,
        'AUTH_CONFIG_ERROR',
        `Firebase Auth emulator revocation check failed: ${err instanceof Error ? err.message : String(err)}`
      );
    }
  } else {
    let creds = null;
    try {
      creds = getServiceAccountCredentials();
    } catch (err: unknown) {
      throw new AuthError(
        500,
        'AUTH_CONFIG_ERROR',
        err instanceof Error ? err.message : 'Invalid Firebase service account configuration.'
      );
    }

    if (creds) {
      try {
        state = await lookupFirebaseAuthAccountByUid(creds, uid);
      } catch (err: unknown) {
        throw new AuthError(
          503,
          'AUTH_CONFIG_ERROR',
          `Firebase Auth revocation check unavailable: ${err instanceof Error ? err.message : String(err)}`
        );
      }
    } else {
      try {
        const userRecord = await getAdminAuth().getUser(uid);
        const validAfterMs = userRecord.tokensValidAfterTime
          ? Date.parse(userRecord.tokensValidAfterTime)
          : NaN;
        state = {
          uid: userRecord.uid,
          disabled: Boolean(userRecord.disabled),
          validSinceSec: Number.isFinite(validAfterMs) ? Math.floor(validAfterMs / 1000) : null,
        };
      } catch (err: unknown) {
        const code = (err as { code?: string })?.code;
        if (code === 'auth/user-not-found') {
          state = null;
        } else if (err instanceof FirebaseAdminInitError) {
          throw new AuthError(
            err.statusCode,
            'AUTH_CONFIG_ERROR',
            'Firebase Admin SDK credentials are required to verify token revocation.'
          );
        } else {
          throw new AuthError(
            503,
            'AUTH_CONFIG_ERROR',
            'Unable to verify Firebase Auth revocation state.'
          );
        }
      }
    }
  }

  if (useCache && state && !state.disabled) {
    if (authRevocationStateCache.size >= MAX_REVOCATION_CACHE_ENTRIES) {
      const oldestKey = authRevocationStateCache.keys().next().value;
      if (oldestKey) authRevocationStateCache.delete(oldestKey);
    }
    authRevocationStateCache.set(cacheKey, {
      state,
      expiresAtMs: Date.now() + REVOCATION_CACHE_TTL_MS,
    });
  } else {
    authRevocationStateCache.delete(cacheKey);
  }

  return state;
}

async function assertUserNotRevokedOrDisabled(
  uid: string,
  authTime: number,
  expectedProjectId: string,
  isEmulatorMode: boolean,
  directOptions?: VerifyDirectTokenOptions
): Promise<void> {
  const userState = await fetchLiveUserAuthState(
    uid,
    expectedProjectId,
    isEmulatorMode,
    directOptions
  );

  if (!userState) {
    throw new AuthError(
      401,
      'TOKEN_REVOKED',
      'User account no longer exists or session is invalid.'
    );
  }
  if (userState.disabled) {
    throw new AuthError(
      401,
      'TOKEN_REVOKED',
      'Session has been revoked or user account is disabled.'
    );
  }
  if (userState.validSinceSec !== null && authTime < userState.validSinceSec) {
    throw new AuthError(
      401,
      'TOKEN_REVOKED',
      'Firebase ID token has been revoked.'
    );
  }
}

async function verifyEmulatorToken(
  header: { alg?: string; kid?: string; typ?: string },
  payload: Record<string, unknown>,
  expectedProjectId: string,
  checkRevoked: boolean,
  directOptions?: VerifyDirectTokenOptions
): Promise<DecodedIdToken> {
  const serverEnv = resolveServerEnvironment(process.env);
  const vercelEnv = String(process.env.VERCEL_ENV || '').trim().toLowerCase();
  const nodeEnv = String(process.env.NODE_ENV || '').trim().toLowerCase();
  if (serverEnv === 'production' || vercelEnv === 'production' || nodeEnv === 'production') {
    throw new AuthError(
      500,
      'AUTH_CONFIG_ERROR',
      'Firebase Auth emulator host must not be set in production environments.'
    );
  }

  try {
    assertServerProjectSafe(expectedProjectId, '', '', process.env);
  } catch (err: unknown) {
    throw new AuthError(
      500,
      'AUTH_CONFIG_ERROR',
      err instanceof Error ? err.message : 'Emulator verification blocked for production project.'
    );
  }

  if (header.alg !== 'none' && header.alg !== 'RS256') {
    throw new AuthError(401, 'INVALID_TOKEN', 'Unsupported emulator token algorithm.');
  }

  const { uid, authTime } = validateStandardTokenClaims(payload, expectedProjectId);

  if (checkRevoked) {
    await assertUserNotRevokedOrDisabled(uid, authTime, expectedProjectId, true, directOptions);
  }

  return {
    ...payload,
    uid,
  } as unknown as DecodedIdToken;
}

export async function verifyFirebaseIdTokenDirect(
  token: string,
  checkRevoked = true,
  directOptions?: VerifyDirectTokenOptions
): Promise<DecodedIdToken> {
  if (!token || typeof token !== 'string') {
    throw new AuthError(401, 'INVALID_TOKEN', 'Missing or empty authentication token.');
  }

  const parts = token.split('.');
  if (parts.length !== 3) {
    throw new AuthError(401, 'INVALID_TOKEN', 'Malformed Firebase ID token format.');
  }

  const [headerB64, payloadB64, signatureB64] = parts;
  let header: { alg?: string; kid?: string; typ?: string };
  let payload: Record<string, unknown>;

  try {
    header = JSON.parse(Buffer.from(headerB64, 'base64url').toString('utf8'));
    payload = JSON.parse(Buffer.from(payloadB64, 'base64url').toString('utf8'));
  } catch {
    throw new AuthError(401, 'INVALID_TOKEN', 'Failed to parse Firebase ID token.');
  }

  const expectedProjectId = await resolveExpectedFirebaseProjectId(directOptions?.expectedProjectId);
  const hasEmulatorHost = isValidServerEnvValue(process.env.FIREBASE_AUTH_EMULATOR_HOST);

  if (hasEmulatorHost) {
    return verifyEmulatorToken(header, payload, expectedProjectId, checkRevoked, directOptions);
  }

  if (header.alg !== 'RS256' || !header.kid) {
    throw new AuthError(401, 'INVALID_TOKEN', 'Unsupported token algorithm or missing key ID.');
  }

  const { uid, authTime } = validateStandardTokenClaims(payload, expectedProjectId);

  // Cryptographic signature check against Google public certs
  try {
    const certs = await getGooglePublicCerts();
    const cert = certs[header.kid];
    if (!cert) {
      throw new AuthError(
        401,
        'INVALID_TOKEN',
        `Public key (${header.kid}) not found in Google certificate authority.`
      );
    }

    const pubKey = crypto.createPublicKey(cert);
    const isValid = crypto.verify(
      'RSA-SHA256',
      Buffer.from(`${headerB64}.${payloadB64}`),
      pubKey,
      Buffer.from(signatureB64, 'base64url')
    );

    if (!isValid) {
      throw new AuthError(401, 'INVALID_TOKEN', 'Token signature verification failed.');
    }
  } catch (sigErr) {
    if (sigErr instanceof AuthError) throw sigErr;
    console.error('[authMiddleware] Signature verification error:', sigErr);
    throw new AuthError(401, 'INVALID_TOKEN', 'Cryptographic verification rejected token.');
  }

  if (checkRevoked) {
    await assertUserNotRevokedOrDisabled(uid, authTime, expectedProjectId, false, directOptions);
  }

  return {
    ...payload,
    uid,
  } as unknown as DecodedIdToken;
}

function defaultLoadUserDoc(uid: string): Promise<Record<string, unknown> | null> {
  return getAdminDb()
    .collection('users')
    .doc(uid)
    .get()
    .then((snap) => (snap.exists ? (snap.data() as Record<string, unknown>) : null));
}

function getDefaultDeps(allowCachedRevocation = false): AuthDependencies {
  return {
    verifyIdToken: (token: string, checkRevoked = true, directOptions?: VerifyDirectTokenOptions) =>
      verifyFirebaseIdTokenDirect(token, checkRevoked, {
        allowCachedRevocation,
        ...directOptions,
      }),
    loadUserDoc: defaultLoadUserDoc,
  };
}

export function normalizeRole(value: unknown): string | null {
  if (typeof value !== 'string') return null;
  const trimmed = value.trim().toLowerCase();
  if (!trimmed) return null;
  if (trimmed === 'super-admin' || trimmed === 'super_admin' || trimmed === 'superadmin') {
    return 'super_admin';
  }
  return trimmed;
}

function normalizeStringField(value: unknown): string | null {
  if (typeof value !== 'string') return null;
  const trimmed = value.trim();
  return trimmed.length > 0 ? trimmed : null;
}

/**
 * Extracts a Bearer token from the Authorization header.
 * Never decodes the payload or accepts tokens from query strings/cookies here.
 */
export function extractBearerToken(req: Pick<VercelRequest, 'headers'>): string {
  const rawHeader = req.headers?.authorization;
  const headerValue = Array.isArray(rawHeader) ? rawHeader[0] : rawHeader;

  if (!headerValue || typeof headerValue !== 'string' || !headerValue.trim()) {
    throw new AuthError(401, 'MISSING_AUTH_HEADER', 'Missing Authorization header.');
  }

  const trimmed = headerValue.trim();
  const match = /^Bearer\s+(.+)$/i.exec(trimmed);
  if (!match || !match[1]?.trim()) {
    throw new AuthError(
      401,
      'INVALID_AUTH_HEADER',
      'Authorization header must use Bearer token format.'
    );
  }

  return match[1].trim();
}

function mapTokenVerificationError(err: unknown): never {
  if (err instanceof FirebaseAdminInitError) {
    throw new AuthError(
      err.statusCode,
      'AUTH_CONFIG_ERROR',
      'Authentication service is unavailable due to server configuration.'
    );
  }

  const firebaseErr = err as { code?: string; message?: string };
  const code = firebaseErr?.code || '';

  if (code === 'auth/id-token-revoked' || code === 'auth/user-disabled') {
    throw new AuthError(401, 'TOKEN_REVOKED', 'Session has been revoked or disabled.');
  }
  if (code === 'auth/id-token-expired') {
    throw new AuthError(401, 'TOKEN_EXPIRED', 'Authentication token has expired.');
  }

  throw new AuthError(401, 'INVALID_TOKEN', 'Invalid authentication token.');
}

/**
 * Cryptographically verifies the Firebase ID token from Authorization: Bearer <token>.
 * Never falls back to unsigned JWT base64 decoding.
 */
export async function verifyRequestAuth(
  req: Pick<VercelRequest, 'headers'>,
  options: VerifyAuthOptions = {},
  deps?: AuthDependencies
): Promise<VerifiedAuthContext> {
  const {
    allowAnonymous = false,
    checkRevoked = true,
    loadUserProfile = false,
    allowCachedRevocation = false,
    allowPendingApproval = false,
  } = options;

  const token = extractBearerToken(req);
  const resolvedDeps = deps ?? getDefaultDeps(allowCachedRevocation);

  let decoded: DecodedIdToken;
  try {
    decoded = await resolvedDeps.verifyIdToken(token, checkRevoked, {
      allowCachedRevocation,
    });
  } catch (err: unknown) {
    if (err instanceof AuthError) throw err;
    mapTokenVerificationError(err);
  }

  if (!decoded || typeof decoded.uid !== 'string' || !decoded.uid.trim()) {
    throw new AuthError(401, 'INVALID_TOKEN', 'Verified token is missing uid.');
  }

  const signInProvider = normalizeStringField(decoded.firebase?.sign_in_provider);
  const isAnonymous = signInProvider === 'anonymous';

  if (isAnonymous && !allowAnonymous) {
    throw new AuthError(
      403,
      'ANONYMOUS_FORBIDDEN',
      'Anonymous sessions are not permitted for this operation.'
    );
  }

  const claimRole = normalizeRole((decoded as Record<string, unknown>).role);
  const claimSuperAdmin =
    Boolean((decoded as Record<string, unknown>).super_admin) ||
    Boolean((decoded as Record<string, unknown>).superAdmin) ||
    claimRole === 'super_admin';
  const claimTenantId =
    normalizeStringField((decoded as Record<string, unknown>).tenantId) ||
    normalizeStringField((decoded as Record<string, unknown>).restaurantId);
  const claimBranchId =
    normalizeStringField((decoded as Record<string, unknown>).branchId) ||
    normalizeStringField((decoded as Record<string, unknown>).assignedBranchId);

  let userDoc: Record<string, unknown> | null = null;
  if (loadUserProfile) {
    try {
      userDoc = await resolvedDeps.loadUserDoc(decoded.uid);
    } catch (err: unknown) {
      if (err instanceof FirebaseAdminInitError) {
        throw new AuthError(
          err.statusCode,
          'AUTH_CONFIG_ERROR',
          'Database verification service is unavailable.'
        );
      }
      throw new AuthError(500, 'AUTH_CONFIG_ERROR', 'Failed to load user authorization profile.');
    }
  }

  const dbStatus = normalizeStringField(userDoc?.status)?.toLowerCase() ?? null;
  if (userDoc && !isAccountStatusAllowed(userDoc.status, { allowPendingApproval })) {
    throw new AuthError(
      403,
      'USER_INACTIVE',
      `User account is ${dbStatus || 'inactive'}. Access denied.`
    );
  }

  // Authoritative policy: when live Firestore profile loading is enabled,
  // Firestore users/{uid} is the single source of truth; stale JWT custom claims
  // NEVER grant roles, tenant membership, branch access, or super_admin privileges
  // after role demotion, removal, or profile deletion.
  let role: string | null = null;
  let tenantId: string | null = null;
  let branchId: string | null = null;
  let assignedBranchIds: string[] = [];
  let isSuperAdmin = false;

  if (loadUserProfile) {
    if (userDoc) {
      role = normalizeRole(userDoc.role);
      tenantId =
        normalizeStringField(userDoc.tenantId) ??
        normalizeStringField(userDoc.restaurantId);
      branchId =
        normalizeStringField(userDoc.branchId) ??
        normalizeStringField(userDoc.assignedBranchId);
      assignedBranchIds = extractAssignedBranches(userDoc);
      isSuperAdmin = role === 'super_admin';
    }
  } else {
    role = claimRole;
    tenantId = claimTenantId;
    branchId = claimBranchId;
    assignedBranchIds = claimBranchId ? [claimBranchId] : [];
    isSuperAdmin = claimSuperAdmin;
  }

  return {
    uid: decoded.uid,
    email: normalizeStringField(decoded.email)?.toLowerCase() ?? null,
    emailVerified: Boolean(decoded.email_verified),
    isAnonymous,
    signInProvider,
    role,
    tenantId,
    branchId,
    assignedBranchIds,
    isSuperAdmin,
    userStatus: dbStatus,
    decodedToken: decoded,
    userDoc: loadUserProfile ? userDoc : undefined,
  };
}

export async function requireAuthenticatedUser(
  req: Pick<VercelRequest, 'headers'>,
  options: VerifyAuthOptions = {},
  deps?: AuthDependencies
): Promise<VerifiedAuthContext> {
  return verifyRequestAuth(req, options, deps);
}

export async function requireNonAnonymousUser(
  req: Pick<VercelRequest, 'headers'>,
  options: Omit<VerifyAuthOptions, 'allowAnonymous'> = {},
  deps?: AuthDependencies
): Promise<VerifiedAuthContext> {
  return verifyRequestAuth(req, { ...options, allowAnonymous: false }, deps);
}

export async function requireSuperAdmin(
  req: Pick<VercelRequest, 'headers'>,
  deps?: AuthDependencies
): Promise<VerifiedAuthContext> {
  const ctx = await verifyRequestAuth(
    req,
    {
      allowAnonymous: false,
      checkRevoked: true,
      loadUserProfile: true,
      allowCachedRevocation: false,
    },
    deps
  );

  if (!ctx.userDoc || !ctx.isSuperAdmin || ctx.role !== 'super_admin') {
    throw new AuthError(
      403,
      'SUPER_ADMIN_REQUIRED',
      'Forbidden: Super Admin privileges are required.'
    );
  }

  return ctx;
}

export async function requireRole(
  req: Pick<VercelRequest, 'headers'>,
  allowedRoles: string[],
  options: Omit<VerifyAuthOptions, 'allowAnonymous' | 'loadUserProfile'> = {},
  deps?: AuthDependencies
): Promise<VerifiedAuthContext> {
  const normalizedAllowed = new Set(
    allowedRoles.map((r) => normalizeRole(r)).filter((r): r is string => Boolean(r))
  );

  const ctx = await verifyRequestAuth(
    req,
    { ...options, allowAnonymous: false, loadUserProfile: true },
    deps
  );

  if (!ctx.userDoc) {
    throw new AuthError(403, 'USER_NOT_FOUND', 'Authoritative user profile not found.');
  }

  if (ctx.isSuperAdmin && ctx.role === 'super_admin' && normalizedAllowed.has('super_admin')) {
    return ctx;
  }

  if (!ctx.role || !normalizedAllowed.has(ctx.role)) {
    throw new AuthError(
      403,
      'INSUFFICIENT_ROLE',
      'Forbidden: User role does not permit this action.'
    );
  }

  return ctx;
}

export async function requireTenantAccess(
  req: Pick<VercelRequest, 'headers'>,
  targetTenantId: string,
  options: { allowSuperAdmin?: boolean; allowedRoles?: string[]; allowCachedRevocation?: boolean } = {},
  deps?: AuthDependencies
): Promise<VerifiedAuthContext> {
  const cleanTarget = normalizeStringField(targetTenantId);
  if (!cleanTarget) {
    throw new AuthError(403, 'TENANT_ACCESS_DENIED', 'Target tenant ID is missing.');
  }

  const ctx = await verifyRequestAuth(
    req,
    {
      allowAnonymous: false,
      checkRevoked: true,
      loadUserProfile: true,
      allowCachedRevocation: options.allowCachedRevocation ?? false,
    },
    deps
  );

  if (!ctx.userDoc) {
    throw new AuthError(403, 'USER_NOT_FOUND', 'Authoritative user profile not found.');
  }

  if (options.allowSuperAdmin !== false && ctx.isSuperAdmin && ctx.role === 'super_admin') {
    return ctx;
  }

  if (options.allowedRoles && options.allowedRoles.length > 0) {
    const allowed = new Set(
      options.allowedRoles.map((r) => normalizeRole(r)).filter((r): r is string => Boolean(r))
    );
    if (!ctx.role || !allowed.has(ctx.role)) {
      throw new AuthError(403, 'INSUFFICIENT_ROLE', 'Forbidden: Insufficient role for tenant action.');
    }
  }

  if (!ctx.tenantId || ctx.tenantId !== cleanTarget) {
    throw new AuthError(
      403,
      'TENANT_ACCESS_DENIED',
      'Forbidden: Cross-tenant access is denied.'
    );
  }

  return ctx;
}

export async function requireBranchAccess(
  req: Pick<VercelRequest, 'headers'>,
  targetTenantId: string,
  targetBranchId: string,
  options: { allowOwnerWide?: boolean } = {},
  deps?: AuthDependencies
): Promise<VerifiedAuthContext> {
  const ctx = await requireTenantAccess(req, targetTenantId, { allowSuperAdmin: true }, deps);

  if (ctx.isSuperAdmin && ctx.role === 'super_admin') {
    return ctx;
  }

  if (!ctx.role || ctx.role === 'customer') {
    throw new AuthError(
      403,
      'INSUFFICIENT_ROLE',
      'Forbidden: User role does not permit branch operations.'
    );
  }

  const cleanBranch = normalizeStringField(targetBranchId);
  if (!cleanBranch) {
    throw new AuthError(
      403,
      'BRANCH_ACCESS_DENIED',
      'Forbidden: Target branch ID is required.'
    );
  }

  const branchResolution = resolveUserBranchAccess(ctx.userDoc, cleanBranch, ctx.role, {
    allowOwnerWide: options.allowOwnerWide !== false,
  });

  if (!branchResolution.isAuthorized) {
    throw new AuthError(
      403,
      'BRANCH_ACCESS_DENIED',
      'Forbidden: User is not assigned to the requested branch.'
    );
  }

  return ctx;
}

export function handleAuthError(res: VercelResponse, err: unknown): VercelResponse {
  if (err instanceof AuthError) {
    return res.status(err.statusCode).json({
      error: err.message,
      code: err.code,
    });
  }

  if (err instanceof FirebaseAdminInitError) {
    return res.status(err.statusCode).json({
      error: 'Authentication service is unavailable.',
      code: err.code,
    });
  }

  return res.status(500).json({
    error: 'Internal authentication error.',
    code: 'INTERNAL_AUTH_ERROR',
  });
}

