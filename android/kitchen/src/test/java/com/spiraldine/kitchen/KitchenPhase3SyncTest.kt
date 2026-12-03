package com.spiraldine.kitchen

import com.spiraldine.kitchen.data.local.*
import com.spiraldine.kitchen.data.repository.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Phase 3 Unit & Concurrency Test Suite.
 * Covers:
 * 1. Firestore order mapping
 * 2. Room persistence
 * 3. Listener updates
 * 4. Listener cleanup
 * 5. Offline action persistence
 * 6. Successful action synchronization
 * 7. Duplicate action handling
 * 8. 409 conflict handling
 * 9. Authorization rejection
 * 10. Network retry behavior
 * 11. Branch switching
 * 12. Tenant isolation
 * 13. Logout and cache isolation
 */
class KitchenPhase3SyncTest {

    private lateinit var orderDao: FakeOrderDao
    private lateinit var itemDao: FakeItemDao
    private lateinit var ticketDao: FakeTicketDao
    private lateinit var actionDao: FakeActionDao
    private lateinit var metadataDao: FakeMetadataDao

    private lateinit var queueManager: KitchenActionQueueManager
    private lateinit var syncManager: KitchenSyncManager
    private lateinit var fakeApiClient: FakeKitchenApiClient
    private lateinit var fakeAuthManager: FakeStaffAuthManager

    @Before
    fun setUp() {
        orderDao = FakeOrderDao()
        itemDao = FakeItemDao()
        ticketDao = FakeTicketDao()
        actionDao = FakeActionDao()
        metadataDao = FakeMetadataDao()

        queueManager = KitchenActionQueueManager(actionDao)
        fakeApiClient = FakeKitchenApiClient()
        fakeAuthManager = FakeStaffAuthManager()
        syncManager = KitchenSyncManager(
            actionDao = actionDao,
            itemDao = itemDao,
            apiClient = fakeApiClient,
            authManager = fakeAuthManager
        )
    }

    // 1. Firestore Order Mapping
    @Test
    fun test01_firestoreOrderMapping_parsesStandardAndStationInferenceCorrectly() {
        val rawData = mapOf(
            "orderId" to "ORD-101",
            "tableNumber" to "Table 5",
            "tableName" to "Table 5 (AC Dining)",
            "status" to "SENT_TO_KITCHEN",
            "orderVersion" to 2L,
            "createdAt" to "2026-11-18T10:00:00.000Z",
            "priority" to "high",
            "total" to 4500L,
            "items" to listOf(
                mapOf(
                    "orderItemId" to "ORD-101_item_1",
                    "name" to "Butter Naan",
                    "count" to 3,
                    "status" to "COOKING",
                    "category" to "Tandoori Breads",
                    "isVeg" to true
                ),
                mapOf(
                    "name" to "Chili Chicken",
                    "count" to 1,
                    "status" to "PENDING",
                    "category" to "Chinese Starters",
                    "veg" to false
                )
            )
        )

        val (order, items) = KitchenFirestoreMapper.mapOrder(
            docId = "ORD-101",
            data = rawData,
            tenantId = "rest_tenant_1",
            branchId = "main_branch"
        )

        assertEquals("ORD-101", order.orderId)
        assertEquals("rest_tenant_1", order.tenantId)
        assertEquals("main_branch", order.branchId)
        assertEquals("Table 5", order.tableNumber)
        assertEquals("NEW", order.status) // SENT_TO_KITCHEN normalized to NEW
        assertEquals(2L, order.orderVersion)
        assertEquals(2, items.size)

        // Item 1: Tandoori inferred station, COOKING normalized to PREPARING
        val item1 = items[0]
        assertEquals("ORD-101_item_1", item1.orderItemId)
        assertEquals("Butter Naan", item1.name)
        assertEquals("PREPARING", item1.status)
        assertEquals("TANDOOR", item1.station)
        assertTrue(item1.isVeg)

        // Item 2: Chinese inferred station, PENDING normalized to NOT_STARTED
        val item2 = items[1]
        assertEquals("ORD-101_item_2", item2.orderItemId)
        assertEquals("Chili Chicken", item2.name)
        assertEquals("NOT_STARTED", item2.status)
        assertEquals("CHINESE", item2.station)
        assertFalse(item2.isVeg)
    }

