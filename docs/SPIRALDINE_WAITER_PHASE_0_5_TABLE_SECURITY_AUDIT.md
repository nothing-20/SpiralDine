# SPIRALDINE WAITER — PHASE 0.5: TABLE MANAGEMENT SECURITY & CONCURRENCY AUDIT
## Deep Line-by-Line Verification of Floor Operations, Firestore Permissions & Concurrency Vulnerabilities

- **Project:** SpiralDine Multi-Tenant Restaurant SaaS Platform
- **Component:** Native Android Waiter Module (`:waiter`)
- **Scope:** Table lifecycle, concurrent claims, assignment, transfer, release, cleaning, branch/tenant boundaries
- **Audit Date:** November 2026
- **Status:** Phase 0.5 Architectural Verification Complete — Implementation Gate Closed

---

## 1. Executive Summary

This audit investigates the actual table management implementation across the SpiralDine platform. We examined the table service layer (`src/shared/services/tableService.ts`), web waiter UI components (`WaiterMatrix.tsx`, `WaiterAssignedTablesPage.tsx`), backend order processing (`api/orders/create.ts`), and production Firestore security rules (`firestore.rules`).

### Critical Audit Findings:
1. **Firestore Permissions vs Business Safety:** `firestore.rules#L546` allows any user matching `isTenantStaff(tenantId)` to write to `/tables/{tableId}`. While this guarantees coarse tenant isolation, it provides **zero business validation, zero branch boundary enforcement, and zero optimistic concurrency protection**.
2. **Concurrent Claim Race Condition:** In `WaiterMatrix.tsx#L1683-L1697`, table claiming uses a blind `updateDoc`. If two servers claim Table 4 simultaneously, the last write silently overwrites the first without atomic locking.
3. **Dangerous Flaw in Table Transfer:** In `WaiterAssignedTablesPage.tsx#L800-L850`, table transfer uses an unconditioned `writeBatch`. It transfers `activeOrderId` and changes `order.tableNumber`, but **fails to update `order.tableId`, `kitchenTickets`, or `printJobs`**, causing the kitchen to deliver food to the old table.
4. **Data Integrity Violation on Table Release:** In `WaiterMatrix.tsx#L1502-L1520`, completing cleaning executes a blind write that marks all lingering orders for the table as `status: 'COMPLETED'` and forces `paymentStatus: 'paid'` even if no payment was ever collected.

---

## 2. Source-Code Level Verification of Table Operations

### 2.1 Table Claiming & Assignment
- **Verified Source File:** `src/apps/owner/waiter/WaiterMatrix.tsx#L1683-L1697`
- **Actual Implementation:**
  ```typescript
  const handleClaimTable = async (tableId: string) => {
    if (!user?.tenantId || !user.uid) return;
    try {
      const tableRef = doc(db, 'restaurants', user.tenantId, 'tables', tableId);
      await updateDoc(tableRef, {
        assignedWaiterId: user.uid,
        assignedWaiterName: user.displayName || user.email || 'Staff Waiter',
        updatedAt: new Date().toISOString()
      });
      toast.success('You have claimed this table as server.');
    } catch (e) {
      console.error(e);
      toast.error('Failed to claim table.');
    }
  };
  ```
- **Vulnerability Analysis:**
  - **No Precondition Check:** Does not check if `assignedWaiterId` is already populated.
  - **Blind Overwrite:** If Waiter A claimed Table 5 at 12:00:01 and Waiter B claims Table 5 at 12:00:02, Waiter A's assignment is obliterated without warning.
  - **Android Mitigation Invariant:** Handheld table claims **must** execute inside a Firestore transaction (`runTransaction`) verifying `snapshot.data().assignedWaiterId == null || snapshot.data().assignedWaiterId == currentStaffUid`. If already claimed by another server, the transaction aborts with a descriptive conflict message.

---

### 2.2 Table Transfer Lifecycle
- **Verified Source File:** `src/apps/owner/waiter/WaiterAssignedTablesPage.tsx#L800-L850`
- **Actual Implementation:**
  ```typescript
  const handleTransferTableSubmit = async () => {
    if (!user?.tenantId || !transferTableSrc) return;
    try {
      const batch = writeBatch(db);
      if (transferDestTableId) {
        const destTable = tables.find(t => t.id === transferDestTableId);
        if (destTable) {
          const srcTableRef = doc(db, 'restaurants', user.tenantId, 'tables', transferTableSrc.id);
          const destTableRef = doc(db, 'restaurants', user.tenantId, 'tables', destTable.id);

          batch.update(srcTableRef, { activeOrderId: null, status: 'empty', seatingTime: null, guestsCount: 0 });
          batch.update(destTableRef, {
            activeOrderId: transferTableSrc.activeOrderId,
            status: transferTableSrc.status,
            seatingTime: transferTableSrc.seatingTime || new Date().toISOString(),
            guestsCount: transferTableSrc.guestsCount || 2,
            assignedWaiterId: transferTableSrc.assignedWaiterId,
            assignedWaiterName: transferTableSrc.assignedWaiterName
          });

          if (transferTableSrc.activeOrderId) {
            const orderRef = doc(db, 'restaurants', user.tenantId, 'orders', transferTableSrc.activeOrderId);
            batch.update(orderRef, { tableNumber: destTable.number });
          }
        }
      }
      await batch.commit();
  ```
