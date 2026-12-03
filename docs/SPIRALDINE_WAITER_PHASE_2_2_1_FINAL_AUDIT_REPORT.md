# SPIRALDINE WAITER — PHASE 2.2.1 FINAL AUDIT REPORT
## Comprehensive Security, Architecture, Session Lifecycle, and Integration Verification

**Module:** `:waiter` (`com.spiraldine.waiter`)  
**Backend:** Vercel Serverless Functions (`api/waiter/*`, `api/_lib/*`)  
**Platform:** Firebase Authentication, Cloud Firestore, Android Jetpack Compose, Room Persistence  
**Audit Phase:** 2.2.1 (Post Phase 2.2 Floor Plan UI)  
**Date:** November 19, 2026  
**Auditor:** Principal Software Architect, Senior Android Engineer, Firebase Security Engineer, Independent Code Auditor  
**Audit Scope:** Full source-code, security architecture, and automated test audit (AUDIT ONLY — NO IMPLEMENTATION)

---

## SECTION A: FILES INSPECTED

The following source files, configuration manifests, backend endpoints, and test suites were forensically inspected:

### 1. Android Native Waiter Source Code (`:waiter`)
- [MainActivity.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/main/java/com/spiraldine/waiter/MainActivity.kt) — Frame-0 `FLAG_SECURE`, session state orchestration, inactivity timer, Compose root, `handleSignOut()` cache eviction.
- [SessionManager.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/main/java/com/spiraldine/waiter/data/session/SessionManager.kt) — Centralized session state machine, real-time `/users/{uid}` Firestore snapshot monitoring, profile binding, logout teardown.
- [InactivityPinLockManager.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/main/java/com/spiraldine/waiter/data/session/InactivityPinLockManager.kt) — Pure state machine and reactive manager for 4-digit PIN screen lock, salt generation, SHA-256 hashing, attempt limits.
- [PinLockScreen.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/main/java/com/spiraldine/waiter/ui/pin/PinLockScreen.kt) — Keypad overlay, lock badge, account switch trigger.
- [TenantResolutionManager.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/main/java/com/spiraldine/waiter/data/tenant/TenantResolutionManager.kt) — Server-validated profile resolution from `/users/{uid}`, tenant verification, single vs multi-branch resolution.
- [StaffAuthManager.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/main/java/com/spiraldine/waiter/data/auth/StaffAuthManager.kt) — Firebase Authentication client, credential verification, signout.
- [RoleValidator.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/main/java/com/spiraldine/waiter/data/auth/RoleValidator.kt) — Canonical role gate (`waiter`).
- [WaiterModels.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/main/java/com/spiraldine/waiter/data/model/WaiterModels.kt) — `WaiterUserProfile`, `TenantResolutionState`, `SessionState`, `InactivityLockState`, `BranchInfo`.
- [WaiterTable.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/main/java/com/spiraldine/waiter/data/model/WaiterTable.kt) — Canonical `WaiterTable` domain model, `TableStatus` (fail-closed enum), `TableSubStatus`, `TableDetails`.
- [TableParser.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/main/java/com/spiraldine/waiter/data/model/TableParser.kt) — Fail-closed JSON parser for table list and table details.
- [WaiterDatabase.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/main/java/com/spiraldine/waiter/data/local/db/WaiterDatabase.kt) — Room database definition (version 1, `exportSchema = false`).
- [WaiterDatabaseProvider.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/main/java/com/spiraldine/waiter/data/local/db/WaiterDatabaseProvider.kt) — Thread-safe Room singleton; verification of non-destructive migration config.
- [WaiterTableEntity.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/main/java/com/spiraldine/waiter/data/local/entity/WaiterTableEntity.kt) — Room entity with composite primary key `[tenantId, branchId, id]`, `toDomainModel()`, and fail-closed `toEntity()`.
- [WaiterTableDao.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/main/java/com/spiraldine/waiter/data/local/dao/WaiterTableDao.kt) — Scoped DAO queries and atomic `@Transaction suspend fun syncBranchTables(..., isAuthoritativeComplete: Boolean)`.
- [WaiterTableLocalDataSource.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/main/java/com/spiraldine/waiter/data/datasource/WaiterTableLocalDataSource.kt) — Encapsulates DAO calls and enforces caller-verified snapshot completeness.
- [WaiterTableRemoteDataSource.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/main/java/com/spiraldine/waiter/data/datasource/WaiterTableRemoteDataSource.kt) — Network data source invoking authenticated backend REST endpoints; snapshot completeness validation.
- [WaiterTableRepositoryImpl.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/main/java/com/spiraldine/waiter/data/repository/WaiterTableRepositoryImpl.kt) — Repository coordinator with mutex synchronization and offline cache preservation.
- [FloorPlanScreen.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/main/java/com/spiraldine/waiter/ui/floorplan/FloorPlanScreen.kt) — Main Compose floor plan screen, adaptive grid, offline & sync error banners.
- [FloorPlanViewModel.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/main/java/com/spiraldine/waiter/ui/floorplan/FloorPlanViewModel.kt) — ViewModel observing Room flow, managing floor/section filters, pull-to-refresh sync.
- [TableCard.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/main/java/com/spiraldine/waiter/ui/floorplan/TableCard.kt) — Visual table card component with PII/financial exclusion and unverified capacity alerts.
- [TableDetailsBottomSheet.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/main/java/com/spiraldine/waiter/ui/floorplan/TableDetailsBottomSheet.kt) — Read-only modal bottom sheet previewing structural table details.
- [TableStatusBadge.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/main/java/com/spiraldine/waiter/ui/floorplan/TableStatusBadge.kt) — Semantic badges for table statuses.
- [FloorSelector.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/main/java/com/spiraldine/waiter/ui/floorplan/FloorSelector.kt) — Floor navigation pill selector.
- [FloorSectionTabs.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/main/java/com/spiraldine/waiter/ui/floorplan/FloorSectionTabs.kt) — Section filter chips scoped to current floor.
- [android/waiter/build.gradle.kts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/build.gradle.kts) — Android Gradle configuration, dependencies, test options.

