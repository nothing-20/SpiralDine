# SPIRALDINE WAITER — PHASE 0.5: CANONICAL STATUS & TRANSITION MODEL
## Authoritative Persisted Document States vs Derived UI Badges Across Waiter & Kitchen Apps

- **Project:** SpiralDine Multi-Tenant Restaurant SaaS Platform
- **Component:** Native Android Waiter Module (`:waiter`) & Kitchen Module (`:kitchen`)
- **Scope:** State machines, allowed transitions, persisted fields vs derived UI indicators
- **Audit Date:** November 2026
- **Status:** Phase 0.5 Architectural Verification Complete — Implementation Gate Closed

---

## 1. Executive Summary

A recurring source of defects in restaurant management software is the conflation of **persisted database states** with **transient, derived UI presentation badges**. 

For example, "Waiting Food" and "Food Ready" are **not** persisted database table statuses in Cloud Firestore; they are UI badges dynamically derived by inspecting whether an occupied table's active order has items in `PREPARING` or `READY` states.

This document formalizes the canonical, persisted status values and valid transitions across all six restaurant domain entities, ensuring 100% interoperability between the native Android Waiter app, the Android Kitchen Display System (`:kitchen`), the PrintBridge companion (`:app`), and serverless backend APIs.

---

## 2. Table Status Model

### 2.1 Persisted Table Statuses (`/restaurants/{tenantId}/tables/{tableId}`)
In `src/shared/domain/tables/types.ts#L1-L13` and `firestore.rules#L551`:

| Persisted Status | Sub-Status (`subStatus`) | Meaning |
| :--- | :--- | :--- |
| `Available` | `null` | Table is sanitized, vacant, and ready for immediate seating. |
| `Occupied` | `seated` | Party has been seated; awaiting order placement or browsing menu. |
| `Occupied` | `ordering` | Waiter or customer is currently assembling items. |
| `Occupied` | `dining` | Food has been served; guests are actively dining. |
| `Occupied` | `bill_requested` | Guest or server requested the bill; awaiting settlement. |
| `Cleaning` | `cleaning` | Bill is settled; table requires clearing and sanitization. |
| `Reserved` | `reserved` | Table is blocked for an upcoming reservation. |
| `Disabled` | `disabled` | Table physically removed or undergoing maintenance. |

*(Note: Older legacy database records occasionally contain lowercase `'empty'` or `'occupied'`. The Android repository must normalize these to canonical title-case upon ingestion).*

### 2.2 Derived Floor Plan UI Badges (Presentation Layer Only)
In `WaiterAssignedTablesPage.tsx#L500-L580` and Android `TableCard.kt`:

```
┌────────────────────┐   Derived Condition:
│   "Available"      │ ◄── table.status == "Available"
└────────────────────┘
┌────────────────────┐   Derived Condition:
│   "Ordering"       │ ◄── table.status == "Occupied" && order == null
└────────────────────┘
┌────────────────────┐   Derived Condition:
│   "Waiting Food"   │ ◄── table.status == "Occupied" && order.status in ["PLACED", "PREPARING"]
└────────────────────┘
┌────────────────────┐   Derived Condition:
│   "Food Ready"     │ ◄── table.status == "Occupied" && order.items.any { it.status == "READY" }
│   (Pulsing Alert)  │
└────────────────────┘
┌────────────────────┐   Derived Condition:
│   "Serving/Dining" │ ◄── table.status == "Occupied" && order.items.all { it.status == "SERVED" }
└────────────────────┘
┌────────────────────┐   Derived Condition:
│   "Billing"        │ ◄── table.status == "Occupied" && (table.subStatus == "bill_requested" || table.billRequestedAt != null)
└────────────────────┘
┌────────────────────┐   Derived Condition:
│   "Cleaning"       │ ◄── table.status == "Cleaning"
└────────────────────┘
```

---

## 3. Order Item & Parent Order Status Model

Aligned with `api/_lib/orderStatusGraph.ts#L6-L25` and `:kitchen` (`KitchenOrderStatusDeriver.kt`):

