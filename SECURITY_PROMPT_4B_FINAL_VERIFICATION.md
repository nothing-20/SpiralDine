# SPIRALDINE SECURITY AUDIT — PROMPT 4B FINAL VERIFICATION REPORT
## Independent Read-Only Audit of `P4-F05`, `P4-F07`, and `P4-F10`

**Date:** 2026-12-06  
**Branch:** `security/firestore-access-control-fixes`  
**Preserved Baseline HEAD:** `ec0e27f` (`security: complete injection and API input remediation`)  
**Scope:** Strictly READ-ONLY final verification of Prompt 4B (`P4-F05`, `P4-F07`, `P4-F10`). Zero source files, tests, Firestore rules, configurations, or prior reports were modified during this verification.

---

## Executive Verdicts

| Finding | Overall Verdict | Security Control Status | Notes / Gaps |
| :--- | :--- | :--- | :--- |
| **`P4-F05`** (`supportTickets`) | **PASS** | Enforced in Emulator | Tenant/customer isolation, lifecycle blocks (`anon`/`pending_approval`/`rejected`/`suspended`), immutable fields, & Super Admin access verified (`REQ3.1`, `REQ3.2`, `P4-F05.1..4`). |
| **`P4-F07`** (`systemSettings`, `tenants`/`restaurants`, `WorkspaceContext`) | **PARTIAL** | Security Enforced in Emulator | All unauthorized reads/writes, active tenant creation/self-activation, and client self-heal fallbacks are blocked (`PASS`). **Two functional workflow gaps remain:** (1) `signUpOwner()` step 3 (`users/{uid}`) fails `403` against `firestore.rules:457` (`tenantId == ''`), and (2) `OwnerRestaurants.tsx` "Add Restaurant" / status toggle has no server-side API alternative (`403`). |
| **`P4-F10`** (1,000-Expression Cap) | **PASS** | Enforced in Emulator | Zero `maximum of 1000 expressions` or `Null value error` failures across all Emulator suites (`REQ1.2`, `REQ5.1`, `test-remediation-4b.mjs`, `test-p0a-firestore-security.mjs`). Realistic branch-scoped staff order & bill workflows pass (`200 OK`) while cross-branch/cross-tenant access stays blocked (`403`). |

---

## 1. Investigation of All Seven `test-p0a-firestore-security.mjs` Failures

`node scripts/test-p0a-firestore-security.mjs` executed against the live Firestore Emulator exited with **21/28 PASSED (75%), 7 FAILED** — crucially with **zero `maximum of 1000 expressions` errors and zero `Null value error` failures** (down from 7 expression-limit / null-value errors pre-fix).

Detailed audit of every failing P0A test against current code and security architecture:

