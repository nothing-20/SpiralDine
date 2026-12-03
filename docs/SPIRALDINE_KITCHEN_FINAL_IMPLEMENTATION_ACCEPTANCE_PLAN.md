# SPIRALDINE KITCHEN — FINAL IMPLEMENTATION & ACCEPTANCE PLAN

**Document Identifier:** SPIRALDINE-ENG-KDS-DOC-006  
**Target:** Native Android Kitchen Display System (`:kitchen`), Web KDS, PrintBridge (`:app`), and Backend APIs  
**Verification Date:** November 18, 2026  
**Auditor:** Quality Assurance Lead, Site Reliability Engineer & Release Manager  
**Status:** IMPLEMENTATION ROADMAP APPROVED FOR PRE-IMPLEMENTATION (READ-ONLY AUDIT PHASE)  

---

## 1. COMPREHENSIVE 40-FEATURE PARITY & ACCEPTANCE MATRIX

Every feature is evaluated across all six dimensions required by the audit specification:

| # | Feature Name | 1. Existing Web Implementation | 2. Existing Backend Support | 3. Required Backend Modification | 4. Planned Android Native Target | 5. Dependencies | 6. Acceptance Test |
|---|--------------|--------------------------------|-----------------------------|----------------------------------|----------------------------------|-----------------|--------------------|
| **1** | Real-time Active Order Feed | `KitchenQueue.tsx:127-142` `[VERIFIED IN REPOSITORY]` | `[VERIFIED IN REPOSITORY]` `/orders` snapshot | None | `KdsRepository.kt` `[NOT IMPLEMENTED]` | Room DB, Coroutines | Place order via QR; verifies local Room and Compose UI render within 500ms. |
| **2** | Real-time Digital KOT Stream | `KitchenQueue.tsx:165-178` `[VERIFIED IN REPOSITORY]` | `[VERIFIED IN REPOSITORY]` `/kitchenTickets` snapshot | None | `KotTicketRepository.kt` `[NOT IMPLEMENTED]` | Room DB, Firestore | KOT document creation triggers UI card rendering and unprinted state. |
| **3** | Elapsed Time Live Tickers | `KOTCard.tsx:55-68` `[VERIFIED IN REPOSITORY]` | None (Client ticker) | None | `KdsTimerTicker.kt` `[NOT IMPLEMENTED]` | StateFlow, LaunchedEffect | Timer increments every 1s; switches colors at Warning (15m) and Danger (25m). |
| **4** | Station-Based Filtering | `StationFilterModal.tsx:70` `[VERIFIED IN REPOSITORY]` | None (Client filter) | None | `StationFilterRow.kt` `[NOT IMPLEMENTED]` | Compose UI, StateFlow | Selecting "Tandoor" filters cards to show only orders containing Tandoor items. |
| **5** | Dynamic Station Item Inference | `kitchenService.ts:295-324` `[VERIFIED IN REPOSITORY]` | `kotService.ts:120` | Add normalized station taxonomy | `KotStationRouter.kt` `[NOT IMPLEMENTED]` | Domain regex router | Unassigned items correctly map to canonical station ID (e.g. Naan -> Tandoor). |
| **6** | Single Item Status Toggle | `KitchenQueue.tsx:475-485` `[VERIFIED IN REPOSITORY]` | `[NOT IMPLEMENTED]` (Direct array overwrite) | Add atomic `PATCH /items/[id]/status` | `UpdateItemStatusUseCase` `[NOT IMPLEMENTED]` | Backend API, Room | Tapping item toggles `READY`; verifies Firestore document without array clobbering. |
| **7** | Bulk Order Preparation Status | `KitchenQueue.tsx:590-605` `[VERIFIED IN REPOSITORY]` | `[NOT IMPLEMENTED]` (Direct array overwrite) | Add `PATCH /items/bulk-status` | `BulkStatusAction.kt` `[NOT IMPLEMENTED]` | Backend API | "Mark All Ready" transitions all items to `READY` and parent order to `READY`. |
| **8** | Dynamic Order Status Derivation | `kitchenService.ts:373-394` `[VERIFIED IN REPOSITORY]` | Incomplete in Backend | Add server calculation in status API | `OrderStatusDeriver.kt` `[NOT IMPLEMENTED]` | Pure Kotlin Domain logic | Marking 1 of 2 items `READY` updates order to `PARTIALLY_READY`. |
| **9** | Supplementary Round Badging | `KOTCard.tsx:70-78` `[VERIFIED IN REPOSITORY]` | `[VERIFIED IN REPOSITORY]` `round > 1` | None | `KdsRoundBadge.kt` `[NOT IMPLEMENTED]` | Compose UI | Supplementary rounds display prominent orange badge `Round #2`. |
| **10**| Chef Load & Shift Tracking | `kitchenService.ts:137-189` `[VERIFIED IN REPOSITORY]` | `[VERIFIED IN REPOSITORY]` `/kitchenShifts` | None | `ChefShiftManager.kt` `[NOT IMPLEMENTED]` | Firestore listener | Displays active chefs, their active order loads, and average preparation times. |
| **11**| Chef Auto-Suggestion | `kitchenService.ts:191-196` `[VERIFIED IN REPOSITORY]` | None (Client logic) | None | `ChefLoadBalancer.kt` `[NOT IMPLEMENTED]` | Domain logic | Recommends chef with lowest active order count. |
| **12**| Target Cook Time & Delays | `KitchenQueue.tsx:365-370` `[VERIFIED IN REPOSITORY]` | `[VERIFIED IN REPOSITORY]` `targetPrepTime` | None | `DelayOrderSheet.kt` `[NOT IMPLEMENTED]` | Compose Modal | Adding +10m updates order `targetPrepTime` and logs delay reason. |
| **13**| Walk-In Staff Order Creation | `WalkInOrderModal.tsx:90-135` `[VERIFIED IN REPOSITORY]` | Incomplete (`api/orders/create.ts:104`) | Add dual-path staff authorization | `WalkInOrderSheet.kt` `[NOT IMPLEMENTED]` | Backend API, Staff Auth | Logged-in chef creates walk-in order; prices calculated server-side. |
| **14**| Item Modifiers & Notes Accordion| `OrderItemRow.tsx:75-88` `[VERIFIED IN REPOSITORY]` | `[VERIFIED IN REPOSITORY]` `modifiers` array | None | `ModifierChips.kt` `[NOT IMPLEMENTED]` | Compose UI | Renders spice level, dietary chips, and guest notes under item title. |
| **15**| Recipe Stock Availability Pill | `kitchenService.ts:21-111` `[VERIFIED IN REPOSITORY]` | `[VERIFIED IN REPOSITORY]` `inventory` read | None | `StockStatusBadge.kt` `[NOT IMPLEMENTED]` | Firestore queries | Displays green/orange/red stock pills next to dish names. |
| **16**| Batch Dish Servings Counter | `BatchPrepModal.tsx:85-110` `[VERIFIED IN REPOSITORY]` | `[VERIFIED IN REPOSITORY]` `availableServings` | None | `BatchPrepSheet.kt` `[NOT IMPLEMENTED]` | Menu collection | Displays batch servings remaining; increments +10/+25 update Firestore. |
| **17**| Idempotent Batch Deduction | `KitchenQueue.tsx:340-360` `[VERIFIED IN REPOSITORY]` | `[NOT IMPLEMENTED]` (No deduplication) | Add `inventoryLedger` transaction | `InventoryLedgerManager` `[NOT IMPLEMENTED]` | Backend / Firestore | Double-tapping `READY` or replaying offline writes decrements stock exactly once. |
| **18**| High-Noise Acoustic Alert | `SoundNotificationModal.tsx` `[VERIFIED IN REPOSITORY]`| None (Client audio) | None | `SoundPoolAudioEngine` `[NOT IMPLEMENTED]` | SoundPool, Alarm stream | New order arrival plays instant uncompressed earcon chime. |
| **19**| Text-To-Speech (TTS) Engine | `voiceNotificationService.ts` `[VERIFIED IN REPOSITORY]`| None (Client TTS) | None | `AndroidVoiceAnnouncer` `[NOT IMPLEMENTED]`| Android TTS API | Tablet speaks: "Table 4, New Order, 2 items" upon arrival. |
| **20**| Unacknowledged Order Chime | `KitchenQueue.tsx:280-310` `[VERIFIED IN REPOSITORY]`| None (Client loop) | None | `ChimeAlarmWorker.kt` `[NOT IMPLEMENTED]` | Coroutine ticker | Replays warning chime every 45s for orders in `NEW` state > 3 minutes. |
| **21**| PrintBridge Thermal Printing | `kotPrintService.ts:65` `[VERIFIED IN REPOSITORY]` | `[VERIFIED IN REPOSITORY]` `/kitchenTickets` | Add `printJobs` collection | PrintBridge Companion (`:app`) | Firestore sync | KOT created; PrintBridge outputs physical thermal ticket within 1.5s. |
| **22**| Manual Thermal KOT Reprint | `KOTHistoryModal.tsx:120` `[VERIFIED IN REPOSITORY]`| `[NOT IMPLEMENTED]` (Resets printStatus)| Add `POST /api/orders/[id]/kot/reprint` | `ReprintTicketUseCase` `[NOT IMPLEMENTED]` | Backend API | Staff taps reprint; outputs physical ticket with bold `*** REPRINT #1 ***`. |
| **23**| Historical KOT Explorer | `KOTHistoryModal.tsx:40-150` `[VERIFIED IN REPOSITORY]`| `[VERIFIED IN REPOSITORY]` Firestore query | None | `KotHistoryDialog.kt` `[NOT IMPLEMENTED]` | Compose Dialog | Browse past KOTs by date and search by ticket number. |
| **24**| Real-Time Active Kitchen Load | `kitchenMetrics.ts:20-65` `[VERIFIED IN REPOSITORY]` | None (Client aggregation) | None | `KitchenLoadGauge.kt` `[NOT IMPLEMENTED]` | Domain metrics | Calculates Load Ratio = Active Orders / Capacity (default 20). |
| **25**| Average Cook Time Analytics | `kitchenMetrics.ts:70-110` `[VERIFIED IN REPOSITORY]`| `[VERIFIED IN REPOSITORY]` Timeline events | None | `KitchenMetricsSheet` `[NOT IMPLEMENTED]` | Timeline parser | Aggregates daily cook time by category and station. |
| **26**| Peak Hour Order Velocity Graph | `KitchenAnalyticsModal.tsx:90` `[VERIFIED IN REPOSITORY]`| `[VERIFIED IN REPOSITORY]` Timeline events | None | `VelocityGraph.kt` `[NOT IMPLEMENTED]` | Canvas rendering | Renders hourly arrival volume bar charts. |
| **27**| Real-Time Announcements | `kitchenService.ts:200-234` `[VERIFIED IN REPOSITORY]`| `[VERIFIED IN REPOSITORY]` `/kitchenAnnouncements`| None | `AnnouncementTopBar` `[NOT IMPLEMENTED]` | Firestore listener | Top banner displays active kitchen manager announcements. |
| **28**| Announcement Auto-Expiration | `kitchenService.ts:212-215` `[VERIFIED IN REPOSITORY]`| `[VERIFIED IN REPOSITORY]` `isActive` flag | None | `DismissAnnouncement` `[NOT IMPLEMENTED]` | Firestore write | Auto-hides announcements past `expiresAt` or on staff dismiss. |
| **29**| Kitchen Shift Clock In / Out | `kitchenService.ts:238-261` `[VERIFIED IN REPOSITORY]`| `[VERIFIED IN REPOSITORY]` `/kitchenShifts` | None | `ShiftClockDialog.kt` `[NOT IMPLEMENTED]` | Firestore write | Chef clocks in/out; logs shift start/end and items prepared. |
| **30**| Multi-View Layouts (Grid/Kanban)| `KDSHeader.tsx:125` `[VERIFIED IN REPOSITORY]` | None (Client layout) | None | `KdsBoardLayout.kt` `[NOT IMPLEMENTED]` | Compose UI | Toggles between multi-column grid and status Kanban columns. |
| **31**| Card Density Toggles | `KDSHeader.tsx:110` `[VERIFIED IN REPOSITORY]` | None (Client layout) | None | `DensityController.kt` `[NOT IMPLEMENTED]`| Compose UI | Toggles Compact, Normal, and Large card sizes. |
| **32**| Real-Time Search Bar | `KDSHeader.tsx:75` `[VERIFIED IN REPOSITORY]` | None (Client filter) | None | `KdsSearchFilter.kt` `[NOT IMPLEMENTED]` | StateFlow filter | Search by Order ID, Table #, Customer name, or Dish title. |
| **33**| FIFO vs Target Time Sorting | `KDSHeader.tsx:90` `[VERIFIED IN REPOSITORY]` | None (Client sort) | None | `OrderSorter.kt` `[NOT IMPLEMENTED]` | Comparator | Toggles FIFO arrival order vs urgency/target prep time. |
| **34**| Fullscreen Immersive Mode | `KDSHeader.tsx:155` `[VERIFIED IN REPOSITORY]` | N/A (Android Window) | None | `WindowInsetsController` `[NOT IMPLEMENTED]`| AndroidX Core | Hides system status bar and navigation bar. |
| **35**| Screen WakeLock (Always-On) | Incomplete in Web | N/A (Android Window) | None | `FLAG_KEEP_SCREEN_ON` `[NOT IMPLEMENTED]` | Window Manager | Screen stays active continuously during restaurant shift. |
| **36**| Android Lock Task Kiosk Mode | Not present in Web | N/A (Android OS) | None | `KitchenDeviceAdmin` `[NOT IMPLEMENTED]` | Android Enterprise | Pins application to prevent unauthorized exit or tampering. |
| **37**| Offline Room Sync Queue | Incomplete in Web | `[VERIFIED IN REPOSITORY]` Firestore | None | `PendingActionEntity` `[NOT IMPLEMENTED]` | Room SQLite | Taps while offline queue in SQLite and replay upon reconnect. |
| **38**| Master Audio Mute Toggle | `KDSHeader.tsx:140` `[VERIFIED IN REPOSITORY]` | None (Client audio) | None | `MuteAudioButton.kt` `[NOT IMPLEMENTED]` | Audio StateFlow | Master toggle silences all earcons and voice announcements. |
| **39**| Transfer Order Station Action | `KOTCard.tsx:210` `[VERIFIED IN REPOSITORY]` | `[NOT IMPLEMENTED]` | Add `PATCH /transfer-station` | `TransferStationSheet` `[NOT IMPLEMENTED]` | Backend API | Moves ticket items to another prep station. |
| **40**| Order Cancellation & Restocking| `KOTCard.tsx:225` `[VERIFIED IN REPOSITORY]` | `[VERIFIED IN REPOSITORY]` `api/orders/[id]/cancel` | None | `CancelOrderDialog.kt` `[NOT IMPLEMENTED]` | Backend API | Cancels order, restocks inventory, logs cancellation reason. |

