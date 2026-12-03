# SPIRALDINE WAITER — PHASE 0.7
# CANONICAL STATUS & LIFECYCLE RECONCILIATION CONTRACT

**Project:** SpiralDine Multi-Tenant Restaurant SaaS Platform  
**Component:** Native Android Waiter Module (`:waiter`)  
**Package:** `com.spiraldine.waiter`  
**Reference Document:** `docs/SPIRALDINE_WAITER_PHASE_0_7_CANONICAL_STATUS_CONTRACT.md`  
**Audit Date:** 2026-11-19  
**Status:** COMPLETE & AUTHORITATIVE

---

## 1. EXECUTIVE SUMMARY

A cross-module status reconciliation audit was conducted across:
- Backend: [api/_lib/orderStatusGraph.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/orderStatusGraph.ts), [api/orders/create.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/orders/create.ts)
- Android Kitchen: [KitchenOrderStatusDeriver.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/kitchen/src/main/java/com/spiraldine/kitchen/data/util/KitchenOrderStatusDeriver.kt)
- Web Frontend: `orderService.ts`, `tableService.ts`, `diningSessionService.ts`

### Core Finding:
There has historically been friction between **Persisted Parent Order Status**, **Derived Kitchen Order Status**, and **Table / Dining Session Status**. In particular:
- `KitchenOrderStatusDeriver.kt` falls back to `"NEW"` if no active items match (`else -> "NEW"`).
- `orderStatusGraph.ts` normalizes unknown item statuses to `'NOT_STARTED'`.
- Silent normalization destroys state awareness, hides unsupported values, and risks corrupted order transitions.

---

## 2. CANONICAL STATUS ENUMERATION & AUDIT

### 2.1 Parent Order Statuses

| Status | Persisted in Firestore? | Derived by Engine? | Legacy Alias? | Meaning & Operational Scope |
| :--- | :--- | :--- | :--- | :--- |
| **`NEW`** | ✅ Persisted (`api/orders/create.ts#L754`) | ✅ Derived | No | Initial order creation state before kitchen acknowledgment. |
| **`PLACED`** | ✅ Persisted (Legacy) | ❌ No | Yes (`-> NEW`) | Historical customer QR status; normalized to `NEW`. |
| **`ACCEPTED`** | ✅ Persisted | ❌ No | No | Kitchen has formally accepted the KOT ticket. |
| **`CHEF_ASSIGNED`** | ✅ Persisted | ❌ No | No | Specific line chef has taken ownership of the ticket. |
| **`PREPARING`** | ✅ Persisted | ✅ Derived | `COOKING` | Active preparation underway for at least one item. |
| **`PARTIALLY_READY`**| ✅ Persisted | ✅ Derived | `IN_PROGRESS`| Some items are ready/served while others are cooking. |
| **`READY`** | ✅ Persisted | ✅ Derived | `EXPEDITE` | All active items are plated at the pass ready for waiter pickup. |
| **`SERVED`** | ✅ Persisted | ✅ Derived | `DELIVERED` | All items delivered to the dining table. |
| **`DINING_COMPLETED`**| ✅ Persisted (Session/Table) | ❌ No | Operational | Diners have finished dining; table is awaiting bill generation. |
| **`COMPLETED`** | ✅ Persisted | ❌ No | `PAID` | Bill paid and order closed. Terminal state. |
| **`CANCELLED`** | ✅ Persisted | ✅ Derived | `VOIDED` | Order or ticket voided. Terminal state. |

### 2.2 Item Preparation Statuses

| Canonical Item Status | Allowed Transitions | Legacy Aliases Normalized | Terminal? |
| :--- | :--- | :--- | :--- |
| **`NOT_STARTED`** | `PREPARING`, `ON_HOLD`, `CANCELLED` | `PENDING` | No |
| **`PREPARING`** | `READY`, `ON_HOLD`, `CANCELLED` | `COOKING`, `IN_PROGRESS` | No |
| **`ON_HOLD`** | `NOT_STARTED`, `PREPARING`, `CANCELLED` | `PAUSED` | No |
| **`READY`** | `SERVED`, `PREPARING` (re-cook), `CANCELLED` | `PLATED` | No |
| **`SERVED`** | None (Terminal) | `DELIVERED`, `COMPLETED` | **YES** |
| **`CANCELLED`** | None (Terminal) | `VOIDED` | **YES** |

---

