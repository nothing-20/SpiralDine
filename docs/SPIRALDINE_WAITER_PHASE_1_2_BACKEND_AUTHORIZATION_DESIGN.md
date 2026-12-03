# SPIRALDINE WAITER — PHASE 1.2: BACKEND SESSION AUTHORIZATION & MIDDLEWARE DESIGN

**Target Module:** `:waiter` (`com.spiraldine.waiter`)  
**Backend Scope:** Vercel Serverless Functions (`api/*`), Authentication Middleware (`api/_lib/authMiddleware.ts`)  
**Status:** Architectural Specification (Zero Modifications to Existing APIs)  

---

## 1. EXECUTIVE SUMMARY

The SpiralDine backend uses `api/_lib/authMiddleware.ts` for Bearer token verification. The token signature is validated against Google public certificates (`verifyFirebaseIdTokenDirect()`). While this approach avoids expensive Firebase Admin private key setup in serverless environments, it has a recognized vulnerability: **Firebase ID tokens are stateless JWTs valid for 1 hour**, and Google public cert verification alone does not detect token revocation or account deactivation mid-hour.

However, `authMiddleware.ts` already contains an optional parameter: `loadUserProfile: true`. When enabled, the middleware reads `/users/{uid}` from Firestore via `getAdminDb()`, verifying that the user profile exists and that `status` is not in `['inactive', 'disabled', 'suspended', 'revoked', 'deleted']`.

This document proposes a dedicated, non-breaking middleware extension: `requireActiveWaiterContext()`. It enforces real-time account status, canonical `waiter` role, tenant membership, and branch alignment on all new Waiter endpoints, with **zero risk to existing Owner and Kitchen endpoints**.

---

## 2. AUDIT OF CURRENT BACKEND AUTHENTICATION IMPLEMENTATION

