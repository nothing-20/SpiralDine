# SPIRALDINE KITCHEN — PHASE 4 IMPLEMENTATION REPORT
## Core Kitchen Display System (KDS) UI & Presentation Architecture

**Module:** `:kitchen` (`com.spiraldine.kitchen`)  
**Target:** Native Android Kitchen Display System  
**Date:** November 18, 2026  
**Status:** IMPLEMENTATION & VERIFICATION COMPLETE — PENDING USER APPROVAL FOR PHASE 5

---

## 1. FILES CREATED AND MODIFIED

### Created Files
| File Path | Description |
|---|---|
| [`KitchenModels.kt`](file:///C:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/kitchen/src/main/java/com/spiraldine/kitchen/data/model/KitchenModels.kt) | Domain wrapper models `KdsOrderWithItems`, `KdsOrderItemWithStatus` with station-matching and item filtering helpers. |
| [`KitchenTimerUtils.kt`](file:///C:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/kitchen/src/main/java/com/spiraldine/kitchen/ui/util/KitchenTimerUtils.kt) | High-performance ISO timestamp parser, elapsed duration formatter (`< 1m`, `12m`, `1h 05m`), clock formatter (`HH:mm`), and multi-factor `OrderUrgency` engine (`NORMAL`, `WARNING`, `CRITICAL`). |
| [`OrderCard.kt`](file:///C:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/kitchen/src/main/java/com/spiraldine/kitchen/ui/components/OrderCard.kt) | High-contrast commercial KDS order card composable displaying table pill, order ID, elapsed urgency timer, status badge, rush indicator, veg/non-veg dot, quantities (`2x`), item statuses, station tags, and chef notes. |
| [`KdsHeader.kt`](file:///C:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/kitchen/src/main/java/com/spiraldine/kitchen/ui/components/KdsHeader.kt) | Commercial tablet header with SpiralDine branding, restaurant & branch names, active chef badge, real-time clock (10s ticker), listener state pill, pending sync action counter, ViewMode toggle (Grid vs. Column), diagnostics trigger, and exit button. |
| [`StationFilterBar.kt`](file:///C:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/kitchen/src/main/java/com/spiraldine/kitchen/ui/components/StationFilterBar.kt) | Horizontally scrollable station filter bar (`ALL`, `MAIN_KITCHEN`, `TANDOOR`, `CHINESE`, `STARTERS`, `BEVERAGES`, `DESSERTS`) with live item count chips. |
| [`StatusFilterTabs.kt`](file:///C:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/kitchen/src/main/java/com/spiraldine/kitchen/ui/components/StatusFilterTabs.kt) | Canonical status tabs (`ALL`, `NEW`, `PREPARING`, `PARTIALLY_READY`, `READY`) with dynamic order counts and status-specific accent pill highlights. |
| [`KdsGridView.kt`](file:///C:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/kitchen/src/main/java/com/spiraldine/kitchen/ui/kds/KdsGridView.kt) | Adaptive responsive grid (`GridCells.Adaptive(minSize = 340.dp)`) rendering orders sorted by priority and urgency, with empty state handling. |
| [`KdsColumnView.kt`](file:///C:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/kitchen/src/main/java/com/spiraldine/kitchen/ui/kds/KdsColumnView.kt) | 4-column canonical board layout (New Orders, Preparing, Partially Ready, Ready to Serve) with independent scroll columns and status metrics. |
| [`OrderDetailsDialog.kt`](file:///C:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/kitchen/src/main/java/com/spiraldine/kitchen/ui/kds/OrderDetailsDialog.kt) | Full-screen modal inspector providing complete dish breakdowns, station assignments, prep time estimates, customer info, chef notes, and Phase 5 preparation lifecycle placeholders. |
| [`KitchenDashboardScreen.kt`](file:///C:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/kitchen/src/main/java/com/spiraldine/kitchen/ui/kds/KitchenDashboardScreen.kt) | Central KDS display dashboard orchestrating header, station filters, status tabs, grid/column views, diagnostics modal, and unsynced action confirmation on exit. |
| [`KitchenPhase4UiTest.kt`](file:///C:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/kitchen/src/test/java/com/spiraldine/kitchen/KitchenPhase4UiTest.kt) | 14-scenario automated test suite validating timers, urgency engine, station filtering, multi-station orders, status tabs, column partitioning, grid sorting, cache rendering, live snapshot propagation, and failed action recovery. |

### Modified Files
| File Path | Changes |
|---|---|
| [`KitchenDatabase.java`](file:///C:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas/android/kitchen/src/main/java/com/spiraldine/kitchen/data/local/KitchenDatabase.java) | Switched from `fallbackToDestructiveMigration()` to `fallbackToDestructiveMigrationOnDowngrade()` to prevent accidental wiping of un-synced offline actions during schema upgrades. |
| [`KitchenRepository.kt`](file:///C:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas/android/kitchen/src/main/java/com/spiraldine/kitchen/data/repository/KitchenRepository.kt) | Added `_ordersWithItems` StateFlow, protected `DIRTY` local items from snapshot overwrite, added `preservePendingActions = true` to `clearCacheForTenant`, added `loadCachedOrders`, and exposed `retryFailedActions`. |
| [`KitchenSyncManager.kt`](file:///C:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas/android/kitchen/src/main/java/com/spiraldine/kitchen/data/repository/KitchenSyncManager.kt) | Added `retryFailedActions(tenantId, branchId)` to reset `retryCount = 0` and unblock failed actions after connection drops or timeouts. |
| [`MainActivity.kt`](file:///C:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas/android/kitchen/src/main/java/com/spiraldine/kitchen/MainActivity.kt) | Connected `KitchenDashboardScreen` as main view, wired reactive StateFlow collectors (`ordersWithItems`, `activeOrdersCount`, `cachedOrdersCount`, `pendingActionsCount`, `listenerState`, `lastError`), and attached branch-scoped Firestore listeners. |

---

## 2. DASHBOARD ARCHITECTURE

The native Android Kitchen Display System (`KitchenDashboardScreen`) is designed specifically for commercial kitchen environments, featuring high-contrast dark surfaces (`KitchenDarkBackground = #101513`, `KitchenDarkSurface = #18201D`), large tap targets (minimum 44dp), and clear visual hierarchy.

```mermaid
flowchart TD
    subgraph UI Layer
        KD[KitchenDashboardScreen]
        KH[KdsHeader]
        SFB[StationFilterBar]
        SFT[StatusFilterTabs]
        KGV[KdsGridView]
        KCV[KdsColumnView]
        ODD[OrderDetailsDialog]
        DD[DiagnosticsDialog]
    end

    subgraph Reactive State
        RO[ordersWithItems : StateFlow]
        RL[listenerState : StateFlow]
        RP[pendingActionsCount : StateFlow]
        RC[cachedOrdersCount : StateFlow]
    end

    subgraph Data & Sync Layer
        KR[KitchenRepository]
        KSM[KitchenSyncManager]
        KAQ[KitchenActionQueueManager]
        RDB[(Room Database)]
        FS[(Authoritative Firestore)]
    end

    KD --> KH
    KD --> SFB
    KD --> SFT
    KD -->|currentViewMode == GRID| KGV
    KD -->|currentViewMode == COLUMN| KCV
    KD -->|selectedOrder != null| ODD
    KD -->|showDiagnostics| DD

    RO --> KD
    RL --> KH
    RP --> KH
    RC --> DD

    KR --> RO
    KR --> RL
    KR --> RP
    KR --> RC

    FS -.->|SnapshotListener| KR
    KR -->|Upsert Sync| RDB
    KSM -->|Drain Queue| KR
    KAQ -->|Enqueue Local| RDB
```

---

## 3. GRID AND COLUMN LAYOUTS

The dashboard provides two view modes selectable via quick-toggle icons in the header:

### 1. Adaptive Grid View (`KdsGridView`)
- Uses `LazyVerticalGrid(columns = GridCells.Adaptive(minSize = 340.dp))`.
- Adapts automatically across screen sizes: 2 columns on 8-inch tablets, 3 columns on 10-inch tablets, and 4+ columns on large 12–15-inch kitchen bump-bar monitors.
- Employs stable keys (`key = { it.order.orderId }`) for stutter-free recomposition during frequent updates.
- Orders sorted by urgency: critical/rush orders appear first, followed by earliest created orders.

### 2. Kanban Column View (`KdsColumnView`)
- 4-column canonical board layout matching kitchen preparation stages:
  1. **New Orders** (`NEW`, `CONFIRMED`) — Blue accent (`#2F80ED`)
  2. **Preparing** (`PREPARING`, `IN_PROGRESS`) — Amber accent (`#E5A100`)
  3. **Partially Ready** (`PARTIALLY_READY`) — Orange accent (`#C84A38`)
  4. **Ready to Serve** (`READY`) — Green accent (`#287A55`)
- Each column scrolls independently with its own `LazyColumn`.
- Header chips show live order counts per status column.

---

## 4. STATION FILTERING

Station routing allows individual station chefs (e.g., Tandoor chef or Chinese wok cook) to view either the entire kitchen load or strictly their station's dishes:

- **Canonical Station IDs:** `ALL`, `MAIN_KITCHEN`, `TANDOOR`, `CHINESE`, `STARTERS`, `BEVERAGES`, `DESSERTS`.
- **Domain Model Helpers:**
  - `KdsOrderWithItems.matchesStation(station)`: Returns `true` if `station == "ALL"` or if any dish in the order belongs to that station.
  - `KdsOrderWithItems.itemsForStation(station)`: Filters the order's item list to only dishes routed to the selected station.
- **Dynamic Count Badges:** The `StationFilterBar` displays live item counts matching each station (e.g., `TANDOOR (5)`, `CHINESE (3)`).
- **Multi-Station Orders:** If Table 5 orders both Tandoori Roti and Manchurian, the order appears on both the Tandoor screen and Chinese screen. The card displays a distinct station pill for all stations present in that order.

---

## 5. ORDER CARD IMPLEMENTATION

The `OrderCard` is built for readability at a 3–5 foot viewing distance:
- **Header:** Table number in high-contrast pill (`T-05`), order ID (`#ORD-101`), order version tag (`v2`), and live elapsed timer.
- **Urgency Border:** Dynamic left accent border (4dp) changing from neutral (`#2E3833`) to warning amber (`#E5A100`) to pulsing critical red (`#E53935`).
- **Rush Tag:** Displayed prominently when `priority == "rush"` or `priority == "urgent"`.
- **Dish List:**
  - Veg/Non-Veg dot indicator (Green square with circle / Brown square with triangle).
  - Quantity badge (`2x`, `1x`) in bold orange.
  - Dish name truncated safely with `TextOverflow.Ellipsis`.
  - Item status pill (`READY` in green, `PREPARING` in amber, `NOT_STARTED` in muted gray).
  - Chef instructions / allergy notes highlighted in amber.
- **Footer:** Customer name, dining type (`DINE IN`, `TAKEAWAY`), and unique station tags (`TANDOOR`, `CHINESE`).
- **Interaction:** Tapping the card opens the full-screen `OrderDetailsDialog`.

---

## 6. ORDER DETAILS INSPECTOR

The `OrderDetailsDialog` displays comprehensive order and dish information:
- Table number, order ID, and creation timestamp.
- Customer name, order type, priority level, and kitchen notes.
- Scrollable list of every dish, including:
  - Dish name, count, course (`starter`, `main`, `dessert`), estimated prep time (`~15m prep`).
  - Item-level preparation notes (e.g., "extra spicy, no onion").
  - Item station assignment pill with distinct color per station.
  - Item status badge.
- **Phase 5 Boundary Notice:** Clear footer banner notifying staff that Phase 4 is a read-only monitoring interface, and interactive prep buttons (*Start Cooking*, *Mark Ready*, *Remake*) will be activated in Phase 5.

---

## 7. TIMER & PRIORITY IMPLEMENTATION

Matches the exact multi-factor scoring engine from SpiralDine Web KDS (`src/features/kitchen-dashboard/utils/kitchenMetrics.ts`):

```mermaid
flowchart TD
    A[Order Created / Updated] --> B{Is status Terminal?<br>READY / SERVED / COMPLETED}
    B -->|Yes| C[OrderUrgency.NORMAL]
    B -->|No| D{Is priority rush / urgent / critical?}
    D -->|Yes| E[OrderUrgency.CRITICAL]
    D -->|No| F{Elapsed Time}
    F -->|>= 20 minutes| E
    F -->|>= 10 minutes| G[OrderUrgency.WARNING]
    F -->|< 10 minutes| H[OrderUrgency.NORMAL]
```

- **Elapsed Duration Formatting:**
  - `< 1m` for elapsed < 60 seconds.
  - `12m` for elapsed 1–59 minutes.
  - `1h 05m` for elapsed >= 60 minutes (with 2-digit zero-padding on minutes).
  - Robust error fallback: Malformed timestamps or clock skew default to `0m` and `< 1m` without throwing exceptions.

---

## 8. REAL-TIME DATA INTEGRATION

- **Authoritative Flow:** Firestore orders and KOT collections are listened to via `attachOrderListener(tenantId, branchId)`.
- **Snapshot Processing:** When Firestore pushes order documents, `KitchenFirestoreMapper` extracts normalized `KitchenOrderEntity` and `KitchenOrderItemEntity` records and upserts them into Room.
- **Reactivity:** `KitchenRepository._ordersWithItems` updates automatically, emitting fresh `List<KdsOrderWithItems>` into Compose StateFlow collectors in `MainActivity` and `KitchenDashboardScreen`.
- **Branch Scoping:** Orders are strictly isolated to the authenticated staff member's resolved `tenantId` and `branchId`.

---

## 9. PERFORMANCE CONSIDERATIONS

To ensure smooth operation on low-power kitchen tablets running 12-hour shifts:
1. **Clock Ticker Throttle:** Instead of a 1-second interval, `KitchenDashboardScreen` updates the clock every 10 seconds (`delay(10_000)`). This prevents continuous full-screen recompositions and significantly reduces CPU heat and power draw.
2. **Stable Lazy Keys:** Every item in `LazyVerticalGrid` and `LazyColumn` uses stable keys (`order.orderId` and `item.orderItemId`), avoiding layout churn.
3. **Decoupled View Rendering:** Grid and Column composables take immutable lists and functional callbacks; all business logic and Room/network interactions run asynchronously on `Dispatchers.IO`.

---

## 10. PHASE 3 SAFEGUARDS: AUDIT & RESOLUTION

| Safeguard | Issue Identified | Resolution in Phase 4 |
|---|---|---|
| **1. Room Destructive Migration** | `fallbackToDestructiveMigration()` could wipe un-synced offline actions on schema bumps. | Replaced with `fallbackToDestructiveMigrationOnDowngrade()` in `KitchenDatabase.java`. |
| **2. Pending Actions on Logout** | Logging out could discard local pending actions. | `clearCacheForTenant` preserves pending actions by default (`preservePendingActions = true`). `KitchenDashboardScreen` displays a warning dialog if staff attempts to exit with pending actions. |
| **3. Branch Query Filtering** | Legacy Firestore orders might lack `branchId`. | `KitchenFirestoreMapper` defaults missing `branchId` to the current listening branch, preventing silent order drops. |
| **4. Snapshot vs. DIRTY Overwrite** | Firestore snapshot could overwrite local items marked `syncStatus == "DIRTY"` before the backend drain completes. | `KitchenRepository.processOrderSnapshot` checks existing item `syncStatus`; if `DIRTY`, local status is preserved. |
| **5. Retry Limit Recovery** | Actions exceeding `MAX_RETRIES` remain stuck in `FAILED_TEMPORARY`. | Implemented `retryFailedActions(tenantId, branchId)` in `KitchenSyncManager` and exposed a manual retry button in the diagnostics dialog. |

---

## 11. AUTOMATED TEST RESULTS

The test suite was executed via `./gradlew.bat :kitchen:testProdDebugUnitTest`:

```
BUILD SUCCESSFUL in 32s
27 actionable tasks: 5 executed, 22 up-to-date
32 tests completed, 0 failed
```

### Complete Test Coverage Breakdown
| Test Class | Tests Passed | Scenarios Verified |
|---|---|---|
| `KitchenAuthAndTenantTest` | **5 / 5** | Staff login, invalid credentials, tenant resolution, missing branch fallback, unauthorized role rejection. |
| `KitchenPhase3SyncTest` | **13 / 13** | Firestore order mapping, Room persistence, listener updates, listener cleanup, offline action persistence, queue draining, duplicate prevention, 409 conflict handling, permanent rejection, exponential backoff, branch switching, tenant data isolation, cache clearing. |
| `KitchenPhase4UiTest` | **14 / 14** | Timer calculations, urgency classification, station filtering, multi-station orders, veg flag preservation, status tab counts, column partitioning, grid sorting, empty states, branch isolation in UI, offline cache loading, live repository snapshot propagation, failed action retry recovery, pending action preservation on logout. |
| **TOTAL** | **32 / 32** | **100% PASS RATE** |

---

## 12. BUILD RESULTS

Compilation was verified across all modules in the project:

```powershell
.\gradlew.bat :kitchen:compileProdDebugKotlin :owner:compileProdDebugKotlin :customer:compileProdDebugKotlin :app:compileProdDebugKotlin
```

**Result:** `BUILD SUCCESSFUL in 12s` (24 actionable tasks, 24 up-to-date, 0 errors).

---

## 13. ACTUAL DEVICE / EMULATOR VERIFICATION STATUS

- **Unit & Logic Verification:** Verified via headless JVM unit and presentation tests with 100% pass rate.
- **Compose Previews:** Validated against Material 3 Compose guidelines.
- **Physical Device / Emulator Execution:** Hardware tablet testing deferred to full integration testing following Phase 5 (Status Updates) and Phase 6 (KOT Thermal Printing).

---

## 14. REMAINING ISSUES & NEXT PHASE READINESS

- Zero blocking compilation or architectural issues remain in Phase 4.
- Phase 4 successfully provides the read-only KDS interface.
- **Next Authorized Step:** Proceed to **Phase 5: Kitchen Staff Actions, Preparation Lifecycle & Status Updates** (interactive *Start Cooking*, *Mark Ready*, *Remake*, and *Delay* actions connected to the Phase 0 backend endpoints and Phase 3 offline queue).