---

## 2. PHASED IMPLEMENTATION ROADMAP & ACCEPTANCE GATES

```
┌────────────────────────────────────────────────────────┐
│  PHASE 0: Canonical Data & API Contracts               │
│  - Multi-station KOT schema & print job model          │
│  - Backend dual-path walk-in authorization             │
│  - Atomic item status & inventory ledger API           │
└───────────────────────────┬────────────────────────────┘
                            ▼
┌────────────────────────────────────────────────────────┐
│  PHASE 1: Backend & Web Harmonization                  │
│  - Deploy hardened /api/orders/create                  │
│  - Migrate Web KDS and Waiter array writes to service  │
│  - Verify zero lost updates across concurrent tests    │
└───────────────────────────┬────────────────────────────┘
                            ▼
┌────────────────────────────────────────────────────────┐
│  PHASE 2: Android Kitchen Foundation                   │
│  - Create :kitchen module with targetSdk 36            │
│  - Configure Navigation 3, Compose BOM, Room 2.6.1     │
│  - Implement staff login & tenant resolution           │
└───────────────────────────┬────────────────────────────┘
                            ▼
┌────────────────────────────────────────────────────────┐
│  PHASE 3: Local Data & Real-Time Synchronization       │
│  - Room database, entities & DAOs                      │
│  - Firestore active orders & KOT listeners             │
│  - Durable pending actions queue (restart protected)   │
└───────────────────────────┬────────────────────────────┘
                            ▼
┌────────────────────────────────────────────────────────┐
│  PHASE 4: Kitchen Board & Acoustic Alert Engine        │
│  - Compose Grid/Kanban board, KOT cards, timers        │
│  - SoundPool earcon chimes & Android TTS engine        │
│  - Multi-station filtering & search                    │
└───────────────────────────┬────────────────────────────┘
                            ▼
┌────────────────────────────────────────────────────────┐
│  PHASE 5: Kitchen Operational Workflows                │
│  - Item status actions, bulk actions, chef assignment  │
│  - Walk-in order bottom sheet                          │
│  - Batch prep & KOT history modals                     │
└───────────────────────────┬────────────────────────────┘
                            ▼
┌────────────────────────────────────────────────────────┐
│  PHASE 6: PrintBridge Multi-Station Integration        │
│  - Update PrintBridge listener for printJobs collection│
│  - Multi-station partial printing verification         │
│  - Legitimate reprint attempt tracking                 │
└───────────────────────────┬────────────────────────────┘
                            ▼
┌────────────────────────────────────────────────────────┐
│  PHASE 7: Testing, 16-Hour Burn-In & Release           │
│  - Multi-device concurrency stress test                │
│  - Offline network recovery testing                    │
│  - 16-hour continuous kiosk memory & thermal burn-in   │
│  - Production release keystore signing                 │
└───────────────────────────┘
```

