# SPIRALDINE CYBERSECURITY AUDIT — PROMPT 4 OF 12
## Authentication and Authorization Deep Security Assessment

**Audit Date:** 2026-12-05  
**Mode:** Strictly Read-Only Audit (zero modifications to application code, `firestore.rules`, or configs)  
**Git Branch:** `security/firestore-access-control-fixes`  
**Verified Baseline Commit:** `ec0e27f` (`security: complete injection and API input remediation`)  

---

## 1. Executive Summary

Prior remediation waves (`d6c6976`, `ec0e27f`) introduced solid authentication middleware primitives (`api/_lib/authMiddleware.ts`, `api/_lib/waiterAuthMiddleware.ts`, `api/_lib/billingAuth.ts`, `api/_lib/payments/paymentAuthorization.ts`), server-mediated staff activation (`api/_lib/staffActivateHandler.ts`), and strengthened cross-tenant Firestore rules. However, deep authentication and authorization inspection plus live emulator/PoC execution identified **10 actionable findings** (`4 High` — one reaching `Critical` if legacy Cloud Functions remain deployed — `5 Medium`, and `1 Operational/High Rules Complexity Failure`):

1. **P4-F01 (High):** `verifyFirebaseIdTokenDirect` accepts `_checkRevoked` but never verifies token revocation (`tokensValidAfterTime`) or Firebase Auth `disabled`/deleted status, and `FIREBASE_AUTH_EMULATOR_HOST` skips all signature and claim verification.
2. **P4-F02 (High):** Stale JWT custom claims override live Firestore `users/{uid}` `role`, `tenantId`, `branchId`, and `super_admin` demotions in `verifyRequestAuth`, `AuthContext.tsx`, and `roleResolver.ts`; `requireBranchAccess` also skips branch checks for claim-only `super_admin` without checking `role === 'super_admin'`.
3. **P4-F03 (High):** `pending_approval`, `rejected`, and `more_info_required` restaurant owners pass backend API authorization middleware (`DEFAULT_INACTIVE_STATUSES` / `INACTIVE_STATUSES` / `orders/create.ts` omit them), while Web `AuthContext.tsx` coerces `'suspended'`, `'disabled'`, `'revoked'`, and `'deleted'` accounts to `'active'`.
4. **P4-F04 (High / Critical if deployed):** Legacy Firebase Cloud Functions in `functions/src/index.ts` contain 6 unauthenticated callables (`sendWelcomeEmail`, `sendOrderConfirmation`, `sendReservationConfirmation`, `sendInvoiceEmail`, `sendPasswordResetEmail`, `createValidatedOrder`) and `sendStaffInvitation` with no role/tenant check.
5. **P4-F05 (High):** `firestore.rules` `supportTickets` rule allows cross-tenant read and update by any user holding an operational/owner role in `users/{uid}` without `tenantId` matching, `isActiveUserStatus`, or `!isAnonymousAuth` checks — exploitable even by self-registered `pending_approval` accounts (verified live in Firestore Emulator).
6. **P4-F06 (Medium):** Order & KOT mutation routes (`api/_orders/[id]/cancel.ts`, `items/bulk-status.ts`, `items/[itemId]/status.ts`, `kot/reprint.ts`) enforce tenant isolation only and omit branch-level checks; `cancel.ts` lets `'server'`/`'staff'`/`'cashier'`/`'chef'` cancel `SERVED`/`COMPLETED` orders, and `kot/reprint.ts` trusts `authCtx.branchId` instead of order branch.
7. **P4-F07 (Medium):** Over-permissive Firestore Rules & Web Workspace fallback: anonymous guests can read `systemSettings/*` (including `platformAdminLock`), non-anonymous users can directly create `tenants/{id}` with `status: 'active'` bypassing super-admin approval (both verified in Emulator), and Web `WorkspaceContext.tsx` synthesizes an active in-memory tenant for owners when missing.
8. **P4-F08 (Medium):** Android Auth Integration & Session Gaps: Customer `PaymentRepository.kt` and Owner `OwnerRepository.kt` (`sendInvoiceEmail`) omit `Authorization: Bearer <idToken>` on protected Vercel endpoints (`401` guarantee); Customer `MainActivity.kt` `onSignOut` omits local dining/favorites/FCM state cleanup; Waiter `PinLockStateMachine` uses default demo PIN `"1234"` before enrollment.
9. **P4-F09 (Medium):** Lifecycle & Ordering Weaknesses: `staffActivateHandler.ts` treats missing `expiresAt` as non-expiring and falls back to email-only matching when `invitationToken` is blank/null; `super-admin/_setup.ts` lacks rate limiting on `POST` setup-secret checks; `send-staff-invitation.ts` validates `req.body.tenantId` (`400`) before checking `Authorization` (`401`).
10. **P4-F10 (High / Operational):** `firestore.rules` hits Firebase's 1000-expression evaluation ceiling on protected restaurant order/bill operations during `scripts/test-p0a-firestore-security.mjs`, causing legitimate waiter/staff reads and updates (`REG-02`, `REG-03`, `REG-04`) to fail with `PERMISSION_DENIED`.

---

## 2. Authentication & Authorization Architecture Overview

