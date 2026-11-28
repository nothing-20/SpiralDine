# SPIRALDINE KITCHEN — UNIFIED SYNC, CONCURRENCY & INVENTORY DESIGN

**Document Identifier:** SPIRALDINE-ENG-KDS-DOC-003  
**Target:** Web KDS, Native Android KDS (`:kitchen`), Waiter Interface, POS, and Database Engine  
**Verification Date:** November 18, 2026  
**Auditor:** Senior Distributed Systems Architect & Mobile Database Engineer  
**Status:** ARCHITECTURAL DESIGN APPROVED FOR PRE-IMPLEMENTATION (READ-ONLY AUDIT PHASE)  

---

## 1. COMPREHENSIVE CLIENT INVENTORY & CONCURRENCY RISKS

`[VERIFIED IN REPOSITORY]` The following client code locations execute item status modifications in Firestore:

| Client Subsystem | Exact Source File & Line | Mutation Mechanics | Concurrency Risk Identified |
| :--- | :--- | :--- | :--- |
| **Web Kitchen Queue** | `src/apps/owner/kitchen/KitchenQueue.tsx:475-485` | `updateDoc` replacing entire `items: []` array | Overwrites concurrent status updates from other stations |
| **Web Bulk Actions** | `src/apps/owner/kitchen/KitchenQueue.tsx:590-605` | `updateDoc` replacing entire `items: []` array | Wipes out granular item timestamps from other devices |
| **Web Kitchen Ticket** | `src/apps/owner/kitchen/KitchenTicket.tsx:210-270` | Delegates to `KitchenQueue` bulk updater | Inherits array replacement race condition |
| **Waiter Details Drawer**| `src/apps/owner/waiter/WaiterOrderDetailsDrawer.tsx:328-340` | `updateDoc` replacing entire `items: []` array | Waiter serving a drink reverts chef's cooked dish status |
| **Waiter Matrix** | `src/apps/owner/waiter/WaiterMatrix.tsx:348, 2319` | `updateDoc` setting `items` during course dispatch | Race condition between floor staff and kitchen line |
| **Native Android KDS** | `com.spiraldine.kitchen` (`[NOT IMPLEMENTED]`) | Firestore `runTransaction` / Backend API | Undermined if web clients continue unversioned overwrites |

---

## 2. INVENTORY IDEMPOTENCY & AUDITABLE TRANSACTION LEDGER

### 2.1 Batch Dishes vs Made-To-Order Dishes
- `[VERIFIED IN REPOSITORY]` In `src/shared/services/kitchenService.ts:79-85`, batch dishes are identified by:
  `menuData.preparationMethod === 'batch' || menuData.productionMode === 'Batch Production'`.
- Made-to-order dishes have raw ingredients deducted upon order confirmation via recipe checks (`kitchenService.ts:35-73`).
- `[ARCHITECTURE DECISION]` The deterministic deduction ledger applies to **batch dishes** drawn down at the moment of cooking/plating (`READY` transition).

### 2.2 Ledger Document Schema
- **Path:** `restaurants/{tenantId}/inventoryLedger/{ledgerDocId}`
- **Deduction ID:** `DEDUCT_${orderId}_${orderItemId}`
- **Restock ID:** `RESTOCK_${orderId}_${orderItemId}`

```json
{
  "ledgerId": "DEDUCT_ORD-20261118-0042_ORD-20261118-0042-item-0",
  "tenantId": "rest_omega_77",
  "orderId": "ORD-20261118-0042",
  "orderItemId": "ORD-20261118-0042-item-0",
  "menuItemId": "item_mutton_biryani",
  "portionsDeducted": 2,
  "action": "DEDUCTION",
  "deductedAt": "2026-11-18T10:35:00.000Z",
  "chefUid": "usr_chef_anand",
  "status": "COMMITTED"
}
```

### 2.3 Resolution of 9 Critical Concurrency & Inventory Scenarios

