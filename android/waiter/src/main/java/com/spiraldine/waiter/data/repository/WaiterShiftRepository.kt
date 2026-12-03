package com.spiraldine.waiter.data.repository

import com.spiraldine.waiter.data.model.ShiftClosingRequest
import com.spiraldine.waiter.data.model.ShiftStatusResponse
import com.spiraldine.waiter.data.model.TableHandoverItem
import com.spiraldine.waiter.data.model.WaiterShift
import kotlinx.coroutines.flow.Flow

interface WaiterShiftRepository {
    fun observeActiveShift(tenantId: String, branchId: String, staffId: String): Flow<WaiterShift?>
    fun observeIncomingHandovers(tenantId: String, branchId: String, staffId: String): Flow<List<TableHandoverItem>>
    fun observeOutgoingHandovers(tenantId: String, branchId: String, staffId: String): Flow<List<TableHandoverItem>>

    suspend fun syncShiftStatus(tenantId: String, branchId: String, staffId: String): Result<ShiftStatusResponse>
    suspend fun clockIn(tenantId: String, branchId: String, staffId: String, staffName: String): Result<WaiterShift>
    suspend fun startBreak(tenantId: String, branchId: String, staffId: String, staffName: String, shiftId: String): Result<WaiterShift>
    suspend fun endBreak(tenantId: String, branchId: String, staffId: String, staffName: String, shiftId: String): Result<WaiterShift>
    suspend fun clockOut(tenantId: String, branchId: String, staffId: String, staffName: String, shiftId: String, reason: String? = null): Result<WaiterShift>

    suspend fun requestHandover(
        tenantId: String,
        branchId: String,
        handoverBy: String,
        handoverByName: String,
        handoverTo: String,
        handoverToName: String,
        tableIds: List<String>,
        reason: String? = null
    ): Result<TableHandoverItem>

    suspend fun acceptHandover(
        tenantId: String,
        branchId: String,
        handoverId: String,
        staffId: String,
        staffName: String
    ): Result<TableHandoverItem>

    suspend fun rejectHandover(
        tenantId: String,
        branchId: String,
        handoverId: String,
        staffId: String,
        staffName: String,
        reason: String? = null
    ): Result<TableHandoverItem>

    suspend fun submitShiftClosingRequest(
        tenantId: String,
        branchId: String,
        staffId: String,
        staffName: String,
        notes: String = ""
    ): Result<ShiftClosingRequest>
}