### 2. Backend & Security Infrastructure
- [api/waiter/tables/index.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/waiter/tables/index.ts) — Serverless endpoint returning sanitized structural table records.
- [api/waiter/tables/details.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/waiter/tables/details.ts) — Serverless endpoint returning authorized single-table operational details.
- [api/_lib/waiterAuthMiddleware.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/waiterAuthMiddleware.ts) — Waiter authentication middleware enforcing live `/users/{uid}` lookup, canonical role validation, status verification, tenant and branch authorization.
- [api/_lib/authMiddleware.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/authMiddleware.ts) — Core token extraction, signature verification, role normalization.
- [firestore.rules](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/firestore.rules) — Production Firestore security rules.

### 3. Automated Test Suites
- [android/waiter/src/test/java/com/spiraldine/waiter/ui/FloorPlanViewModelTest.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/test/java/com/spiraldine/waiter/ui/FloorPlanViewModelTest.kt) (14 unit tests)
- [android/waiter/src/test/java/com/spiraldine/waiter/repository/WaiterTableRepositoryTest.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/test/java/com/spiraldine/waiter/repository/WaiterTableRepositoryTest.kt) (14 unit tests)
- [android/waiter/src/test/java/com/spiraldine/waiter/table/TableParserTest.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/test/java/com/spiraldine/waiter/table/TableParserTest.kt) (9 unit tests)
- [android/waiter/src/test/java/com/spiraldine/waiter/pin/PinLockStateMachineTest.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/test/java/com/spiraldine/waiter/pin/PinLockStateMachineTest.kt) (8 unit tests)
- [android/waiter/src/test/java/com/spiraldine/waiter/auth/RoleValidatorTest.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/test/java/com/spiraldine/waiter/auth/RoleValidatorTest.kt) (7 unit tests)
- [android/waiter/src/test/java/com/spiraldine/waiter/local/RoomDatabaseTest.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/test/java/com/spiraldine/waiter/local/RoomDatabaseTest.kt) (7 unit tests)
- [android/waiter/src/test/java/com/spiraldine/waiter/table/TableRepositoryTest.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/test/java/com/spiraldine/waiter/table/TableRepositoryTest.kt) (7 unit tests)
- [android/waiter/src/test/java/com/spiraldine/waiter/tenant/TenantResolverTest.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/test/java/com/spiraldine/waiter/tenant/TenantResolverTest.kt) (7 unit tests)
- [android/waiter/src/test/java/com/spiraldine/waiter/session/SessionManagerTest.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/test/java/com/spiraldine/waiter/session/SessionManagerTest.kt) (6 unit tests)
- [scripts/test-waiter-security-foundation.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/scripts/test-waiter-security-foundation.ts) (16 security tests)

---

## SECTION B: VERIFIED SECURITY ARCHITECTURE

### 1. Zero Direct Firestore Reads / Zero Direct Firestore Writes
- **Architectural Fact:** In `firestore.rules` (lines 541–542), the root collection `/tables/{tableId}` specifies `allow read: if true;` to accommodate public customer QR ordering and web POS displays. These documents contain customer phone numbers (`customerPhone`) and live order revenue totals (`currentOrderTotal`).
- **Audit Verification:** The native Android Waiter module (`:waiter`) **NEVER** executes direct Firestore listeners or queries against `/tables` or `/restaurants/{tenantId}/tables`.
- **Data Flow:** All dining floor data is obtained strictly via HTTP `GET` from `/api/waiter/tables` using `AuthenticatedApiClient`. The backend serverless endpoint executes as Firebase Admin SDK, strips all PII and financial fields, and applies strict branch filtering before serialization.

