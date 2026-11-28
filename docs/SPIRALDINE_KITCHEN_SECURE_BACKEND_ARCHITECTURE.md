# SPIRALDINE KITCHEN — SECURE BACKEND & AUTHORIZATION ARCHITECTURE

**Document Identifier:** SPIRALDINE-ENG-KDS-DOC-002  
**Target:** Serverless Functions (`api/`), Authorization Middleware (`api/_lib/`), and Firestore Security Engine  
**Verification Date:** November 18, 2026  
**Auditor:** Senior Backend Architect & Firebase Security Specialist  
**Status:** SPECIFICATION APPROVED FOR PRE-IMPLEMENTATION (READ-ONLY AUDIT PHASE)  

---

## 1. IDENTITY & AUTHORIZATION RECONCILIATION

### 1.1 Identity Verification Architecture
`[VERIFIED IN REPOSITORY]` Inspection of `api/_lib/authMiddleware.ts:98-384` confirms that backend authentication enforces strict cryptographic and database checks:
1. **Token Signature:** `verifyFirebaseIdTokenDirect` validates RS256 signatures against Google Public Key certificates.
2. **Account Profile Check:** When `loadUserProfile: true`, the middleware reads `/users/{uid}` via Admin SDK to check `role`, `tenantId`, `branchId`, and `status`.
3. **Account Suspension Check:** If `userDoc.status` is `inactive`, `disabled`, `suspended`, or `deleted`, it throws `403 USER_INACTIVE`.
4. **Tenant Membership Check:** `requireTenantAccess` verifies that `userDoc.tenantId` strictly matches the target restaurant's `tenantId`.

### 1.2 Zero Trust for Client-Supplied Staff Attribution
`[ARCHITECTURE DECISION]` A client must NEVER be permitted to provide staff identity or role claims in request bodies:
```json
// REJECTED FORGERY VECTOR: The client must never provide staffAttribution
{
  "staffAttribution": { "staffId": "emp_spoofed", "staffRole": "owner" }
}
```
If a request body contains staff attribution, the server MUST ignore or reject it. All staff metadata (`createdByStaffId`, `createdByStaffRole`, `createdByStaffName`, `waiterId`, `waiterName`) MUST be populated exclusively from the cryptographically verified `VerifiedAuthContext` (`authCtx`).

---

## 2. API CONTRACT: 10 CORE KITCHEN OPERATIONS

### 2.1 Operation 1: Staff Walk-In Order Creation
- **Endpoint:** `POST /api/orders/create`
- **Current State:** `[VERIFIED IN REPOSITORY]` `api/orders/create.ts:104-108` rejects non-matching customer tokens with 403 Forbidden.
- **Required Patch:** `[ARCHITECTURE DECISION]` Implement dual-path authorization in `api/orders/create.ts`:
  - If `authCtx.role` in `['owner', 'restaurant_owner', 'admin', 'manager', 'cashier', 'waiter', 'chef', 'kitchen', 'head_chef']`:
    - Permitted to create orders with `orderSource: 'kds_walk_in'` or `'walk_in'`.
    - Server sets `createdByStaffId = authCtx.uid`.
    - Server sets `createdByStaffRole = authCtx.role`.
    - Server sets `createdByStaffName = authCtx.decodedToken.name || authCtx.email`.
    - Allows custom `customerName` (defaults to "Walk-in Guest") and auto-generated `customerId: "WALKIN-" + Date.now()`.
  - If caller is customer diner (anonymous or customer UID):
    - Enforce existing customer rules (`customerId === authCtx.uid`).
    - Sets `createdByStaffId = null`.
- **Pricing & Taxes:** `[VERIFIED IN REPOSITORY]` Re-fetches menu prices from `restaurants/{tenantId}/menu/default/items` on the server. Calculates taxes and discounts server-side.

### 2.2 Operation 2: Canonical KOT Creation
- **Trigger:** Internal server execution inside `api/orders/create.ts` (or supplementary round creation).
- **Behavior:** `[ARCHITECTURE DECISION]`
  - Generates deterministic ID: `KOT-${cleanOrderId}-R${round}`.
  - Fetches sequential ticket number atomically via transactional counter: `restaurants/{tenantId}/counters/kitchenTickets`.
  - Maps every item to an explicit normalized station (`Tandoor`, `Chinese`, `Starters`, `Main Kitchen`, `Beverages`, `Desserts`).
  - Sets root `targetStations: string[]` containing distinct stations present in the ticket.
  - Sets initial `printStatus: "unprinted"`, `stationPrintStatus: { [station]: "PENDING" }`.

### 2.3 Operation 3: Individual Item Status Update
- **Endpoint:** `PATCH /api/orders/[id]/items/[itemId]/status`
- **Implementation Status:** `[NOT IMPLEMENTED]` in Backend.
- **Authorization:** `requireTenantAccess` requiring staff role.
- **State Transition Rules:** `[ARCHITECTURE DECISION]`
  ```
  NOT_STARTED ──> PREPARING ──> READY ──> SERVED
        │             │           │
        ▼             ▼           ▼
    ON_HOLD       ON_HOLD     CANCELLED
  ```
  - `SERVED` items cannot regress to `PREPARING` or `NOT_STARTED`.
  - `CANCELLED` items are terminal.
