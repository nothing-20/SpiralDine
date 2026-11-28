# SPIRALDINE WAITER — PHASE 0.6: TIER C FIRESTORE OPERATIONS SAFETY AUDIT
## Re-Evaluation of Direct Client Writes, Security Rules Authorization & Concurrency Barriers

- **Project:** SpiralDine Multi-Tenant Restaurant SaaS Platform
- **Component:** Native Android Waiter Module (`:waiter`) & Cloud Firestore (`firestore.rules`)
- **Scope:** Direct Firestore operations, rule boundaries, branch isolation, concurrency risks, reclassification
- **Audit Date:** November 2026
- **Status:** Phase 0.6 Architectural Verification Complete — Implementation Gate Closed

---

## 1. Executive Summary & Security Principle

A fundamental tenet of Firebase security engineering is:
> [!CAUTION]
> **TRANSACTIONS ARE NOT AUTHORIZATION:**
> A client-side transaction (`runTransaction`) guarantees **local concurrency atomicity** between honest clients, but it provides **zero security enforcement** against compromised or modified clients. 
> 
> Security boundaries exist exclusively in **Firestore Security Rules** and **Serverless Backend APIs**. If Firestore rules permit a write, any rooted or modified client can execute that write directly, bypassing client-side transaction logic.

This audit re-evaluates every direct Firestore operation previously classified as Tier C, inspecting the actual production rules in `firestore.rules` and establishing hard safety reclassifications.

---

## 2. In-Depth Evaluation of Direct Firestore Operations

### 2.1 Table Claiming (`/restaurants/{tenantId}/tables/{tableId}`)
- **Firestore Rule:** `firestore.rules#L546`: `allow update: if isTenantStaff(tenantId) || (...);`
- **Tenant Isolation:** Enforced (`request.auth.token.tenantId == tenantId`).
- **Branch Isolation:** **VULNERABLE.** Rules do **not** check `request.auth.token.branchId == resource.data.branchId`. Staff assigned to Branch 1 can mutate Branch 2 tables within the same restaurant.
- **Allowed Field Changes:** **UNCONSTRAINED FOR STAFF.** When `isTenantStaff` evaluates true, the rule does **not** restrict `affectedKeys()`. Staff can mutate any table field.
- **Precondition & Race Conditions:** None in rules. Multiple clients can overwrite `assignedWaiterId`.
- **Reclassification:** **CONDITIONALLY SAFE.**
  - *Mitigation:* In Phase 1, handheld Android client must enforce `runTransaction` verifying `assignedWaiterId == null` and match local `branchId`.
  - *Risk Level:* Low financial risk; operational floor conflict only.

---

### 2.2 Table Release to Available (`/restaurants/{tenantId}/tables/{tableId}`)
- **Firestore Rule:** `firestore.rules#L546`: `allow update: if isTenantStaff(tenantId) || (...);`
- **Allowed Field Changes:** Unconstrained for staff.
- **Precondition Risk:** If a table is released while an order is actively dining and unpaid, the dining session is detached and orphaned.
- **Reclassification:** **CONDITIONALLY SAFE.**
  - *Mitigation:* Android client transaction must assert `resource.data.activeOrderId == null` or verify that the active order has `paymentStatus == 'paid'`.
  - *Risk Level:* Medium operational risk.

---

### 2.3 Mark Table Cleaning (`/restaurants/{tenantId}/tables/{tableId}`)
- **Firestore Rule:** `firestore.rules#L546-L552`: Permitted for staff, and permitted for diners if `affectedKeys().hasOnly([...]) && status in ['Occupied', 'Browsing', 'Cleaning']`.
- **Reclassification:** **SAFE.**
  - Setting `status: 'Cleaning'` is an operational signal that clears table occupancy without mutating financial records.

---

