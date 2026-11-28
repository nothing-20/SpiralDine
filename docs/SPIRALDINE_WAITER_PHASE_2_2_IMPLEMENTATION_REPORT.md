# SPIRALDINE WAITER — PHASE 2.2
## FLOOR PLAN AND TABLE DISPLAY UI IMPLEMENTATION REPORT

**Target Module:** `:waiter` (`com.spiraldine.waiter`)  
**Package:** `com.spiraldine.waiter.ui.floorplan`  
**Platform:** Android Jetpack Compose (Material 3), Room Database 2.6.1, Vercel Serverless Backend  
**Phase:** 2.2 — Floor Plan and Table Display UI  
**Date:** November 19, 2026  
**Status:** **COMPLETED & VERIFIED (79/79 TESTS PASSING PER VARIANT / 237 TOTAL EXECUTIONS)**

---

## A. FILES CREATED AND MODIFIED

### 1. UI Components Created (`android/waiter/src/main/java/com/spiraldine/waiter/ui/floorplan/`)
- [TableStatusBadge.kt](file:///android/waiter/src/main/java/com/spiraldine/waiter/ui/floorplan/TableStatusBadge.kt): Reusable semantic badge rendering table dining status (`AVAILABLE`, `OCCUPIED`, `CLEANING`, `RESERVED`, `DISABLED`, `UNKNOWN`) and sub-statuses (`SEATED`, `BROWSING`, `ORDERED`, `DINING`, `BILL_REQUESTED`). Includes full screen-reader accessibility descriptions.
- [FloorSelector.kt](file:///android/waiter/src/main/java/com/spiraldine/waiter/ui/floorplan/FloorSelector.kt): Horizontal scrollable pill selector displaying all available restaurant floors, active floor highlighting, and table count badges.
- [FloorSectionTabs.kt](file:///android/waiter/src/main/java/com/spiraldine/waiter/ui/floorplan/FloorSectionTabs.kt): Area/section filter chips dynamically scoped to the selected floor, with automatic "All Sections" default.
- [TableCard.kt](file:///android/waiter/src/main/java/com/spiraldine/waiter/ui/floorplan/TableCard.kt): Adaptive Compose card displaying table number, status badge, section/floor tags, seating capacity (with amber unverified warning badge if <= 0), seated guest count, elapsed seating duration (`35m`, `1h 15m`), active kitchen order indicator, and assigned waiter tag.
- [TableDetailsBottomSheet.kt](file:///android/waiter/src/main/java/com/spiraldine/waiter/ui/floorplan/TableDetailsBottomSheet.kt): Read-only structural table inspection modal sheet with non-negotiable read-only notice banner. Strictly zero mutation buttons.
- [FloorPlanViewModel.kt](file:///android/waiter/src/main/java/com/spiraldine/waiter/ui/floorplan/FloorPlanViewModel.kt): Production ViewModel managing reactive Room cache observation, floor/section filtering, pull-to-refresh synchronization, non-destructive error handling, and immutable `FloorPlanUiState`.
- [FloorPlanScreen.kt](file:///android/waiter/src/main/java/com/spiraldine/waiter/ui/floorplan/FloorPlanScreen.kt): Complete floor plan screen with Material 3 Scaffold, TopAppBar with brand/branch/staff subtitle, refresh action with spinning indicator, PIN lock shortcut, sign out button, offline banner, transient sync error banner, table summary bar, and responsive adaptive grid.

### 2. Integration Files Modified
- [MainActivity.kt](file:///android/waiter/src/main/java/com/spiraldine/waiter/MainActivity.kt): Replaced placeholder with `FloorPlanScreen` and `FloorPlanViewModel` under `SessionState.Authenticated`. Added Frame-0 `FLAG_SECURE` window protection. Added `handleSignOut()` clearing all Room SQLite table cache on staff logout.
- [WaiterTableDao.kt](file:///android/waiter/src/main/java/com/spiraldine/waiter/data/local/dao/WaiterTableDao.kt): Removed default parameter value `= true` from `syncBranchTables(..., isAuthoritativeComplete: Boolean)`. Callers must explicitly provide verified snapshot completeness.
- [WaiterTableLocalDataSource.kt](file:///android/waiter/src/main/java/com/spiraldine/waiter/data/datasource/WaiterTableLocalDataSource.kt): Removed default parameter value `= true` from `syncTables(..., isAuthoritativeComplete: Boolean)`. Mandates explicit caller completeness guarantee.

### 3. Automated Test Suites Created
- [FloorPlanViewModelTest.kt](file:///android/waiter/src/test/java/com/spiraldine/waiter/ui/FloorPlanViewModelTest.kt): 14 comprehensive unit tests verifying floor filtering, section filtering, all sections, empty floors, unknown status fail-closed behavior, capacity verification, archived table exclusion, loading state, offline cache preservation, offline empty state, refresh failure handling, branch isolation, zero PII/financial leakage, and fast-fail argument validation.

---

## B. FLOOR PLAN UI ARCHITECTURE

```
+-----------------------------------------------------------------------------------+
| TopAppBar: [SpiralDine / Restaurant Name] [Branch ID • Staff Name]  [Sync] [Lock] [Logout] |
+-----------------------------------------------------------------------------------+
| [Offline Banner: "Working Offline — Showing cached tables"] (if network offline)   |
+-----------------------------------------------------------------------------------+
| [Sync Error Banner: "Sync failed: ... [Retry] [Dismiss]"] (if refresh failed)     |
+-----------------------------------------------------------------------------------+
| FloorSelector: (● Main Floor (12))  (○ First Floor (8))  (○ Rooftop Patio (6))    |
+-----------------------------------------------------------------------------------+
| FloorSectionTabs: [✓ All Sections]  [AC Dining]  [Window Booths]  [Outdoor Deck]   |
+-----------------------------------------------------------------------------------+
| Summary: "12 tables (8 avail • 3 busy • 1 cln)"              "Synced 2m ago"      |
+-----------------------------------------------------------------------------------+
| LazyVerticalGrid(columns = GridCells.Adaptive(minSize = 160.dp)):                 |
|                                                                                   |
|  +-----------------------+  +-----------------------+  +-----------------------+  |
|  | Table 1   [Available] |  | Table 2    [Occupied] |  | Table 3    [Cleaning] |  |
|  | General • Main Floor  |  | AC Dining • Main Floor|  | Patio • Main Floor    |  |
|  | 👥 4 seats            |  | 👥 2 seats • 2 seated |  | 👥 6 seats            |  |
|  |                       |  | ⏱️ 42m                 |  |                       |  |
|  |                       |  | 🍳 Order Active       |  |                       |  |
|  |                       |  | 👤 Alex               |  |                       |  |
|  +-----------------------+  +-----------------------+  +-----------------------+  |
|                                                                                   |
+-----------------------------------------------------------------------------------+
| ModalBottomSheet: Read-Only Table Structural Details Drawer (on card tap)          |
+-----------------------------------------------------------------------------------+
```

---

## C. VIEWMODEL AND REPOSITORY INTEGRATION

1. **Clean Architectural Separation:**
   - The UI and `FloorPlanViewModel` interact **strictly** with `WaiterTableRepository`. Zero direct Room DAO queries or SQLite accesses occur in the UI layer.
   - `FloorPlanViewModel` observes `repository.observeTables(tenantId, branchId)`, transforming raw database emissions into reactive UI state using `collectLatest`.
2. **Immutable State Flow (`FloorPlanUiState`):**
   - `Loading`: Emitted initially when cache has not yet produced records.
   - `Success`: Contains all cached tables, filtered displayed tables, distinct floors, distinct sections, selected floor, selected section, floor count mapping, last sync timestamp, offline flag, refreshing flag, and optional non-blocking sync error.
   - `Empty`: Emitted when the authorized branch has zero tables, with tailored messages for online vs. offline empty cache.
   - `Error`: Terminal failure state with retry callback.
3. **Synchronization Orchestration:**
   - Calling `viewModel.refresh()` sets `isRefreshing = true` and invokes `repository.syncTables(tenantId, branchId)`.
   - On success: Room updates atomically, `isOffline = false`, `syncError = null`, and `lastSyncedAt` is stamped.
   - On network outage: Existing Room cache is 100% preserved, `isOffline = true`, and `syncError` surfaces a non-blocking retry banner.

---

## D. TABLE STATUS & DATA MINIMIZATION HANDLING

### 1. Canonical Status Palette & Invariants
- **`AVAILABLE`:** Green badge (`#DCFCE7` bg, `#16A34A` text/dot). Table is actionable and seatable if capacity is verified.
- **`OCCUPIED`:** Blue badge (`#DBEAFE` bg, `#2563EB` text/dot). Sub-statuses appended dynamically (`Seated`, `Browsing`, `Ordered`, `Dining`, `Bill Req`).
- **`CLEANING`:** Amber badge (`#FEF3C7` bg, `#D97706` text/dot). Table is flagged as requiring bussing.
- **`RESERVED`:** Purple badge (`#EDE9FE` bg, `#7C3AED` text/dot). Reserved table status.
- **`DISABLED`:** Red badge (`#FEE2E2` bg, `#DC2626` text/dot). Out of service; card alpha dimmed to 0.85. Non-actionable.
- **`UNKNOWN`:** Neutral slate badge (`#F1F5F9` bg, `#475569` text/dot). **STRICT FAIL-CLOSED INVARIANT:** Unrecognized, corrupted, or missing statuses map to `UNKNOWN` and are hard-flagged as non-actionable. Never converted to `AVAILABLE`.

### 2. Invalid Seating Capacity
- Tables with capacity `<= 0` have `isCapacityUnverified = true`.
- Displayed with an amber warning icon and label `"Unverified"`, hard-disabling seating calculations.

### 3. Absolute Data Minimization Verification
- Zero occurrences of `customerPhone`.
- Zero occurrences of `customerName`.
- Zero occurrences of `currentOrderTotal`.
- Zero occurrences of `activeOrderId`.
- Zero occurrences of bill balances or payment tokens.

---

## E. TENANT AND BRANCH ISOLATION

1. **Authentication Binding:** `tenantId` and `branchId` are obtained authoritatively from the verified `WaiterUserProfile` in `SessionState.Authenticated`.
2. **Zero Client Inference:** `FloorPlanViewModel` validates `require(tenantId.isNotBlank())` and `require(branchId.isNotBlank())`. If either is missing, it fails fast rather than guessing or defaulting.
3. **Database Scoping:** All Room queries in `WaiterTableDao` enforce `WHERE tenantId = :tenantId AND branchId = :branchId`. Tables from Branch B or Tenant B can never leak into Branch A's reactive flow.
4. **Logout Cache Cleanup:** `MainActivity.handleSignOut()` invokes `db.tableDao().clearAll()` before session teardown, ensuring no residual floor plan records remain in SQLite across staff shifts.

---

## F. OFFLINE AND REFRESH BEHAVIOR

1. **Wi-Fi Outage Resilience:** When network requests fail (e.g., floor dead zones), `repository.syncTables()` returns `Result.failure`. The local Room database is **not** wiped. The floor plan displays cached tables along with the `"Working Offline — Showing cached tables"` banner.
2. **Authoritative Empty vs. Outage:** An empty server response only wipes the cache if verified as a complete authoritative snapshot (`count == 0` and matching tenant/branch). Unverified or dropped network payloads preserve existing records.
3. **Concurrency Protection:** Sequential execution is enforced via `syncJob?.cancel()` and repository-level coroutine `Mutex`.

---

## G. SECURITY & SESSION LIFECYCLE INTEGRATION

1. **`FLAG_SECURE` Protection:** Configured in `MainActivity.onCreate()` using `window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)`. Prevents screen recording, screenshots, and task switcher thumbnail leaks.
2. **Inactivity Lock Overlay:** When `InactivityPinLockManager` detects 120 seconds of idle time, `PinLockScreen` overlays `FloorPlanScreen` instantly. Sensitive floor data is obscured until the staff member re-enters their verified PIN.
3. **Live Status Revocation:** If staff is disabled in `/users/{uid}`, `SessionManager`'s listener terminates the session immediately, unmounting `FloorPlanScreen` and wiping the table cache.

---

## H. RESPONSIVE DESIGN & ACCESSIBILITY

1. **Adaptive Grid:** `LazyVerticalGrid(columns = GridCells.Adaptive(minSize = 160.dp))` adapts dynamically:
   - Small Portrait Phone (e.g. 360dp width): 2 columns.
   - Large Phone / Landscape (e.g. 600dp width): 3-4 columns.
   - 7-inch Tablet (e.g. 720dp width): 4 columns.
   - 10-inch Tablet (e.g. 960dp+ width): 5-6 columns.
2. **Accessibility Semantics:**
   - Every `TableCard` declares `contentDescription` detailing table number, status, capacity, and active order.
   - Floor pills declare `Role.Tab` and `selected` semantics.
   - Section chips declare `FilterChip` semantics.
   - Minimum touch target size of 48dp maintained for all interactive elements.

---

## I. ACTUAL TESTS EXECUTED AND RESULTS

### 1. Test Execution Commands
- **Unit Test Command:** `cmd /c "cd android && gradlew.bat :waiter:testDebugUnitTest"`
- **Backend Test Command:** `npx tsx scripts/test-waiter-security-foundation.ts`
- **TypeScript Typecheck Command:** `npx tsc --noEmit`

### 2. Android Test Results Breakdown
**BUILD SUCCESSFUL (58s)** across all 3 environment flavors (`devDebug`, `prodDebug`, `stagingDebug`):

| Test Suite Class | Tests Run | Passed | Failed | Errors |
| :--- | :---: | :---: | :---: | :---: |
| `FloorPlanViewModelTest` (NEW) | 14 | 14 | 0 | 0 |
| `WaiterTableRepositoryTest` | 14 | 14 | 0 | 0 |
| `RoomDatabaseTest` | 7 | 7 | 0 | 0 |
| `PinLockStateMachineTest` | 8 | 8 | 0 | 0 |
| `SessionManagerTest` | 6 | 6 | 0 | 0 |
| `TableParserTest` | 9 | 9 | 0 | 0 |
| `TableRepositoryTest` | 7 | 7 | 0 | 0 |
| `TenantResolverTest` | 7 | 7 | 0 | 0 |
| `RoleValidatorTest` | 7 | 7 | 0 | 0 |
| **Total per Variant** | **79** | **79** | **0** | **0** |
| **Total Executions (3 Flavors)** | **237** | **237** | **0** | **0** |

### 3. Backend & TypeScript Verification
- `scripts/test-waiter-security-foundation.ts`: **16 of 16 tests PASSED**.
- `npx tsc --noEmit`: **0 errors**.

---

## J. BUILD RESULTS FOR ALL VARIANTS

1. `testDevDebugUnitTest`: **PASSED** (79 tests)
2. `testProdDebugUnitTest`: **PASSED** (79 tests)
3. `testStagingDebugUnitTest`: **PASSED** (79 tests)
4. Source Compilation: Kotlin, Java, and Room annotation processing compile with **0 errors**.

---

## K. UI SPECIFICATIONS & COMPONENT COMPOSITION

| Screen State | Visual Representation | User Feedback |
| :--- | :--- | :--- |
| **Normal (Available)** | Teal/Green bordered card, table number, capacity seats, available status badge. | Tap opens read-only details preview. |
| **Occupied (Dining)** | Blue bordered card, seated guest count, elapsed dining time (`42m`), active order indicator (`🍳 Order Active`), assigned staff badge (`👤 Alex`). | Tap opens read-only details preview. |
| **Cleaning** | Amber bordered card with orange badge. | Notifies staff table is being bussed. |
| **Reserved** | Purple bordered card with reserved badge. | Indicates upcoming reservation. |
| **Disabled / Unknown** | Subdued card (alpha 0.85), gray badge. | Non-actionable indicator. |
| **Capacity Unverified** | Table capacity displays `0 seats (Unverified)` with amber warning icon. | Seating disabled until manager verifies. |
| **Offline Mode** | WarningAmber banner at top of floor grid: *"Working Offline — Showing cached tables"*. | Non-blocking; cached tables fully visible. |
| **Sync Failure** | ErrorRed banner with *"Sync failed: ... [Retry] [Dismiss]"*. | Preserves cached tables; allows manual retry. |

---

## L. REMAINING ARCHITECTURAL LIMITATIONS

1. **Read-Only Operation:** In strict adherence to Phase 2.2 restrictions, table state mutations (Claim, Release, Transfer, Occupy, Cleaning, Available) are intentionally disabled. Tapping a table card opens read-only structural details.
2. **Sub-Second Synchronization:** Real-time table status updates depend on user pull-to-refresh or manual sync. Automatic background polling or push notifications will be introduced in subsequent phases.

---

## M. RECOMMENDATION FOR PHASE 2.3

With the read-only Floor Plan and Table Display UI fully validated, tested, and integrated with the Room database, the module is ready for:

**Phase 2.3 — Dining Floor Table Mutations & Operational State Transitions:**
1. Implement authenticated backend endpoints for table mutations:
   - `POST /api/waiter/tables/claim`
   - `POST /api/waiter/tables/release`
   - `POST /api/waiter/tables/occupy`
   - `POST /api/waiter/tables/cleaning`
   - `POST /api/waiter/tables/available`
2. Add optimistic UI updates with rollback on network failure.
3. Implement operational action drawer in `TableDetailsBottomSheet` gated by staff role permissions.

---

> [!IMPORTANT]
> **Mandatory Stop Condition:** Phase 2.2 implementation is complete. No table mutations, ordering, billing, or backend alterations have been introduced. Ready to proceed to Phase 2.3 upon your explicit authorization.