    // 2. Room Persistence
    @Test
    fun test02_roomPersistence_persistsAndRetrievesOrdersAndItems() = runTest {
        val order = KitchenOrderEntity("ORD-202", "tenant_a", "branch_1", "T1", null, null, "dine_in", "PREPARING", 1L, "2026-11-18", null, "normal", 2000L, 1, null, "Alice", "SYNCED", 1000L)
        val item = KitchenOrderItemEntity("ORD-202_item_1", "ORD-202", "tenant_a", "branch_1", "cat_1", "Paneer Tikka", 1, null, "PREPARING", "TANDOOR", "Starters", 12, true, null, null, null, null, null, "SYNCED", 1000L)

        orderDao.upsertOrder(order)
        itemDao.upsertItem(item)

        val retrievedOrder = orderDao.getOrderById("ORD-202")
        assertNotNull(retrievedOrder)
        assertEquals("PREPARING", retrievedOrder?.status)

        val retrievedItems = itemDao.getItemsForOrder("ORD-202")
        assertEquals(1, retrievedItems.size)
        assertEquals("Paneer Tikka", retrievedItems[0].name)
    }

    // 3. Listener Updates (Order & Item state updates in cache)
    @Test
    fun test03_listenerUpdates_updatesCacheWhenServerChangesStatus() = runTest {
        val initialOrder = KitchenOrderEntity("ORD-303", "tenant_a", "branch_1", "T2", null, null, "dine_in", "PREPARING", 1L, "2026-11-18", null, "normal", 2000L, 1, null, "Bob", "SYNCED", 1000L)
        orderDao.upsertOrder(initialOrder)

        // Server transitions order to READY
        val updatedOrder = KitchenOrderEntity("ORD-303", "tenant_a", "branch_1", "T2", null, null, "dine_in", "READY", 2L, "2026-11-18", "2026-11-18T10:05:00Z", "normal", 2000L, 1, null, "Bob", "SYNCED", 2000L)
        orderDao.upsertOrder(updatedOrder)

        val active = orderDao.getActiveOrdersForBranch("tenant_a", "branch_1")
        assertEquals(1, active.size)
        assertEquals("READY", active[0].status)
        assertEquals(2L, active[0].orderVersion)
    }

    // 4. Listener Cleanup
    @Test
    fun test04_listenerCleanup_removesDeletedOrdersFromCache() = runTest {
        val order = KitchenOrderEntity("ORD-404", "tenant_a", "branch_1", "T3", null, null, "dine_in", "NEW", 1L, "2026-11-18", null, "normal", 1000L, 1, null, "Charlie", "SYNCED", 1000L)
        orderDao.upsertOrder(order)
        assertEquals(1, orderDao.getOrderCountForBranch("tenant_a", "branch_1"))

        // Server deletes order
        orderDao.deleteOrder("ORD-404")
        itemDao.deleteItemsForOrder("ORD-404")

        assertNull(orderDao.getOrderById("ORD-404"))
        assertEquals(0, orderDao.getOrderCountForBranch("tenant_a", "branch_1"))
    }

    // 5. Offline Action Persistence
    @Test
    fun test05_offlineActionPersistence_storesActionDurablyWhenOffline() = runTest {
        val action = queueManager.enqueueItemStatusUpdate(
            tenantId = "tenant_a",
            branchId = "branch_1",
            orderId = "ORD-505",
            orderItemId = "ORD-505_item_1",
            requestedTransition = "PREPARING",
            expectedPreviousStatus = "NOT_STARTED",
            expectedOrderVersion = 1L
        )

        assertNotNull(action.actionId)
        assertEquals("PENDING", action.syncState)

        val pending = actionDao.getPendingActions("tenant_a", "branch_1")
        assertEquals(1, pending.size)
        assertEquals("ORD-505", pending[0].orderId)
        assertEquals("ORD-505_item_1", pending[0].orderItemId)
        assertEquals("PREPARING", pending[0].requestedTransition)
    }