### 2.4 Complete Table Cleaning (`/restaurants/{tenantId}/tables/{tableId}`)
- **Firestore Rule:** `firestore.rules#L546`: Permitted for staff.
- **Critical Web Anti-Pattern:** In `WaiterMatrix.tsx#L1516`, the web app sets lingering orders to `status: 'COMPLETED'` and `paymentStatus: 'paid'`!
- **Reclassification:** **CONDITIONALLY SAFE (STRICTLY DECOUPLED).**
  - *Mandate:* Completing cleaning in Android must **ONLY update the table document** (`status: 'Available'`, `activeOrderId: null`).
  - It is **strictly forbidden** for table cleaning completion to write to or mutate order documents.

---

### 2.5 Waiter Service Request Resolution (`/restaurants/{tenantId}/waiterRequests/{reqId}`)
- **Firestore Rule:** `firestore.rules#L704`: `allow update, delete: if isTenantStaff(tenantId) || isSuperAdmin() || (...);`
- **Allowed Field Changes:** Unconstrained for staff.
- **Reclassification:** **SAFE.**
  - Updating `status: 'resolved'`, `resolvedAt: nowIso`, `resolvedBy: staffUid` carries zero financial risk and low operational risk.

---

### 2.6 Bill Creation (`/restaurants/{tenantId}/bills/BILL-{orderId}`)
- **Firestore Rule:** `firestore.rules#L542-L553` & `L713-L720` (Under subcollection rules).
- **Idempotency:** Deterministic document ID `BILL-{orderId}` prevents duplicate document insertion.
- **Reclassification:** **CONDITIONALLY SAFE FOR READ/CREATION ONLY.**
  - Bill settlement (marking `paymentStatus: 'paid'`) is a financial transaction and must **NOT** be treated as a casual direct write.

---

## 3. Re-Classification Summary Table

| Operation | Previous Tier | Re-Evaluated Classification | Security Preconditions & Safeguards |
| :--- | :---: | :---: | :--- |
| **Mark Table Cleaning** | C | **SAFE** | Direct Firestore `updateDoc` setting `status: 'Cleaning'`. |
| **Service Request Resolution** | C | **SAFE** | Direct Firestore `updateDoc` setting `status: 'resolved'`. |
| **Table Claiming** | C | **CONDITIONALLY SAFE** | Enforce `runTransaction` verifying `assignedWaiterId == null` + branch match. |
| **Table Release to Available** | C | **CONDITIONALLY SAFE** | Enforce `runTransaction` asserting `activeOrderId == null` or order is paid. |
| **Complete Table Cleaning** | C | **CONDITIONALLY SAFE** | Pure table reset; strictly decoupled from order payment fields. |
| **Bill Read & Initial Record** | C | **CONDITIONALLY SAFE** | Deterministic ID `BILL-{orderId}`; read via Room/Firestore SDK. |
| **Cash Settlement** | D | **REQUIRES BACKEND ENDPOINT** | Sequential writes risk partial failure; must migrate to `/api/billing/settle`. |
| **Table Transfer** | D | **REQUIRES BACKEND ENDPOINT** | Multi-collection sync (`tables`, `orders`, `tickets`); excluded from MVP. |
| **Table Merging** | D | **REQUIRES BACKEND ENDPOINT** | High collision risk; excluded from MVP. |
| **Split Billing** | E | **UNSUPPORTED / EXCLUDED** | Excluded from MVP. |
| **Payment Refunds** | E | **UNSUPPORTED / EXCLUDED** | Excluded from MVP. |

---

## 4. Final Security Guardrails for Android Waiter

1. **Direct Writes Limited to Operational State:** Only non-financial, operational signals (`status: 'Cleaning'`, `status: 'resolved'`, table claiming) may use direct Firestore calls.
2. **All Financial & Preparation State via Tier A APIs:** Order creation, item preparation status updates, food serving, and order cancellation must route strictly through authenticated backend serverless endpoints.
3. **Decoupled Lifecycle:** No table operation may ever fabricate or mutate order financial statuses.
