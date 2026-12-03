# SPIRALDINE WAITER — PHASE 0: BACKEND API AUDIT & INTEGRATION CONTRACT
## Line-by-Line Audit of Serverless Backend Endpoints for Native Android Waiter Integration

- **Project:** SpiralDine Multi-Tenant Restaurant SaaS Platform
- **Component:** Native Android Waiter Module (`:waiter`)
- **Backend Architecture:** Vercel Serverless Functions + Firebase Admin SDK
- **Audit Date:** November 2026
- **Status:** Phase 0 Discovery Complete — Implementation Gate Closed

---

## 1. Executive Summary

This audit evaluates every serverless backend API endpoint relevant to the front-of-house waiter workflow. Unlike the legacy web dashboard—which frequently bypassed serverless endpoints by writing directly to Cloud Firestore via client-side SDK calls—the native Android Waiter app will establish an **API-first, contract-driven architecture**.

We conducted a deep, line-by-line inspection of the backend API source code (`api/orders/`, `api/payments/`, `api/_lib/`), examining authentication mechanisms, tenant isolation, role authorization matrices, transactional integrity, optimistic concurrency controls, and error handling contracts.

---

## 2. Exhaustive Endpoint Audit Matrix

| Endpoint Route | HTTP Method | Source File & Lines | Staff Roles Authorized | Transactional Guarantees |
| :--- | :--- | :--- | :--- | :--- |
| `/api/orders/create` | `POST` | `api/orders/create.ts` (898 lines) | `waiter`, `cashier`, `manager`, `owner`, `admin`, `super_admin` | Multi-document transaction: Catalog price re-verification, Order persistence, Canonical KOT creation, PrintJob dispatch. |
| `/api/orders/[id]/items/[itemId]/status` | `PATCH` | `api/orders/[id]/items/[itemId]/status.ts` (303 lines) | `waiter` (for `SERVED`, `ON_HOLD`), `chef`, `cashier`, `manager`, `owner` | Single Firestore transaction: Reads order + KOT, checks `ifMatchStatus`, validates status graph, updates item, updates KOT, bumps `orderVersion`. |
| `/api/orders/[id]/items/bulk-status` | `PATCH` | `api/orders/[id]/items/bulk-status.ts` (343 lines) | `waiter` (for `SERVED`, `ON_HOLD`), `chef`, `cashier`, `manager`, `owner` | Atomic batch transaction: Evaluates multiple items simultaneously, updates order and KOT items in lockstep. |
| `/api/orders/[id]/cancel` | `POST` | `api/orders/[id]/cancel.ts` (234 lines) | `waiter`, `cashier`, `manager`, `owner`, `admin`, `super_admin` | Atomic transaction: Marks order `CANCELLED`, calculates previously deducted inventory portions, dispatches compensating restock ledgers. |
| `/api/orders/[id]/kot/reprint` | `POST` | `api/orders/[id]/kot/reprint.ts` (121 lines) | `waiter`, `chef`, `cashier`, `manager`, `owner`, `admin` | Atomically creates new PrintJob documents in `/restaurants/{tenantId}/printJobs` with `isReprint: true`. |
| `/api/payments/create-order` | `POST` | `api/payments/create-order.ts` (185 lines) | Authenticated customer or authorized staff | Validates currency and amount, interacts with payment gateway (Razorpay/Cashfree), persists gateway order ID. |
| `/api/payments/verify` | `POST` | `api/payments/verify.ts` (145 lines) | Authenticated customer or authorized staff | Validates HMAC SHA-256 signature, transitions bill and order to `paid`, releases table. |

---

## 3. Deep Line-by-Line Inspection of Core Endpoints

### 3.1 Order Creation (`api/orders/create.ts`)
- **Dual-Path Authentication (`Lines 73-100`):**
  - Path A (Customer QR): Authenticates anonymous/customer Firebase Auth tokens, validates customer dining session.
  - Path B (Verified Staff Walk-In): Authenticates Firebase ID Token, verifies staff claims or queries `/employees` collection.
  - `AUTHORIZED_STAFF_ROLES` (`Lines 81-91`) explicitly authorizes the `'waiter'` role.
