# SPIRALDINE WAITER — PHASE 0: DEVELOPMENT ROADMAP & IMPLEMENTATION BLUEPRINT
## Phased Implementation Plan, Testing Strategy & Acceptance Criteria for Native Android Waiter App

- **Project:** SpiralDine Multi-Tenant Restaurant SaaS Platform
- **Module:** Native Android Waiter Application (`:waiter`)
- **Package:** `com.spiraldine.waiter`
- **Methodology:** Strict Phased Implementation with Independent Verification Gates
- **Audit Date:** November 2026
- **Status:** Phase 0 Discovery Complete — Implementation Gate Closed

---

## 1. Executive Roadmap Overview

Building upon the successful architecture of `:kitchen` and the comprehensive Phase 0 discovery, the native Android Waiter app (`:waiter`) will be developed across **7 rigorous, sequential phases**.

Each phase contains explicit engineering deliverables, offline resilience requirements, and hard acceptance gates. No subsequent phase will commence until the preceding phase passes all unit tests, security audits, and architectural inspections.

```mermaid
flowchart TD
    P0[Phase 0: Complete Audit & Discovery] --> P1[Phase 1: Module Setup, Auth & Multi-Branch Resolution]
    P1 --> P2[Phase 2: Room DB, Sync Engine & Offline Action Queue]
    P2 --> P3[Phase 3: Floor Plan, Table Matrix & Seating Lifecycle]
    P3 --> P4[Phase 4: Menu Browsing, Quick Order Taking & KOT Creation]
    P4 --> P5[Phase 5: Kitchen Sync, Food Serving & Service Alerts]
    P5 --> P6[Phase 6: Table Billing, Split Payments & Table Release]
    P6 --> P7[Phase 7: Shift Handovers, R8 Hardening & Release Packaging]
```

---

## 2. Phase-by-Phase Implementation Specifications

### Phase 1: Module Initialization, Staff Authentication & Branch Resolution
- **Goals:** Establish the native `:waiter` Gradle module, configure dependencies, implement secure staff login, and resolve multi-tenant / branch contexts.
- **Key Deliverables:**
  1. Add `include(":waiter")` to `android/settings.gradle.kts`.
  2. Author `android/waiter/build.gradle.kts` matching `:kitchen` standards (minSdk 24, compileSdk 36, Compose BOM, Room, Retrofit, Firebase BOM).
  3. Implement `SpiralDineWaiterApplication.kt` and `MainActivity.kt`.
  4. Implement `StaffAuthManager.kt`: Firebase Auth sign-in, token retrieval, role verification (`waiter`, `captain`, `manager`, `owner`).
  5. Implement `TenantResolutionManager.kt`: Pin `tenantId`, branch resolution, encrypted preferences storage.
  6. Compose UI: `StaffLoginScreen.kt`, `BranchSelectionScreen.kt`, `UnauthorizedScreen.kt`.
- **Acceptance Gate:**
  - Clean Gradle sync with zero dependency conflicts.
  - Staff login authenticates successfully against Firebase Auth.
  - Non-staff users are rejected and routed to `UnauthorizedScreen`.

---

### Phase 2: Local Database (Room), Sync Engine & Offline Action Queue
- **Goals:** Build the offline-first foundation with Room local persistence, bounded Firestore listeners, and an auto-draining action queue.
- **Key Deliverables:**
  1. `WaiterDatabase.kt`: Room database with schema export configured.
  2. Entities & DAOs:
     - `WaiterTableEntity` & `WaiterTableDao`
     - `WaiterOrderEntity` & `WaiterOrderDao`
     - `WaiterOrderItemEntity` & `WaiterOrderItemDao`
     - `WaiterServiceRequestEntity` & `WaiterServiceRequestDao`
     - `PendingWaiterActionEntity` & `PendingWaiterActionDao`
  3. `WaiterSyncManager.kt`: Bounded Firestore listeners (`orders` where status in active set, `tables`, `waiterRequests`) emitting StateFlows and upserting into Room.
  4. `WaiterApiClient.kt`: Retrofit client for `/api/orders/...`.
  5. `WaiterActionQueueManager.kt`: Local queue draining with exponential backoff and WorkManager integration (`WaiterSyncWorker.kt`).
  6. `WaiterRepository.kt`: Coordinates Room and Network as the Single Source of Truth.
- **Acceptance Gate:**
  - 100% of Room DAO operations covered by unit tests.
  - Airplane mode simulation: Enqueued actions persist in Room and automatically drain via `WaiterSyncWorker` once network resumes.

---

### Phase 3: Floor Plan, Table Matrix & Seating Lifecycle
- **Goals:** Build the primary handheld floor plan interface allowing waiters to view table statuses, claim tables, seat guests, and track dining duration.
- **Key Deliverables:**
  1. `TableGridScreen.kt` & `TableCard.kt`: Adaptive Compose grid displaying table status colors (Available, Occupied, Food Ready, Billing, Cleaning).
  2. Section filtering bar (Ground Floor, Patio, VIP).
  3. Occupancy duration timer (e.g., "Seated 42m ago").
  4. Table actions bottom sheet:
     - Claim / Unclaim Table (`runTransaction` on `/tables/{id}`).
     - Seat Party (guest count, customer name, mobile).
     - Move / Merge Tables.
     - Manual Status Override (Cleaning -> Available).
