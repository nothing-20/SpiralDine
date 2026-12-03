package com.spiraldine.waiter.data.repository

import com.google.firebase.firestore.ListenerRegistration
import com.spiraldine.waiter.data.config.FirebaseConfig
import com.spiraldine.waiter.data.datasource.WaiterServiceLocalDataSource
import com.spiraldine.waiter.data.datasource.WaiterServiceRemoteDataSource
import com.spiraldine.waiter.data.model.AlertCategory
import com.spiraldine.waiter.data.model.AlertStatus
import com.spiraldine.waiter.data.model.WaiterServiceAlert
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

class WaiterServiceRepositoryImpl(
    private val localDataSource: WaiterServiceLocalDataSource,
    private val remoteDataSource: WaiterServiceRemoteDataSource = WaiterServiceRemoteDataSource()
) : WaiterServiceRepository {

    private var requestsListenerRegistration: ListenerRegistration? = null
    private var ordersListenerRegistration: ListenerRegistration? = null
    private var activeListeningTenant: String? = null
    private var activeListeningBranch: String? = null
    private val listenerScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    @Synchronized
    private fun startRealtimeAlertsSync(tenantId: String, branchId: String) {
        val cleanTenant = tenantId.trim().ifEmpty { "spiral-restaurant-ilpc" }
        val cleanBranch = branchId.trim().ifEmpty { "main" }

        if (requestsListenerRegistration != null &&
            ordersListenerRegistration != null &&
            activeListeningTenant == cleanTenant &&
            activeListeningBranch == cleanBranch
        ) {
            return
        }

        stopRealtimeAlertsSync()
        activeListeningTenant = cleanTenant
        activeListeningBranch = cleanBranch

        try {
            val firestore = FirebaseConfig.firestore

            // 1. Real-time Tableside Assistance Requests listener
            val requestsCol = firestore.collection("restaurants").document(cleanTenant).collection("waiterRequests")
            requestsListenerRegistration = requestsCol.addSnapshotListener { snapshot, error ->
                if (error != null) {
                    android.util.Log.w("WaiterServiceRepo", "Real-time waiterRequests sync notice: ${error.message}")
                    return@addSnapshotListener
                }
                if (snapshot == null) return@addSnapshotListener

                listenerScope.launch {
                    val alerts = snapshot.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        WaiterServiceRemoteDataSource.parseFirestoreAssistanceAlert(
                            data = data,
                            docId = doc.id,
                            tenantId = cleanTenant,
                            branchId = cleanBranch
                        )
                    }
                    localDataSource.replaceCategoryAlerts(
                        tenantId = cleanTenant,
                        branchId = cleanBranch,
                        category = AlertCategory.ASSISTANCE,
                        alerts = alerts
                    )
                }
            }

            // 2. Real-time Kitchen READY Orders listener (Kitchen Pickups)
            val ordersCol = firestore.collection("restaurants").document(cleanTenant).collection("orders")
            ordersListenerRegistration = ordersCol.addSnapshotListener { snapshot, error ->
                if (error != null) {
                    android.util.Log.w("WaiterServiceRepo", "Real-time READY orders sync notice: ${error.message}")
                    return@addSnapshotListener
                }
                if (snapshot == null) return@addSnapshotListener

                listenerScope.launch {
                    val pickupAlerts = snapshot.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        WaiterServiceRemoteDataSource.parseFirestoreOrderPickup(
                            data = data,
                            docId = doc.id,
                            tenantId = cleanTenant,
                            branchId = cleanBranch
                        )
                    }
                    localDataSource.replaceCategoryAlerts(
                        tenantId = cleanTenant,
                        branchId = cleanBranch,
                        category = AlertCategory.PICKUP,
                        alerts = pickupAlerts
                    )
                }
            }
        } catch (_: Throwable) {
            // Non-fatal if Firebase isn't initialized (e.g. in test suites)
        }
    }

    @Synchronized
    fun stopRealtimeAlertsSync() {
        try {
            requestsListenerRegistration?.remove()
        } catch (_: Throwable) {}
        try {
            ordersListenerRegistration?.remove()
        } catch (_: Throwable) {}
        requestsListenerRegistration = null
        ordersListenerRegistration = null
        activeListeningTenant = null
        activeListeningBranch = null
    }

    override fun observeAlerts(tenantId: String, branchId: String): Flow<List<WaiterServiceAlert>> {
        val cleanTenant = tenantId.trim()
        val cleanBranch = branchId.trim()
        startRealtimeAlertsSync(cleanTenant, cleanBranch)
        return localDataSource.getActiveAlertsFlow(cleanTenant, cleanBranch)
    }

    override fun observeAlertsByCategory(
        tenantId: String,
        branchId: String,
        category: AlertCategory
    ): Flow<List<WaiterServiceAlert>> {
        val cleanTenant = tenantId.trim()
        val cleanBranch = branchId.trim()
        startRealtimeAlertsSync(cleanTenant, cleanBranch)
        return localDataSource.getActiveAlertsByCategoryFlow(cleanTenant, cleanBranch, category)
    }

    override suspend fun syncAlerts(tenantId: String, branchId: String): Result<List<WaiterServiceAlert>> {
        val cleanTenant = tenantId.trim()
        val cleanBranch = branchId.trim()
        val result = remoteDataSource.fetchServiceAlerts(cleanTenant, cleanBranch)
        return result.onSuccess { alerts ->
            localDataSource.replaceAllActiveAlerts(cleanTenant, cleanBranch, alerts)
        }
    }

    override suspend fun claimAlert(
        tenantId: String,
        branchId: String,
        alertId: String,
        idempotencyKey: String?
    ): Result<WaiterServiceAlert> {
        val cleanTenant = tenantId.trim()
        val cleanBranch = branchId.trim()
        val result = remoteDataSource.claimAlert(cleanTenant, cleanBranch, alertId, idempotencyKey)
        return result.onSuccess { updatedAlert ->
            val existing = localDataSource.getAlertById(cleanTenant, cleanBranch, alertId)
            val merged = if (existing != null) {
                existing.copy(
                    status = AlertStatus.IN_PROGRESS,
                    claimedBy = updatedAlert.claimedBy,
                    claimedById = updatedAlert.claimedById,
                    claimedAt = updatedAlert.claimedAt
                )
            } else {
                updatedAlert
            }
            localDataSource.saveAlert(merged)
        }
    }

    override suspend fun resolveAlert(
        tenantId: String,
        branchId: String,
        alertId: String,
        idempotencyKey: String?
    ): Result<WaiterServiceAlert> {
        val cleanTenant = tenantId.trim()
        val cleanBranch = branchId.trim()
        val result = remoteDataSource.resolveAlert(cleanTenant, cleanBranch, alertId, idempotencyKey)
        return result.onSuccess {
            localDataSource.deleteAlert(cleanTenant, cleanBranch, alertId)
        }
    }

    override suspend fun markOrderDelivered(
        tenantId: String,
        branchId: String,
        orderId: String,
        idempotencyKey: String?
    ): Result<Unit> {
        val cleanTenant = tenantId.trim()
        val cleanBranch = branchId.trim()
        val result = remoteDataSource.markOrderDelivered(cleanTenant, cleanBranch, orderId, idempotencyKey)
        return result.onSuccess {
            localDataSource.deleteAlert(cleanTenant, cleanBranch, orderId)
        }
    }
}
