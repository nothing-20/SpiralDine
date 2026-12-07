# SPIRALDINE SECURITY REMEDIATION REPORT — PROMPT 4B COMPATIBILITY
## Resolving Owner Registration & Multi-Restaurant Lifecycle Compatibility Gaps (`Gap 1` & `Gap 2`)

**Date:** 2026-12-06  
**Branch:** `security/firestore-access-control-fixes`  
**Preserved Baseline Commit:** `ec0e27f` (`security: complete injection and API input remediation`)  
**Scope:** Strictly the two functional compatibility gaps documented in [SECURITY_PROMPT_4B_FINAL_VERIFICATION.md](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/SECURITY_PROMPT_4B_FINAL_VERIFICATION.md) — **Gap 1 (New Owner Registration)** and **Gap 2 (Multi-Restaurant Creation & Lifecycle Management)** — while preserving every Prompt 4A and Prompt 4B security control.

---

## 1. Root Causes Resolved

1. **Gap 1 — New Owner Registration (`signUpOwner` vs. `firestore.rules:457`):**
   - `signUpOwner()` (`src/shared/firebase/auth.ts`) previously generated a tenant ID in the browser and attempted client-side Firestore writes to `tenants/{tenantId}`, `restaurants/{tenantId}`, `users/{uid}`, and `restaurantApplications/{tenantId}`. Because `users/{userId}` `allow create` (`firestore.rules:457`) enforces `tenantId == ''` on self-registered owner applications, step 3 failed `403 PERMISSION_DENIED`.
2. **Gap 2 — Multi-Restaurant Creation & Lifecycle Management (`OwnerRestaurants.tsx`):**
   - `OwnerRestaurants.tsx` attempted direct client `setDoc` writes with `status: 'active'` (`handleSubmitForm`) and direct client `updateDoc` status toggles (`confirmToggleStatus`). Hardened `firestore.rules` (`P4-F07`) intentionally rejects both (`403`), and no server-side endpoint existed for authenticated approved owners. In addition, `/branches/{branchId}` writes on secondary owned restaurants needed explicit active-`ownerUid` authorization where `users/{uid}.tenantId` holds the owner's primary tenant.

---

## 2. Authorization Architecture & Implementation Details

### Gap 1: Server-Side Owner Registration (`POST /api/owner/register`)
- **Added [api/owner/register.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/owner/register.ts):**
  - Verifies Firebase ID token strictly via `requireNonAnonymousUser(req, { checkRevoked: true, loadUserProfile: true, allowPendingApproval: true, allowCachedRevocation: false })` and enforces IP rate limiting (`enforceRateLimit`, 10 req/min).
  - Rejects unauthenticated (`401`), anonymous (`403`), existing customer/staff/super-admin accounts (`403 ROLE_CONFLICT`), restricted statuses (`suspended`/`disabled`/`revoked`/`deleted`/`rejected` -> `403`), and duplicate registrations (`409 APPLICATION_ALREADY_EXISTS`).
  - Explicitly rejects (`403`) any client-supplied `tenantId`, mismatched `ownerUid`, non-`'owner'` `role`, or non-`'pending_approval'` `status`.
  - Allocates a cryptographic collision-checked `tenantId` (`${slug}-${randomHex(3)}`) **server-side inside an Admin SDK Firestore transaction**, atomically creating:
    - `tenants/{tenantId}` (`status: 'pending_approval'`, `ownerUid: authUser.uid`)
    - `restaurants/{tenantId}` (`status: 'pending_approval'`, `ownerUid: authUser.uid`)
    - `restaurantApplications/{tenantId}` (`status: 'pending_approval'`, `ownerUid: authUser.uid`)
    - `users/{authUser.uid}` (`role: 'owner'`, `status: 'pending_approval'`, `tenantId`)
- **Updated [src/shared/firebase/auth.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/shared/firebase/auth.ts) (`signUpOwner`):**
  - Creates Firebase Auth credentials, calls `POST /api/owner/register` with a fresh Bearer token (cleaning up the newly created Auth user if provisioning fails before application creation), preserves the non-blocking `/api/notify-admin-registration` dispatch (passing authoritative `{ applicationId, tenantId }`), and refreshes the ID token.
