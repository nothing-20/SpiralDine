# SPIRALDINE WAITER — PHASE 0: FEATURE INVENTORY & WEB PARITY AUDIT
## Native Android Waiter Application Discovery & Architectural Foundation

- **Project:** SpiralDine Multi-Tenant Restaurant SaaS Platform
- **Component:** Native Android Waiter Module (`:waiter`)
- **Target Package:** `com.spiraldine.waiter`
- **Audit Date:** November 2026
- **Status:** Phase 0 Discovery Complete — Implementation Gate Closed

---

## 1. Executive Summary

This feature inventory provides a comprehensive, line-by-line discovery of all existing waiter capabilities across the SpiralDine platform. The audit evaluates the current React web application (`src/apps/owner/waiter/`), backend serverless functions (`api/orders/`, `api/payments/`), shared domain models (`src/shared/domain/`), and the proven native Android architecture established in `:kitchen`.

The purpose of this document is to establish the authoritative feature baseline for the forthcoming native Android Waiter app (`:waiter`), identify existing operational anti-patterns in the web implementation that must **not** be carried over to Android, and define the native-first features required for high-velocity front-of-house restaurant operations.

---

## 2. Discovered Web Waiter Source Inventory

| File Path | Size / Lines | Primary Responsibilities |
| :--- | :--- | :--- |
| `src/apps/owner/waiter/useWaiterData.ts` | 179 lines | Real-time Firestore subscriptions for tables, orders, waiter requests, active employees, and menu items. |
| `src/apps/owner/waiter/WaiterMatrix.tsx` | 5,087 lines (247 KB) | Monolithic Waiter Command Center: table occupancy, claiming, order placement, food serving, billing requests, cash settlement, shift handovers, task resolution. |
| `src/apps/owner/waiter/WaiterAssignedTablesPage.tsx` | 2,133 lines (102 KB) | Section-based table grid, active table timers, order creation shortcuts, customer occupancy modals. |
| `src/apps/owner/waiter/WaiterLiveOrdersPage.tsx` | 890 lines (45.6 KB) | Active kitchen order tracking by table, preparation progress bars, item delivery toggling. |
| `src/apps/owner/waiter/WaiterOrderDetailsDrawer.tsx` | 915 lines (45.5 KB) | Slide-out drawer displaying item-by-item breakdown, KOT reprint trigger, customer contact info, prep status timeline. |
| `src/apps/owner/waiter/WaiterAlerts.tsx` | 1,218 lines (59.1 KB) | Multi-tab assistance queue (Water, Bill, Waiter Call), food pickup alerts, resolved history. |
| `src/apps/owner/waiter/WaiterBillingPage.tsx` | 420 lines (20.3 KB) | Table bill calculation, payment mode selection (Cash, Card, UPI), discount override, receipt printing dispatch. |
| `src/apps/owner/waiter/WaiterMenuAvailabilityPage.tsx` | 310 lines (14.3 KB) | Quick 86-ing / item availability toggling for floor staff. |
| `src/apps/owner/waiter/WaiterShiftReportPage.tsx` | 415 lines (19.7 KB) | Waiter shift summary, total orders served, tips collected, handover status. |
| `src/apps/owner/waiter/WaiterPerformancePage.tsx` | 260 lines (12.3 KB) | Table turnaround times, average ticket size, customer ratings. |
| `src/apps/owner/waiter/WaiterTimelinePage.tsx` | 225 lines (10.3 KB) | Chronological audit trail of waiter actions, table transitions, and kitchen updates. |

---

## 3. Detailed Feature Breakdown & Operational Workflows

### 3.1 Table & Section Management
- **Table Status Lifecycle:**
  - `Available` / `empty`: Green badge. Table is clean and ready for seating.
  - `Occupied` / `seated` / `ordering`: Amber badge. Guests seated; awaiting order or browsing digital menu.
  - `Waiting Food` / `PREPARING`: Blue badge. Orders placed and currently preparing across kitchen stations.
  - `Food Ready` / `READY`: Pulsing orange/amber badge. Dishes finished at kitchen pass; awaiting waiter delivery.
  - `Serving` / `dining`: Purple badge. Food served; guests actively dining.
  - `Billing` / `bill_requested`: Red/warning badge. Guest or waiter requested bill; payment pending.
  - `Cleaning` / `cleaning`: Gray badge. Bill settled; table requires sanitization before next party.
  - `Reserved`: Table blocked for upcoming party.
- **Table Claiming & Assignment:**
  - Waiters can "claim" unassigned tables to become the primary server (`assignedWaiterId`, `assignedWaiterName`).
  - Section managers/Captains can bulk-assign tables by section or floor.
  - Auto-assignment kicks in when a waiter creates an order for an unassigned table (`WaiterMatrix.tsx#L1451-L1460`).
