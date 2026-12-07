import type { VercelRequest } from '@vercel/node';
import {
  AuthError,
  normalizeRole,
  requireTenantAccess,
  type AuthDependencies,
  type VerifiedAuthContext,
} from './authMiddleware.js';
import {
  canonicalizeWaiterRole,
  resolveBranchAuthorization,
  type CanonicalWaiterRole,
} from './waiterAuthMiddleware.js';
import { assertValidDocId } from './docIdValidator.js';

export const AUTHORIZED_BILLING_ROLES = new Set([
  'waiter',
  'captain',
  'cashier',
  'manager',
  'owner',
  'restaurant_owner',
  'admin',
  'super_admin',
]);

export interface AuthorizedBillingContext {
  authUser: VerifiedAuthContext;
  userRole: string;
  canonicalBranchRole: CanonicalWaiterRole;
  isVerifiedSuperAdmin: boolean;
  requestedBranchId: string;
  userProfile: Record<string, unknown>;
}

/**
 * Establishes strict fail-closed tenant, role, and branch authorization for all billing operations
 * before any restaurant document is read or mutated.
 */
export async function requireBillingAccess(
  req: Pick<VercelRequest, 'headers'>,
  targetTenantId: unknown,
  requestedBranchId: string | undefined,
  authDeps?: AuthDependencies
): Promise<AuthorizedBillingContext> {
  const cleanTenantId = assertValidDocId(targetTenantId, 'tenantId');
  const cleanBranch = requestedBranchId ? assertValidDocId(requestedBranchId, 'branchId') : '';

  const authUser = await requireTenantAccess(
    req,
    cleanTenantId,
    {
      allowedRoles: Array.from(AUTHORIZED_BILLING_ROLES),
      allowSuperAdmin: true,
    },
    authDeps
  );

  const userRole = normalizeRole(authUser.role);
  if (!userRole || !AUTHORIZED_BILLING_ROLES.has(userRole)) {
    throw new AuthError(
      403,
      'INSUFFICIENT_ROLE',
      `Forbidden: Role '${authUser.role || 'unassigned'}' is not authorized for billing operations.`
    );
  }

  // Super Admin bypass requires both verified super-admin flag and super_admin role.
  const isVerifiedSuperAdmin = authUser.isSuperAdmin === true && userRole === 'super_admin';

  // Defense-in-depth fail-closed tenant match for non-super-admin callers.
  if (!isVerifiedSuperAdmin) {
    if (!authUser.tenantId || authUser.tenantId !== cleanTenantId) {
      throw new AuthError(
        403,
        'TENANT_ACCESS_DENIED',
        'Forbidden: Cross-tenant billing access is strictly prohibited.'
      );
    }
  }

  // Resolve authoritative live branch profile loaded by requireTenantAccess (fail-closed)
  let userProfile: Record<string, unknown> | null = authUser.userDoc ?? null;
  if (!userProfile && authDeps?.loadUserDoc) {
    try {
      userProfile = await authDeps.loadUserDoc(authUser.uid);
    } catch {
      userProfile = null;
    }
  }
  if (!userProfile) {
    throw new AuthError(
      403,
      'USER_NOT_FOUND',
      'Authoritative staff profile could not be loaded for billing access.'
    );
  }

  const canonicalBranchRole: CanonicalWaiterRole =
    canonicalizeWaiterRole(userRole) ?? (userRole === 'cashier' ? 'waiter' : 'waiter');

  const branchTarget = cleanBranch || 'main';
  const branchAuth = resolveBranchAuthorization(userProfile, branchTarget, canonicalBranchRole);
  if (!branchAuth.isAuthorized) {
    throw new AuthError(
      403,
      'BRANCH_ACCESS_DENIED',
      `Forbidden: Staff not authorized for branch '${branchTarget}'.`
    );
  }

  return {
    authUser,
    userRole,
    canonicalBranchRole,
    isVerifiedSuperAdmin,
    requestedBranchId: branchTarget,
    userProfile,
  };
}

/**
 * Re-verifies tenant ownership and branch authorization against a loaded bill/order/table document
 * prior to returning data or applying mutations. Fails closed on any cross-tenant or cross-branch mismatch.
 */
export function assertBillingRecordScope(
  billingCtx: AuthorizedBillingContext,
  targetTenantId: string,
  record: Record<string, unknown> | undefined | null,
  recordLabel: string
): void {
  if (!record) return;

  const recordTenantId =
    (typeof record.tenantId === 'string' && record.tenantId.trim()) ||
    (typeof record.restaurantId === 'string' && record.restaurantId.trim()) ||
    '';

  if (recordTenantId && recordTenantId !== targetTenantId) {
    throw new AuthError(
      403,
      'TENANT_ACCESS_DENIED',
      `Forbidden: ${recordLabel} belongs to a different restaurant tenant.`
    );
  }

  if (billingCtx.isVerifiedSuperAdmin) return;

  const recordBranchId =
    typeof record.branchId === 'string' && record.branchId.trim() ? record.branchId.trim() : '';
  if (recordBranchId) {
    const branchCheck = resolveBranchAuthorization(
      billingCtx.userProfile,
      recordBranchId,
      billingCtx.canonicalBranchRole
    );
    if (!branchCheck.isAuthorized) {
      throw new AuthError(
        403,
        'BRANCH_ACCESS_DENIED',
        `Forbidden: Staff is not authorized for ${recordLabel} branch '${recordBranchId}'.`
      );
    }
  }
}
