package com.spiraldine.kitchen

import com.spiraldine.kitchen.data.local.*
import com.spiraldine.kitchen.data.repository.*
import com.spiraldine.kitchen.data.util.KitchenOrderStatusDeriver
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Phase 5 Kitchen Operational Workflows Test Suite.
 * Covers:
 * 1. Status derivation engine for single and multiple items
 * 2. Any item cooking derives order as PREPARING
 * 3. Partial item readiness derives order as PARTIALLY_READY
 * 4. All items ready derives order as READY
 * 5. All items served derives order as SERVED
 * 6. All items cancelled derives order as CANCELLED
 * 7. Single item status transition with optimistic Room mutation & DIRTY flag
 * 8. Bulk item status transition with parent order recalculation
 * 9. Queue drainage and server synchronization
 * 10. Concurrency conflict (409) reconciliation without infinite retry
 * 11. Permanent error (400) rejection handling
 * 12. Walk-in order payload creation & API delegation
 * 13. Unauthorized staff walk-in order rejection
 * 14. Remake item workflow (READY -> PREPARING)
 */
@OptIn(ExperimentalCoroutinesApi::class)
class KitchenPhase5WorkflowTest {

    private lateinit var orderDao: FakeOrderDao
    private lateinit var itemDao: FakeItemDao
    private lateinit var ticketDao: FakeTicketDao
    private lateinit var actionDao: FakeActionDao
    private lateinit var metadataDao: FakeMetadataDao

    private lateinit var queueManager: KitchenActionQueueManager
    private lateinit var syncManager: KitchenSyncManager
    private lateinit var repository: KitchenRepository
    private lateinit var fakeApiClient: FakePhase5ApiClient
    private lateinit var fakeAuthManager: FakeStaffAuthManager

    @Before
    fun setUp() {
        orderDao = FakeOrderDao()
        itemDao = FakeItemDao()
        ticketDao = FakeTicketDao()
        actionDao = FakeActionDao()
        metadataDao = FakeMetadataDao()

        queueManager = KitchenActionQueueManager(actionDao)
        fakeApiClient = FakePhase5ApiClient()
        fakeAuthManager = FakeStaffAuthManager()
        syncManager = KitchenSyncManager(
            actionDao = actionDao,
            itemDao = itemDao,
            apiClient = fakeApiClient,
            authManager = fakeAuthManager
        )
        repository = KitchenRepository(
            firestore = null,
            orderDao = orderDao,
            itemDao = itemDao,
            ticketDao = ticketDao,
            actionDao = actionDao,
            metadataDao = metadataDao,
            actionQueueManager = queueManager,
            syncManager = syncManager,
            apiClient = fakeApiClient
        )
    }

    private fun createOrder(
        orderId: String,
        status: String = "NEW",
        tenantId: String = "tenant_p5",
        branchId: String = "branch_main"
    ): KitchenOrderEntity {
        return KitchenOrderEntity(
            orderId,
            tenantId,
            branchId,
            "T-10",
            "Table 10",
            "tbl_10",
            "dine_in",
            status,
            1L,
            "2026-11-18T10:00:00.000Z",
            "2026-11-18T10:00:00.000Z",
            "normal",
            1200L,
            2,
            null,
            "Alice Smith",
            "SYNCED",
            System.currentTimeMillis()
        )
    }

    private fun createItem(
        itemId: String,
        orderId: String,
        name: String,
        status: String = "NOT_STARTED",
        station: String = "MAIN_KITCHEN",
        tenantId: String = "tenant_p5",
        branchId: String = "branch_main"
    ): KitchenOrderItemEntity {
        return KitchenOrderItemEntity(
            itemId,
            orderId,
            tenantId,
            branchId,
            "dish_$itemId",
            name,
            1,
            null,
            status,
            station,
            "main",
            15,
            true,
            null,
            null,
            null,
            null,
            null,
            "SYNCED",
            System.currentTimeMillis()
        )
    }

    // 1. Status derivation: all not started -> NEW
    @Test
    fun test01_orderStatusDerivation_allNotStartedIsNew() {
        val items = listOf(
            createItem("i1", "O1", "Butter Naan", status = "NOT_STARTED"),
            createItem("i2", "O1", "Paneer Tikka", status = "NOT_STARTED")
        )
        val derived = KitchenOrderStatusDeriver.deriveOrderStatus(items)
        assertEquals("NEW", derived)
    }