| Layer | Token / Identity Verification | Profile / Role Source of Truth | Enforcement Guard / Boundary |
| :--- | :--- | :--- | :--- |
| **Vercel Serverless APIs (`api/`)** | RS256/Google X.509 signature + `iss`/`aud`/`exp` via `verifyFirebaseIdTokenDirect` (`api/_lib/authMiddleware.ts`) | Merged: JWT custom claims override Firestore `users/{uid}` (vulnerability `P4-F02`) | `requireAuthenticatedUser`, `requireTenantAccess`, `requireBranchAccess`, `requireSuperAdmin`, `requireActiveWaiterContext`, `requireBillingAccess`, `authorizePaymentActor` |
| **Legacy Cloud Functions (`functions/src/index.ts`)** | `context.auth` omitted on 6 functions; present only on `sendStaffInvitation` | No Firestore `users/{uid}` or role check | Unprotected HTTP callables in source (`P4-F04`) |
| **Cloud Firestore (`firestore.rules`)** | Firebase Auth `request.auth.uid` + provider (`anonymous` vs authenticated) | `users/{uid}` lookup (`getUserData()`) + `request.auth.token` claims | Per-collection `allow read/create/update/delete` rules |
| **Web Frontend (`src/`)** | Firebase Client SDK `onAuthStateChanged` (`AuthContext.tsx`, `roleResolver.ts`) | Token claims for `super_admin`, else `users/{uid}` (masks `suspended`/`disabled` to `'active'`) | UI-only route guards: `ProtectedRoute`, `AdminGuard`, `WorkspaceGuard` |
| **Android Apps (`android/`)** | Firebase Auth Android SDK (`app`, `customer`, `kitchen`, `owner`, `waiter`) | Firestore `users/{uid}` / staff docs / Custom Claims | `AuthenticatedApiClient` (Waiter only); missing Bearer headers in Customer payments & Owner invoice email (`P4-F08`) |

---

## 3. Role & Permission Matrix Audit

| Role / Canonical Actor | Expected Scope | Observed Enforcement & Gaps |
| :--- | :--- | :--- |
| **`super_admin` (`super-admin`)** | Platform-wide admin: approve/reject onboarding apps, platform config, cross-tenant emergency billing. | API `requireSuperAdmin` enforces `allowAnonymous: false`, `loadUserProfile: true`, canonical role check (`role === 'super_admin'`). **Gap:** `requireBranchAccess` (`authMiddleware.ts:510`) checks `ctx.isSuperAdmin` without requiring `ctx.role === 'super_admin'` (`P4-F02`); `super-admin/_setup.ts` lacks rate limiting (`P4-F09`). |
| **`owner` (`restaurant_owner`)** | Full tenant + all-branch authority within owned `tenantId` **after** approval. | **Gap (`P4-F03`):** `pending_approval`, `rejected`, and `more_info_required` owners are NOT blocked by API `DEFAULT_INACTIVE_STATUSES` or `INACTIVE_STATUSES`. **Gap (`P4-F05`):** Any owner (even unapproved) can read/update all `supportTickets` platform-wide in Firestore Rules. |
| **`manager` / `admin`** | Tenant-wide or multi-branch operational & billing access (within tenant). | API billing/waiter middlewares enforce `tenantId` and branch authorization (`assignedBranchIds` in Waiter/Billing). **Gap (`P4-F05`):** Cross-tenant `supportTickets` access in Firestore Rules. |
| **`waiter` (`captain`, `server`, `staff`)** | Active assigned branch(es) only; no served-order cancellation; billing generate/split/settle in branch. | `waiterAuthMiddleware.ts` + `billingAuth.ts` enforce branch isolation strictly (`16/16` in `test-waiter-security-foundation.ts`). **Gap (`P4-F06`):** `api/_orders/[id]/*` omits branch checks and `cancel.ts:99` only restricts `'waiter'`, not `'server'` or `'staff'`. |
| **`kitchen` (`chef`, `cook`, `kot`)** | Assigned branch KOT & item prep status updates (`ACCEPTED` -> `PREPARING` -> `READY`). | Accepted by `ALLOWED_STAFF_ROLES` in `_orders/[id]/*` endpoints. **Gap (`P4-F06`):** Missing branch check in `items/[itemId]/status.ts` & `items/bulk-status.ts`; can mark/cancel orders in sibling branches of same tenant. |
| **`cashier`** | Branch billing / settlement. | Restricted properly from waiter-only endpoints; allowed in `ALLOWED_STAFF_ROLES` on `_orders/[id]/cancel.ts:99` (bypasses `SERVED`/`COMPLETED` guard intended for waiters). |
| **`customer` (signed-in)** | Own `users/{uid}`, own orders/bills/dining sessions/tickets, public menus/tables. | Order duplicate IDOR & customer payment ownership remediated in Prompt 3. **Gap:** Can self-create `tenants/{id}` as `status: 'active'` (`P4-F07`) or self-register `users/{uid}` as `owner`/`pending_approval` to read `supportTickets` (`P4-F05`). |
| **Anonymous Guest (`isAnonymous`)** | Table QR ordering, own session/order/bill reads. | Blocked from non-anonymous APIs (`requireNonAnonymousUser`, `requireSuperAdmin`, `requireTenantAccess`). **Gap (`P4-F07`):** Allowed to read `systemSettings/*` (`platformAdminLock`) via `isAuth()`. |

---

## 4. Multi-Tenant & Branch Isolation Assessment

