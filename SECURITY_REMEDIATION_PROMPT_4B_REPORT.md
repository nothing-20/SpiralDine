# SPIRALDINE SECURITY REMEDIATION REPORT — PROMPT 4B
## Firestore Support Isolation, Tenant/Settings Hardening, & Rules Expression-Cap Fix (`P4-F05`, `P4-F07`, `P4-F10`)

**Date:** 2026-12-06  
**Branch:** `security/firestore-access-control-fixes`  
**Preserved Baseline Commit:** `ec0e27f` (`security: complete injection and API input remediation`)  
**Scope:** Strictly `P4-F05`, `P4-F07`, and `P4-F10` only (all Prompt 4A changes for `P4-F01`, `P4-F02`, and `P4-F03` preserved intact; `P4-F04`, `P4-F06`, `P4-F08`, and `P4-F09` left untouched for subsequent remediation phases).

---

## 1. Original Findings, Root Causes & Behavioral Changes

### P4-F05: Firestore `supportTickets` Cross-Tenant & Unscoped Role Access
- **File Changed:** `firestore.rules`
- **Root Cause & Before State:**
  - `supportTickets/{ticketId}` relied on an unscoped global role check (`userExists() && getUserData().get('role', '') in ['super_admin', 'super-admin', 'admin', 'owner', 'manager', 'support']`) that ignored tenant ownership (`tenantId`), account lifecycle status (`pending_approval`, `rejected`, `suspended`), and anonymous auth state.
  - Because `users/{uid}` self-registration lets an unapproved applicant create a profile with `role: 'owner', status: 'pending_approval'`, or any active owner/manager of Tenant B hold a qualifying role string, attackers could read and modify Tenant A or platform-wide support tickets.
- **After Remediation (`firestore.rules`):**
  - Removed the unscoped global `admin` / `owner` / `manager` / `support` bypass on `supportTickets/{ticketId}`.
  - Enforced `isSuperAdmin()` for full platform-wide read/update/delete access (`SuperAdminSupport.tsx`).
  - Restricted non-super-admin `read`, `create`, and `update` access to `isActiveSignedInUser()` (`!isAnonymousAuth()` and `users/{uid}.status` in `['active', 'approved']`):
    - **Customers** (`ProfilePage.tsx`): may read/create their own tickets (`customerId == request.auth.uid`) and update allowed ticket details without tampering `status`, `tenantId`, `adminNote`, or `resolvedAt`.
    - **Tenant Managers / Owners**: may read/update only tickets explicitly scoped to their own tenant (`resource.data.get('tenantId', '') != '' && isTenantManager(resource.data.get('tenantId', ''))`).
  - Anonymous users, `pending_approval` / `rejected` / `suspended` owners, and cross-tenant actors are denied (`403 PERMISSION_DENIED`).

---

### P4-F07: Anonymous `systemSettings` Read, Direct Active Tenant Creation & `WorkspaceContext` Self-Heal
- **Files Changed:**
  - `firestore.rules`
  - `src/shared/services/WorkspaceContext.tsx`
  - `src/routes/WorkspaceGuard.tsx`
- **Root Cause & Before State:**
  - `firestore.rules` permitted unauthenticated/anonymous reads on `systemSettings/{settingsId}` (exposing platform lock/admin configuration) and `featureFlags/{flagId}`.
  - `tenants/{tenantId}` and `restaurants/{tenantId}` client rules allowed authenticated users to create active tenant/restaurant documents (`status: 'active'`) directly from client SDK calls or escalate `pending_approval` status via client updates.
  - `src/shared/services/WorkspaceContext.tsx` contained a `"Self-healing tenant"` fallback that wrote missing `tenants/{id}` and `restaurants/{id}` documents from the browser via `setDoc`, fabricated an active tenant workspace in memory (`if (isOwner)`) when tenant records were missing, and contained dead `setDoc` writes to client-immutable `users/{uid}.branchId`.
  - `src/routes/WorkspaceGuard.tsx` allowed `if (isOwner) return <Outlet />;` to bypass missing, invalid, or suspended tenant workspace errors.
