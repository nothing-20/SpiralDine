# SPIRALDINE KITCHEN — FINAL FEATURE PARITY CHECKLIST

**Project:** SpiralDine Multi-Tenant Restaurant SaaS Platform  
**Target:** Web KDS (`src/apps/owner/kitchen/`) to Native Android KDS (`:kitchen`)  
**Status:** COMPLETE LINE-BY-LINE AUDIT & IMPLEMENTATION CHECKLIST  
**Target SDK:** 36 | **Framework:** Jetpack Compose + Material 3  

---

## 1. COMPREHENSIVE PARITY MATRIX (40 CORE FEATURES)

Each feature represents a verified operational capability of the SpiralDine Kitchen Display System.

| # | Feature Name | Web Source Reference | Native Android Target Component | Status Classification | Parity Acceptance Criteria |
|---|--------------|----------------------|---------------------------------|-----------------------|----------------------------|
| **1** | Real-time Active Order Feed | `KitchenQueue.tsx:127-142` | `KdsBoardScreen.kt`, `KdsRepository.kt` | **Existing and working** | Instantaneous (<500ms) sync of new orders placed via QR, Waiter, or POS. |
| **2** | Real-time Digital KOT Stream | `KitchenQueue.tsx:165-178` | `KotRepository.kt`, `KotTicketEntity.kt` | **Existing and working** | Syncs tickets in `restaurants/{tenantId}/kitchenTickets`. |
| **3** | Elapsed Time Live Tickers | `KOTCard.tsx:55-68` | `KdsTimerComponent.kt` | **Existing and working** | Ticks every second; auto-adjusts colors: <15m green, 15-25m amber, >25m red. |
| **4** | Station-Based Filtering | `StationFilterModal.tsx:70` | `StationFilterRow.kt`, `KdsViewModel.kt` | **Existing and working** | Filters tickets by Starters, Tandoor, Chinese, Main Course, Beverages, Desserts. |
| **5** | Dynamic Station Item Inference | `kitchenService.ts:295-324` | `StationRouter.kt` | **Existing and working** | Regex matching maps dish keywords to stations when category is ambiguous. |
| **6** | Single Item Status Toggle | `KitchenQueue.tsx:475-485` | `OrderItemRow.kt`, `UpdateItemStatusUseCase.kt` | **Requires Android implementation** | Marks item `PREPARING` or `READY` via atomic transaction without array overwrites. |
| **7** | Bulk Order Preparation Status | `KitchenQueue.tsx:590-605` | `KdsCardActions.kt` | **Requires Android implementation** | Single tap marks entire order `READY` or `SERVED` preserving timestamps. |
| **8** | Dynamic Order Status Derivation | `kitchenService.ts:373-394` | `OrderStatusCalculator.kt` | **Existing and working** | Automatically sets order to `PARTIALLY_READY`, `READY`, or `PREPARING`. |
| **9** | Supplementary Round Badging | `KOTCard.tsx:70-78` | `KdsRoundBadge.kt` | **Existing and working** | Renders prominent orange badge for supplementary order rounds (R2, R3). |
| **10** | Chef Load & Shift Tracking | `kitchenService.ts:137-189` | `ShiftManager.kt`, `ChefAssignmentDropdown.kt` | **Existing and working** | Displays active chefs, their active ticket counts, and average cook times. |
| **11** | Chef Auto-Suggestion | `kitchenService.ts:191-196` | `ChefLoadBalancer.kt` | **Existing and working** | Suggests optimal chef with lowest active ticket load. |
| **12** | Target Cook Time & Delays | `KitchenQueue.tsx:365-370` | `DelayOrderDialog.kt` | **Existing and working** | Extends prep time by +5m, +10m, +15m with reason logging. |
| **13** | Walk-In Staff Order Creation | `WalkInOrderModal.tsx:90-135` | `WalkInOrderSheet.kt`, `OrderCreateApi.kt` | **Requires backend modification** | Creates staff walk-in order using updated `/api/orders/create` endpoint. |
| **14** | Menu Item Customization Parsing | `OrderItemRow.tsx:75-88` | `ModifierChipGroup.kt` | **Existing and working** | Displays spice levels, dietary preferences, and custom guest notes. |
| **15** | Recipe & Stock Availability Pill | `kitchenService.ts:21-111` | `IngredientAvailabilityPill.kt` | **Existing and working** | Displays real-time ingredient stock status for menu items. |
| **16** | Batch Dish Servings Counter | `BatchPrepModal.tsx:85-110` | `BatchPrepSheet.kt` | **Requires Android implementation** | Displays and updates batch portions (e.g. Biryani servings remaining). |
| **17** | Idempotent Batch Deduction | `KitchenQueue.tsx:340-360` | `BatchDeductionManager.kt` | **Requires Android implementation** | Deducts stock once per item portion using deduplication keys. |
| **18** | High-Decibel Acoustic Alert | `SoundNotificationModal.tsx` | `KitchenAudioAlertEngine.kt` | **Requires Android implementation** | Uses `SoundPool` with `STREAM_ALARM` routing for uncompressed 85dB chime. |
| **19** | Text-To-Speech (TTS) Engine | `voiceNotificationService.ts` | `KitchenVoiceAnnouncer.kt` | **Requires Android implementation** | Speaks incoming orders ("Table 4, New Order, 2 items") via Android TTS. |
| **20** | Unacknowledged Order Chime | `KitchenQueue.tsx:280-310` | `UnacknowledgedAlarmWorker.kt` | **Requires Android implementation** | Recurring chime every 45s for orders unacknowledged >3 minutes. |
| **21** | PrintBridge Background Printing | `kotPrintService.ts:65` | `restaurants/{id}/kitchenTickets` sync | **Existing and working** | Writes canonical KOT to Firestore; automatically picked up by PrintBridge app. |
| **22** | Manual Thermal KOT Reprint | `KOTHistoryModal.tsx:120` | `ReprintTicketUseCase.kt` | **Existing and working** | Triggers reprint by updating `printStatus = 'unprinted'`, `reprintCount + 1`. |
| **23** | Historical KOT Explorer | `KOTHistoryModal.tsx:40-150` | `KotHistoryScreen.kt` | **Existing and working** | Browse, filter by date, and search completed or cancelled KOTs. |
| **24** | Real-Time Active Kitchen Load | `kitchenMetrics.ts:20-65` | `KitchenLoadGauge.kt` | **Existing and working** | Calculates load ratio: Active Orders / Maximum Capacity (default 20). |
| **25** | Average Cook Time Analytics | `kitchenMetrics.ts:70-110` | `KitchenMetricsSheet.kt` | **Existing and working** | Aggregates daily cook time by dish category and station. |
| **26** | Peak Hour Order Velocity Graph | `KitchenAnalyticsModal.tsx:90` | `VelocityChartComponent.kt` | **Existing and working** | Bar graph of hourly order arrival volume and bottleneck stations. |
| **27** | Real-Time Kitchen Announcements | `kitchenService.ts:200-234` | `AnnouncementBanner.kt` | **Existing and working** | High-priority announcements displayed across top of kitchen screens. |
| **28** | Announcement Expiration & Dismissal | `kitchenService.ts:212-215` | `DismissAnnouncementUseCase.kt` | **Existing and working** | Auto-expires announcements past `expiresAt` or on staff dismiss. |
| **29** | Kitchen Shift Clock In / Out | `kitchenService.ts:238-261` | `ShiftClockDialog.kt` | **Existing and working** | Records chef shift start/end timestamps and orders completed. |
| **30** | Multi-View Layouts (Grid / Kanban) | `KDSHeader.tsx:125` | `KdsBoardLayoutSwitcher.kt` | **Existing and working** | Seamless toggle between multi-column grid and status column Kanban. |
| **31** | Card Density Toggles | `KDSHeader.tsx:110` | `KdsCardLayout.kt` | **Existing and working** | Compact (3-4 columns), Normal (2-3 columns), Large (1-2 columns). |
| **32** | Real-Time Search Bar | `KDSHeader.tsx:75` | `KdsSearchTextField.kt` | **Existing and working** | Instant client-side filtering by Order ID, Table #, Customer, or Dish. |
| **33** | FIFO vs Target Time Sorting | `KDSHeader.tsx:90` | `OrderSortingStrategy.kt` | **Existing and working** | Sorts orders by arrival timestamp (FIFO) or estimated prep time. |
| **34** | Fullscreen / Immersive Mode | `KDSHeader.tsx:155` | `WindowInsetsControllerCompat` | **Existing and working** | Hides Android system status bar and navigation gestures. |
| **35** | Screen WakeLock (Always-On) | *Web browser dependent* | `KeepScreenOnEffect.kt` | **Requires Android implementation** | Enforces `FLAG_KEEP_SCREEN_ON` to prevent tablet sleep during service. |
| **36** | Android Lock Task Kiosk Mode | *Not present in Web* | `KioskManager.kt` | **Requires Android implementation** | Pins KDS application, preventing unauthorized app switching. |
| **37** | Offline Caching & Sync Queue | *Firestore client cache* | `RoomDatabase` + `KdsSyncWorker.kt` | **Requires Android implementation** | Local Room DB provides instant UI response during Wi-Fi drops. |
| **38** | Master Audio Mute Toggle | `KDSHeader.tsx:140` | `AudioMuteToggleButton.kt` | **Existing and working** | Quickly silences all audio alerts during kitchen meetings or briefings. |
| **39** | Transfer Order Station Action | `KOTCard.tsx:210` | `TransferOrderDialog.kt` | **Existing and working** | Reassigns ticket primary station or moves items between stations. |
| **40** | Order Cancellation & Restocking | `KOTCard.tsx:225` | `CancelOrderDialog.kt` | **Existing and working** | Calls `/api/orders/[id]/cancel` with mandatory reason prompt. |

