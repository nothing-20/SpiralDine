package com.spiraldine.kitchen.data.repository

import com.spiraldine.kitchen.data.local.KitchenDatabase
import com.spiraldine.kitchen.data.local.PendingKitchenActionDao
import com.spiraldine.kitchen.data.local.PendingKitchenActionEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.util.UUID

class KitchenActionQueueManager(
    private val actionDao: PendingKitchenActionDao
) {
    constructor(database: KitchenDatabase) : this(database.pendingKitchenActionDao())

    suspend fun enqueueItemStatusUpdate(
        tenantId: String,
        branchId: String,
        orderId: String,
        orderItemId: String,
        requestedTransition: String,
        expectedPreviousStatus: String?,
        expectedOrderVersion: Long = 1L
    ): PendingKitchenActionEntity = withContext(Dispatchers.IO) {
        val existing = actionDao.findDuplicatePendingAction(
            tenantId,
            branchId,
            orderId,
            orderItemId,
            requestedTransition
        )
        if (existing != null) {
            return@withContext existing
        }

        val action = PendingKitchenActionEntity(
            UUID.randomUUID().toString(),
            tenantId,
            branchId,
            orderId,
            orderItemId,
            "ITEM_STATUS_UPDATE",
            requestedTransition,
            expectedPreviousStatus,
            expectedOrderVersion,
            System.currentTimeMillis(),
            0,
            "PENDING",
            null,
            null,
            0L
        )

        actionDao.insertAction(action)
        action
    }

    suspend fun enqueueBulkItemStatusUpdate(
        tenantId: String,
        branchId: String,
        orderId: String,
        orderItemIds: List<String>,
        requestedTransition: String
    ): PendingKitchenActionEntity = withContext(Dispatchers.IO) {
        val payloadArray = JSONArray()
        orderItemIds.forEach { payloadArray.put(it) }

        val action = PendingKitchenActionEntity(
            UUID.randomUUID().toString(),
            tenantId,
            branchId,
            orderId,
            null,
            "BULK_ITEM_STATUS_UPDATE",
            requestedTransition,
            null,
            1L,
            System.currentTimeMillis(),
            0,
            "PENDING",
            null,
            payloadArray.toString(),
            0L
        )

        actionDao.insertAction(action)
        action
    }

    suspend fun getPendingActions(tenantId: String, branchId: String): List<PendingKitchenActionEntity> = withContext(Dispatchers.IO) {
        actionDao.getPendingActions(tenantId, branchId)
    }

    suspend fun getPendingCount(tenantId: String, branchId: String): Int = withContext(Dispatchers.IO) {
        actionDao.getPendingCount(tenantId, branchId)
    }
}