    // 2. Status derivation: any cooking -> PREPARING
    @Test
    fun test02_orderStatusDerivation_anyCookingIsPreparing() {
        val items = listOf(
            createItem("i1", "O1", "Butter Naan", status = "PREPARING"),
            createItem("i2", "O1", "Paneer Tikka", status = "NOT_STARTED")
        )
        val derived = KitchenOrderStatusDeriver.deriveOrderStatus(items)
        assertEquals("PREPARING", derived)
    }

    // 3. Status derivation: some ready -> PARTIALLY_READY
    @Test
    fun test03_orderStatusDerivation_someReadyIsPartiallyReady() {
        val items1 = listOf(
            createItem("i1", "O1", "Butter Naan", status = "READY"),
            createItem("i2", "O1", "Paneer Tikka", status = "PREPARING")
        )
        assertEquals("PARTIALLY_READY", KitchenOrderStatusDeriver.deriveOrderStatus(items1))

        val items2 = listOf(
            createItem("i1", "O1", "Butter Naan", status = "READY"),
            createItem("i2", "O1", "Paneer Tikka", status = "NOT_STARTED")
        )
        assertEquals("PARTIALLY_READY", KitchenOrderStatusDeriver.deriveOrderStatus(items2))
    }

    // 4. Status derivation: all ready -> READY
    @Test
    fun test04_orderStatusDerivation_allReadyIsReady() {
        val items = listOf(
            createItem("i1", "O1", "Butter Naan", status = "READY"),
            createItem("i2", "O1", "Paneer Tikka", status = "READY")
        )
        val derived = KitchenOrderStatusDeriver.deriveOrderStatus(items)
        assertEquals("READY", derived)

        // Mixture of READY and SERVED is also considered READY (order is fully cooked)
        val itemsMixed = listOf(
            createItem("i1", "O1", "Butter Naan", status = "SERVED"),
            createItem("i2", "O1", "Paneer Tikka", status = "READY")
        )
        assertEquals("READY", KitchenOrderStatusDeriver.deriveOrderStatus(itemsMixed))
    }

    // 5. Status derivation: all served -> SERVED
    @Test
    fun test05_orderStatusDerivation_allServedIsServed() {
        val items = listOf(
            createItem("i1", "O1", "Butter Naan", status = "SERVED"),
            createItem("i2", "O1", "Paneer Tikka", status = "SERVED")
        )
        val derived = KitchenOrderStatusDeriver.deriveOrderStatus(items)
        assertEquals("SERVED", derived)
    }

    // 6. Status derivation: all cancelled -> CANCELLED
    @Test
    fun test06_orderStatusDerivation_allCancelledIsCancelled() {
        val items = listOf(
            createItem("i1", "O1", "Butter Naan", status = "CANCELLED"),
            createItem("i2", "O1", "Paneer Tikka", status = "CANCELLED")
        )
        val derived = KitchenOrderStatusDeriver.deriveOrderStatus(items)
        assertEquals("CANCELLED", derived)
    }

    // 7. Single item status transition with optimistic Room mutation & DIRTY flag
    @Test
    fun test07_singleItemStatusUpdate_optimisticRoomUpdate() = runTest {
        val order = createOrder("O-OPT-1", status = "NEW")
        val item1 = createItem("i1", "O-OPT-1", "Paneer Tikka", status = "NOT_STARTED")
        val item2 = createItem("i2", "O-OPT-1", "Butter Naan", status = "NOT_STARTED")

        orderDao.upsertOrder(order)
        itemDao.upsertItem(item1)
        itemDao.upsertItem(item2)

        // Chef starts cooking item 1
        repository.updateItemStatus(
            tenantId = "tenant_p5",
            branchId = "branch_main",
            orderId = "O-OPT-1",
            orderItemId = "i1",
            newStatus = "PREPARING",
            expectedCurrentStatus = "NOT_STARTED"
        )

        // Verify item updated in Room with DIRTY status
        val updatedItem1 = itemDao.getItemById("i1")
        assertNotNull(updatedItem1)
        assertEquals("PREPARING", updatedItem1?.status)
        assertEquals("DIRTY", updatedItem1?.syncStatus)

        // Verify parent order updated in Room to PREPARING with DIRTY status
        val updatedOrder = orderDao.getOrderById("O-OPT-1")
        assertNotNull(updatedOrder)
        assertEquals("PREPARING", updatedOrder?.status)
        assertEquals("DIRTY", updatedOrder?.syncStatus)

        // Verify action enqueued in Room queue
        val pendingActions = actionDao.getPendingActions("tenant_p5", "branch_main")
        assertEquals(1, pendingActions.size)
        assertEquals("ITEM_STATUS_UPDATE", pendingActions[0].actionType)
        assertEquals("i1", pendingActions[0].orderItemId)
        assertEquals("PREPARING", pendingActions[0].requestedTransition)
    }

