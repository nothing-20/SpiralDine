# SPIRALDINE WAITER — PHASE 2.1: ROOM DATABASE & LOCAL DATA LAYER IMPLEMENTATION REPORT

**Target Module:** `:waiter` (`com.spiraldine.waiter`)  
**Phase:** 2.1 — Room Database & Local Data Layer Implementation  
**Status:** Completed & Tested (Zero Regressions, Zero PII Storage)  
**Date:** November 19, 2026  

---

## 1. IMPLEMENTATION SUMMARY

Phase 2.1 implements the dedicated Room database, local cache persistence, and repository synchronization architecture for the SpiralDine Waiter module.

Building directly upon the verified **Phase 2.0 Security Foundation**:
1. **Dedicated Room Database (`WaiterDatabase`):** Created an isolated database (`spiraldine_waiter.db`) with Room 2.6.1, leveraging AGP 9.0.1 built-in Kotlin annotation processing.
2. **Composite Primary Key Entity (`WaiterTableEntity`):** Implemented composite primary key `[tenantId, branchId, id]`. Guarantees multi-tenant and multi-branch data isolation in device SQLite storage.
3. **Strict Structural Storage (Zero PII, Zero Order Financials):** Stores only permitted structural fields (`id`, `tableNumber`, `floor`, `section`, `seatingCapacity`, `status`, `subStatus`, `assignedWaiterId`, `assignedWaiterName`, `hasActiveOrder`, `guestsCount`, `seatingTimeMillis`, `qrCodeUrl`, `isActive`). Customer phone numbers, customer names, and monetary totals are **strictly excluded**.
4. **Scoped Reactive DAO (`WaiterTableDao`):** Emits Kotlin `Flow` queries strictly scoped to `:tenantId` and `:branchId`. Zero unscoped queries exist. Features atomic transactional batch synchronization (`syncBranchTables`) that inserts updated records and purges stale records.
5. **Clean Repository Layer (`WaiterTableRepository` & `WaiterTableRepositoryImpl`):** Integrates `WaiterTableLocalDataSource` and `WaiterTableRemoteDataSource`. Employs a coroutine `Mutex` for synchronization concurrency control. Preserves cached records during network or server outages.
6. **Session & Branch Lifecycle Integration:** Exposes methods to clear branch cache on branch switching and clear all tables on employee logout.

---

## 2. FILES CREATED AND MODIFIED

