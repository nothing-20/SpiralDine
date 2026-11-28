# SPIRALDINE WAITER — PHASE 1.4: TABLE MUTATION CONTRACT & ATOMIC TRANSACTION SPECIFICATION

**Target Module:** `:waiter` (`com.spiraldine.waiter`)  
**Backend:** Vercel Serverless Functions (`/api/waiter/tables/mutation`)  
**Scope:** Strict Server-Side Mutation Boundaries, 8 Core Dining Operations, Persistent Idempotency, Atomic Multi-Entity Transfers, Payment Verification & Audit Integrity  
**Status:** Architecture Specification (No Code Modifications in this Phase)  

---

## 1. ARCHITECTURAL MANDATE: PROHIBITION OF DIRECT CLIENT WRITES

### 1.1 Vulnerability in Existing Web Implementation
In the existing web implementation (`src/shared/services/tableService.ts` and `firestore.rules#L541-L553`):
- Any client with `isTenantStaff(tenantId)` can directly execute Firestore `setDoc()` or `updateDoc()` on any table in the tenant.
- There is **zero branch-level restriction** in Firestore rules for table updates. A waiter logged into Branch B can overwrite table data in Branch A.
- Unauthenticated guest QR diners are permitted to mutate `status`, `activeOrderId`, `customerName`, `seatingTime`, and `guestsCount`.
- There is no optimistic locking or concurrency control; two waiters claiming the same table will silently overwrite each other's timestamps and names.
- A client can transition a table from `OCCUPIED` to `CLEANING` or `AVAILABLE` while an active order remains unpaid, wiping the `activeOrderId` from the table document with no accounting trace.

### 1.2 The Phase 2 Hard Boundary
For the native Android Waiter application (`:waiter`):
> **DIRECT FIRESTORE WRITES FROM THE ANDROID CLIENT TO `/restaurants/{tenantId}/tables` ARE STRICTLY PROHIBITED.**
> 
> All table mutations must be executed via the authenticated, branch-authorized backend endpoint:
> `POST /api/waiter/tables/mutation`

---

## 2. THE 8 CORE TABLE MUTATIONS SPECIFICATION

Every mutation request requires an authenticated waiter context (`requireActiveWaiterContext()`) and must include a unique `idempotencyKey` (UUIDv4).

```
+---------------------------------------------------------------------------------------------------+
|                                  TABLE STATE MACHINE                                              |
|                                                                                                   |
|    +------------+        CLAIM / ASSIGN         +------------+                                    |
|    |            | ----------------------------> |            |                                    |
|    | AVAILABLE  |                               |  OCCUPIED  | <-------+ (Transfer Destination)   |
|    |            | <---------------------------- |            |         |                          |
|    +------------+        UNASSIGN / RELEASE     +------------+         |                          |
|          ^                                             |               |                          |
|          |                                             | FINISH DINING |                          |
|          | AVAILABLE                                   | (PAID ONLY)   | TRANSFER                 |
|          | (Sanitized)                                 v               | (Source to Dest)         |
|    +------------+                               +------------+         |                          |
|    |  CLEANING  | <---------------------------- |  CLEANING  | --------+                          |
|    +------------+        START CLEANING         +------------+                                    |
+---------------------------------------------------------------------------------------------------+
```

### 2.1 Operation 1: CLAIM
- **Intent:** An on-duty waiter claims operational responsibility for an unassigned table.
- **Preconditions:**
  - Table exists and belongs to the caller's active `tenantId` and `branchId`.
  - Table `status` is `AVAILABLE` or `OCCUPIED`.
  - Table `assignedWaiterId` is `null` OR matches caller's UID (idempotent claim).
- **Conflict Handling:** If `assignedWaiterId` is set to another staff member, reject with `HTTP 409 Conflict ("Table is already claimed by [Waiter Name]")`.
- **Atomic State Update:**
  - `assignedWaiterId = actor.uid`
  - `assignedWaiterName = actor.displayName`
  - `assignedAt = serverTimestamp()`
  - `updatedAt = serverTimestamp()`

