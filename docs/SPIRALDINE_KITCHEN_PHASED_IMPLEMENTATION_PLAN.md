# SPIRALDINE KITCHEN ANDROID — PHASED IMPLEMENTATION PLAN

**Project:** SpiralDine Multi-Tenant Restaurant SaaS Platform  
**Target:** Kitchen Display System (KDS) Native Android Application (`:kitchen`)  
**Package:** `com.spiraldine.kitchen` | **Target SDK:** 36 | **Framework:** Jetpack Compose + Room + Hilt  
**Author:** Senior Android Architect, Cloud Infrastructure Engineer & Release Manager  
**Status:** PHASED EXECUTION ROADMAP (AWAITING USER SIGN-OFF BEFORE CODE WRITES)  

---

## IMPLEMENTATION PHASES OVERVIEW

```
┌────────────────────────────────────────────────────────┐
│  PHASE 0: Backend Prerequisites & Endpoint Hardening   │
│  - Update /api/orders/create for staff walk-ins & KOTs │
│  - Create atomic item status update transaction logic  │
└───────────────────────────┬────────────────────────────┘
                            ▼
┌────────────────────────────────────────────────────────┐
│  PHASE 1: Android Module Scaffolding & Base Config     │
│  - Configure :kitchen module with targetSdk 36         │
│  - Setup Hilt DI, Material 3 Theme, Kiosk Window Setup │
└───────────────────────────┬────────────────────────────┘
                            ▼
┌────────────────────────────────────────────────────────┐
│  PHASE 2: Data & Domain Layer Implementation           │
│  - Room Database, DAOs, SyncQueue, Firestore Listeners │
│  - Atomic Transaction Repository & Use Cases           │
└───────────────────────────┬────────────────────────────┘
                            ▼
┌────────────────────────────────────────────────────────┐
│  PHASE 3: Core KDS Board UI & Acoustic Alert Engine    │
│  - Jetpack Compose Grid/Kanban Board & KOT Cards       │
│  - SoundPool Earcon Chimes & Text-To-Speech (TTS)      │
└───────────────────────────┬────────────────────────────┘
                            ▼
┌────────────────────────────────────────────────────────┐
│  PHASE 4: Interactive Station Controls & Workflows     │
│  - Item checkmarks, Bulk actions, Chef assignment      │
│  - Station filter pills, Real-time search & timers     │
└───────────────────────────┬────────────────────────────┘
                            ▼
┌────────────────────────────────────────────────────────┐
│  PHASE 5: Modal Workflows & Production Operations      │
│  - Walk-In Order Sheet, Batch Prep, KOT History        │
│  - Analytics Dashboard, Shift Clock-In, Settings       │
└───────────────────────────┬────────────────────────────┘
                            ▼
┌────────────────────────────────────────────────────────┐
│  PHASE 6: PrintBridge Verification & 16-Hour Burn-In   │
│  - Dual-tablet live Firestore verification             │
│  - Multi-chef concurrency stress testing (50ms gap)    │
│  - Long-running kiosk stability & memory leak audit    │
└────────────────────────────────────────────────────────┘
```

---

## PHASE 0: BACKEND PREREQUISITES & ENDPOINT HARDENING

**Goal:** Ensure backend endpoints and database transactions are fully equipped to handle authorized staff walk-ins, station-split KOTs, and race-condition-free item status updates before launching native Android clients.

### Tasks & Deliverables:
1. **Modify `api/orders/create.ts`:**
   - Detect staff authentication tokens (`isTenantStaff === true` or roles `['owner', 'admin', 'manager', 'cashier', 'waiter', 'chef']`).
   - Remove customer UID restriction for staff walk-in orders.
   - Recalculate item prices, taxes, and totals server-side using current menu collections.
   - Atomic generation of canonical KOT documents in `restaurants/{tenantId}/kitchenTickets` with `numericTicketNumber`, `printStatus: "unprinted"`, and inferred station.
2. **Implement Item Status Update Transaction Logic:**
   - Support `PATCH /api/orders/[id]/items/[itemId]/status` or canonical client transaction `runTransaction`.
   - Update individual item `status` and `prepStatus` without replacing entire arrays.
   - Automatically recompute derived order status (`PARTIALLY_READY`, `READY`, `PREPARING`).