### 3.1 Order Item Preparation Statuses (`items[].status`)
- `NOT_STARTED`: Order received; not yet assigned or fired on kitchen station.
- `PREPARING`: Chef fired dish; currently cooking on station.
- `ON_HOLD`: Temporarily paused (e.g. diner asked for mains to be held until starters finish).
- `READY`: Chef finished cooking; dish is waiting on kitchen pickup pass.
- `SERVED`: Floor waiter delivered dish to diner's table (Terminal state).
- `CANCELLED`: Item cancelled before cooking (Terminal state).

### 3.2 Parent Order Statuses (`orders[].status`)
- `NEW` / `PLACED`: Order registered; KOT dispatched to kitchen.
- `ACCEPTED` / `CHEF_ASSIGNED`: Kitchen acknowledged order.
- `PREPARING`: At least one item is actively cooking.
- `PARTIALLY_READY`: At least one item is `READY`, while other items are still cooking.
- `READY`: All uncancelled items are `READY` on the pass.
- `SERVED`: All uncancelled items have been delivered to the table.
- `DINING_COMPLETED`: Bill generated; dining concluded.
- `COMPLETED`: Payment settled and table released.
- `CANCELLED`: All items cancelled or order aborted.

### 3.3 Status Transition Matrix

```mermaid
stateDiagram-v2
    [*] --> NOT_STARTED: /api/orders/create
    NOT_STARTED --> PREPARING: Kitchen Chef
    NOT_STARTED --> ON_HOLD: Waiter / Chef
    NOT_STARTED --> CANCELLED: Waiter / Manager
    PREPARING --> READY: Kitchen Chef
    PREPARING --> ON_HOLD: Chef
    PREPARING --> CANCELLED: Manager
    ON_HOLD --> PREPARING: Chef
    ON_HOLD --> NOT_STARTED: Chef
    READY --> SERVED: Floor Waiter
    READY --> PREPARING: Remake / Recook
    SERVED --> [*]: Terminal
    CANCELLED --> [*]: Terminal
```

---

## 4. Payment & Bill Status Model

In `src/shared/domain/billing/types.ts` and `api/payments/verify.ts`:

### 4.1 Payment Statuses (`orders[].paymentStatus` and `bills[].paymentStatus`)
- `pending`: Bill generated; awaiting customer payment.
- `paid`: Payment verified (Cash received, Card authorized, or Gateway signature verified).
- `refunded`: Payment reversed (Restricted to Manager/Owner; not in MVP).
- `failed`: Payment attempt failed (e.g. gateway decline).

### 4.2 Bill Document Statuses (`bills[].orderStatus`)
- `DINING_COMPLETED`: All items served; bill presented.
- `COMPLETED`: Bill settled; order archived.

---

## 5. Waiter Service Request Status Model

In `src/apps/owner/waiter/WaiterAlerts.tsx#L140-L190`:

- `pending`: Customer tapped "Call Waiter", "Water", or "Bill" via QR.
- `in_progress` / `Accepted`: Server claimed the task on handheld device.
- `resolved` / `completed`: Server fulfilled request and swiped to resolve.
- `cancelled`: Customer or manager cancelled request.

---

## 6. Parity Verification with Native Android Kitchen App

| Domain Entity | Status Value in Backend | Status Value in `:kitchen` | Status Value in `:waiter` (Target) | Parity Status |
| :--- | :--- | :--- | :--- | :--- |
| **Item State** | `NOT_STARTED` | `NOT_STARTED` | `NOT_STARTED` | **100% Match** |
| **Item State** | `PREPARING` | `PREPARING` | `PREPARING` | **100% Match** |
| **Item State** | `READY` | `READY` | `READY` | **100% Match** |
| **Item State** | `SERVED` | `SERVED` | `SERVED` | **100% Match** |
| **Item State** | `ON_HOLD` | `ON_HOLD` | `ON_HOLD` | **100% Match** |
| **Parent Order** | `PREPARING` | `PREPARING` | `PREPARING` | **100% Match** |
| **Parent Order** | `PARTIALLY_READY` | `PARTIALLY_READY` | `PARTIALLY_READY` | **100% Match** |
| **Parent Order** | `READY` | `READY` | `READY` | **100% Match** |
| **Parent Order** | `SERVED` | `SERVED` | `SERVED` | **100% Match** |
| **Parent Order** | `COMPLETED` | `COMPLETED` | `COMPLETED` | **100% Match** |