---

## 2. MODAL & DIALOG PARITY BREAKDOWN

Every modal in the Web KDS has a dedicated Jetpack Compose Composable specification:

| Web Modal | Compose Implementation | Key State & Actions |
| :--- | :--- | :--- |
| `WalkInOrderModal.tsx` | `WalkInOrderBottomSheet.kt` | Table selector, customer info, menu search, add modifiers, fire order |
| `BatchPrepModal.tsx` | `BatchPrepBottomSheet.kt` | Batch items list, available portions, increment buttons (+10, +25), reset |
| `KOTHistoryModal.tsx` | `KotHistoryDialog.kt` | Date picker, search query, ticket list, status filter, reprint action |
| `StationFilterModal.tsx` | `StationFilterDialog.kt` | Station checkboxes, toggle all, save active preferences |
| `KitchenAnalyticsModal.tsx`| `KitchenAnalyticsDialog.kt` | Average cook time, items completed, bottleneck stations, velocity charts |
| `KitchenSettingsModal.tsx` | `KitchenSettingsDialog.kt` | Chime selection, prep time thresholds (Warning/Danger), auto-print toggle |
| `SoundNotificationModal.tsx`| `SoundTestDialog.kt` | Audio volume slider, preview chime, TTS preview speech |

---

## 3. EDGE CASE & ERROR RESILIENCE CRITERIA

1. **Simultaneous Multi-Station Writes:**
   - *Test Scenario:* Chef 1 taps *Garlic Naan* (Tandoor) and Chef 2 taps *Chicken Tikka* (Chinese) within 50ms on the same order.
   - *Pass Criteria:* Both items update to `READY` in Firestore; order status transitions to `PARTIALLY_READY` or `READY`; zero writes dropped.
2. **Wi-Fi Packet Drop During Status Change:**
   - *Test Scenario:* Tablet Wi-Fi disconnected; chef marks 3 items `READY`.
   - *Pass Criteria:* UI immediately displays green checkmarks; status is saved to Room DB as `PENDING_SYNC`; on reconnect, `KdsSyncWorker` pushes updates atomically.
3. **High-Load Burst:**
   - *Test Scenario:* 35 simultaneous orders received during a festival rush.
   - *Pass Criteria:* UI scrolls smoothly at 60fps in `LazyVerticalGrid`; audio alert engine queues announcements without stutter; zero OOM crashes.
