# SPIRALDINE SECURITY REMEDIATION REPORT — PROMPT 4A
## Authentication and Role Authorization Hardening (`P4-F01`, `P4-F02`, `P4-F03`)

**Date:** 2026-12-06  
**Branch:** `security/firestore-access-control-fixes`  
**Preserved Baseline Commit:** `ec0e27f` (`security: complete injection and API input remediation`)  
**Scope:** Strictly `P4-F01`, `P4-F02`, and `P4-F03` only (`P4-F04` through `P4-F10` untouched; `firestore.rules` untouched)  

---

## 1. Findings Addressed & Behavioral Changes

### P4-F01: Firebase Token Revocation, Disabled-User Checks, Caching, & Safe Emulator Isolation
- **Files Changed:**
  - `api/_lib/firebaseAdminAuth.ts`
  - `api/_lib/authMiddleware.ts`
  - `api/send-email.ts`
  - `api/special-benefits/_eligibility.ts`
  - `api/_lib/staffActivateHandler.ts`
  - `api/orders/create.ts`
- **Before:**
  - `verifyFirebaseIdTokenDirect(token, _checkRevoked = false)` accepted `_checkRevoked` without ever querying Firebase Auth (`tokensValidAfterTime`/`validSince` or `disabled`). Revoked tokens and disabled/deleted Firebase Auth users remained valid until JWT `exp`.
  - Setting `process.env.FIREBASE_AUTH_EMULATOR_HOST` caused `verifyFirebaseIdTokenDirect` to return decoded JWT payloads immediately before validating `exp`, `iat`, `auth_time`, `aud`, `iss`, `sub`, or production environment restrictions.
  - `send-email.ts` Cases 1 (`welcome`), 3 (`order_confirmation`), and 4 (`reservation`) called `requireNonAnonymousUser(req, {})` with `loadUserProfile: false`; `special-benefits/_eligibility.ts` used `checkRevoked: false, loadUserProfile: false`.
  - `getGoogleAccessToken` in `firebaseAdminAuth.ts` re-signed JWT assertions and called Google OAuth2 on every request.
- **After:**
  - `verifyFirebaseIdTokenDirect(token, checkRevoked = true, directOptions?)` defaults to `checkRevoked = true`, validates RS256 Google X.509 signatures and standard claims (`validateStandardTokenClaims`), and checks live account state via Identity Toolkit `accounts:lookup` (`lookupFirebaseAuthAccountByUid`) or `getAdminAuth().getUser(uid)` fallback (`TOKEN_REVOKED` returned when account is deleted, `disabled === true`, or `auth_time < validSinceSec`; fails closed `503 AUTH_CONFIG_ERROR` when Auth lookup/credentials are unavailable).
  - Emulator token parsing is isolated into `verifyEmulatorToken(...)`: fails closed (`500 AUTH_CONFIG_ERROR`) if `APP_ENV`, `VERCEL_ENV`, or `NODE_ENV` is `'production'` or if the project ID targets production (`spiral-restaurant-saas-v1`); always enforces `exp`, `iat`, `auth_time`, `aud`, `iss`, `sub`/`uid`; and checks live Auth Emulator state (`lookupEmulatorAuthAccountByUid`) whenever `checkRevoked = true`.
  - **Documented Caching Strategy:** `getGoogleAccessToken` caches service-account OAuth2 bearer tokens up to `expires_in - 120s`; Google X.509 certs cache via HTTP `Cache-Control: max-age`; `authRevocationStateCache` provides an opt-in 15-second (`15_000ms`), bounded (`1000`-entry) positive-only cache when `allowCachedRevocation: true` (used on high-frequency paths like `special-benefits/eligibility` and `orders/create`), while `requireSuperAdmin`, `requireTenantAccess`, `requireBillingAccess`, and direct `checkRevoked: true` calls bypass cache (`allowCachedRevocation: false`) and `invalidateAuthRevocationCache(uid?)` purges entries synchronously.
  - `send-email.ts` Cases 1, 3, and 4 now enforce `{ checkRevoked: true, loadUserProfile: true }`; `special-benefits/_eligibility.ts` enforces `{ allowAnonymous: false, checkRevoked: true, loadUserProfile: true, allowCachedRevocation: true }`; `staffActivateHandler.ts` enforces `{ allowAnonymous: false, checkRevoked: true, loadUserProfile: true }`.