- **After Remediation:**
  - **`firestore.rules`:**
    - `systemSettings/{settingsId}`: `allow read, write: if isSuperAdmin();` (blocks anonymous, customer, staff, and owner reads/writes).
    - `featureFlags/{flagId}`: `allow read: if isAuth() && !isAnonymousAuth(); allow write: if isSuperAdmin();`.
    - `tenants/{tenantId}` & `restaurants/{tenantId}`: client `create` is allowed only for `isSuperAdmin()` or `isActiveSignedInUser()` with `ownerUid == request.auth.uid && status == 'pending_approval'` (preserving `signUpOwner` onboarding while blocking direct `status: 'active'` creation); client `update` enforces immutable `ownerUid` and `status` so applicants cannot self-activate `pending_approval -> active`.
  - **`src/shared/services/WorkspaceContext.tsx`:**
    - Removed client self-healing creation of `tenants/{id}` and `restaurants/{id}` docs and removed `if (isOwner)` active-tenant fabrication when `!tenantData` (now fails closed with `'workspace-unavailable'` for all roles including owners).
    - Enforced `'tenant-suspended'` for owners when the loaded tenant status is non-active.
    - Removed the dead `setDoc` import and obsolete client `setDoc(doc(db, 'users', user.uid), { branchId ... })` mutations.
  - **`src/routes/WorkspaceGuard.tsx`:**
    - Restricted the owner `validationError` route exception strictly to `'subscription-expired'` (redirecting to `/owner/billing`) and removed the generic `if (isOwner) return <Outlet />;` bypass for `'workspace-unavailable'` and `'tenant-suspended'`.

---

### P4-F10: Firestore Rules 1,000-Expression Limit Overflow on Orders & Bills
- **File Changed:** `firestore.rules`
- **Root Cause & Before State:**
  - Role/tenant helpers (`isSuperAdmin`, `isTenantOwner`, `isTenantStaff`, `isTenantManager`, `hasBranchAccess`) expanded nested sub-helper calls repeatedly per rule evaluation (e.g., `hasBranchAccess` invoked `isTenantStaff` and `isTenantOwner`, each repeating `isSuperAdmin()`, `userExists()`, and `getUserData()`).
  - Additionally, the fallback rule `match /{subcollection}/{docId}` under `/restaurants/{tenantId}` evaluated `isSuperAdmin()` and `isTenantStaff()` before checking `!(subcollection in [...])` exclusions, causing the Firestore Rules engine to hit the 1,000-expression evaluation limit when staff queried/wrote `/orders` or `/bills`, and causing `Null value error` when `resource.data` was dereferenced on missing documents.
- **After Remediation (`firestore.rules`):**
  - Added canonical `isActiveUserStatus(statusVal)` (`['active', 'approved']`) and `isActiveSignedInUser()`.
  - Flattened `isSuperAdmin()`, `isTenantOwner()`, `isTenantStaff()`, `isTenantManager()`, and `hasBranchAccess()` to perform single-read resolution (`let uExists = userExists(); let src = uExists ? getUserData() : request.auth.token;`), ensuring live `users/{uid}` overrides stale custom claims while drastically shrinking compiled rule expression depth.
  - Added explicit null guards (`resource != null ? resource.data.get('branchId', '') : ''`) on `/orders/{orderId}` and `/bills/{billId}` `allow get` rules.
  - Rewrote the `/restaurants/{tenantId}` child fallback `match /{subcollection}/{docId}` so `!(subcollection in [...])` short-circuits first and delegates to single-call `hasBranchAccess`.

---

## 2. Exact Files Changed / Added

### Prompt 4B Modified Tracked Files
1. `firestore.rules` (hardened helpers, `systemSettings`, `featureFlags`, `supportTickets`, `tenants`, `restaurants`, `/orders`, `/bills`, and subcollection fallback; `+197 / -192` lines across Prompt 4B edits)
2. `src/shared/services/WorkspaceContext.tsx` (removed self-heal writes, removed owner missing-tenant fabrication, enforced suspended-tenant state, removed dead `branchId` writes)
3. `src/routes/WorkspaceGuard.tsx` (removed `if (isOwner)` bypass for unavailable/suspended workspaces; also holds preserved Prompt 4A guard hardening)

### Prompt 4A Preserved Tracked Files (15 untouched in Prompt 4B + `WorkspaceGuard.tsx` above)
- `api/_lib/authMiddleware.ts`
- `api/_lib/billingAuth.ts`
- `api/_lib/firebaseAdminAuth.ts`
- `api/_lib/payments/paymentAuthorization.ts`
- `api/_lib/staffActivateHandler.ts`
- `api/_lib/waiterAuthMiddleware.ts`
- `api/orders/create.ts`
- `api/owner/customers.ts`
- `api/send-email.ts`
- `api/special-benefits/_eligibility.ts`
- `src/routes/AdminGuard.tsx`
- `src/routes/ProtectedRoute.tsx`
- `src/shared/domain/users/types.ts`
- `src/shared/services/AuthContext.tsx`
- `src/shared/services/roleResolver.ts`

### Prompt 4B Added Files
- `scripts/test-remediation-4b.mjs` (10-case Firestore Emulator + static WorkspaceContext/WorkspaceGuard verification suite)
- `SECURITY_REMEDIATION_PROMPT_4B_REPORT.md` (this report)

---