- **Acceptance Gate:**
  - Table status changes in Firestore reflect on Android within < 100ms.
  - Race condition test: Two tablets claiming the same table resolve cleanly with atomic feedback.

---

### Phase 4: Menu Browsing, Quick Order Taking & KOT Creation
- **Goals:** Build a fast handheld order-taking experience with search, dietary filters, custom preparation notes, and atomic backend order submission.
- **Key Deliverables:**
  1. `TableOrderBottomSheet.kt`: Full-height interactive order pad.
  2. Menu catalog integration: Fast category chips, dish search, vegetarian/non-veg tags, 86-ed / out-of-stock badges.
  3. Order cart: Numerical quantity steppers, special kitchen notes ("Extra crispy", "No garlic"), station assignment.
  4. Supplementary order support: Automatically links to existing `sessionId` or `primaryOrderId`.
  5. API Order Submission: Calls `POST /api/orders/create` with `idempotencyKey` and optimistic local state.
- **Acceptance Gate:**
  - Submitting an order creates the order document, generates the canonical KOT in `/kitchenTickets/`, and triggers PrintBridge print job.
  - Zero client-side price calculation vulnerabilities (server recalculates catalog prices).

---

### Phase 5: Kitchen Synchronization, Food Serving & Service Alerts
- **Goals:** Coordinate runner delivery from kitchen pass to table and provide instant response to customer assistance calls.
- **Key Deliverables:**
  1. `LiveOrdersScreen.kt`: Orders grouped by table, highlighting dishes marked `READY` in `:kitchen`.
  2. SoundPool Audio Engine (`WaiterSoundManager.kt`): High-clarity chimes for "Food Ready" and "Service Call".
  3. Tactile Feedback: Hardware haptic vibrations on alert triggers.
  4. Food Delivery Execution:
     - Single dish serving: Calls `PATCH /api/orders/[id]/items/[itemId]/status` (`READY -> SERVED`).
     - Tray delivery: Calls `PATCH /api/orders/[id]/items/bulk-status`.
  5. `ServiceAlertsScreen.kt`: Assistance requests (Water, Bill, Call Waiter) with swipe-to-resolve gesture.
- **Acceptance Gate:**
  - Marking a dish `READY` in `:kitchen` triggers auditory chime and visual highlight on `:waiter` within 500ms.
  - Bulk serving updates both order document and kitchen ticket document atomically.

---

### Phase 6: Table Billing, Split Payments & Table Release
- **Goals:** Enable tableside bill presentation, dynamic UPI QR scanning, cash collection, and automatic table release.
- **Key Deliverables:**
  1. `TableBillingBottomSheet.kt`: Consolidated bill breakdown (all rounds of starters, mains, drinks).
  2. Tax and service charge transparent breakdown.
  3. Payment Modes:
     - **Dynamic UPI QR:** Generates and renders live payment QR code on the tablet for guest mobile scanning.
     - **Cash Calculator:** Quick-tender buttons (₹500, ₹1000, ₹2000), change calculator.
     - **Card / POS:** EDC authorization code entry.
     - **Split Bill:** Equal split among seated guests.
  4. Settle Bill & Release: Atomically marks bill paid, marks order `COMPLETED`, transitions table to `Cleaning`.
- **Acceptance Gate:**
  - Settlement confirms payment, releases table to cleaning, and logs transaction reference.
  - Double settlement prevention: Idempotent lock prevents charging a settled bill twice.

---

### Phase 7: Shift Management, R8 Hardening & Release Packaging
- **Goals:** Complete shift handover workflows, performance optimizations, ProGuard/R8 minification, and generate production release artifacts.
- **Key Deliverables:**
  1. `ShiftProfileScreen.kt`: Waiter shift clock-in, break toggle, shift handover to colleague, tip summary.
  2. Room schema export validation and automated migration tests.
  3. R8 / ProGuard rules (`proguard-rules.pro`) protecting Room entities, Retrofit DTOs, and Firebase models.
  4. Unit test suite covering ViewModels, Repositories, and Sync Manager.
  5. Production release APK generation (`waiter-prod-release.apk`).
- **Acceptance Gate:**
  - 100% test pass rate across all unit and integration tests.
  - Release APK compiles with R8 minification enabled and zero obfuscation crashes.

---

## 3. Project Milestones & Verification Protocol

| Milestone | Deliverables | Verification Command / Gate |
| :--- | :--- | :--- |
| **M1: Foundation** | Module, Auth, Branch Resolution | `./gradlew :waiter:assembleDebug` |
| **M2: Data & Sync** | Room DB, Sync Manager, Action Queue | `./gradlew :waiter:testDebugUnitTest` |
| **M3: Tables** | Floor Plan, Table Grid, Claiming | Interactive tablet UI verification |
| **M4: Ordering** | Menu Catalog, Cart, API Submission | End-to-end KOT dispatch verification |
| **M5: Serving** | Kitchen Link, Bulk Serve, Alerts | Live sync with `:kitchen` module |
| **M6: Billing** | Session Consolidation, UPI QR, Settle | Payment reconciliation audit |
| **M7: Release** | Shift Handover, R8, Signed Release | `./gradlew :waiter:assembleProdRelease` |
