# SPIRALDINE KITCHEN DASHBOARD: FIRESTORE & API DATA-FLOW SPECIFICATION

**Document Version:** 1.0.0  
**Audit Date:** November 18, 2026  
**Auditor Roles:** Cloud Infrastructure Engineer, Database Architect, Firebase Security Auditor  
**Scope:** Complete mapping of all Firestore collections, subcollections, fields, query constraints, write operations, indexes, and real-time cross-platform synchronization pipelines.

---

## 1. FIRESTORE COLLECTIONS & DATA ARCHITECTURE

All kitchen operations are strictly isolated by `tenantId` (the unique restaurant identifier). The system utilizes 11 distinct collections and subcollections:

```mermaid
flowchart TD
    subgraph RESTAURANT_TENANT ["restaurants/{tenantId}"]
        O["orders/{orderId}"]
        KT["kitchenTickets/{ticketId}"]
        M["menu/default/items/{itemId}"]
        MI["menu/default/items/{itemId}/ingredients/{ingId}"]
        INV["inventory/{ingredientId}"]
        INVM["inventory/{ingredientId}/movements/{movId}"]
        PBH["preparedBatchesHistory/{batchId}"]
        KA["kitchenAnnouncements/{annId}"]
        KS["kitchenShifts/{shiftId}"]
        SR["satisfactionRatings/{ratingId}"]
    end

    subgraph GLOBAL_ROOT ["Root Collections"]
        EMP["/employees/{employeeId}"]
    end

    O -.->|KOT Gen| KT
    O -.->|Deduct Stock| M
    M -.->|Recipe Check| MI
    MI -.->|Current Stock| INV
    INV -.->|Audit Trail| INVM
    M -.->|Batch Refill / Waste| PBH
    EMP -.->|Staff Assignment| O
```

---

## 2. EXHAUSTIVE QUERY SPECIFICATION

| Query ID | Collection Path | Filter Clauses (`where`) | Ordering (`orderBy`) | Limit | Query Type | Source File & Location | Required Composite Index |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Q-KDS-01** | `restaurants/{tenantId}/orders` | None (reads active restaurant orders) | Client-side `createdAt asc` | None | Real-time `onSnapshot` | `KitchenQueue.tsx:155` | None (Single collection) |
| **Q-KDS-02** | `/employees` | `tenantId == user.tenantId` AND `status == 'active'` | None | None | Real-time `onSnapshot` | `KitchenQueue.tsx:185` | `tenantId ASC, status ASC` |
| **Q-KDS-03** | `restaurants/{tenantId}/menu/default/items` | None | None | None | Real-time `onSnapshot` | `KitchenQueue.tsx:210` | None |
| **Q-KDS-04** | `restaurants/{tenantId}/kitchenTickets` | None | `createdAt asc` | None | Real-time `onSnapshot` | `kotService.ts:160` | `createdAt ASC` |
| **Q-KDS-05** | `restaurants/{tenantId}/kitchenAnnouncements` | `isActive == true` | `createdAt desc` | 20 | Real-time `onSnapshot` | `kitchenService.ts:250` | `isActive ASC, createdAt DESC` |
| **Q-KDS-06** | `restaurants/{tenantId}/inventory` | None | None | None | Real-time `onSnapshot` | `KitchenInventoryPage.tsx:160` | None |
| **Q-KDS-07** | `restaurants/{tenantId}/preparedBatchesHistory` | None | `timestamp desc` | 50 | Real-time `onSnapshot` | `LivePreparedInventory.tsx:55` | `timestamp DESC` |
| **Q-KDS-08** | `restaurants/{tenantId}/satisfactionRatings` | None | None | None | Real-time `onSnapshot` | `ChefPerformanceTab.tsx:25` | None |
| **Q-KDS-09** | `restaurants/{tenantId}/kitchenTickets` (Next Num) | None | `createdAt desc` | 1 | One-shot `getDocs` | `kotService.ts:45` | `createdAt DESC` |
| **Q-KDS-10** | `.../menu/default/items/{id}/ingredients` | None | None | None | One-shot `getDocs` | `kitchenService.ts:35` | None |

---

## 3. EXHAUSTIVE WRITE OPERATIONS SPECIFICATION