| # | Operational Scenario | Exact Failure Risk | Architectural Resolution |
|---|----------------------|--------------------|--------------------------|
| **1** | **Chef taps READY twice** | Double stock decrement | `transaction.get(ledgerRef)` sees `exists == true`; skips decrement. |
| **2** | **Two chefs tap READY simultaneously** | Race condition on stock count | Firestore transaction retries the second transaction; ledger prevents double deduction. |
| **3** | **READY -> PREPARING -> READY** | Secondary stock decrement on 2nd Ready | Ledger document already exists from 1st Ready event; 2nd Ready updates status only. |
| **4** | **Offline retry replay** | Multi-tap queue committed on reconnect | All replayed writes target deterministic ID `DEDUCT_...`; strictly idempotent. |
| **5** | **Item cancelled BEFORE prep** | Unnecessary inventory adjustments | No ledger record exists; status set to `CANCELLED`; zero inventory changes. |
| **6** | **Item cancelled AFTER deduction** | Food cooked but not served | Manager prompt: if food discarded -> logs waste in `wasteLedger`; if returned to batch -> creates `RESTOCK_...` and increments `availableServings: +count`. |
| **7** | **Order cancellation** | Multiple items in mixed states | Iterates all items; for items with existing `DEDUCT_...`, generates compensating ledger entries. |
| **8** | **Item quantity modification** | Count changes from 2 to 3 | SpiralDine represents supplementary portions as new round items with distinct `orderItemId`. |
| **9** | **Recipe / portion config change after order** | Stale inventory ratios | Order document preserves snapshot of portions and recipe ID at creation time. |

---

## 3. OFFLINE-FIRST SYNCHRONIZATION DESIGN

### 3.1 Architectural Principles & Limitations
`[ARCHITECTURE DECISION]`
1. **No Offline Transactions:** Firestore transactions (`runTransaction`) require active server connectivity for consensus and **FAIL** immediately if executed offline.
2. **Local Room Database as Single Source of Truth (SSOT):** The Android KDS renders UI directly from Room SQLite flows.
3. **Optimistic Local Execution:** User actions commit immediately to Room with status `PENDING_SYNC`.
4. **Durable Outbound Queue:** Outbound mutations are persisted in SQLite (`pending_actions` table) to survive process death, force-stops, and reboots.

### 3.2 Schema: `PendingActionEntity` in Room
```kotlin
@Entity(
    tableName = "pending_actions",
    indices = [
        Index(value = ["syncStatus"]),
        Index(value = ["orderId"]),
        Index(value = ["createdAtEpochMs"])
    ]
)
data class PendingActionEntity(
    @PrimaryKey val actionId: String = UUID.randomUUID().toString(),
    val tenantId: String,
    val orderId: String,
    val itemIdentifier: String?,
    val actionType: String, // UPDATE_ITEM_STATUS, BULK_STATUS, ASSIGN_CHEF, DELAY
    val payloadJson: String,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val retryCount: Int = 0,
    val syncStatus: String = "PENDING", // PENDING, IN_FLIGHT, FAILED, CONFLICT_RESOLVED
    val lastError: String? = null
)
```

### 3.3 Database Cleanup Protection
`[ARCHITECTURE DECISION]` Automatic Room cleanup tasks (pruning historical orders older than 24 hours) MUST execute:
```sql
DELETE FROM kds_orders 
WHERE status IN ('SERVED', 'COMPLETED', 'CANCELLED') 
  AND completedAtEpochMs < :cutoffTime
  AND orderId NOT IN (SELECT DISTINCT orderId FROM pending_actions WHERE syncStatus != 'SYNCED');
```
Any order referenced by an uncommitted pending action is strictly immune from local deletion.

### 3.4 Reconnection Conflict Resolution Matrix

| Offline Action Pending | Live Server State on Reconnect | Conflict Resolution Engine | User Feedback |
| :--- | :--- | :--- | :--- |
| **Mark Item READY** | Order marked `CANCELLED` by Cashier | **Server Cancellation Wins:** Local item state reverted to `CANCELLED`. Action marked `CONFLICT_RESOLVED`. | Red notification banner: *"Order #104 was cancelled by Cashier while offline."* |
| **Mark Item PREPARING** | Item already marked `READY` by peer chef | **Forward Progression Wins:** Item remains `READY`. Obsolete preparing action discarded. | Green *Ready* badge retained. |
| **Mark Item READY** | Item marked `SERVED` by waiter | **Terminal Serving Wins:** Action discarded. Local state updated to `SERVED`. | Blue *Served* badge displayed. |
| **Assign Chef Anand** | Chef Suresh assigned on server | **Last-Write-Wins (LWW):** If offline tap epoch timestamp > server timestamp, commit; else discard. | Chef avatar updated accordingly. |

---

## 4. SUMMARY OF CONCURRENCY CONTRACTS

1. `[ARCHITECTURE DECISION]` Zero full-array document overwrites across all clients.
2. `[ARCHITECTURE DECISION]` `orderVersion: increment(1)` guarantees optimistic locking.
3. `[ARCHITECTURE DECISION]` Deterministic `inventoryLedger` guarantees single stock deductions across retries and crashes.
4. `[ARCHITECTURE DECISION]` Durable Room `pending_actions` queue guarantees offline survival and conflict-safe replay.
