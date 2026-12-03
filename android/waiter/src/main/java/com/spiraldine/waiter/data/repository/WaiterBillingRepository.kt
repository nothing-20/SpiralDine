package com.spiraldine.waiter.data.repository

import com.spiraldine.waiter.data.model.CoverSplit
import com.spiraldine.waiter.data.model.PaymentSettlementResult
import com.spiraldine.waiter.data.model.PaymentSubmissionRequest
import com.spiraldine.waiter.data.model.WaiterBill
import kotlinx.coroutines.flow.Flow

interface WaiterBillingRepository {
    fun observeBill(tenantId: String, branchId: String, tableId: String): Flow<WaiterBill?>

    suspend fun getBillCached(tenantId: String, branchId: String, tableId: String): WaiterBill?

    suspend fun fetchOrGenerateBill(
        tenantId: String,
        branchId: String,
        tableId: String,
        tableNumber: String,
        sessionId: String,
        orderId: String? = null
    ): Result<WaiterBill>

    suspend fun splitBillEqual(
        tenantId: String,
        branchId: String,
        tableId: String,
        billId: String,
        coversCount: Int
    ): Result<List<CoverSplit>>

    suspend fun splitBillCustom(
        tenantId: String,
        branchId: String,
        tableId: String,
        billId: String,
        customAmountsCents: List<Long>
    ): Result<List<CoverSplit>>

    suspend fun splitBillByItem(
        tenantId: String,
        branchId: String,
        tableId: String,
        billId: String,
        assignments: Map<String, List<String>>
    ): Result<List<CoverSplit>>

    suspend fun splitBillBySeat(
        tenantId: String,
        branchId: String,
        tableId: String,
        billId: String,
        seatAssignments: Map<String, Int>
    ): Result<List<CoverSplit>>

    suspend fun clearSplit(
        tenantId: String,
        branchId: String,
        tableId: String,
        billId: String
    ): Result<Unit>

    suspend fun settlePayment(
        tableId: String,
        tableNumber: String,
        request: PaymentSubmissionRequest
    ): Result<PaymentSettlementResult>

    suspend fun clearBillCache(tenantId: String, branchId: String, tableId: String)
}
