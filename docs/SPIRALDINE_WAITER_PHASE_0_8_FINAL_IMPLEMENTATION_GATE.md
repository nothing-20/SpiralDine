# SPIRALDINE WAITER — PHASE 0.8
# FINAL IMPLEMENTATION GATE & EXECUTIVE AUTHORIZATION REPORT

**Project:** SpiralDine Multi-Tenant Restaurant SaaS  
**Component:** Native Android Waiter Module (`:waiter`)  
**Package:** `com.spiraldine.waiter`  
**Reference Document:** `docs/SPIRALDINE_WAITER_PHASE_0_8_FINAL_IMPLEMENTATION_GATE.md`  
**Audit Date:** 2026-11-19  
**Status:** COMPLETE & AUTHORITATIVE

---

## 1. EXECUTIVE VERDICT

### **VERDICT: GATE B — APPROVED WITH RESTRICTIONS (GO FOR PHASE 1 FOUNDATIONS)**

An exhaustive source-code-level verification across `firestore.rules`, serverless payment endpoints, authentication middleware, and order creation idempotency was completed in Phase 0.8.

The native Android Waiter module (`:waiter`) is **AUTHORIZED TO BEGIN PHASE 1 IMPLEMENTATION** subject to strict operational boundaries.

---

## 2. RESOLVED PHASE 0.7 CONTRADICTIONS

1. **Branch Isolation Authority:** Confirmed that Firestore rules do **NOT** enforce branch boundaries on `/tables`, `/orders`, `/bills`, or `/waiterRequests`. Only `/printJobs` has rules-level branch enforcement. Client-side Room filtering is an operational necessity, but not a security boundary.
2. **Staff Roles:** Disproved the existence of `captain` as a valid backend staff role. `api/orders/create.ts` strictly requires `waiter`, `cashier`, `manager`, `admin`, or `owner`. For the Android Waiter App, **`waiter` is the only permitted operational role**.
3. **Cash & Card Settlement Reality:** Disproved claims that physical settlements have backend APIs. Web cash/card settlement is direct client-side Firestore manipulation. Physical settlement is **EXCLUDED** from the native app until a backend endpoint is deployed.
4. **Shared-Device Staff Switching:** Disproved fast PIN identity switching. A local 4-digit PIN is authorized solely as an **idle screen lock** for the active authenticated session.
5. **Gateway Idempotency:** Clarified that while database settlement is idempotent, `POST /api/payments/create-order` is not idempotent at the gateway level.
6. **Physical Printer Delivery:** Clarified that database idempotency does not equate to physical paper printing; physical printers guarantee at-least-once or at-most-once delivery.

---

## 3. REMAINING SECURITY GAPS (EXTERNAL TO PHASE 1)

1. **Firestore Rules Branch Leakage:** Staff of one branch can read and mutate tables/orders of another branch within the same restaurant tenant.
2. **Staff Field-Level Mutation:** Staff can rewrite structural table properties (`branchId`, `number`, `capacity`) via direct SDK writes.
3. **Table Release vs. Unpaid Orders:** Direct client table release has no rule checking whether the associated order has `paymentStatus == 'paid'`.
4. **Public Service Request Read:** `waiterRequests` allows `allow read: if true;`, permitting public read access across the tenant.

*None of these gaps impede Phase 1 because Phase 1 includes ZERO table or financial mutations.*

---

## 4. FINAL MVP 25-OPERATION AUTHORIZATION MATRIX (AUDIT 5)