- **Server-Side Price Re-Verification (`Lines 220-310`):**
  - Clients cannot submit arbitrary prices.
  - The endpoint reads catalog documents from `/restaurants/{tenantId}/menu/default/items/` for every item in `body.items`.
  - Computes `pricePerUnit`, subtotal, and tax on the server. If an item is disabled or deleted, the request is rejected with `400 Bad Request`.
- **Idempotency Protection (`Lines 150-180`):**
  - Accepts `idempotencyKey` in the request header/body.
  - If a retry arrives with the same `idempotencyKey`, the endpoint returns the previously generated order without creating a duplicate.
- **Atomic KOT & PrintJob Pipeline (`Lines 450-520`):**
  - Calls `createOrGetCanonicalKot` (`api/_lib/kotBackendService.ts`).
  - Writes the ticket to `/restaurants/{tenantId}/kitchenTickets/{kotId}`.
  - Dispatches print jobs to `/restaurants/{tenantId}/printJobs/{jobId}` for kitchen display/physical receipt printers.

```mermaid
sequenceDiagram
    autonumber
    participant W as Android Waiter (:waiter)
    participant API as /api/orders/create
    participant Cat as Menu Catalog
    participant DB as Cloud Firestore
    participant PB as PrintBridge (:app)

    W->>API: POST /api/orders/create (Bearer Token, items, tableNumber, idempotencyKey)
    API->>API: Verify Staff Token & Role ("waiter")
    API->>Cat: Batch Read Item Catalog Prices
    API->>API: Calculate Subtotal, Tax, Service Charge
    critical Atomic Firestore Transaction
        API->>DB: Write /orders/{orderId}
        API->>DB: Write /kitchenTickets/{kotId}
        API->>DB: Write /printJobs/{jobId}
        API->>DB: Update /tables/{tableId} (status: "occupied")
    end
    API-->>W: 201 Created (orderId, kotId, canonicalBillId, orderVersion: 1)
    DB-->>PB: onSnapshot(/printJobs) -> Print KOT
```

---

### 3.2 Item Status Updates (`api/orders/[id]/items/[itemId]/status.ts`)
- **Strict Role Scoping (`Lines 24-34`, `Lines 143-149`):**
  - Uses `isRoleAuthorizedForStatusChange(staffRole, targetStatus)` from `api/_lib/orderStatusGraph.ts`.
  - Staff with role `'waiter'` are strictly authorized to transition items from `READY` to `SERVED`, and optionally `ON_HOLD`.
  - Waiters cannot transition items to `COOKING` / `PREPARING` (reserved for `chef` / `kitchen_staff`).
- **Optimistic Concurrency Control (`Lines 128-134`):**
  - Accepts `ifMatchStatus` in the body (e.g. `ifMatchStatus: "READY"`).
  - If another waiter already served the item or the chef recalled it to `PREPARING`, the API aborts with `412 Precondition Failed`, preventing race conditions.
- **KOT Ticket Synchronization (`Lines 236-265`):**
  - The API finds the corresponding item inside `/restaurants/{tenantId}/kitchenTickets/{latestKotId}` and mirrors the `SERVED` state.
  - Parent order status is recalculated using `calculateDerivedOrderStatus`: when the final item reaches `SERVED`, the parent order automatically becomes `SERVED`.
  - Increments `orderVersion` by 1.

---

### 3.3 Bulk Status Updates (`api/orders/[id]/items/bulk-status.ts`)
- **Handheld Efficiency for Tray Deliveries:**
  - Instead of making multiple HTTP roundtrips when delivering a multi-dish tray, the Android client calls `PATCH /api/orders/[id]/items/bulk-status`.
  - Request body:
    ```json
    {
      "tenantId": "rest_12345",
      "orderItemIds": ["item_uuid_1", "item_uuid_2", "item_uuid_3"],
      "status": "SERVED"
    }
    ```
  - Executed inside a single atomic Firestore transaction (`adminDb.runTransaction`).
  - Avoids partial failure where 1 item is marked served while others fail.

