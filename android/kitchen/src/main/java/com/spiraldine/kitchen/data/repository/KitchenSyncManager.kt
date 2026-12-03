package com.spiraldine.kitchen.data.repository

import com.spiraldine.kitchen.data.auth.StaffAuthManager
import com.spiraldine.kitchen.data.local.KitchenDatabase
import com.spiraldine.kitchen.data.local.KitchenOrderItemDao
import com.spiraldine.kitchen.data.local.PendingKitchenActionDao
import com.spiraldine.kitchen.data.local.PendingKitchenActionEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import kotlin.math.min
import kotlin.math.pow

class KitchenSyncManager(
    private val actionDao: PendingKitchenActionDao,
    private val itemDao: KitchenOrderItemDao,
    private val apiClient: KitchenApiClient,
    private val authManager: StaffAuthManager,
    private val coroutineScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
    constructor(
        database: KitchenDatabase,
        apiClient: KitchenApiClient,
        authManager: StaffAuthManager,
        coroutineScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    ) : this(
        database.pendingKitchenActionDao(),
        database.kitchenOrderItemDao(),
        apiClient,
        authManager,
        coroutineScope
    )

    private val _isDraining = MutableStateFlow(false)
    val isDraining: StateFlow<Boolean> = _isDraining.asStateFlow()

    private val _lastSyncError = MutableStateFlow<String?>(null)
    val lastSyncError: StateFlow<String?> = _lastSyncError.asStateFlow()

    private val _lastSyncSuccessTime = MutableStateFlow(0L)
    val lastSyncSuccessTime: StateFlow<Long> = _lastSyncSuccessTime.asStateFlow()

    companion object {
        const val MAX_RETRIES = 5
        const val INITIAL_BACKOFF_MS = 1000L
        const val MAX_BACKOFF_MS = 30000L
    }

    fun triggerDrain(tenantId: String, branchId: String) {
        coroutineScope.launch {
            drainQueue(tenantId, branchId)
        }
    }

    suspend fun retryFailedActions(tenantId: String, branchId: String): Int = withContext(Dispatchers.IO) {
        val pending = actionDao.getPendingActions(tenantId, branchId)
        var resetCount = 0
        val now = System.currentTimeMillis()
        for (action in pending) {
            if (action.syncState == "FAILED_TEMPORARY" && action.retryCount >= MAX_RETRIES) {
                actionDao.updateActionState(
                    action.actionId,
                    "PENDING",
                    0,
                    null,
                    now
                )
                resetCount++
            }
        }
        if (resetCount > 0) {
            triggerDrain(tenantId, branchId)
        }
        resetCount
    }

    suspend fun drainQueue(tenantId: String, branchId: String): SyncDrainResult = withContext(Dispatchers.IO) {
        if (_isDraining.value) {
            return@withContext SyncDrainResult(processedCount = 0, successCount = 0, conflictCount = 0, failureCount = 0)
        }

        _isDraining.value = true
        var processed = 0
        var succeeded = 0
        var conflicts = 0
        var failures = 0

        try {
            val pendingActions = actionDao.getPendingActions(tenantId, branchId)
            val now = System.currentTimeMillis()

            for (action in pendingActions) {
                // Check exponential backoff window
                if (action.retryCount > 0) {
                    val backoff = min(
                        MAX_BACKOFF_MS,
                        (INITIAL_BACKOFF_MS * 2.0.pow(action.retryCount.toDouble())).toLong()
                    )
                    if (now - action.lastAttemptTimestamp < backoff) {
                        // Skip action until backoff elapses
                        continue
                    }
                }

                processed++
                val token = authManager.getIdToken(forceRefresh = false)
                if (token.isNullOrBlank()) {
                    actionDao.updateActionState(
                        action.actionId,
                        "FAILED_TEMPORARY",
                        action.retryCount + 1,
                        "Authentication token unavailable. Waiting for staff credentials.",
                        now
                    )
                    failures++
                    _lastSyncError.value = "Authentication token unavailable."
                    continue
                }

                // Mark IN_FLIGHT
                actionDao.updateActionState(
                    action.actionId,
                    "IN_FLIGHT",
                    action.retryCount,
                    null,
                    now
                )

                val result = executeAction(action, token)
                when (result) {
                    is KitchenApiResult.Success -> {
                        succeeded++
                        actionDao.markActionSynced(action.actionId, System.currentTimeMillis())
                        _lastSyncSuccessTime.value = System.currentTimeMillis()
                        _lastSyncError.value = null

                        // If it was a single item, update local item sync status
                        if (!action.orderItemId.isNullOrBlank()) {
                            itemDao.updateItemStatusLocally(
                                action.orderItemId,
                                result.newStatus,
                                "SYNCED",
                                System.currentTimeMillis()
                            )
                        }
                    }
                    is KitchenApiResult.Conflict409 -> {
                        conflicts++
                        // Concurrency conflict: NEVER blindly retry. Reconcile with server state.
                        actionDao.markActionConflict(
                            action.actionId,
                            "Concurrency conflict (409): ${result.message}",
                            System.currentTimeMillis()
                        )
                        _lastSyncError.value = "Order updated elsewhere (409 conflict): ${result.message}"
                    }
                    is KitchenApiResult.Unauthorized401, is KitchenApiResult.Forbidden403 -> {
                        failures++
                        // Permanent authorization failure
                        actionDao.markActionRejected(
                            action.actionId,
                            "Authorization rejected: ${(result as? KitchenApiResult.Unauthorized401)?.message ?: (result as KitchenApiResult.Forbidden403).message}",
                            System.currentTimeMillis()
                        )
                        _lastSyncError.value = "Staff authorization denied."
                    }
                    is KitchenApiResult.PermanentError -> {
                        failures++
                        // Permanent error (e.g. 400 Bad Request, 404 Not Found): Never retry
                        actionDao.markActionRejected(
                            action.actionId,
                            result.message,
                            System.currentTimeMillis()
                        )
                        _lastSyncError.value = result.message
                    }
                    is KitchenApiResult.NetworkError -> {
                        failures++
                        val nextRetries = action.retryCount + 1
                        if (nextRetries >= MAX_RETRIES) {
                            actionDao.updateActionState(
                                action.actionId,
                                "FAILED_TEMPORARY",
                                nextRetries,
                                "Exceeded maximum retry attempts ($MAX_RETRIES): ${result.message}",
                                System.currentTimeMillis()
                            )
                        } else {
                            actionDao.updateActionState(
                                action.actionId,
                                "FAILED_TEMPORARY",
                                nextRetries,
                                result.message,
                                System.currentTimeMillis()
                            )
                        }
                        _lastSyncError.value = result.message
                    }
                }
            }
        } finally {
            _isDraining.value = false
        }

        SyncDrainResult(
            processedCount = processed,
            successCount = succeeded,
            conflictCount = conflicts,
            failureCount = failures
        )
    }

    private suspend fun executeAction(
        action: PendingKitchenActionEntity,
        token: String
    ): KitchenApiResult {
        return when (action.actionType) {
            "ITEM_STATUS_UPDATE" -> {
                val orderItemId = action.orderItemId ?: return KitchenApiResult.PermanentError(400, "Missing orderItemId")
                apiClient.updateItemStatus(
                    tenantId = action.tenantId,
                    orderId = action.orderId,
                    orderItemId = orderItemId,
                    status = action.requestedTransition,
                    ifMatchStatus = action.expectedPreviousStatus,
                    idToken = token
                )
            }
            "BULK_ITEM_STATUS_UPDATE" -> {
                val orderItemIds = parseItemIds(action.payloadJson)
                apiClient.updateBulkItemStatus(
                    tenantId = action.tenantId,
                    orderId = action.orderId,
                    orderItemIds = orderItemIds,
                    status = action.requestedTransition,
                    idToken = token
                )
            }
            else -> KitchenApiResult.PermanentError(400, "Unknown actionType: ${action.actionType}")
        }
    }

    private fun parseItemIds(jsonStr: String?): List<String> {
        if (jsonStr.isNullOrBlank()) return emptyList()
        val list = mutableListOf<String>()
        try {
            val arr = JSONArray(jsonStr)
            for (i in 0 until arr.length()) {
                list.add(arr.getString(i))
            }
        } catch (_: Exception) {}
        return list
    }
}

data class SyncDrainResult(
    val processedCount: Int,
    val successCount: Int,
    val conflictCount: Int,
    val failureCount: Int
)