- **Vulnerability Analysis:**
  1. **Unchecked Destination State:** `writeBatch` cannot perform atomic reads before writes. If another server seated guests at `destTable` 500ms earlier, the batch overwrites the destination table, creating a dual-party collision.
  2. **Incomplete Cross-Collection Mutation:** The batch updates `order.tableNumber`, but leaves:
     - `order.tableId` pointing to the source table.
     - All active `/kitchenTickets/{kotId}` documents containing the old `tableNumber`.
     - Active `/printJobs/{jobId}` containing the old `tableNumber`.
  3. **Operational Consequence:** Kitchen staff assemble dishes tagged for Table 2; runner brings food to Table 2, but the party was moved to Table 10.
  4. **Architectural Recommendation:** Table transfers involve 4 distinct document collections (`tables`, `orders`, `kitchenTickets`, `printJobs`). This operation is unsafe for client-side execution and **must be handled via a dedicated backend endpoint** (`POST /api/tables/[id]/transfer`) or **excluded from the initial MVP release (deferred to P2)**.

---

### 2.3 Table Cleaning & Release Lifecycle
- **Verified Source File:** `src/apps/owner/waiter/WaiterMatrix.tsx#L1497-L1520` and `tableService.ts#L559-L625`
- **Actual Implementation (`handleCompleteCleaningCC`):**
  ```typescript
  await tableService.setTableAvailable(user.tenantId, table.id);
  if (table.activeOrderId) {
    const orderRef = doc(db, 'restaurants', user.tenantId, 'orders', table.activeOrderId);
    await updateDoc(orderRef, { status: 'COMPLETED', isArchived: true });
  }
  const lingeringOrders = findAllActiveOrdersForTable(table, orders);
  for (const ord of lingeringOrders) {
    const ordRef = doc(db, 'restaurants', user.tenantId, 'orders', targetOrdId);
    await updateDoc(ordRef, { status: 'COMPLETED', isArchived: true, paymentStatus: ord.paymentStatus || 'paid' });
  }
  ```
- **Vulnerability Analysis:**
  - **Premature Payment Settlement:** Notice `paymentStatus: ord.paymentStatus || 'paid'`. If a party walked out without paying or if a busser cleaned the table before billing was recorded, the client forces `paymentStatus: 'paid'`. This corrupts the restaurant's financial ledger.
  - **Android Invariant:** Completing cleaning **must only transition table state** (`status: 'Available'`, `activeOrderId: null`). It must **never** mutate order payment statuses. Unpaid orders must transition to an audited `UNPAID_CLOSED` status or require manager approval.

---

### 2.4 Tenant & Branch Isolation
- **Verified Source File:** `firestore.rules#L541-L553`
  ```javascript
  match /tables/{tableId} {
    allow read: if true;
    allow create, delete: if isTenantManager(tenantId);
    allow update: if isTenantStaff(tenantId) || (...);
  }
  ```
- **Audit Findings:**
  - **Tenant Isolation:** Enforced. A waiter authenticated to Tenant A cannot mutate tables in `/restaurants/TenantB/tables/`.
  - **Branch Isolation Deficit:** A waiter assigned to `branchId: "branch_west"` can mutate tables belonging to `branchId: "branch_east"` within the same restaurant tenant because `isTenantStaff` does not verify `request.auth.token.branchId == resource.data.branchId`.
  - **Android Mitigation:** The native Android client must filter all local queries and enforce `branchId` match in local Room repositories, and all backend table mutations must pass through `requireBranchAccess` (`api/_lib/authMiddleware.ts#L499`).

---

## 3. Comparative Safety Matrix: Direct Firestore vs Backend API

| Table Mutation | Current Web Implementation | Risk Level | Can Direct Firestore Write Be Safe? | Recommended Android Architecture |
| :--- | :--- | :--- | :--- | :--- |
| **Claim Table** | Client `updateDoc` | Medium | **Yes, via `runTransaction`** with `assignedWaiterId == null` guard. | Client Firestore transaction with optimistic UI. |
| **Release Table** | Client `setDoc` | Low | **Yes, via `runTransaction`** checking that order is either paid or null. | Client Firestore transaction. |
| **Mark Cleaning** | Client `setTableCleaning` | Low | **Yes, via `updateDoc`** setting `status: 'Cleaning'`. | Client Firestore write. |
| **Complete Cleaning** | Client `setTableAvailable` | Critical | **No (if mutating orders)**. | Decoupled: Update table only; never touch order financials. |
| **Seat Party** | Handled in `/api/orders/create` | Low | **Yes, via backend API** during order creation. | Route through `/api/orders/create`. |
| **Table Transfer** | Client `writeBatch` (incomplete) | High | **No.** Requires multi-collection sync. | **Exclude from P0/P1 MVP (Defer to P2 backend endpoint).** |
| **Table Merge** | Client-side ad-hoc | High | **No.** Causes ticket & bill collision. | **Exclude from P0/P1 MVP (Defer to P2 backend endpoint).** |

---

## 4. Conclusion & Actionable Mandates for Android Waiter

1. **Table Claiming:** Must use atomic Firestore transactions with precondition checks.
2. **Table Cleaning Completion:** Must be strictly confined to table reset; must never fabricate payment status.
3. **Table Transfer & Merging:** Must be deferred to Phase 2 (P2) and implemented exclusively via serverless backend transactions to prevent kitchen ticket desynchronization.
