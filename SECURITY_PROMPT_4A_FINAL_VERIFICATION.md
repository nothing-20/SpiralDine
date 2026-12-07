# SPIRALDINE SECURITY PROMPT 4A — FINAL READ-ONLY VERIFICATION REPORT

**Verification Date:** 2026-12-06  
**Mode:** Strictly Read-Only Verification (zero modifications to application source, `firestore.rules`, configs, tests, or dependencies)  
**Branch:** `security/firestore-access-control-fixes`  
**Expected & Verified HEAD Commit:** `ec0e27f` (`security: complete injection and API input remediation`)  
**Reports Reviewed:**
- [SECURITY_AUDIT_PROMPT_4_AUTHENTICATION_AUTHORIZATION.md](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/SECURITY_AUDIT_PROMPT_4_AUTHENTICATION_AUTHORIZATION.md)
- [SECURITY_REMEDIATION_PROMPT_4A_REPORT.md](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/SECURITY_REMEDIATION_PROMPT_4A_REPORT.md)

---

## 1. Findings Verification Status

| Finding | Summary | Verification Status | Evidence & Notes |
| :--- | :--- | :--- | :--- |
| **`P4-F01`** | Firebase token revocation, disabled/deleted-user checks, & safe emulator verification | **Verified Remediated** | `verifyFirebaseIdTokenDirect(token, checkRevoked = true, directOptions?)` validates RS256 Google X.509 signatures, timestamps (`exp`, `iat`, `auth_time`), `aud`, `iss`, and `sub`/`uid`; enforces live disabled, deleted, and `auth_time < validSinceSec` checks via Identity Toolkit (`lookupFirebaseAuthAccountByUid`) or `getAdminAuth().getUser(uid)`. `verifyEmulatorToken` fails closed (`500 AUTH_CONFIG_ERROR`) when `APP_ENV`, `VERCEL_ENV`, or `NODE_ENV` equals `'production'` or targets `spiral-restaurant-saas-v1`, validates standard claims, and checks live Auth Emulator account state when `checkRevoked = true`. `send-email` Cases 1/3/4, `special-benefits/_eligibility`, and `staffActivateHandler` all enforce `checkRevoked: true, loadUserProfile: true`. Verified by `test-remediation-4a.ts` Tests 1–7. |
| **`P4-F02`** | Live Firestore role/tenant/branch precedence & `requireBranchAccess` authorization | **Verified Remediated** | When `loadUserProfile === true`, live Firestore `users/{uid}` is authoritative: demoted, removed (`userDoc.role` missing), or deleted (`userDoc === null`) profiles never fall back to stale JWT `role`, `tenantId`, `branchId`, or `super_admin` claims. `waiterAuthMiddleware.ts` removed `decoded.role`/`decoded.tenantId` fallbacks; `billingAuth.ts` removed synthetic claim-profile fallbacks (`USER_NOT_FOUND` on missing profile). `requireBranchAccess` now verifies `ctx.isSuperAdmin && ctx.role === 'super_admin'`, blocks `'customer'` (`403 INSUFFICIENT_ROLE`), requires non-empty `targetBranchId`, and validates `assignedBranchIds` via shared `resolveUserBranchAccess`. Frontend `AuthContext.tsx` and `roleResolver.ts` prioritize live `users/{uid}` ahead of custom claims. Verified by `test-remediation-4a.ts` Tests 8–11. |
| **`P4-F03`** | Account lifecycle status enforcement & onboarding preservation | **Verified Remediated** | Canonical `ACTIVE_ACCOUNT_STATUSES` (`'active'`, `'approved'`), `BLOCKED_ACCOUNT_STATUSES`, and `isAccountStatusAllowed` enforced uniformly across `authMiddleware.ts`, `waiterAuthMiddleware.ts`, `orders/create.ts`, `send-email.ts`, `special-benefits/_eligibility.ts`, `staffActivateHandler.ts`, and `owner/customers.ts`. Pending (`pending_approval`, `pending_review`), `rejected`, `more_info_required`, `suspended`, `disabled`, `revoked`, `deleted`, `inactive`, and arbitrary unrecognized statuses fail closed (`403 USER_INACTIVE`). `send-email.ts` Case 5 (`admin_registration`) passes `allowPendingApproval: true` while verifying application ownership so legitimate `signUpOwner` notifications remain operational. Frontend `normalizeAccountStatus`, `AuthContext.tsx`, `ProtectedRoute.tsx`, `AdminGuard.tsx`, and `WorkspaceGuard.tsx` preserve true account statuses and block non-active users. Verified by `test-remediation-4a.ts` Tests 12–16. |

