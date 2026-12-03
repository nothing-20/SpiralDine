# SPIRALDINE WAITER — PHASE 1.3: TABLE MUTATION FINAL SECURITY CONTRACT & INTEGRITY SPECIFICATION

**Target Module:** `:waiter` (`com.spiraldine.waiter`)  
**Scope:** Serverless Table Mutation Contracts, Order Reference Consistency, Concurrency, and Idempotency Protection  
**Status:** Architecture Specification (No Mutations Implemented in this Phase)  

---

## 1. TRANSACTIONAL & INTEGRITY INVARIANTS

Every dining floor mutation endpoint must adhere to six mandatory transactional integrity rules:

1. **Zero Client Trust:** Identity (`waiterUid`), restaurant (`tenantId`), and branch (`branchId`) are extracted exclusively from the cryptographically verified token and `/users/{uid}` via `requireActiveWaiterContext()`.
2. **Atomic Firestore Transactions:** All multi-document updates (table + order + audit log + idempotency record) execute within a single atomic `db.runTransaction()`. Partial writes are physically impossible.
3. **Persistent Idempotency with Payload Mismatch Protection:**
   - Every mutation accepts `idempotencyKey` (`UUIDv4`).
   - The backend computes `SHA-256(canonicalJson(requestBody))` and queries `/restaurants/{tenantId}/idempotencyKeys/{idempotencyKey}`.
   - If the key exists with the **identical payload hash**, the cached result is returned (`200 OK`).
   - If the key exists with a **different payload hash**, the transaction aborts with HTTP `422 UNPROCESSABLE_ENTITY` (`IDEMPOTENCY_PAYLOAD_MISMATCH`).
4. **Order Reference Consistency:** Mutations that alter table identity or state must atomically synchronize active order records (`/restaurants/{tenantId}/orders/{activeOrderId}`).
5. **No Abandonment of Active Diners:** A waiter cannot release a table while diners are actively seated or an order is open without manager authorization or re-assignment.
6. **No Premature Cleaning:** A table cannot transition to `'Cleaning'` while an unbilled or unpaid order exists.

---

## 2. DETAILED REFINED MUTATION CONTRACTS

### 2.1 Operation 1: Claim Table (`POST /api/waiter/tables/claim`)

- **Objective:** Waiter claims an unassigned table.
- **Allowed Roles:** Canonical `waiter`, `captain`, `manager`, `owner`.
- **Preconditions:**
  - Table document exists in caller's `tenantId` and `branchId`.
  - `table.isArchived != true` and `table.isActive != false`.
  - `table.status` is NOT `'Disabled'`.
  - `table.assignedWaiterId` must be `null`, `""`, or equal to `callerUid` (idempotent re-claim).
- **Postconditions (Atomically Mutated):**
  - `assignedWaiterId = callerUid`
  - `assignedWaiterName = callerDisplayName`
  - `updatedAt = FieldValue.serverTimestamp()`
  - If table has an `activeOrderId`, update `order.assignedWaiterId = callerUid` and `order.assignedWaiterName = callerDisplayName`.
- **Concurrency Conflict:** If another waiter claims the table concurrently, Firestore transaction detects `assignedWaiterId != null` and rolls back with `409 TABLE_ALREADY_CLAIMED`.
- **Audit Record:** Emits `TABLE_CLAIMED` into `/auditLogs`.

---

### 2.2 Operation 2: Release Table (`POST /api/waiter/tables/release`)

- **Objective:** Waiter unclaims table assignment.
- **Allowed Roles:** `waiter` (own assignment only), `manager` / `owner` (any table).
- **Anti-Abandonment Protection:**
  - If `table.status == 'Occupied'` or `table.activeOrderId != null`:
    - Normal waiter release is **REJECTED** with `400 CANNOT_ABANDON_ACTIVE_DINERS`.
    - Requires either a table transfer to another waiter (Operation 3) or manager override with `forceRelease: true`.
- **Preconditions:**
  - Table exists in caller's branch.
  - Caller is either the currently assigned waiter OR holds manager/owner role.
- **Postconditions:**
  - `assignedWaiterId = null`
  - `assignedWaiterName = null`
  - `updatedAt = FieldValue.serverTimestamp()`
  - If `forceRelease: true` on an active order, update `order.assignedWaiterId = null`.
- **Audit Record:** Emits `TABLE_RELEASED`.

---

### 2.3 Operation 3: Transfer Table (`POST /api/waiter/tables/transfer`)

- **Objective:** Transfer diners and active orders from Table A to Table B, OR transfer waiter assignment from Waiter X to Waiter Y.
- **Sub-Type A: Physical Table Relocation (Table A -> Table B):**
  - **Preconditions:**
    - Source Table A is `'Occupied'` in caller's branch.
    - Destination Table B is `'Available'` in the **identical branch**.
  - **Atomic Transaction Updates:**
    1. Read Source Table A, Destination Table B, and `activeOrderId`.
    2. Update Destination Table B:
       - `status = 'Occupied'`, `subStatus = SourceTable.subStatus`
       - `activeOrderId = SourceTable.activeOrderId`
       - `currentOrderTotal = SourceTable.currentOrderTotal`
       - `guestsCount = SourceTable.guestsCount`
       - `customerName = SourceTable.customerName`
       - `customerPhone = SourceTable.customerPhone`
       - `seatingTime = SourceTable.seatingTime`
       - `assignedWaiterId = SourceTable.assignedWaiterId`
       - `assignedWaiterName = SourceTable.assignedWaiterName`
    3. Update Source Table A:
       - `status = 'Cleaning'`
       - `activeOrderId = null`
       - `currentOrderTotal = 0`
       - `assignedWaiterId = null`
    4. **Order Reference Synchronization:**
       - Read `/restaurants/{tenantId}/orders/{activeOrderId}`.
       - Update `order.tableId = TableB.id`, `order.tableNumber = TableB.tableNumber`.