### 2.2 Operation 2: RELEASE
- **Intent:** A waiter surrenders responsibility for a table.
- **Preconditions:**
  - Caller is the currently assigned waiter OR a Manager/Owner.
  - **Anti-Abandonment Invariant:** If `status == OCCUPIED` and `activeOrderId != null`:
    - A standard waiter **CANNOT** unilaterally release an occupied table without transferring it to another waiter or manager approval.
    - If releasing while occupied, `reassignToWaiterId` must be provided, OR a Manager must authorize `forceRelease = true` with a mandatory reason.
- **Atomic State Update:**
  - If reassigned: `assignedWaiterId = reassignToWaiterId`, `assignedWaiterName = reassignToWaiterName`.
  - If force-released: `assignedWaiterId = null`, `assignedWaiterName = null`, `unassignedAt = serverTimestamp()`, publish high-priority unassigned table alert.

### 2.3 Operation 3: TRANSFER
- **Intent:** Atomically moves an active party and their open order from `sourceTableId` to `destinationTableId`.
- **Preconditions:**
  - Both tables belong to the caller's active `tenantId` and `branchId`.
  - Source table `status == OCCUPIED` with a valid `activeOrderId`.
  - Destination table `status == AVAILABLE` and `activeOrderId == null`.
  - Destination capacity check: party size must fit destination table rules (see Section 5).
- **Atomic Multi-Entity Transaction (Admin SDK):**
  1. **Source Table:** Set `status = CLEANING`, clear `activeOrderId = null`, `currentOrderTotal = 0`, `customerName = null`, `guestsCount = 0`, `assignedWaiterId = null`, set `cleaningStartedAt = serverTimestamp()`.
  2. **Destination Table:** Set `status = OCCUPIED`, `subStatus = source.subStatus`, `activeOrderId = source.activeOrderId`, `currentOrderTotal = source.currentOrderTotal`, `customerName = source.customerName`, `customerPhone = source.customerPhone`, `guestsCount = source.guestsCount`, `seatingTime = source.seatingTime`, `assignedWaiterId = actor.uid`.
  3. **Active Order (`/restaurants/{tenantId}/orders/{activeOrderId}`):** Update `tableId = destinationTableId`, `tableNumber = destinationTableNumber`. Append transfer audit entry: `{ action: "TABLE_TRANSFER", fromTable: sourceTableNumber, toTable: destTableNumber, actorUid: actor.uid, timestamp: now }`.
  4. **Active Dining Session (if present):** Update `tableId = destinationTableId`.
  - **Failure Boundary:** If any of the 4 document mutations fail, the entire transaction rolls back.

### 2.4 Operation 4: OCCUPY (Seat Party)
- **Intent:** Seats walk-in diners at an available table.
- **Preconditions:**
  - Table `status == AVAILABLE`.
  - Party size `guestsCount` satisfies capacity rule: `1 <= guestsCount <= (table.seatingCapacity + branchConfig.maxExtraSeatsPerTable)`.
- **Atomic State Update:**
  - `status = OCCUPIED`
  - `subStatus = "SEATED"` (or `"BROWSING"` if digital menu activated)
  - `customerName = payload.customerName ?: "Walk-in Guest"`
  - `customerPhone = payload.customerPhone ?: null`
  - `guestsCount = payload.guestsCount`
  - `seatingTime = serverTimestamp()`
  - `assignedWaiterId = actor.uid`
  - `assignedWaiterName = actor.displayName`
  - `activeOrderId = null`
  - `currentOrderTotal = 0.0`

### 2.5 Operation 5: CLEANING (Bus Table)
- **Intent:** Transitions a table to cleaning following meal completion.
- **Payment Verification Gate (Non-Bypassable):**
  - If `activeOrderId != null`:
    - The backend reads `/restaurants/{tenantId}/orders/{activeOrderId}`.
    - The order must satisfy: `order.paymentStatus in ['PAID', 'COMPLETED']` OR `order.status in ['CANCELLED', 'VOIDED']`.
    - **CRITICAL SECURITY RULE:** A manager confirmation boolean (`isManagerConfirmed: true`) **CANNOT** bypass an unpaid bill!
    - If the order is unpaid: the mutation is **REJECTED** with `HTTP 400 Bad Request ("Cannot bus table with active unpaid order #ID. Settle or void order first.")`.
    - To bus a table with an abandoned/uncollectible order, the order must first be formally voided via `POST /api/orders/[id]/cancel` with manager credentials and a recorded void reason.