### 2. Multi-Tier Authorization Pipeline
1. **Bearer Token Signature Verification:** Validates Google RS256 signature and token expiry (`exp`).
2. **Live Authoritative User Profile Lookup:** Fetches `/users/{uid}` via Admin SDK on every single request. Reject missing (`403 USER_NOT_FOUND`) and inactive accounts (`403 USER_INACTIVE`).
3. **Canonical Role Validation:** Maps role aliases to canonical `waiter` (or `manager`/`owner`). Non-waiter roles are rejected (`403 INSUFFICIENT_ROLE`).
4. **Tenant Membership Validation:** Verifies that caller's tenant matches the restaurant. Cross-tenant queries are rejected (`403 TENANT_ACCESS_DENIED`).
5. **Branch Assignment Validation:** Resolves single-branch, multi-branch, or universal access (`*`/`all`). Unassigned branch requests are rejected (`403 BRANCH_ACCESS_DENIED`).

---

## SECTION C: TENANT AND BRANCH ISOLATION FINDINGS

| Requirement | Status | Evidence / File & Function | Verification Detail |
|---|---|---|---|
| **1. Identity Source** | **VERIFIED** | `TenantResolutionManager.resolveStaffTenant()` & `waiterAuthMiddleware.ts` | Identity, tenantId, and branchId originate exclusively from `/users/{firebaseAuthUid}`. Subcollections are ignored. |
| **2. Missing Tenant ID** | **VERIFIED** | `TenantResolutionManager.kt:90` & `waiterAuthMiddleware.ts:258` | Profile lacking tenantId fails closed with `TenantResolutionState.Unauthorized` / `403 TENANT_ACCESS_DENIED`. |
| **3. Missing Branch ID** | **VERIFIED** | `WaiterTableEntity.toEntity():95` & `TenantResolutionManager.kt:148` | `toEntity()` executes `require(!branchId.isNullOrBlank())`. Unassigned branch triggers `BranchSelectionRequired` or fails closed. |
| **4. Cross-Tenant / Cross-Branch Records** | **VERIFIED** | `WaiterTableEntity.toEntity():92,98` & `WaiterTableRemoteDataSource.kt:59,65` | Mismatched tenant or branch causes `fetchBranchSnapshot` to fail with `SecurityException` and causes `toEntity()` to throw `IllegalArgumentException`. |
| **5. Backend Independent Validation** | **VERIFIED** | `api/waiter/tables/index.ts:71` & `api/_lib/waiterAuthMiddleware.ts:269` | Backend validates target tenant and target branch against caller's live profile, completely independent of client assertions. |
| **6. No Sole Client Filtering** | **VERIFIED** | `api/waiter/tables/index.ts:86-93` | Server strips cross-branch records before returning response (`continue` on branch mismatch). Client-side Room DAO applies defense-in-depth SQL filtering. |
| **7. No Direct Sensitive Firestore Read** | **VERIFIED** | Entire `:waiter` codebase | Zero Firestore references to `tables` in `:waiter`. Only `/users/{uid}` snapshot listener is attached for staff account status monitoring. |
| **8. No API Cross-Branch Exposure** | **VERIFIED** | `api/waiter/tables/index.ts:88` & `api/waiter/tables/details.ts:86-103` | `index.ts` strictly excludes cross-branch tables; `details.ts` returns `403 BRANCH_ACCESS_DENIED` if a waiter requests a table from another branch. |
| **9. Multi-Branch Access** | **VERIFIED** | `TenantResolutionManager.kt:152` & `BranchSelectionScreen.kt` | Multi-branch staff members are presented with `BranchSelectionScreen` to select an authorized branch. Branch is verified against `branchAssignments`. |

---

## SECTION D: BACKEND READ AUTHORIZATION FINDINGS

### 1. Structural Endpoint: `GET /api/waiter/tables`
- **Authentication:** Enforces `requireActiveWaiterContext(req, { targetTenantId, targetBranchId })`.
- **Data Minimization:** Explicitly sanitizes every table record into `StructuralTableResponse`:
  - `customerPhone`: Excluded (omitted from interface and payload).
  - `customerName`: Excluded from list response.
  - `currentOrderTotal`: Excluded (omitted from interface and payload).
  - `activeOrderId`: Transformed into boolean `hasActiveOrder`.
  - `seatingCapacity`: Coerced via `Math.max(0, capacity)` with `isCapacityUnverified` indicator.
  - Archived/Disabled: Filtered out server-side (`continue`).
- **Response Shape:** Returns `{ success: true, tenantId, branchId, count, tables, timestamp }`.