- **Sub-Type B: Staff Assignment Transfer (Waiter X -> Waiter Y):**
  - **Preconditions:**
    - Target Waiter UID exists in `/users/{targetUid}`, `status == 'active'`, `role == 'waiter'`, and `branchId == table.branchId`.
  - **Atomic Transaction Updates:**
    - Table: `assignedWaiterId = targetUid`, `assignedWaiterName = targetProfile.displayName`.
    - Active Order (if exists): `order.assignedWaiterId = targetUid`, `order.assignedWaiterName = targetProfile.displayName`.
- **Audit Record:** Emits `TABLE_TRANSFERRED` with previous and new entity IDs.

---

### 2.4 Operation 4: Mark Table Occupied / Seat Diners (`POST /api/waiter/tables/occupy`)

- **Objective:** Walk-in or reservation party is seated at an available table.
- **Allowed Roles:** `waiter`, `manager`, `owner` of the same branch.
- **Preconditions:**
  - Table status is strictly `'Available'`.
  - `guestsCount` is between 1 and `table.seatingCapacity * 2`.
- **Postconditions:**
  - `status = 'Occupied'`
  - `subStatus = 'seated'`
  - `guestsCount = req.body.guestsCount`
  - `customerName = req.body.customerName ?: ""`
  - `customerPhone = req.body.customerPhone ?: ""`
  - `seatingTime = FieldValue.serverTimestamp()`
  - `assignedWaiterId = table.assignedWaiterId ?: callerUid` (auto-claims if unassigned)
  - `assignedWaiterName = table.assignedWaiterName ?: callerDisplayName`
  - `updatedAt = FieldValue.serverTimestamp()`
- **Audit Record:** Emits `TABLE_SEATED`.

---

### 2.5 Operation 5: Mark Table Cleaning (`POST /api/waiter/tables/cleaning`)

- **Objective:** Table service concluded; table flagged for sanitization.
- **Allowed Roles:** `waiter`, `manager`, `owner`, `cleaning_staff` of the same branch.
- **Financial Guardrail:**
  - The transaction reads `table.activeOrderId`.
  - If `activeOrderId != null`:
    - Reads `/restaurants/{tenantId}/orders/{activeOrderId}`.
    - If `order.paymentStatus != 'PAID'` and `order.status != 'COMPLETED'`:
      - **REJECTED** with `400 UNPAID_ORDER_EXISTS`: `"Cannot mark table for cleaning while Order #ORD-X is unpaid."`
      - Overridable only by `manager` or `owner` with explicit `managerVoidConfirmation: true`.
- **Postconditions:**
  - `status = 'Cleaning'`
  - `subStatus = 'cleaning'`
  - `cleaningStartedAt = FieldValue.serverTimestamp()`
  - `activeOrderId = null`
  - `currentOrderTotal = 0`
  - `customerName = ""`
  - `customerPhone = ""`
  - `updatedAt = FieldValue.serverTimestamp()`
- **Audit Record:** Emits `TABLE_CLEANING_STARTED`.

---

### 2.6 Operation 6: Mark Table Available (`POST /api/waiter/tables/available`)

- **Objective:** Sanitization completed; table ready for new diners.
- **Preconditions:** Table status is `'Cleaning'` or `'Reserved'`.
- **Postconditions:**
  - `status = 'Available'`
  - `subStatus = null`
  - `cleaningCompletedAt = FieldValue.serverTimestamp()`
  - `guestsCount = 0`
  - `assignedWaiterId = null` (cleared for next service cycle)
  - `assignedWaiterName = null`
  - `seatingTime = null`
  - `updatedAt = FieldValue.serverTimestamp()`
- **Audit Record:** Emits `TABLE_AVAILABLE`.

---

### 2.7 Operation 7: Assign Waiter by Manager (`POST /api/waiter/tables/assign`)

- **Objective:** Floor manager or lead captain assigns a specific waiter to a table.
- **Allowed Roles:** Strictly `owner`, `admin`, `manager`, `captain`.
- **Target Staff Authorization Guardrail:**
  - Transaction reads `/users/{targetStaffUid}`.
  - Asserts `targetUser.status == 'active'`.
  - Asserts `targetUser.role in ['waiter', 'captain']`.
  - Asserts `targetUser.branchId == table.branchId` or `cleanTargetBranch in targetUser.assignedBranchIds`.
  - If any condition fails, rolls back with `400 INVALID_TARGET_STAFF`.
- **Postconditions:**
  - `assignedWaiterId = targetStaffUid`
  - `assignedWaiterName = targetStaffProfile.displayName`
  - `assignedByUid = callerUid`
  - If `activeOrderId != null`, syncs `order.assignedWaiterId = targetStaffUid`.
- **Audit Record:** Emits `WAITER_ASSIGNED_BY_MANAGER`.

---

### 2.8 Operation 8: Remove Waiter Assignment by Manager (`POST /api/waiter/tables/unassign`)

- **Objective:** Manager unassigns waiter without disrupting occupancy or active diners.
- **Allowed Roles:** Strictly `owner`, `admin`, `manager`.
- **Postconditions:**
  - `assignedWaiterId = null`
  - `assignedWaiterName = null`
  - `updatedAt = FieldValue.serverTimestamp()`
- **Audit Record:** Emits `WAITER_UNASSIGNED_BY_MANAGER`.

---

## 3. AUDIT CONCLUSION

The table mutation contracts enforce order reference consistency, anti-abandonment protections, unpaid order guardrails, target employee verification, and persistent idempotency mismatch detection. **All mutations remain disabled until serverless endpoints implementing these contracts are deployed.**