- **Atomic State Update:**
  - `status = CLEANING`
  - `subStatus = null`
  - `activeOrderId = null`
  - `currentOrderId = null`
  - `customerPresent = false`
  - `cleaningStartedAt = serverTimestamp()`
  - `cleaningDurationMinutes = payload.durationMinutes ?: 10`
  - `customerName = null`
  - `customerPhone = null`
  - Create high-priority `waiterRequests` task for floor busser/staff.

### 2.6 Operation 6: AVAILABLE (Sanitization Complete)
- **Intent:** Table sanitization complete; table ready for new diners.
- **Preconditions:**
  - Current status is `CLEANING` (or manager override from `DISABLED`).
- **Atomic State Update:**
  - `status = AVAILABLE`
  - `subStatus = null`
  - `customerPresent = false`
  - `cleaningCompletedAt = serverTimestamp()`
  - `cleaningStartedAt = null`
  - `cleaningDurationMinutes = null`
  - `seatedAt = null`
  - `occupiedAt = null`
  - `guestsCount = 0`
  - `assignedWaiterId = null` (released to floor pool)
  - `assignedWaiterName = null`
  - Close all pending `Clean Table` requests for this table in `/waiterRequests`.

### 2.7 Operation 7: ASSIGN (Manager Floor Assignment)
- **Intent:** Manager assigns a specific waiter to a table.
- **Preconditions:**
  - Caller role must be `manager`, `branch_manager`, or `admin`.
  - Target `assigneeUid` must be an active, verified staff member belonging to the same `branchId`.
- **Atomic State Update:**
  - `assignedWaiterId = assignee.uid`
  - `assignedWaiterName = assignee.displayName`
  - `assignedBy = actor.uid`
  - `assignedAt = serverTimestamp()`

### 2.8 Operation 8: UNASSIGN (Manager Table De-allocation)
- **Intent:** Manager clears assigned staff from a table.
- **Preconditions:**
  - Caller role must be `manager`, `branch_manager`, or `admin`.
  - If table is `OCCUPIED` and has an open order, manager must provide acknowledgment flag `confirmUnassignedOccupied = true`.
- **Atomic State Update:**
  - `assignedWaiterId = null`
  - `assignedWaiterName = null`
  - `unassignedBy = actor.uid`
  - `unassignedAt = serverTimestamp()`
  - If occupied: broadcast unassigned active table alert to branch staff.

---

## 3. PERSISTENT IDEMPOTENCY ENGINE

To guarantee exactly-once mutation execution during poor cellular/Wi-Fi conditions on the dining floor:

### 3.1 Idempotency Record Schema: `/restaurants/{tenantId}/idempotency_keys/{key}`

```typescript
interface IdempotencyRecord {
  idempotencyKey: string;           // UUIDv4 generated by Android client
  tenantId: string;
  branchId: string;
  actorUid: string;
  operationType: TableMutationType; // CLAIM, RELEASE, TRANSFER, etc.
  tableId: string;
  requestHash: string;              // SHA-256 of canonical JSON payload
  status: 'IN_FLIGHT' | 'COMPLETED' | 'FAILED';
  httpStatusCode: number;
  responseBody: string;             // JSON string of result
  createdAt: FirebaseFirestore.Timestamp;
  completedAt?: FirebaseFirestore.Timestamp;
  expiresAt: FirebaseFirestore.Timestamp; // TTL: 24 hours
}
```

### 3.2 Idempotency Execution Flow
```mermaid
sequenceDiagram
    autonumber
    participant App as Android Waiter
    participant API as /api/waiter/tables/mutation
    participant DB as Cloud Firestore

    App->>API: POST /api/waiter/tables/mutation (Header: X-Idempotency-Key)
    API->>API: Compute SHA-256 of canonical request payload
    API->>DB: Read idempotency_keys/{key} in transaction
    alt Key exists & status == 'COMPLETED'
        alt requestHash matches
            API-->>App: Replay cached httpStatusCode & responseBody
        else requestHash differs
            API-->>App: HTTP 422 Unprocessable Entity (Payload Mismatch)
        end
    else Key exists & status == 'IN_FLIGHT'
        API-->>App: HTTP 409 Conflict (Mutation in progress, retry with backoff)
    else Key does not exist
        API->>DB: Insert idempotency record with status = 'IN_FLIGHT'
        API->>DB: Execute table mutation transaction
        API->>DB: Update idempotency record (status = 'COMPLETED', cached response)
        API-->>App: HTTP 200 OK (New State)
    end
```