| Operation ID | Target Document Path | Operation Type | Payload Fields & Data Types | Business Trigger | Idempotency & Validation | Source File & Location |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **W-KDS-01** | `restaurants/{tenantId}/orders/{docId}` | `updateDoc` | `items: Array<OrderItem>`, `status: String`, `updatedAt: ISOString`, `timeline: arrayUnion(ITimelineEvent)`, `cookingStartedAt: ISOString?`, `readyAt: ISOString?` | Chef advances item state (`handleItemStatusUpdate`) | Deep sanitization via `JSON.parse(JSON.stringify)` prevents undefined errors. | `KitchenQueue.tsx:475` |
| **W-KDS-02** | `restaurants/{tenantId}/orders/{docId}` | `updateDoc` | Same as W-KDS-01 with bulk item mutations | Chef advances multiple items (`handleBulkItemStatusUpdate`) | Atomic document update. | `KitchenQueue.tsx:590` |
| **W-KDS-03** | `restaurants/{tenantId}/orders/{docId}` | `updateDoc` | `status: String`, `updatedAt: ISOString`, `timeline: arrayUnion(...)`, `acceptedAt / cookingStartedAt / readyAt / servedAt: ISOString` | Order-level status advancement | Validates order existence via `resolveTargetOrderAndDocId`. | `KitchenQueue.tsx:630` |
| **W-KDS-04** | `restaurants/{tenantId}/orders/{docId}` | `updateDoc` | `assignedChefId: String`, `assignedChefName: String`, `assignedAt: ISOString` | Assign Chef action | Overwrites previous assignment. | `KitchenQueue.tsx:660` |
| **W-KDS-05** | `restaurants/{tenantId}/orders/{docId}` | `updateDoc` | `status: "PAUSED"`, `pauseReason: String`, `pausedAt: ISOString` | Pause Order action | Audit trail recorded. | `KitchenQueue.tsx:685` |
| **W-KDS-06** | `restaurants/{tenantId}/orders/{docId}` | `updateDoc` | `status: "PREPARING"`, `resumedAt: ISOString` | Resume Order action | Clears pause lock. | `KitchenQueue.tsx:710` |
| **W-KDS-07** | `restaurants/{tenantId}/orders/{docId}` | `updateDoc` | `status: "PREPARING"`, `recallReason: String`, `recalledAt: ISOString` | Recall Order action | Moves completed order back to preparing. | `KitchenQueue.tsx:735` |
| **W-KDS-08** | `restaurants/{tenantId}/orders/{docId}` | `updateDoc` | `kitchenNotes: String` OR `chefNotes: String` | Edit Notes action | Text update. | `KitchenQueue.tsx:760` |
| **W-KDS-09** | `restaurants/{tenantId}/orders/{docId}` | `updateDoc` | `priority: String`, `priorityOverride: true` | Priority change | Bypasses automated priority engine. | `KitchenQueue.tsx:775` |
| **W-KDS-10** | `restaurants/{tenantId}/menu/default/items/{id}` | `updateDoc` | `availableServings: Number`, `isAvailable: Boolean`, `available: Boolean`, `updatedAt: ISOString` | Automatic deduction when item marked READY | Prevents negative servings via `Math.max(0, servings - count)`. | `KitchenQueue.tsx:340` |
| **W-KDS-11** | `restaurants/{tenantId}/menu/default/items/{id}` | `updateDoc` | `availableServings: Number`, `isAvailable: true`, `lastPreparedAt: ISOString`, `lastPreparedBy: String` | Prepare Batch action | Increments servings by batch size. | `KitchenQueue.tsx:795` |
| **W-KDS-12** | `restaurants/{tenantId}/orders/{orderId}` | `setDoc` | Complete `IKdsOrder` document | Walk-in counter order creation | Generates deterministic ID `ORD-XXXXXXXX`. | `WalkInOrderModal.tsx:90` |
| **W-KDS-13** | `restaurants/{tenantId}/kitchenTickets/{id}` | `setDoc` | Complete `IKitchenTicket` document | New order KOT creation | Deterministic ID `KOT-${orderId}-R${round}`. | `kotService.ts:115` |
| **W-KDS-14** | `restaurants/{tenantId}/inventory/{id}` | `updateDoc` | `currentStock: Number`, `lastAdjustedAt: ISOString`, `lastAdjustedBy: String` | Stock refill or deduction | Linked movement document written in batch. | `KitchenInventoryPage.tsx:320` |
| **W-KDS-15** | `.../preparedBatchesHistory/{batchId}` | `addDoc` | `type: "refill" | "waste"`, `itemId: String`, `itemName: String`, `portionsAdded/Discarded: Number`, `timestamp: ISOString`, `preparedBy: String`, `reason: String?` | Batch refill or portion waste logged | Immutable audit record. | `LivePreparedInventory.tsx:110` |
| **W-KDS-16** | `restaurants/{tenantId}/orders/{docId}` | `writeBatch` | Simultaneous status updates across N orders | Bulk Actions Toolbar confirmation | Atomic all-or-nothing execution. | `KitchenQueue.tsx:610` |