- **Occupancy & Seating:**
  - Record guest count (`guestsCount`), customer name (`customerName`), phone (`customerPhone`).
  - Active occupancy timer calculated from `seatedAt` or `occupiedAt`.
  - Color-coded urgency alerts when tables remain in `Ordering` or `Food Ready` beyond SLA thresholds.

### 3.2 Menu Browsing, Search & Customization
- **Catalog Navigation:**
  - Categorized item list (`restaurants/{tenantId}/menu/default/items`) with quick category filters.
  - Instant full-text search by dish name, alias, and dietary tags (Veg, Non-Veg, Vegan, Gluten-Free, Chef Special).
  - Out-of-stock / 86-ed visual indicators (`isAvailable === false`).
- **Item Customization:**
  - Quantity adjustments via numerical steppers.
  - Special preparation instructions / allergy notes per item (`specialInstructions`, `notes`).
  - Kitchen station assignment auto-inferred or manually overridden (`Station`: Grill, Fryer, Salad, Main, Beverage).

### 3.3 Order Creation & Dynamic Linking
- **Dual Order Path:**
  - **New Dining Session:** Initial order creation links to table, sets table status to `occupied`, initiates dining session (`sessionId`).
  - **Supplementary / Add-on Orders:** When an occupied table orders additional items, system attaches `isAdditionalOrder: true`, `primaryOrderId: orderId`, and increments `orderSequence`.
- **Order Calculation & Validation:**
  - Item totals, catalog prices, subtotal, configurable tax (GST/VAT), service charge, and discounts.
  - Web client implements local calculation, but backend API (`/api/orders/create`) performs authoritative recalculation against catalog documents to prevent client-side price tampering.

### 3.4 Kitchen Synchronization & KOT Pipeline
- **KOT Ticket Generation:**
  - On order creation, canonical KOT tickets are written to `/restaurants/{tenantId}/kitchenTickets/{kotId}`.
  - Associated PrintJob documents are dispatched to `/restaurants/{tenantId}/printJobs/{jobId}` for physical kitchen thermal printers.
- **KOT Ticket Reprinting:**
  - Floor waiters can request KOT reprints directly from `WaiterOrderDetailsDrawer.tsx` or `WaiterMatrix.tsx` via `POST /api/orders/[id]/kot/reprint`.
  - Reprint events are marked `isReprint: true` to prevent double-cooking in the kitchen.

### 3.5 Food Serving & Runner Coordination
- **Kitchen Ready Notification:**
  - When chef marks dish `READY` in `:kitchen`, Firestore triggers real-time update in Waiter app.
  - Waiter receives visual banner and auditory alert in `WaiterAlerts.tsx`.
- **Food Delivery Workflow:**
  - Waiter collects food from kitchen pass and brings it to table.
  - Single-item serving: Waiter taps item checkmark -> updates status to `SERVED`.
  - Bulk order serving: Waiter taps "Serve All" -> marks all prepared items `SERVED` and transitions order status to `SERVED`.
  - Auto-transition: When all items for a table are served, the table sub-status advances to `dining`.

### 3.6 Customer Assistance & Service Requests
- **Service Request Types:**
  - `Call Waiter`: Guest requires general service.
  - `Water`: Water pitcher refill requested.
  - `Cutlery`: Extra forks, spoons, napkins.
  - `Bill Request`: Guest ready to pay.
  - `Clean Table`: Request for table clearing.
- **Resolution Tracking:**
  - Waiter claims task -> sets `status: 'in_progress'`, `assignedWaiterId`.
  - Waiter fulfills request -> marks `status: 'resolved'`, records resolution timestamp.

### 3.7 Billing, Split Settlement & Table Release
- **Session Consolidation:**
  - `billingService.getConsolidatedSessionOrder` aggregates all supplementary orders for the dining session.
  - Generates canonical bill document `BILL-{orderId}`.
- **Settlement Modes:**
  - **Cash:** Waiter collects cash at table, enters amount tendered, records change, confirms settlement.
  - **UPI / Dynamic QR:** Displays table-specific dynamic UPI QR code on the waiter's handheld device for guest scanning.
  - **Card:** Waiter processes on handheld POS/EDC terminal and records authorization code.
  - **Split Billing:** Split equally among guests or by item consumption.
- **Table Release:**
  - Upon settlement confirmation, table moves immediately to `Cleaning` status.
  - Waiter or busser marks cleaning complete -> Table returns to `Available` for next seating.

### 3.8 Shift Management & Handover
- **Waiter Shift Lifecycle:**
  - `Start Shift`: Clocks waiter into active duty, records opening timestamp.
  - `Break`: Temporarily pauses assignment; alerts floor manager to reassign active tables.
  - `Shift Handover`: Outgoing waiter requests handover to incoming colleague; transfers active tables with guest balances and pending orders.
  - `End Shift`: Generates shift summary report (orders taken, sales volume, tip ledger).

---

## 4. Web vs Native Android Parity Matrix

