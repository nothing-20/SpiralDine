# SPIRALDINE WAITER — PHASE 0.5: REVISED MVP ROADMAP & RELEASE SPECIFICATION
## Pragmatic Production-First Scope, Priority Tiers (P0/P1/P2) & Phased Implementation Schedule

- **Project:** SpiralDine Multi-Tenant Restaurant SaaS Platform
- **Component:** Native Android Waiter Module (`:waiter`)
- **Package:** `com.spiraldine.waiter`
- **Scope:** Prioritized feature backlog, deferred risk features, and revised phase schedule
- **Audit Date:** November 2026
- **Status:** Phase 0.5 Architectural Verification Complete — Implementation Gate Closed

---

## 1. Executive Summary

Based on the rigorous security and architectural findings in Parts 1 through 6, the scope of the initial SpiralDine Waiter App release has been refined. 

Features that carry severe data-integrity risks without dedicated multi-document backend transactions—specifically **Table Transfers, Table Merging, Split Billing, and Refunds**—have been **de-scoped from the initial MVP release (P0/P1) and deferred to Phase 2 (P2)** when dedicated serverless endpoints can be implemented safely.

The revised MVP concentrates on delivering an **ultra-reliable, high-velocity handheld order-taking, kitchen-runner, and tableside billing tool**.

---

## 2. Definitive Feature Priority Tiers

```
┌─────────────────────────────────────────────────────────────┐
│                       REVISED MVP TIERS                     │
├─────────────────────────────────────────────────────────────┤
│  P0: CORE OPERATIONAL ENGINE                                │
│  • Staff Auth & Multi-Branch Resolution                     │
│  • Floor Plan & Adaptive Table Grid                         │
│  • Table Claiming (with Concurrency Precondition Lock)      │
│  • Menu Catalog, Search & Dietary Badges                    │
│  • Order Cart, Prep Notes & Station Routing                 │
│  • Order Creation via /api/orders/create (Atomic KOT)       │
│  • Real-Time Kitchen Prep Progress                          │
│  • Food Serving (Single & Bulk Tray Delivery via API)       │
│  • Customer Assistance Queue (Swipe-to-Resolve)             │
├─────────────────────────────────────────────────────────────┤
│  P1: HIGH-VALUE FIELD ENHANCEMENTS                          │
│  • Consolidated Bill Breakdown (All dining rounds)          │
│  • Tableside Cash Settlement & Change Keypad                │
│  • Dynamic UPI QR Display on Handheld Screen                │
│  • Razorpay Online Signature Verification Integration       │
│  • SoundPool Low-Latency Chimes & Hardware Haptics          │
│  • Offline Queue (Room + WorkManager + 30-min TTL)          │
│  • 3-Minute Inactivity PIN Lock (KeyStore-backed UI guard)  │
├─────────────────────────────────────────────────────────────┤
│  P2: DEFERRED TO POST-MVP (Requires Backend Additions)      │
│  • Multi-collection Table Transfer (needs /api/tables/xfer) │
│  • Table Merging                                            │
│  • Fractional Split Invoicing                               │
│  • In-app Shift Handover Workflow                          │
│  • Tableside Digital Tips Entry                             │
│  • Historical Waiter Performance Analytics                  │
└─────────────────────────────────────────────────────────────┘
```

---

## 3. Revised Phased Implementation Plan

### Phase 1: Module Setup, Staff Authentication & Branch Resolution
- **Scope:** Gradle module creation (`:waiter`), Compose BOM, dependencies, `StaffAuthManager`, `TenantResolutionManager`, and login/branch selection UI.
- **Security Invariant:** ID token verification, staff claims verification, encrypted storage for tenant/branch tokens.
- **Verification Gate:** Build passes (`:waiter:assembleDebug`), staff logs in, unauthorized roles rejected.

---

### Phase 2: Room Database, Bounded Sync Engine & Offline Queue
- **Scope:** `WaiterDatabase` with 5 Room entities, `WaiterSyncManager` (strictly bounded Firestore queries), `WaiterApiClient` (Retrofit), and `WaiterActionQueueManager`.
- **Security Invariant:** Actions persist with UUID idempotency keys; 30-minute TTL expiration; payment non-replay rule enforced.
- **Verification Gate:** Room DAO unit tests pass; airplane mode enqueues actions; background drain executes upon reconnect.

---

### Phase 3: Floor Plan, Adaptive Table Matrix & Seating
- **Scope:** `TableGridScreen`, section filter bar (Ground, Patio, VIP), occupancy duration timer, party seating modal.
- **Security Invariant:** Table claiming executes inside `runTransaction` with `assignedWaiterId == null` precondition check. Table cleaning completion decoupled from order payment status.
- **Verification Gate:** Real-time table status updates reflect within < 100ms; race condition test verifies atomic claim rejection.

---

### Phase 4: Menu Catalog, Quick Order Taking & KOT Dispatch
- **Scope:** Category navigation, instant search, dietary tags (Veg/Non-Veg), custom preparation notes, station tagging, order cart.
- **Security Invariant:** All orders submitted via `POST /api/orders/create` with server-side catalog price re-verification and atomic KOT ticket generation.
- **Verification Gate:** Order creates successfully in Firestore; canonical ticket appears in `/kitchenTickets/`; PrintBridge fires print job.

---

### Phase 5: Kitchen Link, Food Serving & Service Alerts
- **Scope:** `LiveOrdersScreen` grouped by table; food ready pulsing alert; single dish serving (`PATCH /api/orders/.../status`); bulk tray serving (`bulk-status`); `ServiceAlertsScreen` with swipe-to-resolve.
- **Security Invariant:** Serving calls pass `ifMatchStatus: "READY"`; SoundPool audio cues fire on alert.
- **Verification Gate:** Marking a dish `READY` in `:kitchen` triggers instant chime on `:waiter`; serving marks item `SERVED` on both order and KOT.

---

### Phase 6: Table Billing, Cash Settlement & UPI Presentation
- **Scope:** `TableBillingBottomSheet`; consolidated dining round breakdown; Cash settlement calculator (tendered/change); Dynamic UPI QR presentation on tablet; manual EDC card reference entry.
- **Security Invariant:** Payment settlement executes via strict Room transaction; payment operations are **never** auto-replayed by background workers on timeout.
- **Verification Gate:** Bill settlement transitions table to `Cleaning` and marks order `COMPLETED` without financial duplication.

---

### Phase 7: R8 Hardening, Inactivity PIN & Production APK
- **Scope:** 3-minute inactivity PIN lock (KeyStore PBKDF2 hash); Room schema export validation; ProGuard/R8 minification rules; release APK generation.
- **Security Invariant:** Zero plaintext credentials; PIN acts strictly as UI lock; R8 passes with zero obfuscation crashes.
- **Verification Gate:** 100% test pass rate across unit tests; production release APK generated (`waiter-prod-release.apk`).

---

## 4. Summary & Project Readiness

The project is now thoroughly de-risked:
1. All unsafe web anti-patterns (flawed table transfers, blind table claims, forced payment statuses on cleaning, and unconstrained queries) have been identified and isolated.
2. The core waiter workflows are **100% aligned with existing, secure serverless backend APIs**.
3. The offline state machine protects financial and operational integrity.
4. The codebase is fully prepared for Phase 1 execution upon user authorization.
