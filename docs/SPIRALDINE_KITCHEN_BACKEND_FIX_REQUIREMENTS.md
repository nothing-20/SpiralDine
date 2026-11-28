# SPIRALDINE KITCHEN — BACKEND FIX REQUIREMENTS SPECIFICATION

**Project:** SpiralDine Multi-Tenant Restaurant SaaS Platform  
**Target:** Backend APIs, Vercel Serverless Functions, and Firestore Transactions  
**Author:** Senior Backend Architect & Cloud Infrastructure Engineer  
**Status:** IMPLEMENTATION-READY SPECIFICATION (AUDIT PHASE ONLY — DO NOT DEPLOY YET)  

---

## 1. OBJECTIVE & SCOPE

This specification details the exact backend modifications required to support the native Android Kitchen Display System (KDS) and resolve critical operational defects identified during the codebase audit:
1. **Defect in `/api/orders/create`:** Staff walk-in orders are currently rejected with `403 Forbidden` due to strict customer UID matching.
2. **Missing Atomic Item Status API / Transaction Rule:** Multi-chef concurrent item updates overwrite each other due to client-side full-array overwrites.
3. **Inventory Batch Deduction Race Condition:** Lack of idempotency keys leads to negative inventory during offline replay.
4. **KOT Generation Incompleteness:** The backend order creation endpoint currently creates a generic KOT document that lacks sequential `numericTicketNumber` and station-based routing.

---

## 2. FIX 1: STAFF WALK-IN ORDER SUPPORT IN `/api/orders/create`

### 2.1. Current Vulnerability & Defect
Lines 104-108 in `api/orders/create.ts` currently execute:
```typescript
if (customerId && customerId !== authUser.uid) {
  return res.status(403).json({
    error: 'Forbidden: Authenticated UID does not match requested customerId.',
  });
}
```
When a chef, waiter, or cashier logs into the tablet and fires a walk-in order via `WalkInOrderModal.tsx`, the request fails with `403 Forbidden` because `authUser.uid` belongs to the employee rather than the guest customer.

### 2.2. Required Code Patch in `api/orders/create.ts`
Modify the authentication and authorization middleware block in `api/orders/create.ts` as follows:

```typescript
// 1. Resolve staff authorization claims or employee document
const isStaffUser = Boolean(
  authUser.role && ['owner', 'admin', 'manager', 'cashier', 'waiter', 'chef', 'kitchen'].includes(authUser.role.toLowerCase())
);

const isWalkInOrder = req.body.orderSource === 'walk_in' || req.body.orderSource === 'kds_walk_in';

if (!isStaffUser && customerId && customerId !== authUser.uid) {
  return res.status(403).json({
    error: 'Forbidden: Authenticated customer UID does not match requested customerId.',
  });
}

// 2. If staff creating walk-in order, populate staff attribution
let resolvedCustomerId = customerId;
let resolvedCustomerName = req.body.customerName?.trim() || 'Walk-in Guest';
let resolvedCustomerPhone = req.body.customerPhone?.trim() || '';

if (isStaffUser && isWalkInOrder) {
  resolvedCustomerId = customerId || `WALKIN-${Date.now()}`;
}
```

### 2.3. Request & Response Payload Contract

#### Request Payload (`POST /api/orders/create`)
```json
{
  "tenantId": "rest_omega_77",
  "branchId": "main",
  "tableNumber": "T-04",
  "tableId": "TBL-T-04",
  "orderSource": "kds_walk_in",
  "customerName": "Ramesh Kumar",
  "customerPhone": "+919876543210",
  "specialInstructions": "Less spicy, no nuts",
  "items": [
    {
      "itemId": "item_paneer_tikka_01",
      "count": 2,
      "notes": "Extra crispy",
      "selectedVariant": { "id": "full", "name": "Full Plate" }
    },
    {
      "itemId": "item_garlic_naan_02",
      "count": 4,
      "notes": "Butter on top"
    }
  ],
  "staffAttribution": {
    "staffId": "emp_chef_suresh",
    "staffName": "Suresh Raina",
    "staffRole": "head_chef"
  }
}
```

#### Response Payload (`201 Created`)
```json
{
  "success": true,
  "orderId": "ORD-20261118-0042",
  "orderSequence": 1,
  "status": "ACCEPTED",
  "totalAmount": 780.00,
  "taxAmount": 39.00,
  "netAmount": 819.00,
  "kotTickets": [
    {
      "ticketId": "KOT-ORD-20261118-0042-R1",
      "ticketNumber": "KOT #145",
      "numericTicketNumber": 145,
      "station": "Tandoor",
      "printStatus": "unprinted",
      "itemsCount": 2
    }
  ],
  "createdAt": "2026-11-18T00:45:00.000Z"
}
```

