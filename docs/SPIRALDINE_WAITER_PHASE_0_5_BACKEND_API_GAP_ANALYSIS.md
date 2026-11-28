# SPIRALDINE WAITER — PHASE 0.5: BACKEND API GAP ANALYSIS
## Definitive Endpoint Classification, Direct Firestore Boundaries & Remediation Roadmap

- **Project:** SpiralDine Multi-Tenant Restaurant SaaS Platform
- **Component:** Native Android Waiter Module (`:waiter`) & Vercel Serverless Backend (`api/`)
- **Scope:** Operation classification (A, B, C, D, E), architectural gaps, and mitigation paths
- **Audit Date:** November 2026
- **Status:** Phase 0.5 Architectural Verification Complete — Implementation Gate Closed

---

## 1. Executive Summary

This gap analysis establishes the definitive operational matrix for the native Android Waiter app. Every single front-of-house action is rigorously classified into one of five architectural tiers (A, B, C, D, E).

This categorization ensures the engineering team knows exactly which operations can immediately rely on production-hardened backend APIs, which operations are safe to execute via direct Firestore transactions under existing security rules, which operations require new backend endpoints before rollout, and which features must be excluded from the initial MVP release.

---

## 2. Definitive Operational Classification Matrix

### Classification Tiers:
- **Tier A:** Existing secure backend endpoint (Production-ready, authenticated, transactional).
- **Tier B:** Existing endpoint requiring additional verification.
- **Tier C:** Direct Firestore operation acceptable with strict client transaction & rules validation.
- **Tier D:** New backend endpoint recommended (Architectural remediation).
- **Tier E:** Unsupported and excluded from initial release.

---

### Detailed Operations Breakdown

| Operation | Target Path / Collection | Current Implementation | Class | Audit Analysis & Engineering Mandate |
| :--- | :--- | :--- | :---: | :--- |
| **Order Creation** | `/api/orders/create` | Serverless Function | **A** | **Production-Ready.** Verified in `api/orders/create.ts`. Dual-path auth (`waiter` authorized), server-side price recalculation, atomic KOT + PrintJob generation, idempotency key support. |
| **Item Serving (Single)** | `/api/orders/[id]/items/[itemId]/status` | Serverless Function | **A** | **Production-Ready.** Verified in `api/orders/[id]/items/.../status.ts`. Role-checked, `ifMatchStatus` concurrency lock, KOT ticket synchronization, `orderVersion` increment. |
| **Bulk Item Serving (Tray)** | `/api/orders/[id]/items/bulk-status` | Serverless Function | **A** | **Production-Ready.** Verified in `api/orders/[id]/items/bulk-status.ts`. Atomically marks multiple dishes `SERVED` in a single transaction. |
| **Order Cancellation** | `/api/orders/[id]/cancel` | Serverless Function | **A** | **Production-Ready.** Verified in `api/orders/[id]/cancel.ts`. Atomic cancellation with inventory restock ledger integration. |
| **KOT Ticket Reprint** | `/api/orders/[id]/kot/reprint` | Serverless Function | **A** | **Production-Ready.** Verified in `api/orders/[id]/kot/reprint.ts`. Creates auditable reprint job (`isReprint: true`) without duplicating kitchen ticket. |
| **Online Payment Verification** | `/api/payments/verify` | Serverless Function | **A** | **Production-Ready.** Verified in `api/payments/verify.ts`. Cryptographic HMAC signature check, atomic transaction, idempotency check. |
| **Payment Order Creation** | `/api/payments/create-order` | Serverless Function | **A** | **Production-Ready.** Verified in `api/payments/create-order.ts`. Gateway order generation (Razorpay) with Admin SDK persistence. |
| **Table Claiming** | `/restaurants/{resId}/tables/{tableId}` | Client `updateDoc` | **C** | **Acceptable via Client Transaction.** `firestore.rules#L546` permits update by `isTenantStaff`. Android must use `runTransaction` to enforce `assignedWaiterId == null` concurrency check. |
| **Table Release to Available** | `/restaurants/{resId}/tables/{tableId}` | Client `setDoc` | **C** | **Acceptable via Client Transaction.** Android must use `runTransaction` verifying order is null or paid before releasing. |
| **Mark Table Cleaning** | `/restaurants/{resId}/tables/{tableId}` | Client `setDoc` | **C** | **Acceptable via Client Write.** Setting `status: 'Cleaning'` is an operational signal permitted by rules. |
| **Complete Cleaning** | `/restaurants/{resId}/tables/{tableId}` | Client `setDoc` | **C** | **Acceptable via Client Write (Decoupled).** Resets table to `Available`. **Must NOT mutate order payment status.** |
| **Service Request Resolution** | `/restaurants/{resId}/waiterRequests/{reqId}` | Client `updateDoc` | **C** | **Acceptable via Client Write.** Setting `status: 'resolved'`, `resolvedBy: uid`. Low financial risk; permitted by rules. |
| **Bill Retrieval / Creation** | `/restaurants/{resId}/bills/BILL-{id}` | Client `getDoc` / `setDoc` | **C** | **Acceptable via Client Room Cache.** Deterministic ID `BILL-{orderId}` prevents duplicate creation. |
| **Cash Settlement** | Direct Firestore `bills` + `orders` | Client `billingService` | **D** | **New Backend Endpoint Recommended:** `POST /api/billing/settle-cash`. Sequential client writes risk partial failure if network drops mid-settlement. In interim, handled via local Room queue with strict transaction. |
| **Handheld EDC Card Settlement** | Direct Firestore `bills` + `orders` | Client `billingService` | **D** | **New Backend Endpoint Recommended:** `POST /api/billing/settle-card`. In interim, client writes manual transaction auth code via Room queue. |
| **Table Transfer** | Multiple collections (`tables`, `orders`, `tickets`) | Client `writeBatch` (Defective) | **D** | **New Backend Endpoint Recommended:** `POST /api/tables/[id]/transfer`. Web implementation leaves KOTs and order `tableId` corrupted. **Excluded from P0/P1.** |
| **Table Merging** | Multiple tables & orders | Ad-hoc client logic | **D** | **New Backend Endpoint Recommended:** `POST /api/tables/merge`. High collision risk. **Excluded from P0/P1.** |
| **Cashfree Payment Gateway** | None | None | **E** | **Unsupported.** Zero implementation exists in repository. Excluded from platform. |
| **Split Billing** | None | Ad-hoc modal | **E** | **Unsupported.** No database schema or ledger exists for fractional invoices. Excluded from MVP. |
| **Payment Refunds** | None | None | **E** | **Unsupported.** Zero endpoints or ledger models exist. Excluded from MVP. |