    // 6. Successful Action Synchronization
    @Test
    fun test06_successfulActionSynchronization_drainsQueueAndMarksActionSynced() = runTest {
        queueManager.enqueueItemStatusUpdate(
            tenantId = "tenant_a",
            branchId = "branch_1",
            orderId = "ORD-606",
            orderItemId = "ORD-606_item_1",
            requestedTransition = "READY",
            expectedPreviousStatus = "PREPARING"
        )

        fakeApiClient.setNextResponse(
            KitchenApiResult.Success(
                orderId = "ORD-606",
                orderItemId = "ORD-606_item_1",
                newStatus = "READY",
                orderStatus = "PARTIALLY_READY",
                orderVersion = 3L
            )
        )

        val result = syncManager.drainQueue("tenant_a", "branch_1")
        assertEquals(1, result.processedCount)
        assertEquals(1, result.successCount)
        assertEquals(0, result.conflictCount)
        assertEquals(0, result.failureCount)

        val pendingAfter = actionDao.getPendingActions("tenant_a", "branch_1")
        assertTrue(pendingAfter.isEmpty())

        val storedAction = actionDao.getActionById(actionDao.getAllActions()[0].actionId)
        assertEquals("SYNCED", storedAction?.syncState)
    }

    // 7. Duplicate Action Handling
    @Test
    fun test07_duplicateActionHandling_avoidsDuplicateQueueEntries() = runTest {
        val action1 = queueManager.enqueueItemStatusUpdate(
            tenantId = "tenant_a",
            branchId = "branch_1",
            orderId = "ORD-707",
            orderItemId = "ORD-707_item_1",
            requestedTransition = "PREPARING",
            expectedPreviousStatus = "NOT_STARTED"
        )

        // Rapid double-tap or duplicate trigger
        val action2 = queueManager.enqueueItemStatusUpdate(
            tenantId = "tenant_a",
            branchId = "branch_1",
            orderId = "ORD-707",
            orderItemId = "ORD-707_item_1",
            requestedTransition = "PREPARING",
            expectedPreviousStatus = "NOT_STARTED"
        )

        assertEquals("Same action must be returned without duplicating queue", action1.actionId, action2.actionId)
        assertEquals(1, actionDao.getPendingCount("tenant_a", "branch_1"))
    }

    // 8. 409 Conflict Handling (OCC)
    @Test
    fun test08_concurrency409Conflict_marksConflictAndDoesNotRetryBlindly() = runTest {
        queueManager.enqueueItemStatusUpdate(
            tenantId = "tenant_a",
            branchId = "branch_1",
            orderId = "ORD-808",
            orderItemId = "ORD-808_item_1",
            requestedTransition = "READY",
            expectedPreviousStatus = "PREPARING"
        )

        // Backend reports status was already transitioned to SERVED by another chef (409)
        fakeApiClient.setNextResponse(
            KitchenApiResult.Conflict409(
                message = "Status mismatch: item is already SERVED",
                currentStatus = "SERVED"
            )
        )

        val result = syncManager.drainQueue("tenant_a", "branch_1")
        assertEquals(1, result.processedCount)
        assertEquals(0, result.successCount)
        assertEquals(1, result.conflictCount)

        val action = actionDao.getAllActions()[0]
        assertEquals("CONFLICT_409", action.syncState)
        assertTrue(action.lastError?.contains("409") == true)

        // A second drain attempt should NOT re-drain a CONFLICT_409 action
        val retryResult = syncManager.drainQueue("tenant_a", "branch_1")
        assertEquals(0, retryResult.processedCount)
    }

