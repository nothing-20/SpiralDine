# SPIRALDINE WAITER — PHASE 1.2: TABLE MUTATION SECURITY CONTRACT & AUTHORIZATION SPECIFICATION

**Target Module:** `:waiter` (`com.spiraldine.waiter`)  
**Scope:** Strict Server-Side Contracts for All Dining Floor Table Mutations  
**Status:** Architectural Specification (Implementation Deferred to Authorized Phase)  

---

## 1. UNIVERSAL CONTRACT INVARIANTS

Every mutation endpoint in this specification adheres to non-negotiable security rules:

1. **Zero Client Trust:** The backend NEVER trusts client-supplied `tenantId`, `branchId`, `waiterId`, or `waiterName`. All identity parameters are extracted strictly from the cryptographically verified Firebase ID token and authoritative `/users/{uid}` profile.
2. **Mandatory Token & Profile Verification:** Every call invokes `requireBranchAccess()` via backend middleware, rejecting callers with inactive accounts or invalid roles.
3. **Transaction Atomicity:** Every table mutation executes within an atomic Firestore Admin SDK transaction (`db.runTransaction()`). If table state changed between read and write, the transaction aborts with a conflict error.
4. **Idempotency Guarantee:** Every mutation payload must include an `idempotencyKey` (`UUIDv4`). If the same operation is retried due to network timeout, the backend detects the key and returns the identical success payload without double-mutating.
5. **Immutable Audit Logging:** Every successful mutation writes an immutable log record to `/restaurants/{tenantId}/auditLogs`.

---

## 2. DETAILED MUTATION CONTRACTS

### 2.1 Operation 1: Claim Table (`POST /api/waiter/tables/claim`)

- **Objective:** An active waiter on duty claims responsibility for serving an unclaimed table.
- **Caller Context:**
  - Authenticated Firebase UID: `req.auth.uid`
  - Required Role: Canonical `waiter` (or `captain`, `manager`, `owner`)
  - Tenant Verification: Must match `table.tenantId`
  - Branch Verification: Must match `table.branchId`
- **Preconditions (Current Table State):**
  - Table document exists and `isActive != false` and `isArchived != true`.
  - `assignedWaiterId` must be `null`, `""`, or equal to the calling `req.auth.uid` (idempotent re-claim).
  - Table status must NOT be `'Disabled'`.
- **Postconditions (Mutated Table State):**
  - `assignedWaiterId = req.auth.uid`
  - `assignedWaiterName = userProfile.displayName ?: userProfile.name`
  - `updatedAt = FieldValue.serverTimestamp()`
  - `lastClaimedAt = FieldValue.serverTimestamp()`
- **Concurrency & Atomicity:**
  - Executed inside a Firestore transaction.
  - If another waiter claims the table concurrently, the transaction detects `assignedWaiterId != null` and fails with `409 CONFLICT`.
- **Error Responses:**
  - `401 INVALID_TOKEN`: Token expired or invalid.
  - `403 BRANCH_ACCESS_DENIED`: Waiter is not assigned to this table's branch.
  - `409 TABLE_ALREADY_CLAIMED`: Table is already assigned to another waiter (`"Table is currently assigned to John Doe"`).
- **Audit Logging:** Logs `TABLE_CLAIMED` with `tableId`, `tableNumber`, `waiterUid`, `waiterName`, `branchId`, `timestamp`.

---

### 2.2 Operation 2: Release Table (`POST /api/waiter/tables/release`)

- **Objective:** A waiter releases their claim on a table (shift end, re-assignment, or finished service).
- **Caller Context:**
  - Authenticated Firebase UID: `req.auth.uid`
  - Required Role: Canonical `waiter` (or `manager`, `owner`)
- **Preconditions (Current Table State):**
  - Table document exists.
  - `assignedWaiterId == req.auth.uid` (Waiters can only release their OWN tables; `manager` or `owner` can release any table).
  - If table has active unbilled or unpaid orders, release requires an explicit `forceRelease: true` flag if initiated by a manager.
- **Postconditions (Mutated Table State):**
  - `assignedWaiterId = null`
  - `assignedWaiterName = null`
  - `updatedAt = FieldValue.serverTimestamp()`
- **Concurrency & Atomicity:**
  - Executed inside Firestore transaction. Re-checking `assignedWaiterId` ensures no race conditions.
- **Error Responses:**
  - `403 NOT_ASSIGNED_WAITER`: Cannot release a table assigned to a different staff member.
  - `400 ACTIVE_ORDER_EXISTS`: Table has active diners; reassign or settle before releasing.
- **Audit Logging:** Logs `TABLE_RELEASED` with `tableId`, `releasedByUid`, `previousWaiterUid`.

---

### 2.3 Operation 3: Transfer Table (`POST /api/waiter/tables/transfer`)

- **Objective:** Transfer an active table assignment from one waiter to another waiter, or transfer diners from Table A to Table B.
- **Caller Context:**
  - Authenticated Firebase UID: `req.auth.uid`
  - Required Role: `waiter` (releasing waiter or accepting waiter), `manager`, `owner`.
- **Preconditions:**
  - Source Table: Must exist in caller's tenant and branch.
  - Destination Table: Must exist in the same tenant and branch, and status must be `'Available'`.
  - Target Waiter (if waiter transfer): Target UID must exist in `/users/{targetUid}`, `status == 'active'`, `role == 'waiter'`, and `branchId == sourceTable.branchId`.