## 3. Emulator Verification: Before vs. After & Full Post-Edit Suite Results

### Before vs. After Emulator Comparison (`P4-F05`, `P4-F07`, `P4-F10`)
- **Pre-fix `prompt4-firestore-rules-poc.mjs` (`task-13949`, Emulator):** 5 passed, 0 failed — confirmed active exploit paths for `P4-F05` (`pending_approval` owner reading/updating Tenant A `supportTickets`) and `P4-F07` (anonymous read of `systemSettings/platformAdminLock` and direct client creation of `tenants/rogue-active-tenant` with `status: 'active'`).
- **Pre-fix `node scripts/test-p0a-firestore-security.mjs` (`task-13949`, Emulator):** `21/28 PASSED (75%), 7 FAILED` — `REG-02`, `REG-03`, and `REG-04` returned `Unable to evaluate the expression as the maximum of 1000 expressions to evaluate has been reached.` (`L729`, `L733`, `L857`, `L863`, `L1155`, `L1169`, `L1181`) and `Null value error.` (`L714`), reproducing `P4-F10`.
- **Post-fix `node scripts/test-remediation-4b.mjs` (Emulator):** **10 passed, 0 failed** (`REM4B_EXIT=0`):
  - `P4-F05.1`: Self-registered `pending_approval` owner blocked (`403`) from reading/updating other tenant/customer `supportTickets`.
  - `P4-F05.2`: Cross-tenant active owner and suspended same-tenant owner blocked (`403`) from `supportTickets`.
  - `P4-F05.3`: Anonymous guest and unrelated Customer B blocked (`403`) from `supportTickets`.
  - `P4-F05.4`: Customer A ticket create/read/description-edit (`200`) with status tampering blocked (`403`), Tenant A owner tenant-ticket read (`200`) with unscoped platform ticket blocked (`403`), and Super Admin resolution (`200`).
  - `P4-F07.1`: Anonymous, customer, and owner blocked (`403`) from `systemSettings` and anonymous blocked (`403`) from `featureFlags`; Super Admin allowed (`200`).
  - `P4-F07.2`: Direct `status: 'active'` `tenants`/`restaurants` creation blocked (`403`), `pending_approval` onboarding allowed (`200`), applicant self-activation update blocked (`403`), approved owner settings update allowed (`200`).
  - `P4-F07.3`: Verified zero client `setDoc` writes to `tenants`/`restaurants` or `'Self-healing tenant'` or `if (isOwner)` bypass in `WorkspaceContext.tsx` and `WorkspaceGuard.tsx`.
  - `P4-F10.1`: Branch-assigned waiter creates/reads/updates branch order (`200`) within expression budget.
  - `P4-F10.2`: Branch waiter settles bill (`200`) and multi-branch manager adjusts bill across assigned branches (`200`).
  - `P4-F10.3`: Cross-branch waiter, cross-tenant owner, missing doc read (no `Null value error`), and customer bill total tampering strictly blocked (`403`) with zero `1000 expressions` errors; legitimate diner split update succeeds (`200`).
- **Post-fix `node scripts/test-p0a-firestore-security.mjs` (`steps/13991`, Emulator):** `21/28 PASSED (75%), 7 FAILED` — **zero `1000 expressions` or `Null value error` messages remain**. The 7 failures reflect earlier security hardenings and legacy P0 test fixture assumptions:
  - `P0-04-06A`, `P0-04-06B`, `P0-04-06C`: test direct client-side staff profile activation in Firestore, intentionally disabled in favor of `api/_lib/staffActivateHandler.ts`.
  - `REG-01`: tests direct client-side anonymous order creation in Firestore, intentionally disabled in favor of `/api/orders/create`.
  - `REG-02`, `REG-03`, `REG-04`: test fixture seeds `waiter_alpha_uid` without a matching `branchId` / `assignedBranchIds` and omits `ORD_REGRESS_01` setup in `REG-02`, returning clean `403 PERMISSION_DENIED` rather than expression overflow.

### Post-Final-Edit Suite Results

