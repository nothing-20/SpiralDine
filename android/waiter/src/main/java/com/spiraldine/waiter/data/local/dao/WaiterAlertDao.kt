package com.spiraldine.waiter.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.spiraldine.waiter.data.local.entity.WaiterAlertEntity
import kotlinx.coroutines.flow.Flow

/**
 * Room Data Access Object for Waiter Service Alerts & Kitchen Pickups.
 */
@Dao
interface WaiterAlertDao {

    @Query("""
        SELECT * FROM waiter_service_alerts 
        WHERE tenantId = :tenantId AND branchId = :branchId AND status != 'RESOLVED' 
        ORDER BY createdAt ASC
    """)
    fun getActiveAlertsFlow(tenantId: String, branchId: String): Flow<List<WaiterAlertEntity>>

    @Query("""
        SELECT * FROM waiter_service_alerts 
        WHERE tenantId = :tenantId AND branchId = :branchId AND category = :category AND status != 'RESOLVED' 
        ORDER BY createdAt ASC
    """)
    fun getActiveAlertsByCategoryFlow(tenantId: String, branchId: String, category: String): Flow<List<WaiterAlertEntity>>

    @Query("""
        SELECT * FROM waiter_service_alerts 
        WHERE tenantId = :tenantId AND branchId = :branchId AND alertId = :alertId
    """)
    suspend fun getAlertById(tenantId: String, branchId: String, alertId: String): WaiterAlertEntity?

    @Query("""
        SELECT * FROM waiter_service_alerts 
        WHERE tenantId = :tenantId AND branchId = :branchId AND tableId = :tableId AND status != 'RESOLVED'
    """)
    suspend fun getActiveAlertsForTable(tenantId: String, branchId: String, tableId: String): List<WaiterAlertEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdateAlerts(alerts: List<WaiterAlertEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdateAlert(alert: WaiterAlertEntity)

    @Query("DELETE FROM waiter_service_alerts WHERE tenantId = :tenantId AND branchId = :branchId AND (alertId = :alertId OR orderId = :alertId)")
    suspend fun deleteAlert(tenantId: String, branchId: String, alertId: String)

    @Query("DELETE FROM waiter_service_alerts WHERE tenantId = :tenantId AND branchId = :branchId AND status = 'RESOLVED'")
    suspend fun purgeResolvedAlerts(tenantId: String, branchId: String)

    @Query("DELETE FROM waiter_service_alerts WHERE tenantId = :tenantId AND branchId = :branchId AND category = :category")
    suspend fun clearCategory(tenantId: String, branchId: String, category: String)

    @Transaction
    suspend fun replaceCategoryAlerts(
        tenantId: String,
        branchId: String,
        category: String,
        alerts: List<WaiterAlertEntity>
    ) {
        clearCategory(tenantId, branchId, category)
        if (alerts.isNotEmpty()) {
            insertOrUpdateAlerts(alerts)
        }
    }

    @Transaction
    suspend fun replaceAllActiveAlerts(
        tenantId: String,
        branchId: String,
        alerts: List<WaiterAlertEntity>
    ) {
        clearForBranch(tenantId, branchId)
        if (alerts.isNotEmpty()) {
            insertOrUpdateAlerts(alerts)
        }
    }

    @Query("DELETE FROM waiter_service_alerts WHERE tenantId = :tenantId AND branchId = :branchId")
    suspend fun clearForBranch(tenantId: String, branchId: String)

    @Query("DELETE FROM waiter_service_alerts")
    suspend fun clearAll()
}
