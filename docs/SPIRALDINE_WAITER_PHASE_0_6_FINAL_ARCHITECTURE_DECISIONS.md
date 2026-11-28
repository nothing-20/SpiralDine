# SPIRALDINE WAITER — PHASE 0.6: FINAL ARCHITECTURAL DECISIONS & PHASE 1 GATE
## Authoritative Architecture Blueprint, Residual Risk Analysis & Phase 1 Execution Contract

- **Project:** SpiralDine Multi-Tenant Restaurant SaaS Platform
- **Component:** Native Android Waiter Module (`:waiter`)
- **Package:** `com.spiraldine.waiter`
- **Audit Roles:** Principal Software Architect, Firebase Security Engineer, Payment Systems Architect, Senior Android Engineer
- **Audit Date:** November 2026
- **Status:** Phase 0.6 Audit Complete — All 6 Deliverables Produced — Implementation Gate Ready

---

## 1. Resolved Architectural Decisions

Following exhaustive source-code-level verification, the following six core architectural decisions are permanently resolved for the native Android Waiter application:

### Decision 1: Shared Tablet Authentication & Staff Identity
- **Ruling:** **Zero local-only PIN identity switching.** A local PIN cannot change the server-side acting staff identity because the backend derives staff attribution strictly from the authenticated Firebase ID token (`api/orders/create.ts#L137-L177`, `L731-L736`).
- **Implementation:** The 4-digit PIN is strictly an **on-device UI lock** for the active authenticated user. Switching staff identity requires an authentic Firebase Auth sign-in (`FirebaseAuth.signInWithEmailAndPassword`). Fast PIN login is deferred to Phase 2+ pending creation of a secure serverless endpoint (`POST /api/auth/staff-pin-login`).

### Decision 2: Authoritative Employee Status & Deactivation
- **Ruling:** **Fail-Closed Dual Verification.** The backend queries `/users/{uid}` and enforces `{ checkRevoked: true, loadUserProfile: true }` (`api/_lib/authMiddleware.ts#L470`), while Firestore security rules query `/employees/{uid}` (`firestore.rules#L54`).
- **Implementation:** Deactivating an employee in the management console immediately revokes refresh tokens and marks both documents `inactive`. The Android app catches HTTP 403 `USER_INACTIVE`, instantly purges local Room caches, and terminates the session.

### Decision 3: Payment Settlement & Reconciliation
- **Ruling:** **Zero Blind Retries.** A financial settlement action in the `UNKNOWN` state (caused by network timeout or process death) must **never be auto-replayed by background workers**.
- **Implementation:** The client adopts the 5-state payment model (`NOT_SUBMITTED`, `SUBMITTED`, `UNKNOWN`, `CONFIRMED`, `FAILED`). In the `UNKNOWN` state, the client executes an Authoritative Lookup on `/restaurants/{tenantId}/bills/BILL-{orderId}`. If `paid`, it marks confirmed; if `pending`, it prompts the server to re-tender.

### Decision 4: Offline Order Idempotency
- **Ruling:** **Client-Generated Deterministic Order IDs.**
- **Implementation:** The client generates `ORD-{YYYYMMDD}-{RANDOM6}` and submits it as `body.orderId` and `body.idempotencyKey`. Verified in `api/orders/create.ts#L290-L320`, retrying an order with the same key returns HTTP 200 with `isDuplicate: true` and the existing document, generating zero duplicate KOT tickets, zero duplicate print jobs, and zero duplicate inventory deductions.

### Decision 5: Canonical Status Alignment
- **Ruling:** **Strict Ingestion Normalization & Zero Invented Database Enums.**
- **Implementation:** Persisted document fields are strictly title-case for tables (`Available`, `Occupied`, `Cleaning`, `Reserved`, `Disabled`) and uppercase for items/orders (`NOT_STARTED`, `PREPARING`, `READY`, `SERVED`, `COMPLETED`, `CANCELLED`). Transitory UI presentation badges ("Waiting Food", "Food Ready", "Billing") are derived dynamically in Kotlin ViewModels and never written to Firestore.