### 2. Operational Endpoint: `GET /api/waiter/tables/details`
- **Authentication:** Enforces `requireActiveWaiterContext(req, { targetTenantId })`.
- **Branch Gate:** If caller is not `super_admin` or `owner`, verifies `tableBranchId` against `ctx.assignedBranchIds`. Fails with `403 BRANCH_ACCESS_DENIED` on mismatch.
- **Table Lookup:** Verifies table existence. Fails with `404 TABLE_NOT_FOUND` if missing.
- **Read-Only Invariant:** Strictly idempotent `GET` handler. Zero mutation logic exists.

---

## SECTION E: ROOM DATABASE AND MIGRATION FINDINGS

### 1. Room Schema & Composite Primary Key
- **Entity:** `WaiterTableEntity` table `waiter_tables`.
- **Primary Key:** Composite `["tenantId", "branchId", "id"]`.
- **Significance:** Two branches or tenants with identical table IDs (e.g. `"tbl_1"`) can NEVER collide or overwrite each other in SQLite.
- **Indices:** Verified on `["tenantId", "branchId"]`, `["tenantId", "branchId", "status"]`, and `["tenantId", "branchId", "floor"]`.

### 2. Authoritative Snapshot Synchronization (`WaiterTableDao.syncBranchTables`)
- **Parameter Non-Negotiable:** `isAuthoritativeComplete: Boolean` has **NO default value**. Callers must explicitly specify completeness.
- **Incomplete / Malformed Snapshot Handling:**
  - If `isAuthoritativeComplete == false`, the DAO executes `upsertTables(tables)` for valid records and **STRICTLY FORBIDS** `deleteStaleTables` or `clearBranchCache`.
  - Existing cached records are preserved.
- **Authoritative Complete Snapshot Handling:**
  - If `tables.isEmpty()`, calls `clearBranchCache(tenantId, branchId)` (verified empty branch).
  - If non-empty, calls `upsertTables(tables)` followed by `deleteStaleTables(tenantId, branchId, activeIds)`.

### 3. Migration Configuration & Pre-Upgrade Architecture
- **Destructive Fallback:** `WaiterDatabaseProvider.kt` has **NO** `fallbackToDestructiveMigration()` or `fallbackToDestructiveMigrationOnDowngrade()`. Uncontrolled database drops are prevented.
- **Current Version:** `version = 1`.
- **Schema Export Finding (Medium Severity):** `WaiterDatabase.kt` defines `exportSchema = false`.
  - *Observation:* AGP 9.0 annotation processor currently builds without Room schema export.
  - *Requirement for Schema Upgrades:* Before migrating to version 2 in future phases, `exportSchema` must be set to `true`, `room.schemaLocation` configured in `build.gradle.kts`, and Room `MigrationTestHelper` tests implemented.

---

## SECTION F: SESSION, LOGOUT AND OFFLINE FINDINGS

### 1. Nine Core Lifecycle Scenarios

| Scenario | Component / Flow | Verified Behaviour | Data Retention / Visibility Outcome |
|---|---|---|---|
| **1. Normal Logout** | `MainActivity.handleSignOut()` -> `SessionManager.logout()` | Clears Room table `waiter_tables` via `db.tableDao().clearAll()`. Shuts down Firestore listener, nulls `activeProfile`, resets PIN lock, signs out Firebase Auth. | **Zero Retention.** Cache is emptied in SQLite and memory. Returns to `LoginScreen`. |
| **2. Account Switching** | `PinLockScreen` / `FloorPlanTopAppBar` -> `handleSignOut()` -> `loginWithEmail()` | Complete teardown of old account. New account resolves fresh `/users/{newUid}`. Room cache populated only for new account's authorized branch. | **Zero Cross-Account Leakage.** Old tenant/branch tables destroyed by `clearAll()`. |
| **3. Branch Switching** | `SessionManager.selectBranch(branchId)` | Resolves profile with new branch. Compose `remember(tenantId, branchId)` re-instantiates `FloorPlanViewModel`. DAO query observes new branch. | **Isolated Display.** Old branch tables remain in SQLite until next sync/logout, but are never queried by the new ViewModel. |
| **4. Employee Deactivation** | `SessionManager.startProfileStatusMonitoring()` | Real-time Firestore snapshot listener on `/users/{uid}` detects `inactive`, `disabled`, `suspended`, `revoked`, or `deleted`. Immediately triggers `terminateSessionSuspended()`. | **Immediate UI Unmount.** `FloorPlanScreen` unmounted; `UnauthorizedScreen` displayed. Firebase Auth signed out. |
| **5. Missing / Deleted Profile** | `SessionManager.kt:182` snapshot listener | Listener detects `!snapshot.exists()`. Triggers `terminateSessionUnauthorized()`. | **Fail-Closed.** Unmounts floor plan immediately; session terminated. |
| **6. Token Expiration** | Firebase Auth SDK & `AuthenticatedApiClient` | Automatic token refresh fails if account revoked. API returns 401. `syncTables()` fails. | **Cache Preserved.** Floor plan shows offline banner; existing valid cache retained. |
| **7. Network Disconnection** | `WaiterTableRepositoryImpl.syncTables()` | `remoteResult.isFailure`. Mutex releases. Local Room cache preserved. | **Offline Operation.** UI displays amber banner: *"Working Offline • Displaying cached tables (synced Xm ago)"*. Read-only preview functional. |
| **8. Process Termination & Recreation** | `MainActivity.onCreate()` | Frame-0 `FLAG_SECURE` applied. `restoreSession()` verifies persisted Firebase user against `/users/{uid}`. | **Secure Restore.** Fails closed to `UnauthorizedScreen` if profile removed while dead. |
| **9. App Backgrounding & Resume** | `MainActivity.kt` & `InactivityPinLockManager.kt` | `FLAG_SECURE` prevents task switcher snapshot leak. Background loop increments idle time. At 60s, `isLocked = true`. | **Terminal Locked.** Upon return, `PinLockScreen` overlays floor plan. Requires 4-digit PIN to dismiss. |

