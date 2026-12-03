package com.spiraldine.waiter.data.repository

import com.spiraldine.waiter.data.datasource.WaiterBillingLocalDataSource
import com.spiraldine.waiter.data.datasource.WaiterBillingRemoteDataSource
import com.spiraldine.waiter.data.local.entity.WaiterPaymentEntity
import com.spiraldine.waiter.data.model.CoverSplit
import com.spiraldine.waiter.data.model.PaymentSettlementResult
import com.spiraldine.waiter.data.model.PaymentSubmissionRequest
import com.spiraldine.waiter.data.model.WaiterBill
import kotlinx.coroutines.flow.Flow

class WaiterBillingRepositoryImpl(
    private val localDataSource: WaiterBillingLocalDataSource,
    private val remoteDataSource: WaiterBillingRemoteDataSource = WaiterBillingRemoteDataSource()
) : WaiterBillingRepository {

    override fun observeBill(tenantId: String, branchId: String, tableId: String): Flow<WaiterBill?> {
        return localDataSource.observeBillForTable(tenantId, branchId, tableId)
    }

    override suspend fun getBillCached(tenantId: String, branchId: String, tableId: String): WaiterBill? {
        return localDataSource.getBillForTable(tenantId, branchId, tableId)
    }

    override suspend fun fetchOrGenerateBill(
        tenantId: String,
        branchId: String,
        tableId: String,
        tableNumber: String,
        sessionId: String,
        orderId: String?
    ): Result<WaiterBill> {
        val remoteResult = remoteDataSource.generateBill(
            tenantId = tenantId,
            branchId = branchId,
            tableId = tableId,
            tableNumber = tableNumber,
            sessionId = sessionId,
            orderId = orderId
        )

        return remoteResult.onSuccess { bill ->
            localDataSource.saveBill(bill)
        }.recoverCatching { error ->
            // If offline, check if we have a locally cached bill
            val cached = localDataSource.getBillForTable(tenantId, branchId, tableId)
            cached ?: throw error
        }
    }

    override suspend fun splitBillEqual(
        tenantId: String,
        branchId: String,
        tableId: String,
        billId: String,
        coversCount: Int
    ): Result<List<CoverSplit>> {
        val remoteResult = remoteDataSource.splitBillEqual(tenantId, branchId, billId, coversCount)
        return remoteResult.onSuccess { splits ->
            val cached = localDataSource.getBillById(tenantId, branchId, billId)
            if (cached != null) {
                val updated = cached.copy(splits = splits, isSplit = true, splitType = "EQUAL")
                localDataSource.saveBill(updated)
            }
        }
    }

    override suspend fun splitBillCustom(
        tenantId: String,
        branchId: String,
        tableId: String,
        billId: String,
        customAmountsCents: List<Long>
    ): Result<List<CoverSplit>> {
        val remoteResult = remoteDataSource.splitBillCustom(tenantId, branchId, billId, customAmountsCents)
        return remoteResult.onSuccess { splits ->
            val cached = localDataSource.getBillById(tenantId, branchId, billId)
            if (cached != null) {
                val updated = cached.copy(splits = splits, isSplit = true, splitType = "CUSTOM_AMOUNT")
                localDataSource.saveBill(updated)
            }
        }
    }

    override suspend fun splitBillByItem(
        tenantId: String,
        branchId: String,
        tableId: String,
        billId: String,
        assignments: Map<String, List<String>>
    ): Result<List<CoverSplit>> {
        val remoteResult = remoteDataSource.splitBillByItem(tenantId, branchId, billId, assignments)
        return remoteResult.onSuccess { splits ->
            val cached = localDataSource.getBillById(tenantId, branchId, billId)
            if (cached != null) {
                val updated = cached.copy(splits = splits, isSplit = true, splitType = "BY_ITEM")
                localDataSource.saveBill(updated)
            }
        }
    }

    override suspend fun splitBillBySeat(
        tenantId: String,
        branchId: String,
        tableId: String,
        billId: String,
        seatAssignments: Map<String, Int>
    ): Result<List<CoverSplit>> {
        val remoteResult = remoteDataSource.splitBillBySeat(tenantId, branchId, billId, seatAssignments)
        return remoteResult.onSuccess { splits ->
            val cached = localDataSource.getBillById(tenantId, branchId, billId)
            if (cached != null) {
                val updated = cached.copy(splits = splits, isSplit = true, splitType = "BY_SEAT")
                localDataSource.saveBill(updated)
            }
        }
    }

    override suspend fun clearSplit(
        tenantId: String,
        branchId: String,
        tableId: String,
        billId: String
    ): Result<Unit> {
        val remoteResult = remoteDataSource.clearSplit(tenantId, branchId, billId)
        return remoteResult.onSuccess {
            val cached = localDataSource.getBillById(tenantId, branchId, billId)
            if (cached != null) {
                val updated = cached.copy(splits = emptyList(), isSplit = false, splitType = null)
                localDataSource.saveBill(updated)
            }
        }
    }

    override suspend fun settlePayment(
        tableId: String,
        tableNumber: String,
        request: PaymentSubmissionRequest
    ): Result<PaymentSettlementResult> {
        // Record pending payment in Room for offline idempotency tracking
        val pendingEntity = WaiterPaymentEntity(
            tenantId = request.tenantId,
            branchId = request.branchId,
            idempotencyKey = request.idempotencyKey,
            billId = request.billId,
            tableId = tableId,
            tableNumber = tableNumber,
            coverId = request.coverId,
            paymentMethod = request.paymentMethod,
            amountCents = request.amountCents,
            cashTenderedCents = request.cashTenderedCents,
            changeDueCents = null,
            transactionRef = "",
            status = "PENDING",
            errorMessage = null,
            createdAt = System.currentTimeMillis()
        )
        localDataSource.savePayment(pendingEntity)

        val remoteResult = remoteDataSource.settlePayment(request)
        return remoteResult.fold(
            onSuccess = { res ->
                val successEntity = pendingEntity.copy(
                    status = "SUCCESS",
                    transactionRef = res.transactionRef,
                    changeDueCents = res.changeDueCents
                )
                localDataSource.savePayment(successEntity)

                // Update cached bill with new remaining balance & payment status
                val cached = localDataSource.getBillById(request.tenantId, request.branchId, request.billId)
                if (cached != null) {
                    val updatedSplits = cached.splits.map { cov ->
                        if (cov.coverId == request.coverId) {
                            cov.copy(
                                isPaid = true,
                                paidAmountCents = request.amountCents,
                                paymentMethod = request.paymentMethod,
                                paymentRef = res.transactionRef
                            )
                        } else cov
                    }
                    val updatedBill = cached.copy(
                        paidAmountCents = cached.totalCents - res.remainingBalanceCents,
                        remainingAmountCents = res.remainingBalanceCents,
                        paymentStatus = res.paymentStatus,
                        splits = updatedSplits,
                        alreadySettled = res.isFullySettled
                    )
                    localDataSource.saveBill(updatedBill)
                }

                Result.success(res)
            },
            onFailure = { err ->
                val failedEntity = pendingEntity.copy(
                    status = "FAILED",
                    errorMessage = err.message
                )
                localDataSource.savePayment(failedEntity)
                Result.failure(err)
            }
        )
    }

    override suspend fun clearBillCache(tenantId: String, branchId: String, tableId: String) {
        localDataSource.clearBillForTable(tenantId, branchId, tableId)
    }
}