---

### P4-F02: Authoritative Live Role/Tenant Precedence & `requireBranchAccess` Hardening
- **Files Changed:**
  - `api/_lib/authMiddleware.ts`
  - `api/_lib/waiterAuthMiddleware.ts`
  - `api/_lib/billingAuth.ts`
  - `api/_lib/payments/paymentAuthorization.ts`
  - `api/owner/customers.ts`
  - `src/shared/services/AuthContext.tsx`
  - `src/shared/services/roleResolver.ts`
- **Before:**
  - `verifyRequestAuth` gave JWT custom claims precedence over Firestore `users/{uid}` (`claimRole ?? dbRole`, `claimTenantId ?? dbTenantId`, `claimBranchId ?? dbBranchId`, `isSuperAdmin = claimSuperAdmin || dbRole === 'super_admin'`).
  - Removing `role` in Firestore or deleting `users/{uid}` fell back to stale token claims; `waiterAuthMiddleware.ts` fell back to `decoded.role` / `decoded.tenantId`; `billingAuth.ts` built a synthetic `userProfile` from claims when missing.
  - `requireBranchAccess` granted tenant-wide bypass via `if (ctx.isSuperAdmin)` without checking `ctx.role === 'super_admin'`, ignored `assignedBranchIds`, and did not block `customer` roles explicitly.
  - `AuthContext.tsx` and `roleResolver.ts` elevated stale `super_admin` JWT claims ahead of live `users/{uid}` records.
- **After:**
  - When `loadUserProfile === true` (enforced by `requireSuperAdmin`, `requireRole`, `requireTenantAccess`, `requireBranchAccess`, `requireBillingAccess`, `owner/customers`, `send-email`, `orders/create`, etc.), live Firestore `users/{uid}` is strictly authoritative: stale JWT custom claims **never** grant `role`, `tenantId`, `branchId`, `assignedBranchIds`, or `isSuperAdmin` when `userDoc` exists or is missing/deleted (`role === null`, `isSuperAdmin === false`). Missing `userDoc` fails closed (`403 USER_NOT_FOUND`) in `requireRole`, `requireTenantAccess`, `requireBranchAccess`, and `billingAuth`.
  - Shared `extractAssignedBranches` and `resolveUserBranchAccess` unify single-branch (`branchId`/`assignedBranchId`), multi-branch (`assignedBranchIds`/`branchIds`), universal `'all'`, and `allowOwnerWide` policy across both `authMiddleware.ts` (`requireBranchAccess`) and `waiterAuthMiddleware.ts` (`resolveBranchAuthorization`).
  - `requireBranchAccess` now requires `ctx.isSuperAdmin && ctx.role === 'super_admin'` for super-admin bypass, rejects `'customer'` (`403 INSUFFICIENT_ROLE`), requires non-empty `targetBranchId`, and supports multi-branch `assignedBranchIds`.
  - `authorizePaymentActor`, `owner/customers.ts`, and `send-email.ts` require strict conjunction `authUser.isSuperAdmin === true && role === 'super_admin'`.
  - `roleResolver.ts` and `AuthContext.tsx` now read Firestore `users/{uid}` **before** claims and never allow stale `super_admin` claims to override a demoted/removed Firestore profile.

---

### P4-F03: Account Lifecycle Status Enforcement & Onboarding Preservation
- **Files Changed:**
  - `api/_lib/authMiddleware.ts`
  - `api/_lib/waiterAuthMiddleware.ts`
  - `api/orders/create.ts`
  - `api/send-email.ts`
  - `src/shared/domain/users/types.ts`
  - `src/shared/services/roleResolver.ts`
  - `src/shared/services/AuthContext.tsx`
  - `src/routes/ProtectedRoute.tsx`
  - `src/routes/AdminGuard.tsx`
  - `src/routes/WorkspaceGuard.tsx`