---

## 2. Token Verification Coverage & `loadUserProfile: false` Inspection

A search across all files in `api/` (`api/**/*.ts`) confirmed:

- **Privileged & Operational Authenticated Endpoints Using `loadUserProfile: true`:**
  - `api/super-admin/review-application.ts` (`requireSuperAdmin`)
  - `api/special-benefits/admin.ts` (`requireSuperAdmin`)
  - `api/send-email.ts` Case 6 (`requireSuperAdmin`), Cases 1/3/4/5 (`requireNonAnonymousUser(..., { checkRevoked: true, loadUserProfile: true, ... })`), Case 2 (`requireAuthenticatedUser(..., { allowAnonymous: false, checkRevoked: true, loadUserProfile: true })`)
  - `api/owner/customers.ts` (`requireAuthenticatedUser(..., { allowAnonymous: false, checkRevoked: true, loadUserProfile: true })`)
  - `api/special-benefits/_eligibility.ts` (`requireAuthenticatedUser(..., { allowAnonymous: false, checkRevoked: true, loadUserProfile: true, allowCachedRevocation: true })`)
  - `api/_lib/staffActivateHandler.ts` (`requireAuthenticatedUser(..., { allowAnonymous: false, checkRevoked: true, loadUserProfile: true })`)
  - `api/_lib/payments/paymentAuthorization.ts` (`requireAuthenticatedUser(..., { allowAnonymous: true, checkRevoked: true, loadUserProfile: true })`, invoked by `api/payments/create-order.ts` and `api/payments/verify.ts` POST)
  - `api/send-staff-invitation.ts` (`requireTenantAccess`)
  - `api/_orders/[id]/cancel.ts`, `items/bulk-status.ts`, `items/[itemId]/status.ts`, `kot/reprint.ts` (`requireTenantAccess`)
  - `api/_waiter/billing/{generate,settle,split}.ts` (`requireBillingAccess` → `requireTenantAccess`)
  - All `api/_waiter/{menu,service,shift,tables}/*.ts` routes (`requireActiveWaiterContext`, which verifies token with `checkRevoked: true` and loads live `users/{uid}` fail-closed)

- **Call Sites / Endpoints with `loadUserProfile: false`:**
  - **`api/orders/create.ts:292-296`** calls `requireAuthenticatedUser(req, { allowAnonymous: true, checkRevoked: true, allowCachedRevocation: true }, authDeps)` (which leaves `loadUserProfile` at its default `false` inside `verifyRequestAuth`).
    - **Compensating Control:** Because `orders/create.ts` supports anonymous QR diners (`allowAnonymous: true`), it immediately queries `firestore.collection('users').doc(authUser.uid).get()` directly for non-anonymous callers (`L313-314`), rejects blocked statuses via `isAccountStatusAllowed(userData.status)` (`403 USER_INACTIVE`), verifies live `userData.role` and `tenantId`/`branchId`, and requires strict conjunction `authUser.isSuperAdmin === true && normalizedUserRole === 'super_admin'`.
    - **Residual Note:** If a non-anonymous customer lacks a `users/{uid}` doc altogether (e.g., profile only in `customers/{uid}`), `orders/create.ts` treats `isStaffCaller = false` cleanly (`uid`-matched customer path only), whereas a hypothetical suspended customer whose status existed solely on `customers/{uid}` (without `users/{uid}`) would not be blocked by `users/{uid}`.
  - **Library Defaults:** `verifyRequestAuth`, `requireAuthenticatedUser`, and `requireNonAnonymousUser` (`api/_lib/authMiddleware.ts`) default `loadUserProfile = false` when called directly without options; no current production endpoint omits `loadUserProfile: true` on non-anonymous routes.
  - **Deprecated Helper Confirmed Dead:** `api/_lib/firebaseServer.ts` (`ensureServerAuth`) unconditionally throws an error directing callers to Admin SDK.

---

## 3. Revocation Cache (`allowCachedRevocation: true`) Safety Inspection

A global search across `api/` verified **exact count = 2** `allowCachedRevocation: true` call sites:

| Call Site | Route Purpose | Justification & Guardrails |
| :--- | :--- | :--- |
| `api/orders/create.ts:294` | High-throughput QR diner & POS order placement | Avoids repeated Google Identity Toolkit `accounts:lookup` calls during rapid order/cart bursts; anonymous diners bypass lookup completely; non-anonymous callers still read live `firestore.collection('users').doc(uid)` (`status`, `role`, `tenantId`, `branchId`) uncached on every request. |
| `api/special-benefits/_eligibility.ts:50` | Real-time cart checkout benefit preview | Avoids per-keystroke Identity Toolkit round-trips during checkout calculation; `loadUserProfile: true` still reads live `users/{uid}` uncached on every call. |

**Verified Cache Properties:**
- **Zero Bypass on Privileged Routes:** `requireSuperAdmin`, `requireTenantAccess`, `requireBranchAccess`, `requireBillingAccess`, `requireActiveWaiterContext`, `authorizePaymentActor`, `owner/customers.ts`, `staffActivateHandler.ts`, `send-staff-invitation.ts`, `send-email.ts`, and `api/_orders/[id]/*` **never** enable `allowCachedRevocation` (cache is bypassed, 0ms revocation latency).
- **Maximum Revocation Delay:** **15 seconds** (`REVOCATION_CACHE_TTL_MS = 15_000`, bounded at `MAX_REVOCATION_CACHE_ENTRIES = 1000`) applies **only** to `api/orders/create.ts` and `api/special-benefits/_eligibility.ts` when an external Firebase Auth session revocation (`revokeRefreshTokens` / Auth `disabled = true`) occurs after a recent prior check within 15s. Firestore `users/{uid}.status` deactivation, role demotion/removal, and branch reassignments still apply **immediately (0ms)** on every request because Firestore profile lookups are never cached.
- **Negative Non-Caching:** Disabled (`disabled: true`), deleted (`null`), or failed Auth state lookups are never stored as valid cache entries and trigger immediate `authRevocationStateCache.delete(cacheKey)`.
- **`invalidateAuthRevocationCache` Usage:** Exported and unit-tested in `scripts/test-remediation-4a.ts`, though **not currently invoked** in `api/super-admin/review-application.ts` or any other route (note: `review-application.ts` updates Firestore `users/{uid}.status` rather than calling `revokeRefreshTokens`, so its status blocks apply immediately without waiting on the Auth cache; any future endpoint that revokes Auth tokens should call `invalidateAuthRevocationCache(uid)`).

---

## 4. Cross-Remediation Review (Prompt 1, 2, & 3 Controls Preserved)

Checked all interactions with earlier remediations:
1. **Order Idempotency & Customer Ownership (`P3-F02`, `api/orders/create.ts:516-590`):** Preserved. Idempotency replay (`checkIdempotency`), `payloadHash` comparison, and existing-order ownership checks (`canAccessExistingOrder` — denying anonymous/cross-customer IDOR with `409`) are unaffected; staff attribution additionally gained `isAccountStatusAllowed` blocking unapproved/rejected staff.
2. **Billing Tenant & Branch Isolation (`P3-F01`, `api/_lib/billingAuth.ts`, `api/_waiter/billing/*`):** Preserved and strengthened. `requireBillingAccess` still validates `tenantId`/`branchId` via `assertValidDocId`, invokes `assertBillingRecordScope`, and now fails closed (`403 USER_NOT_FOUND`) if `userProfile` is absent rather than falling back to claim fields.
3. **Special-Benefits Eligibility (`api/special-benefits/_eligibility.ts`):** Preserved. Still derives phone/email strictly from `decodedToken` and validates optional `tenantId` (`assertValidDocId` / `validateDocIdOrSend400`) and finite `subtotal`, while now enforcing `checkRevoked: true, loadUserProfile: true` cleanly with the 15s cache.
4. **Owner Registration & Onboarding (`src/shared/firebase/auth.ts` `signUpOwner` → `api/send-email.ts` Case 5):** Preserved. Verified `admin_registration` passes `allowPendingApproval: true` so newly registered `pending_approval` restaurant owners can still dispatch admin onboarding alerts for their own pending application (`403` for customers, cross-owners, or `rejected`/`suspended` accounts).

---

## 5. Executed Test Commands & Exact Results

All verification commands below were executed during this read-only audit with zero failures on in-scope suites (one documented pre-existing out-of-scope failure under `P4-F09` in `test-wave2a-auth-hardening.mjs`):

