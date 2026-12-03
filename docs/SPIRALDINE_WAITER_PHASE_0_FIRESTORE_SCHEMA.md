# SPIRALDINE WAITER — PHASE 0: FIRESTORE DATA SCHEMA & ACCESS PATTERNS
## Exhaustive Document Schema, Indexing Blueprint & Concurrency Specifications

- **Project:** SpiralDine Multi-Tenant Restaurant SaaS Platform
- **Component:** Native Android Waiter Module (`:waiter`)
- **Database:** Cloud Firestore (`asia-south1`)
- **Audit Date:** November 2026
- **Status:** Phase 0 Discovery Complete — Implementation Gate Closed

---

## 1. Executive Summary

This document specifies the exact Cloud Firestore data schema, subcollection structures, document fields, indexing strategies, and optimistic concurrency locks required for the native Android Waiter application.

To eliminate the severe network bloat discovered in the legacy web dashboard (which subscribes to complete historical order collections without date or status filters), this schema establishes strict **bounded query patterns** designed for mobile battery efficiency, low latency, and sub-100ms local Room cache synchronization.

---

## 2. Firestore Document Schemas

### 2.1 Table Document Schema
- **Path:** `/restaurants/{tenantId}/tables/{tableId}`
- **Document Key (`tableId`):** Resilient alphanumeric string (e.g. `1`, `TBL-1`, `T4`, `A12`).

```typescript
interface ITableDocument {
  id: string;                               // Unique document ID (e.g., "TBL-4")
  tenantId: string;                         // Tenant restaurant ID
  branchId?: string;                        // Branch location ID (defaults to "main")
  number: string | number;                  // Numerical table identifier (e.g., "4")
  tableNumber?: string;                     // Alias for number
  tableName?: string;                       // Human-friendly label (e.g., "Patio Booth 4")
  name?: string;                            // Alternate display name
  seatingCapacity: number;                  // Maximum guest capacity (e.g., 4)
  capacity?: number;                        // Alias for seatingCapacity
  section?: string;                         // Floor/Zone section (e.g., "Ground Floor", "Patio", "VIP")
  floor?: string;                           // Floor level (e.g., "L1", "Terrace")
  
  // Status & Lifecycle
  status: 'Available' | 'Occupied' | 'Cleaning' | 'Reserved' | 'Disabled';
  subStatus?: 'browsing' | 'seated' | 'ordering' | 'dining' | 'bill_requested' | 'cleaning';
  isActive: boolean;                        // Operational flag (false if permanently removed)
  isArchived?: boolean;                     // Soft deletion flag
  
  // Waiter & Active Session Attribution
  assignedWaiterId?: string;                // Staff UID of primary assigned waiter
  assignedWaiterName?: string;              // Display name of assigned server
  activeOrderId?: string;                   // Current in-progress order ID
  currentOrderId?: string;                  // Alias for activeOrderId
  sessionId?: string;                       // Dining session token (e.g., "SES-TBL-4-1718000000")
  guestsCount?: number;                     // Number of guests currently seated
  customerName?: string;                    // Primary customer contact name
  customerPhone?: string;                   // Primary customer phone number
  
  // Timestamps
  seatedAt?: string;                        // ISO-8601 when guests were seated
  occupiedAt?: string;                      // ISO-8601 when table entered occupied state
  lastActiveAt?: string;                    // ISO-8601 last user/waiter action
  billRequestedAt?: string;                 // ISO-8601 bill request timestamp
  billPaidAt?: string;                      // ISO-8601 payment completion timestamp
  cleaningStartedAt?: string;               // ISO-8601 cleaning initiation
  cleaningCompletedAt?: string;             // ISO-8601 cleaning finished
  
  // Metadata & Digital Assets
  qrCodeUrl?: string;                       // Dine-in QR link pointing to https://dine.spiralworld.in/...
  tableNotes?: string;                      // Server/hostess notes (e.g., "Anniversary dinner")
}
```

---

### 2.2 Order Document Schema
- **Path:** `/restaurants/{tenantId}/orders/{orderId}`
- **Document Key (`orderId`):** UUID or prefixed order ID (e.g. `ORD-98234-A7`, `7b8e...`).

