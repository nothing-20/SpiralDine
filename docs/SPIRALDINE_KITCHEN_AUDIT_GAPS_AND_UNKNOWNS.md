# SPIRALDINE KITCHEN DASHBOARD: AUDIT GAPS, RISKS & UNKNOWNS

**Document Version:** 1.0.0  
**Audit Date:** November 18, 2026  
**Auditor Roles:** Principal Systems Architect, Site Reliability Engineer, Mobile Security Auditor  
**Scope:** Documenting every technical gap, unverified edge case, concurrency hazard, and future architectural risk identified during the Kitchen Dashboard investigation.

---

## 1. INVENTORY OF AUDIT GAPS & UNRESOLVED ITEMS

Total Unresolved / Under-Construction Items Identified: **5**

---

### GAP-01: Under-Construction Kitchen Settings Console
- **Source File:** `src/apps/owner/kitchen/KitchenSettingsPage.tsx:40-70`
- **Current State:** The web application displays an amber *"Settings Module — Coming Soon"* banner with 6 disabled card tiles (Display Settings, SLA Targets, Notification Preferences, Station Configuration, Shift Rules, Capacity Settings).
- **Technical Reality:** The underlying business rules are currently hardcoded in source files:
  - Default stations (`DEFAULT_STATIONS`) in `kitchenService.ts:16-22`.
  - Default SLA preparation threshold (15 minutes for order, 12 minutes for items) in `KitchenQueue.tsx:285` and `kitchenMetrics.ts:60`.
  - Station inferencing regex keywords in `kitchenService.ts:300-320`.
- **Next Investigation & Decision Required:** Determine whether the Android native application should implement dynamic settings stored in `restaurants/{tenantId}/settings/kitchen`, or replicate the current hardcoded defaults while exposing local tablet display preferences (e.g. font scale, audio volume).

---

### GAP-02: Concurrent Item-Level Updates Race Hazard
- **Source File:** `src/apps/owner/kitchen/KitchenQueue.tsx:475-485`
- **Current State:** When a chef marks an individual item as `PREPARING` or `READY`, `handleItemStatusUpdate` mutates the in-memory array `targetOrder.items` and calls `updateDoc(docRef, { items: cleanItems })`.
- **Concurrency Hazard:** If Chef A at the Tandoor station marks *Paneer Tikka* `READY` at the exact same millisecond that Chef B at the Chinese station marks *Hakka Noodles* `PREPARING`, the two separate `updateDoc` calls will overwrite each other's `items` array depending on network arrival order, resulting in lost item state updates.
- **Next Investigation & Recommended Resolution:** Refactor item updates in native Android to use Firestore Transactions (`runTransaction`), or serialize individual item updates to subdocuments/subcollections where each line item is mutated independently.

---

### GAP-03: Client Direct Write in Walk-In Order Modal Under P0-B Hardening
- **Source File:** `src/apps/owner/kitchen/WalkInOrderModal.tsx:90-120`
- **Current State:** Creating a walk-in counter order executes `setDoc()` directly from the frontend client to `restaurants/{tenantId}/orders/{orderId}`.
- **Security Vulnerability:** Upcoming **P0-B** Firestore security rules will restrict order creation strictly to Admin SDK serverless endpoints to prevent client price tampering. Once P0-B is deployed, `WalkInOrderModal` will fail with `403 PERMISSION_DENIED`.
- **Recommended Resolution:** In the native Android Kitchen application, route walk-in order creation through the backend serverless API (`/api/orders/create`) using an authorized staff bearer token.

---

### GAP-04: Thermal PrintBridge Android-to-Android Inter-Process Communication (IPC)
- **Source File:** `src/shared/services/kotPrintService.ts:10-50`
- **Current State:** On the Web, KOT printing writes a document to `restaurants/{tenantId}/kitchenTickets/{id}` with `printStatus = 'unprinted'` and calls the browser print dialog or triggers PrintBridge.
- **Android Challenge:** In a physical kitchen, the Android Kitchen KDS tablet must instruct the Android PrintBridge tablet (or local Bluetooth printer) to print the physical ticket.
- **Next Investigation Required:**
  - Option 1 (Cloud-based): Kitchen app writes to `restaurants/{tenantId}/kitchenTickets`, and PrintBridge's existing background listener detects and prints it automatically (Zero IPC required).
  - Option 2 (Local IPC): Use an Android `BoundService` with AIDL or an Intent broadcast for zero-latency local printing if both apps run on the same terminal.
  - *Recommendation:* Option 1 is already fully compatible with the existing architecture.

---

### GAP-05: Offline Synchronization & Duplicate Inventory Deductions
- **Source File:** `src/apps/owner/kitchen/KitchenQueue.tsx:340-360`
- **Current State:** When an item is marked `READY`, `deductBatchItemPortion` executes an immediate `updateDoc` on `restaurants/{tenantId}/menu/default/items/{id}` reducing `availableServings`.
- **Offline Risk:** If a commercial kitchen experiences a 5-minute Wi-Fi outage and kitchen staff marks 10 dishes ready while offline, Firestore queues the writes. If the chef repeatedly taps or toggles items during reconnection, duplicate stock decrements or negative stock values could occur.
- **Recommended Resolution:** Implement a transactional idempotency guard using `orderItemId` in `preparedBatchesHistory` to ensure each batch portion is deducted strictly once.

---

## 2. SUMMARY OF AUDIT COMPLETION METRICS

| Metric Name | Value | Description |
| :--- | :---: | :--- |
| **Total Relevant Files Inspected** | **31** | All files in `src/apps/owner/kitchen/`, shared services, layouts, routes, and utilities. |
| **Total Functions Traced** | **68** | Handlers, queries, pure calculations, formatters, and service methods. |
| **Total Screens & Routes Found** | **8** | 8 registered routes in `AppRoutes.tsx` + 6 inner KDS tab views. |
| **Total UI Controls Inventoried** | **48** | Buttons, pills, checkboxes, modal steppers, search fields, and switches. |
| **Total Workflows Documented** | **14** | Item prep, bulk firing, course sequencing, walk-ins, 86ing, batching, recalls, thermal printing. |
| **Total Firestore Queries Mapped** | **10** | Document and collection snapshot streams and one-shot fetches. |
| **Total Firestore Writes Mapped** | **16** | Document sets, updates, atomic batch operations, and array appends. |
| **Total API Endpoints Mapped** | **4** | Serverless order creation, KOT printing, and notification queues. |
| **Total Roles & Permissions Documented** | **7** | Owner, Admin, Manager, Kitchen, Waiter, Cashier, Customer. |
| **Total Features in Parity Matrix** | **40** | Granular web features mapped to native Android components. |
| **Total Unresolved Gaps & Unknowns** | **5** | All 5 gaps cataloged with root cause and recommended remediation. |