- **API Billing & Waiter Endpoints (`api/_waiter/*`, `api/owner/customers.ts`):** Tenant ID is bound to `users/{uid}` server-side and branch access is validated via `resolveBranchAuthorization`. Verified clean (`16/16` Waiter Security Foundation, `test-remediation-3a.ts` exit 0).
- **API Order/KOT Mutation Endpoints (`api/_orders/[id]/*`):** Tenant check passes, but branch check is **missing** (`P4-F06`).
- **Firestore Rules Cross-Tenant & Complexity:**
  - `supportTickets` lacks any `tenantId` predicate (`P4-F05`).
  - Restaurant order/bill rules fail in Firestore Emulator on legitimate staff operations due to hitting the **1000-expression evaluation limit** (`P4-F10`).

---

## 5. Detailed Findings

### P4-F01: Ignored Token Revocation (`_checkRevoked`), Disabled User Blindness, and Emulator Bypass

- **Severity:** High  
- **Files & Lines:**
  - `api/_lib/authMiddleware.ts:99-129`, `215-221`, `355-358`
  - `api/send-email.ts:249`, `364`, `408` (`loadUserProfile: false` defaults)
- **Explanation:**
  1. `verifyFirebaseIdTokenDirect(token, _checkRevoked = false)` accepts `_checkRevoked` (`L101`) and `getDefaultDeps()` passes `checkRevoked = true` (`L217`), yet `verifyFirebaseIdTokenDirect` only verifies the static JWT RS256 signature and `exp`/`iat`/`aud`/`iss` against Google public certificates. It **never** calls Firebase Auth (`accounts:lookup` or `admin.auth().verifyIdToken(token, true)`) to check `tokensValidAfterTime` or `disabled`. Revoked sessions and Firebase-Auth-disabled accounts remain accepted until natural 1-hour JWT expiration.
  2. When `process.env.FIREBASE_AUTH_EMULATOR_HOST` is set (`L124-129`), `verifyFirebaseIdTokenDirect` returns decoded payload claims directly **without signature or expiration verification** (even `exp: 1`). While `firebaseAdmin.ts` guards `NODE_ENV=production` / `VERCEL_ENV=production`, `verifyFirebaseIdTokenDirect` itself lacks a production guard before honoring `FIREBASE_AUTH_EMULATOR_HOST`.
  3. Multiple endpoints call `requireAuthenticatedUser(req)` or `verifyRequestAuth(req, {})` with default `loadUserProfile: false` (e.g., `send-email.ts:249, 364, 408`), bypassing even Firestore `users/{uid}.status` deactivation checks (`DEFAULT_INACTIVE_STATUSES`).
- **Exploitation Scenario:** An employer revokes a terminated staff member's Firebase refresh tokens or disables their Auth account, or sends an email via `send-email` Cases 1/3/4 while `users/{uid}.status` is `'suspended'`. For up to 60 minutes (or indefinitely if `loadUserProfile: false` and status isn't queried), the attacker's existing ID token still passes API authentication.
- **PoC Verification Evidence:** Confirmed in `prompt4-auth-api-poc.ts` (`[PASS] P4-F01a`: unsigned expired JWT `exp: 1` accepted as `super_admin` when `FIREBASE_AUTH_EMULATOR_HOST` is set; `[PASS] P4-F01b`: control rejects unsigned token when unset). Revocation lookup omission verified by code inspection (`L99-221`).
- **Recommended Remediation:**
  - Enforce real revocation + disabled checks using `getAdminAuth().verifyIdToken(token, checkRevoked)` (with strict fail-closed timeout/error handling) or check `accounts:lookup` against `tokensValidAfterTime` & `user.disabled` whenever `checkRevoked: true` (especially on super-admin, billing, invite, and staff mutation routes).
  - Gate `FIREBASE_AUTH_EMULATOR_HOST` inside `verifyFirebaseIdTokenDirect` with `process.env.VERCEL_ENV !== 'production' && process.env.NODE_ENV !== 'production'`.
  - Default `loadUserProfile: true` on non-anonymous authenticated endpoints (`send-email` Cases 1/3/4).
- **Legitimate Flow Impact:** Requires Firebase Admin Auth configuration/connectivity on endpoints enforcing `checkRevoked: true`; negligible latency impact when using Firebase Auth REST/Admin lookup cleanly on privileged endpoints.

---

### P4-F02: Stale JWT Custom Claims Override Live Firestore Roles & `requireBranchAccess` Bypass

- **Severity:** High  
- **Files & Lines:**
  - `api/_lib/authMiddleware.ts:360-370`, `501-531`
  - `src/shared/services/AuthContext.tsx:118-121`
  - `src/shared/services/roleResolver.ts:55-73`
- **Explanation:**
  1. In `verifyRequestAuth` (`authMiddleware.ts:360-370`), token claims are given **strict precedence** over live Firestore `users/{uid}` fields:
     - `const role = claimRole ?? dbRole;`
     - `const tenantId = claimTenantId ?? normalizeStringField(userDoc?.tenantId) ?? ...;`
     - `const branchId = claimBranchId ?? normalizeStringField(userDoc?.branchId) ?? ...;`
     - `const isSuperAdmin = claimSuperAdmin || dbRole === 'super_admin';`
  2. When a user is demoted in Firestore (`role: 'customer'`, `tenantId: ''`), transferred to another branch, or stripped of `super_admin`, existing minted JWT claims keep granting old privileged `owner` / `super_admin` access across Vercel APIs and Web UI guards (`AuthContext.tsx:118-121`, `roleResolver.ts:55-73`).
  3. Additionally, `requireBranchAccess` (`authMiddleware.ts:510-512`) returns early for `if (ctx.isSuperAdmin)` without checking `ctx.role === 'super_admin'`, and (`L521-522`) checks only singular `ctx.branchId !== cleanBranch` instead of multi-branch `assignedBranchIds`.