| Command | Outcome | Exact Cases Passed / Failed / Notes |
| :--- | :--- | :--- |
| `powershell -ExecutionPolicy Bypass -File scripts\run-emulator-test.ps1 -Command "node scripts/test-remediation-4b.mjs"` | Exit `0` | **10 passed, 0 failed** (`P4-F05`, `P4-F07`, `P4-F10` emulator + static checks). |
| `powershell -ExecutionPolicy Bypass -File scripts\run-emulator-test.ps1` (`test-phase8-security-regression.js`) | Exit `0` | **49 PASSED, 0 FAILED** in live Firestore Emulator. |
| `powershell -ExecutionPolicy Bypass -File scripts\run-emulator-test.ps1 -Command "node scripts/test-p0a-firestore-security.mjs"` | Emulator script exit `1` | **21/28 PASSED (75%), 7 FAILED** (legacy P0 fixtures/client-write expectations; **0** `1000 expressions` / **0** `Null value error`). |
| `npx tsc --noEmit` | Exit `0` | TypeScript compilation passed with zero errors. |
| `npx vite build` | Exit `0` | Production frontend bundle built cleanly (`built in 14.06s`). |
| `npx tsx scripts/test-remediation-4a.ts` | Exit `0` | **16 passed, 0 failed**. |
| `npx tsx scripts/test-remediation-3a.ts` | Exit `0` | **16 / 16 PASSED**. |
| `npx tsx scripts/test-remediation-3b.ts` | Exit `0` | **19 passed, 0 failed**. |
| `npx tsx scripts/test-waiter-security-foundation.ts` | Exit `0` | **16 of 16 PASSED**. |
| `npx tsx scripts/test-waiter-orders.ts` | Exit `0` | **14 / 14 PASSED**. |
| `npx tsx scripts/test-waiter-billing.ts` | Exit `0` | **16 PASSED, 0 FAILED**. |
| `npx tsx scripts/test-waiter-menu.ts` | Exit `0` | **7 Passed, 0 Failed**. |
| `npx tsx scripts/test-waiter-mutations-remediation.ts` | Exit `0` | **24 / 24 PASSED**. |
| `npx tsx scripts/test-waiter-service-alerts.ts` | Exit `0` | **30 passed, 0 failed**. |
| `npx tsx scripts/test-waiter-shift-management.ts` | Exit `0` | **44 passed, 0 failed**. |
| `npx tsx scripts/test-custom-password-reset.ts` | Exit `0` | **16 / 16 PASSED**. |
| `node scripts/test-super-admin-auth.js` | Exit `0` | **ALL AUTHORIZATION & ROUTE GUARD TESTS PASSED**. |
| `node scripts/test-wave2a-auth-hardening.mjs` | Exit `1` | **27 passed, 1 failed** (pre-existing out-of-scope `/api/send-staff-invitation` `400 !== 401`, tracked as `P4-F09`). |

---

## 4. Remaining Limitations, Tradeoffs & Out-of-Scope Findings

1. **Intentional Client Active-Tenant Creation Tradeoff (`OwnerRestaurants.tsx`):**
   - Because `restaurants` and `tenants` client `create` rules now enforce `status == 'pending_approval'` for non-super-admin callers, any owner UI action that attempts direct client-side creation of an immediately `'active'` restaurant/tenant document (`src/apps/owner/pages/OwnerRestaurants.tsx`) is blocked by Firestore Rules unless routed through an authorized server-side/Admin provisioning workflow or submitted as `'pending_approval'`.
2. **Legacy P0 Test Harness Alignment:**
   - `scripts/test-p0a-firestore-security.mjs` still asserts deprecated direct client staff activation (`P0-04-06A/B/C`), direct anonymous client order creation (`REG-01`), and a branchless `waiter_alpha_uid` profile in `REG-02/03/04`; updating that legacy harness was kept out of scope for Prompt 4B while `scripts/test-remediation-4b.mjs` validates the active branch-scoped operational contracts.
3. **Out-of-Scope Prompt 4 Findings (Untouched):**
   - `P4-F04`, `P4-F06`, `P4-F08`, and `P4-F09` from [SECURITY_AUDIT_PROMPT_4_AUTHENTICATION_AUTHORIZATION.md](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/SECURITY_AUDIT_PROMPT_4_AUTHENTICATION_AUTHORIZATION.md) remain open for subsequent remediation prompts.

---

## 5. Git Status Snapshot

- **Branch:** `security/firestore-access-control-fixes`
- **HEAD Commit:** `ec0e27f` (`security: complete injection and API input remediation`) — preserved untouched
- **Tracked Modified Files:** 18 total across uncommitted Prompt 4A + Prompt 4B (`api/_lib/*`, `api/orders/create.ts`, `api/owner/customers.ts`, `api/send-email.ts`, `api/special-benefits/_eligibility.ts`, `firestore.rules`, `src/routes/*`, `src/shared/*`)
- **Untracked Files:** `SECURITY_AUDIT_PROMPT_4_AUTHENTICATION_AUTHORIZATION.md`, `SECURITY_PROMPT_4A_FINAL_VERIFICATION.md`, `SECURITY_REMEDIATION_PROMPT_4A_REPORT.md`, `SECURITY_REMEDIATION_PROMPT_4B_REPORT.md`, `scripts/test-remediation-4a.ts`, `scripts/test-remediation-4b.mjs`
- **Commits / Pushes / Merges / Deployments:** None.