| Test ID | Test Assertion & Fixture ([test-p0a-firestore-security.mjs](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/scripts/test-p0a-firestore-security.mjs)) | Why It Fails Now (Exact Rule / Code) | Intentional Security Migration? | Verified Authorized Equivalent Workflow | Regression? |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **`P0-04-06A`** | New staff (`staff_jane_activated_uid`, no existing `users` doc) directly writes `users/{newStaffUid}` via client SDK with `role: 'waiter'`, `status: 'active'`, `tenantId: 'tenant_alpha'` (`L475-492`). | Denied (`403`) at [firestore.rules](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/firestore.rules#L435-L465): `users/{userId}` `allow create` restricts self-provisioning to `role == 'customer'` or `role == 'owner'` (`status == 'pending_approval'`), explicitly blocking client staff role assignment (`L463`). | **Yes.** Prevents privilege escalation by self-assigning `waiter`/`manager`/`owner` roles client-side. | `POST /api/staff/activate` ([staffActivateHandler.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/staffActivateHandler.ts#L224-L329), called by [StaffActivate.tsx](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/features/auth/components/StaffActivate.tsx#L457)) atomically creates `users/{uid}` via Admin SDK after verifying auth, email match, token, and expiry. | **No** |
| **`P0-04-06B`** | Client `janeStaffToken` updates `employees/emp_invite_alpha_101` directly in Firestore to link `firebaseUid`, `status: 'active'`, `activationStatus: 'activated'`, `invitationToken: null` (`L495-510`). | Denied (`403`) at [firestore.rules](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/firestore.rules#L622-L634): caller is neither `isTenantManager` nor already `resource.data.firebaseUid == request.auth.uid`, and `activationStatus` must remain unchanged on self-update (`L632`). | **Yes.** Prevents unlinked/arbitrary authenticated users from hijacking pending employee invitation records client-side. | `POST /api/staff/activate` ([staffActivateHandler.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/staffActivateHandler.ts#L313-L321)) atomically links `firebaseUid`, sets `activationStatus: 'activated'`, and clears `invitationToken`. | **No** |
| **`P0-04-06C`** | Linked employee `janeStaffToken` reads `employees/emp_invite_alpha_101` (`L513-518`). | Denied (`403`) at [firestore.rules](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/firestore.rules#L607-L612) strictly because `P0-04-06B` failed beforehand, leaving `firebaseUid` unset on the fixture doc. | **Yes** (downstream effect of removing client `employees` linking in `P0-04-06B`). | Verified live in Emulator (`REQ1.1`): once `employees/emp_linked` has `firebaseUid: 'staff_jane'` (as written by `/api/staff/activate`), `GET` succeeds with `200 OK`. | **No** |
| **`REG-01`** | Anonymous QR diner `anon_diner_uid` directly creates `restaurants/tenant_alpha/orders/ORD_REGRESS_01` in Firestore (`L529-547`). | Denied (`403`) at [firestore.rules](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/firestore.rules#L743-L748): `orders` `allow create` requires `hasBranchAccess(tenantId, ...)` (staff only). | **Yes.** Prevents anonymous price, discount, tax, and benefit forgery via direct Firestore writes. | Legitimate QR/customer flows ([CartPage.tsx](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/apps/customer/pages/CartPage.tsx#L689), [CustomerMenu.tsx](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/apps/customer/pages/CustomerMenu.tsx#L964), [CustomerPortal.tsx](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/apps/customer/pages/CustomerPortal.tsx#L476)) call `orderService.createValidatedOrder()` -> `POST /api/orders/create` ([create.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/orders/create.ts)). | **No** |
| **`REG-02`** | `waiter_alpha_uid` calls `GET restaurants/tenant_alpha/orders/ORD_REGRESS_01` (`L550-555`). | Clean `403` at [firestore.rules](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/firestore.rules#L730-L736) (zero `1000 expressions` or `Null value error`). Fails for two fixture reasons: (1) `waiter_alpha_uid` is seeded (`L188-190`) **without** `branchId`, `assignedBranchIds`, or `isMultiBranch`, so `hasBranchAccess` returns `false`; (2) `ORD_REGRESS_01` does not exist because `REG-01` failed. | **Yes.** Waiter access is intentionally branch-scoped fail-closed (`L131-135`). | Verified live in Emulator (`REQ1.2`): when waiter has `branchId: 'branch_1'` matching order `branchId: 'branch_1'`, `GET` returns `200 OK`. | **No** |
| **`REG-03`** | `waiter_alpha_uid` updates `ORD_REGRESS_01` status to `'SERVED'` (`L558-566`). | Clean `403` at `L745`/`L749` (no `1000 expressions` error) because `waiter_alpha_uid` lacks branch assignment and `ORD_REGRESS_01` does not exist. | **Yes.** Branch-scoped order updates require matching branch assignment (`hasBranchAccess`). | Verified live in Emulator (`REQ1.2` & `P4-F10.1`): branch-assigned waiter updates order status to `'SERVED'` with `200 OK` (and via API waiter routes). | **No** |
| **`REG-04`** | `waiter_alpha_uid` creates `BILL-ORD_REGRESS_01` (without `branchId`, `L572-584`) and settles `paymentStatus: 'paid'` (`L587-594`). | Clean `403` at `L873`/`L879` (no `1000 expressions` error) because `waiter_alpha_uid` lacks `branchId` / `assignedBranchIds` and bill fixture omits `branchId`. | **Yes.** Canonical bills enforce tenant & branch isolation (`L873-879`). | Verified live in Emulator (`REQ1.2` & `P4-F10.2`): branch-assigned waiter creates & settles matching-branch bill (`200 OK`); `/api/waiter/billing/*` verified via `test-remediation-3a.ts` & `test-waiter-billing.ts`. | **No** |

---

## 2. Tenant Creation, Owner Onboarding & `WorkspaceGuard` Compatibility

### A. Initial Owner Onboarding & Approval Workflow (`signUpOwner` -> `/api/super-admin/review-application`)
- **Application Creation (`src/shared/firebase/auth.ts:62-225`):**
  - Inspected `signUpOwner()` and executed exact payload sequence against the live Firestore Emulator (`REQ2.1`):
    1. `tenants/{tenantId}` (`status: 'pending_approval'`) -> **`200 OK`** (`!userExists()` satisfies `isActiveSignedInUser()`).
    2. `restaurants/{tenantId}` (`status: 'pending_approval'`) -> **`200 OK`**.
    3. **`users/{user.uid}` (`role: 'owner', status: 'pending_approval', tenantId: '<new-tenant-id>'`) -> FAILED `403 PERMISSION_DENIED` (`evaluation error at L435:24 for 'create'`).**
    4. `restaurantApplications/{tenantId}` (`status: 'pending_approval'`) -> **`200 OK`**.
  - **Root Cause of Onboarding Gap:** [auth.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/shared/firebase/auth.ts#L159-L169) includes the newly generated non-empty `tenantId` when creating `users/{uid}`, whereas pre-existing rule [firestore.rules](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/firestore.rules#L457) (`Path 3: Owner Registration Application`) requires `request.resource.data.get('tenantId', '') == ''`. Notice also that if `users/{uid}` were created *before* `tenants`/`restaurants`, `isActiveSignedInUser()` would become `false` because `status` is `'pending_approval'`. Because step 3 throws `PERMISSION_DENIED`, `signUpOwner()` aborts before creating `restaurantApplications` or triggering `/api/notify-admin-registration`.
- **Super Admin Approval (`api/super-admin/review-application.ts:248-499`, `SuperAdminApplications.tsx:279-375`):**
  - Verified `/api/super-admin/review-application` enforces `requireSuperAdmin(req)` and uses Admin SDK (`adminDb`) to atomically activate `restaurants/{cleanAppId}`, `tenants/{tenantId}`, `users/{ownerUid}` (`status: 'active'`), and `restaurantApplications/{cleanAppId}` (`status: 'approved'`). (Requires the initial pending records to exist first.)

### B. Existing Approved Owner Workflows (`OwnerRestaurants.tsx`, `OwnerSettings.tsx`, `WorkspaceContext.tsx`, `WorkspaceGuard.tsx`)
- **Creating Additional Active Restaurants ([OwnerRestaurants.tsx](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/apps/owner/pages/OwnerRestaurants.tsx#L385-L454)) — FUNCTIONAL GAP:**
  - `handleSubmitForm` (`!isEditing`) calls client `setDoc(doc(db, 'restaurants', restId), { ..., status: 'active' })` and `setDoc(doc(db, 'tenants', restId), { ..., status: 'active' })`. Under `firestore.rules:644-650, 674-679`, client creation with `status: 'active'` is **denied (`403`, verified in `REQ2.2`)**.
  - Audited all files under `api/`: **no server-side endpoint exists** (no `/api/owner/restaurants`, `/api/tenants/*`, or `/api/restaurants/*`) to provision a second active restaurant for an existing approved owner.
- **Toggling Restaurant Active/Suspended Status ([OwnerRestaurants.tsx](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/apps/owner/pages/OwnerRestaurants.tsx#L457-L485)) — FUNCTIONAL GAP:**
  - `confirmToggleStatus` calls client `updateDoc` changing `status` (`'active'` <-> `'suspended'`), which is **denied (`403`, verified in `REQ2.2`)** due to the immutable `status` rule (`L662, L696`), with no server-side API replacement.
- **Legitimate Approved Owner Management Workflows Working (`200 OK` verified in `REQ2.2`):**
  - Editing own existing restaurant details (non-status, non-`ownerUid` fields via `OwnerRestaurants.tsx` edit mode).
  - Updating logo, cover image, and branding settings ([OwnerSettings.tsx](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/apps/owner/pages/OwnerSettings.tsx#L492-L667)).
  - Creating/editing branches under `restaurants/{tenantId}/branches/{branchId}` ([OwnerRestaurants.tsx](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/apps/owner/pages/OwnerRestaurants.tsx#L661)).
- **`WorkspaceContext.tsx` & `WorkspaceGuard.tsx` Route Isolation:**
  - [WorkspaceContext.tsx](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/shared/services/WorkspaceContext.tsx#L213-L243) loads existing tenant/restaurant docs (by `tenantId` or `ownerUid` query), fails closed with `'workspace-unavailable'` if missing (zero `setDoc` self-healing, zero in-memory active fabrication), fails closed with `'application-pending'` for `pending_approval`/`pending_review`/`rejected`/`more_info_required`, and fails closed with `'tenant-suspended'` for other non-active tenant statuses.
  - [WorkspaceGuard.tsx](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/routes/WorkspaceGuard.tsx#L56-L88) blocks pending/rejected users (`/application-pending`), inactive/suspended users (`/workspace-error?type=user-suspended`), and unavailable/suspended workspaces (`/workspace-error?type=...`), allowing an owner past `validationError` **strictly** when `validationError === 'subscription-expired'` (redirecting to `/owner/billing` and rendering `<Outlet />` on `/owner/billing` / `/dashboard/owner/billing`). Unvalidated fallback redirects to `/staff/login`.

---

## 3. Verification of `P4-F05` (`supportTickets` Security)

Inspected [firestore.rules](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/firestore.rules#L304-L341) and all application callsites ([ProfilePage.tsx](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/apps/customer/pages/ProfilePage.tsx#L381-L403), `ProfilePage.tsx:580-592`, and [SuperAdminSupport.tsx](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/apps/super-admin/pages/SuperAdminSupport.tsx#L34-L66)):

- **Verified Live in Emulator (`REQ3.1`, `REQ3.2`, `P4-F05.1..4`):**
  - Anonymous users (`anon_uid`): `get`, `create`, and `update` denied (`403`).
  - `pending_approval` owner, `rejected` user, and `suspended` manager (`isActiveSignedInUser()` fails when `users/{uid}` status is non-active): `get`, `create`, and `update` denied (`403`).
  - Cross-customer isolation: Customer A cannot read or update Customer B's tickets (`403`).
  - Cross-tenant manager isolation: Tenant A active manager/owner can `get` and `update` Tenant A tickets (`200 OK`), cannot `get` or `update` Tenant B tickets (`403`), and cannot `get` or `update` unscoped platform tickets (`tenantId` absent/empty, `403`).
  - **Immutable Fields Enforcement Verified:**
    - Customers on `create`: `customerId == request.auth.uid`, `status in ['open', 'OPEN']`, and `!('adminNote' in ...)` && `!('resolvedAt' in ...)` enforced (`403` when tampered).
    - Customers on `update`: `customerId`, `tenantId`, and `status` are strictly equal to `resource.data`, and `affectedKeys().hasOnly(['description', 'subject', 'message', 'category', 'orderId', 'bookingId', 'updatedAt'])` blocks any modification to `adminNote`, `resolvedAt`, `status`, `tenantId`, or `customerId` (`403`), while permitting `description`/`updatedAt` edits (`200 OK`).
    - Tenant managers on `update`: `tenantId` and `customerId` are strictly immutable (`403` when altered); `status`, `adminNote`, and `resolvedAt` can be updated only within their own `tenantId`.
  - Super Admin (`isSuperAdmin()`): full `read`, `create`, `update` (`status`, `adminNote`, `resolvedAt`), and `delete` (`200 OK`), preserving `SuperAdminSupport.tsx`.
- **Informational Note:** `isActiveSignedInUser()` (`firestore.rules:33-37`) permits non-anonymous signed-in users without a `users/{uid}` document (`!userExists()`) to file/read their own `customerId == request.auth.uid` tickets (e.g., email/OAuth customers prior to profile doc creation); `isTenantManager` still denies unscoped/foreign tenant access cleanly.

---

## 4. Verification of `P4-F07` (`systemSettings`, `featureFlags`, `tenants`, `restaurants`)

- **Verified Live in Emulator (`REQ4.1`, `P4-F07.1..3`):**
  - `systemSettings/{settingsId}` (`firestore.rules:294-296`): unauthenticated, anonymous, customer, active waiter, and active owner reads and writes all return `403 PERMISSION_DENIED`; Super Admin read returns `200 OK`.
  - `featureFlags/{flagId}` (`firestore.rules:298-301`): unauthenticated and anonymous reads return `403 PERMISSION_DENIED`; signed-in non-anonymous read returns `200 OK`; non-super-admin write returns `403`; Super Admin write returns `200 OK`.
  - `tenants/{tenantId}` (`L642-665`) & `restaurants/{tenantId}` (`L668-704`):
    - Arbitrary client creation with `status: 'active'` returns `403 PERMISSION_DENIED` for both customers and active owners.
    - `pending_approval` creation is permitted only when `isActiveSignedInUser() && ownerUid == request.auth.uid && status == 'pending_approval'` (and matching `tenantId`/`id`).
    - Client updates escalating `pending_approval -> active` or changing `ownerUid` return `403 PERMISSION_DENIED`.
  - Static check on `WorkspaceContext.tsx` & `WorkspaceGuard.tsx` (`P4-F07.3` + `git diff ec0e27f`): zero `setDoc` self-healing writes, zero fabricated owner active-tenant state, and zero owner bypass of suspended/missing tenants.

---

## 5. Verification of `P4-F10` (Firestore Expression Limits & Staff Order/Bill Workflows)

- **Verified Live in Emulator (`REQ5.1`, `REQ1.2`, `P4-F10.1..3`):**
  - Realistic branch-assigned waiter (`role: 'waiter', tenantId: 'tenant_a', branchId: 'branch_1', status: 'active'`) creates order (`200 OK`), reads order (`200 OK`), updates order (`NEW` -> `PREPARING` / `SERVED`, `200 OK`), creates bill (`200 OK`), and settles bill (`paymentStatus: 'paid'`, `200 OK`).
  - Multi-branch manager (`assignedBranchIds: ['branch_1', 'branch_2']`) reads bill (`200 OK`) and adjusts discount (`200 OK`) across `branch_2`.
  - Cross-branch waiter (`branch_2` accessing `branch_1` order/bill), cross-tenant waiter (`tenant_b` accessing `tenant_a` order/bill), cross-tenant owner, and non-existent document reads (`orders/does_not_exist`) all return clean `403 PERMISSION_DENIED` with **zero `maximum of 1000 expressions` errors and zero `Null value error` exceptions**.

---

## 6. Cross-Remediation Regression Results (Re-Run Read-Only)

| Check / Suite | Command | Outcome | Exact Observed Result |
| :--- | :--- | :--- | :--- |
| **Comprehensive 4B Verification (Scratch)** | `powershell -ExecutionPolicy Bypass -File scripts\run-emulator-test.ps1 -Command "node ..."` | Exit `1` | **7 passed, 1 failed**: Security matrices (`REQ1.1`, `REQ1.2`, `REQ2.2`, `REQ3.1`, `REQ3.2`, `REQ4.1`, `REQ5.1`) **PASSED**; `REQ2.1` **FAILED** revealing real `signUpOwner()` step 3 `users/{uid}` `403` against `firestore.rules:457`. |
| **Prompt 4B Targeted Emulator Suite** | `powershell -ExecutionPolicy Bypass -File scripts\run-emulator-test.ps1 -Command "node scripts/test-remediation-4b.mjs"` | Exit `0` | **10 passed, 0 failed** (`REM4B_EXIT=0`). |
| **Phase 8 Security Regression** | `powershell -ExecutionPolicy Bypass -File scripts\run-emulator-test.ps1` | Exit `0` | **49 PASSED, 0 FAILED** (`PHASE8_EXIT=0`). |
| **Prompt 4A Regression Suite** | `npx tsx scripts/test-remediation-4a.ts` | Exit `0` | **16 passed, 0 failed** (`REM4A_EXIT=0`). |
| **Prompt 3A Regression Suite** | `npx tsx scripts/test-remediation-3a.ts` | Exit `0` | **16 / 16 PASSED** (`REM3A_EXIT=0`). |
| **Prompt 3B Regression Suite** | `npx tsx scripts/test-remediation-3b.ts` | Exit `0` | **19 passed, 0 failed** (`REM3B_EXIT=0`). |
| **TypeScript Type Check** | `npx tsc --noEmit` | Exit `0` | **0 errors** (`TSC_EXIT=0`). |
| **Production Vite Build** | `npx vite build` | Exit `0` | **Built cleanly in 13.44s** (`VITE_EXIT=0`, `2296 modules transformed`). |

*(Note: Prior run of `scripts/test-p0a-firestore-security.mjs` on this exact codebase showed 21/28 PASSED and the 7 intentional/fixture failures analyzed in Section 1; `test-wave2a-auth-hardening.mjs` has 1 pre-existing out-of-scope failure on `/api/send-staff-invitation` `400 !== 401` tracked under `P4-F09`.)*

---

## 7. Git & Workspace Diff Verification

- **Current Branch:** `security/firestore-access-control-fixes`
- **HEAD Commit:** `ec0e27f` (`security: complete injection and API input remediation`) — preserved untouched.
- **Tracked Modified Files (`git diff --stat ec0e27f`):** **18 files** (`935 insertions(+), 439 deletions(-)`), matching Prompt 4A (15 API/auth/route files + shared `WorkspaceGuard.tsx`) and Prompt 4B (`firestore.rules`, `src/shared/services/WorkspaceContext.tsx`, `src/routes/WorkspaceGuard.tsx`) with zero unrelated edits.
- **Untracked Files:** `SECURITY_AUDIT_PROMPT_4_AUTHENTICATION_AUTHORIZATION.md`, `SECURITY_PROMPT_4A_FINAL_VERIFICATION.md`, `SECURITY_REMEDIATION_PROMPT_4A_REPORT.md`, `SECURITY_REMEDIATION_PROMPT_4B_REPORT.md`, `SECURITY_PROMPT_4B_FINAL_VERIFICATION.md`, `scripts/test-remediation-4a.ts`, `scripts/test-remediation-4b.mjs`.
- **Commits / Pushes / Merges / Production Deployments:** **None.**

---

## Remaining Risks & Recommended Next Action Before Approval

1. **Fix `signUpOwner` vs `firestore.rules:457` mismatch:** New owner sign-up (`src/shared/firebase/auth.ts:159-169`) fails step 3 creating `users/{uid}` with `tenantId` set while `firestore.rules:457` enforces `tenantId == ''`. Either move owner application provisioning to a verified backend endpoint (Admin SDK) or align `signUpOwner` / `firestore.rules` `Path 3` and `review-application.ts` transactionally.
2. **Add server-side workflow for `OwnerRestaurants.tsx`:** Implement authenticated owner API endpoints (or convert UI flows to `pending_approval` applications reviewed by Super Admin) for creating additional restaurants (`handleSubmitForm`) and toggling restaurant active/suspended status (`confirmToggleStatus`).
3. **Update `test-p0a-firestore-security.mjs` (optional follow-up):** Align legacy assertions (`P0-04-06A/B/C`, `REG-01`) with API endpoints and add `branchId` to `waiter_alpha_uid` and `BILL-ORD_REGRESS_01`.
4. **Remaining Prompt 4 Audit Findings (Unchanged):** `P4-F04`, `P4-F06`, `P4-F08`, and `P4-F09` remain open for subsequent remediation prompts.