- **Before:**
  - `DEFAULT_INACTIVE_STATUSES` (`authMiddleware.ts`), `INACTIVE_STATUSES` (`waiterAuthMiddleware.ts`), and `orders/create.ts` only blocked `inactive`, `disabled`, `suspended`, `revoked`, and `deleted` — allowing `pending_approval`, `rejected`, `more_info_required`, and arbitrary unrecognized statuses to access tenant, billing, waiter, CRM, email, and staff order APIs.
  - `AuthContext.tsx` mapped `'suspended'`, `'disabled'`, `'revoked'`, and `'deleted'` profiles to `'active'`, and `WorkspaceGuard.tsx` let suspended/inactive owners bypass `WorkspaceContext` errors via `if (isOwner) return <Outlet />`.
- **After:**
  - `authMiddleware.ts` defines canonical `ACTIVE_ACCOUNT_STATUSES` (`'active'`, `'approved'`), `BLOCKED_ACCOUNT_STATUSES` (`'inactive'`, `'disabled'`, `'suspended'`, `'revoked'`, `'deleted'`, `'rejected'`, `'more_info_required'`, `'pending_approval'`, `'pending_review'`, `'blocked'`, `'terminated'`), and `isAccountStatusAllowed(rawStatus, options)`. All unknown/non-active statuses fail closed (`403 USER_INACTIVE`).
  - `waiterAuthMiddleware.ts` and `orders/create.ts` consume the canonical `isAccountStatusAllowed` / `BLOCKED_ACCOUNT_STATUSES` policy (`orders/create.ts` returns `403 USER_INACTIVE` for suspended/pending/rejected non-anonymous accounts).
  - **Preserved Onboarding Workflow:** `send-email.ts` Case 5 (`admin_registration`) passes `allowPendingApproval: true` while verifying application ownership so `signUpOwner` onboarding continues dispatching admin registration alerts for `pending_approval` applicants, while `rejected`, `more_info_required`, `suspended`, `disabled`, `revoked`, and `deleted` remain strictly blocked.
  - Frontend `AuthContext.tsx` + `roleResolver.ts` preserve all status values cleanly (`normalizeAccountStatus`), and `ProtectedRoute.tsx`, `AdminGuard.tsx`, and `WorkspaceGuard.tsx` block non-active/suspended/rejected/pending accounts across UI routes (including `isOwner` guard paths).

---

## 2. Exact Files Changed / Added

### Modified Tracked Files (16)
1. `api/_lib/authMiddleware.ts`
2. `api/_lib/billingAuth.ts`
3. `api/_lib/firebaseAdminAuth.ts`
4. `api/_lib/payments/paymentAuthorization.ts`
5. `api/_lib/staffActivateHandler.ts`
6. `api/_lib/waiterAuthMiddleware.ts`
7. `api/orders/create.ts`
8. `api/owner/customers.ts`
9. `api/send-email.ts`
10. `api/special-benefits/_eligibility.ts`
11. `src/routes/AdminGuard.tsx`
12. `src/routes/ProtectedRoute.tsx`
13. `src/routes/WorkspaceGuard.tsx`
14. `src/shared/domain/users/types.ts`
15. `src/shared/services/AuthContext.tsx`
16. `src/shared/services/roleResolver.ts`

### Added Test File (1)
- `scripts/test-remediation-4a.ts` (16 automated cases covering all Prompt 4A requirements)

---

## 3. Verification Commands & Exact Observed Results (Post-Final Edit)