- **PoC Verification Evidence:** Confirmed in `prompt4-auth-api-poc.ts`:
  - `[PASS] P4-F02a`: Stale JWT (`role: 'owner'`, `tenantId: 'tenant-A'`, `branchId: 'branch-1'`, `super_admin: true`) overrides live Firestore `users/{uid}` (`role: 'customer'`, `tenantId: ''`, `branchId: ''`), returning `ctx.role === 'owner'`, `ctx.tenantId === 'tenant-A'`, `ctx.isSuperAdmin === true`.
  - `[PASS] P4-F02b`: `requireBranchAccess(req, 'tenant-A', 'branch-2')` grants cross-branch access to a `waiter` solely because `super_admin: true` claim is set (`ctx.role === 'waiter'`, `ctx.isSuperAdmin === true`).
- **Recommended Remediation:**
  - Always treat live Firestore `users/{uid}` (when `loadUserProfile: true`) as authoritative over stale token claims (`const role = dbRole ?? claimRole`, `const tenantId = dbTenantId ?? claimTenantId`, `const branchId = dbBranchId ?? claimBranchId`), or require explicit dual match / force claim sync + token revocation on every role/tenant change.
  - Require `ctx.isSuperAdmin && ctx.role === 'super_admin'` inside `requireBranchAccess`, and delegate branch checks to `resolveBranchAuthorization`.
- **Legitimate Flow Impact:** Newly updated staff role/branch changes take effect immediately on the next API request without waiting up to 1 hour; multi-branch staff using `requireBranchAccess` gain proper `assignedBranchIds` support.

---

### P4-F03: Pending / Rejected / More-Info Owners Pass Backend Auth Middleware & Status Coercion in Web UI

- **Severity:** High  
- **Files & Lines:**
  - `api/_lib/authMiddleware.ts:63-69`, `355-358`
  - `api/_lib/waiterAuthMiddleware.ts:25-31`
  - `api/orders/create.ts:323-329`
  - `api/super-admin/review-application.ts:608-614`, `722-729`
  - `src/shared/services/AuthContext.tsx:130`, `158`
- **Explanation:**
  - `signUpOwner` writes `tenantId` onto `users/{uid}` (`pending_approval`), and `review-application.ts` writes `status: 'rejected'` (`L608-614`) or `status: 'more_info_required'` (`L722-729`) onto `users/{ownerUid}`.
  - However, `DEFAULT_INACTIVE_STATUSES` (`authMiddleware.ts:63-69`), `INACTIVE_STATUSES` (`waiterAuthMiddleware.ts:25-31`), and `orders/create.ts:323-329` only block `'inactive'`, `'disabled'`, `'suspended'`, `'revoked'`, and `'deleted'`.
  - Meanwhile, Web `AuthContext.tsx:130, 158` only recognizes `'inactive' | 'pending_approval' | 'rejected' | 'more_info_required'`, silently coercing `'suspended'`, `'disabled'`, `'revoked'`, and `'deleted'` profiles to `'active'`.
- **PoC Verification Evidence:** Confirmed in `prompt4-auth-api-poc.ts`:
  - `[PASS] P4-F03a`: Owners with `status: 'pending_approval'`, `'rejected'`, and `'more_info_required'` ALL pass both `requireTenantAccess` and `requireBillingAccess`.
  - `[PASS] P4-F03b`: Owner with `status: 'rejected'` passes `requireActiveWaiterContext`.
  - `[PASS] P4-F03 Control`: Owner with `status: 'suspended'` is correctly rejected (`403 USER_INACTIVE`).
- **Recommended Remediation:**
  - Switch backend staff/owner authorization from an incomplete denylist to a strict status check (require `status === 'active' || status === 'approved'` for operational tenant/waiter/billing APIs, or explicitly block `'pending_approval'`, `'rejected'`, and `'more_info_required'` alongside `'inactive'/'suspended'/'disabled'/'revoked'/'deleted'`).
  - Update Web `AuthContext.tsx` to preserve `'suspended' | 'disabled' | 'revoked' | 'deleted'` rather than defaulting them to `'active'`.
- **Legitimate Flow Impact:** Zero impact on approved `'active'` restaurants; prevents rejected or unapproved restaurant applicants from invoking owner, billing, waiter, or staff invitation APIs.

---

### P4-F04: Unauthenticated & Unscoped Legacy Cloud Functions in `functions/src/index.ts`

- **Severity:** High (Critical if actively deployed in Firebase Cloud Functions)  
- **Files & Lines:**
  - `functions/src/index.ts:19-75` (`sendStaffInvitation`), `96-118` (`sendWelcomeEmail`), `119-148` (`sendOrderConfirmation`), `149-179` (`sendReservationConfirmation`), `180-211` (`sendInvoiceEmail`), `212-234` (`sendPasswordResetEmail`), `235-260+` (`createValidatedOrder`)
  - `src/config/firebase.ts:3`, `8` (`getFunctions(app)` initialized; zero active web call sites found via `Select-String`)