- **Postconditions:**
  - If transferring diners to new table: Source table status transitions to `'Cleaning'`, destination table status transitions to `'Occupied'` with copied `activeOrderId`, `customerName`, `guestsCount`, and `seatingTime`.
  - If transferring waiter assignment: `assignedWaiterId = targetUid`, `assignedWaiterName = targetProfile.displayName`.
- **Concurrency & Atomicity:**
  - Atomic multi-document Firestore transaction updating both source and target table documents simultaneously.
- **Error Responses:**
  - `400 INVALID_TARGET_TABLE`: Destination table is occupied or in cleaning.
  - `403 CROSS_BRANCH_TRANSFER_DENIED`: Source and destination must belong to identical branch.
- **Audit Logging:** Logs `TABLE_TRANSFERRED` with `sourceTableId`, `targetTableId`, `fromWaiter`, `toWaiter`.

---

### 2.4 Operation 4: Mark Table Occupied (`POST /api/waiter/tables/occupy`)

- **Objective:** Walk-in diners are seated at an available table.
- **Caller Context:** `waiter`, `manager`, `owner` of the same branch.
- **Preconditions:**
  - Table status must be `'Available'`.
  - `guestsCount` must be an integer between 1 and `table.seatingCapacity * 2`.
- **Postconditions:**
  - `status = 'Occupied'`
  - `subStatus = 'seated'`
  - `guestsCount = request.body.guestsCount`
  - `customerName = request.body.customerName ?: ""`
  - `customerPhone = request.body.customerPhone ?: ""`
  - `seatingTime = FieldValue.serverTimestamp()`
  - `seatedAt = FieldValue.serverTimestamp()`
  - `assignedWaiterId = req.auth.uid` (if currently unassigned)
  - `updatedAt = FieldValue.serverTimestamp()`
- **Concurrency & Atomicity:**
  - Transaction prevents double-seating if two staff members seat walk-ins simultaneously.
- **Error Responses:**
  - `409 TABLE_NOT_AVAILABLE`: Table is already occupied or being cleaned.
  - `400 INVALID_GUEST_COUNT`: Guest count must be greater than 0.
- **Audit Logging:** Logs `TABLE_SEATED` with `tableNumber`, `guestsCount`, `waiterUid`.

---

### 2.5 Operation 5: Mark Table Cleaning (`POST /api/waiter/tables/cleaning`)

- **Objective:** Diners have paid and departed; table requires bussing and sanitization.
- **Caller Context:** `waiter`, `manager`, `owner` of the same branch.
- **Preconditions:**
  - Table status must be `'Occupied'` (with dining/bill paid) or manually transitioned from `'Available'`.
- **Postconditions:**
  - `status = 'Cleaning'`
  - `subStatus = 'cleaning'`
  - `cleaningStartedAt = FieldValue.serverTimestamp()`
  - `activeOrderId = null`
  - `currentOrderTotal = 0`
  - `customerName = ""`
  - `customerPhone = ""`
  - `updatedAt = FieldValue.serverTimestamp()`
- **Concurrency & Atomicity:**
  - Transaction asserts that any open active order is marked paid or completed.
- **Audit Logging:** Logs `TABLE_CLEANING_STARTED`.

---

### 2.6 Operation 6: Mark Table Available (`POST /api/waiter/tables/available`)

- **Objective:** Table sanitization complete; table ready for new diners.
- **Caller Context:** `waiter`, `manager`, `owner`, or `cleaning_staff` of the same branch.
- **Preconditions:**
  - Table status is `'Cleaning'` or `'Reserved'`.
- **Postconditions:**
  - `status = 'Available'`
  - `subStatus = null`
  - `cleaningCompletedAt = FieldValue.serverTimestamp()`
  - `guestsCount = 0`
  - `customerName = null`
  - `customerPhone = null`
  - `seatingTime = null`
  - `assignedWaiterId = null` (cleared for next service cycle)
  - `assignedWaiterName = null`
  - `updatedAt = FieldValue.serverTimestamp()`
- **Concurrency & Atomicity:** Single document transaction.
- **Audit Logging:** Logs `TABLE_MADE_AVAILABLE`.

---

### 2.7 Operation 7: Assign Waiter to Table (`POST /api/waiter/tables/assign`)

- **Objective:** A Floor Manager, Captain, or Owner explicitly assigns a specific waiter to a table.
- **Caller Context:**
  - Authenticated Role: Strictly `owner`, `admin`, `manager`, or `captain`.
  - Target Waiter UID: Checked against `/users/{targetUid}`, requiring `status == 'active'`, `role == 'waiter'`, and branch match.
- **Postconditions:**
  - `assignedWaiterId = targetUid`
  - `assignedWaiterName = targetProfile.displayName`
  - `assignedBy = req.auth.uid`
  - `updatedAt = FieldValue.serverTimestamp()`
- **Audit Logging:** Logs `WAITER_ASSIGNED_BY_MANAGER`.

---

### 2.8 Operation 8: Remove Waiter Assignment (`POST /api/waiter/tables/unassign`)

- **Objective:** Manager unassigns waiter without changing table occupancy status.
- **Caller Context:** Strictly `owner`, `admin`, `manager`.
- **Postconditions:**
  - `assignedWaiterId = null`
  - `assignedWaiterName = null`
  - `updatedAt = FieldValue.serverTimestamp()`
- **Audit Logging:** Logs `WAITER_UNASSIGNED_BY_MANAGER`.

---

## 3. AUDIT & GATE SUMMARY

All 8 operations specified above have complete security preconditions, postconditions, and concurrency handling. **In Phase 2, table mutations will remain disabled until these endpoints are implemented and deployed.**