### Decision 6: Tier C Firestore Direct Operations
- **Ruling:** **Operational State Only; Decoupled from Financials.**
- **Implementation:** Direct Firestore writes are restricted to non-financial operational toggles (`status: 'Cleaning'`, `status: 'resolved'`). Table claiming and releasing require client-side `runTransaction` verifying preconditions. Completing cleaning is strictly a table reset and is forbidden from touching order payment statuses.

---

## 2. Residual Security Risks & Mitigations

| Risk | Threat Description | Architectural Mitigation | Status |
| :--- | :--- | :--- | :---: |
| **Firestore Branch Isolation Gap** | `firestore.rules#L546` does not verify `branchId` match for staff table updates. | Handheld Android repository enforces `branchId` filter in local Room queries and injects `branchId` in all writes. | **Mitigated in Client** |
| **Client-Side Cash Settlement** | Sequential writes to `bills` and `orders` risk partial failure if connection drops mid-write. | Enqueue settlement in local Room queue with strict transaction; migrate to `/api/billing/settle` post-MVP. | **Mitigated in Client** |
| **Handheld Physical Theft** | Unlocked tablet left unattended on a dining table. | Android KeyStore-backed 3-minute inactivity PIN lock screens data and requires 4-digit PIN to resume. | **Mitigated in Client** |

---

## 3. Backend APIs Required Before P0/P1

**ZERO new backend APIs are required for P0 or P1.**

The P0/P1 MVP scope relies **100% upon existing, production-verified Tier A serverless backend endpoints**:
1. `POST /api/orders/create` (Order creation, pricing, KOT ticket, PrintJob dispatch)
2. `PATCH /api/orders/[id]/items/[itemId]/status` (Single dish serving, status transitions)
3. `PATCH /api/orders/[id]/items/bulk-status` (Bulk tray serving)
4. `POST /api/orders/[id]/cancel` (Order cancellation, inventory restock)
5. `POST /api/orders/[id]/kot/reprint` (KOT ticket reprinting)
6. `POST /api/payments/create-order` (Razorpay payment order generation)
7. `POST /api/payments/verify` (Razorpay HMAC signature verification)

---

## 4. Features Excluded from MVP (Deferred to P2 / Post-MVP)

The following features are explicitly **excluded from the initial MVP release** to prevent operational failure:
1. **Multi-Collection Table Transfers:** Excluded until `POST /api/tables/[id]/transfer` is built.
2. **Table Merging:** Excluded until backend merge transaction endpoint is built.
3. **Split Invoicing / Split Billing:** Excluded due to absence of fractional invoice database schema.
4. **Payment Refunds:** Excluded due to absence of refund endpoints or ledger models.
5. **Cashfree Gateway:** Excluded (zero implementation in repository).
6. **Fast PIN Staff Identity Switching:** Excluded until `POST /api/auth/staff-pin-login` is built.

---

## 5. Exact Phase 1 Implementation Scope

