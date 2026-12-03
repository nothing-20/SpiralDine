# SPIRALDINE WAITER — PHASE 0.7
# FINAL PHASE 1 IMPLEMENTATION SPECIFICATION & IMPLEMENTATION GATE

**Project:** SpiralDine Multi-Tenant Restaurant SaaS Platform  
**Component:** Native Android Waiter Module (`:waiter`)  
**Package:** `com.spiraldine.waiter`  
**Reference Document:** `docs/SPIRALDINE_WAITER_PHASE_0_7_FINAL_PHASE_1_IMPLEMENTATION_SPEC.md`  
**Audit Date:** 2026-11-19  
**Status:** COMPLETE & AUTHORITATIVE

---

## 1. TIER C OPERATION RECLASSIFICATION MATRIX (AUDIT F)

| Operation | Read/Write Mechanism | Required Role | Tenant & Branch Auth | Allowed Fields | Concurrency Guard | Backend Enforced? | MVP Approval Status |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Table Listing** | Firestore Query / Snapshot | Any (Public Read) | Tenant in path; Branch NOT enforced in rules | Read-only | Client Room filtering | ❌ No rules branch check | **APPROVED WITH RESTRICTIONS** (Query strictly filtered by selected `branchId`) |
| **Table Claiming** | Firestore Transaction (`runTransaction`) | `waiter`, `manager`, `admin`, `owner` | Tenant enforced; Branch NOT enforced in rules | `assignedWaiterId`, `assignedWaiterName`, `status`, `lastClaimedAt` | Atomic check: `table.status == 'Available'` | ❌ Client transaction only | **APPROVED WITH RESTRICTIONS** (Precondition check mandatory in Room & Firestore) |
| **Table Release** | Direct Firestore / Serverless | `waiter`, `manager` | Tenant enforced; Branch NOT enforced | `activeOrderId = null`, `status = 'Available'` | Payment verification | ❌ No backend check | **EXCLUDED FROM MVP** (Must be guarded by `/api/tables/release`) |
| **Mark Cleaning** | Direct Firestore `updateDoc` | `waiter`, `cleaner`, `manager` | Tenant enforced; Branch NOT enforced | `status = 'Cleaning'`, `updatedAt` | None required | ❌ Rules allow staff | **APPROVED** (Operational transition) |
| **Complete Cleaning**| Direct Firestore `updateDoc`| `waiter`, `cleaner`, `manager` | Tenant enforced; Branch NOT enforced | `status = 'Available'`, `updatedAt` | Precondition: `status == 'Cleaning'` | ❌ Rules allow staff | **APPROVED** (Operational transition) |
| **Waiter Request Read**| Firestore Snapshot | Any (Public Read) | Tenant in path; Branch NOT enforced | Read-only | None | ❌ Public read | **APPROVED WITH RESTRICTIONS** (Room query filters by `branchId`) |
| **Waiter Request Resolve**| Direct Firestore `updateDoc` | `waiter`, `manager` | Tenant enforced; Branch NOT enforced | `status = 'RESOLVED'`, `resolvedAt`, `resolvedBy` | State transition | ❌ Rules allow staff | **APPROVED** |
| **Bill Reading** | Firestore Query | Staff (`isTenantStaff`) | Tenant enforced; Branch NOT enforced | Read-only | None | ❌ Staff read | **APPROVED WITH RESTRICTIONS** (Scoped to branch orders) |
| **Bill Creation** | Serverless `/api/orders/create` or POS | Staff (`waiter`, `pos`) | Tenant & Staff verified server-side | Calculated server-side | Idempotent | ✅ Yes (`adminDb`) | **APPROVED** |
| **Cash Settlement** | Client Firestore Write | `cashier`, `manager` | Tenant enforced; Branch NOT enforced | `paymentStatus`, `paidAt` | None | ❌ No backend API | **STRICTLY EXCLUDED** (POS Web only) |
| **Card / EDC Settle**| Client Firestore Write | `cashier`, `manager` | Tenant enforced; Branch NOT enforced | `paymentStatus`, `paidAt` | None | ❌ No backend API | **STRICTLY EXCLUDED** (POS Web only) |
| **Online QR Payment**| `POST /api/payments/create-order` | Diner / Staff | Cryptographic HMAC & Razorpay Server API | Managed by Gateway | Webhook idempotent | ✅ Yes | **APPROVED (P1)** |

---

## 2. REVISED PHASE 1 IMPLEMENTATION SCOPE

To guarantee strict compliance with production safety rules and eliminate architectural vulnerabilities, the Phase 1 scope is focused exclusively on foundation, authentication, tenant isolation, and session integrity.

