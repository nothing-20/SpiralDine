import type { VercelRequest, VercelResponse } from '@vercel/node';
import type { DecodedIdToken } from 'firebase-admin/auth';
import { getAdminDb, FirebaseAdminInitError } from './firebaseAdmin.js';
import {
  AuthError,
  AuthErrorCode,
  BLOCKED_ACCOUNT_STATUSES,
  extractBearerToken,
  isAccountStatusAllowed,
  normalizeRole,
  resolveUserBranchAccess,
  verifyFirebaseIdTokenDirect,
  type AuthDependencies,
} from './authMiddleware.js';
import { isValidDocId } from './docIdValidator.js';
import { sendInternalErrorResponse } from './errorResponse.js';

export const CANONICAL_WAITER_ROLES = [
  'waiter',
  'captain',
  'manager',
  'owner',
  'super_admin',
] as const;

export type CanonicalWaiterRole = (typeof CANONICAL_WAITER_ROLES)[number];

export const INACTIVE_STATUSES = BLOCKED_ACCOUNT_STATUSES;

export interface VerifiedWaiterContext {
  readonly waiterUid: string;
  readonly waiterEmail: string | null;
  readonly waiterDisplayName: string;
  readonly canonicalRole: CanonicalWaiterRole;
  readonly rawRole: string;
  readonly tenantId: string;
  readonly authorizedBranchId: string;
  readonly isMultiBranch: boolean;
  readonly assignedBranchIds: string[];
  readonly userDoc: Record<string, unknown>;
  readonly decodedToken: DecodedIdToken;
}

export interface WaiterAuthOptions {
  readonly targetTenantId?: string;
  readonly targetBranchId?: string;
  readonly allowedRoles?: Array<CanonicalWaiterRole>;
  readonly requireManagerRole?: boolean;
}

function normalizeStringField(value: unknown): string | null {
  if (typeof value !== 'string') return null;
  const trimmed = value.trim();
  return trimmed.length > 0 ? trimmed : null;
}

export function canonicalizeWaiterRole(rawRole: unknown): CanonicalWaiterRole | null {
  const normalized = normalizeRole(rawRole);
  if (!normalized) return null;

  switch (normalized) {
    case 'waiter':
    case 'server':
    case 'staff':
      return 'waiter';
    case 'captain':
    case 'head_waiter':
    case 'lead_server':
      return 'captain';
    case 'manager':
    case 'branch_manager':
    case 'restaurant_manager':
    case 'floor_manager':
      return 'manager';
    case 'owner':
    case 'restaurant_owner':
    case 'admin':
      return 'owner';
    case 'super_admin':
      return 'super_admin';
    default:
      return null;
  }
}

function defaultLoadUserDoc(uid: string): Promise<Record<string, unknown> | null> {
  return getAdminDb()
    .collection('users')
    .doc(uid)
    .get()
    .then((snap) => (snap.exists ? (snap.data() as Record<string, unknown>) : null));
}

function getDefaultDeps(): AuthDependencies {
  return {
    verifyIdToken: (token: string, checkRevoked = true) =>
      verifyFirebaseIdTokenDirect(token, checkRevoked),
    loadUserDoc: defaultLoadUserDoc,
  };
}

export function resolveBranchAuthorization(
  userDoc: Record<string, unknown>,
  targetBranchId?: string,
  canonicalRole: CanonicalWaiterRole = 'waiter'
): { isAuthorized: boolean; assignedBranches: string[]; effectiveBranchId: string } {
  return resolveUserBranchAccess(userDoc, targetBranchId, canonicalRole, {
    allowOwnerWide: canonicalRole === 'owner' || canonicalRole === 'super_admin',
  });
}

/**
 * Authoritative Waiter Authorization Helper.
 * Mandates:
 * 1. Cryptographic token verification.
 * 2. Live profile lookup via Admin Firestore SDK (fail-closed if missing).
 * 3. Profile active status check (rejects inactive, disabled, suspended, revoked, deleted).
 * 4. Canonical waiter role enforcement.
 * 5. Tenant isolation check.
 * 6. Branch assignment and multi-branch resolution.
 * 7. Management role enforcement when requested.
 *
 * Never trusts client-supplied actor UID, tenant ID or branch ID.
 */