    // 8. Bulk item status transition with parent order recalculation
    @Test
    fun test08_bulkItemStatusUpdate_optimisticRoomUpdate() = runTest {
        val order = createOrder("O-BULK-1", status = "NEW")
        val item1 = createItem("i1", "O-BULK-1", "Crispy Corn", status = "NOT_STARTED")
        val item2 = createItem("i2", "O-BULK-1", "Spring Rolls", status = "NOT_STARTED")

        orderDao.upsertOrder(order)
        itemDao.upsertItem(item1)
        itemDao.upsertItem(item2)

        // Chef marks all items ready
        repository.updateBulkItemStatus(
            tenantId = "tenant_p5",
            branchId = "branch_main",
            orderId = "O-BULK-1",
            orderItemIds = listOf("i1", "i2"),
            newStatus = "READY"
        )

        assertEquals("READY", itemDao.getItemById("i1")?.status)
        assertEquals("READY", itemDao.getItemById("i2")?.status)
        assertEquals("READY", orderDao.getOrderById("O-BULK-1")?.status)

        val allActions = actionDao.getAllActions()
        assertEquals(1, allActions.size)
        assertEquals("BULK_ITEM_STATUS_UPDATE", allActions[0].actionType)
        assertTrue(allActions[0].syncState in listOf("PENDING", "SYNCED"))
    }

    // 9. Queue drainage and server synchronization
    @Test
    fun test09_syncManagerDrain_processesPendingActionsIdempotently() = runTest {
        val action = queueManager.enqueueItemStatusUpdate(
            tenantId = "tenant_p5",
            branchId = "branch_main",
            orderId = "ORD-SYNC",
            orderItemId = "item_sync",
            requestedTransition = "READY",
            expectedPreviousStatus = "PREPARING"
        )

        fakeApiClient.setNextResponse(
            KitchenApiResult.Success(
                orderId = "ORD-SYNC",
                orderItemId = "item_sync",
                newStatus = "READY",
                orderStatus = "READY",
                orderVersion = 3L
            )
        )

        val drainResult = syncManager.drainQueue("tenant_p5", "branch_main")
        assertEquals(1, drainResult.processedCount)
        assertEquals(1, drainResult.successCount)
        assertEquals(0, drainResult.conflictCount)
        assertEquals(0, drainResult.failureCount)

        val storedAction = actionDao.getActionById(action.actionId)
        assertEquals("SYNCED", storedAction?.syncState)
    }

    // 10. Concurrency conflict (409) reconciliation without infinite retry
    @Test
    fun test10_concurrencyConflict409_reconcilesGracefully() = runTest {
        val action = queueManager.enqueueItemStatusUpdate(
            tenantId = "tenant_p5",
            branchId = "branch_main",
            orderId = "ORD-409",
            orderItemId = "item_409",
            requestedTransition = "PREPARING",
            expectedPreviousStatus = "NOT_STARTED"
        )

        fakeApiClient.setNextResponse(
            KitchenApiResult.Conflict409(
                message = "Concurrent item status conflict. Another chef already accepted.",
                currentStatus = "PREPARING"
            )
        )

        val drainResult = syncManager.drainQueue("tenant_p5", "branch_main")
        assertEquals(1, drainResult.processedCount)
        assertEquals(0, drainResult.successCount)
        assertEquals(1, drainResult.conflictCount)

        // Action marked CONFLICT_409 and not retried automatically
        val storedAction = actionDao.getActionById(action.actionId)
        assertEquals("CONFLICT_409", storedAction?.syncState)
        val remainingPending = actionDao.getPendingActions("tenant_p5", "branch_main")
        assertTrue(remainingPending.isEmpty())
    }

    // 11. Permanent error (400) rejection handling
    @Test
    fun test11_permanentError400_marksRejected() = runTest {
        val action = queueManager.enqueueItemStatusUpdate(
            tenantId = "tenant_p5",
            branchId = "branch_main",
            orderId = "ORD-BAD",
            orderItemId = "item_bad",
            requestedTransition = "INVALID_STATUS",
            expectedPreviousStatus = null
        )

        fakeApiClient.setNextResponse(
            KitchenApiResult.PermanentError(400, "Invalid status transition requested")
        )

        val drainResult = syncManager.drainQueue("tenant_p5", "branch_main")
        assertEquals(1, drainResult.processedCount)
        assertEquals(1, drainResult.failureCount)

        val storedAction = actionDao.getActionById(action.actionId)
        assertEquals("REJECTED_PERMANENT", storedAction?.syncState)
    }