### 2.1 IN-SCOPE COMPONENTS (PHASE 1):
1. **Module Scaffolding:**
   - Configure `:waiter` Gradle module in `settings.gradle.kts`.
   - Setup `build.gradle.kts` targeting Android 14 (API 34), Min SDK 26, Jetpack Compose BOM, Hilt, Room, and Coroutines.
   - Establish package root `com.spiraldine.waiter`.
2. **Firebase Staff Authentication:**
   - Integrate `FirebaseAuth` with email/password and phone authentication.
   - Secure token retrieval and Bearer token management for API communication.
3. **Session Management & Inactivity Lock:**
   - `SessionManager` managing active user profile, tenant ID, and selected branch.
   - 4-digit PIN inactivity screen lock for the currently logged-in user.
   - Immediate session destruction (`clearAllTables()`, `signOut()`) on suspended status or logout.
4. **Tenant Resolution & Profile Binding:**
   - Real-time resolution of `/users/{uid}` via Firestore listener.
   - Extraction of `tenantId`, `branchId`, and canonical `role`.
5. **Branch Selection Workflow:**
   - For staff assigned to a specific branch (`branchId != ''`), automatically lock to that branch.
   - For multi-branch staff (`branchId == ''` or `'all'`), display an authoritative branch selector screen fetching `/restaurants/{tenantId}/branches`.
6. **Canonical Role Verification:**
   - Verify staff role is in canonical set: `['waiter', 'cashier', 'manager', 'admin', 'owner']`.
   - Explicitly reject `captain`, `guest`, or unrecognized roles with an Unauthorized screen.
7. **Suspended Account Detection:**
   - Real-time observation of `/users/{uid}.status`.
   - On status in `['inactive', 'disabled', 'suspended', 'revoked', 'deleted']`, display account suspended screen and wipe local Room state.
8. **UI Presentation Screens (Jetpack Compose):**
   - `LoginScreen` (Email/Password & Staff ID).
   - `LoadingScreen` (Resolving tenant & branch).
   - `BranchSelectionScreen` (For multi-branch managers/staff).
   - `UnauthorizedScreen` (Invalid role or deactivated account).
   - `PinLockScreen` (Screen overlay after 60s idle timeout).
9. **Unit & Verification Tests:**
   - Unit tests for Role verification (`RoleValidatorTest`).
   - Unit tests for Tenant & Branch resolution (`TenantResolverTest`).
   - Unit tests for Inactivity PIN state machine (`PinLockStateMachineTest`).

### 2.2 EXCLUDED FROM PHASE 1 (STRICTLY BLOCKED):
- ❌ Direct table claiming, occupancy changes, or table release mutations.
- ❌ Order drafting, cart management, or order submission (`/api/orders/create`).
- ❌ KOT ticket viewing or reprint triggering.
- ❌ Bill generation or payment settlements (Cash, Card, QR).
- ❌ Shared-device fast PIN staff identity switching.
- ❌ Background WorkManager offline sync queues.

---

## 3. IMPLEMENTATION GATE VERDICT

### **GATE B — APPROVED WITH RESTRICTIONS**

The audit of Phase 0.7 has resolved the remaining contradictions, identified the exact boundaries of `firestore.rules`, and established unambiguous contracts for employee authority, payment settlement, and status normalization.

#### Specific Implementation Restrictions:
1. **Module Scope Restriction:** Implementation is authorized **ONLY** for Phase 1 components (Module Scaffolding, Authentication, Session Management, Tenant Resolution, Branch Selection, Suspended-Account Handling, and Screen Lock PIN).
2. **Role Restriction:** The native module must target canonical role **`waiter`** only. The `captain` role is strictly banned.
3. **Branch Enforcement Restriction:** In the absence of server-side branch rules, all Room queries and Firestore listeners MUST explicitly filter by `selectedBranchId`.
4. **Payment & Table Mutation Block:** All financial settlement code and direct table release writes remain blocked until backend serverless endpoints (`/api/tables/release`, `/api/billing/settle`) are deployed and tested.

---

## 4. CONDITIONS REQUIRED TO MOVE TO PHASE 2 (FLOOR PLAN & TABLE MANAGEMENT)

Before Phase 2 can begin, the following conditions must be satisfied:
1. Complete verification of Phase 1 unit tests on JVM (`testProdDebugUnitTest`).
2. Successful authentication against production Firebase Auth using a test waiter account.
3. Verification that account suspension in `/users/{uid}` triggers an immediate wipe of local Room state.
4. Construction of atomic client-side transaction contracts for table claiming.

*Report concluded. Awaiting explicit user approval before beginning Phase 1 implementation.*