### 2. Distinction Between Token & Profile Mechanisms

1. **Firebase Token Signature & Expiry Validation:**
   - Validates that the RS256 signature was issued by Google and `exp` is in the future.
   - Does **not** detect immediate mid-session revocation or status change without network verification.
2. **Firebase Token Revocation Checking:**
   - Queries Google Auth servers (`checkRevoked = true`) to verify if token was invalidated by password change or admin token revoke.
   - Implemented in Firebase Admin SDK, but not used for lightweight JWT parsing in serverless endpoints.
3. **Live `/users/{uid}` Profile Status Check:**
   - Authoritative database lookup in Firestore `/users/{uid}` executed on **every single HTTP request** in `waiterAuthMiddleware.ts`.
   - Guaranteed server-side enforcement on every API call, regardless of token expiration timestamp.
4. **Client-Side Profile Listener Detection:**
   - Persistent Firestore snapshot listener attached to `/users/{uid}` in `SessionManager.kt`.
   - Provides near-instantaneous push notification to the Android client when an account is disabled.

### 3. Offline Device Limitations
- **Security Boundary:** If a waiter's account is disabled by management while the mobile device is completely offline (airplane mode, disconnected Wi-Fi):
  - The device cannot receive the Firestore deactivation event.
  - The device cannot make HTTP requests to the backend.
  - The SQLite cached tables remain viewable on the device screen until either:
    1. The device reconnects to Wi-Fi/cellular and the snapshot listener immediately terminates the session.
    2. The 60-second inactivity PIN lock triggers, locking the terminal.
    3. The staff member logs out.
- **Architectural Mitigation:** Inactivity PIN lock forces terminal lockdown after 60 seconds of idle time. Frame-0 `FLAG_SECURE` prevents screenshot capture. Sensitive PII (customer phone) and financial totals are never stored in SQLite.

---

## SECTION G: FLOOR-PLAN UI FINDINGS

### 1. Fail-Closed Status Handling
- **Status Enum:** `TableStatus` contains `AVAILABLE`, `OCCUPIED`, `CLEANING`, `RESERVED`, `DISABLED`, `UNKNOWN`.
- **Parsing Rule:** Corrupted, missing, or unrecognized status strings strictly map to `TableStatus.UNKNOWN` via `TableStatus.fromRaw()`.
- **Actionable Invariant:** `WaiterTable.isActionable` evaluates to `false` for `TableStatus.UNKNOWN` and `TableStatus.DISABLED`.
- **Visual Representation:** Rendered with neutral slate badge and "Non-actionable" indicator.

### 2. Seating Capacity Verification
- **Normalization:** In `TableParser.kt`, invalid, negative, or zero seating capacity normalizes to `seatingCapacity = 0` with `isCapacityUnverified = true`.
- **Visual Alert:** `TableCard.kt` renders an amber warning icon and badge: `"0 seats (Unverified)"`.
- **Seatable Invariant:** `WaiterTable.isSeatable` requires `!isCapacityUnverified`. Unverified tables cannot be seated.

### 3. Archived & Inactive Tables
- **Exclusion:** Filtered out defensively in three independent layers:
  1. Backend `api/waiter/tables/index.ts` skips records where `isArchived === true` or `isActive === false`.
  2. Room DAO query applies `WHERE isArchived = 0 AND isActive = 1`.
  3. `FloorPlanViewModel.kt` filters `tables.filter { it.isActive && !it.isArchived }`.