---

### 3.4 KOT Ticket Reprinting (`api/orders/[id]/kot/reprint.ts`)
- **Safe Floor Reprints (`Lines 36-60`):**
  - Floor staff can trigger a reprint if the kitchen paper ran out or the ticket was misplaced.
  - Validates staff role (`waiter` is authorized).
  - Creates a duplicate print job record with `isReprint: true` and an incremented reprint sequence.
  - The kitchen display system (:kitchen) and PrintBridge recognise this as a reprint and do not duplicate cooking counts.

---

## 4. Gap Analysis: Missing Backend Endpoints

Our audit revealed that certain waiter operations in the web application currently rely on direct client Firestore writes because dedicated backend endpoints do not exist. We must classify these operations:

| Operation | Current Web Implementation | Security Rule Authorization | Recommendation for Android |
| :--- | :--- | :--- | :--- |
| **Claim Table** | Client `updateDoc` on `/tables/{id}` | Allowed for `isTenantStaff(restaurantId)` | **Direct Firestore write with transaction** is acceptable and conforms to current security rules. |
| **Occupy Table** | Client `updateDoc` on `/tables/{id}` | Allowed for `isTenantStaff(restaurantId)` | Handled automatically during `/api/orders/create`. For seating without ordering, direct Firestore write is secure. |
| **Release Table to Cleaning** | Client `updateDoc` on `/tables/{id}` | Allowed for `isTenantStaff(restaurantId)` | Handled automatically upon bill settlement or direct Firestore write. |
| **Service Request Resolve** | Client `updateDoc` on `/waiterRequests/{id}` | Allowed for `isTenantStaff(restaurantId)` | Direct Firestore write with optimistic update is acceptable under current rules. |
| **Cash Settlement** | Client `billingService.settleBillPayment` | Allowed for staff roles in `validStaffRoles` | Keep billing service logic client-side or migrate to `/api/billing/settle` in Phase 6. |

---

## 5. Android Client Network Contract (`WaiterApiClient.kt`)

The native Android app will interface with these endpoints via a clean Retrofit 2 interface:

```kotlin
interface WaiterApiService {

    @POST("api/orders/create")
    suspend fun createOrder(
        @Header("Authorization") bearerToken: String,
        @Body request: OrderCreateRequest
    : Response<OrderCreateResponse>

    @PATCH("api/orders/{id}/items/{itemId}/status")
    suspend fun updateItemStatus(
        @Header("Authorization") bearerToken: String,
        @Path("id") orderId: String,
        @Path("itemId") itemId: String,
        @Body request: ItemStatusUpdateRequest
    ): Response<ItemStatusUpdateResponse>

    @PATCH("api/orders/{id}/items/bulk-status")
    suspend fun bulkUpdateItemStatus(
        @Header("Authorization") bearerToken: String,
        @Path("id") orderId: String,
        @Body request: BulkStatusUpdateRequest
    ): Response<BulkStatusUpdateResponse>

    @POST("api/orders/{id}/cancel")
    suspend fun cancelOrder(
        @Header("Authorization") bearerToken: String,
        @Path("id") orderId: String,
        @Body request: CancelOrderRequest
    ): Response<CancelOrderResponse>

    @POST("api/orders/{id}/kot/reprint")
    suspend fun reprintKot(
        @Header("Authorization") bearerToken: String,
        @Path("id") orderId: String,
        @Body request: KotReprintRequest
    ): Response<KotReprintResponse>
}
```

---

## 6. Conclusion & Readiness Evaluation

The backend API surface is **fully prepared** to support the native Android Waiter app without backend modifications. All critical state transitions (Order Creation, Item Serving, Bulk Serving, Order Cancellation, KOT Reprint) are backed by atomic transactions, staff role enforcement, optimistic concurrency checking, and catalog verification.