## 3. NORMALIZATION ARCHITECTURE: PRESERVATION OVER SILENT COERCION

### Strict Engineering Rule:
**Under no circumstances should the Android Waiter App coerce an unknown or unsupported status into `NEW`, `Available`, or `NOT_STARTED`.**

Silent normalization creates dangerous operational scenarios:
- If a table is in an unknown state `RESERVED_VIP`, coercing it to `Available` causes a waiter to seat a walk-in guest at a reserved table.
- If an order is in custom state `DISPATCHED`, coercing it to `NEW` allows a waiter to cancel or re-submit an already cooked order.

### Native Android Sealed Class Architecture:

```kotlin
sealed class CanonicalOrderStatus(val raw: String) {
    object New : CanonicalOrderStatus("NEW")
    object Placed : CanonicalOrderStatus("PLACED")
    object Accepted : CanonicalOrderStatus("ACCEPTED")
    object ChefAssigned : CanonicalOrderStatus("CHEF_ASSIGNED")
    object Preparing : CanonicalOrderStatus("PREPARING")
    object PartiallyReady : CanonicalOrderStatus("PARTIALLY_READY")
    object Ready : CanonicalOrderStatus("READY")
    object Served : CanonicalOrderStatus("SERVED")
    object DiningCompleted : CanonicalOrderStatus("DINING_COMPLETED")
    object Completed : CanonicalOrderStatus("COMPLETED")
    object Cancelled : CanonicalOrderStatus("CANCELLED")
    
    // Explicit Preservation of Unrecognized Statuses
    data class Unknown(val rawValue: String) : CanonicalOrderStatus(rawValue)

    companion object {
        fun fromString(value: String?): CanonicalOrderStatus {
            if (value.isNullOrBlank()) return Unknown("EMPTY")
            val clean = value.trim().uppercase()
            return when (clean) {
                "NEW" -> New
                "PLACED" -> Placed
                "ACCEPTED" -> Accepted
                "CHEF_ASSIGNED" -> ChefAssigned
                "PREPARING", "COOKING" -> Preparing
                "PARTIALLY_READY" -> PartiallyReady
                "READY" -> Ready
                "SERVED", "DELIVERED" -> Served
                "DINING_COMPLETED" -> DiningCompleted
                "COMPLETED", "PAID" -> Completed
                "CANCELLED", "VOIDED" -> Cancelled
                else -> Unknown(value.trim())
            }
        }
    }
}
```

### Safe UI Handling for Unknown States:
1. **Diagnostic Rendering:** If `status is CanonicalOrderStatus.Unknown`, the UI displays a distinctive amber warning badge:
   `⚠️ UNRECOGNIZED: [rawValue]`
2. **Action Disabling:** All destructive or forward state mutations (e.g., "Serve All", "Cancel Order", "Release Table") are disabled. A tooltip advises:
   *"This order has an unrecognized state from another terminal. Please refresh or verify at the POS."*
3. **Telemetry:** Log the unknown status to the diagnostic logger for backend investigation.

---

## 4. ANDROID KITCHEN VS. ANDROID WAITER MISMATCH RECONCILIATION

| Dimension | Android Kitchen (`:kitchen`) | Android Waiter (`:waiter`) | Reconciled Contract |
| :--- | :--- | :--- | :--- |
| **Primary Domain Focus** | Kitchen tickets & preparation workflow. | Floor management, table occupancy, orders, and serving. | Kitchen owns preparation; Waiter owns serving and dining lifecycle. |
| **Status Derivation** | Derives parent status strictly from item preparation states (`KitchenOrderStatusDeriver.kt`). | Observes parent `order.status` directly from Firestore document. | Waiter UI displays `order.status` as primary; displays derived prep breakdown as secondary indicator. |
| **Fallback on Empty Items**| Returns `"NEW"`. | Retains persisted `order.status` or `Unknown("EMPTY_ITEMS")`. | Never overwrite persisted order status with `"NEW"` on empty items. |
| **Served Item Reversal** | Terminal. Cannot transition back from `SERVED`. | Terminal. Waiter cannot un-serve food once recorded. | Both modules treat `SERVED` as an immutable terminal state. |
| **Re-cook / Remake** | Allowed from `READY -> PREPARING`. | Waiter cannot initiate re-cook directly in Phase 1 (must be requested via Kitchen). | Re-cook workflow deferred to post-MVP. |