- **Explanation:**
  - Six `functions.https.onCall` handlers in `functions/src/index.ts` perform zero `context.auth` checks (`sendWelcomeEmail`, `sendOrderConfirmation`, `sendReservationConfirmation`, `sendInvoiceEmail`, `sendPasswordResetEmail`, `createValidatedOrder`), enabling arbitrary callers to spam emails, forge orders/invoices, or generate password-reset actions if deployed.
  - `sendStaffInvitation` (`L19-75`) checks `if (!context.auth)` only, performs zero role or tenant validation, and trusts `context.rawRequest.headers.origin` (`L67`) when constructing invitation links.
  - Note: Repository grep shows active web/Android flows target Vercel `/api/*` endpoints; deployment status on live Firebase Functions project was not modified or probed destructively in this read-only audit.
- **Recommended Remediation:** Verify `firebase functions:list` against production and delete any deployed legacy functions above, or port `requireNonAnonymous` + `requireTenantAccess` + server-computed pricing to every retained Cloud Function.
- **Legitimate Flow Impact:** None if web/Android clients already route exclusively to Vercel `/api/*`.

---

### P4-F05: Cross-Tenant `supportTickets` Read & Tampering via Unscoped Roles in Firestore Rules

- **Severity:** High  
- **Files & Lines:** `firestore.rules:305-321`, `433-442`
- **Explanation:**
  - `supportTickets/{ticketId}` grants `read` (`L309`) and `update` (`L318`) if:
    `userExists() && getUserData().get('role', '') in ['super_admin', 'super-admin', 'admin', 'owner', 'manager', 'support']`
  - This rule checks **neither** `resource.data.tenantId == getUserTenantId()`, **nor** `!isAnonymousAuth()`, **nor** `isActiveUserStatus()`.
  - Furthermore, `users/{userId}` (`L433-442`) permits any non-anonymous user to create their own user doc with `role: 'owner'`, `status: 'pending_approval'`, and `tenantId: ''`.
- **Exploitation Scenario:** Any newly registered non-anonymous attacker signs up, writes `users/{attackerUid}` with `{ role: 'owner', status: 'pending_approval', tenantId: '' }`, and immediately reads or modifies `supportTickets` belonging to every restaurant customer and tenant on the platform.
- **PoC Verification Evidence:** Confirmed live in compiled Firestore Emulator (`prompt4-firestore-rules-poc.mjs`):
  - `[PASS] P4-F05a`: Self-registered attacker creates `users/attacker-self-reg` (`role: 'owner'`, `status: 'pending_approval'`, `tenantId: ''`) (`200`) and reads Tenant A `supportTickets/ticket-tenant-a` (`200`).
  - `[PASS] P4-F05b`: Same attacker updates Tenant A `supportTickets/ticket-tenant-a` (`status: 'closed'`) (`200`).
  - `[PASS] P4-F05 Control`: Customer B gets `403` attempting to read Customer A's ticket.
- **Recommended Remediation:**
  - Scope non-super-admin `owner`/`manager`/`admin` `supportTickets` access strictly to `isActiveUserStatus() && isTenantStaff(resource.data.tenantId)` (and ensure `support` is restricted to verified platform support/super-admin claims or active platform support profiles).
  - Deny direct client self-creation of privileged staff/owner roles in `users/{uid}` or isolate platform ticket visibility away from `pending_approval` profiles.
- **Legitimate Flow Impact:** Restaurant owners/managers still view their own restaurant's support tickets; super-admin/platform support retains platform-wide access.

---

### P4-F06: Order & KOT APIs Lack Branch Isolation, Mis-Trust `authCtx.branchId`, and Have Served-Order Role Gap

- **Severity:** Medium  
- **Files & Lines:**
  - `api/_orders/[id]/cancel.ts:57-60`, `98-102`
  - `api/_orders/[id]/items/bulk-status.ts:88-91`
  - `api/_orders/[id]/items/[itemId]/status.ts:71-74`
  - `api/_orders/[id]/kot/reprint.ts:71-74`, `93`
- **Explanation:**
  1. All four route handlers call `requireTenantAccess(req, tenantId, { allowedRoles: ALLOWED_STAFF_ROLES, allowSuperAdmin: true })` without checking `orderData.branchId` against the staff member's assigned branch(es) (`resolveBranchAuthorization`). Within a multi-branch tenant, a waiter or kitchen user assigned exclusively to Branch A can cancel, update kitchen status, or reprint KOTs for orders in Branch B.
  2. `cancel.ts:99` only blocks `if (staffRole === 'waiter')` from cancelling `SERVED` or `COMPLETED` orders; staff aliases present in `ALLOWED_STAFF_ROLES` (such as `'server'`, `'staff'`, `'cashier'`, `'chef'`) bypass the manager-override guard.
  3. `kot/reprint.ts:93` derives branch context from `authCtx.branchId` rather than the authoritative order/KOT ticket document branch.
- **Recommended Remediation:**
  - After fetching the order document in all four handlers, resolve `orderBranchId = orderData.branchId || orderData.branch` and enforce `resolveBranchAuthorization(userDoc, orderBranchId, canonicalRole)` when `orderBranchId` is present.
  - Canonicalize `staffRole` in `cancel.ts` and allow `SERVED`/`COMPLETED` cancellation only for `'owner' | 'manager' | 'super_admin'`.
  - Read `branchId` from the authoritative order/KOT ticket in `kot/reprint.ts`.