| # | Operation | Security & Backend Evaluation | Final Authorization Classification | Target Phase |
| :-: | :--- | :--- | :--- | :-: |
| 1 | **Login (Email/Password)** | Authenticates via Firebase Authentication; returns signed ID token. | **APPROVED** | Phase 1 |
| 2 | **Employee Profile Resolution** | Loads `/users/{uid}` directly; extracts `tenantId`, `branchId`, `role`. | **APPROVED** | Phase 1 |
| 3 | **Tenant Resolution** | Scoped to authentic tenant; cross-tenant access denied. | **APPROVED** | Phase 1 |
| 4 | **Branch Selection** | Bound to user's assigned branch or branch list if multi-branch staff. | **APPROVED WITH RESTRICTIONS** (Query strictly scoped) | Phase 1 |
| 5 | **Session Lock PIN** | 4-digit inactivity overlay for currently logged-in user only. | **APPROVED** | Phase 1 |
| 6 | **Table Listing** | Reads `/tables`; filtered strictly in Room by `branchId`. | **APPROVED WITH RESTRICTIONS** (Room query filter mandatory) | Phase 2 |
| 7 | **Table Claiming** | Atomic Firestore transaction verifying `status == 'Available'`. | **APPROVED WITH RESTRICTIONS** (Client transaction guard) | Phase 2 |
| 8 | **Table Release** | Risk of detaching unpaid orders. Requires backend endpoint. | **BLOCKED** (Direct SDK write banned) | Post-MVP |
| 9 | **Mark Cleaning** | Operational update: sets `status = 'Cleaning'`. | **APPROVED** | Phase 2 |
| 10 | **Complete Cleaning** | Operational update: sets `status = 'Available'`. | **APPROVED** | Phase 2 |
| 11 | **Waiter Request Listing** | Public read in rules; Room query filtered by `branchId`. | **APPROVED WITH RESTRICTIONS** | Phase 2 |
| 12 | **Waiter Request Resolution** | Sets `status = 'RESOLVED'` and timestamps. | **APPROVED** | Phase 2 |
| 13 | **Menu Browsing** | Reads `/menuItems`; cached locally in Room database. | **APPROVED** | Phase 3 |
| 14 | **Order Drafting** | Local cart stored in Room database. | **APPROVED** | Phase 3 |
| 15 | **Order Submission** | Calls `POST /api/orders/create` with UUID idempotency key. | **APPROVED** | Phase 3 |
| 16 | **KOT Viewing** | Reads `/kitchenTickets` for active table order. | **APPROVED** | Phase 3 |
| 17 | **KOT Reprinting** | Inserts reprint print job via existing print bridge rules. | **APPROVED WITH RESTRICTIONS** | Phase 3 |
| 18 | **Bill Viewing** | Reads `/bills/{billId}` associated with table order. | **APPROVED WITH RESTRICTIONS** | Phase 4 |
| 19 | **Razorpay QR Generation** | Calls `POST /api/payments/create-order` via backend server. | **APPROVED** | Phase 4 |
| 20 | **Payment Status Reconcile** | Listens to Bill/Attempt document for webhook settlement. | **APPROVED** | Phase 4 |
| 21 | **Cash Settlement** | Direct client SDK write has no backend verification. | **BLOCKED** (Web POS only) | Excluded |
| 22 | **Card / EDC Settlement** | Direct client SDK write has no backend verification. | **BLOCKED** (Web POS only) | Excluded |
| 23 | **Manual UPI Confirmation** | Direct client SDK write has no backend verification. | **BLOCKED** (Web POS only) | Excluded |
| 24 | **Offline Order Submission** | Outbox queued; dispatched only upon network restoration. | **APPROVED WITH RESTRICTIONS** | Phase 3 |
| 25 | **Shared-Device Staff Switch** | Local PIN staff switching without Firebase Auth is insecure. | **BLOCKED** (Full logout required) | Excluded |

---

## 5. FINAL PHASE 1 IMPLEMENTATION SCOPE (AUDIT 6)

Implementation in Phase 1 is restricted strictly to foundational components:

1. **Android Module Scaffolding:**
   - Configure `:waiter` Gradle module in `settings.gradle.kts` and `android/waiter/build.gradle.kts`.
   - Android 14 (API 34), Min SDK 26, Jetpack Compose, Hilt, Room, and Coroutines.
   - Package namespace: `com.spiraldine.waiter`.
2. **Firebase Staff Authentication:**
   - Email/password authentication via `FirebaseAuth`.
   - Bearer token interceptor for authenticated API requests.
3. **Authoritative Profile & Tenant Resolution:**
   - Fetch and listen to `/users/{uid}` in Cloud Firestore.
   - Validate canonical role: must be `'waiter'`. All other roles (`captain`, `guest`, unknown) are rejected.
4. **Branch Selection:**
   - If user has single `branchId`, automatically bind session.
   - If user has empty/all `branchId`, display branch selection UI fetching from `/restaurants/{tenantId}/branches`.
5. **Session Management & Idle Lock:**
   - Local 4-digit PIN screen lock overlay triggered after 60 seconds of inactivity.
   - Immediate session wipe (`clearAllTables()`, `signOut()`) if user status transitions to `inactive`, `suspended`, or `disabled`.
6. **UI Screens (Jetpack Compose):**
   - `LoginScreen`
   - `LoadingScreen`
   - `BranchSelectionScreen`
   - `UnauthorizedScreen`
   - `PinLockScreen`
7. **JVM Unit Tests:**
   - `RoleValidatorTest`: Verifies acceptance of `'waiter'` and rejection of `'captain'`.
   - `TenantResolverTest`: Verifies correct extraction of tenant and branch.
   - `PinLockStateMachineTest`: Verifies idle timer, unlock, and attempt lockout.

---

## 6. EXACT PHASE 2 PREREQUISITES

Phase 2 (Floor Plan & Table Management) will NOT begin until:
1. Phase 1 code compiles cleanly with `./gradlew :waiter:assembleProdDebug`.
2. All Phase 1 JVM unit tests pass with 100% success (`./gradlew :waiter:testProdDebugUnitTest`).
3. Verification of successful authentication on Android emulator / device against production Firebase Auth using a test waiter credential.
4. Delivery of the Phase 1 verification report.

---

## 7. PRODUCTION SAFETY RESTRICTIONS (STRICT COMPLIANCE)

- Do not deploy to production.
- Do not modify production Firestore rules.
- Do not modify production Firestore data.
- Do not modify backend APIs or Vercel configurations.
- Do not generate production release signing keys.
- Do not distribute unsigned APKs as production releases.

---

## 8. EXPLICIT AUTHORIZATION DECISION

# **DECISION: GO FOR PHASE 1 IMPLEMENTATION**

*The engineering contracts, security boundaries, and Phase 1 specifications are fully verified. All preliminary discovery and audit phases are complete. The project is ready to begin native Android Waiter module implementation.*