```typescript
interface IOrderDocument {
  id: string;                               // Firestore document ID
  orderId: string;                          // Canonical order identifier
  tenantId: string;                         // Multi-tenant isolation key
  branchId: string;                         // Restaurant branch ID
  tableId: string;                          // Target table document ID
  tableNumber: string;                      // Display table number
  tableName?: string;                       // Display table name
  sessionId?: string;                       // Dining session correlation ID
  
  // Order Classification
  orderType: 'dine-in' | 'takeaway' | 'delivery' | 'room-service';
  orderSource?: 'waiter-app' | 'customer-qr' | 'pos-counter' | 'kiosk';
  isAdditionalOrder?: boolean;              // True if added to an existing table tab
  primaryOrderId?: string;                  // Pointer to the first order of the dining session
  orderSequence?: number;                   // 1 for initial order, 2 for round two, etc.
  
  // Items Array
  items: Array<{
    orderItemId: string;                    // Unique UUID per line item
    itemId: string;                         // Catalog product ID
    name: string;                           // Dish title
    pricePerUnit: number;                   // Re-calculated unit price in minor units or INR
    count: number;                          // Ordered quantity
    notes?: string;                         // Kitchen customization (e.g., "Less spicy")
    specialInstructions?: string;           // Allergy alerts (e.g., "Nut allergy")
    station: string;                        // Kitchen station ("Grill", "Main", "Bar")
    status: 'NOT_STARTED' | 'PREPARING' | 'READY' | 'SERVED' | 'ON_HOLD' | 'CANCELLED';
    prepStatus: 'NOT_STARTED' | 'PREPARING' | 'READY' | 'SERVED' | 'ON_HOLD' | 'CANCELLED';
    preparationStartedAt?: string;          // Timestamp when kitchen began cooking
    readyAt?: string;                       // Timestamp when chef marked ready
    servedAt?: string;                      // Timestamp when waiter marked served
    servedBy?: string;                      // Waiter UID
    servedByName?: string;                  // Waiter display name
    isVeg: boolean;                         // Dietary flag
    category: string;                       // Menu category
  }>;
  
  // Financial Breakdown
  subtotal: number;                         // Sum of (count * pricePerUnit)
  discount: number;                         // Applied discount amount
  discountType?: 'percentage' | 'fixed';
  discountPercent?: number;
  tax: number;                              // Computed tax (GST/VAT)
  taxPercent?: number;                      // Tax rate applied (e.g., 5.0)
  serviceCharge: number;                    // Restaurant service charge
  serviceChargePercent?: number;            // Service charge rate (e.g., 5.0)
  tip?: number;                             // Gratuity
  roundOff: number;                         // Currency rounding adjustment
  total: number;                            // Final payable total
  currency: string;                         // "INR", "USD", "AED"
  
  // Status & Concurrency
  status: 'NEW' | 'PLACED' | 'ACCEPTED' | 'PREPARING' | 'PARTIALLY_READY' | 'READY' | 'SERVED' | 'DINING_COMPLETED' | 'COMPLETED' | 'CANCELLED';
  paymentStatus: 'pending' | 'paid' | 'refunded';
  orderVersion: number;                     // Optimistic concurrency counter (increments on every update)
  latestKotId?: string;                     // ID of the latest kitchen ticket generated
  
  // Staff Attribution
  createdByStaffId?: string;                // UID of creating staff member
  createdByStaffRole?: string;              // "waiter", "cashier", "manager"
  waiterId?: string;                        // UID of currently assigned server
  waiterName?: string;                      // Display name of server
  
  // Audit Timestamps
  createdAt: string;                        // ISO-8601 creation
  updatedAt: string;                        // ISO-8601 last mutation
  servedAt?: string;                        // ISO-8601 when all items reached SERVED
  paidAt?: string;                          // ISO-8601 when payment confirmed
}
```

---

### 2.3 Kitchen Ticket Document Schema
- **Path:** `/restaurants/{tenantId}/kitchenTickets/{kotId}`
- **Document Key (`kotId`):** Formatted string `KOT-{orderId}-R{sequence}`.

```typescript
interface IKitchenTicketDocument {
  id: string;                               // Canonical ticket ID (e.g., "KOT-ORD-101-R1")
  kotId: string;                            // Canonical ticket ID
  ticketId: string;                         // Alias
  orderId: string;                          // Parent order ID
  tenantId: string;                         // Restaurant tenant ID
  branchId: string;                         // Branch location ID
  tableNumber: string;                      // Target table
  tableName?: string;
  station: string;                          // "all" or specific station ("Grill")
  orderSequence: number;                    // 1, 2, 3...
  isAdditionalOrder: boolean;               // Add-on flag
  status: 'PENDING' | 'IN_PROGRESS' | 'READY' | 'SERVED' | 'CANCELLED';
  items: Array<{
    orderItemId: string;
    itemId: string;
    name: string;
    count: number;
    notes?: string;
    station: string;
    status: 'NOT_STARTED' | 'PREPARING' | 'READY' | 'SERVED' | 'CANCELLED';
  }>;
  createdAt: string;
  updatedAt: string;
}
```

---

### 2.4 Waiter Service Request Document Schema
- **Path:** `/restaurants/{tenantId}/waiterRequests/{requestId}`
- **Document Key (`requestId`):** Auto-generated Firestore ID or `REQ-{timestamp}`.

```typescript
interface IWaiterRequestDocument {
  id: string;                               // Unique request ID
  tenantId: string;                         // Restaurant tenant ID
  branchId?: string;                        // Branch ID
  tableId?: string;                         // Table ID
  tableNumber: string;                      // Table display number (e.g., "4")
  type: 'Call Waiter' | 'Water' | 'Bill' | 'Clean Table' | 'Cutlery' | 'Custom';
  requestType?: string;                     // Alias for type
  status: 'pending' | 'in_progress' | 'resolved' | 'cancelled';
  priority?: 'normal' | 'high' | 'urgent';  // SLA urgency
  assignedWaiterId?: string;                // UID of waiter handling task
  assignedWaiterName?: string;              // Server name
  createdAt: string;                        // Request trigger timestamp
  resolvedAt?: string;                      // Resolution timestamp
  resolvedBy?: string;                      // UID of server who completed task
  notes?: string;                           // Resolution details or diner comment
}
```