- **Target Module:** `:waiter`
- **Package:** `com.spiraldine.waiter`
- **Components to Implement in Phase 1:**
  1. Add `include(":waiter")` to `android/settings.gradle.kts`.
  2. Create `android/waiter/build.gradle.kts` matching `:kitchen` configuration (compileSdk 36, minSdk 24, Compose BOM, Room 2.6.1, Retrofit 2, Firebase BOM 33.7.0).
  3. Create `SpiralDineWaiterApplication.kt` and `MainActivity.kt`.
  4. Implement `StaffAuthManager.kt`:
     - Firebase Authentication via email & password.
     - Reactive `currentUser` StateFlow.
     - Token retrieval with force-refresh support.
     - Sign-out and session purge.
  5. Implement `TenantResolutionManager.kt`:
     - Resolves staff profile, tenant membership (`users/{uid}` and `employees`), and branch list.
     - Enforces role verification (`waiter`, `captain`, `manager`, `owner`, `admin`, `super_admin`).
     - Rejects unauthorized roles and suspended accounts (`AccountSuspended`).
     - Persists active `tenantId` and `branchId` in `EncryptedSharedPreferences`.
  6. Implement Jetpack Compose UI Screens:
     - `StaffLoginScreen.kt`: Email & password fields, loading state, error display.
     - `BranchSelectionScreen.kt`: Multi-branch picker for staff assigned to multiple restaurant branches.
     - `UnauthorizedScreen.kt`: Clear explanation if customer or unauthorized role logs in.
     - `LoadingScreen.kt`: Smooth brand loader during resolution.

---

## 6. Phase 1 Acceptance Criteria

1. **Clean Compilation:** `./gradlew :waiter:assembleDebug` completes with 0 errors and 0 warnings.
2. **Staff Login Verification:** Authenticating with valid staff credentials successfully resolves tenant ID and navigates to branch selection or home placeholder.
3. **Role Enforcement:** Authenticating as a `customer` role transitions immediately to `UnauthorizedScreen` and blocks access.
4. **Suspension Enforcement:** Authenticating with an account where `status == 'inactive'` or `'suspended'` immediately transitions to `AccountSuspended` error state.
5. **Hardware Security:** Active `tenantId` and `branchId` are stored in AES-256 encrypted storage backed by Android KeyStore.

---

## 7. Required Unit Tests Before Phase 2 Gate

The following unit tests must pass before opening Phase 2:
1. `StaffAuthManagerTest`:
   - `signInWithEmail_success_updatesCurrentUser`
   - `signInWithEmail_failure_returnsResultFailure`
   - `getIdToken_forceRefresh_retrievesFreshJwt`
   - `signOut_clearsCurrentUserState`
2. `TenantResolutionManagerTest`:
   - `resolveStaffTenant_validStaffDoc_returnsResolved`
   - `resolveStaffTenant_customerRole_returnsUnauthorizedRole`
   - `resolveStaffTenant_suspendedAccount_returnsAccountSuspended`
   - `resolveStaffTenant_multiBranch_returnsBranchSelectionRequired`

---

## 8. Summary of Phase 0.6 Documentation Index

All 6 engineering artifacts have been saved to `docs/` and the artifact directory:
- [SPIRALDINE_WAITER_PHASE_0_6_FINAL_ARCHITECTURE_DECISIONS.md](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/docs/SPIRALDINE_WAITER_PHASE_0_6_FINAL_ARCHITECTURE_DECISIONS.md)
- [SPIRALDINE_WAITER_PHASE_0_6_AUTH_AND_STAFF_SWITCHING.md](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/docs/SPIRALDINE_WAITER_PHASE_0_6_AUTH_AND_STAFF_SWITCHING.md)
- [SPIRALDINE_WAITER_PHASE_0_6_PAYMENT_RECONCILIATION.md](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/docs/SPIRALDINE_WAITER_PHASE_0_6_PAYMENT_RECONCILIATION.md)
- [SPIRALDINE_WAITER_PHASE_0_6_OFFLINE_IDEMPOTENCY.md](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/docs/SPIRALDINE_WAITER_PHASE_0_6_OFFLINE_IDEMPOTENCY.md)
- [SPIRALDINE_WAITER_PHASE_0_6_CANONICAL_STATUS_CONTRACT.md](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/docs/SPIRALDINE_WAITER_PHASE_0_6_CANONICAL_STATUS_CONTRACT.md)
- [SPIRALDINE_WAITER_PHASE_0_6_FIRESTORE_OPERATION_SAFETY.md](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/docs/SPIRALDINE_WAITER_PHASE_0_6_FIRESTORE_OPERATION_SAFETY.md)