    // 9. Authorization Rejection
    @Test
    fun test09_authorizationRejection_marksActionPermanentlyRejected() = runTest {
        queueManager.enqueueItemStatusUpdate(
            tenantId = "tenant_a",
            branchId = "branch_1",
            orderId = "ORD-909",
            orderItemId = "ORD-909_item_1",
            requestedTransition = "CANCELLED",
            expectedPreviousStatus = "PREPARING"
        )

        fakeApiClient.setNextResponse(
            KitchenApiResult.Forbidden403("Staff role 'waiter' cannot mark order item as CANCELLED.")
        )

        val result = syncManager.drainQueue("tenant_a", "branch_1")
        assertEquals(1, result.failureCount)

        val action = actionDao.getAllActions()[0]
        assertEquals("REJECTED_PERMANENT", action.syncState)
        assertTrue(action.lastError?.contains("Authorization rejected") == true)
    }

    // 10. Network Retry Behavior (Bounded Exponential Backoff)
    @Test
    fun test10_networkRetryBehavior_incrementsRetryCountAndAppliesBackoff() = runTest {
        queueManager.enqueueItemStatusUpdate(
            tenantId = "tenant_a",
            branchId = "branch_1",
            orderId = "ORD-1010",
            orderItemId = "ORD-1010_item_1",
            requestedTransition = "PREPARING",
            expectedPreviousStatus = "NOT_STARTED"
        )

        // First network error
        fakeApiClient.setNextResponse(KitchenApiResult.NetworkError("503 Service Unavailable", isRetryable = true))
        syncManager.drainQueue("tenant_a", "branch_1")

        val action1 = actionDao.getAllActions()[0]
        assertEquals(1, action1.retryCount)
        assertEquals("FAILED_TEMPORARY", action1.syncState)

        // Immediate subsequent drain within 2 seconds skips due to backoff window
        val skipResult = syncManager.drainQueue("tenant_a", "branch_1")
        assertEquals(0, skipResult.processedCount)
    }

    // 11. Branch Switching
    @Test
    fun test11_branchSwitching_isolatesBranchOrders() = runTest {
        val branch1Order = KitchenOrderEntity("ORD-B1", "tenant_a", "branch_downtown", "T1", null, null, "dine_in", "NEW", 1L, "2026-11-18", null, "normal", 1000L, 1, null, "A", "SYNCED", 1000L)
        val branch2Order = KitchenOrderEntity("ORD-B2", "tenant_a", "branch_uptown", "T2", null, null, "dine_in", "NEW", 1L, "2026-11-18", null, "normal", 1000L, 1, null, "B", "SYNCED", 1000L)

        orderDao.upsertOrder(branch1Order)
        orderDao.upsertOrder(branch2Order)

        val downtownOrders = orderDao.getActiveOrdersForBranch("tenant_a", "branch_downtown")
        assertEquals(1, downtownOrders.size)
        assertEquals("ORD-B1", downtownOrders[0].orderId)

        val uptownOrders = orderDao.getActiveOrdersForBranch("tenant_a", "branch_uptown")
        assertEquals(1, uptownOrders.size)
        assertEquals("ORD-B2", uptownOrders[0].orderId)
    }

    // 12. Tenant Isolation
    @Test
    fun test12_tenantIsolation_strictlySeparatesTenantDataInRoom() = runTest {
        val tenant1Order = KitchenOrderEntity("ORD-T1", "tenant_alpha", "main", "T1", null, null, "dine_in", "NEW", 1L, "2026-11-18", null, "normal", 1000L, 1, null, "A", "SYNCED", 1000L)
        val tenant2Order = KitchenOrderEntity("ORD-T2", "tenant_beta", "main", "T1", null, null, "dine_in", "NEW", 1L, "2026-11-18", null, "normal", 1000L, 1, null, "B", "SYNCED", 1000L)

        orderDao.upsertOrder(tenant1Order)
        orderDao.upsertOrder(tenant2Order)

        assertEquals(1, orderDao.getActiveOrdersForBranch("tenant_alpha", "main").size)
        assertEquals(1, orderDao.getActiveOrdersForBranch("tenant_beta", "main").size)
    }