### 4. Boundary-Scoped Navigation
- **Floor Filter:** `FloorSelector.kt` derives distinct floors solely from cached tables matching caller's authorized `(tenantId, branchId)`.
- **Section Filter:** `FloorSectionTabs.kt` derives sections for the currently selected floor, defaulting to `"All Sections"`.
- **Isolation:** Filters never query or display cross-branch data.

### 5. Data Minimization & PII Exclusion
- **Structural Floor Plan:** Zero customer phone numbers, customer names, payment data, bill balances, or order IDs are present in `WaiterTable`, `WaiterTableEntity`, `TableCard`, or `TableDetailsBottomSheet`.
- **Active Orders:** Rendered solely as a boolean badge: `"Order Active"`.
- **Seating Time:** Displayed as elapsed duration (e.g. `"24m"`, `"1h 10m"`) without revealing transaction timestamps.

### 6. Read-Only Preview Enforcement
- **Bottom Sheet:** `TableDetailsBottomSheet.kt` displays structural table details with a prominent informational lock banner:
  > *"Dining Floor Read-Only Preview. Table claim, release, and order mutations are authorized in subsequent operational phases."*
- **Zero Mutation Actions:** Strictly zero buttons or click handlers exist for table claim, release, seat, order, clean, or payment.

### 7. Sync Error Information Disclosure Check
- **Observation:** `FloorPlanViewModel.kt` exposes `syncError = result.exceptionOrNull()?.message ?: "Synchronization failed"`.
- **UI Rendering:** Rendered in `FloorPlanScreen.kt` via `SyncErrorBanner`: `"Sync failed: $errorMessage"`.
- **Security Check:** Exception messages from `WaiterTableRemoteDataSource` originate from controlled client-side errors (e.g. `"Network request failed"`, `"Cross-tenant response rejected"`) or JSON error strings from the backend. Internal stack traces and database credentials are never leaked.

---

## SECTION H: AUTOMATED TEST EVIDENCE

### 1. Execution Summary Across Build Variants

All tests were independently executed via local toolchains:

```
> Task :waiter:testDevDebugUnitTest     (79 tests passed, 0 failed, 0 skipped)
> Task :waiter:testProdDebugUnitTest    (79 tests passed, 0 failed, 0 skipped)
> Task :waiter:testStagingDebugUnitTest (79 tests passed, 0 failed, 0 skipped)

BUILD SUCCESSFUL in 44s
Total Unit Test Executions: 237 passed, 0 failed, 0 skipped
```

### 2. Breakdown of Android Test Classes (79 Unique Unit Tests)

1. **`RoleValidatorTest.kt` (7 tests):**
   - Validates canonical `waiter` role.
   - Validates role case-insensitivity.
   - Rejects non-waiter roles (`cashier`, `kitchen`, `manager`, `owner`, `customer`, `admin`).
   - Rejects blank, null, and corrupted role inputs.

2. **`RoomDatabaseTest.kt` (7 tests):**
   - Verifies `TableConverters` bidirectional mapping for all statuses and sub-statuses.
   - Verifies corrupted/null status maps to `TableStatus.UNKNOWN`.
   - Verifies `WaiterTableEntity` to `WaiterTable` domain model mapping.
   - Verifies `toEntity()` fail-closed validations.
   - Verifies composite identity isolation across tenants and branches.

3. **`PinLockStateMachineTest.kt` (8 tests):**
   - Verifies PIN enrollment and SHA-256 salted hashing.
   - Verifies successful unlock with correct PIN.
   - Verifies failed attempts increment and remaining attempts decrement.
   - Verifies permanent lockout after 5 consecutive failed attempts.
   - Verifies inactivity timeout detection.
   - Verifies activity recording resets idle timer.
   - Verifies explicit `lockNow()` enforcement.
   - Verifies state machine reset on user switch.

4. **`WaiterTableRepositoryTest.kt` (14 tests):**
   - Verifies reactive table observation scoped to tenant and branch.
   - Verifies single table observation.
   - Verifies successful synchronization populates Room cache.
   - Verifies network failure preserves existing cached tables.
   - Verifies partial/malformed snapshots preserve cache and prevent stale deletion.
   - Verifies empty snapshot purges cache only when marked authoritative and complete.
   - Verifies cross-tenant payload rejection.
   - Verifies cross-branch payload rejection.
   - Verifies mutex concurrency lock prevents overlapping sync executions.
   - Verifies `clearBranchCache()` purges only targeted branch records.
   - Verifies `clearAllCache()` empties database table.
   - Verifies table details fetching and error propagation.
   - Verifies blank tenantId or branchId rejection.
   - Verifies malformed JSON error handling.

5. **`SessionManagerTest.kt` (6 tests):**
   - Verifies initial unauthenticated state.
   - Verifies successful profile binding transitions to `SessionState.Authenticated`.
   - Verifies non-waiter role transitions to `SessionState.Unauthorized`.
   - Verifies inactive/suspended status transitions to `SessionState.Suspended`.
   - Verifies explicit logout executes idempotent cleanup and clears active profile.
   - Verifies PIN lock integration during active session.