---

## 4. CROSS-PLATFORM REAL-TIME SYNCHRONIZATION MATRIX

This matrix details how an event originating in the Kitchen Dashboard instantly updates other applications in the SpiralDine ecosystem:

| Kitchen Action | Firestore Event | Customer App Effect | Waiter App Effect | Cashier / POS Effect | PrintBridge Effect |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Chef Marks Item PREPARING** | `orders/{id}.items[i].status = "PREPARING"` | Tracker advances to *"Cooking in Kitchen"*. Prep animation begins. | Item pill turns yellow on table card. | Displays *"In Kitchen"*. | None. |
| **Chef Marks Item READY** | `orders/{id}.items[i].status = "READY"` | Tracker shows dish ready. | Table badge alerts *"Food Ready to Serve"*. Waiter receives pickup buzzer. | Displays dish ready. | None. |
| **Chef Marks Entire Order READY** | `orders/{id}.status = "READY"` | Customer sees *"Your meal is ready!"* | Waiter receives high-priority table notification. | Order line turns green. | None. |
| **Chef Marks Order SERVED** | `orders/{id}.status = "SERVED"` | Prompt for feedback / review appears. | Table turns from *"Food Ready"* to *"Eating / Occupied"*. | Order marked as served. | None. |
| **Chef 86s Menu Item (Out of Stock)** | `menu/default/items/{id}.isAvailable = false` | Dish grayed out with *"Sold Out"*. Add to cart disabled. | Waiter POS disables dish with *"86'd by Kitchen"*. | Counter POS blocks item. | None. |
| **New Customer QR Order** | `orders/{id}` created with `status = "PLACED"` | Order confirmation screen with prep timer. | Waiter sees new order badge on table. | POS rings new order sound. | PrintBridge automatically prints KOT ticket. |
| **Chef Reprints KOT** | `kitchenTickets/{id}.printCount++` | None. | None. | None. | PrintBridge prints duplicate ticket with banner. |
| **Chef Pauses Order** | `orders/{id}.status = "PAUSED"` | Customer sees delay notice: *"Order delayed by kitchen"*. | Waiter alerted with pause reason. | Manager sees paused badge. | None. |

---

## 5. REQUIRED COMPOSITE INDEXES IN FIRESTORE

To ensure zero production latency and prevent index-missing query exceptions, the following composite indexes must exist in `firestore.indexes.json`:

```json
{
  "indexes": [
    {
      "collectionGroup": "employees",
      "queryScope": "COLLECTION",
      "fields": [
        { "fieldPath": "tenantId", "order": "ASCENDING" },
        { "fieldPath": "status", "order": "ASCENDING" }
      ]
    },
    {
      "collectionGroup": "kitchenTickets",
      "queryScope": "COLLECTION",
      "fields": [
        { "fieldPath": "createdAt", "order": "DESCENDING" }
      ]
    },
    {
      "collectionGroup": "kitchenAnnouncements",
      "queryScope": "COLLECTION",
      "fields": [
        { "fieldPath": "isActive", "order": "ASCENDING" },
        { "fieldPath": "createdAt", "order": "DESCENDING" }
      ]
    },
    {
      "collectionGroup": "preparedBatchesHistory",
      "queryScope": "COLLECTION",
      "fields": [
        { "fieldPath": "timestamp", "order": "DESCENDING" }
      ]
    }
  ]
}
```