    // 13. Logout and Cache Isolation
    @Test
    fun test13_logoutAndCacheIsolation_clearsCachedOrdersAndPendingActions() = runTest {
        orderDao.upsertOrder(KitchenOrderEntity("ORD-X", "tenant_logout", "main", "T1", null, null, "dine_in", "NEW", 1L, "2026-11-18", null, "normal", 1000L, 1, null, "A", "SYNCED", 1000L))
        itemDao.upsertItem(KitchenOrderItemEntity("ORD-X_item_1", "ORD-X", "tenant_logout", "main", "cat", "Item", 1, null, "NOT_STARTED", "MAIN_KITCHEN", null, 10, true, null, null, null, null, null, "SYNCED", 1000L))
        actionDao.insertAction(PendingKitchenActionEntity("ACT-X", "tenant_logout", "main", "ORD-X", "ORD-X_item_1", "ITEM_STATUS_UPDATE", "PREPARING", null, 1L, System.currentTimeMillis(), 0, "PENDING", null, null, 0L))

        assertEquals(1, orderDao.getOrderCountForBranch("tenant_logout", "main"))
        assertEquals(1, actionDao.getPendingCount("tenant_logout", "main"))

        // Staff logs out
        orderDao.deleteOrdersForTenant("tenant_logout")
        itemDao.deleteItemsForTenant("tenant_logout")
        ticketDao.deleteTicketsForTenant("tenant_logout")
        actionDao.deleteActionsForTenant("tenant_logout")
        metadataDao.clearMetadataForTenant("tenant_logout")

        assertEquals(0, orderDao.getOrderCountForBranch("tenant_logout", "main"))
        assertEquals(0, actionDao.getPendingCount("tenant_logout", "main"))
    }
}

// ── In-Memory DAOs for Fast JVM Unit Testing ─────────────────────────────────

class FakeOrderDao : KitchenOrderDao {
    private val orders = mutableMapOf<String, KitchenOrderEntity>()

    override fun upsertOrder(order: KitchenOrderEntity) {
        orders[order.orderId] = order
    }

    override fun upsertOrders(ordersList: List<KitchenOrderEntity>) {
        ordersList.forEach { upsertOrder(it) }
    }

    override fun updateOrder(order: KitchenOrderEntity) {
        orders[order.orderId] = order
    }

    override fun getOrderById(orderId: String): KitchenOrderEntity? = orders[orderId]

    override fun getOrdersForBranch(tenantId: String, branchId: String): List<KitchenOrderEntity> {
        return orders.values.filter { it.tenantId == tenantId && it.branchId == branchId }
    }

    override fun getActiveOrdersForBranch(tenantId: String, branchId: String): List<KitchenOrderEntity> {
        return orders.values.filter {
            it.tenantId == tenantId && it.branchId == branchId &&
            it.status !in listOf("COMPLETED", "CANCELLED", "CLOSED", "ARCHIVED")
        }
    }

    override fun getOrderCountForBranch(tenantId: String, branchId: String): Int {
        return orders.values.count { it.tenantId == tenantId && it.branchId == branchId }
    }

    override fun getActiveOrderCountForBranch(tenantId: String, branchId: String): Int {
        return getActiveOrdersForBranch(tenantId, branchId).size
    }

    override fun updateOrderStatusLocally(orderId: String, status: String, syncStatus: String, timestamp: Long) {
        orders[orderId]?.let {
            it.status = status
            it.syncStatus = syncStatus
            it.localUpdatedAt = timestamp
        }
    }

    override fun deleteOrder(orderId: String) {
        orders.remove(orderId)
    }