---

## 3. FIX 2: ATOMIC ITEM STATUS UPDATE ENDPOINT

To support web and native Android clients that update item statuses via secure REST API without client-side race conditions:

### 3.1. Endpoint Specification
- **Route:** `PATCH /api/orders/[id]/items/[itemId]/status`
- **Authentication:** Bearer token with staff role (`owner`, `admin`, `manager`, `chef`, `waiter`, `cashier`)
- **Execution:** Runs a Firestore transaction ensuring optimistic locking.

### 3.2. Implementation Code (`api/orders/[id]/items/[itemId]/status.ts`)
```typescript
import { NextApiRequest, NextApiResponse } from 'next';
import { getAdminDb, verifyAuthToken } from '../../../../lib/firebaseAdmin';
import { FieldValue } from 'firebase-admin/firestore';

export default async function handler(req: NextApiRequest, res: NextApiResponse) {
  if (req.method !== 'PATCH') {
    return res.status(405).json({ error: 'Method Not Allowed' });
  }

  const { id: orderId, itemId: itemIdentifier } = req.query;
  const { tenantId, status: newStatus, chefId, chefName } = req.body;

  if (!orderId || !itemIdentifier || !tenantId || !newStatus) {
    return res.status(400).json({ error: 'Missing required parameters.' });
  }

  try {
    const authUser = await verifyAuthToken(req);
    if (!authUser || !authUser.tenantId || authUser.tenantId !== tenantId) {
      return res.status(403).json({ error: 'Unauthorized tenant access.' });
    }

    const db = getAdminDb();
    const orderRef = db.collection('restaurants').doc(tenantId).collection('orders').doc(String(orderId));

    const result = await db.runTransaction(async (transaction) => {
      const orderSnap = await transaction.get(orderRef);
      if (!orderSnap.exists) {
        throw new Error('ORDER_NOT_FOUND');
      }

      const orderData = orderSnap.data()!;
      const items = orderData.items || [];
      let itemFound = false;

      const updatedItems = items.map((item: any, idx: number) => {
        const matches = (
          item.uid === itemIdentifier ||
          item.orderItemId === itemIdentifier ||
          item.itemId === itemIdentifier ||
          String(idx) === itemIdentifier
        );

        if (matches) {
          itemFound = true;
          const updatedItem = {
            ...item,
            status: newStatus,
            prepStatus: newStatus,
            updatedAt: new Date().toISOString()
          };
          if (newStatus === 'READY') {
            updatedItem.readyAt = new Date().toISOString();
          } else if (newStatus === 'PREPARING') {
            updatedItem.preparationStartedAt = new Date().toISOString();
          }
          return updatedItem;
        }
        return item;
      });

      if (!itemFound) {
        throw new Error('ITEM_NOT_FOUND');
      }

      // Calculate derived order status dynamically
      const activeItems = updatedItems.filter((i: any) => i.status !== 'CANCELLED');
      const allReady = activeItems.every((i: any) => i.status === 'READY' || i.status === 'SERVED');
      const anyCooking = activeItems.some((i: any) => i.status === 'PREPARING');
      
      let derivedStatus = orderData.status;
      if (allReady) {
        derivedStatus = 'READY';
      } else if (anyCooking && derivedStatus === 'ACCEPTED') {
        derivedStatus = 'PREPARING';
      }

      const updatePayload: Record<string, any> = {
        items: updatedItems,
        status: derivedStatus,
        updatedAt: new Date().toISOString()
      };

      if (chefId && chefName) {
        updatePayload.assignedChefId = chefId;
        updatePayload.assignedChefName = chefName;
      }

      transaction.update(orderRef, updatePayload);

      return {
        orderId,
        itemIdentifier,
        newStatus,
        derivedOrderStatus: derivedStatus
      };
    });

    return res.status(200).json({ success: true, ...result });
  } catch (error: any) {
    if (error.message === 'ORDER_NOT_FOUND') return res.status(404).json({ error: 'Order not found.' });
    if (error.message === 'ITEM_NOT_FOUND') return res.status(404).json({ error: 'Item not found in order.' });
    return res.status(500).json({ error: error.message || 'Internal Server Error' });
  }
}
```

