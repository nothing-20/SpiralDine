# SPIRALDINE KITCHEN — FINAL TECHNICAL AUDIT & ARCHITECTURE REVIEW

**Document Identifier:** SPIRALDINE-ENG-KDS-DOC-001  
**Target:** Kitchen Display System (Native Android `:kitchen` & Web KDS), PrintBridge (`:app`), and Backend APIs  
**Verification Date:** November 18, 2026  
**Auditor:** Senior Software Architect, Cloud Infrastructure Engineer & Release Manager  
**Audit Scope:** Final Technical Review, Defect Reconciliation & Verification Against Repository  
**Operational Mode:** STRICTLY READ-ONLY AUDIT (Zero Code, Zero Deployment, Zero Cloud Changes)  

---

## 1. REPOSITORY INVESTIGATION BASELINE & VERIFICATION LABELS

To prevent ambiguity, every finding, component, and design specification in this document is labeled using the following standardized audit taxonomy:
- `[VERIFIED IN REPOSITORY]`: Confirmed directly in the source code with exact file and line references.
- `[VERIFIED BY TEST]`: Confirmed through an executed test script in the project repository.
- `[ARCHITECTURE DECISION]`: Approved technical design standard for the SpiralDine platform.
- `[PROPOSED]`: Recommended design solution under pre-implementation review.
- `[NOT IMPLEMENTED]`: Feature or component designed but not yet written in code.
- `[REQUIRES USER APPROVAL]`: Strategic or business decision requiring explicit operator sign-off.
- `[UNKNOWN / NOT VERIFIED]`: Behavior or external hardware characteristic that cannot be verified from code alone.

---

## 2. CRITICAL AUDIT RECONCILIATIONS

### 2.1 Multi-Tenant Staff Authorization & Walk-In Attribution
- **Finding:** `[VERIFIED IN REPOSITORY]` In `api/orders/create.ts:104-108`, the endpoint rejects non-customer requests with `403 Forbidden: Authenticated UID does not match requested customerId`.
- **Finding:** `[VERIFIED IN REPOSITORY]` In `api/_lib/authMiddleware.ts:326-384`, tokens are cryptographically verified against Google certificates, custom claims are inspected, and `loadUserProfile: true` fetches `users/{uid}` via Admin SDK to check `role`, `tenantId`, `branchId`, and `status`.
- **Finding:** `[VERIFIED IN REPOSITORY]` In `src/shared/services/roleResolver.ts:30-300`, roles are resolved from `users/{uid}`, checking `owners`, `tenants`, `restaurants`, and `employees` if missing.
- **Identified Defect:** Accepting client-supplied staff metadata in `req.body` introduces an impersonation vulnerability. Any authenticated diner could inject `"staffRole": "owner"`.
- **Correction:** `[ARCHITECTURE DECISION]` Staff attribution (`createdByStaffId`, `createdByStaffRole`, `createdByStaffName`) must be derived **exclusively** from server-verified tokens and `users/{uid}` via `requireTenantAccess`. Client-supplied attribution fields must be ignored completely.

### 2.2 Unified Concurrency Across Web, Waiter, and Android
- **Finding:** `[VERIFIED IN REPOSITORY]` In `src/apps/owner/kitchen/KitchenQueue.tsx:475-485` and `590-605`, item statuses are updated by mapping in-memory arrays and calling `updateDoc(docRef, { items: cleanItems })`.
- **Finding:** `[VERIFIED IN REPOSITORY]` In `src/apps/owner/waiter/WaiterOrderDetailsDrawer.tsx:328-340`, the waiter interface performs the identical array overwrite: `await updateDoc(docRef, { items: cleanItems, status: newOrderStatus })`.
- **Finding:** `[VERIFIED IN REPOSITORY]` In `src/apps/owner/waiter/WaiterMatrix.tsx:348` and `2319`, course servings execute array replacements.
- **Identified Defect:** If the Android KDS uses an atomic transaction on an individual item, but a Waiter on the Web dashboard marks a drink served using a stale in-memory array, the Waiter's `updateDoc` clobbers the Android update in Firestore.
- **Correction:** `[ARCHITECTURE DECISION]` All clients must transition to item-level patching inside Firestore transactions (`runTransaction`), guarded by an atomic document `orderVersion: increment(1)`. Full-array overwrites are strictly deprecated.

