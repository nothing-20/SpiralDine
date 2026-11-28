package com.spiraldine.waiter.data.datasource

import com.spiraldine.waiter.data.local.dao.WaiterShiftDao
import com.spiraldine.waiter.data.local.entity.WaiterHandoverEntity
import com.spiraldine.waiter.data.local.entity.WaiterShiftEntity
import com.spiraldine.waiter.data.model.TableHandoverItem
import com.spiraldine.waiter.data.model.WaiterShift
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

open class WaiterShiftLocalDataSource(
    private val shiftDao: WaiterShiftDao
) {
    open fun getActiveShiftFlow(tenantId: String, branchId: String, staffId: String): Flow<WaiterShift?> {
        return shiftDao.getActiveShiftFlow(tenantId, branchId, staffId).map { it?.toDomain() }
    }

    open suspend fun getActiveShift(tenantId: String, branchId: String, staffId: String): WaiterShift? {
        return shiftDao.getActiveShift(tenantId, branchId, staffId)?.toDomain()
    }

    open suspend fun saveShift(shift: WaiterShift) {
        shiftDao.insertOrUpdateShift(WaiterShiftEntity.fromDomain(shift))
    }

    open fun getPendingIncomingHandoversFlow(
        tenantId: String,
        branchId: String,
        staffId: String
    ): Flow<List<TableHandoverItem>> {
        return shiftDao.getPendingIncomingHandoversFlow(tenantId, branchId, staffId).map { entities ->
            entities.map { it.toDomain() }
        }
    }

    open fun getPendingOutgoingHandoversFlow(
        tenantId: String,
        branchId: String,
        staffId: String
    ): Flow<List<TableHandoverItem>> {
        return shiftDao.getPendingOutgoingHandoversFlow(tenantId, branchId, staffId).map { entities ->
            entities.map { it.toDomain() }
        }
    }

    open suspend fun saveHandovers(tenantId: String, branchId: String, handovers: List<TableHandoverItem>) {
        val entities = handovers.map { WaiterHandoverEntity.fromDomain(it, tenantId, branchId) }
        shiftDao.insertOrUpdateHandovers(entities)
    }

    open suspend fun saveHandover(tenantId: String, branchId: String, handover: TableHandoverItem) {
        shiftDao.insertOrUpdateHandover(WaiterHandoverEntity.fromDomain(handover, tenantId, branchId))
    }

    open suspend fun deleteHandover(tenantId: String, branchId: String, handoverId: String) {
        shiftDao.deleteHandover(tenantId, branchId, handoverId)
    }

    open suspend fun clearForBranch(tenantId: String, branchId: String) {
        shiftDao.clearShiftsForBranch(tenantId, branchId)
        shiftDao.clearHandoversForBranch(tenantId, branchId)
    }

    open suspend fun clearAll() {
        shiftDao.clearAllShifts()
        shiftDao.clearAllHandovers()
    }
}