- **Legitimate Flow Impact:** Multi-branch managers/owners retain cross-branch permissions; branch-scoped waiters and kitchen staff are confined to their assigned branch(es).

---

### P4-F07: Anonymous `systemSettings` Read, Direct Active `tenants/{id}` Creation, and Web Owner Self-Heal Bypass

- **Severity:** Medium  
- **Files & Lines:**
  - `firestore.rules:294-302` (`systemSettings/{settingsId}`)
  - `firestore.rules:622-630` (`tenants/{tenantId}`)
  - `src/shared/services/WorkspaceContext.tsx:213-252`, `261-275`
- **Explanation:**
  1. `systemSettings/{settingsId}` (`firestore.rules:295`) permits `allow read: if isAuth()`, which includes anonymous Firebase sessions (`sign_in_provider: 'anonymous'`). This exposes configuration documents under `systemSettings/*` (e.g., `platformAdminLock` containing `superAdminEmail`).
  2. `tenants/{tenantId}` (`firestore.rules:624-630`) lets any non-anonymous user create a `tenants` doc directly with `status: 'active'` (`status in ['pending_approval', 'active']` and `ownerUid == request.auth.uid`), bypassing admin approval workflows.
  3. Web `WorkspaceContext.tsx:213-252` auto-provisions/self-heals an `'active'` `tenants`/`restaurants` document—or synthesizes an active in-memory workspace if the write fails—for any owner whose `users/{uid}.status` is not explicitly in `['pending_approval', 'rejected', 'more_info_required']` (covering missing/suspended/disabled statuses as well).
- **PoC Verification Evidence:** Confirmed live in compiled Firestore Emulator (`prompt4-firestore-rules-poc.mjs`):
  - `[PASS] P4-F07a`: Anonymous user reads `systemSettings/platformAdminLock` (`200`).
  - `[PASS] P4-F07b`: Non-anonymous regular user creates `tenants/rogue-active-tenant` with `status: 'active'` (`200`).
- **Recommended Remediation:**
  - Restrict `systemSettings` reads to `isSuperAdmin()` or specific public allowlisted feature-flag doc IDs; reject `isAnonymousAuth()`.
  - Restrict non-super-admin `tenants/{tenantId}` client creates (or limit client creates strictly to `status == 'pending_approval'` matching server onboarding rules).
  - Restrict `WorkspaceContext.tsx` self-healing strictly to `userData.status === 'active' || userData.status === 'approved'`.

---

### P4-F08: Android Apps Auth Header Omissions, Customer Sign-Out State Leakage, & Waiter Default PIN

- **Severity:** Medium  
- **Files & Lines:**
  - `android/customer/src/main/java/com/spiralworld/spiraldine/data/repository/PaymentRepository.kt:85`, `150`
  - `android/owner/src/main/java/com/spiraldine/owner/data/repository/OwnerRepository.kt:3780-3832`
  - `android/customer/src/main/java/com/spiralworld/spiraldine/MainActivity.kt:719-726`
  - `android/waiter/src/main/java/com/spiraldine/waiter/data/session/InactivityPinLockManager.kt:88-93`
- **Explanation:**
  1. **Customer Payments (`PaymentRepository.kt:85, 150`):** Calls `POST /api/payments/create-order` and `POST /api/payments/verify` without attaching `Authorization: Bearer <idToken>`. Since Prompt 3 hardened these endpoints via `authorizePaymentActor`, unauthenticated requests fail with `401 MISSING_AUTH_HEADER`.
  2. **Owner Invoice Email (`OwnerRepository.kt:3780-3832`):** `sendInvoiceEmail` invokes `https://dine.spiralworld.in/api/send-invoice` without an `Authorization: Bearer <idToken>` header, causing `401` rejection.
  3. **Customer Sign-Out Hygiene (`MainActivity.kt:719-726`):** `onSignOut` signs out of Firebase Auth, clears `cartRepository`, and immediately re-authenticates anonymously, without clearing local `DiningSessionRepository`, `FavouritesRepository`, Room order caches, or deregistering `FcmTokenManager`. (By contrast, Owner calls `OwnerRepository.resetSession()` at `MainActivity.kt:145, 180` and Waiter clears state via `handleSignOut()` + `InactivityPinLockManager.reset()`).
  4. **Waiter Pre-Enrollment Lock Fallback (`InactivityPinLockManager.kt:88-93`):** Before PIN enrollment (`enrolledPinHash == null`), `PinLockStateMachine.unlock` falls back to hardcoded demo PIN `"1234"` (`default_salt`), letting anyone near an unattended un-enrolled waiter tablet unlock the screen with `"1234"`.
- **Recommended Remediation:**
  - Inject Firebase ID tokens (`Authorization: Bearer <token>`, retry-on-401 with `forceRefresh = true`) in Customer `PaymentRepository` and Owner `sendInvoiceEmail` (aligned with Waiter `AuthenticatedApiClient.kt`).
  - Clear `DiningSessionRepository`, `FavouritesRepository`, local Room caches, and detach user FCM tokens on Customer `onSignOut`.
  - Remove default `"1234"` PIN bypass and require initial PIN enrollment immediately on Waiter login.

---

### P4-F09: Invitation Token/Expiry Fallbacks, Setup Brute-Force Exposure, & Validation-Before-Auth Ordering

