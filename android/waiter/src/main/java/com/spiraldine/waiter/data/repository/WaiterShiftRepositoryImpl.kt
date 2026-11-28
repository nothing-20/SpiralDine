package com.spiraldine.waiter.data.repository

import com.spiraldine.waiter.data.datasource.WaiterShiftLocalDataSource
import com.spiraldine.waiter.data.datasource.WaiterShiftRemoteDataSource
import com.spiraldine.waiter.data.model.ShiftClosingRequest
import com.spiraldine.waiter.data.model.ShiftStatusResponse
import com.spiraldine.waiter.data.model.TableHandoverItem
import com.spiraldine.waiter.data.model.WaiterShift
import kotlinx.coroutines.flow.Flow

class WaiterShiftRepositoryImpl(
    private val localDataSource: WaiterShiftLocalDataSource,
    private val remoteDataSource: WaiterShiftRemoteDataSource = WaiterShiftRemoteDataSource()
) : WaiterShiftRepository {

    override fun observeActiveShift(tenantId: String, branchId: String, staffId: String): Flow<WaiterShift?> {
        return localDataSource.getActiveShiftFlow(tenantId, branchId, staffId)
    }

    override fun observeIncomingHandovers(tenantId: String, branchId: String, staffId: String): Flow<List<TableHandoverItem>> {
        return localDataSource.getPendingIncomingHandoversFlow(tenantId, branchId, staffId)
    }

    override fun observeOutgoingHandovers(tenantId: String, branchId: String, staffId: String): Flow<List<TableHandoverItem>> {
        return localDataSource.getPendingOutgoingHandoversFlow(tenantId, branchId, staffId)
    }

    override suspend fun syncShiftStatus(tenantId: String, branchId: String, staffId: String): Result<ShiftStatusResponse> {
        val result = remoteDataSource.fetchShiftStatus(tenantId, branchId, staffId)
        return result.onSuccess { response ->
            if (response.activeShift != null) {
                localDataSource.saveShift(response.activeShift)
            }
            val allHandovers = response.incomingHandovers + response.outgoingHandovers
            localDataSource.saveHandovers(tenantId, branchId, allHandovers)
        }
    }

    override suspend fun clockIn(tenantId: String, branchId: String, staffId: String, staffName: String): Result<WaiterShift> {
        val result = remoteDataSource.clockAction(
            tenantId = tenantId,
            branchId = branchId,
            staffId = staffId,
            staffName = staffName,
            action = "CLOCK_IN"
        )
        return result.onSuccess { shift ->
            localDataSource.saveShift(shift)
        }
    }

    override suspend fun startBreak(tenantId: String, branchId: String, staffId: String, staffName: String, shiftId: String): Result<WaiterShift> {
        val result = remoteDataSource.clockAction(
            tenantId = tenantId,
            branchId = branchId,
            staffId = staffId,
            staffName = staffName,
            action = "START_BREAK",
            shiftId = shiftId
        )
        return result.onSuccess { shift ->
            localDataSource.saveShift(shift)
        }
    }

    override suspend fun endBreak(tenantId: String, branchId: String, staffId: String, staffName: String, shiftId: String): Result<WaiterShift> {
        val result = remoteDataSource.clockAction(
            tenantId = tenantId,
            branchId = branchId,
            staffId = staffId,
            staffName = staffName,
            action = "END_BREAK",
            shiftId = shiftId
        )
        return result.onSuccess { shift ->
            localDataSource.saveShift(shift)
        }
    }

    override suspend fun clockOut(
        tenantId: String,
        branchId: String,
        staffId: String,
        staffName: String,
        shiftId: String,
        reason: String?
    ): Result<WaiterShift> {
        val result = remoteDataSource.clockAction(
            tenantId = tenantId,
            branchId = branchId,
            staffId = staffId,
            staffName = staffName,
            action = "CLOCK_OUT",
            shiftId = shiftId,
            reason = reason
        )
        return result.onSuccess { shift ->
            localDataSource.saveShift(shift)
        }
    }

    override suspend fun requestHandover(
        tenantId: String,
        branchId: String,
        handoverBy: String,
        handoverByName: String,
        handoverTo: String,
        handoverToName: String,
        tableIds: List<String>,
        reason: String?
    ): Result<TableHandoverItem> {
        val result = remoteDataSource.handoverAction(
            tenantId = tenantId,
            branchId = branchId,
            action = "REQUEST_HANDOVER",
            handoverBy = handoverBy,
            handoverByName = handoverByName,
            handoverTo = handoverTo,
            handoverToName = handoverToName,
            tableIds = tableIds,
            reason = reason
        )
        return result.onSuccess { handover ->
            localDataSource.saveHandover(tenantId, branchId, handover)
        }
    }

    override suspend fun acceptHandover(
        tenantId: String,
        branchId: String,
        handoverId: String,
        staffId: String,
        staffName: String
    ): Result<TableHandoverItem> {
        val result = remoteDataSource.handoverAction(
            tenantId = tenantId,
            branchId = branchId,
            action = "ACCEPT_HANDOVER",
            handoverBy = "",
            handoverByName = "",
            handoverTo = staffId,
            handoverToName = staffName,
            tableIds = emptyList(),
            handoverId = handoverId
        )
        return result.onSuccess {
            localDataSource.deleteHandover(tenantId, branchId, handoverId)
        }
    }

    override suspend fun rejectHandover(
        tenantId: String,
        branchId: String,
        handoverId: String,
        staffId: String,
        staffName: String,
        reason: String?
    ): Result<TableHandoverItem> {
        val result = remoteDataSource.handoverAction(
            tenantId = tenantId,
            branchId = branchId,
            action = "REJECT_HANDOVER",
            handoverBy = "",
            handoverByName = "",
            handoverTo = staffId,
            handoverToName = staffName,
            tableIds = emptyList(),
            handoverId = handoverId,
            reason = reason
        )
        return result.onSuccess {
            localDataSource.deleteHandover(tenantId, branchId, handoverId)
        }
    }

    override suspend fun submitShiftClosingRequest(
        tenantId: String,
        branchId: String,
        staffId: String,
        staffName: String,
        notes: String
    ): Result<ShiftClosingRequest> {
        return remoteDataSource.submitShiftCloseRequest(
            tenantId = tenantId,
            branchId = branchId,
            staffId = staffId,
            staffName = staffName,
            notes = notes
        )
    }
}