---

## 4. ATOMIC TRANSFER PROTOCOL & INVARIANTS

Table transfer is the highest-risk floor operation because it coordinates four distinct logical records across the restaurant:
1. `sourceTable`
2. `destinationTable`
3. `activeOrder`
4. `diningSession`

### 4.1 Required Atomic Transaction Steps (Firestore Admin Transaction)
```typescript
await db.runTransaction(async (transaction) => {
  // 1. READ ALL RELEVANT DOCUMENTS FIRST
  const sourceRef = db.doc(`restaurants/${tenantId}/tables/${sourceTableId}`);
  const destRef = db.doc(`restaurants/${tenantId}/tables/${destTableId}`);
  
  const [sourceSnap, destSnap] = await Promise.all([
    transaction.get(sourceRef),
    transaction.get(destRef)
  ]);

  if (!sourceSnap.exists || !destSnap.exists) {
    throw new ApiError(404, 'One or both tables not found');
  }

  const source = sourceSnap.data() as ITable;
  const dest = destSnap.data() as ITable;

  // Strict branch isolation
  if (source.branchId !== branchId || dest.branchId !== branchId) {
    throw new ApiError(403, 'Cross-branch transfers are prohibited');
  }

  // Precondition validations
  if (source.status?.toLowerCase() !== 'occupied' || !source.activeOrderId) {
    throw new ApiError(400, 'Source table has no active occupied order');
  }
  if (dest.status?.toLowerCase() !== 'available') {
    throw new ApiError(409, `Destination table ${dest.tableNumber} is not available (${dest.status})`);
  }

  // Read active order
  const orderRef = db.doc(`restaurants/${tenantId}/orders/${source.activeOrderId}`);
  const orderSnap = await transaction.get(orderRef);
  if (!orderSnap.exists) {
    throw new ApiError(404, `Active order ${source.activeOrderId} not found`);
  }

  const orderData = orderSnap.data();

  // 2. WRITE ALL MUTATIONS ATOMICALLY
  const now = FirebaseFirestore.FieldValue.serverTimestamp();

  // Destination Table update
  transaction.update(destRef, {
    status: 'Occupied',
    subStatus: source.subStatus || 'dining',
    activeOrderId: source.activeOrderId,
    currentOrderTotal: source.currentOrderTotal || orderData.totalAmount || 0,
    customerName: source.customerName || orderData.customerName || 'Guest Diner',
    customerPhone: source.customerPhone || orderData.customerPhone || null,
    guestsCount: source.guestsCount || orderData.guestsCount || 1,
    seatingTime: source.seatingTime || now,
    assignedWaiterId: actor.uid,
    assignedWaiterName: actor.displayName,
    transferredFromTableId: sourceTableId,
    transferredAt: now,
    updatedAt: now
  });

  // Source Table reset to Cleaning
  transaction.update(sourceRef, {
    status: 'Cleaning',
    subStatus: null,
    activeOrderId: null,
    currentOrderId: null,
    currentOrderTotal: 0,
    customerName: null,
    customerPhone: null,
    guestsCount: 0,
    cleaningStartedAt: now,
    cleaningDurationMinutes: 10,
    transferredToTableId: destTableId,
    transferredAt: now,
    updatedAt: now
  });

  // Order update
  transaction.update(orderRef, {
    tableId: destTableId,
    tableNumber: dest.tableNumber || dest.number,
    tableName: dest.tableName || `Table ${dest.tableNumber}`,
    updatedAt: now,
    auditTrail: FirebaseFirestore.FieldValue.arrayUnion({
      action: 'TABLE_TRANSFER',
      fromTableId: sourceTableId,
      fromTableNumber: source.tableNumber || source.number,
      toTableId: destTableId,
      toTableNumber: dest.tableNumber || dest.number,
      actorUid: actor.uid,
      actorName: actor.displayName,
      timestamp: new Date().toISOString()
    })
  });

  // Record audit mutation
  const auditRef = db.collection(`restaurants/${tenantId}/table_mutations`).doc();
  transaction.set(auditRef, {
    id: auditRef.id,
    tenantId,
    branchId,
    actorUid: actor.uid,
    actorName: actor.displayName,
    actorRole: actor.role,
    operationType: 'TRANSFER',
    sourceTableId,
    destinationTableId: destTableId,
    orderId: source.activeOrderId,
    timestamp: now
  });
});
```