- **Payload Contract:**
  ```json
  // Request
  {
    "tenantId": "rest_omega_77",
    "status": "READY",
    "delayReason": "Waiting for tandoor heat"
  }
  // Response (200 OK)
  {
    "success": true,
    "orderId": "ORD-20261118-0042",
    "itemIdentifier": "ORD-20261118-0042-item-0",
    "previousStatus": "PREPARING",
    "newStatus": "READY",
    "derivedOrderStatus": "PARTIALLY_READY",
    "updatedAt": "2026-11-18T10:30:00.000Z"
  }
  ```

### 2.4 Operation 4: Bulk Item Status Update
- **Endpoint:** `PATCH /api/orders/[id]/items/bulk-status`
- **Implementation Status:** `[NOT IMPLEMENTED]` in Backend.
- **Behavior:** `[ARCHITECTURE DECISION]` Accepts an array `itemIdentifiers: string[]` and a target status. Updates all matching items inside a single Firestore transaction, preserving item timestamps and incrementing `orderVersion`.

### 2.5 Operation 5: Chef Assignment
- **Endpoint:** `PATCH /api/orders/[id]/assign-chef`
- **Implementation Status:** `[NOT IMPLEMENTED]` in Backend (Currently written directly via client `updateDoc`).
- **Behavior:** `[ARCHITECTURE DECISION]` Validates assigned chef exists in `restaurants/{tenantId}/employees` with active status and an eligible role (`isKitchenStaffRole`). Updates `assignedChefId` and `assignedChefName`.

### 2.6 Operation 6: Station Transfer
- **Endpoint:** `PATCH /api/orders/[id]/transfer-station`
- **Implementation Status:** `[NOT IMPLEMENTED]` in Backend.
- **Behavior:** `[ARCHITECTURE DECISION]` Updates target items' `station` field and updates `targetStations: []` on the corresponding KOT document.

### 2.7 Operation 7: KOT Reprint Request
- **Endpoint:** `POST /api/orders/[id]/kot/reprint`
- **Implementation Status:** `[NOT IMPLEMENTED]` in Backend.
- **Behavior:** `[ARCHITECTURE DECISION]`
  - Validates staff credentials.
  - Creates a new Print Job record in `restaurants/{tenantId}/printJobs` with `printType: "REPRINT"`.
  - Increments `reprintCount` on the KOT document.
  - Updates `stationPrintStatus` for the targeted station to `"PENDING"`.

### 2.8 Operation 8: Idempotent Inventory Deduction
- **Trigger:** Internal transaction execution when an item status transitions to `READY`.
- **Behavior:** `[ARCHITECTURE DECISION]` Checks deterministic document `restaurants/{tenantId}/inventoryLedger/DEDUCT_{orderId}_{orderItemId}`. If absent, decrements batch `availableServings` and creates ledger record. If present, skips decrement.

### 2.9 Operation 9: Inventory Reversal / Restocking
- **Endpoint:** `POST /api/orders/[id]/items/[itemId]/restock`
- **Implementation Status:** `[NOT IMPLEMENTED]` in Backend.
- **Behavior:** `[ARCHITECTURE DECISION]` For cancelled or returned batch dishes, manager creates `inventoryLedger/RESTOCK_{orderId}_{orderItemId}` and increments batch `availableServings: FieldValue.increment(+count)`.

### 2.10 Operation 10: Order Cancellation
- **Endpoint:** `POST /api/orders/[id]/cancel`
- **Current State:** `[VERIFIED IN REPOSITORY]` `api/orders/[id]/cancel.ts` exists, verifies staff/customer permissions, updates order status to `CANCELLED`, restocks raw ingredients, and initiates payment refund.

---

## 3. WEB & WAITER CLIENT MIGRATION PLAN

To prevent legacy Web clients from overwriting Android updates:
1. `[ARCHITECTURE DECISION]` Replace client-side array replacements in `KitchenQueue.tsx:480` and `WaiterOrderDetailsDrawer.tsx:340` with calls to `updateItemPreparationStatus()` in `orderItemStatusService.ts`.
2. `[ARCHITECTURE DECISION]` Add optimistic locking in Firestore transactions: incoming writes check `currentData.orderVersion == expectedVersion`.
3. In Phase P0-B rule deployment, client writes to `/orders` will be locked to require serverless API routing or strict transactional schemas.

---

## 4. AUDIT & AUTHORIZATION SECURITY GATES

| Operation | Allowed Roles | Verification Method | Attribution Source |
| :--- | :--- | :--- | :--- |
| **Walk-in Order** | Owner, Admin, Manager, Cashier, Waiter, Chef | `requireTenantAccess` | `authCtx.uid` + `authCtx.role` |
| **Item Status Update**| Owner, Admin, Manager, Chef, Kitchen Staff, Waiter | `requireTenantAccess` | `authCtx.uid` + `authCtx.role` |
| **KOT Reprint** | Owner, Admin, Manager, Cashier, Chef | `requireTenantAccess` | `authCtx.uid` + `authCtx.role` |
| **Inventory Reversal**| Owner, Admin, Kitchen Manager | `requireTenantAccess` (Strict Role) | `authCtx.uid` |
| **Order Cancel** | Owner, Admin, Cashier, Customer (if unaccepted)| `requireTenantAccess` / Customer Check | `authCtx.uid` |

*Specification confirmed ready for Phase 0 backend implementation.*