---

### 2.5 Canonical Bill Document Schema
- **Path:** `/restaurants/{tenantId}/bills/{billId}`
- **Document Key (`billId`):** `BILL-{orderId}`.

```typescript
interface IBillDocument {
  id: string;                               // "BILL-ORD-101"
  billId: string;                           // "BILL-ORD-101"
  orderId: string;                          // Master order ID
  tenantId: string;                         // Tenant ID
  branchId: string;                         // Branch location
  tableId: string;                          // "TBL-4"
  tableNumber: string;                      // "4"
  invoiceNumber: string;                    // Formatted invoice (e.g. "INV-2026-00452")
  customerName: string;                     // Diner name
  customerPhone?: string;                   // Diner mobile
  items: Array<any>;                        // Consolidated billable items
  subtotal: number;
  discount: number;
  tax: number;
  serviceCharge: number;
  tip: number;
  roundOff: number;
  total: number;
  currency: string;
  orderStatus: string;
  paymentStatus: 'pending' | 'paid' | 'refunded';
  paymentMethods: {
    cash: number;
    upi: number;
    card: number;
    wallet: number;
  };
  paymentMethod?: 'cash' | 'upi' | 'card' | 'mixed';
  transactionRef?: string;                  // EDC auth code, UPI reference, or Cash counter ref
  processedBy: string;                      // Staff UID
  processedByName: string;                  // Staff display name
  processedByRole: string;                  // "waiter", "cashier", "manager"
  createdAt: string;
  paidAt?: string;
}
```

---

## 3. Firestore Query Indexing Specifications

To ensure instant queries without runtime index errors, the following composite indexes must be maintained in `firestore.indexes.json`:

```json
{
  "indexes": [
    {
      "collectionGroup": "orders",
      "queryScope": "COLLECTION",
      "fields": [
        { "fieldPath": "tenantId", "order": "ASCENDING" },
        { "fieldPath": "status", "order": "ASCENDING" },
        { "fieldPath": "createdAt", "order": "DESCENDING" }
      ]
    },
    {
      "collectionGroup": "orders",
      "queryScope": "COLLECTION",
      "fields": [
        { "fieldPath": "tenantId", "order": "ASCENDING" },
        { "fieldPath": "tableNumber", "order": "ASCENDING" },
        { "fieldPath": "status", "order": "ASCENDING" }
      ]
    },
    {
      "collectionGroup": "tables",
      "queryScope": "COLLECTION",
      "fields": [
        { "fieldPath": "tenantId", "order": "ASCENDING" },
        { "fieldPath": "isActive", "order": "ASCENDING" },
        { "fieldPath": "section", "order": "ASCENDING" }
      ]
    },
    {
      "collectionGroup": "waiterRequests",
      "queryScope": "COLLECTION",
      "fields": [
        { "fieldPath": "tenantId", "order": "ASCENDING" },
        { "fieldPath": "status", "order": "ASCENDING" },
        { "fieldPath": "createdAt", "order": "DESCENDING" }
      ]
    }
  ]
}
```

---

## 4. Mobile Network Optimization & Bounded Subscriptions

| Collection | Legacy Web Pattern (Defective) | Native Android Pattern (Optimized) | Read Reduction |
| :--- | :--- | :--- | :--- |
| `orders` | `collection(db, 'restaurants', tenantId, 'orders')` (All documents across time) | `query(col, where("status", "in", ["NEW", "PREPARING", "READY", "SERVED"]), limit(60))` | **> 98% reduction** in document reads and memory |
| `waiterRequests` | `query(col, limit(80))` | `query(col, where("status", "in", ["pending", "in_progress"]), limit(40))` | **> 85% reduction** |
| `tables` | Full collection listener (OK for table counts < 100) | Full collection listener + local Room diffing | Identical reads, zero UI re-render jitter |
| `menu` | Subscribes to real-time `items` collection | Single fetch on login + ETag/Hash check or daily refresh | **> 90% reduction** in continuous background traffic |

---

## 5. Optimistic Concurrency & Conflict Resolution

When multiple floor waiters interact with the same table or order:
1. **Order Document Versioning (`orderVersion`):**
   - Each order document contains an integer `orderVersion`.
   - Any modification via backend API performs a transaction that verifies `orderVersion` before mutating.
   - If two waiters submit modifications simultaneously, the second transaction retries or gracefully notifies the waiter with fresh data.
2. **Item Status Precondition (`ifMatchStatus`):**
   - When marking an item `SERVED`, the client submits `ifMatchStatus: "READY"`.
   - If another waiter already marked it `SERVED`, the backend recognizes the no-op and returns success without throwing an error.
3. **Table Claiming Race Condition:**
   - Table assignment in Android is executed via Firestore `runTransaction`.
   - If Waiter A claims Table 4 while Waiter B is also claiming Table 4, the transaction ensures only the first write persists, alerting Waiter B immediately: *"Table 4 was just claimed by Waiter A"*.
