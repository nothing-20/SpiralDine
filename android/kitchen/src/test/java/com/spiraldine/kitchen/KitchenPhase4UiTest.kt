package com.spiraldine.kitchen

import com.spiraldine.kitchen.data.local.*
import com.spiraldine.kitchen.data.model.*
import com.spiraldine.kitchen.data.repository.*
import com.spiraldine.kitchen.ui.components.CANONICAL_STATIONS
import com.spiraldine.kitchen.ui.components.CANONICAL_STATUS_TABS
import com.spiraldine.kitchen.ui.kds.ColumnDef
import com.spiraldine.kitchen.ui.util.KitchenTimerUtils
import com.spiraldine.kitchen.ui.util.OrderUrgency
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Phase 4 Core KDS UI & Presentation Test Suite.
 * Covers:
 * 1. Timer elapsed calculations and formatting (<1m, 12m, 1h 05m, invalid fallback)
 * 2. Urgency classification (NORMAL, WARNING, CRITICAL)
 * 3. Station filtering logic (dishes matching stations, multi-station orders)
 * 4. Multi-station order handling and station pill extraction
 * 5. Order card data mapping and veg/non-veg flag preservation
 * 6. Status tab counting and partitioning (NEW, PREPARING, PARTIALLY_READY, READY)
 * 7. Column view status bucket partitioning
 * 8. Grid view ordering and sorting (critical orders prioritized)
 * 9. Empty order state and station non-match behavior
 * 10. Branch isolation in UI order streams
 * 11. Offline cached-order rendering from Room into UI StateFlow
 * 12. Live repository update propagation
 * 13. Retry failed sync actions recovery
 * 14. Preserve pending actions on tenant switch / logout
 */
@OptIn(ExperimentalCoroutinesApi::class)
class KitchenPhase4UiTest {

    private lateinit var orderDao: FakeOrderDao
    private lateinit var itemDao: FakeItemDao
    private lateinit var ticketDao: FakeTicketDao
    private lateinit var actionDao: FakeActionDao
    private lateinit var metadataDao: FakeMetadataDao