6. **`TableParserTest.kt` (9 tests):**
   - Verifies parsing valid table JSON into domain model.
   - Verifies unknown status maps to `TableStatus.UNKNOWN`.
   - Verifies invalid/negative seating capacity normalizes to 0 with `isCapacityUnverified = true`.
   - Verifies missing table number generates fallback `"T-XXXX"` with unverified flag.
   - Verifies missing branchId returns `null` (never inferred).
   - Verifies archived tables are purged (returns `null`).
   - Verifies inactive tables are purged (returns `null`).
   - Verifies robust handling of malformed and empty JSON objects.
   - Verifies table details parsing with optional PII fields.

7. **`TableRepositoryTest.kt` (7 tests):**
   - Verifies legacy/compat repository interface delegates to implementation.
   - Verifies flow observation and data transformation.
   - Verifies error propagation on network failure.

8. **`TenantResolverTest.kt` (7 tests):**
   - Verifies single-branch profile resolves immediately to `TenantResolutionState.Success`.
   - Verifies multi-branch profile returns `TenantResolutionState.BranchSelectionRequired`.
   - Verifies universal access (`*`/`all`) returns branch selection.
   - Verifies explicit branch selection binds requested branch.
   - Verifies unauthorized branch selection is rejected.
   - Verifies inactive employee status is rejected.
   - Verifies missing tenantId is rejected.

9. **`FloorPlanViewModelTest.kt` (14 tests):**
   - Verifies initial loading state and cache observation.
   - Verifies successful cache load transitions to `FloorPlanUiState.Success`.
   - Verifies floor filtering displays only tables on selected floor.
   - Verifies section filtering displays only tables in selected section.
   - Verifies switching floors resets section filter to `"All Sections"`.
   - Verifies empty floor handling transitions to `FloorPlanUiState.Empty`.
   - Verifies natural numeric sorting of table numbers (e.g. "1", "2", "10").
   - Verifies table count calculation per floor.
   - Verifies pull-to-refresh executes sync without clearing cache.
   - Verifies sync failure sets `isOffline = true` and preserves displayed tables.
   - Verifies sync error dismissal.
   - Verifies archived/inactive tables are excluded from UI state.
   - Verifies non-actionable badge for unknown statuses.
   - Verifies branch isolation across distinct repository identities.

### 3. Backend Security Foundation Suite (`scripts/test-waiter-security-foundation.ts`)

- **Execution:** `npx tsx scripts/test-waiter-security-foundation.ts`
- **Result:** **16 of 16 tests PASSED (0 failures)**
  - Canonical role mapping and alias resolution: PASS
  - Branch authorization (single, multi, universal): PASS
  - Missing user profile fails closed (403 USER_NOT_FOUND): PASS
  - Inactive/suspended accounts rejected (403 USER_INACTIVE): PASS
  - Non-waiter roles rejected (403 INSUFFICIENT_ROLE): PASS
  - Cross-tenant access rejected (403 TENANT_ACCESS_DENIED): PASS
  - Single-branch waiter accessing other branch rejected (403 BRANCH_ACCESS_DENIED): PASS
  - Multi-branch waiter access verified: PASS
  - Manager role requirements verified: PASS
  - Owner universal access verified: PASS
  - Missing headers and expired tokens rejected: PASS
  - `GET /api/waiter/tables` PII/financial data minimization verified: PASS
  - `GET /api/waiter/tables/details` operational access verified: PASS
  - `GET /api/waiter/tables/details` cross-branch rejection verified: PASS
  - `GET /api/waiter/tables/details` 404 handling verified: PASS
  - Core domain contracts preserved: PASS

### 4. TypeScript Compilation Check
- **Execution:** `npx tsc --noEmit`
- **Result:** **0 errors**. Full type safety verified across all backend serverless endpoints.

---

## SECTION I: SEVERITY FINDINGS

### Finding 1: Room Schema Export Disabled Before Schema Version 2
- **Severity:** **MEDIUM**
- **Exact File Path:** [WaiterDatabase.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/main/java/com/spiraldine/waiter/data/local/db/WaiterDatabase.kt) (Line 16) & [build.gradle.kts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/build.gradle.kts)
- **Function / Class:** `WaiterDatabase`
- **Actual Observed Behaviour:** `@Database(entities = [WaiterTableEntity::class], version = 1, exportSchema = false)`. Room schema JSON export is disabled, and no schema location directory is defined in `build.gradle.kts`.
- **Why It Matters:** Currently the database is at `version = 1`, so no migration has occurred. However, when schema version 2 is introduced in future phases, automated Room migration tests (`MigrationTestHelper`) require exported JSON schema files from version 1 to verify that tables, columns, and indexes migrate cleanly without crashing or corrupting data.
- **Recommended Correction:** Prior to introducing `version = 2` in Phase 2.3 or 2.4, set `exportSchema = true` in `WaiterDatabase`, configure `room.schemaLocation` in `build.gradle.kts`, and check in the exported `1.json` schema file into version control.