---

## 3. Specifications for Recommended New Endpoints (Tier D)

When backend development is scheduled in subsequent phases, the following two endpoints should be created to elevate Tier D operations to Tier A:

### 3.1 Cash & Card Settlement Endpoint
- **Route:** `POST /api/billing/settle`
- **Payload:**
  ```json
  {
    "tenantId": "rest_123",
    "branchId": "main",
    "billId": "BILL-ORD-101",
    "orderId": "ORD-101",
    "method": "cash", // or "card"
    "amount": 1450.00,
    "transactionRef": "COUNTER-MANUAL-1718000000",
    "idempotencyKey": "uuid-v4"
  }
  ```
- **Guarantees:** Single `adminDb.runTransaction` updating `bills`, `orders`, and `tables` atomically with audit logging.

### 3.2 Table Transfer Endpoint
- **Route:** `POST /api/tables/[id]/transfer`
- **Payload:**
  ```json
  {
    "tenantId": "rest_123",
    "sourceTableId": "TBL-2",
    "destinationTableId": "TBL-10",
    "reason": "Customer requested window seating"
  }
  ```
- **Guarantees:** Validates destination is `Available`, moves `activeOrderId`, updates `orders/{id}` (`tableId` and `tableNumber`), and updates all active `kitchenTickets/{kotId}` so the kitchen delivers food to the correct table.

---

## 4. Summary & Guardrails for Phase 1

1. **Phase 1-5 Core Operations are 100% Backed by Tier A APIs:** Order creation, item prep tracking, food serving, bulk serving, order cancellation, and KOT reprints are fully operational on production-tested Tier A APIs.
2. **Tier C Operations are Safe with Transactions:** Table claims, status toggles, and waiter request resolutions will be implemented using client-side Firestore transactions (`runTransaction`) with precondition checks.
3. **Tier D & E Exclusions:** Table transfer, table merging, split billing, and refunds are explicitly **excluded from the initial MVP release** to prevent operational failure.
