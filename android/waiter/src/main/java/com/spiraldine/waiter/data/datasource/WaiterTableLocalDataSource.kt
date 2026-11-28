package com.spiraldine.waiter.data.datasource

import com.spiraldine.waiter.data.local.dao.WaiterTableDao
import com.spiraldine.waiter.data.local.entity.toDomainModel
import com.spiraldine.waiter.data.local.entity.toEntity
import com.spiraldine.waiter.data.model.WaiterTable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Local Data Source encapsulating Room database interactions for dining floor tables.
 */
class WaiterTableLocalDataSource(
    private val tableDao: WaiterTableDao
) {
    fun observeTables(tenantId: String, branchId: String): Flow<List<WaiterTable>> {
        return tableDao.observeTables(tenantId, branchId).map { entities ->
            entities.map { it.toDomainModel() }
        }
    }

    fun observeTable(tenantId: String, branchId: String, tableId: String): Flow<WaiterTable?> {
        return tableDao.observeTable(tenantId, branchId, tableId).map { it?.toDomainModel() }
    }

    suspend fun getTables(tenantId: String, branchId: String): List<WaiterTable> {
        return tableDao.getTables(tenantId, branchId).map { it.toDomainModel() }
    }

    suspend fun getTable(tenantId: String, branchId: String, tableId: String): WaiterTable? {
        return tableDao.getTable(tenantId, branchId, tableId)?.toDomainModel()
    }

    suspend fun syncTables(
        tenantId: String,
        branchId: String,
        tables: List<WaiterTable>,
        isAuthoritativeComplete: Boolean
    ) {
        val now = System.currentTimeMillis()
        // Strictly filter to tables matching the authorized tenant and branch, with non-null branchId
        val validEntities = tables.filter { table ->
            val branchMatches = !table.branchId.isNullOrBlank() && table.branchId == branchId
            val tenantMatches = table.tenantId.isBlank() || table.tenantId == tenantId
            branchMatches && tenantMatches
        }.map { it.toEntity(targetTenantId = tenantId, targetBranchId = branchId, lastSyncedAt = now) }

        // If some tables in the input were rejected due to mismatch, the snapshot is incomplete
        val effectiveAuthoritative = isAuthoritativeComplete && (validEntities.size == tables.size)

        tableDao.syncBranchTables(
            tenantId = tenantId,
            branchId = branchId,
            tables = validEntities,
            isAuthoritativeComplete = effectiveAuthoritative
        )
    }

    suspend fun clearBranchCache(tenantId: String, branchId: String) {
        tableDao.clearBranchCache(tenantId, branchId)
    }

    suspend fun clearTenantCache(tenantId: String) {
        tableDao.clearTenantCache(tenantId)
    }

    suspend fun clearAll() {
        tableDao.clearAll()
    }
}