### Files Created:
- [android/waiter/src/main/java/com/spiraldine/waiter/data/local/converter/TableConverters.kt](file:///android/waiter/src/main/java/com/spiraldine/waiter/data/local/converter/TableConverters.kt)  
  *Room TypeConverters for `TableStatus` and `TableSubStatus` with fail-closed default mappings.*
- [android/waiter/src/main/java/com/spiraldine/waiter/data/local/entity/WaiterTableEntity.kt](file:///android/waiter/src/main/java/com/spiraldine/waiter/data/local/entity/WaiterTableEntity.kt)  
  *Room entity with composite primary key `[tenantId, branchId, id]`, indices, and bidirectional domain mappers.*
- [android/waiter/src/main/java/com/spiraldine/waiter/data/local/dao/WaiterTableDao.kt](file:///android/waiter/src/main/java/com/spiraldine/waiter/data/local/dao/WaiterTableDao.kt)  
  *Scoped reactive Flow queries, transactional synchronization, stale record deletion, and cache clearing.*
- [android/waiter/src/main/java/com/spiraldine/waiter/data/local/db/WaiterDatabase.kt](file:///android/waiter/src/main/java/com/spiraldine/waiter/data/local/db/WaiterDatabase.kt)  
  *Room database declaration (`version = 1`, `entities = [WaiterTableEntity::class]`).*
- [android/waiter/src/main/java/com/spiraldine/waiter/data/local/db/WaiterDatabaseProvider.kt](file:///android/waiter/src/main/java/com/spiraldine/waiter/data/local/db/WaiterDatabaseProvider.kt)  
  *Thread-safe singleton provider and in-memory database test factory.*
- [android/waiter/src/main/java/com/spiraldine/waiter/data/datasource/WaiterTableLocalDataSource.kt](file:///android/waiter/src/main/java/com/spiraldine/waiter/data/datasource/WaiterTableLocalDataSource.kt)  
  *Local data source encapsulating DAO calls and domain entity mapping.*
- [android/waiter/src/main/java/com/spiraldine/waiter/data/datasource/WaiterTableRemoteDataSource.kt](file:///android/waiter/src/main/java/com/spiraldine/waiter/data/datasource/WaiterTableRemoteDataSource.kt)  
  *Remote data source accessing Phase 2.0 backend endpoints via `AuthenticatedApiClient`.*
- [android/waiter/src/main/java/com/spiraldine/waiter/data/repository/WaiterTableRepository.kt](file:///android/waiter/src/main/java/com/spiraldine/waiter/data/repository/WaiterTableRepository.kt)  
  *Domain repository interface.*
- [android/waiter/src/main/java/com/spiraldine/waiter/data/repository/WaiterTableRepositoryImpl.kt](file:///android/waiter/src/main/java/com/spiraldine/waiter/data/repository/WaiterTableRepositoryImpl.kt)  
  *Repository implementation coordinating local cache and remote sync with Mutex protection.*
- [android/waiter/src/test/java/com/spiraldine/waiter/local/RoomDatabaseTest.kt](file:///android/waiter/src/test/java/com/spiraldine/waiter/local/RoomDatabaseTest.kt)  
  *Unit tests for TypeConverters, entity-domain mapping, and composite identity isolation.*
- [android/waiter/src/test/java/com/spiraldine/waiter/repository/WaiterTableRepositoryTest.kt](file:///android/waiter/src/test/java/com/spiraldine/waiter/repository/WaiterTableRepositoryTest.kt)  
  *Unit tests for repository synchronization, cache preservation during outages, stale table purging, and cross-branch isolation.*

### Files Modified:
- [android/waiter/build.gradle.kts](file:///android/waiter/build.gradle.kts)  
  *Configured Room 2.6.1 dependencies (`room-runtime`, `room-ktx`, `annotationProcessor(room-compiler)`).*

---

## 3. ROOM DATABASE ARCHITECTURE

```
+---------------------------------------------------------------------------------------------------+
|                                     ROOM DATABASE ARCHITECTURE                                    |
|                                                                                                   |
|    +-----------------------------+                                                                |
|    |      WaiterDatabase         |  Database Name: "spiraldine_waiter.db" (Version: 1)             |
|    +-----------------------------+  TypeConverters: TableConverters                               |
|                  |                                                                                |
|                  v                                                                                |
|    +-----------------------------+                                                                |
|    |      WaiterTableDao         |  All queries strictly scoped by :tenantId and :branchId       |
|    +-----------------------------+                                                                |
|                  |                                                                                |
|                  v                                                                                |
|    +-----------------------------+  Table: waiter_tables                                          |
|    |     WaiterTableEntity       |  Primary Key: (tenantId, branchId, id)                         |
|    +-----------------------------+  Indices: (tenantId, branchId), (tenantId, branchId, status)   |
+---------------------------------------------------------------------------------------------------+
```

---

## 4. ENTITY AND DAO IMPLEMENTATION SUMMARY

### 4.1 `WaiterTableEntity` Schema
```kotlin
@Entity(
    tableName = "waiter_tables",
    primaryKeys = ["tenantId", "branchId", "id"],
    indices = [
        Index(value = ["tenantId", "branchId"]),
        Index(value = ["tenantId", "branchId", "status"]),
        Index(value = ["tenantId", "branchId", "floor"])
    ]
)
data class WaiterTableEntity(
    val id: String,                     // Table document ID from server (e.g. "tbl_01")
    val tenantId: String,               // Restaurant ID
    val branchId: String,               // Branch ID
    val tableNumber: String,            // Table display number (e.g. "12")
    val floor: String,                  // Floor/area designation
    val section: String,                // Dining section (Indoor, Patio)
    val seatingCapacity: Int,           // Seating capacity (0 if unverified)
    val isCapacityUnverified: Boolean,  // Flag if capacity was <= 0
    val status: TableStatus,            // TableStatus enum (fail-closed)
    val subStatus: TableSubStatus,      // TableSubStatus enum
    val assignedWaiterId: String?,      // Assigned waiter UID
    val assignedWaiterName: String?,    // Assigned waiter display name
    val hasActiveOrder: Boolean,        // Active dining order presence flag
    val guestsCount: Int,               // Number of seated diners
    val seatingTimeMillis: Long?,       // Seating timestamp
    val qrCodeUrl: String?,             // Digital menu QR link
    val isActive: Boolean,              // Active flag
    val isArchived: Boolean,            // Archived flag
    val updatedAt: Long,                // Local entity update timestamp
    val lastSyncedAt: Long              // Last successful remote sync timestamp
)
```

### 4.2 `WaiterTableDao` Operations
- `observeTables(tenantId, branchId): Flow<List<WaiterTableEntity>>`: Reactive query streaming active tables sorted by `tableNumber`.
- `observeTable(tenantId, branchId, tableId): Flow<WaiterTableEntity?>`: Reactive query streaming a single table.
- `syncBranchTables(tenantId, branchId, tables)`: Atomic Room `@Transaction` inserting/updating incoming tables and deleting stale records no longer present on the server.
- `clearBranchCache(tenantId, branchId)`: Purges cache for a single branch.
- `clearAll()`: Purges all table cache across all branches on logout.

---

## 5. REPOSITORY AND SYNCHRONIZATION DESIGN

```
+---------------------------------------------------------------------------------------------------+
|                                  SYNCHRONIZATION DATA FLOW                                        |
|                                                                                                   |
|    +-----------------------+              syncTables(tenantId, branchId)                          |
|    | WaiterTableRepository | <------------------------------------------------------------------+ |
|    +-----------------------+                                                                    | |
|         |             |                                                                         | |
|         |             v                                                                         | |
|         |     [Mutex Lock] (Guarantees no concurrent overlapping sync jobs)                     | |
|         |             |                                                                         | |
|         |             v                                                                         | |
|         |   +------------------------------+  GET /api/waiter/tables?branchId=...               | |
|         |   | WaiterTableRemoteDataSource  | ----------------------------------> Backend Server | |
|         |   +------------------------------+                                                    | |
|         |             |                                                                         | |
|         |             +--- Success ---> Upsert into WaiterTableDao & Purge Stale Records        | |
|         |             |                                                                         | |
|         |             +--- Failure ---> Preserve existing Room cache; Return Result.failure     | |
|         v                                                                                         |
|   observeTables() ---> Returns Room reactive Flow<List<WaiterTable>> to UI ViewModels            |
+---------------------------------------------------------------------------------------------------+
```

---

## 6. TENANT AND BRANCH ISOLATION

1. **Composite Primary Key:** The Room primary key is `(tenantId, branchId, id)`. If two restaurants or two branches have identical table identifiers (e.g. `Table 1`), they occupy distinct rows in SQLite and can never collide or overwrite each other.
2. **Explicit Query Scoping:** Every DAO SQL query requires `WHERE tenantId = :tenantId AND branchId = :branchId`. Unscoped `SELECT * FROM waiter_tables` is prohibited.
3. **Branch Switching:** When a user switches branches, the UI observes a new Flow with the new `branchId`. Data from the previous branch is never visible in the active UI.

---

## 7. SESSION & CACHE CLEANUP BEHAVIOR

- **Branch Switching:** Invoking `clearBranchCache(tenantId, previousBranchId)` purges the previous branch's cached rows if strict non-retention is desired.
- **Employee Logout:** Invoking `clearAllCache()` executes `DELETE FROM waiter_tables`, purging all cached tables across all restaurants and branches.
- **Offline Safety:** Room cache cleanup targets only structural tables (`waiter_tables`). Future offline order mutations will reside in separate operational queues and are never affected by structural cache invalidation.

---

## 8. DATABASE MIGRATION STRATEGY

- **Current Version:** `1`.
- **Migration Plan:** For future schema additions (e.g. adding table layout coordinates `x`, `y` or custom shapes in Phase 2.2), schema migrations will be implemented via explicit `Migration(1, 2)` objects:
  ```kotlin
  val MIGRATION_1_2 = object : Migration(1, 2) {
      override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("ALTER TABLE waiter_tables ADD COLUMN posX REAL NOT NULL DEFAULT 0.0")
          db.execSQL("ALTER TABLE waiter_tables ADD COLUMN posY REAL NOT NULL DEFAULT 0.0")
      }
  }
  ```
- **Downgrade Policy:** `fallbackToDestructiveMigrationOnDowngrade()` is enabled to protect the client against crashes when downgrading during testing or rollbacks.

---

## 9. UNIT TEST RESULTS

### 9.1 Phase 2.1 Unit Tests (Local JVM)
- **`RoomDatabaseTest` (3 tests):**
  - `testTypeConvertersMapping`: Verified fail-closed `TableStatus.UNKNOWN` and `TableSubStatus.NONE` conversions.
  - `testEntityDomainMapping`: Verified lossless bidirectional mapping between `WaiterTableEntity` and `WaiterTable`.
  - `testCompositeIdentityIsolation`: Verified primary key isolation across branches and tenants with identical table IDs.
- **`WaiterTableRepositoryTest` (7 tests):**
  - `testRepositorySyncSuccessStoresTablesInRoom`: Verified successful sync populates Room cache and emits via Flow.
  - `testRepositoryPreservesCacheWhenNetworkFails`: **Critical security test.** Verified that an HTTP 503 outage does not wipe valid cached tables.
  - `testStaleTablesPurgedOnSuccessfulSync`: Verified that tables removed on the server are purged from Room during sync.
  - `testTenantAndBranchIsolation`: Verified that observing Branch A never leaks Branch B or Tenant 2 data.
  - `testClearBranchCacheOnlyClearsTargetBranch`: Verified selective branch cache clearing.
  - `testClearAllCacheOnLogout`: Verified complete cache clearing on logout.
  - `testBlankTenantOrBranchArgumentsFailFast`: Verified fail-fast on empty parameters.

### 9.2 Complete Unit Test Suite Summary
```
./gradlew :waiter:testDebugUnitTest
Passed: 53 tests per flavor (159 passing test executions total across prodDebug, devDebug, stagingDebug):
  - RoomDatabaseTest (3 tests)
  - WaiterTableRepositoryTest (7 tests)
  - TableParserTest (8 tests)
  - TableRepositoryTest (6 tests)
  - StaffAuthManagerTest (6 tests)
  - PinLockTest (7 tests)
  - SessionManagerTest (8 tests)
  - TenantResolutionTest (8 tests)
```

---

## 10. GRADLE BUILD RESULTS

```
cmd /c "cd android && gradlew.bat :waiter:testDebugUnitTest"
BUILD SUCCESSFUL in 1m 2s
81 actionable tasks: 44 executed, 3 from cache, 34 up-to-date
```

---

## 11. REMAINING LIMITATIONS

1. **Floor Plan UI Not Built:** In strict adherence to restrictions, Jetpack Compose UI screens (grid, cards, section tabs) have not been created yet.
2. **Table Mutations Deferred:** No table claiming, releasing, seating, busing, or transferring logic is present in this local layer.
3. **No Synchronization Cursor:** The backend API returns full branch snapshots; incremental cursor-based synchronization will be considered if branch table counts exceed 200.

---

## 12. RECOMMENDED NEXT PHASE: PHASE 2.2

With the Room database, local cache, and repository architecture fully validated and tested:
> **SPIRALDINE WAITER — PHASE 2.2: FLOOR PLAN & TABLE MANAGEMENT UI**
> - Implement Jetpack Compose floor plan screen (`FloorPlanScreen.kt`).
> - Implement table card components (`TableCard.kt`, `TableStatusBadge.kt`).
> - Implement section and floor tab filtering (`FloorSectionTabs.kt`).
> - Connect `FloorPlanViewModel` to `WaiterTableRepository.observeTables()`.
> - Implement pull-to-refresh connected to `WaiterTableRepository.syncTables()`.
> - Frame 0 locked initialization and `FLAG_SECURE` window protection.