---

## 5. SEATING CAPACITY BUSINESS RULE SPECIFICATION

The previous arbitrary multiplication rule (`guestsCount <= capacity * 1.5` or `guestsCount <= capacity * 2`) is eliminated.

### 5.1 Authoritative Seating Capacity Rule
```
maxAllowedGuests = table.seatingCapacity + branchConfig.maxExtraSeatsPerTable
```

- `table.seatingCapacity`: Authoritative base seat count configured on the table document (`capacity`).
- `branchConfig.maxExtraSeatsPerTable`: Branch-configured allowance for extra chairs added to a table (configured in `/restaurants/{tenantId}/branches/{branchId}`).
  - **Default:** `1` extra chair for tables with `capacity <= 4`.
  - **Default:** `2` extra chairs for tables with `capacity > 4`.
  - **Max Hard Cap:** An extra seat addition cannot exceed `2` without explicit Manager PIN override.
- **Validation Invariant:**
  - If `guestsCount <= 0`: Reject with `HTTP 400 Bad Request ("Party size must be at least 1")`.
  - If `guestsCount > maxAllowedGuests`: Reject with `HTTP 400 Bad Request ("Party size ${guestsCount} exceeds maximum capacity ${maxAllowedGuests} for Table ${tableNumber}")`.
  - If manager overrides: The request must carry `managerOverride: true` and `managerPin: "****"`, and the audit record will flag `capacityOverridden = true`.

---

## 6. IMMUTABLE SERVER-SIDE AUDIT LOG SPECIFICATION

All table state transitions must append an immutable audit log record in `/restaurants/{tenantId}/table_mutations`:

```typescript
interface TableMutationAuditRecord {
  id: string;                       // Document ID (auto-generated)
  tenantId: string;
  branchId: string;
  tableId: string;
  tableNumber: string;
  operationType: 'CLAIM' | 'RELEASE' | 'TRANSFER' | 'OCCUPY' | 'CLEANING' | 'AVAILABLE' | 'ASSIGN' | 'UNASSIGN';
  actorUid: string;
  actorName: string;
  actorRole: string;
  idempotencyKey: string;
  previousState: {
    status?: string;
    subStatus?: string;
    assignedWaiterId?: string | null;
    activeOrderId?: string | null;
    guestsCount?: number;
    customerName?: string | null;
  };
  newState: {
    status: string;
    subStatus?: string | null;
    assignedWaiterId?: string | null;
    activeOrderId?: string | null;
    guestsCount?: number;
    customerName?: string | null;
  };
  metadata?: {
    destinationTableId?: string;
    destinationTableNumber?: string;
    transferReason?: string;
    orderTotal?: number;
    managerOverride?: boolean;
    clientIp?: string;
  };
  createdAt: FirebaseFirestore.Timestamp;
}
```

---

## 7. EXPLICIT AUDIT CLASSIFICATION

- **Verified Existing Implementation:**
  1. No serverless table mutation endpoint currently exists under `api/` (`api/orders`, `api/payments` exist, but no `api/waiter/tables`).
  2. Web app relies on client-side Firestore SDK writes in `src/shared/services/tableService.ts`.
  3. `firestore.rules#L546-L553` allows broad client updates without branch checks or payment verification.
- **Proposed Architecture:**
  1. Complete backend API contract (`POST /api/waiter/tables/mutation`) handling all 8 table mutations.
  2. Persistent 24-hour idempotency engine with canonical request SHA-256 payload conflict detection.
  3. 4-document atomic transaction protocol for table transfers.
  4. Non-bypassable payment verification gate preventing cleaning transitions for unpaid dining sessions.
  5. Anti-abandonment guards on server unassignment and table release.
- **Unresolved Questions:** Whether existing web app POS will be migrated to this endpoint simultaneously or if Firestore rules will temporarily require dual-support during rollout.
- **Security Limitations:** The Android Waiter app must not attempt table mutations until this backend endpoint is implemented and deployed.
- **Required Implementation Work:** Implement `/api/waiter/tables/mutation.ts` on backend; implement `TableMutationRepository` and Retrofit/Ktor mutation client in `:waiter`.