---

## 4. FIX 3: IDEMPOTENT BATCH INVENTORY DEDUCTION

### 4.1. Defect & Solution Design
To prevent duplicate stock deductions when marking batch dishes (e.g. *Dal Makhani*, *Biryani*) ready:
1. Maintain an array `deductedItemIds` on the order document: `deductedItemIds: string[]`.
2. When an item status transition to `READY` is requested, verify if `itemIdentifier` is already present in `deductedItemIds`.
3. If not present:
   - Decrement `availableServings` on the menu item document using `FieldValue.increment(-portion)`.
   - Add `itemIdentifier` to `deductedItemIds` using `FieldValue.arrayUnion(itemIdentifier)`.
   - Commit both operations in the same Firestore transaction.

```typescript
// Transactional batch deduction snippet
if (newStatus === 'READY' && targetItem.preparationMethod === 'batch') {
  const deductedIds = orderData.deductedItemIds || [];
  if (!deductedIds.includes(itemIdentifier)) {
    const menuItemRef = db.collection('restaurants').doc(tenantId).collection('menu').doc('default').collection('items').doc(targetItem.itemId);
    transaction.update(menuItemRef, {
      availableServings: FieldValue.increment(-targetItem.count)
    });
    updatePayload.deductedItemIds = FieldValue.arrayUnion(itemIdentifier);
  }
}
```

---

## 5. FIX 4: CANONICAL KOT GENERATION ENHANCEMENTS IN `/api/orders/create`

### 5.1. Sequential Numbering & PrintBridge Format
Currently, `api/orders/create.ts:710-729` generates:
```typescript
const kotDoc = {
  id: `KOT-${targetOrderId}`,
  orderId: targetOrderId,
  round: 1,
  status: 'NEW',
  items: orderItems,
  createdAt: nowIso
};
```
This is missing required fields expected by `KotFirestoreListener.kt`:
- `numericTicketNumber`: Integer needed for sorting and sequential kitchen shouting.
- `ticketNumber`: String e.g. `"KOT #105"`.
- `printStatus`: Explicitly set to `"unprinted"` so PrintBridge immediately enqueues it.
- `printCount`: Initialized to `0`.
- `station`: Inferred station name (e.g. "Tandoor", "Chinese", "Main Kitchen").

### 5.2. Corrected KOT Generation Block
```typescript
// Fetch last ticket number atomically via transaction counter or query
const counterRef = db.collection('restaurants').doc(tenantId).collection('counters').doc('kitchenTickets');
const counterSnap = await transaction.get(counterRef);
const currentNum = counterSnap.exists ? (counterSnap.data()?.lastNumber || 100) : 100;
const nextTicketNum = currentNum + 1;

transaction.set(counterRef, { lastNumber: nextTicketNum }, { merge: true });

const ticketId = `KOT-${targetOrderId}-R1`;
const ticketRef = db.collection('restaurants').doc(tenantId).collection('kitchenTickets').doc(ticketId);

const kotTicketPayload = {
  id: ticketId,
  ticketNumber: `KOT #${nextTicketNum}`,
  numericTicketNumber: nextTicketNum,
  tenantId,
  branchId,
  orderId: targetOrderId,
  tableNumber: cleanTableNumber,
  tableName: `Table ${cleanTableNumber}`,
  round: 1,
  isSupplementary: false,
  items: kotItemsWithStations,
  specialInstructions: specialInstructions || '',
  station: primaryStation,
  status: 'NEW',
  source: isWalkInOrder ? 'kds_walk_in' : (orderSource || 'customer_qr'),
  customerName: resolvedCustomerName,
  waiterId: staffAttribution?.staffId || '',
  waiterName: staffAttribution?.staffName || '',
  createdAt: nowIso,
  updatedAt: nowIso,
  printStatus: 'unprinted',
  printCount: 0
};

transaction.set(ticketRef, kotTicketPayload);
```

---

## 6. BACKWARD COMPATIBILITY & ROLLOUT SAFETY

1. **Non-Breaking for Web KDS:** Web clients can continue reading from `/orders` and `/kitchenTickets` without any changes.
2. **Non-Breaking for PrintBridge:** PrintBridge continues listening to `restaurants/{tenantId}/kitchenTickets` and automatically picks up all newly created KOTs.
3. **P0-B Rule Alignment:** Once Firestore rules are locked down in P0-B, all order creations go through `/api/orders/create` with staff tokens, guaranteeing zero unauthorized data manipulation.