### Phase-by-Phase Acceptance Gates:
- **Phase 0 Gate:** API contract schemas verified; cURL tests confirm zero-trust staff auth.
- **Phase 1 Gate:** Web KDS and Waiter clients updated; automated tests verify no array overwrites.
- **Phase 2 Gate:** `:kitchen` module compiles with zero errors; debug APK launches on tablet.
- **Phase 3 Gate:** Firestore writes appear in Room DB; offline writes persist across force-stops.
- **Phase 4 Gate:** Live orders render with colored timers; incoming orders trigger chime and TTS.
- **Phase 5 Gate:** Staff fires walk-in order from tablet; batch inventory decrements once.
- **Phase 6 Gate:** PrintBridge outputs station-split partial tickets on physical printers.
- **Phase 7 Gate:** App runs continuously for 16 hours with memory usage < 180MB; signed release APK produced.

---

## 3. REMAINING BLOCKERS SUMMARY

1. **Backend API Deployment (Phase 0):** The patch to `api/orders/create.ts` and new endpoints must be implemented before mobile walk-in order integration testing.
2. **Kiosk Enrollment Strategy:** Operator confirmation needed on whether tablets use Android Enterprise Device Owner mode or standard Immersive Sticky Mode.
3. **Printer Station Mapping:** Station names on physical printers in PrintBridge must match canonical station IDs (`TANDOOR`, `CHINESE`, `BEVERAGES`).
