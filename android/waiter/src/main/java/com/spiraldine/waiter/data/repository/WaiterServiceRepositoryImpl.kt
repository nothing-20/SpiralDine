package com.spiraldine.waiter.data.repository

import com.spiraldine.waiter.data.datasource.WaiterServiceLocalDataSource
import com.spiraldine.waiter.data.datasource.WaiterServiceRemoteDataSource
import com.spiraldine.waiter.data.model.AlertCategory
import com.spiraldine.waiter.data.model.AlertStatus
import com.spiraldine.waiter.data.model.WaiterServiceAlert
import kotlinx.coroutines.flow.Flow

class WaiterServiceRepositoryImpl(
    private val localDataSource: WaiterServiceLocalDataSource,
    private val remoteDataSource: WaiterServiceRemoteDataSource = WaiterServiceRemoteDataSource()
) : WaiterServiceRepository {

    override fun observeAlerts(tenantId: String, branchId: String): Flow<List<WaiterServiceAlert>> {
        return localDataSource.getActiveAlertsFlow(tenantId, branchId)
    }

    override fun observeAlertsByCategory(
        tenantId: String,
        branchId: String,
        category: AlertCategory
    ): Flow<List<WaiterServiceAlert>> {
        return localDataSource.getActiveAlertsByCategoryFlow(tenantId, branchId, category)
    }

    override suspend fun syncAlerts(tenantId: String, branchId: String): Result<List<WaiterServiceAlert>> {
        val result = remoteDataSource.fetchServiceAlerts(tenantId, branchId)
        return result.onSuccess { alerts ->
            // Save incoming active alerts
            localDataSource.saveAlerts(alerts)
            // Purge any local alerts that have been resolved or are no longer in active response
            localDataSource.purgeResolvedAlerts(tenantId, branchId)
        }
    }

    override suspend fun claimAlert(
        tenantId: String,
        branchId: String,
        alertId: String,
        idempotencyKey: String?
    ): Result<WaiterServiceAlert> {
        val result = remoteDataSource.claimAlert(tenantId, branchId, alertId, idempotencyKey)
        return result.onSuccess { updatedAlert ->
            val existing = localDataSource.getAlertById(tenantId, branchId, alertId)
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
        val result = remoteDataSource.resolveAlert(tenantId, branchId, alertId, idempotencyKey)
        return result.onSuccess {
            // Delete resolved alert from local active cache
            localDataSource.deleteAlert(tenantId, branchId, alertId)
        }
    }

    override suspend fun markOrderDelivered(
        tenantId: String,
        branchId: String,
        orderId: String,
        idempotencyKey: String?
    ): Result<Unit> {
        val result = remoteDataSource.markOrderDelivered(tenantId, branchId, orderId, idempotencyKey)
        return result.onSuccess {
            // Delete pickup alert matching this order from local active cache
            localDataSource.deleteAlert(tenantId, branchId, orderId)
        }
    }
}
