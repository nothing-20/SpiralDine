# SPIRALDINE KITCHEN DASHBOARD: ANDROID IMPLEMENTATION ROADMAP

**Document Version:** 1.0.0  
**Audit Date:** November 18, 2026  
**Auditor Roles:** Principal Mobile Architect, Release Lead, Systems Integration Specialist  
**Target Architecture:** Native Android Kotlin, Jetpack Compose, Kotlin Coroutines, StateFlow, Navigation 3, Firebase Firestore/Auth.

---

## 1. ARCHITECTURAL STRATEGY: DEDICATED MODULE VS INTEGRATED MODE

### Recommended Architecture: Dedicated Module (`:kitchen`)
Commercial restaurants deploy Kitchen Display Systems on **dedicated, wall-mounted or counter-fixed Android tablets** running 12-16 hours continuously. These devices require:
- Fullscreen Kiosk Mode (`FLAG_KEEP_SCREEN_ON`).
- Lock-task pinned mode (preventing kitchen staff from navigating away to social apps or YouTube).
- Persistent high-volume audio chime engines (85dB+).
- Hardware thermal printer service bindings.

Therefore, the recommended path is adding a dedicated Gradle module:
`include(":kitchen")` in `android/settings.gradle.kts`.

---

## 2. PHASED IMPLEMENTATION SEQUENCE

```mermaid
flowchart TD
    subgraph PHASE_K1 ["Phase K1: Foundation & Data Layer (Day 1)"]
        K1_1[":kitchen Module Setup & libs.versions.toml"] --> K1_2["Domain Models: KdsOrder, KdsItem, Ticket"]
        K1_2 --> K1_3["KitchenRepository with Bounded Firestore Flow"]
        K1_3 --> K1_4["Pure Logic: Status Derivation & Item Independence"]
    end

    subgraph PHASE_K2 ["Phase K2: Core Ticket Component (Day 2)"]
        K2_1["KitchenTicketCard Composable"] --> K2_2["Item Checkbox Multi-Selection Engine"]
        K2_2 --> K2_3["Adaptive Split / Single Footer Button"]
        K2_3 --> K2_4["Audio Chime & Haptic Engine"]
    end

    subgraph PHASE_K3 ["Phase K3: Multi-View Dashboard (Day 3)"]
        K3_1["Top KPI Summary Cards (4 Cards)"] --> K3_2["Table View Grid with Adaptive Columns"]
        K3_2 --> K3_3["Station View (6 Columns) & Course View"]
        K3_3 --> K3_4["FIFO Linear Queue & Completed Archive"]
    end

    subgraph PHASE_K4 ["Phase K4: Operational Modals & Actions (Day 4)"]
        K4_1["Walk-In / Takeaway Creation Dialog"] --> K4_2["Floating Bulk Actions Toolbar"]
        K4_2 --> K4_3["Pause, Recall, Notes & Priority Dialogs"]
        K4_3 --> K4_4["Live Prepared Inventory with Servings Stepper"]
    end

    subgraph PHASE_K5 ["Phase K5: Inventory & Menu 86 Console (Day 5)"]
        K5_1["KitchenMenuControl: Instant 86 Switch"] --> K5_2["KitchenInventory: Raw Pantry & Adjustments"]
        K5_2 --> K5_3["Chef Speed Leaderboard & Timeline Feed"]
    end

    subgraph PHASE_K6 ["Phase K6: PrintBridge IPC & Kiosk Hardening (Day 6)"]
        K6_1["PrintBridge Service IPC Binding"] --> K6_2["Kiosk Pinned Mode & Keep-Screen-On"]
        K6_2 --> K6_3["End-to-End Firebase Emulator Verification"]
    end

    PHASE_K1 --> PHASE_K2
    PHASE_K2 --> PHASE_K3
    PHASE_K3 --> PHASE_K4
    PHASE_K4 --> PHASE_K5
    PHASE_K5 --> PHASE_K6
```

---

## 3. DETAILED WORK BREAKDOWN BY PHASE

### Phase K1: Foundation & Data Layer (Day 1)
- **Gradle Configuration:** Create `android/kitchen/build.gradle.kts` targeting SDK 35 (`compileSdk = 35`, `targetSdk = 35`, `minSdk = 24`). Add Jetpack Compose, Coroutines, Firebase Firestore/Auth dependencies.
- **Domain Modeling:** Author Kotlin data classes matching the Firestore schema:
  - `KdsOrder.kt`, `KdsOrderItem.kt`, `KdsTimelineEvent.kt`, `KdsStation.kt`.
- **Pure Domain Engine:** Port `kitchenService.ts` and `kitchenMetrics.ts` to Kotlin:
  - `resolveItemPreparationStatus(item, parentStatus)`
  - `calculateDerivedOrderStatus(items, currentStatus)`
  - `inferStationForItem(name, category)` & `inferCourseForItem(name, category)`
  - `calculateSmartPriority(order)`.