3. **Idempotent Batch Inventory Deduction:**
   - Add `deductedItemIds: string[]` to the order document.
   - Decrement batch servings once per item portion during `READY` transition.

---

## PHASE 1: ANDROID MODULE SCAFFOLDING & BASE CONFIG

**Goal:** Initialize the `:kitchen` module within the root SpiralDine multi-project, target SDK 36, and establish commercial kiosk hardware stability.

### Tasks & Deliverables:
1. **Root Gradle Configuration:**
   - Update `android/settings.gradle.kts` to add `include(":kitchen")`.
   - Update `android/gradle/libs.versions.toml` with any missing Compose or Media3 dependencies.
2. **Module Build File (`android/kitchen/build.gradle.kts`):**
   - Set `compileSdk = 36`, `targetSdk = 36`, `minSdk = 24`.
   - Configure Hilt, KSP, Compose Compiler, and ProGuard rules.
3. **Manifest & Permissions:**
   - Declare `WAKE_LOCK`, `INTERNET`, `ACCESS_NETWORK_STATE`, `RECEIVE_BOOT_COMPLETED`.
   - Register `KitchenDeviceAdminReceiver` for enterprise Lock Task pinning.
4. **Kiosk Window Container:**
   - Implement `KeepScreenOnEffect` with `WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON`.
   - Implement `WindowInsetsControllerCompat` to enforce full-screen immersive mode.

---

## PHASE 2: DATA & DOMAIN LAYER IMPLEMENTATION

**Goal:** Create an offline-first, transactional data pipeline where local Room SQLite acts as the single source of truth backed by realtime Firestore synchronization.

### Tasks & Deliverables:
1. **Room Entities & DAOs:**
   - `KdsOrderEntity`, `KdsOrderItemEntity`, `KotTicketEntity`, `ShiftEntity`, `SyncQueueEntity`.
   - Reactive DAOs returning `Flow<List<KdsOrderWithItems>>`.
2. **Firestore Realtime Listeners:**
   - Listen to `restaurants/{tenantId}/orders` where `status in ACTIVE_STATUSES`.
   - Listen to `restaurants/{tenantId}/kitchenTickets` (recent 100).
   - Listen to `restaurants/{tenantId}/kitchenAnnouncements` and `kitchenShifts`.
3. **Atomic Repository Implementation:**
   - `KdsRepositoryImpl.kt` orchestrating Room and Firestore.
   - Transactional item update method using `FirebaseFirestore.runTransaction` with optimistic locking and retry handling.
4. **Domain Use Cases:**
   - `GetActiveOrdersUseCase`, `UpdateItemStatusUseCase`, `AssignChefUseCase`, `DelayOrderUseCase`, `FireWalkInOrderUseCase`.

---

## PHASE 3: CORE KDS BOARD UI & ACOUSTIC ALERT ENGINE

**Goal:** Build the high-contrast horizontal tablet UI with real-time timers and high-ambient-noise kitchen alert chimes.

### Tasks & Deliverables:
1. **Theme & Styling (`ui/theme/`):**
   - High-contrast dark theme optimized for grease/glare kitchen environments.
   - Distinctive station badge color palettes (Tandoor Orange, Chinese Red, Starters Green, Beverages Blue).
2. **KOT Card Component (`KdsCard.kt`):**
   - Table # header badge, sequential ticket number pill, elapsed time ticker.
   - Supplementary round orange pill (R2, R3).
   - Chef assignment dropdown.
   - Order action buttons (*Accept*, *Start Cooking*, *Ready All*, *Served*, *Print*).
3. **Order Item Row (`OrderItemRow.kt`):**
   - Large touch targets (min 48dp) for grease-covered fingers.
   - Item status checkbox toggle with immediate green check animation.
   - Modifiers, spice level, and allergy note chips.
4. **Kitchen Acoustic Alert Engine (`KitchenAudioAlertEngine.kt`):**
   - `SoundPool` playing uncompressed 85dB WAV chimes via `STREAM_ALARM`.
   - Android Text-To-Speech (TTS) announcing table and item counts.
   - Background worker repeating alert chime every 45s for unacknowledged tickets.

---

## PHASE 4: INTERACTIVE STATION CONTROLS & WORKFLOWS

**Goal:** Implement real-time filtering, station routing, chef shifts, and multi-view layouts.