- **Severity:** Medium  
- **Files & Lines:**
  - `api/_lib/staffActivateHandler.ts:25-48`, `59-78`
  - `api/super-admin/_setup.ts:131`
  - `api/send-staff-invitation.ts:87-99`
- **Explanation:**
  1. In `staffActivateHandler.ts`, `isInvitationExpired` returns `false` when `expiresAt` is absent (so invites created without expiry never expire), and `validateInviteTokenOrEmail` falls back to email-only matching whenever `invitationToken` is blank or null.
  2. `POST /api/super-admin/setup` (`_setup.ts:131`) performs constant-time verification of `SUPER_ADMIN_SETUP_SECRET` without `enforceRateLimit(...)`, permitting high-rate secret guessing when `ENABLE_SUPER_ADMIN_SETUP` is enabled.
  3. `api/send-staff-invitation.ts:87-99` validates `tenantId` (`400 Missing required tenantId.`) **before** calling `requireTenantAccess` (`401`), failing `test-wave2a-auth-hardening.mjs` (`400 !== 401`) and leaking request schema validation to unauthenticated callers.
- **PoC Verification Evidence:**
  - `node scripts/test-wave2a-auth-hardening.mjs` failed assertion at `L517`: `[FAIL] Endpoint: missing Authorization rejected (401) on /api/send-staff-invitation — Expected 401, got 400`.
  - `prompt4-auth-api-poc.ts` (`[PASS] Auth-Order Bug: /api/send-staff-invitation returns 400 before checking Authorization (401)`).
- **Recommended Remediation:** Require `expiresAt` and non-empty cryptographic `invitationToken` on activation; apply strict `enforceRateLimit` on `/api/super-admin/setup`; verify Bearer token before parsing/rejecting `tenantId` in `send-staff-invitation.ts`.

---

### P4-F10: `firestore.rules` Hits 1000-Expression Evaluation Cap on Staff Order/Billing Operations

- **Severity:** High (Operational / Authorization Availability Impact)  
- **Files & Lines:** `firestore.rules` evaluation failures at `L714`, `L729`, `L733`, `L857`, `L863`, `L1155`, `L1169`, `L1181` (reported verbatim by Firestore Emulator)
- **Explanation:** Running `scripts/test-p0a-firestore-security.mjs` against compiled `firestore.rules` in the Firestore Emulator fails `REG-02`, `REG-03`, and `REG-04` with:
  `"Unable to evaluate the expression as the maximum of 1000 expressions to evaluate has been reached."`
  (Additionally `P0-04-06A/B/C` and `REG-01` failed `403 PERMISSION_DENIED` due to hardened rules moving staff activation & ordering to server-mediated APIs / stricter predicates.) When Firestore Rules exceed 1000 AST expressions on a document rule, Firebase rejects authorized staff requests fail-closed (`PERMISSION_DENIED`).
- **Recommended Remediation:** Refactor repetitive `getUserData()` / multi-collection staff-role helper chains in `firestore.rules` to reduce AST expression fan-out (deduplicate helper calls, leverage custom claims carefully once synced/revoked, or consolidate legacy/canonical collection branches).

---

## 6. Android Applications Auth Matrix

| Android Module | Firebase Auth Sign-In | Token Attachment (`Authorization: Bearer`) | Logout / Account-Switch Hygiene | Key Risk / Observation |
| :--- | :--- | :--- | :--- | :--- |
| **`app` (Print Bridge)** | Email/Password + Custom Auth | N/A (direct Firestore listener via Firebase SDK; `AuthStorage.kt` EncryptedSharedPreferences / Keystore) | Clears stored credentials & foreground service (`FirebaseAuthManager.kt`, `PrintBridgeForegroundService.kt`) | Cleanest auth/storage posture among modules inspected. |
| **`waiter`** | Firebase Email/Password + `StaffAuthManager` | `AuthenticatedApiClient.kt` attaches `Bearer <token>` consistently | `handleSignOut()` clears session & resets `InactivityPinLockManager` | Default pre-enrollment PIN `"1234"` in `PinLockStateMachine` (`P4-F08`). |
| **`owner`** | Firebase Email/Password | Partial — `OwnerRepository.sendInvoiceEmail` (`L3780-3832`) omits `Bearer` token | `OwnerRepository.resetSession()` clears all cached flows/listeners on sign-out | `sendInvoiceEmail` broken (`401`) without Bearer header (`P4-F08`). |
| **`customer`** | Anonymous + Google/Email/Phone | Missing on `PaymentRepository.kt:85, 150` (`/api/payments/create-order`, `/verify`) | `MainActivity.kt:719-726` clears cart only; leaves dining/favourites/FCM/Room state | Payments blocked (`401`) without Bearer token; incomplete sign-out cache clear (`P4-F08`). |
| **`kitchen`** | Firebase Staff Auth | Firestore listener scoped by tenant/branch in `KitchenSyncManager.kt` | Standard Firebase sign-out flow | Relies on Firestore rules (`P4-F10` expression cap affects direct order/ticket updates). |

---

## 7. Executed Tests & Verification Results