### Finding 2: Offline SQLite Cache Persistence on Account Deactivation
- **Severity:** **LOW**
- **Exact File Path:** [SessionManager.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/main/java/com/spiraldine/waiter/data/session/SessionManager.kt) & [MainActivity.kt](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/main/java/com/spiraldine/waiter/MainActivity.kt)
- **Function / Class:** `SessionManager.terminateSessionSuspended()`
- **Actual Observed Behaviour:** If an account is suspended while the device is online, `terminateSessionSuspended()` switches the UI to `UnauthorizedScreen`, stops listeners, and signs out of Firebase Auth. However, the local SQLite database rows in `waiter_tables` are only purged when the user clicks "Sign Out" via `handleSignOut()`. Furthermore, if the device is completely offline, it cannot receive the deactivation event at all until reconnecting.
- **Why It Matters:** If a terminated employee has physical access to an offline device, cached structural tables remain in the SQLite file until the app reconnects or is uninstalled. Note that customer phone numbers and financial totals are never cached in SQLite, and `FLAG_SECURE` prevents screenshot capture.
- **Recommended Correction:** In `terminateSessionSuspended()`, trigger an immediate asynchronous cache wipe (`db.tableDao().clearAll()`) in addition to transitioning to `SessionState.Suspended`.

### Finding 3: Token Revocation Check Uses Direct Signature Verification
- **Severity:** **LOW**
- **Exact File Path:** [api/_lib/authMiddleware.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas/all/api/_lib/authMiddleware.ts)
- **Function / Class:** `verifyFirebaseIdTokenDirect()`
- **Actual Observed Behaviour:** `verifyFirebaseIdTokenDirect` validates JWT cryptographic RS256 signature and expiration locally. It does not contact Google Auth servers to check `checkRevoked = true`.
- **Why It Matters:** If an administrator revokes a token in the Firebase Console without changing the `/users/{uid}` status, the JWT remains mathematically valid until its 1-hour expiration.
- **Mitigation Already in Place:** Every backend endpoint calls `waiterAuthMiddleware.ts`, which performs a live read of `/users/{uid}` on every request. Therefore, disabling the staff member in Firestore immediately blocks access on the very next HTTP request regardless of token signature validity.

---

## SECTION J: PHASE 2.3 READINESS DECISION

### Gate Decision: **APPROVED WITH RESTRICTIONS**

The Waiter Android application (`:waiter`) foundation and backend serverless infrastructure have successfully satisfied all Phase 2.2 security, isolation, and integration requirements. The local Room cache, composite identity keys, data minimization guarantees, fail-closed parsers, session state machines, and floor plan Compose UI are structurally sound, robustly tested (237 passed unit test executions across all 3 build variants, 16 passed backend security tests), and ready to proceed to Phase 2.3.

### Mandatory Operational Restrictions for Phase 2.3:

1. **Zero Direct Client Firestore Writes:**
   - Under NO circumstances may the Android Waiter application write directly to Cloud Firestore table collections (`/tables` or `/restaurants/{tenantId}/tables`).
   - All table mutations (Claim Table, Release Table, Occupy Table, Mark for Cleaning, Mark Available, Assign Waiter) must be mediated strictly through dedicated serverless endpoints (`/api/waiter/tables/*`).

2. **Server-Side Mutation Authorization & State Preconditions:**
   - Every table mutation endpoint must verify caller credentials via `requireActiveWaiterContext()`.
   - Mutations must execute within atomic Firestore transactions on the backend, enforcing state-machine preconditions (e.g. a waiter cannot claim an already claimed or occupied table; a table cannot be seated if `isCapacityUnverified` is true).

3. **Concurrency & Optimistic Locking:**
   - Mutation requests must include an `expectedVersion` or `updatedAt` timestamp to prevent lost updates or double-seating when multiple waiters tap the same table concurrently.

4. **Audit Logging:**
   - Every mutation executed in Phase 2.3 must generate an immutable audit log entry in the backend documenting `waiterUid`, `waiterName`, `tenantId`, `branchId`, `tableId`, `action`, `previousStatus`, `newStatus`, and `timestamp`.

5. **Room Schema Migration Preparation:**
   - Prior to altering `WaiterTableEntity` for Phase 2.3, address Finding 1 by configuring `exportSchema = true` and `room.schemaLocation` in `build.gradle.kts`.

---
*Audit Report certified by Independent Code Auditor, Principal Software Architect, and Firebase Security Engineer.*