| Command | Outcome | Exact Cases Passed / Failed / Skipped |
| :--- | :--- | :--- |
| `npx tsc --noEmit` | Exit `0` | TypeScript compilation succeeded with zero errors. |
| `npx tsx scripts/test-remediation-4a.ts` | Exit `0` | **16 passed, 0 failed**: valid RS256 active user, expired token (`TOKEN_EXPIRED`), revoked token (`TOKEN_REVOKED`), disabled & deleted Auth user, invalid/tampered/bad-kid/alg-none tokens, revocation cache hit & bypass, emulator safety (blocks production env/project & rejects expired/revoked emulator tokens), owner demotion, owner role removal/deleted doc, stale `super_admin` claims & invalid super-admin context, single-branch cross-branch denial & multi-branch `assignedBranchIds` authorization, pending/rejected/more_info/suspended/disabled/revoked/deleted denial, `AuthContext` status preservation, `send-email` Cases 1/3/4/5 enforcement, approved owner + customer + onboarding workflows. |
| `npx tsx scripts/test-remediation-3a.ts` | Exit `0` | **16 / 16 PASSED** (Prompt 3A billing isolation, duplicate `orderId` IDOR, docId validation). |
| `npx tsx scripts/test-remediation-3b.ts` | Exit `0` | **19 passed, 0 failed** (Prompt 3B email auth/type safety, numeric/date sanitization, receipt HTML escaping, error masking, redirect validation). |
| `npx tsx scripts/test-waiter-security-foundation.ts` | Exit `0` | **16 of 16 PASSED**. |
| `npx tsx scripts/test-waiter-orders.ts` | Exit `0` | **14 / 14 PASSED**. |
| `npx tsx scripts/test-waiter-billing.ts` | Exit `0` | **16 PASSED, 0 FAILED**. |
| `npx tsx scripts/test-waiter-menu.ts` | Exit `0` | **7 Passed, 0 Failed**. |
| `npx tsx scripts/test-waiter-mutations-remediation.ts` | Exit `0` | **24 / 24 PASSED**. |
| `npx tsx scripts/test-waiter-service-alerts.ts` | Exit `0` | **30 passed, 0 failed**. |
| `npx tsx scripts/test-waiter-shift-management.ts` | Exit `0` | **44 passed, 0 failed**. |
| `npx tsx scripts/test-custom-password-reset.ts` | Exit `0` | **16 / 16 PASSED**. |
| `node scripts/test-super-admin-auth.js` | Exit `0` | **All routing & AdminGuard checks PASSED**. |
| `node scripts/test-wave2a-auth-hardening.mjs` | Exit `1` | **27 passed, 1 failed**: pre-existing out-of-scope failure on `/api/send-staff-invitation` (`400 !== 401`, documented as `P4-F09`). |
| `powershell -ExecutionPolicy Bypass -File scripts\run-emulator-test.ps1` | Exit `0` | **49 PASSED, 0 FAILED** in live Firestore Emulator (`test-phase8-security-regression.js`). |
| `npx vite build` | Exit `0` | Production frontend bundle built cleanly (`built in 13.35s`). |

---

## 4. Remaining Vulnerabilities (Explicitly Out of Prompt 4A Scope)

The remaining findings from [SECURITY_AUDIT_PROMPT_4_AUTHENTICATION_AUTHORIZATION.md](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/SECURITY_AUDIT_PROMPT_4_AUTHENTICATION_AUTHORIZATION.md) (`P4-F04` through `P4-F10`) remain open for subsequent Prompt 4 remediation stages:
- `P4-F04` (`functions/src/index.ts` unauthenticated legacy Cloud Functions)
- `P4-F05` (`firestore.rules` cross-tenant `supportTickets` access)
- `P4-F06` (`api/_orders/[id]/*` branch isolation & `cancel.ts` role alias gap)
- `P4-F07` (`firestore.rules` anonymous `systemSettings` read, direct `status: 'active'` tenant creation, `WorkspaceContext` owner self-heal)
- `P4-F08` (Android Customer/Owner missing Bearer headers, Customer sign-out cleanup, Waiter default PIN `"1234"`)
- `P4-F09` (`staffActivateHandler` missing expiry/email-only fallback, `super-admin/_setup` rate limit, `send-staff-invitation` 400-before-401 ordering)
- `P4-F10` (`firestore.rules` 1000-expression evaluation cap in `test-p0a-firestore-security.mjs`)

---

## 5. Git Status Snapshot

- **Branch:** `security/firestore-access-control-fixes`
- **HEAD Commit:** `ec0e27f` (`security: complete injection and API input remediation`) — preserved untouched
- **Working Tree:** 16 modified tracked files (`api/` and `src/`), plus untracked `SECURITY_AUDIT_PROMPT_4_AUTHENTICATION_AUTHORIZATION.md`, `scripts/test-remediation-4a.ts`, and `SECURITY_REMEDIATION_PROMPT_4A_REPORT.md`
- **Commits / Pushes / Merges / Deployments:** None.