- **Updated [api/super-admin/review-application.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/super-admin/review-application.ts):**
  - On `approve`, ensures `users/{ownerUid}` retains/receives `tenantId` (when not already bound to a primary tenant), `role: 'owner'` (if unset), and `status: 'active'`, and calls `invalidateAuthRevocationCache(ownerUid)`.
- **Firestore Rules Preservation:**
  - `users/{userId}` `Path 3` retains `tenantId == ''` for direct client SDK calls, and `tenants`/`restaurants` rules continue to forbid client `status: 'active'` creation or self-activation.

### Gap 2: Multi-Restaurant Portfolio & Lifecycle API (`POST / PATCH /api/owner/restaurants`)
- **Added [api/owner/restaurants.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/owner/restaurants.ts):**
  - Verifies caller via `requireAuthenticatedUser(req, { allowAnonymous: false, checkRevoked: true, loadUserProfile: true, allowCachedRevocation: false })` with live `users/{uid}` profile (`USER_NOT_FOUND` if missing, `USER_INACTIVE` if non-active), strict role allowlist (`owner`, `restaurant_owner`, verified `super_admin` — denying `customer`, `waiter`, `manager`, `kitchen`, `cashier`, etc. with `403 INSUFFICIENT_ROLE`), and rate limiting (`30 req/min`).
  - **`POST` (Add Restaurant):**
    - Verifies the requesting non-super-admin owner already holds an **active, approved primary tenant** (`authUser.tenantId` exists, primary `tenants`/`restaurants` doc is active, and ownership matches `authUser.uid` — blocking `pending_approval`/suspended owners with `403 TENANT_NOT_ACTIVE`).
    - Rejects client-supplied `id`/`tenantId`, mismatched `ownerUid`, and forged non-`'active'` statuses (`403`).
    - Generates canonical `restId` server-side (`rest-<ts>-<hex>`), writes `restaurants/{restId}`, `tenants/{restId}` (`parentTenantId: primaryTenantId`, `ownerUid: authUser.uid`, `status: 'active'`), and an `auditLogs` entry atomically.
  - **`PATCH` (`action: 'update_status' | 'update_details'`):**
    - Enforces cross-tenant & ownership verification (`docOwnerUid === authUser.uid` and `parentTenantId` alignment) inside a Firestore transaction, and rejects `ownerUid`/`tenantId` reassignment (`403 IMMUTABLE_OWNERSHIP`).
    - `update_status`: Restricts owner targets strictly to `'active'` or `'suspended'`, forbids owners from activating `pending_approval`/`pending_review`/`rejected`/`more_info_required`/`deleted`/`terminated` records (`403 PENDING_ACTIVATION_FORBIDDEN`), rejects no-op/invalid transitions (`400`), and updates both `restaurants/{id}` and `tenants/{id}` + `auditLogs` atomically.
    - `update_details`: Updates sanitized metadata (`name`, `city`, `address`, `phone`, `cuisine`, `planTier`) while rejecting inline `status` escalation (`403`).
- **Updated [src/apps/owner/pages/OwnerRestaurants.tsx](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/apps/owner/pages/OwnerRestaurants.tsx):**
  - Migrated `handleSubmitForm` (create & edit) and `confirmToggleStatus` to authenticated `fetch('/api/owner/restaurants', ...)` calls with fresh Firebase ID tokens; removed direct client `setDoc`/`updateDoc` writes to top-level `restaurants` and `tenants` in those flows, while preserving branch management (`handleSubmitBranch`) and manager assignment (`handleSaveManager`).