| Command | Exit Code | Exact Result |
| :--- | :--- | :--- |
| `npx tsc --noEmit` | `0` | Passed cleanly with zero TypeScript errors. |
| `npx tsx scripts/test-remediation-4a.ts` | `0` | **16 passed, 0 failed** (Prompt 4A token verification, revocation, disabled/deleted, caching, emulator safety, demotion/removal, stale `super_admin`, single/multi-branch `assignedBranchIds`, pending/rejected/suspended/disabled/revoked/deleted status blocking, `AuthContext` status preservation, email & customer workflows). |
| `npx tsx scripts/test-remediation-3a.ts` | `0` | **16 / 16 PASSED** (Prompt 3A billing tenant/branch isolation, order IDOR, docId validation). |
| `npx tsx scripts/test-remediation-3b.ts` | `0` | **19 passed, 0 failed** (Prompt 3B email auth/type safety, numeric/date bounds, receipt escaping, 500 error masking, redirect validation). |
| `npx tsx scripts/test-waiter-security-foundation.ts` | `0` | **16 of 16 PASSED**. |
| `npx tsx scripts/test-waiter-orders.ts` | `0` | **14 / 14 PASSED**. |
| `npx tsx scripts/test-waiter-billing.ts` | `0` | **16 PASSED, 0 FAILED**. |
| `npx tsx scripts/test-waiter-menu.ts` | `0` | **7 Passed, 0 Failed**. |
| `npx tsx scripts/test-waiter-mutations-remediation.ts` | `0` | **24 / 24 PASSED**. |
| `npx tsx scripts/test-waiter-service-alerts.ts` | `0` | **30 passed, 0 failed**. |
| `npx tsx scripts/test-waiter-shift-management.ts` | `0` | **44 passed, 0 failed**. |
| `npx tsx scripts/test-custom-password-reset.ts` | `0` | **16 / 16 PASSED**. |
| `node scripts/test-super-admin-auth.js` | `0` | **ALL AUTHORIZATION & ROUTE GUARD TESTS PASSED**. |
| `node scripts/test-wave2a-auth-hardening.mjs` | `1` | **27 passed, 1 failed**: pre-existing out-of-scope failure at `test-wave2a-auth-hardening.mjs:517` (`/api/send-staff-invitation` returns `400 Missing required tenantId.` before `401` `Authorization` check — already tracked under **`P4-F09`**). |
| `powershell -ExecutionPolicy Bypass -File scripts\run-emulator-test.ps1` | `0` | **49 PASSED, 0 FAILED** in live Firestore Emulator (`test-phase8-security-regression.js`). |
| `npx vite build` | `0` | Production frontend bundle built cleanly (`built in 13.04s`; non-blocking chunk size warning `> 500 kB`). |

---

## 6. Remaining Concerns & Open Findings (Out of Prompt 4A Scope)

1. **Out-of-Scope Prompt 4 Findings (`P4-F04` – `P4-F10`):** Remain open in [SECURITY_AUDIT_PROMPT_4_AUTHENTICATION_AUTHORIZATION.md](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/SECURITY_AUDIT_PROMPT_4_AUTHENTICATION_AUTHORIZATION.md) (`functions/src/index.ts`, `supportTickets` cross-tenant Firestore rules, `_orders/[id]/*` branch checks, Android missing Bearer tokens & default Waiter PIN `"1234"`, `staffActivateHandler` expiry/email fallback, `_setup.ts` rate limit, `send-staff-invitation` `400`-before-`401` ordering (`P4-F09`), and `firestore.rules` 1000-expression limit in `test-p0a-firestore-security.mjs` (`P4-F10`)).
2. **Cache Invalidation Wiring Note:** Future endpoints calling Admin Auth `revokeRefreshTokens` or disabling users should call `invalidateAuthRevocationCache(uid)` so even the two 15-second opt-in cached read/order endpoints clear immediately.

---

## 7. Git State & Read-Only Integrity Attestation

- **Branch:** `security/firestore-access-control-fixes`
- **HEAD Commit:** `ec0e27f` (`security: complete injection and API input remediation`)
- **Working Tree:** Matches Prompt 4A deliverable state exactly (`16` modified files from Prompt 4A, `scripts/test-remediation-4a.ts`, `SECURITY_AUDIT_PROMPT_4_AUTHENTICATION_AUTHORIZATION.md`, `SECURITY_REMEDIATION_PROMPT_4A_REPORT.md`, and this new `SECURITY_PROMPT_4A_FINAL_VERIFICATION.md`).
- **Attestation:** Zero source files, `firestore.rules`, configs, tests, or dependencies were modified during this verification, and zero commits, pushes, merges, or deployments occurred.
