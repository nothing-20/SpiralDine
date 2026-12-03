package com.spiraldine.waiter.data.datasource

import com.spiraldine.waiter.data.local.dao.WaiterAlertDao
import com.spiraldine.waiter.data.local.entity.WaiterAlertEntity
import com.spiraldine.waiter.data.model.AlertCategory
import com.spiraldine.waiter.data.model.WaiterServiceAlert
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

open class WaiterServiceLocalDataSource(
    private val alertDao: WaiterAlertDao
) {
    open fun getActiveAlertsFlow(tenantId: String, branchId: String): Flow<List<WaiterServiceAlert>> {
        return alertDao.getActiveAlertsFlow(tenantId, branchId).map { entities ->
            entities.map { it.toDomain() }
        }
    }

    open fun getActiveAlertsByCategoryFlow(
        tenantId: String,
        branchId: String,
        category: AlertCategory
    ): Flow<List<WaiterServiceAlert>> {
        return alertDao.getActiveAlertsByCategoryFlow(tenantId, branchId, category.name).map { entities ->
            entities.map { it.toDomain() }
        }
    }

    open suspend fun getAlertById(tenantId: String, branchId: String, alertId: String): WaiterServiceAlert? {
        return alertDao.getAlertById(tenantId, branchId, alertId)?.toDomain()
    }

    open suspend fun saveAlerts(alerts: List<WaiterServiceAlert>) {
        val entities = alerts.map { WaiterAlertEntity.fromDomain(it) }
        alertDao.insertOrUpdateAlerts(entities)
    }

    open suspend fun replaceCategoryAlerts(
        tenantId: String,
        branchId: String,
        category: AlertCategory,
        alerts: List<WaiterServiceAlert>
    ) {
        val entities = alerts.map { WaiterAlertEntity.fromDomain(it) }
        alertDao.replaceCategoryAlerts(tenantId, branchId, category.name, entities)
    }

    open suspend fun replaceAllActiveAlerts(
        tenantId: String,
        branchId: String,
        alerts: List<WaiterServiceAlert>
    ) {
        val entities = alerts.map { WaiterAlertEntity.fromDomain(it) }
        alertDao.replaceAllActiveAlerts(tenantId, branchId, entities)
    }

    open suspend fun saveAlert(alert: WaiterServiceAlert) {
        alertDao.insertOrUpdateAlert(WaiterAlertEntity.fromDomain(alert))
    }

    open suspend fun deleteAlert(tenantId: String, branchId: String, alertId: String) {
        alertDao.deleteAlert(tenantId, branchId, alertId)
    }

    open suspend fun purgeResolvedAlerts(tenantId: String, branchId: String) {
        alertDao.purgeResolvedAlerts(tenantId, branchId)
    }

    open suspend fun clearForBranch(tenantId: String, branchId: String) {
        alertDao.clearForBranch(tenantId, branchId)
    }

    open suspend fun clearAll() {
        alertDao.clearAll()
    }
}