    // 12. Walk-in order payload creation & API delegation
    @Test
    fun test12_walkInOrder_createsOrderSuccessfully() = runTest {
        fakeApiClient.setNextWalkInResponse(
            CreateOrderApiResult.Success("ORD-WALK-101", "KOT-101-R1")
        )

        val items = listOf(
            WalkInOrderItemInput(
                itemId = "item_naan_01",
                name = "Butter Naan",
                count = 2,
                price = 45.0,
                isVeg = true,
                station = "TANDOOR"
            )
        )

        val result = repository.createWalkInOrder(
            tenantId = "tenant_p5",
            branchId = "branch_main",
            tableNumber = "T-15",
            diningOption = "dine_in",
            customerName = "Walk-in Guest",
            items = items,
            idToken = "mock_staff_token"
        )

        assertTrue(result is CreateOrderApiResult.Success)
        val success = result as CreateOrderApiResult.Success
        assertEquals("ORD-WALK-101", success.orderId)
        assertEquals("KOT-101-R1", success.kotTicketId)
    }

    // 13. Unauthorized staff walk-in order rejection
    @Test
    fun test13_walkInOrder_unauthorizedStaffRejection() = runTest {
        fakeApiClient.setNextWalkInResponse(
            CreateOrderApiResult.Unauthorized401("Missing or expired staff ID token.")
        )

        val result = repository.createWalkInOrder(
            tenantId = "tenant_p5",
            branchId = "branch_main",
            tableNumber = "T-15",
            items = emptyList(),
            idToken = "invalid_token"
        )

        assertTrue(result is CreateOrderApiResult.Unauthorized401)
        assertEquals("Missing or expired staff ID token.", (result as CreateOrderApiResult.Unauthorized401).message)
    }

    // 14. Remake item workflow (READY -> PREPARING)
    @Test
    fun test14_remakeItemStatus_transitionsBackToPreparing() = runTest {
        val order = createOrder("O-REMAKE", status = "READY")
        val item1 = createItem("i_remake", "O-REMAKE", "Butter Naan", status = "READY")
        val item2 = createItem("i_keep", "O-REMAKE", "Dal Makhani", status = "READY")

        orderDao.upsertOrder(order)
        itemDao.upsertItem(item1)
        itemDao.upsertItem(item2)

        fakeApiClient.setNextResponse(
            KitchenApiResult.Success(
                orderId = "O-REMAKE",
                orderItemId = "i_remake",
                newStatus = "PREPARING",
                orderStatus = "PARTIALLY_READY",
                orderVersion = 2L
            )
        )

        // Chef taps Remake on Butter Naan
        repository.updateItemStatus(
            tenantId = "tenant_p5",
            branchId = "branch_main",
            orderId = "O-REMAKE",
            orderItemId = "i_remake",
            newStatus = "PREPARING",
            expectedCurrentStatus = "READY"
        )

        // Item transitions back to PREPARING
        assertEquals("PREPARING", itemDao.getItemById("i_remake")?.status)
        // Parent order transitions to PARTIALLY_READY because Dal Makhani is still READY
        assertEquals("PARTIALLY_READY", orderDao.getOrderById("O-REMAKE")?.status)
    }
}

class FakePhase5ApiClient : KitchenApiClient() {
    private var nextResponse: KitchenApiResult = KitchenApiResult.Success("ORD-1", "item_1", "READY", "PARTIALLY_READY", 2L)
    private var nextWalkInResponse: CreateOrderApiResult = CreateOrderApiResult.Success("ORD-MOCK-1", "KOT-MOCK-1")

    fun setNextResponse(res: KitchenApiResult) {
        nextResponse = res
    }

    fun setNextWalkInResponse(res: CreateOrderApiResult) {
        nextWalkInResponse = res
    }

    override suspend fun updateItemStatus(
        tenantId: String,
        orderId: String,
        orderItemId: String,
        status: String,
        ifMatchStatus: String?,
        reason: String?,
        idToken: String
    ): KitchenApiResult {
        return nextResponse
    }

    override suspend fun updateBulkItemStatus(
        tenantId: String,
        orderId: String,
        orderItemIds: List<String>,
        status: String,
        idToken: String
    ): KitchenApiResult {
        return nextResponse
    }

    override suspend fun createWalkInOrder(
        tenantId: String,
        branchId: String,
        tableNumber: String,
        tableName: String?,
        diningOption: String,
        customerName: String?,
        phone: String?,
        items: List<WalkInOrderItemInput>,
        kitchenNotes: String?,
        idToken: String
    ): CreateOrderApiResult {
        return nextWalkInResponse
    }
}
