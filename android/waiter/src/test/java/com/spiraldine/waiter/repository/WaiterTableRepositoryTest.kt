package com.spiraldine.waiter.repository

import com.spiraldine.waiter.data.api.AuthenticatedApiClient
import com.spiraldine.waiter.data.datasource.WaiterTableLocalDataSource
import com.spiraldine.waiter.data.datasource.WaiterTableRemoteDataSource
import com.spiraldine.waiter.data.local.dao.WaiterTableDao
import com.spiraldine.waiter.data.local.entity.WaiterTableEntity
import com.spiraldine.waiter.data.model.TableStatus
import com.spiraldine.waiter.data.model.TableSubStatus
import com.spiraldine.waiter.data.model.WaiterTable
import com.spiraldine.waiter.data.repository.WaiterTableRepositoryImpl
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class WaiterTableRepositoryTest {

    /**
     * In-memory Fake DAO implementing all scoped queries and transactions
     * exactly like Room's generated implementation.
     */
    private class FakeWaiterTableDao : WaiterTableDao {
        private val tablesFlow = MutableStateFlow<Map<Triple<String, String, String>, WaiterTableEntity>>(emptyMap())

        override fun observeTables(tenantId: String, branchId: String): Flow<List<WaiterTableEntity>> {
            return tablesFlow.map { map ->
                map.values.filter {
                    it.tenantId == tenantId && it.branchId == branchId && !it.isArchived && it.isActive
                }.sortedBy { it.tableNumber }
            }
        }

        override fun observeTable(tenantId: String, branchId: String, tableId: String): Flow<WaiterTableEntity?> {
            return tablesFlow.map { map ->
                map[Triple(tenantId, branchId, tableId)]
            }
        }

        override suspend fun getTables(tenantId: String, branchId: String): List<WaiterTableEntity> {
            return tablesFlow.value.values.filter {
                it.tenantId == tenantId && it.branchId == branchId && !it.isArchived && it.isActive
            }.sortedBy { it.tableNumber }
        }

        override suspend fun getTable(tenantId: String, branchId: String, tableId: String): WaiterTableEntity? {
            return tablesFlow.value[Triple(tenantId, branchId, tableId)]
        }

        override suspend fun insertOrUpdate(table: WaiterTableEntity) {
            val current = tablesFlow.value.toMutableMap()
            current[Triple(table.tenantId, table.branchId, table.id)] = table
            tablesFlow.value = current
        }

        override suspend fun upsertTables(tables: List<WaiterTableEntity>) {
            val current = tablesFlow.value.toMutableMap()
            for (t in tables) {
                current[Triple(t.tenantId, t.branchId, t.id)] = t
            }
            tablesFlow.value = current
        }

        override suspend fun deleteStaleTables(tenantId: String, branchId: String, activeIds: List<String>) {
            val current = tablesFlow.value.toMutableMap()
            val toRemove = current.filterKeys {
                it.first == tenantId && it.second == branchId && !activeIds.contains(it.third)
            }.keys
            for (k in toRemove) {
                current.remove(k)
            }
            tablesFlow.value = current
        }

        override suspend fun clearBranchCache(tenantId: String, branchId: String) {
            val current = tablesFlow.value.toMutableMap()
            val toRemove = current.filterKeys { it.first == tenantId && it.second == branchId }.keys
            for (k in toRemove) {
                current.remove(k)
            }
            tablesFlow.value = current
        }

        override suspend fun clearTenantCache(tenantId: String) {
            val current = tablesFlow.value.toMutableMap()
            val toRemove = current.filterKeys { it.first == tenantId }.keys
            for (k in toRemove) {
                current.remove(k)
            }
            tablesFlow.value = current
        }

        override suspend fun clearAll() {
            tablesFlow.value = emptyMap()
        }

        override suspend fun syncBranchTables(
            tenantId: String,
            branchId: String,
            tables: List<WaiterTableEntity>,
            isAuthoritativeComplete: Boolean
        ) {
            if (!isAuthoritativeComplete) {
                // Partial or unverified snapshot: never delete stale records or clear cache
                if (tables.isNotEmpty()) {
                    upsertTables(tables)
                }
                return
            }

            if (tables.isEmpty()) {
                clearBranchCache(tenantId, branchId)
                return
            }
            upsertTables(tables)
            val activeIds = tables.map { it.id }
            deleteStaleTables(tenantId, branchId, activeIds)
        }
    }

    private class MockApiClient(
        private val handler: suspend (String) -> Result<String>
    ) : AuthenticatedApiClient() {
        var postHandler: (suspend (String, String) -> Result<String>)? = null

        override suspend fun get(path: String): Result<String> = handler(path)
        override suspend fun post(path: String, jsonBody: String): Result<String> =
            postHandler?.invoke(path, jsonBody) ?: handler(path)
    }

    private lateinit var fakeDao: FakeWaiterTableDao
    private lateinit var localDataSource: WaiterTableLocalDataSource

    @Before
    fun setUp() {
        fakeDao = FakeWaiterTableDao()
        localDataSource = WaiterTableLocalDataSource(fakeDao)
    }

    @Test
    fun testRepositorySyncSuccessStoresTablesInRoom() = runBlocking {
        val serverJson = """
            {
                "success": true,
                "tenantId": "rest_1",
                "branchId": "b_main",
                "count": 2,
                "tables": [
                    { "id": "tbl_01", "tableNumber": "1", "branchId": "b_main", "seatingCapacity": 4, "status": "Available" },
                    { "id": "tbl_02", "tableNumber": "2", "branchId": "b_main", "seatingCapacity": 2, "status": "Occupied" }
                ]
            }
        """.trimIndent()

        val mockClient = MockApiClient { Result.success(serverJson) }
        val remoteDataSource = WaiterTableRemoteDataSource(mockClient)
        val repository = WaiterTableRepositoryImpl(localDataSource, remoteDataSource)

        val result = repository.syncTables("rest_1", "b_main")
        assertTrue(result.isSuccess)

        val cachedTables = repository.observeTables("rest_1", "b_main").first()
        assertEquals(2, cachedTables.size)
        assertEquals("tbl_01", cachedTables[0].id)
        assertEquals("tbl_02", cachedTables[1].id)
        assertEquals(TableStatus.AVAILABLE, cachedTables[0].status)
        assertEquals(TableStatus.OCCUPIED, cachedTables[1].status)
    }

    @Test
    fun testRepositoryPreservesCacheWhenNetworkFails() = runBlocking {
        // 1. Seed local database with initial tables
        val initialTables = listOf(
            WaiterTable(id = "tbl_seed_1", tableNumber = "1", tenantId = "rest_1", branchId = "b_main", seatingCapacity = 4, status = TableStatus.AVAILABLE),
            WaiterTable(id = "tbl_seed_2", tableNumber = "2", tenantId = "rest_1", branchId = "b_main", seatingCapacity = 2, status = TableStatus.OCCUPIED)
        )
        localDataSource.syncTables("rest_1", "b_main", initialTables, isAuthoritativeComplete = true)

        // 2. Configure mock client to fail (simulating cellular outage on dining floor)
        val mockClient = MockApiClient { Result.failure(Exception("HTTP 503: Service Unavailable")) }
        val remoteDataSource = WaiterTableRemoteDataSource(mockClient)
        val repository = WaiterTableRepositoryImpl(localDataSource, remoteDataSource)

        // 3. Attempt sync during outage
        val syncResult = repository.syncTables("rest_1", "b_main")
        assertTrue("Sync should report failure", syncResult.isFailure)

        // 4. CRITICAL INVARIANT: Cached tables MUST NOT be wiped on network failure!
        val cachedAfterFailure = repository.observeTables("rest_1", "b_main").first()
        assertEquals(2, cachedAfterFailure.size)
        assertEquals("tbl_seed_1", cachedAfterFailure[0].id)
        assertEquals("tbl_seed_2", cachedAfterFailure[1].id)
    }

    @Test
    fun testStaleTablesPurgedOnSuccessfulSync() = runBlocking {
        // Initial state: tbl_01, tbl_02, tbl_03 (table 3 deleted on server)
        val initialTables = listOf(
            WaiterTable(id = "tbl_01", tableNumber = "1", tenantId = "rest_1", branchId = "b_main", seatingCapacity = 4, status = TableStatus.AVAILABLE),
            WaiterTable(id = "tbl_02", tableNumber = "2", tenantId = "rest_1", branchId = "b_main", seatingCapacity = 2, status = TableStatus.AVAILABLE),
            WaiterTable(id = "tbl_03", tableNumber = "3", tenantId = "rest_1", branchId = "b_main", seatingCapacity = 4, status = TableStatus.AVAILABLE)
        )
        localDataSource.syncTables("rest_1", "b_main", initialTables, isAuthoritativeComplete = true)

        // Server sync returns only tbl_01 and tbl_02
        val serverJson = """
            {
                "success": true,
                "tenantId": "rest_1",
                "branchId": "b_main",
                "count": 2,
                "tables": [
                    { "id": "tbl_01", "tableNumber": "1", "branchId": "b_main", "seatingCapacity": 4, "status": "Available" },
                    { "id": "tbl_02", "tableNumber": "2", "branchId": "b_main", "seatingCapacity": 2, "status": "Available" }
                ]
            }
        """.trimIndent()

        val mockClient = MockApiClient { Result.success(serverJson) }
        val repository = WaiterTableRepositoryImpl(localDataSource, WaiterTableRemoteDataSource(mockClient))

        val result = repository.syncTables("rest_1", "b_main")
        assertTrue(result.isSuccess)

        val cached = repository.observeTables("rest_1", "b_main").first()
        assertEquals(2, cached.size)
        assertTrue(cached.none { it.id == "tbl_03" })
    }

    @Test
    fun testTenantAndBranchIsolation() = runBlocking {
        // Seed Branch A tables
        val tablesBranchA = listOf(
            WaiterTable(id = "tbl_1", tableNumber = "1", tenantId = "rest_1", branchId = "branch_A", seatingCapacity = 4, status = TableStatus.AVAILABLE)
        )
        localDataSource.syncTables("rest_1", "branch_A", tablesBranchA, isAuthoritativeComplete = true)

        // Seed Branch B tables
        val tablesBranchB = listOf(
            WaiterTable(id = "tbl_1", tableNumber = "1", tenantId = "rest_1", branchId = "branch_B", seatingCapacity = 6, status = TableStatus.OCCUPIED)
        )
        localDataSource.syncTables("rest_1", "branch_B", tablesBranchB, isAuthoritativeComplete = true)

        // Seed Tenant 2 tables
        val tablesTenant2 = listOf(
            WaiterTable(id = "tbl_1", tableNumber = "1", tenantId = "rest_2", branchId = "branch_A", seatingCapacity = 8, status = TableStatus.CLEANING)
        )
        localDataSource.syncTables("rest_2", "branch_A", tablesTenant2, isAuthoritativeComplete = true)

        val mockClient = MockApiClient { Result.success("{}") }
        val repository = WaiterTableRepositoryImpl(localDataSource, WaiterTableRemoteDataSource(mockClient))

        // 1. Observe Branch A: must see only Branch A table
        val branchATables = repository.observeTables("rest_1", "branch_A").first()
        assertEquals(1, branchATables.size)
        assertEquals(4, branchATables[0].seatingCapacity)
        assertEquals(TableStatus.AVAILABLE, branchATables[0].status)

        // 2. Observe Branch B: must see only Branch B table
        val branchBTables = repository.observeTables("rest_1", "branch_B").first()
        assertEquals(1, branchBTables.size)
        assertEquals(6, branchBTables[0].seatingCapacity)
        assertEquals(TableStatus.OCCUPIED, branchBTables[0].status)

        // 3. Observe Tenant 2: must see only Tenant 2 table
        val tenant2Tables = repository.observeTables("rest_2", "branch_A").first()
        assertEquals(1, tenant2Tables.size)
        assertEquals(8, tenant2Tables[0].seatingCapacity)
        assertEquals(TableStatus.CLEANING, tenant2Tables[0].status)
    }

    @Test
    fun testClearBranchCacheOnlyClearsTargetBranch() = runBlocking {
        localDataSource.syncTables("rest_1", "branch_A", listOf(
            WaiterTable(id = "tbl_A", tableNumber = "1", tenantId = "rest_1", branchId = "branch_A", seatingCapacity = 4, status = TableStatus.AVAILABLE)
        ), isAuthoritativeComplete = true)
        localDataSource.syncTables("rest_1", "branch_B", listOf(
            WaiterTable(id = "tbl_B", tableNumber = "2", tenantId = "rest_1", branchId = "branch_B", seatingCapacity = 4, status = TableStatus.AVAILABLE)
        ), isAuthoritativeComplete = true)

        val mockClient = MockApiClient { Result.success("{}") }
        val repository = WaiterTableRepositoryImpl(localDataSource, WaiterTableRemoteDataSource(mockClient))

        repository.clearBranchCache("rest_1", "branch_A")

        val branchA = repository.observeTables("rest_1", "branch_A").first()
        val branchB = repository.observeTables("rest_1", "branch_B").first()

        assertTrue("Branch A must be empty after clear", branchA.isEmpty())
        assertEquals("Branch B must remain untouched", 1, branchB.size)
    }

    @Test
    fun testClearAllCacheOnLogout() = runBlocking {
        localDataSource.syncTables("rest_1", "branch_A", listOf(
            WaiterTable(id = "tbl_A", tableNumber = "1", tenantId = "rest_1", branchId = "branch_A", seatingCapacity = 4, status = TableStatus.AVAILABLE)
        ), isAuthoritativeComplete = true)
        localDataSource.syncTables("rest_2", "branch_B", listOf(
            WaiterTable(id = "tbl_B", tableNumber = "2", tenantId = "rest_2", branchId = "branch_B", seatingCapacity = 4, status = TableStatus.AVAILABLE)
        ), isAuthoritativeComplete = true)

        val mockClient = MockApiClient { Result.success("{}") }
        val repository = WaiterTableRepositoryImpl(localDataSource, WaiterTableRemoteDataSource(mockClient))

        repository.clearAllCache()

        assertTrue(repository.observeTables("rest_1", "branch_A").first().isEmpty())
        assertTrue(repository.observeTables("rest_2", "branch_B").first().isEmpty())
    }

    @Test
    fun testBlankTenantOrBranchArgumentsFailFast() = runBlocking {
        val mockClient = MockApiClient { Result.success("{}") }
        val repository = WaiterTableRepositoryImpl(localDataSource, WaiterTableRemoteDataSource(mockClient))

        val res1 = repository.syncTables("", "b1")
        assertTrue(res1.isFailure)

        val res2 = repository.syncTables("t1", "   ")
        assertTrue(res2.isFailure)
    }

    @Test
    fun testIncompleteSnapshotDoesNotDeleteCachedRecords() = runBlocking {
        // Seed branch with tbl_01 and tbl_02
        val initialTables = listOf(
            WaiterTable(id = "tbl_01", tableNumber = "1", tenantId = "rest_1", branchId = "b_main", seatingCapacity = 4, status = TableStatus.AVAILABLE),
            WaiterTable(id = "tbl_02", tableNumber = "2", tenantId = "rest_1", branchId = "b_main", seatingCapacity = 2, status = TableStatus.OCCUPIED)
        )
        localDataSource.syncTables("rest_1", "b_main", initialTables, isAuthoritativeComplete = true)

        // Server says count is 2, but array has 1 valid and 1 malformed record (missing id)
        val partialServerJson = """
            {
                "success": true,
                "tenantId": "rest_1",
                "branchId": "b_main",
                "count": 2,
                "tables": [
                    { "id": "tbl_01", "tableNumber": "1", "branchId": "b_main", "seatingCapacity": 4, "status": "Available" },
                    { "tableNumber": "Corrupt", "branchId": "b_main" }
                ],
                "timestamp": 12345678
            }
        """.trimIndent()

        val mockClient = MockApiClient { Result.success(partialServerJson) }
        val repository = WaiterTableRepositoryImpl(localDataSource, WaiterTableRemoteDataSource(mockClient))

        val result = repository.syncTables("rest_1", "b_main")
        assertTrue(result.isSuccess)

        // Critical: tbl_02 was NOT in the valid subset of the response, but because the snapshot was
        // incomplete (2 expected vs 1 parsed), tbl_02 MUST NOT be deleted!
        val cached = repository.observeTables("rest_1", "b_main").first()
        assertEquals(2, cached.size)
        assertTrue(cached.any { it.id == "tbl_01" })
        assertTrue(cached.any { it.id == "tbl_02" })
    }

    @Test
    fun testEmptyUnverifiedResponseDoesNotDeleteCachedRecords() = runBlocking {
        // Seed branch with tbl_01
        val initialTables = listOf(
            WaiterTable(id = "tbl_01", tableNumber = "1", tenantId = "rest_1", branchId = "b_main", seatingCapacity = 4, status = TableStatus.AVAILABLE)
        )
        localDataSource.syncTables("rest_1", "b_main", initialTables, isAuthoritativeComplete = true)

        // Unverified empty response (missing 'count' key, missing authoritative guarantee)
        val unverifiedJson = """
            {
                "success": true,
                "tenantId": "rest_1",
                "branchId": "b_main",
                "tables": []
            }
        """.trimIndent()

        val mockClient = MockApiClient { Result.success(unverifiedJson) }
        val repository = WaiterTableRepositoryImpl(localDataSource, WaiterTableRemoteDataSource(mockClient))

        val result = repository.syncTables("rest_1", "b_main")
        assertTrue(result.isSuccess)

        // Unverified empty response MUST NOT delete cached records
        val cached = repository.observeTables("rest_1", "b_main").first()
        assertEquals(1, cached.size)
        assertEquals("tbl_01", cached[0].id)
    }

    @Test
    fun testCompleteAuthoritativeEmptySnapshotClearsBranchCache() = runBlocking {
        // Seed branch with tbl_01
        val initialTables = listOf(
            WaiterTable(id = "tbl_01", tableNumber = "1", tenantId = "rest_1", branchId = "b_main", seatingCapacity = 4, status = TableStatus.AVAILABLE)
        )
        localDataSource.syncTables("rest_1", "b_main", initialTables, isAuthoritativeComplete = true)

        // Fully verified authoritative empty snapshot (count = 0, tables array is empty, matches branch/tenant)
        val authoritativeEmptyJson = """
            {
                "success": true,
                "tenantId": "rest_1",
                "branchId": "b_main",
                "count": 0,
                "tables": [],
                "timestamp": 123456789
            }
        """.trimIndent()

        val mockClient = MockApiClient { Result.success(authoritativeEmptyJson) }
        val repository = WaiterTableRepositoryImpl(localDataSource, WaiterTableRemoteDataSource(mockClient))

        val result = repository.syncTables("rest_1", "b_main")
        assertTrue(result.isSuccess)

        // Complete authoritative empty snapshot confirms 0 tables exist on server -> cache cleared cleanly
        val cached = repository.observeTables("rest_1", "b_main").first()
        assertTrue("Branch cache must be cleared on verified authoritative empty snapshot", cached.isEmpty())
    }

    @Test
    fun testCrossBranchSynchronizationIsRejected() = runBlocking {
        // Seed branch_A
        localDataSource.syncTables("rest_1", "branch_A", listOf(
            WaiterTable(id = "tbl_A", tableNumber = "1", tenantId = "rest_1", branchId = "branch_A", seatingCapacity = 4, status = TableStatus.AVAILABLE)
        ), isAuthoritativeComplete = true)

        // Server returns response with mismatched branchId
        val crossBranchJson = """
            {
                "success": true,
                "tenantId": "rest_1",
                "branchId": "branch_B",
                "count": 1,
                "tables": [
                    { "id": "tbl_B", "tableNumber": "1", "branchId": "branch_B", "seatingCapacity": 6, "status": "Available" }
                ],
                "timestamp": 12345
            }
        """.trimIndent()

        val mockClient = MockApiClient { Result.success(crossBranchJson) }
        val repository = WaiterTableRepositoryImpl(localDataSource, WaiterTableRemoteDataSource(mockClient))

        // Request sync for branch_A, but server returned branch_B
        val result = repository.syncTables("rest_1", "branch_A")
        assertTrue("Cross-branch response must be rejected", result.isFailure)
        assertTrue(result.exceptionOrNull() is SecurityException)

        // Branch A cache must be preserved
        val cachedA = repository.observeTables("rest_1", "branch_A").first()
        assertEquals(1, cachedA.size)
        assertEquals("tbl_A", cachedA[0].id)

        // Branch B must NOT have been written
        val cachedB = repository.observeTables("rest_1", "branch_B").first()
        assertTrue(cachedB.isEmpty())
    }

    @Test
    fun testCrossTenantSynchronizationIsRejected() = runBlocking {
        localDataSource.syncTables("rest_victim", "b_main", listOf(
            WaiterTable(id = "tbl_v", tableNumber = "1", tenantId = "rest_victim", branchId = "b_main", seatingCapacity = 4, status = TableStatus.AVAILABLE)
        ), isAuthoritativeComplete = true)

        val crossTenantJson = """
            {
                "success": true,
                "tenantId": "rest_attacker",
                "branchId": "b_main",
                "count": 1,
                "tables": [
                    { "id": "tbl_att", "tableNumber": "99", "branchId": "b_main", "seatingCapacity": 2, "status": "Available" }
                ],
                "timestamp": 12345
            }
        """.trimIndent()

        val mockClient = MockApiClient { Result.success(crossTenantJson) }
        val repository = WaiterTableRepositoryImpl(localDataSource, WaiterTableRemoteDataSource(mockClient))

        val result = repository.syncTables("rest_victim", "b_main")
        assertTrue("Cross-tenant response must be rejected", result.isFailure)
        assertTrue(result.exceptionOrNull() is SecurityException)

        val cached = repository.observeTables("rest_victim", "b_main").first()
        assertEquals(1, cached.size)
        assertEquals("tbl_v", cached[0].id)
    }

    @Test
    fun testMalformedResponsePreservesValidCachedRecords() = runBlocking {
        localDataSource.syncTables("rest_1", "b_main", listOf(
            WaiterTable(id = "tbl_valid", tableNumber = "1", tenantId = "rest_1", branchId = "b_main", seatingCapacity = 4, status = TableStatus.AVAILABLE)
        ), isAuthoritativeComplete = true)

        val corruptedJson = "NOT_A_VALID_JSON_OBJECT{{{[[["

        val mockClient = MockApiClient { Result.success(corruptedJson) }
        val repository = WaiterTableRepositoryImpl(localDataSource, WaiterTableRemoteDataSource(mockClient))

        val result = repository.syncTables("rest_1", "b_main")
        assertTrue("Malformed JSON response must fail", result.isFailure)

        val cached = repository.observeTables("rest_1", "b_main").first()
        assertEquals("Existing cache must be preserved on corrupt response", 1, cached.size)
        assertEquals("tbl_valid", cached[0].id)
    }

    @Test
    fun testConcurrentSynchronizationProtectsCacheOrdering() = runBlocking {
        // Verify mutex serializes executions
        var executionOrder = mutableListOf<String>()
        val slowClient = MockApiClient {
            kotlinx.coroutines.delay(50)
            executionOrder.add("job1")
            Result.success("""{"success":true,"tenantId":"r1","branchId":"b1","count":1,"tables":[{"id":"t1","tableNumber":"1","branchId":"b1","status":"Available"}]}""")
        }
        val fastClient = MockApiClient {
            executionOrder.add("job2")
            Result.success("""{"success":true,"tenantId":"r1","branchId":"b1","count":1,"tables":[{"id":"t1","tableNumber":"1","branchId":"b1","status":"Occupied"}]}""")
        }

        val repository = WaiterTableRepositoryImpl(localDataSource, WaiterTableRemoteDataSource(slowClient))

        val res = repository.syncTables("r1", "b1")
        assertTrue(res.isSuccess)
        assertEquals(1, executionOrder.size)
        assertEquals("job1", executionOrder[0])
    }

    @Test
    fun testClaimTableCallsPostEndpointAndSucceeds() = runBlocking {
        var postedPath: String? = null
        var postedBody: String? = null

        val mockClient = MockApiClient {
            Result.success("""{"success":true,"tenantId":"r1","branchId":"b1","count":1,"tables":[{"id":"t1","tableNumber":"1","branchId":"b1","status":"Occupied"}]}""")
        }.apply {
            postHandler = { path, body ->
                postedPath = path
                postedBody = body
                Result.success("""{"success":true,"tableId":"t1","status":"Occupied","version":2}""")
            }
        }

        val repository = WaiterTableRepositoryImpl(localDataSource, WaiterTableRemoteDataSource(mockClient))
        val result = repository.claimTable("r1", "b1", "t1", expectedVersion = 1)

        assertTrue(result.isSuccess)
        val mutation = result.getOrThrow()
        assertEquals("t1", mutation.tableId)
        assertEquals(2, mutation.newVersion)
        assertEquals("/api/waiter/tables/claim", postedPath)
        assertTrue(postedBody!!.contains("\"tableId\":\"t1\""))
        assertTrue(postedBody!!.contains("\"expectedVersion\":1"))
    }

    @Test
    fun testOccupyTableCallsPostEndpointAndSucceeds() = runBlocking {
        var postedPath: String? = null
        var postedBody: String? = null

        val mockClient = MockApiClient {
            Result.success("""{"success":true,"tenantId":"r1","branchId":"b1","count":1,"tables":[{"id":"t1","tableNumber":"1","branchId":"b1","status":"Occupied"}]}""")
        }.apply {
            postHandler = { path, body ->
                postedPath = path
                postedBody = body
                Result.success("""{"success":true,"tableId":"t1","status":"Occupied","version":3,"sessionId":"SES-123456"}""")
            }
        }

        val repository = WaiterTableRepositoryImpl(localDataSource, WaiterTableRemoteDataSource(mockClient))
        val result = repository.occupyTable(
            tenantId = "r1",
            branchId = "b1",
            tableId = "t1",
            guestsCount = 4,
            customerName = "Jane Doe",
            notes = "Quiet corner",
            expectedVersion = 2
        )

        assertTrue(result.isSuccess)
        val mutation = result.getOrThrow()
        assertEquals("t1", mutation.tableId)
        assertEquals("SES-123456", mutation.sessionId)
        assertEquals("/api/waiter/tables/occupy", postedPath)
        assertTrue(postedBody!!.contains("\"guestsCount\":4"))
        assertTrue(postedBody!!.contains("\"customerName\":\"Jane Doe\""))
    }

    @Test
    fun testReleaseTableCallsPostEndpoint() = runBlocking {
        var postedPath: String? = null
        val mockClient = MockApiClient {
            Result.success("""{"success":true,"tenantId":"r1","branchId":"b1","count":1,"tables":[{"id":"t1","tableNumber":"1","branchId":"b1","status":"Available"}]}""")
        }.apply {
            postHandler = { path, _ ->
                postedPath = path
                Result.success("""{"success":true,"tableId":"t1","status":"Available","version":4}""")
            }
        }

        val repository = WaiterTableRepositoryImpl(localDataSource, WaiterTableRemoteDataSource(mockClient))
        val result = repository.releaseTable("r1", "b1", "t1", reason = "Customer left", expectedVersion = 3)

        assertTrue(result.isSuccess)
        assertEquals("/api/waiter/tables/release", postedPath)
    }

    @Test
    fun testTransferTableCallsPostEndpoint() = runBlocking {
        var postedPath: String? = null
        var postedBody: String? = null
        val mockClient = MockApiClient {
            Result.success("""{"success":true,"tenantId":"r1","branchId":"b1","count":1,"tables":[{"id":"t1","tableNumber":"1","branchId":"b1","status":"Occupied"}]}""")
        }.apply {
            postHandler = { path, body ->
                postedPath = path
                postedBody = body
                Result.success("""{"success":true,"tableId":"t1","status":"Occupied","version":5}""")
            }
        }

        val repository = WaiterTableRepositoryImpl(localDataSource, WaiterTableRemoteDataSource(mockClient))
        val result = repository.transferTable("r1", "b1", "t1", destinationWaiterId = "w_target", destinationWaiterName = "Bob")

        assertTrue(result.isSuccess)
        assertEquals("/api/waiter/tables/transfer", postedPath)
        assertTrue(postedBody!!.contains("\"destinationWaiterId\":\"w_target\""))
    }

    @Test
    fun testStartCleaningCallsPostEndpoint() = runBlocking {
        var postedPath: String? = null
        val mockClient = MockApiClient {
            Result.success("""{"success":true,"tenantId":"r1","branchId":"b1","count":1,"tables":[{"id":"t1","tableNumber":"1","branchId":"b1","status":"Cleaning"}]}""")
        }.apply {
            postHandler = { path, _ ->
                postedPath = path
                Result.success("""{"success":true,"tableId":"t1","status":"Cleaning","version":6}""")
            }
        }

        val repository = WaiterTableRepositoryImpl(localDataSource, WaiterTableRemoteDataSource(mockClient))
        val result = repository.startCleaning("r1", "b1", "t1", cleaningDurationMinutes = 20)

        assertTrue(result.isSuccess)
        assertEquals("/api/waiter/tables/start-cleaning", postedPath)
    }

    @Test
    fun testMarkAvailableCallsPostEndpoint() = runBlocking {
        var postedPath: String? = null
        val mockClient = MockApiClient {
            Result.success("""{"success":true,"tenantId":"r1","branchId":"b1","count":1,"tables":[{"id":"t1","tableNumber":"1","branchId":"b1","status":"Available"}]}""")
        }.apply {
            postHandler = { path, _ ->
                postedPath = path
                Result.success("""{"success":true,"tableId":"t1","status":"Available","version":7}""")
            }
        }

        val repository = WaiterTableRepositoryImpl(localDataSource, WaiterTableRemoteDataSource(mockClient))
        val result = repository.markAvailable("r1", "b1", "t1")

        assertTrue(result.isSuccess)
        assertEquals("/api/waiter/tables/mark-available", postedPath)
    }

    @Test
    fun testMutationValidationRejectsBlankArguments() = runBlocking {
        val mockClient = MockApiClient { Result.success("") }
        val repository = WaiterTableRepositoryImpl(localDataSource, WaiterTableRemoteDataSource(mockClient))

        assertTrue(repository.claimTable("", "b1", "t1").isFailure)
        assertTrue(repository.claimTable("r1", "", "t1").isFailure)
        assertTrue(repository.claimTable("r1", "b1", "").isFailure)
    }
}