### Tasks & Deliverables:
1. **Top Header Bar (`KdsHeader.kt`):**
   - Station filter pill row (All, Starters, Tandoor, Chinese, Main, Beverages, Desserts).
   - Search bar with instant client-side substring matching.
   - Sort toggle: FIFO (oldest first) vs. Target Prep Time.
   - Density toggle: Compact, Normal, Large.
   - View mode toggle: Multi-column Grid vs. Kanban Status Columns.
   - Master Audio Mute toggle and Fullscreen toggle.
2. **Chef Load Balancing & Assignment:**
   - Modal/Dropdown to assign orders to active chefs.
   - Automatic recommendation of chef with lowest active load.
3. **Order Delay / Rush Actions:**
   - Delay dialog adding +5m, +10m, +15m with delay reason prompt.
   - Visual priority / Rush badge for urgent VIP orders.

---

## PHASE 5: MODAL WORKFLOWS & SECONDARY SCREENS

**Goal:** Implement all 7 secondary dialogs with complete parity to the web application.

### Tasks & Deliverables:
1. **Walk-In Order Bottom Sheet (`WalkInOrderSheet.kt`):**
   - Table picker, customer name input, menu item search with quantity selectors.
   - Calls updated `/api/orders/create` with staff credentials.
2. **Batch Prep Bottom Sheet (`BatchPrepSheet.kt`):**
   - Displays batch dish inventory (Biryani portions remaining).
   - Increments (+10, +25, +50) or resets batch counts.
3. **KOT History Screen (`KotHistoryScreen.kt`):**
   - Date picker, search by ticket number, view completed tickets.
   - Reprint button updating Firestore `printStatus: "unprinted"`.
4. **Kitchen Analytics Dialog (`KitchenAnalyticsDialog.kt`):**
   - Daily orders completed, average cook times by station, peak velocity bar charts.
5. **Kitchen Settings Dialog (`KitchenSettingsDialog.kt`):**
   - Custom chime selection, Warning (15m) and Danger (25m) minute thresholds, auto-print toggles.

---

## PHASE 6: PRINTBRIDGE INTEGRATION VERIFICATION & 16-HOUR BURN-IN

**Goal:** End-to-end verification of the dual-tablet hardware ecosystem and stability testing under simulated commercial rush conditions.

### Test Scenarios & Verification Gates:

| Test Gate | Procedure | Pass Criteria |
| :--- | :--- | :--- |
| **Gate 1: PrintBridge Sync** | Fire order on Kitchen tablet; verify PrintBridge tablet receives ticket via Firestore within 1s. | Ticket enqueued in PrintBridge Room DB, printed on thermal printer, marked `printed` in Firestore. |
| **Gate 2: Multi-Chef Concurrency** | Send simultaneous `READY` taps on 2 different items of the same order from 2 tablets within 50ms. | Both items update to `READY` in Firestore; order transitions to `READY`; zero writes overwritten. |
| **Gate 3: Offline Recovery** | Disconnect Wi-Fi; tap 3 items `READY`; reconnect Wi-Fi after 2 minutes. | Optimistic UI displays checkmarks; queued writes replay atomically upon reconnect; zero duplicate deductions. |
| **Gate 4: 16-Hour Burn-In** | Run app continuously on tablet under simulated order stream (500 orders/day) for 16 hours. | Zero memory leaks; memory consumption stays <180MB; zero crashes; screen stays on without dimming. |

---

## SIGN-OFF & EXECUTION READINESS

With these 5 comprehensive specifications completed:
- `docs/SPIRALDINE_KITCHEN_PRE_IMPLEMENTATION_VERIFICATION.md`
- `docs/SPIRALDINE_KITCHEN_CORRECTED_ANDROID_ARCHITECTURE.md`
- `docs/SPIRALDINE_KITCHEN_BACKEND_FIX_REQUIREMENTS.md`
- `docs/SPIRALDINE_KITCHEN_FINAL_FEATURE_PARITY_CHECKLIST.md`
- `docs/SPIRALDINE_KITCHEN_PHASED_IMPLEMENTATION_PLAN.md`

All architectural risks, concurrency races, security endpoints, and hardware considerations have been resolved. The engineering team is ready to begin Phase 0 / Phase 1 upon user authorization.