- **Targeted Rule Alignment ([firestore.rules](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/firestore.rules#L707-L719)):**
  - Updated `match /branches/{branchId}` (and only that matcher) to also allow writes by an active verified `owner`/`restaurant_owner` matching `restaurants/$(tenantId).data.ownerUid == request.auth.uid`, enabling branch management on secondary restaurants without altering `supportTickets` (`P4-F05`), `systemSettings`/`tenants` locks (`P4-F07`), or `P4-F10` order/bill expression complexity.

---

## 3. Exact Files Changed / Added in Prompt 4B Compatibility Remediation

### Modified Files (4)
1. [src/shared/firebase/auth.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/shared/firebase/auth.ts) (`signUpOwner` migrated to `/api/owner/register`)
2. [api/super-admin/review-application.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/super-admin/review-application.ts) (`tenantId`/`role` consistency on approval + revocation cache invalidation)
3. [src/apps/owner/pages/OwnerRestaurants.tsx](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/apps/owner/pages/OwnerRestaurants.tsx) (`handleSubmitForm` & `confirmToggleStatus` migrated to `/api/owner/restaurants`)
4. [firestore.rules](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/firestore.rules#L707-L719) (`branches/{branchId}` write rule supporting secondary restaurant `ownerUid`)

### Added Files (4)
1. [api/owner/register.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/owner/register.ts)
2. [api/owner/restaurants.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/owner/restaurants.ts)
3. [scripts/test-remediation-4b-compat.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/scripts/test-remediation-4b-compat.ts) (10 automated test cases covering Gap 1 & Gap 2)
4. [SECURITY_REMEDIATION_PROMPT_4B_COMPATIBILITY_REPORT.md](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/SECURITY_REMEDIATION_PROMPT_4B_COMPATIBILITY_REPORT.md) (this report)

*(All 15 untouched Prompt 4A modified files plus `src/routes/WorkspaceGuard.tsx` and `src/shared/services/WorkspaceContext.tsx` from Prompt 4A/4B remain preserved.)*

---

## 4. Verification Commands & Exact Observed Results

| Check / Suite | Command | Outcome | Exact Observed Result |
| :--- | :--- | :--- | :--- |
| **Prompt 4B Compatibility Suite** | `npx tsx scripts/test-remediation-4b-compat.ts` | Exit `0` | **10 passed, 0 failed** (`COMPAT_EXIT=0`): unauth/anon/role rejection, spoofed `tenantId`/`ownerUid`/`role`/`status` rejection, server `tenantId` provisioning + `admin_registration` email preservation + duplicate `409`, pending owner blocking, approved multi-restaurant creation + edit + `active<->suspended` lifecycle transitions, cross-tenant denial, pending activation denial, post-approval capability, and static migration check. |
| **Prompt 4B Emulator Suite** | `powershell -ExecutionPolicy Bypass -File scripts\run-emulator-test.ps1 -Command "node scripts/test-remediation-4b.mjs"` | Exit `0` | **10 passed, 0 failed** (`REM4B_EXIT=0`). |
| **Phase 8 Firestore Regression** | `powershell -ExecutionPolicy Bypass -File scripts\run-emulator-test.ps1` | Exit `0` | **49 PASSED, 0 FAILED** (`PHASE8_EXIT=0`). |
| **Secondary Branch Emulator Check** | `powershell -ExecutionPolicy Bypass -File scripts\run-emulator-test.ps1 -Command "node ..."` | Exit `0` | **3/3 checks passed** (`BRANCH_EMU_EXIT=0`): Owner A writes branch on owned secondary restaurant (`200`), Owner B blocked (`403`), pending owner blocked (`403`). |
| **Prompt 4A Regression Suite** | `npx tsx scripts/test-remediation-4a.ts` | Exit `0` | **16 passed, 0 failed** (`REM4A_EXIT=0`). |
| **Prompt 3A Regression Suite** | `npx tsx scripts/test-remediation-3a.ts` | Exit `0` | **16 / 16 PASSED** (`REM3A_EXIT=0`). |
| **Prompt 3B Regression Suite** | `npx tsx scripts/test-remediation-3b.ts` | Exit `0` | **19 passed, 0 failed** (`REM3B_EXIT=0`). |
| **TypeScript Type Check** | `npx tsc --noEmit` | Exit `0` | **0 errors** (`TSC_EXIT=0`). |
| **Production Vite Build** | `npx vite build` | Exit `0` | **Built cleanly in 13.35s** (`VITE_EXIT=0`, `2296 modules transformed`). |
| **Waiter Security Foundation** | `npx tsx scripts/test-waiter-security-foundation.ts` | Exit `0` | **16 of 16 tests PASSED** (`WSEC_EXIT=0`). |
| **Waiter Orders** | `npx tsx scripts/test-waiter-orders.ts` | Exit `0` | **14 / 14 PASSED** (`WORD_EXIT=0`). |
| **Waiter Billing** | `npx tsx scripts/test-waiter-billing.ts` | Exit `0` | **16 PASSED, 0 FAILED** (`WBILL_EXIT=0`). |
| **Waiter Menu** | `npx tsx scripts/test-waiter-menu.ts` | Exit `0` | **7 Passed, 0 Failed** (`WMENU_EXIT=0`). |
| **Waiter Mutations** | `npx tsx scripts/test-waiter-mutations-remediation.ts` | Exit `0` | **24 PASSED** (`WMUT_EXIT=0`). |
| **Waiter Service Alerts** | `npx tsx scripts/test-waiter-service-alerts.ts` | Exit `0` | **30 passed, 0 failed** (`WALERT_EXIT=0`). |
| **Waiter Shift Management** | `npx tsx scripts/test-waiter-shift-management.ts` | Exit `0` | **44 passed, 0 failed** (`WSHIFT_EXIT=0`). |
| **Custom Password Reset** | `npx tsx scripts/test-custom-password-reset.ts` | Exit `0` | **16 / 16 passed** (`PWDRST_EXIT=0`). |
| **Super Admin Auth & Routing** | `node scripts/test-super-admin-auth.js` | Exit `0` | **ALL AUTHORIZATION & ROUTE GUARD TESTS PASSED** (`SA_EXIT=0`). |
| **Wave 2A Auth Hardening** | `node scripts/test-wave2a-auth-hardening.mjs` | Exit `1` | **27 passed, 1 failed** (`W2A_EXIT=1`): pre-existing out-of-scope failure on `/api/send-staff-invitation` (`400 !== 401`, tracked under `P4-F09`). |

---

## 5. Remaining Risks & Git Status

- **Scope Boundary:** `P4-F04`, `P4-F06`, `P4-F08`, and `P4-F09` remain untouched for subsequent remediation prompts.
- **Residual Operational Note:** Secondary restaurants created via `/api/owner/restaurants` carry `ownerUid: authUser.uid` while `users/{uid}.tenantId` remains the owner's primary tenant; top-level edits, status toggles, and branch management work cleanly across primary and secondary restaurants, while tenant-wide operational subcollections (`orders`, `tables`, `employees`) on secondary tenants require matching `tenantId` membership (or switching workspace context if multi-tenant staff switching is introduced later).
- **Git Status:**
  - **Branch:** `security/firestore-access-control-fixes`
  - **HEAD Commit:** `ec0e27f` (`security: complete injection and API input remediation`) — preserved untouched
  - **Modified Tracked Files:** 21 (`api/_lib/*`, `api/orders/create.ts`, `api/owner/customers.ts`, `api/send-email.ts`, `api/special-benefits/_eligibility.ts`, `api/super-admin/review-application.ts`, `firestore.rules`, `src/apps/owner/pages/OwnerRestaurants.tsx`, `src/routes/*`, `src/shared/*`)
  - **Untracked Files:** `SECURITY_AUDIT_PROMPT_4_AUTHENTICATION_AUTHORIZATION.md`, `SECURITY_PROMPT_4A_FINAL_VERIFICATION.md`, `SECURITY_PROMPT_4B_FINAL_VERIFICATION.md`, `SECURITY_REMEDIATION_PROMPT_4A_REPORT.md`, `SECURITY_REMEDIATION_PROMPT_4B_REPORT.md`, `SECURITY_REMEDIATION_PROMPT_4B_COMPATIBILITY_REPORT.md`, `api/owner/register.ts`, `api/owner/restaurants.ts`, `scripts/test-remediation-4a.ts`, `scripts/test-remediation-4b-compat.ts`, `scripts/test-remediation-4b.mjs`
  - **Commits / Pushes / Merges / Deployments:** None.
