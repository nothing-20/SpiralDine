package com.spiraldine.waiter.ui

import com.spiraldine.waiter.data.model.TableDetails
import com.spiraldine.waiter.data.model.TableMutationException
import com.spiraldine.waiter.data.model.TableMutationResult
import com.spiraldine.waiter.data.model.TableStatus
import com.spiraldine.waiter.data.model.TableSubStatus
import com.spiraldine.waiter.data.model.WaiterTable
import com.spiraldine.waiter.data.repository.WaiterTableRepository
import com.spiraldine.waiter.ui.floorplan.ALL_SECTIONS
import com.spiraldine.waiter.ui.floorplan.FloorPlanUiState
import com.spiraldine.waiter.ui.floorplan.FloorPlanViewModel
import com.spiraldine.waiter.ui.floorplan.MutationState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FloorPlanViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private class FakeRepository : WaiterTableRepository {
        val tablesFlow = MutableStateFlow<List<WaiterTable>>(emptyList())
        var syncResult: Result<List<WaiterTable>> = Result.success(emptyList())
        var syncCallCount = 0

        override fun observeTables(tenantId: String, branchId: String): Flow<List<WaiterTable>> {
            return tablesFlow.map { list ->
                list.filter { it.tenantId == tenantId && it.branchId == branchId }
            }
        }

        override fun observeTable(tenantId: String, branchId: String, tableId: String): Flow<WaiterTable?> {
            return tablesFlow.map { list -> list.find { it.id == tableId } }
        }

        override suspend fun syncTables(tenantId: String, branchId: String): Result<List<WaiterTable>> {
            syncCallCount++
            return syncResult
        }

        override suspend fun fetchTableDetails(tableId: String): Result<TableDetails> {
            return Result.failure(UnsupportedOperationException())
        }

        override suspend fun clearBranchCache(tenantId: String, branchId: String) {
            tablesFlow.value = tablesFlow.value.filter { it.tenantId != tenantId || it.branchId != branchId }
        }

        override suspend fun clearAllCache() {
            tablesFlow.value = emptyList()
        }

        var lastClaimedTableId: String? = null
        var lastOccupiedGuests: Int? = null
        var lastReleasedReason: String? = null
        var lastCleaningMinutes: Int? = null
        var lastTransferredWaiterId: String? = null
        var lastAssignedWaiterId: String? = null
        var lastMarkedAvailableTableId: String? = null
        var lastIdempotencyKey: String? = null
        var claimCallCount = 0
        var mutationResult: Result<TableMutationResult> = Result.success(
            TableMutationResult(true, "t1", "Available", 2)
        )

        override suspend fun claimTable(
            tenantId: String,
            branchId: String,
            tableId: String,
            expectedVersion: Int?,
            idempotencyKey: String
        ): Result<TableMutationResult> {
            lastClaimedTableId = tableId
            lastIdempotencyKey = idempotencyKey
            claimCallCount++
            return mutationResult
        }

        override suspend fun releaseTable(
            tenantId: String,
            branchId: String,
            tableId: String,
            reason: String?,
            expectedVersion: Int?,
            idempotencyKey: String
        ): Result<TableMutationResult> {
            lastReleasedReason = reason
            return mutationResult
        }

        override suspend fun occupyTable(
            tenantId: String,
            branchId: String,
            tableId: String,
            guestsCount: Int,
            customerName: String?,
            notes: String?,
            reservationId: String?,
            managerOverride: Boolean,
            expectedVersion: Int?,
            idempotencyKey: String
        ): Result<TableMutationResult> {
            lastOccupiedGuests = guestsCount
            return mutationResult
        }

        override suspend fun assignWaiter(
            tenantId: String,
            branchId: String,
            tableId: String,
            targetWaiterId: String,
            targetWaiterName: String?,
            expectedVersion: Int?,
            idempotencyKey: String
        ): Result<TableMutationResult> {
            lastAssignedWaiterId = targetWaiterId
            return mutationResult
        }

        override suspend fun transferTable(
            tenantId: String,
            branchId: String,
            tableId: String,
            destinationWaiterId: String,
            destinationWaiterName: String?,
            transferReason: String?,
            expectedVersion: Int?,
            idempotencyKey: String
        ): Result<TableMutationResult> {
            lastTransferredWaiterId = destinationWaiterId
            return mutationResult
        }

        override suspend fun startCleaning(
            tenantId: String,
            branchId: String,
            tableId: String,
            cleaningDurationMinutes: Int?,
            managerOverride: Boolean,
            expectedVersion: Int?,
            idempotencyKey: String
        ): Result<TableMutationResult> {
            lastCleaningMinutes = cleaningDurationMinutes
            return mutationResult
        }

        override suspend fun markAvailable(
            tenantId: String,
            branchId: String,
            tableId: String,
            expectedVersion: Int?,
            idempotencyKey: String
        ): Result<TableMutationResult> {
            lastMarkedAvailableTableId = tableId
            return mutationResult
        }
    }

    private lateinit var fakeRepo: FakeRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fakeRepo = FakeRepository()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun sampleTable(
        id: String,
        tableNumber: String = "1",
        tenantId: String = "rest_01",
        branchId: String = "b_main",
        floor: String = "Main Floor",
        section: String = "General",
        capacity: Int = 4,
        isCapacityUnverified: Boolean = false,
        status: TableStatus = TableStatus.AVAILABLE,
        subStatus: TableSubStatus = TableSubStatus.NONE,
        isActive: Boolean = true,
        isArchived: Boolean = false
    ) = WaiterTable(
        id = id,
        tableNumber = tableNumber,
        tenantId = tenantId,
        branchId = branchId,
        floor = floor,
        section = section,
        seatingCapacity = capacity,
        isCapacityUnverified = isCapacityUnverified,
        status = status,
        subStatus = subStatus,
        isActive = isActive,
        isArchived = isArchived
    )

    @Test
    fun testInitialLoadingStateBeforeEmission() = runTest(testDispatcher) {
        // Repository has not emitted yet, sync is in progress
        fakeRepo.syncResult = Result.success(emptyList())
        val vm = FloorPlanViewModel("rest_01", "b_main", fakeRepo)

        // Before coroutines advance, state is Loading
        assertEquals(FloorPlanUiState.Loading, vm.uiState.value)
    }

    @Test
    fun testFloorFiltering() = runTest(testDispatcher) {
        val tables = listOf(
            sampleTable("t1", "1", floor = "Ground Floor", section = "Indoor"),
            sampleTable("t2", "2", floor = "Ground Floor", section = "Patio"),
            sampleTable("t3", "101", floor = "Rooftop", section = "Lounge")
        )
        fakeRepo.tablesFlow.value = tables
        fakeRepo.syncResult = Result.success(tables)

        val vm = FloorPlanViewModel("rest_01", "b_main", fakeRepo)
        advanceUntilIdle()

        val state = vm.uiState.value as FloorPlanUiState.Success
        // Default selected floor is the first alphabetically ("Ground Floor")
        assertEquals("Ground Floor", state.selectedFloor)
        assertEquals(2, state.displayedTables.size)
        assertTrue(state.displayedTables.all { it.floor == "Ground Floor" })

        // Switch to Rooftop
        vm.selectFloor("Rooftop")
        advanceUntilIdle()

        val updatedState = vm.uiState.value as FloorPlanUiState.Success
        assertEquals("Rooftop", updatedState.selectedFloor)
        assertEquals(1, updatedState.displayedTables.size)
        assertEquals("t3", updatedState.displayedTables[0].id)
    }

    @Test
    fun testSectionFiltering() = runTest(testDispatcher) {
        val tables = listOf(
            sampleTable("t1", "1", floor = "Main Floor", section = "AC Dining"),
            sampleTable("t2", "2", floor = "Main Floor", section = "Patio"),
            sampleTable("t3", "3", floor = "Main Floor", section = "AC Dining")
        )
        fakeRepo.tablesFlow.value = tables
        fakeRepo.syncResult = Result.success(tables)

        val vm = FloorPlanViewModel("rest_01", "b_main", fakeRepo)
        advanceUntilIdle()

        // Filter by specific section "Patio"
        vm.selectSection("Patio")
        advanceUntilIdle()

        val state = vm.uiState.value as FloorPlanUiState.Success
        assertEquals("Patio", state.selectedSection)
        assertEquals(1, state.displayedTables.size)
        assertEquals("t2", state.displayedTables[0].id)
    }

    @Test
    fun testAllSectionsFiltering() = runTest(testDispatcher) {
        val tables = listOf(
            sampleTable("t1", "1", floor = "Main Floor", section = "AC Dining"),
            sampleTable("t2", "2", floor = "Main Floor", section = "Patio")
        )
        fakeRepo.tablesFlow.value = tables
        fakeRepo.syncResult = Result.success(tables)

        val vm = FloorPlanViewModel("rest_01", "b_main", fakeRepo)
        advanceUntilIdle()

        // Default is ALL_SECTIONS -> shows both t1 and t2
        val state = vm.uiState.value as FloorPlanUiState.Success
        assertEquals(ALL_SECTIONS, state.selectedSection)
        assertEquals(2, state.displayedTables.size)
    }

    @Test
    fun testEmptyFloorHandling() = runTest(testDispatcher) {
        val tables = listOf(
            sampleTable("t1", "1", floor = "Main Floor", section = "General")
        )
        fakeRepo.tablesFlow.value = tables
        fakeRepo.syncResult = Result.success(tables)

        val vm = FloorPlanViewModel("rest_01", "b_main", fakeRepo)
        advanceUntilIdle()

        // Filter by nonexistent section
        vm.selectSection("NonExistentSection")
        advanceUntilIdle()

        val state = vm.uiState.value as FloorPlanUiState.Success
        assertEquals(0, state.displayedTables.size)
    }

    @Test
    fun testUnknownTableStatusPreservedAndNonActionable() = runTest(testDispatcher) {
        val tables = listOf(
            sampleTable("t_unk", "99", status = TableStatus.UNKNOWN)
        )
        fakeRepo.tablesFlow.value = tables
        fakeRepo.syncResult = Result.success(tables)

        val vm = FloorPlanViewModel("rest_01", "b_main", fakeRepo)
        advanceUntilIdle()

        val state = vm.uiState.value as FloorPlanUiState.Success
        val table = state.displayedTables.first()
        assertEquals(TableStatus.UNKNOWN, table.status)
        assertFalse("Unknown status must NEVER be actionable", table.isActionable)
        assertFalse("Unknown status must NEVER be seatable", table.isSeatable)
    }

    @Test
    fun testInvalidSeatingCapacityIdentified() = runTest(testDispatcher) {
        val tables = listOf(
            sampleTable("t_cap", "5", capacity = 0, isCapacityUnverified = true, status = TableStatus.AVAILABLE)
        )
        fakeRepo.tablesFlow.value = tables
        fakeRepo.syncResult = Result.success(tables)

        val vm = FloorPlanViewModel("rest_01", "b_main", fakeRepo)
        advanceUntilIdle()

        val state = vm.uiState.value as FloorPlanUiState.Success
        val table = state.displayedTables.first()
        assertEquals(0, table.seatingCapacity)
        assertTrue(table.isCapacityUnverified)
        assertFalse("Table with unverified capacity must not be seatable", table.isSeatable)
    }

    @Test
    fun testArchivedTableExclusion() = runTest(testDispatcher) {
        val tables = listOf(
            sampleTable("t_active", "1", isActive = true, isArchived = false),
            sampleTable("t_archived", "2", isActive = true, isArchived = true),
            sampleTable("t_inactive", "3", isActive = false, isArchived = false)
        )
        fakeRepo.tablesFlow.value = tables
        fakeRepo.syncResult = Result.success(tables)

        val vm = FloorPlanViewModel("rest_01", "b_main", fakeRepo)
        advanceUntilIdle()

        val state = vm.uiState.value as FloorPlanUiState.Success
        assertEquals(1, state.displayedTables.size)
        assertEquals("t_active", state.displayedTables[0].id)
    }

    @Test
    fun testOfflineCachedStatePreservesTables() = runTest(testDispatcher) {
        // Cache has existing tables
        val cached = listOf(sampleTable("t1", "1"))
        fakeRepo.tablesFlow.value = cached
        // Sync fails with network error
        fakeRepo.syncResult = Result.failure(Exception("HTTP 503 Outage"))

        val vm = FloorPlanViewModel("rest_01", "b_main", fakeRepo)
        advanceUntilIdle()

        val state = vm.uiState.value as FloorPlanUiState.Success
        assertTrue("Must indicate offline state", state.isOffline)
        assertEquals("HTTP 503 Outage", state.syncError)
        assertEquals(1, state.displayedTables.size)
        assertEquals("t1", state.displayedTables[0].id)
    }

    @Test
    fun testOfflineStateWithoutCacheDisplaysEmptyOfflineNotice() = runTest(testDispatcher) {
        fakeRepo.tablesFlow.value = emptyList()
        fakeRepo.syncResult = Result.failure(Exception("Connection timeout"))

        val vm = FloorPlanViewModel("rest_01", "b_main", fakeRepo)
        advanceUntilIdle()

        val state = vm.uiState.value as FloorPlanUiState.Empty
        assertTrue(state.isOffline)
        assertTrue(state.message.contains("No cached tables"))
    }

    @Test
    fun testRefreshFailurePreservesCachedData() = runTest(testDispatcher) {
        val cached = listOf(sampleTable("t1", "1"), sampleTable("t2", "2"))
        fakeRepo.tablesFlow.value = cached
        fakeRepo.syncResult = Result.success(cached)

        val vm = FloorPlanViewModel("rest_01", "b_main", fakeRepo)
        advanceUntilIdle()

        // Now simulate a subsequent refresh failure
        fakeRepo.syncResult = Result.failure(Exception("Network dropped"))
        vm.refresh()
        advanceUntilIdle()

        val state = vm.uiState.value as FloorPlanUiState.Success
        assertEquals(2, state.displayedTables.size)
        assertTrue(state.isOffline)
        assertEquals("Network dropped", state.syncError)
    }

    @Test
    fun testBranchSwitchingAndStateIsolation() = runTest(testDispatcher) {
        val allTables = listOf(
            sampleTable("t_b1", "1", branchId = "branch_1"),
            sampleTable("t_b2", "1", branchId = "branch_2")
        )
        fakeRepo.tablesFlow.value = allTables
        fakeRepo.syncResult = Result.success(allTables)

        val vm1 = FloorPlanViewModel("rest_01", "branch_1", fakeRepo)
        val vm2 = FloorPlanViewModel("rest_01", "branch_2", fakeRepo)
        advanceUntilIdle()

        val state1 = vm1.uiState.value as FloorPlanUiState.Success
        val state2 = vm2.uiState.value as FloorPlanUiState.Success

        assertEquals(1, state1.displayedTables.size)
        assertEquals("t_b1", state1.displayedTables[0].id)

        assertEquals(1, state2.displayedTables.size)
        assertEquals("t_b2", state2.displayedTables[0].id)
    }

    @Test
    fun testNoUnauthorizedTableFieldsRendered() = runTest(testDispatcher) {
        val table = sampleTable("t1", "1")
        fakeRepo.tablesFlow.value = listOf(table)
        fakeRepo.syncResult = Result.success(listOf(table))

        val vm = FloorPlanViewModel("rest_01", "b_main", fakeRepo)
        advanceUntilIdle()

        val state = vm.uiState.value as FloorPlanUiState.Success
        val renderedTable = state.displayedTables.first()

        // Verify structural domain model guarantees: zero customer phone or order amounts
        val tableClass = renderedTable.javaClass
        val fieldNames = tableClass.declaredFields.map { it.name }
        assertFalse("WaiterTable must NEVER declare customerPhone", fieldNames.contains("customerPhone"))
        assertFalse("WaiterTable must NEVER declare customerName", fieldNames.contains("customerName"))
        assertFalse("WaiterTable must NEVER declare currentOrderTotal", fieldNames.contains("currentOrderTotal"))
        assertFalse("WaiterTable must NEVER declare activeOrderId", fieldNames.contains("activeOrderId"))
    }

    @Test
    fun testBlankTenantOrBranchArgumentsFailFast() {
        var failed = false
        try {
            FloorPlanViewModel("", "b_main", fakeRepo)
        } catch (_: IllegalArgumentException) {
            failed = true
        }
        assertTrue("Blank tenantId must throw IllegalArgumentException", failed)

        failed = false
        try {
            FloorPlanViewModel("rest_01", "   ", fakeRepo)
        } catch (_: IllegalArgumentException) {
            failed = true
        }
        assertTrue("Blank branchId must throw IllegalArgumentException", failed)
    }

    @Test
    fun testClaimTableSuccessUpdatesMutationState() = runTest(testDispatcher) {
        val vm = FloorPlanViewModel("rest_01", "b_main", fakeRepo)
        advanceUntilIdle()

        val table = sampleTable("t1", "1")
        vm.claimTable(table)
        advanceUntilIdle()

        assertEquals("t1", fakeRepo.lastClaimedTableId)
        assertTrue("Mutation state must be Success", vm.mutationState.value is MutationState.Success)
    }

    @Test
    fun testOccupyTableSuccessInvokesRepoAndRefreshes() = runTest(testDispatcher) {
        val vm = FloorPlanViewModel("rest_01", "b_main", fakeRepo)
        advanceUntilIdle()

        val table = sampleTable("t1", "1")
        vm.occupyTable(table, guestsCount = 4, customerName = "John", notes = "Window")
        advanceUntilIdle()

        assertEquals(4, fakeRepo.lastOccupiedGuests)
        assertTrue(vm.mutationState.value is MutationState.Success)
    }

    @Test
    fun testReleaseTableSuccess() = runTest(testDispatcher) {
        val vm = FloorPlanViewModel("rest_01", "b_main", fakeRepo)
        advanceUntilIdle()

        val table = sampleTable("t1", "1")
        vm.releaseTable(table, reason = "Departed")
        advanceUntilIdle()

        assertEquals("Departed", fakeRepo.lastReleasedReason)
        assertTrue(vm.mutationState.value is MutationState.Success)
    }

    @Test
    fun testTransferTableSuccess() = runTest(testDispatcher) {
        val vm = FloorPlanViewModel("rest_01", "b_main", fakeRepo)
        advanceUntilIdle()

        val table = sampleTable("t1", "1")
        vm.transferTable(table, destinationWaiterId = "waiter_99", destinationWaiterName = "Alice", transferReason = "Break")
        advanceUntilIdle()

        assertEquals("waiter_99", fakeRepo.lastTransferredWaiterId)
        assertTrue(vm.mutationState.value is MutationState.Success)
    }

    @Test
    fun testStartCleaningSuccess() = runTest(testDispatcher) {
        val vm = FloorPlanViewModel("rest_01", "b_main", fakeRepo)
        advanceUntilIdle()

        val table = sampleTable("t1", "1")
        vm.startCleaning(table, cleaningDurationMinutes = 15)
        advanceUntilIdle()

        assertEquals(15, fakeRepo.lastCleaningMinutes)
        assertTrue(vm.mutationState.value is MutationState.Success)
    }

    @Test
    fun testMarkAvailableSuccess() = runTest(testDispatcher) {
        val vm = FloorPlanViewModel("rest_01", "b_main", fakeRepo)
        advanceUntilIdle()

        val table = sampleTable("t1", "1")
        vm.markAvailable(table)
        advanceUntilIdle()

        assertEquals("t1", fakeRepo.lastMarkedAvailableTableId)
        assertTrue(vm.mutationState.value is MutationState.Success)
    }

    @Test
    fun testVersionConflictSetsErrorStateAndTriggersRefresh() = runTest(testDispatcher) {
        fakeRepo.mutationResult = Result.failure(
            TableMutationException("VERSION_CONFLICT", 409, "Version conflict detected")
        )

        val vm = FloorPlanViewModel("rest_01", "b_main", fakeRepo)
        advanceUntilIdle()
        val initialSyncCalls = fakeRepo.syncCallCount

        val table = sampleTable("t1", "1")
        vm.claimTable(table)
        advanceUntilIdle()

        val state = vm.mutationState.value as MutationState.Error
        assertEquals("VERSION_CONFLICT", state.code)
        assertTrue(state.canRetry)
        assertTrue("Sync should be automatically re-triggered on version conflict", fakeRepo.syncCallCount > initialSyncCalls)
    }

    @Test
    fun testRetryMutationReusesOriginalIdempotencyKey() = runTest(testDispatcher) {
        val vm = FloorPlanViewModel("rest_01", "b_main", fakeRepo)
        advanceUntilIdle()

        fakeRepo.mutationResult = Result.failure(
            TableMutationException("NETWORK_TIMEOUT", 504, "Gateway Timeout", isRetryable = true)
        )

        val table = sampleTable("t1", "1")
        vm.claimTable(table)
        advanceUntilIdle()

        assertTrue(vm.mutationState.value is MutationState.Error)
        val firstKey = fakeRepo.lastIdempotencyKey
        assertNotNull("Idempotency key must be generated", firstKey)

        // Retry the mutation
        vm.retryLastMutation()
        advanceUntilIdle()

        val secondKey = fakeRepo.lastIdempotencyKey
        assertEquals("Retry must reuse the identical idempotency key to prevent double execution", firstKey, secondKey)
        assertEquals(2, fakeRepo.claimCallCount)
    }

    @Test
    fun testRapidDoubleTapDebouncingDoesNotFireTwice() = runTest(testDispatcher) {
        val vm = FloorPlanViewModel("rest_01", "b_main", fakeRepo)
        advanceUntilIdle()

        val table = sampleTable("t1", "1")
        // Rapid double invocation without advancing coroutines
        vm.claimTable(table)
        vm.claimTable(table)
        advanceUntilIdle()

        assertEquals("Double tap while in progress must be debounced to exactly 1 execution", 1, fakeRepo.claimCallCount)
    }

    @Test
    fun testTableWithUnverifiedVersionRejectsMutationImmediately() = runTest(testDispatcher) {
        val vm = FloorPlanViewModel("rest_01", "b_main", fakeRepo)
        advanceUntilIdle()

        val unverifiedTable = WaiterTable(
            id = "t_unverified",
            tableNumber = "99",
            tenantId = "rest_01",
            branchId = "b_main",
            seatingCapacity = 4,
            status = TableStatus.AVAILABLE,
            version = 1,
            isVersionUnverified = true
        )

        vm.claimTable(unverifiedTable)
        advanceUntilIdle()

        val state = vm.mutationState.value as MutationState.Error
        assertEquals("INVALID_TABLE_VERSION", state.code)
        assertFalse("Unverified version mutation is not retryable without state refresh", state.canRetry)
        assertEquals("Must not execute network call for unverified table version", 0, fakeRepo.claimCallCount)
    }
}