| Command | Outcome | Exact Scope & Results |
| :--- | :--- | :--- |
| `npx tsx scripts/test-waiter-security-foundation.ts` | Exit `0` | **16 / 16 PASSED** (waiter role aliases, branch/multi-branch auth, cross-tenant denial, waiter tables details vs summary filtering) |
| `npx tsx scripts/test-remediation-3a.ts` | Exit `0` | **Passed (all cases exit `0`)** (cross-tenant billing split/settle, duplicate `orderId` IDOR, docId validation) |
| `npx tsx scripts/test-remediation-3b.ts` | Exit `0` | **19 / 19 PASSED, 0 failed** (email auth/type safety, numeric/date bounds, Android receipt HTML escaping, 500 error masking, login redirect validation) |
| `node scripts/test-super-admin-auth.js` | Exit `0` | **15 / 15 PASSED** (route mapping & UI guard role gates for `super_admin`, `owner`, `waiter`, `kitchen`, `customer`, post-logout) |
| `node scripts/test-wave2a-auth-hardening.mjs` | Exit `1` | **27 passed, 1 failed**: `[FAIL]` missing `Authorization` on `/api/send-staff-invitation` returned `400` instead of expected `401` (`P4-F09`) |
| `node scripts/test-staff-invitation-e2e.js` | Exit `1` | Blocked before execution (`ENV VALIDATION ERROR`: live Firebase client env keys unset; expected in offline audit) |
| `powershell -ExecutionPolicy Bypass -File scripts\run-emulator-test.ps1` (`test-phase8-security-regression.js`) | Exit `0` | **49 / 49 PASSED, 0 failed** in live Firestore Emulator (Phase 8 rule & HMAC security regression suite) |
| `powershell -ExecutionPolicy Bypass -File scripts\run-emulator-test.ps1 -Command "node scripts/test-p0a-firestore-security.mjs"` | Exit `1` (outer PS wrapper exited 0, inner script exited 1) | **21 / 28 PASSED (75%), 7 FAILED**: `P0-04-06A/B/C` (`403` after client activation removal), `REG-01` (`403`), and `REG-02`, `REG-03`, `REG-04` (`403` hitting Firestore's `1000 expressions` limit — **`P4-F10`**) |
| `npx tsx ...\scratch\prompt4-auth-api-poc.ts` | Exit `0` | **10 / 10 PASSED, 0 failed** confirming `P4-F01`, `P4-F02a`, `P4-F02b`, `P4-F03a`, `P4-F03b`, `P4-F03 Control`, and `send-staff-invitation` auth-ordering bug (`P4-F09`) |
| `powershell -ExecutionPolicy Bypass -File scripts\run-emulator-test.ps1 -Command "node ...\scratch\prompt4-firestore-rules-poc.mjs"` | Exit `0` | **5 / 5 PASSED, 0 failed** in live compiled Firestore Emulator confirming `P4-F05a`, `P4-F05b`, `P4-F05 Control`, `P4-F07a`, and `P4-F07b` |

---

## 8. Remaining Uncertainties

1. **Live Production Cloud Functions Deployment State (`P4-F04`):** Source inspection confirmed unauthenticated callables in `functions/src/index.ts`, while live Firebase Cloud Functions deployment inventory was not modified or queried destructively during this read-only audit.
2. **Android Gradle / Espresso / Runtime Compilation:** Android findings (`P4-F08`) were verified by source inspection rather than compiling APKs or running an Android emulator.

---

## 9. Prioritized Remediation Plan

| Priority | Findings | Action Items |
| :--- | :--- | :--- |
| **P0 (Immediate)** | `P4-F04`, `P4-F05`, `P4-F10` | Verify whether legacy functions in `functions/src/index.ts` are deployed and delete/lock them immediately; fix `supportTickets` cross-tenant & pending-owner rules in `firestore.rules`; refactor `firestore.rules` helpers to eliminate the `1000 expressions` evaluation overflow (`REG-02..04`). |
| **P1 (High)** | `P4-F01`, `P4-F02`, `P4-F03` | Implement true Firebase revocation (`tokensValidAfterTime` / `disabled`) checks and guard `FIREBASE_AUTH_EMULATOR_HOST`; prioritize live Firestore `users/{uid}` over stale custom claims; block `'pending_approval'`, `'rejected'`, and `'more_info_required'` in backend middleware + preserve suspended/disabled states in Web `AuthContext.tsx`. |
| **P2 (Medium)** | `P4-F06`, `P4-F07`, `P4-F08` | Add branch verification (`resolveBranchAuthorization`) and canonicalize role checks in `api/_orders/[id]/*`; lock down anonymous `systemSettings` reads & client-side `status: 'active'` `tenants` creation; attach `Authorization: Bearer` headers in Android Customer `PaymentRepository` and Owner `sendInvoiceEmail`; clear Customer local repositories/FCM on sign-out; remove `"1234"` default Waiter PIN. |
| **P3 (Hardening)** | `P4-F09` | Require non-empty invitation tokens + expiry in `staffActivateHandler.ts`; add rate limiting to `api/super-admin/_setup.ts`; reorder auth before body validation (`401` before `400`) in `api/send-staff-invitation.ts`. |

---

## 10. Git Integrity Attestation

- **Branch Checked:** `security/firestore-access-control-fixes`
- **HEAD Commit Preserved:** `ec0e27f` (`security: complete injection and API input remediation`)
- **Modifications Made:** Zero edits to tracked source files, `firestore.rules`, `functions/`, or `android/`. One untracked audit report created (`SECURITY_AUDIT_PROMPT_4_AUTHENTICATION_AUTHORIZATION.md`); temporary verification PoC scripts isolated strictly outside the repository in the conversation `scratch/` directory.
- **Deployments / Pushes / Merges:** None.