export async function requireActiveWaiterContext(
  req: Pick<VercelRequest, 'headers'>,
  options: WaiterAuthOptions = {},
  deps?: AuthDependencies
): Promise<VerifiedWaiterContext> {
  const resolvedDeps = deps ?? getDefaultDeps();
  const token = extractBearerToken(req);

  // 1. Verify token
  let decoded: DecodedIdToken;
  try {
    decoded = await resolvedDeps.verifyIdToken(token, true);
  } catch (err: unknown) {
    if (err instanceof AuthError) throw err;
    const firebaseErr = err as { code?: string; message?: string };
    const code = firebaseErr?.code || '';
    if (code === 'auth/id-token-revoked' || code === 'auth/user-disabled') {
      throw new AuthError(401, 'TOKEN_REVOKED', 'Session has been revoked or disabled.');
    }
    if (code === 'auth/id-token-expired') {
      throw new AuthError(401, 'TOKEN_EXPIRED', 'Authentication token has expired.');
    }
    throw new AuthError(401, 'INVALID_TOKEN', 'Invalid or unverified authentication token.');
  }

  if (!decoded || !decoded.uid) {
    throw new AuthError(401, 'INVALID_TOKEN', 'Verified token is missing uid.');
  }

  // 2. Load live authoritative user profile (FAIL-CLOSED)
  let userDoc: Record<string, unknown> | null = null;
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

  if (!userDoc) {
    throw new AuthError(
      403,
      'USER_NOT_FOUND',
      'Authoritative employee profile not found.'
    );
  }

  // 3. Check live account status using canonical status policy
  const rawStatus = normalizeStringField(userDoc.status)?.toLowerCase() ?? 'active';
  if (!isAccountStatusAllowed(userDoc.status)) {
    throw new AuthError(
      403,
      'USER_INACTIVE',
      `Staff account is ${rawStatus}. Access denied.`
    );
  }

  // 4. Validate canonical role from live Firestore profile only (no stale claim fallback)
  const rawRole = normalizeStringField(userDoc.role) ?? '';
  const canonicalRole = canonicalizeWaiterRole(rawRole);

  if (!canonicalRole) {
    throw new AuthError(
      403,
      'INSUFFICIENT_ROLE',
      `Role '${rawRole}' does not permit Waiter system operations.`
    );
  }

  if (options.requireManagerRole) {
    if (canonicalRole !== 'manager' && canonicalRole !== 'owner' && canonicalRole !== 'super_admin') {
      throw new AuthError(
        403,
        'INSUFFICIENT_ROLE',
        'Forbidden: Operation requires Manager or Owner privileges.'
      );
    }
  }

  if (options.allowedRoles && options.allowedRoles.length > 0) {
    if (!options.allowedRoles.includes(canonicalRole)) {
      throw new AuthError(
        403,
        'INSUFFICIENT_ROLE',
        `Forbidden: Role '${canonicalRole}' is not authorized for this operation.`
      );
    }
  }

  // 5. Tenant validation (from authoritative live Firestore profile only)
  const userTenantId = normalizeStringField(userDoc.tenantId) ??
    normalizeStringField(userDoc.restaurantId);

  if (!userTenantId && canonicalRole !== 'super_admin') {
    throw new AuthError(403, 'TENANT_ACCESS_DENIED', 'Staff profile has no assigned restaurant.');
  }

  const effectiveTenantId = userTenantId || options.targetTenantId || '';

  if (options.targetTenantId) {
    const cleanTargetTenant = options.targetTenantId.trim();
    if (!isValidDocId(cleanTargetTenant)) {
      throw new AuthError(400, 'INVALID_DOCUMENT_ID' as AuthErrorCode, 'Invalid tenantId format.');
    }
    if (canonicalRole !== 'super_admin' && effectiveTenantId !== cleanTargetTenant) {
      throw new AuthError(
        403,
        'TENANT_ACCESS_DENIED',
        'Forbidden: Cross-tenant access is denied.'
      );
    }
  }

  if (!isValidDocId(effectiveTenantId)) {
    throw new AuthError(400, 'INVALID_DOCUMENT_ID' as AuthErrorCode, 'Invalid restaurant tenant identifier.');
  }

  // 6. Branch assignment & multi-branch resolution
  const branchResolution = resolveBranchAuthorization(
    userDoc,
    options.targetBranchId,
    canonicalRole
  );

  if (!branchResolution.isAuthorized) {
    throw new AuthError(
      403,
      'BRANCH_ACCESS_DENIED',
      'Forbidden: Staff member is not assigned to the requested branch.'
    );
  }

  const isMultiBranch = branchResolution.assignedBranches.length > 1 ||
    branchResolution.assignedBranches.includes('*') ||
    branchResolution.assignedBranches.includes('all');

  const displayName = normalizeStringField(userDoc.displayName) ??
    normalizeStringField(userDoc.name) ??
    normalizeStringField(decoded.name) ??
    'Staff Member';

  const email = normalizeStringField(decoded.email)?.toLowerCase() ??
    normalizeStringField(userDoc.email)?.toLowerCase() ?? null;

  return {
    waiterUid: decoded.uid,
    waiterEmail: email,
    waiterDisplayName: displayName,
    canonicalRole,
    rawRole,
    tenantId: effectiveTenantId,
    authorizedBranchId: branchResolution.effectiveBranchId,
    isMultiBranch,
    assignedBranchIds: branchResolution.assignedBranches,
    userDoc,
    decodedToken: decoded,
  };
}

export function handleWaiterAuthError(res: VercelResponse, err: unknown): VercelResponse {
  const timestamp = Date.now();
  if (err instanceof AuthError) {
    return res.status(err.statusCode).json({
      error: err.message,
      code: err.code,
      statusCode: err.statusCode,
      timestamp,
    });
  }

  if (err instanceof FirebaseAdminInitError) {
    return res.status(err.statusCode).json({
      error: 'Authentication service is unavailable.',
      code: err.code,
      statusCode: err.statusCode,
      timestamp,
    });
  }

  return sendInternalErrorResponse(
    res,
    '[waiterAuthMiddleware] Unexpected auth error',
    err,
    'Internal authentication error.',
    'INTERNAL_AUTH_ERROR',
    {
      statusCode: 500,
      timestamp,
    }
  );
}