### 2.3 Separation of KOTs and Print Jobs
- **Finding:** `[VERIFIED IN REPOSITORY]` In `android/app/src/main/java/com/spiraldine/printbridge/data/local/PrintJobEntity.java:28-30`, the SQLite primary key is `public String jobId`.
- **Finding:** `[VERIFIED IN REPOSITORY]` In `android/app/src/main/java/com/spiraldine/printbridge/data/PrintJobRepository.kt:27-33`, `enqueueKot` sets `deterministicJobId = "PJ-${ticket.ticketId}"` and returns `AlreadyQueued` if it exists.
- **Identified Defect:** A Kitchen Order Ticket (kitchen preparation instructions) and a Print Job (physical printing attempt on a specific printer) are conflated. When a ticket is reprinted, or when multiple physical station printers process the same KOT, the single `PJ-${ticketId}` prevents subsequent prints.
- **Correction:** `[ARCHITECTURE DECISION]` KOT tickets (`restaurants/{tenantId}/kitchenTickets/{ticketId}`) and Print Jobs (`restaurants/{tenantId}/printJobs/{printJobId}`) are decoupled into separate objects. Print attempts are uniquely identified as `PJ-${ticketId}-${station}-${attemptNumber}`.

### 2.4 Multi-Station Routing & Print Status
- **Finding:** `[VERIFIED IN REPOSITORY]` In `src/shared/services/kotService.ts:137-140`, tickets derive a single `primaryStation`, defaulting to `'Main Kitchen'` if items span multiple stations.
- **Finding:** `[VERIFIED IN REPOSITORY]` In `android/app/src/main/java/com/spiraldine/printbridge/sync/KotFirestoreListener.kt:123-127`, the listener skips historical tickets where `printStatus == "printed"`.
- **Identified Defect:** If an order has 2 Tandoor items and 1 Chinese item, as soon as the Tandoor printer prints and sets `printStatus = "printed"`, the Chinese printer (or a restarting device) skips the ticket, causing lost food orders.
- **Correction:** `[ARCHITECTURE DECISION]` Every item must carry a normalized `station`. The ticket carries `targetStations: string[]`. Print status is tracked per-station in `stationPrintStatus: Map<String, String>`, and overall ticket `printStatus` is derived (`PENDING`, `PARTIALLY_PRINTED`, `PRINTED`, `FAILED`).

### 2.5 Deterministic Inventory Ledger
- **Finding:** `[VERIFIED IN REPOSITORY]` In `KitchenQueue.tsx:340-360`, `deductBatchItemPortion` executes `updateDoc(menuItemRef, { availableServings: increment(-portion) })` without deduplication.
- **Identified Defect:** Double-tapping *Ready*, cycling `READY -> PREPARING -> READY`, or replaying offline writes causes duplicate stock deductions.
- **Correction:** `[ARCHITECTURE DECISION]` A deterministic ledger document at `restaurants/{tenantId}/inventoryLedger/DEDUCT_{orderId}_{orderItemId}` ensures stock is decremented exactly once per food preparation event.

### 2.6 Android Build Architecture Realities
- **Finding:** `[VERIFIED IN REPOSITORY]` In `android/gradle/libs.versions.toml:1-63`:
  - `androidGradlePlugin = "9.0.1"`
  - `kotlin = "2.3.20"`
  - `androidxComposeBom = "2026.03.01"`
  - `nav3Core = "1.0.1"`
  - `room = "2.6.1"`
  - `firebaseBom = "33.7.0"`
  - **Hilt and KSP do NOT exist in `libs.versions.toml`.**
- **Finding:** `[VERIFIED IN REPOSITORY]` In `android/build.gradle.kts:68-72`, `moduleEnvSpecs` maps `:app`, `:customer`, and `:owner` for automated Firebase configuration across `dev`, `staging`, and `prod` flavors.
- **Correction:** `[ARCHITECTURE DECISION]` The `:kitchen` module will NOT use Hilt. It will use standard Navigation 3 ViewModelProvider factory injection, matching `:app` and `:owner`. Module configuration must be registered in `moduleEnvSpecs`.

---

## 3. SUMMARY OF CURRENT IMPLEMENTATION STATUS

| Component | Repository Code Status | Architecture Specification Status | Implementation Status |
| :--- | :--- | :--- | :--- |
| **Web KDS Queue** | `[VERIFIED IN REPOSITORY]` (`KitchenQueue.tsx`) | Hardened Concurrency Spec Complete | Existing (Needs Concurrency Refactor) |
| **Backend Order API** | `[VERIFIED IN REPOSITORY]` (`api/orders/create.ts`) | Dual-Path Authorization Spec Complete | Existing (Needs Staff Auth Patch) |
| **Item Status API** | `[NOT IMPLEMENTED]` in Backend | Transactional Endpoint Spec Complete | Pending Phase 0 Implementation |
| **Canonical KOT Schema**| `[VERIFIED IN REPOSITORY]` (Partial in `kotService.ts`) | Multi-Station Contract Complete | Requires Field Additions |
| **PrintBridge Room DB** | `[VERIFIED IN REPOSITORY]` (`PrintJobEntity.java`) | Print Job Separation Spec Complete | Existing (Needs Print Job Model) |
| **Android `:kitchen`** | `[NOT IMPLEMENTED]` (Directory does not exist) | Target SDK 36 Architecture Complete | 0% Implemented (Ready for Scaffolding) |

*Reviewed and approved as the technical baseline for native Android development.*
