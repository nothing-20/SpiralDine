package com.spiraldine.waiter.data.repository

import com.spiraldine.waiter.data.model.AlertCategory
import com.spiraldine.waiter.data.model.WaiterServiceAlert
import kotlinx.coroutines.flow.Flow

interface WaiterServiceRepository {
    fun observeAlerts(tenantId: String, branchId: String): Flow<List<WaiterServiceAlert>>
    fun observeAlertsByCategory(tenantId: String, branchId: String, category: AlertCategory): Flow<List<WaiterServiceAlert>>
    suspend fun syncAlerts(tenantId: String, branchId: String): Result<List<WaiterServiceAlert>>
    suspend fun claimAlert(tenantId: String, branchId: String, alertId: String, idempotencyKey: String? = null): Result<WaiterServiceAlert>
    suspend fun resolveAlert(tenantId: String, branchId: String, alertId: String, idempotencyKey: String? = null): Result<WaiterServiceAlert>
    suspend fun markOrderDelivered(tenantId: String, branchId: String, orderId: String, idempotencyKey: String? = null): Result<Unit>
}
