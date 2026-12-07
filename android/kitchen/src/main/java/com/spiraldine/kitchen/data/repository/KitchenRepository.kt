package com.spiraldine.kitchen.data.repository

import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.spiraldine.kitchen.data.local.KitchenDatabase
import com.spiraldine.kitchen.data.local.KitchenOrderDao
import com.spiraldine.kitchen.data.local.KitchenOrderItemDao
import com.spiraldine.kitchen.data.local.KitchenSyncMetadataDao
import com.spiraldine.kitchen.data.local.KitchenSyncMetadataEntity
import com.spiraldine.kitchen.data.local.KitchenTicketDao
import com.spiraldine.kitchen.data.local.PendingKitchenActionDao
import com.spiraldine.kitchen.data.model.KdsOrderWithItems
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.spiraldine.kitchen.data.util.KitchenOrderStatusDeriver
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

open class KitchenRepository(
    private val firestore: FirebaseFirestore? = null,
    private val orderDao: KitchenOrderDao,
    private val itemDao: KitchenOrderItemDao,
    private val ticketDao: KitchenTicketDao,
    private val actionDao: PendingKitchenActionDao,
    private val metadataDao: KitchenSyncMetadataDao,
    private val actionQueueManager: KitchenActionQueueManager,
    private val syncManager: KitchenSyncManager,
    private val apiClient: KitchenApiClient = KitchenApiClient(),
    private val coroutineScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
    constructor(
        firestore: FirebaseFirestore? = null,
        database: KitchenDatabase,
        actionQueueManager: KitchenActionQueueManager,
        syncManager: KitchenSyncManager,
        apiClient: KitchenApiClient = KitchenApiClient(),
        coroutineScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    ) : this(
        firestore,
        database.kitchenOrderDao(),
        database.kitchenOrderItemDao(),
        database.kitchenTicketDao(),
        database.pendingKitchenActionDao(),
        database.kitchenSyncMetadataDao(),
        actionQueueManager,
        syncManager,
        apiClient,
        coroutineScope
    )

    private var orderListenerRegistration: ListenerRegistration? = null
    private var ticketListenerRegistration: ListenerRegistration? = null

    private var currentListeningTenantId: String? = null
    private var currentListeningBranchId: String? = null

    private val _listenerState = MutableStateFlow("DISCONNECTED")
    val listenerState: StateFlow<String> = _listenerState.asStateFlow()

    private val _ordersWithItems = MutableStateFlow<List<KdsOrderWithItems>>(emptyList())
    val ordersWithItems: StateFlow<List<KdsOrderWithItems>> = _ordersWithItems.asStateFlow()

    private val _activeOrdersCount = MutableStateFlow(0)
    val activeOrdersCount: StateFlow<Int> = _activeOrdersCount.asStateFlow()

    private val _cachedOrdersCount = MutableStateFlow(0)
    val cachedOrdersCount: StateFlow<Int> = _cachedOrdersCount.asStateFlow()

    private val _pendingActionsCount = MutableStateFlow(0)
    val pendingActionsCount: StateFlow<Int> = _pendingActionsCount.asStateFlow()

    private val _lastSyncTimestamp = MutableStateFlow(0L)
    val lastSyncTimestamp: StateFlow<Long> = _lastSyncTimestamp.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    /**
     * Subscribes to authorized kitchen orders for the given tenant and branch.
     * Guaranteed to release any prior listeners before attaching new ones.
     */
    @Synchronized
    fun startListening(tenantId: String, branchId: String) {
        if (tenantId.isBlank()) return

        // Prevent duplicate listener attachments
        if (currentListeningTenantId == tenantId && currentListeningBranchId == branchId && orderListenerRegistration != null) {
            return
        }

        stopListeners()

        currentListeningTenantId = tenantId
        currentListeningBranchId = branchId
        _listenerState.value = "CONNECTING"

        refreshCounts(tenantId, branchId)

        val fs = firestore
        if (fs == null) {
            _listenerState.value = "DISCONNECTED"
            return
        }

        // 1. Orders Listener
        val ordersCollection = fs.collection("restaurants").document(tenantId).collection("orders")
        orderListenerRegistration = ordersCollection.addSnapshotListener { snapshot, error ->
            if (error != null) {
                _listenerState.value = "ERROR"
                _lastError.value = "Orders listener failed: ${error.message}"
                updateMetadataState(tenantId, branchId, "ERROR", error.message)
                return@addSnapshotListener
            }

            if (snapshot != null) {
                _listenerState.value = "CONNECTED"
                _lastError.value = null
                coroutineScope.launch {
                    processOrderSnapshot(snapshot.documentChanges, tenantId, branchId)
                    refreshCounts(tenantId, branchId)
                }
            }
        }

        // 2. Kitchen Tickets (KOT) Listener
        val ticketsCollection = fs.collection("restaurants").document(tenantId).collection("kitchenTickets")
        ticketListenerRegistration = ticketsCollection.addSnapshotListener { snapshot, error ->
            if (error != null) {
                _lastError.value = "Tickets listener warning: ${error.message}"
                return@addSnapshotListener
            }

            if (snapshot != null) {
                coroutineScope.launch {
                    processTicketSnapshot(snapshot.documentChanges, tenantId, branchId)
                    refreshCounts(tenantId, branchId)
                }
            }
        }
    }

    private suspend fun processOrderSnapshot(
        changes: List<DocumentChange>,
        tenantId: String,
        branchId: String
    ) = withContext(Dispatchers.IO) {
        for (change in changes) {
            val doc = change.document
            val data = doc.data
            val orderBranch = data["branchId"] as? String ?: ""

            // Branch isolation filter (if branch is assigned and order has branchId)
            if (branchId.isNotBlank() && orderBranch.isNotBlank() && branchId != orderBranch) {
                continue
            }

            when (change.type) {
                DocumentChange.Type.ADDED, DocumentChange.Type.MODIFIED -> {
                    val (orderEntity, itemEntities) = KitchenFirestoreMapper.mapOrder(
                        docId = doc.id,
                        data = data,
                        tenantId = tenantId,
                        branchId = branchId.ifBlank { orderBranch }
                    )
                    orderDao.upsertOrder(orderEntity)

                    // Safeguard 4: Protect local optimistic DIRTY items from being overwritten by older server state
                    val safeItems = itemEntities.map { serverItem ->
                        val localItem = itemDao.getItemById(serverItem.orderItemId)
                        if (localItem != null && localItem.syncStatus == "DIRTY") {
                            localItem
                        } else {
                            serverItem
                        }
                    }
                    itemDao.upsertItems(safeItems)
                }
                DocumentChange.Type.REMOVED -> {
                    val orderId = (data["orderId"] as? String) ?: doc.id
                    orderDao.deleteOrder(orderId)
                    itemDao.deleteItemsForOrder(orderId)
                }
            }
        }
        val now = System.currentTimeMillis()
        _lastSyncTimestamp.value = now
        updateMetadataSync(tenantId, branchId, now)
    }

    private suspend fun processTicketSnapshot(
        changes: List<DocumentChange>,
        tenantId: String,
        branchId: String
    ) = withContext(Dispatchers.IO) {
        for (change in changes) {
            val doc = change.document
            val data = doc.data
            val ticketBranch = data["branchId"] as? String ?: ""

            if (branchId.isNotBlank() && ticketBranch.isNotBlank() && branchId != ticketBranch) {
                continue
            }

            when (change.type) {
                DocumentChange.Type.ADDED, DocumentChange.Type.MODIFIED -> {
                    val ticketEntity = KitchenFirestoreMapper.mapTicket(
                        docId = doc.id,
                        data = data,
                        tenantId = tenantId,
                        branchId = branchId.ifBlank { ticketBranch }
                    )
                    ticketDao.upsertTicket(ticketEntity)
                }
                DocumentChange.Type.REMOVED -> {
                    val ticketId = (data["id"] as? String) ?: doc.id
                    ticketDao.deleteTicket(ticketId)
                }
            }
        }
    }

    /**
     * Submits an item preparation status transition.
     * Enqueues durable action in Room, updates local item state optimistically with syncStatus="DIRTY",
     * and triggers synchronization.
     */
    suspend fun updateItemStatus(
        tenantId: String,
        branchId: String,
        orderId: String,
        orderItemId: String,
        newStatus: String,
        expectedCurrentStatus: String?
    ): Unit = withContext(Dispatchers.IO) {
        // 1. Enqueue in Room action queue
        actionQueueManager.enqueueItemStatusUpdate(
            tenantId,
            branchId,
            orderId,
            orderItemId,
            newStatus,
            expectedCurrentStatus
        )

        // 2. Optimistic local cache update for item
        val now = System.currentTimeMillis()
        itemDao.updateItemStatusLocally(
            orderItemId,
            newStatus,
            "DIRTY",
            now
        )

        // 3. Optimistic local cache update for parent order
        val allOrderItems = itemDao.getItemsForOrder(orderId)
        val derivedStatus = KitchenOrderStatusDeriver.deriveOrderStatus(allOrderItems)
        orderDao.updateOrderStatusLocally(orderId, derivedStatus, "DIRTY", now)

        refreshCounts(tenantId, branchId)

        // 4. Trigger drain
        syncManager.triggerDrain(tenantId, branchId)
    }

    /**
     * Submits a bulk item status transition.
     */
    suspend fun updateBulkItemStatus(
        tenantId: String,
        branchId: String,
        orderId: String,
        orderItemIds: List<String>,
        newStatus: String
    ): Unit = withContext(Dispatchers.IO) {
        actionQueueManager.enqueueBulkItemStatusUpdate(
            tenantId,
            branchId,
            orderId,
            orderItemIds,
            newStatus
        )

        val now = System.currentTimeMillis()
        orderItemIds.forEach { itemId ->
            itemDao.updateItemStatusLocally(
                itemId,
                newStatus,
                "DIRTY",
                now
            )
        }

        val allOrderItems = itemDao.getItemsForOrder(orderId)
        val derivedStatus = KitchenOrderStatusDeriver.deriveOrderStatus(allOrderItems)
        orderDao.updateOrderStatusLocally(orderId, derivedStatus, "DIRTY", now)

        refreshCounts(tenantId, branchId)
        syncManager.triggerDrain(tenantId, branchId)
    }

    /**
     * Submits a staff walk-in order to the serverless creation endpoint.
     */
    suspend fun createWalkInOrder(
        tenantId: String,
        branchId: String,
        tableNumber: String,
        tableName: String? = null,
        diningOption: String = "dine_in",
        customerName: String? = null,
        phone: String? = null,
        items: List<WalkInOrderItemInput>,
        kitchenNotes: String? = null,
        idToken: String
    ): CreateOrderApiResult = withContext(Dispatchers.IO) {
        val result = apiClient.createWalkInOrder(
            tenantId = tenantId,
            branchId = branchId,
            tableNumber = tableNumber,
            tableName = tableName,
            diningOption = diningOption,
            customerName = customerName,
            phone = phone,
            items = items,
            kitchenNotes = kitchenNotes,
            idToken = idToken
        )
        if (result is CreateOrderApiResult.Success) {
            refreshCounts(tenantId, branchId)
        }
        result
    }

    /**
     * Submits a reprint request for a kitchen order ticket across target stations.
     */
    suspend fun reprintKot(
        tenantId: String,
        orderId: String,
        ticketId: String? = null,
        station: String = "ALL",
        reason: String? = null,
        idToken: String
    ): ReprintApiResult = withContext(Dispatchers.IO) {
        apiClient.reprintKot(
            tenantId = tenantId,
            orderId = orderId,
            ticketId = ticketId,
            station = station,
            reason = reason,
            idToken = idToken
        )
    }

    suspend fun retryFailedActions(tenantId: String, branchId: String): Int {
        val count = syncManager.retryFailedActions(tenantId, branchId)
        refreshCounts(tenantId, branchId)
        return count
    }

    /**
     * Immediately updates Room item/order status as SYNCED after an atomic direct Firestore transaction
     * so local UI and Web/Tablet listeners stay 100% in sync with zero stale DIRTY locks.
     */
    suspend fun applySyncedItemsUpdate(
        tenantId: String,
        branchId: String,
        orderId: String,
        orderItemIds: List<String>,
        newStatus: String
    ) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        for (itemId in orderItemIds) {
            itemDao.updateItemStatusLocally(itemId, newStatus, "SYNCED", now)
        }
        val orderItems = itemDao.getItemsForOrder(orderId)
        val derivedStatus = KitchenOrderStatusDeriver.deriveOrderStatus(orderItems)
        orderDao.updateOrderStatusLocally(orderId, derivedStatus, "SYNCED", now)
        loadCachedOrders(tenantId, branchId)
    }

    @Synchronized
    fun stopListeners() {
        orderListenerRegistration?.remove()
        orderListenerRegistration = null

        ticketListenerRegistration?.remove()
        ticketListenerRegistration = null

        _listenerState.value = "DISCONNECTED"
        currentListeningTenantId = null
        currentListeningBranchId = null
    }

    suspend fun loadCachedOrders(tenantId: String, branchId: String) = withContext(Dispatchers.IO) {
        val activeOrders = orderDao.getActiveOrdersForBranch(tenantId, branchId)
        val combined = activeOrders.map { order ->
            val items = itemDao.getItemsForOrder(order.orderId)
            KdsOrderWithItems(order, items)
        }
        _ordersWithItems.value = combined
        _activeOrdersCount.value = activeOrders.size
        _cachedOrdersCount.value = orderDao.getOrderCountForBranch(tenantId, branchId)
        _pendingActionsCount.value = actionDao.getPendingCount(tenantId, branchId)
    }

    fun refreshCounts(tenantId: String, branchId: String) {
        coroutineScope.launch {
            val activeOrders = orderDao.getActiveOrdersForBranch(tenantId, branchId)
            val combined = activeOrders.map { order ->
                val items = itemDao.getItemsForOrder(order.orderId)
                KdsOrderWithItems(order, items)
            }
            _ordersWithItems.value = combined
            _activeOrdersCount.value = activeOrders.size
            _cachedOrdersCount.value = orderDao.getOrderCountForBranch(tenantId, branchId)
            _pendingActionsCount.value = actionDao.getPendingCount(tenantId, branchId)
        }
    }

    private fun updateMetadataState(tenantId: String, branchId: String, state: String, error: String?) {
        coroutineScope.launch {
            val id = "METADATA_${tenantId}_$branchId"
            metadataDao.upsertMetadata(
                KitchenSyncMetadataEntity(
                    id,
                    tenantId,
                    branchId,
                    _lastSyncTimestamp.value,
                    0L,
                    0L,
                    state,
                    error,
                    System.currentTimeMillis()
                )
            )
        }
    }

    private fun updateMetadataSync(tenantId: String, branchId: String, timestamp: Long) {
        coroutineScope.launch {
            val id = "METADATA_${tenantId}_$branchId"
            metadataDao.upsertMetadata(
                KitchenSyncMetadataEntity(
                    id,
                    tenantId,
                    branchId,
                    timestamp,
                    0L,
                    0L,
                    "CONNECTED",
                    null,
                    timestamp
                )
            )
        }
    }

    /**
     * Purges cached tenant orders and actions on staff logout to prevent data leaks.
     * Optionally preserves pending offline actions so they can sync when staff re-logs in.
     */
    suspend fun clearCacheForTenant(tenantId: String, preservePendingActions: Boolean = true) = withContext(Dispatchers.IO) {
        stopListeners()
        orderDao.deleteOrdersForTenant(tenantId)
        itemDao.deleteItemsForTenant(tenantId)
        ticketDao.deleteTicketsForTenant(tenantId)
        if (!preservePendingActions) {
            actionDao.deleteActionsForTenant(tenantId)
        }
        metadataDao.clearMetadataForTenant(tenantId)
        _ordersWithItems.value = emptyList()
        _activeOrdersCount.value = 0
        _cachedOrdersCount.value = 0
        _pendingActionsCount.value = if (preservePendingActions) actionDao.getPendingCount(tenantId, currentListeningBranchId ?: "") else 0
    }
}