- **Repository Implementation:** Create `KitchenRepositoryImpl.kt` utilizing Kotlin `callbackFlow` to listen to `restaurants/{tenantId}/orders` with proper bounding (`createdAt >= startOfShift`).

### Phase K2: Core Ticket Card & Item Independence (Day 2)
- **`KitchenTicketCard.kt` Composable:** Header with table number, order ID, live MM:SS countdown timer, and priority strip.
- **Item Rows:** Individual dish items with veg/non-veg indicator, modifier notes box, station tag, and individual `Play` / `Check` advancement buttons.
- **Multi-Selection Checkbox State:** StateFlow set tracking checked item IDs per card.
- **Adaptive Footer Action:**
  - Split button: `Start Cooking (N)` and `Mark Ready (M)` when both pending and cooking items are selected.
  - Single button: `Mark Selected Ready` or `Start Selected`.
  - Contextual default: `Start Cooking Next` or `Mark Order Served`.
- **Sound Engine (`KdsAudioPlayer.kt`):** Android `SoundPool` playing low-latency kitchen chimes (`res/raw/kds_bell_new_order.ogg`, `res/raw/kds_alert_delayed.ogg`).

### Phase K3: Multi-View Dashboard Canvas (Day 3)
- **Top Summary Cards (`KitchenTopSummaryRow.kt`):** Active Orders (`#183B2B`), Items Cooking (Amber), Ready to Serve (Emerald), Delayed (Red pulse).
- **Navigation & Tabs:** Horizontal scrolling tabs: `Table View`, `Station View`, `Course View`, `Order Queue`, `Completed`, `Prepared Inventory`.
- **View Implementations:**
  - Table View: `LazyVerticalGrid` with adaptive columns.
  - Station View: 6-column horizontal pager for Tandoor, Chinese, Starters, Mains, Beverages, Desserts.
  - Course View: 4-column layout for Starters, Mains, Desserts, Drinks.
  - Order Queue: Linear FIFO sequence.
  - Completed View: History with `Recall` button.
- **Live Station Bottom Bar (`KitchenStationsLiveBar.kt`):** Displays real-time counts across stations.

### Phase K4: Operational Modals & Bulk Controls (Day 4)
- **Walk-In Order Dialog (`WalkInOrderDialog.kt`):** Counter order creation with table input, menu items stepper, and direct Firestore insertion.
- **Floating Bulk Actions Toolbar (`BulkActionsFloatingBar.kt`):** Pinned floating bottom bar when multiple tickets are selected across the board.
- **Dialogs & Popovers:**
  - Pause Order Dialog with explanation input.
  - Notes Editor Modal with Kitchen vs Chef notes tabs.
  - Priority Override Dialog with radio selectors.
  - Order Timeline Bottom Sheet.

### Phase K5: Supporting Screens (Day 5)
- **Menu 86 Control Screen (`KitchenMenuControlScreen.kt`):** Instant `isAvailable` switch list.
- **Raw Pantry Inventory Screen (`KitchenInventoryScreen.kt`):** 12 standard pantry staples, stock level progress bars, and `+ / -` stock adjustment modal.
- **Chef Speed Leaderboard (`ChefPerformanceScreen.kt`):** Avg cook time, fastest/slowest tickets, on-time percentage, and customer ratings.
- **Unified Timeline Feed (`KitchenTimelineScreen.kt`):** Combined event log of orders and batch refills.

### Phase K6: Thermal Printing IPC & Release Hardening (Day 6)
- **PrintBridge Integration:** Bind to PrintBridge Android Service or invoke direct ESC/POS print jobs via Bluetooth/Network TCP port 9100.
- **Kiosk Hardening:** Enforce `FLAG_KEEP_SCREEN_ON` and screen orientation lock to landscape.
- **Testing:** Execute end-to-end verification against local Firestore Emulator (`127.0.0.1:8088`).

---

## 4. ESTIMATED TIMELINE & MILESTONES

| Phase | Milestone Name | Working Days | Key Deliverable |
| :--- | :--- | :---: | :--- |
| **K1** | Foundation & Repository | Day 1 | `:kitchen` module, domain models, and bounded Firestore listener |
| **K2** | Ticket Component & Sound | Day 2 | Functional `KitchenTicketCard` with item independence and chimes |
| **K3** | 6 Dashboard Views | Day 3 | Table, Station, Course, Queue, Completed, and Inventory tabs |
| **K4** | Operational Modals | Day 4 | Walk-in dialog, floating bulk toolbar, pause/recall actions |
| **K5** | Inventory & 86 Menu | Day 5 | Stock adjustment modal and live menu 86 console |
| **K6** | Kiosk & Thermal Print | Day 6 | PrintBridge integration, keep-screen-on, and end-to-end verification |
| **TOTAL** | **Full KDS Parity** | **6 Days** | **Production-ready Native Android Kitchen KDS** |