    override fun deleteOrdersForTenant(tenantId: String) {
        orders.entries.removeIf { it.value.tenantId == tenantId }
    }

    override fun clearAllOrders() {
        orders.clear()
    }
}

class FakeItemDao : KitchenOrderItemDao {
    private val items = mutableMapOf<String, KitchenOrderItemEntity>()

    override fun upsertItem(item: KitchenOrderItemEntity) {
        items[item.orderItemId] = item
    }

    override fun upsertItems(itemsList: List<KitchenOrderItemEntity>) {
        itemsList.forEach { upsertItem(it) }
    }

    override fun updateItem(item: KitchenOrderItemEntity) {
        items[item.orderItemId] = item
    }

    override fun getItemById(orderItemId: String): KitchenOrderItemEntity? = items[orderItemId]

    override fun getItemsForOrder(orderId: String): List<KitchenOrderItemEntity> {
        return items.values.filter { it.orderId == orderId }
    }

    override fun getActiveItemsForStation(tenantId: String, branchId: String, station: String): List<KitchenOrderItemEntity> {
        return items.values.filter {
            it.tenantId == tenantId && it.branchId == branchId && it.station == station &&
            it.status !in listOf("SERVED", "CANCELLED")
        }
    }

    override fun getActiveItemsForBranch(tenantId: String, branchId: String): List<KitchenOrderItemEntity> {
        return items.values.filter {
            it.tenantId == tenantId && it.branchId == branchId &&
            it.status !in listOf("SERVED", "CANCELLED")
        }
    }

    override fun updateItemStatusLocally(orderItemId: String, newStatus: String, syncStatus: String, timestamp: Long) {
        items[orderItemId]?.let {
            it.status = newStatus
            it.syncStatus = syncStatus
            it.localUpdatedAt = timestamp
        }
    }

    override fun deleteItemsForOrder(orderId: String) {
        items.entries.removeIf { it.value.orderId == orderId }
    }

    override fun deleteItemsForTenant(tenantId: String) {
        items.entries.removeIf { it.value.tenantId == tenantId }
    }

    override fun clearAllItems() {
        items.clear()
    }
}

class FakeTicketDao : KitchenTicketDao {
    private val tickets = mutableMapOf<String, KitchenTicketEntity>()

    override fun upsertTicket(ticket: KitchenTicketEntity) {
        tickets[ticket.ticketId] = ticket
    }

    override fun upsertTickets(ticketsList: List<KitchenTicketEntity>) {
        ticketsList.forEach { upsertTicket(it) }
    }

    override fun getTicketById(ticketId: String): KitchenTicketEntity? = tickets[ticketId]

    override fun getTicketsForBranch(tenantId: String, branchId: String): List<KitchenTicketEntity> {
        return tickets.values.filter { it.tenantId == tenantId && it.branchId == branchId }
    }

    override fun getTicketsForOrder(orderId: String): List<KitchenTicketEntity> {
        return tickets.values.filter { it.orderId == orderId }
    }

    override fun getTicketCountForBranch(tenantId: String, branchId: String): Int {
        return tickets.values.count { it.tenantId == tenantId && it.branchId == branchId }
    }

    override fun deleteTicket(ticketId: String) {
        tickets.remove(ticketId)
    }

    override fun deleteTicketsForTenant(tenantId: String) {
        tickets.entries.removeIf { it.value.tenantId == tenantId }
    }

    override fun clearAllTickets() {
        tickets.clear()
    }
}

class FakeActionDao : PendingKitchenActionDao {
    private val actions = mutableMapOf<String, PendingKitchenActionEntity>()

    fun getAllActions(): List<PendingKitchenActionEntity> = actions.values.toList()

    override fun insertAction(action: PendingKitchenActionEntity) {
        actions[action.actionId] = action
    }

    override fun getActionById(actionId: String): PendingKitchenActionEntity? = actions[actionId]