### 2.1 The Token Verification Mechanism
In [authMiddleware.ts#L98-L204](file:///api/_lib/authMiddleware.ts#L98-L204):
- Extracts RSA public keys from `https://www.googleapis.com/robot/v1/metadata/x509/securetoken@system.gserviceaccount.com`.
- Caches public certs in memory for up to 1 hour (`max-age`).
- Verifies RS256 signature, `aud` (project ID), `iss`, and expiry (`exp`).
- **Limitation:** Does NOT query Firebase Auth's `checkRevoked` RPC. A revoked token still passes cryptographic verification.

### 2.2 The Firestore User Profile Verification Layer
In [authMiddleware.ts#L338-L370](file:///api/_lib/authMiddleware.ts#L338-L370):
```typescript
if (loadUserProfile) {
  userDoc = await resolvedDeps.loadUserDoc(decoded.uid);
}

const dbStatus = normalizeStringField(userDoc?.status)?.toLowerCase() ?? null;
if (dbStatus && DEFAULT_INACTIVE_STATUSES.has(dbStatus)) {
  throw new AuthError(403, 'USER_INACTIVE', 'User account is inactive or suspended.');
}
```
**Key Finding:** When `loadUserProfile: true` is set, the middleware **already fetches `/users/{uid}` directly from Firestore** and rejects suspended or disabled users with HTTP `403 USER_INACTIVE`!

---

## 3. PROPOSED NON-BREAKING WAITER MIDDLEWARE: `requireActiveWaiterContext()`

To protect all incoming Waiter mutation endpoints without modifying existing endpoints used by Owner or Kitchen, we specify a dedicated helper function to be introduced in `api/_lib/authMiddleware.ts`:

```typescript
export interface VerifiedWaiterContext extends VerifiedAuthContext {
  activeUid: string;
  activeTenantId: string;
  activeBranchId: string;
  waiterDisplayName: string;
}

/**
 * Authoritative security gate for native Waiter module mutation endpoints.
 * Guarantees that:
 * 1. Bearer token is cryptographically valid.
 * 2. User document exists at /users/{uid}.
 * 3. Status is strictly 'active' (realtime database check).
 * 4. Role is canonical 'waiter' (or 'captain', 'manager', 'owner').
 * 5. Tenant matches the requested restaurant tenant.
 * 6. Branch matches the requested dining room branch.
 */
export async function requireActiveWaiterContext(
  req: Pick<VercelRequest, 'headers'>,
  targetTenantId: string,
  targetBranchId: string,
  deps?: AuthDependencies
): Promise<VerifiedWaiterContext> {
  // 1. Enforce token verification with mandatory live profile loading
  const ctx = await verifyRequestAuth(
    req,
    {
      allowAnonymous: false,
      checkRevoked: true,
      loadUserProfile: true, // MANDATORY: forces Firestore read of /users/{uid}
    },
    deps
  );

  // 2. Enforce active status
  if (!ctx.userStatus || ctx.userStatus !== 'active') {
    throw new AuthError(403, 'USER_INACTIVE', 'Staff account is inactive or suspended.');
  }

  // 3. Enforce canonical role
  const allowedRoles = new Set(['waiter', 'captain', 'manager', 'owner', 'super_admin']);
  if (!ctx.role || !allowedRoles.has(ctx.role)) {
    throw new AuthError(
      403,
      'INSUFFICIENT_ROLE',
      `Role '${ctx.role}' is not authorized to perform waiter dining floor mutations.`
    );
  }

  // 4. Enforce tenant isolation
  const cleanTargetTenant = targetTenantId?.trim();
  if (!ctx.isSuperAdmin && (!ctx.tenantId || ctx.tenantId !== cleanTargetTenant)) {
    throw new AuthError(403, 'TENANT_ACCESS_DENIED', 'Cross-tenant access forbidden.');
  }

  // 5. Enforce branch isolation
  const cleanTargetBranch = targetBranchId?.trim();
  const isBranchPermitted =
    ctx.isSuperAdmin ||
    ctx.role === 'owner' ||
    ctx.role === 'admin' ||
    (ctx.branchId && ctx.branchId.toLowerCase() === cleanTargetBranch.toLowerCase());

  if (!isBranchPermitted) {
    throw new AuthError(
      403,
      'BRANCH_ACCESS_DENIED',
      `Staff member is not assigned to branch '${cleanTargetBranch}'. Access denied.`
    );
  }

  return {
    ...ctx,
    activeUid: ctx.uid,
    activeTenantId: ctx.tenantId || cleanTargetTenant,
    activeBranchId: cleanTargetBranch,
    waiterDisplayName: ctx.decodedToken.name || ctx.email || 'Waiter',
  };
}
```

---

## 4. ARCHITECTURAL ISOLATION & COMPATIBILITY IMPACT

| Application / Module | Current Authentication Path | Affected by Proposed Waiter Middleware? | Compatibility Status |
| :--- | :--- | :--- | :--- |
| **Owner Web Portal** | `requireRole(req, ['owner', 'admin', 'manager'])` | **NO** (Uses existing functions) | **100% PRESERVED** |
| **Kitchen App (Native Android)** | `requireRole(req, ['kitchen', 'chef', 'staff'])` | **NO** (Uses existing functions) | **100% PRESERVED** |
| **Customer QR Dining** | `requireAuthenticatedUser(req, { allowAnonymous: true })` | **NO** (Uses existing functions) | **100% PRESERVED** |
| **Waiter App (Native Android)** | `requireActiveWaiterContext(req, tenantId, branchId)` | **YES** (Target consumer) | **NEW SECURE BOUNDARY** |

---

## 5. AUDIT CONCLUSION & RECOMMENDATIONS FOR PHASE 2

1. **Zero Breaking Changes:** Central middleware can enforce complete real-time status and branch verification without altering a single line of existing Owner or Kitchen endpoints.
2. **Implementation Gate:** When implementing Phase 2 table mutations, all new routes under `/api/waiter/*` will mandate `requireActiveWaiterContext()`.
3. **No Changes in Phase 1.2:** In accordance with strict audit rules, no code in `api/` has been altered during this phase.