| Feature | Existing Web (`src/apps/owner/waiter/`) | Native Android (:waiter) Requirement | Parity Status |
| :--- | :--- | :--- | :--- |
| **Authentication & Role Verification** | React Context (`useAuth`) | Firebase Auth SDK + Staff Token Verification | **Full Parity Required** |
| **Floor Plan / Table Grid** | CSS Grid / Flexbox (`WaiterMatrix.tsx`) | LazyVerticalGrid + Adaptive Tablet Layout | **Native Modernization** |
| **Real-time Table State Sync** | Firestore `onSnapshot` (`useWaiterData.ts`) | Lifecycle-Aware Kotlin Flow + Room Database | **Native Modernization** |
| **Table Claiming & Assignment** | Direct Firestore `updateDoc` | Transactional API / Local Action Queue | **Architectural Fix** |
| **Menu Catalog & Fast Search** | Client-side array filter | Room FTS4 / In-memory StateFlow search | **High-Performance Parity** |
| **Order Creation** | Direct Firestore write + API fallback | `/api/orders/create` via Retrofit + Room Queue | **Security & Reliability Fix** |
| **Item Notes & Station Tagging** | Input fields in order drawer | BottomSheet Dialog with fast chips & presets | **Mobile Ergonomics** |
| **KOT Ticket Reprint** | API call to `/api/orders/[id]/kot/reprint` | API call via `WaiterApiClient` with retry | **Full Parity Required** |
| **Ready-to-Serve Notifications** | Web browser toasts / HTML Audio | Android Notification Manager + SoundPool + TTS | **Native Superiority** |
| **Item-Level & Bulk Serving** | Direct Firestore `updateDoc` | `PATCH /api/orders/[id]/items/...` | **Architectural Fix** |
| **Service Request Queue** | `WaiterAlerts.tsx` tabbed list | Sticky Header List with Swipe-to-Resolve | **Mobile Ergonomics** |
| **Dynamic UPI QR Presentation** | Inline SVG QR (`CanonicalBillModal.tsx`) | Native Canvas / Coil Bitmatrix QR Rendering | **Full Parity Required** |
| **Cash Settlement at Table** | Form modal with manual math | Quick cash denomination keypad + change calc | **Mobile Ergonomics** |
| **Offline Order Taking** | **None** (Fails if Wi-Fi drops) | **Full Offline Queue** (Room + WorkManager) | **Critical Native Upgrade** |
| **Haptic Feedback on Actions** | **None** | Vibrator API on status changes & alerts | **Native Superiority** |

---

## 5. Architectural Deficits in Current Web Implementation

Our line-by-line code audit revealed critical operational and architectural flaws in the web application that must be corrected in the native Android architecture:

1. **Unbounded Firestore Subscriptions (`useWaiterData.ts#L80-L99`):**
   - The web app listens to `restaurants/{tenantId}/orders` with **no query constraints** (`limit` or `where('status', 'in', ...)`).
   - In a busy restaurant doing 300 orders/day, within 30 days the client downloads over 9,000 documents on every launch. This causes extreme battery drain, high memory footprint, and massive Firebase billings.
   - *Android Requirement:* Strictly query active non-terminal orders (`status in ['NEW', 'PREPARING', 'READY', 'SERVED']`) or partition by date (`createdAt >= startOfDay`).
2. **Direct Client-Side Firestore Mutations (`WaiterMatrix.tsx#L1441-L1449`):**
   - Serving food directly calls `updateDoc(orderRef, { status: 'SERVED' })` from the browser. It bypasses backend inventory deduction, fails to update `kitchenTickets` items, and does not check optimistic concurrency locks (`orderVersion`).
   - *Android Requirement:* All status updates must route through `PATCH /api/orders/[id]/items/[itemId]/status` or `bulk-status`, using the local action queue.
3. **No Offline Mutation Queue:**
   - If a waiter steps into a Wi-Fi dead zone (e.g. basement dining room, outdoor patio) and places an order, the web app stalls or fails.
   - *Android Requirement:* All order creations, table status changes, and service resolutions must be stored immediately in local Room database (`pending_waiter_actions`), optimistically updating the UI, and drained in FIFO order by `WaiterActionQueueManager`.
4. **Monolithic UI Component (`WaiterMatrix.tsx` - 5,087 lines):**
   - State, business logic, modals, sound effects, and rendering are combined in one massive file, leading to state inconsistencies and race conditions.
   - *Android Requirement:* Clean MVI architecture with unidirectional data flow (UDF): `WaiterIntent -> WaiterViewModel -> WaiterUiState -> Jetpack Compose UI`.

---

## 6. Conclusion & Gate Verification

The existing web implementation possesses a rich set of operational features covering table management, order taking, kitchen delivery, customer service, and table billing. However, its architectural reliance on unconstrained listeners and direct Firestore writes makes it unsuitable for mobile field use.

The native Android Waiter module (`:waiter`) will achieve **100% functional parity** with the web dashboard while providing **enterprise-grade reliability**: bounded active queries, atomic backend API routing, full offline survivability, and sub-100ms UI responsiveness.