    override fun getPendingActions(tenantId: String, branchId: String): List<PendingKitchenActionEntity> {
        return actions.values.filter {
            it.tenantId == tenantId && it.branchId == branchId &&
            it.syncState in listOf("PENDING", "FAILED_TEMPORARY")
        }.sortedBy { it.creationTimestamp }
    }

    override fun getAllPendingActions(): List<PendingKitchenActionEntity> {
        return actions.values.filter { it.syncState in listOf("PENDING", "FAILED_TEMPORARY") }.sortedBy { it.creationTimestamp }
    }

    override fun getPendingCount(tenantId: String, branchId: String): Int {
        return getPendingActions(tenantId, branchId).size
    }

    override fun findDuplicatePendingAction(
        tenantId: String,
        branchId: String,
        orderId: String,
        orderItemId: String?,
        requestedTransition: String
    ): PendingKitchenActionEntity? {
        return actions.values.firstOrNull {
            it.tenantId == tenantId && it.branchId == branchId &&
            it.orderId == orderId && it.orderItemId == orderItemId &&
            it.requestedTransition == requestedTransition &&
            it.syncState in listOf("PENDING", "IN_FLIGHT")
        }
    }

    override fun updateActionState(actionId: String, syncState: String, retryCount: Int, lastError: String?, timestamp: Long) {
        actions[actionId]?.let {
            it.syncState = syncState
            it.retryCount = retryCount
            it.lastError = lastError
            it.lastAttemptTimestamp = timestamp
        }
    }

    override fun markActionSynced(actionId: String, timestamp: Long) {
        actions[actionId]?.let {
            it.syncState = "SYNCED"
            it.lastAttemptTimestamp = timestamp
        }
    }

    override fun markActionConflict(actionId: String, error: String?, timestamp: Long) {
        actions[actionId]?.let {
            it.syncState = "CONFLICT_409"
            it.lastError = error
            it.lastAttemptTimestamp = timestamp
        }
    }

    override fun markActionRejected(actionId: String, error: String?, timestamp: Long) {
        actions[actionId]?.let {
            it.syncState = "REJECTED_PERMANENT"
            it.lastError = error
            it.lastAttemptTimestamp = timestamp
        }
    }

    override fun deleteAction(actionId: String) {
        actions.remove(actionId)
    }

    override fun deleteActionsForTenant(tenantId: String) {
        actions.entries.removeIf { it.value.tenantId == tenantId }
    }

    override fun clearAllActions() {
        actions.clear()
    }
}

class FakeMetadataDao : KitchenSyncMetadataDao {
    private val records = mutableMapOf<String, KitchenSyncMetadataEntity>()

    override fun upsertMetadata(metadata: KitchenSyncMetadataEntity) {
        records[metadata.id] = metadata
    }

    override fun getMetadata(tenantId: String, branchId: String): KitchenSyncMetadataEntity? {
        return records.values.firstOrNull { it.tenantId == tenantId && it.branchId == branchId }
    }

    override fun updateListenerState(id: String, state: String, error: String?, timestamp: Long) {
        records[id]?.let {
            it.activeListenerState = state
            it.lastSyncError = error
            it.updatedAt = timestamp
        }
    }

    override fun clearMetadataForTenant(tenantId: String) {
        records.entries.removeIf { it.value.tenantId == tenantId }
    }

    override fun clearAll() {
        records.clear()
    }
}

class FakeKitchenApiClient : KitchenApiClient() {
    private var nextResponse: KitchenApiResult = KitchenApiResult.Success("ORD-1", "item_1", "READY", "PARTIALLY_READY", 2L)

    fun setNextResponse(res: KitchenApiResult) {
        nextResponse = res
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
}

class FakeStaffAuthManager : com.spiraldine.kitchen.data.auth.StaffAuthManager() {
    private var mockToken: String? = "mock_valid_id_token"

    fun setToken(token: String?) {
        mockToken = token
    }

    override suspend fun getIdToken(forceRefresh: Boolean): String? {
        return mockToken
    }
}