    private lateinit var queueManager: KitchenActionQueueManager
    private lateinit var syncManager: KitchenSyncManager
    private lateinit var repository: KitchenRepository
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
        repository = KitchenRepository(
            firestore = null,
            orderDao = orderDao,
            itemDao = itemDao,
            ticketDao = ticketDao,
            actionDao = actionDao,
            metadataDao = metadataDao,
            actionQueueManager = queueManager,
            syncManager = syncManager
        )
    }

    private fun createTestOrder(
        orderId: String,
        status: String = "NEW",
        priority: String = "normal",
        serverCreatedAt: String = "2026-11-18T10:00:00.000Z",
        branchId: String = "branch_1",
        tenantId: String = "tenant_test"
    ): KitchenOrderEntity {
        return KitchenOrderEntity(
            orderId,
            tenantId,
            branchId,
            "T-05",
            "Table 5",
            "tbl_5",
            "dine_in",
            status,
            1L,
            serverCreatedAt,
            serverCreatedAt,
            priority,
            1000L,
            2,
            "No peanuts",
            "John Doe",
            "SYNCED",
            System.currentTimeMillis()
        )
    }

    private fun createTestItem(
        itemId: String,
        orderId: String,
        name: String,
        station: String,
        status: String = "NOT_STARTED",
        count: Int = 1,
        isVeg: Boolean = true,
        tenantId: String = "tenant_test",
        branchId: String = "branch_1"
    ): KitchenOrderItemEntity {
        return KitchenOrderItemEntity(
            itemId,
            orderId,
            tenantId,
            branchId,
            "dish_$itemId",
            name,
            count,
            null,
            status,
            station,
            "main",
            15,
            isVeg,
            null,
            null,
            null,
            null,
            null,
            "SYNCED",
            System.currentTimeMillis()
        )
    }

    // 1. Timer elapsed calculations and formatting
    @Test
    fun test01_kitchenTimerUtils_elapsedCalculations() {
        val baseMs = 1700000000000L
        val isoBase = "2023-11-14T22:13:20.000Z"

        // < 1m
        val duration30s = KitchenTimerUtils.formatElapsedDuration(isoBase, baseMs + 30_000L)
        assertEquals("< 1m", duration30s)

        // 12m
        val duration12m = KitchenTimerUtils.formatElapsedDuration(isoBase, baseMs + 12 * 60_000L)
        assertEquals("12m", duration12m)

        // 1h 05m
        val duration65m = KitchenTimerUtils.formatElapsedDuration(isoBase, baseMs + 65 * 60_000L)
        assertEquals("1h 05m", duration65m)

        // Invalid timestamp should gracefully return < 1m without crashing
        val invalidDuration = KitchenTimerUtils.formatElapsedDuration("invalid-date", baseMs)
        assertEquals("< 1m", invalidDuration)

        // Future or negative timestamp
        val futureDuration = KitchenTimerUtils.formatElapsedDuration(isoBase, baseMs - 10_000L)
        assertEquals("< 1m", futureDuration)
    }

    // 2. Urgency classification (NORMAL, WARNING, CRITICAL)
    @Test
    fun test02_kitchenTimerUtils_urgencyClassification() {
        // Normal priority, low elapsed
        val normalUrgency = KitchenTimerUtils.getUrgencyLevel(
            status = "NEW",
            priority = "normal",
            elapsedMinutes = 5L
        )
        assertEquals(OrderUrgency.NORMAL, normalUrgency)

        // Normal priority, between 10 and 20 mins
        val warningUrgency = KitchenTimerUtils.getUrgencyLevel(
            status = "PREPARING",
            priority = "normal",
            elapsedMinutes = 14L
        )
        assertEquals(OrderUrgency.WARNING, warningUrgency)

        // Normal priority, over 20 mins
        val criticalUrgency = KitchenTimerUtils.getUrgencyLevel(
            status = "PREPARING",
            priority = "normal",
            elapsedMinutes = 25L
        )
        assertEquals(OrderUrgency.CRITICAL, criticalUrgency)

        // Rush / Urgent order is always CRITICAL regardless of time
        val rushUrgency = KitchenTimerUtils.getUrgencyLevel(
            status = "NEW",
            priority = "rush",
            elapsedMinutes = 1L
        )
        assertEquals(OrderUrgency.CRITICAL, rushUrgency)

        val urgentUrgency = KitchenTimerUtils.getUrgencyLevel(
            status = "NEW",
            priority = "urgent",
            elapsedMinutes = 2L
        )
        assertEquals(OrderUrgency.CRITICAL, urgentUrgency)

        // Completed / Ready order urgency returns NORMAL
        val readyUrgency = KitchenTimerUtils.getUrgencyLevel(
            status = "READY",
            priority = "urgent",
            elapsedMinutes = 40L
        )
        assertEquals(OrderUrgency.NORMAL, readyUrgency)
    }

    // 3. Station filtering logic (dishes matching stations, multi-station orders)
    @Test
    fun test03_stationFilteringLogic() {
        val order = createTestOrder("ORD-001")
        val itemTandoor = createTestItem("item_1", "ORD-001", "Butter Naan", "TANDOOR")
        val itemChinese = createTestItem("item_2", "ORD-001", "Hakka Noodles", "CHINESE")

        val kdsOrder = KdsOrderWithItems(
            order = order,
            items = listOf(itemTandoor, itemChinese)
        )

        // "ALL" matches any order
        assertTrue(kdsOrder.matchesStation("ALL"))
        assertEquals(2, kdsOrder.itemsForStation("ALL").size)

        // "TANDOOR" matches
        assertTrue(kdsOrder.matchesStation("TANDOOR"))
        val tandoorItems = kdsOrder.itemsForStation("TANDOOR")
        assertEquals(1, tandoorItems.size)
        assertEquals("Butter Naan", tandoorItems[0].name)

        // "CHINESE" matches
        assertTrue(kdsOrder.matchesStation("CHINESE"))
        val chineseItems = kdsOrder.itemsForStation("CHINESE")
        assertEquals(1, chineseItems.size)
        assertEquals("Hakka Noodles", chineseItems[0].name)

        // "BEVERAGES" does NOT match
        assertFalse(kdsOrder.matchesStation("BEVERAGES"))
        assertEquals(0, kdsOrder.itemsForStation("BEVERAGES").size)
    }

    // 4. Multi-station order handling and station pill extraction
    @Test
    fun test04_multiStationOrderHandling() {
        val order = createTestOrder("ORD-MULTI")
        val item1 = createTestItem("item_1", "ORD-MULTI", "Paneer Tikka", "TANDOOR")
        val item2 = createTestItem("item_2", "ORD-MULTI", "Manchurian", "CHINESE")
        val item3 = createTestItem("item_3", "ORD-MULTI", "Garlic Naan", "TANDOOR")
        val item4 = createTestItem("item_4", "ORD-MULTI", "Mango Lassi", "BEVERAGES")

        val kdsOrder = KdsOrderWithItems(
            order = order,
            items = listOf(item1, item2, item3, item4)
        )

        // Extract distinct stations
        val distinctStations = kdsOrder.items.map { it.station.uppercase() }.distinct().sorted()
        assertEquals(listOf("BEVERAGES", "CHINESE", "TANDOOR"), distinctStations)

        // Tandoor has 2 items
        assertEquals(2, kdsOrder.itemsForStation("TANDOOR").size)
        // Chinese has 1 item
        assertEquals(1, kdsOrder.itemsForStation("CHINESE").size)
        // Beverages has 1 item
        assertEquals(1, kdsOrder.itemsForStation("BEVERAGES").size)
    }

    // 5. Order card data mapping and veg/non-veg flag preservation
    @Test
    fun test05_orderCardDataMappingAndVegPreservation() {
        val order = createTestOrder("ORD-VEG-TEST")
        val vegItem = createTestItem("item_veg", "ORD-VEG-TEST", "Veg Biryani", "MAIN_KITCHEN", isVeg = true)
        val nonVegItem = createTestItem("item_nonveg", "ORD-VEG-TEST", "Chicken Curry", "MAIN_KITCHEN", isVeg = false)

        val kdsOrder = KdsOrderWithItems(order = order, items = listOf(vegItem, nonVegItem))

        assertTrue(kdsOrder.items.first { it.orderItemId == "item_veg" }.isVeg)
        assertFalse(kdsOrder.items.first { it.orderItemId == "item_nonveg" }.isVeg)
        assertEquals("T-05", kdsOrder.order.tableNumber)
        assertEquals("John Doe", kdsOrder.order.customerName)
        assertEquals("No peanuts", kdsOrder.order.kitchenNotes)
    }

    // 6. Status tab counting and partitioning (NEW, PREPARING, PARTIALLY_READY, READY)
    @Test
    fun test06_statusTabCountingAndPartitioning() {
        val orders = listOf(
            KdsOrderWithItems(createTestOrder("O-1", status = "NEW"), emptyList()),
            KdsOrderWithItems(createTestOrder("O-2", status = "NEW"), emptyList()),
            KdsOrderWithItems(createTestOrder("O-3", status = "PREPARING"), emptyList()),
            KdsOrderWithItems(createTestOrder("O-4", status = "PARTIALLY_READY"), emptyList()),
            KdsOrderWithItems(createTestOrder("O-5", status = "READY"), emptyList())
        )

        val statusCounts = mutableMapOf<String, Int>()
        statusCounts["ALL"] = orders.size
        orders.forEach { orderWithItems ->
            val st = orderWithItems.order.status
            statusCounts[st] = (statusCounts[st] ?: 0) + 1
        }

        assertEquals(5, statusCounts["ALL"])
        assertEquals(2, statusCounts["NEW"])
        assertEquals(1, statusCounts["PREPARING"])
        assertEquals(1, statusCounts["PARTIALLY_READY"])
        assertEquals(1, statusCounts["READY"])
    }

    // 7. Column view status bucket partitioning
    @Test
    fun test07_columnViewStatusBucketPartitioning() {
        val o1 = KdsOrderWithItems(createTestOrder("O-1", status = "NEW"), emptyList())
        val o2 = KdsOrderWithItems(createTestOrder("O-2", status = "CONFIRMED"), emptyList())
        val o3 = KdsOrderWithItems(createTestOrder("O-3", status = "PREPARING"), emptyList())
        val o4 = KdsOrderWithItems(createTestOrder("O-4", status = "IN_PROGRESS"), emptyList())
        val o5 = KdsOrderWithItems(createTestOrder("O-5", status = "PARTIALLY_READY"), emptyList())
        val o6 = KdsOrderWithItems(createTestOrder("O-6", status = "READY"), emptyList())

        val orders = listOf(o1, o2, o3, o4, o5, o6)

        // Matching column definitions from KdsColumnView
        val newOrders = orders.filter { it.order.status in listOf("NEW", "CONFIRMED") }
        val prepOrders = orders.filter { it.order.status in listOf("PREPARING", "IN_PROGRESS") }
        val partialOrders = orders.filter { it.order.status == "PARTIALLY_READY" }
        val readyOrders = orders.filter { it.order.status == "READY" }

        assertEquals(2, newOrders.size)
        assertEquals(2, prepOrders.size)
        assertEquals(1, partialOrders.size)
        assertEquals(1, readyOrders.size)
    }

    // 8. Grid view ordering and sorting (critical orders prioritized)
    @Test
    fun test08_gridViewOrderingAndSorting() {
        val oNormal = KdsOrderWithItems(
            createTestOrder("O-NORM", priority = "normal", serverCreatedAt = "2026-11-18T10:00:00.000Z"),
            emptyList()
        )
        val oRush = KdsOrderWithItems(
            createTestOrder("O-RUSH", priority = "rush", serverCreatedAt = "2026-11-18T10:15:00.000Z"),
            emptyList()
        )
        val oOld = KdsOrderWithItems(
            createTestOrder("O-OLD", priority = "normal", serverCreatedAt = "2026-11-18T09:30:00.000Z"),
            emptyList()
        )

        val orders = listOf(oNormal, oRush, oOld)

        // Priority sort: rush first, then earlier timestamps
        val sortedOrders = orders.sortedWith(
            compareByDescending<KdsOrderWithItems> { it.order.priority.equals("rush", ignoreCase = true) || it.order.priority.equals("urgent", ignoreCase = true) }
                .thenBy { it.order.serverCreatedAt }
        )

        assertEquals("O-RUSH", sortedOrders[0].order.orderId)
        assertEquals("O-OLD", sortedOrders[1].order.orderId)
        assertEquals("O-NORM", sortedOrders[2].order.orderId)
    }

    // 9. Empty order state and station non-match behavior
    @Test
    fun test09_emptyStateAndStationNonMatchBehavior() {
        val order = createTestOrder("ORD-EMPTY-TEST")
        val itemDessert = createTestItem("d_1", "ORD-EMPTY-TEST", "Gulab Jamun", "DESSERTS")
        val kdsOrder = KdsOrderWithItems(order = order, items = listOf(itemDessert))

        val orders = listOf(kdsOrder)

        // Filtering by CHINESE station returns empty
        val chineseMatching = orders.filter { it.matchesStation("CHINESE") }
        assertTrue(chineseMatching.isEmpty())

        // Filtering by DESSERTS station returns the order
        val dessertMatching = orders.filter { it.matchesStation("DESSERTS") }
        assertEquals(1, dessertMatching.size)
    }

    // 10. Branch isolation in UI order streams
    @Test
    fun test10_branchIsolationInUi() = runTest {
        val orderBranch1 = createTestOrder("O-B1", branchId = "branch_north")
        val orderBranch2 = createTestOrder("O-B2", branchId = "branch_south")

        orderDao.upsertOrders(listOf(orderBranch1, orderBranch2))

        val branch1Orders = orderDao.getActiveOrdersForBranch("tenant_test", "branch_north")
        val branch2Orders = orderDao.getActiveOrdersForBranch("tenant_test", "branch_south")

        assertEquals(1, branch1Orders.size)
        assertEquals("O-B1", branch1Orders[0].orderId)

        assertEquals(1, branch2Orders.size)
        assertEquals("O-B2", branch2Orders[0].orderId)
    }

    // 11. Offline cached-order rendering from Room into UI StateFlow
    @Test
    fun test11_offlineCachedOrdersRendering() = runTest {
        val order1 = createTestOrder("O-CACHED-1")
        val item1 = createTestItem("i_1", "O-CACHED-1", "Paneer Butter Masala", "MAIN_KITCHEN")

        orderDao.upsertOrder(order1)
        itemDao.upsertItem(item1)

        repository.loadCachedOrders("tenant_test", "branch_1")

        val kdsOrders = repository.ordersWithItems.value
        assertEquals(1, kdsOrders.size)
        assertEquals("O-CACHED-1", kdsOrders[0].order.orderId)
        assertEquals(1, kdsOrders[0].items.size)
        assertEquals("Paneer Butter Masala", kdsOrders[0].items[0].name)
    }

    // 12. Live repository update propagation
    @Test
    fun test12_liveRepositoryUpdatePropagation() = runTest {
        val initialOrder = createTestOrder("O-LIVE", status = "NEW")
        val initialItem = createTestItem("i_live", "O-LIVE", "Crispy Corn", "STARTERS", status = "NOT_STARTED")

        orderDao.upsertOrder(initialOrder)
        itemDao.upsertItem(initialItem)

        repository.loadCachedOrders("tenant_test", "branch_1")

        var orders = repository.ordersWithItems.value
        assertEquals(1, orders.size)
        assertEquals("NEW", orders[0].order.status)
        assertEquals("NOT_STARTED", orders[0].items[0].status)

        // Now simulate updated snapshot written to cache
        val updatedOrder = createTestOrder("O-LIVE", status = "PREPARING")
        val updatedItem = createTestItem("i_live", "O-LIVE", "Crispy Corn", "STARTERS", status = "PREPARING")

        orderDao.upsertOrder(updatedOrder)
        itemDao.upsertItem(updatedItem)

        repository.loadCachedOrders("tenant_test", "branch_1")

        orders = repository.ordersWithItems.value
        assertEquals(1, orders.size)
        assertEquals("PREPARING", orders[0].order.status)
        assertEquals("PREPARING", orders[0].items[0].status)
    }

    // 13. Retry failed sync actions recovery
    @Test
    fun test13_retryFailedActionsRecovery() = runTest {
        val failedAction = PendingKitchenActionEntity(
            "act_fail_1",
            "tenant_test",
            "branch_1",
            "ORD-001",
            "item_1",
            "ITEM_STATUS_UPDATE",
            "READY",
            "PREPARING",
            1L,
            System.currentTimeMillis(),
            10, // exceeded retry count
            "FAILED_TEMPORARY",
            "Simulated HTTP 500 Network Timeout",
            """{"status":"READY"}""",
            System.currentTimeMillis()
        )

        actionDao.insertAction(failedAction)

        val beforePending = actionDao.getPendingActions("tenant_test", "branch_1")
        assertEquals(1, beforePending.size)
        assertEquals(10, beforePending[0].retryCount)

        val resetCount = repository.retryFailedActions("tenant_test", "branch_1")
        assertEquals(1, resetCount)

        val storedAction = actionDao.getActionById("act_fail_1")
        assertNotNull(storedAction)
        assertTrue(storedAction?.syncState in listOf("PENDING", "SYNCED"))
        assertEquals(0, storedAction?.retryCount)
    }

    // 14. Preserve pending actions on tenant switch / logout
    @Test
    fun test14_preservePendingActionsOnTenantSwitch() = runTest {
        val order = createTestOrder("O-LOGOUT-TEST")
        val item = createTestItem("i_logout", "O-LOGOUT-TEST", "Tandoori Roti", "TANDOOR")
        val pendingAction = PendingKitchenActionEntity(
            "act_pending_1",
            "tenant_test",
            "branch_1",
            "O-LOGOUT-TEST",
            "i_logout",
            "ITEM_STATUS_UPDATE",
            "PREPARING",
            "NOT_STARTED",
            1L,
            System.currentTimeMillis(),
            0,
            "PENDING",
            null,
            """{"status":"PREPARING"}""",
            0L
        )

        orderDao.upsertOrder(order)
        itemDao.upsertItem(item)
        actionDao.insertAction(pendingAction)

        // Clear cache with preservePendingActions = true (default)
        repository.clearCacheForTenant("tenant_test", preservePendingActions = true)

        // Orders & items cleared
        val cachedOrders = orderDao.getActiveOrdersForBranch("tenant_test", "branch_1")
        assertTrue(cachedOrders.isEmpty())

        // Pending action is preserved!
        val preservedActions = actionDao.getPendingActions("tenant_test", "branch_1")
        assertEquals(1, preservedActions.size)
        assertEquals("act_pending_1", preservedActions[0].actionId)
    }
}
