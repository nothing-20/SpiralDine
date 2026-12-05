package com.spiraldine.waiter.data.datasource

import com.spiraldine.waiter.data.api.ApiException
import com.spiraldine.waiter.data.api.AuthenticatedApiClient
import com.spiraldine.waiter.data.model.BillItem
import com.spiraldine.waiter.data.model.CoverSplit
import com.spiraldine.waiter.data.model.PaymentSettlementResult
import com.spiraldine.waiter.data.model.PaymentSubmissionRequest
import com.spiraldine.waiter.data.model.WaiterBill
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToLong

/**
 * Trusted REST API implementation of Waiter billing operations:
 * - POST /api/waiter/billing/generate
 * - POST /api/waiter/billing/split
 * - POST /api/waiter/billing/settle
 * Never falls back to direct Firestore bill or transaction writes.
 */
open class WaiterBillingRemoteDataSource(
    private val apiClient: AuthenticatedApiClient = AuthenticatedApiClient()
) {
    open suspend fun generateBill(
        tenantId: String,
        branchId: String,
        tableId: String,
        tableNumber: String,
        sessionId: String,
        orderId: String? = null
    ): Result<WaiterBill> {
        val cleanTenant = tenantId.trim()
        val cleanBranch = branchId.trim().ifEmpty { "main" }
        if (cleanTenant.isEmpty()) {
            return Result.failure(IllegalArgumentException("tenantId must not be blank"))
        }

        val payload = JSONObject().apply {
            put("tenantId", cleanTenant)
            put("branchId", cleanBranch)
            put("tableId", tableId.trim())
            put("tableNumber", tableNumber.trim())
            put("sessionId", sessionId.trim())
            if (!orderId.isNullOrBlank()) put("orderId", orderId.trim())
        }

        val apiResult = apiClient.post("/api/waiter/billing/generate", payload.toString())
        if (apiResult.isFailure) {
            return Result.failure(mapApiFailure(apiResult.exceptionOrNull(), "Failed to generate bill."))
        }

        return try {
            val root = JSONObject(apiResult.getOrThrow())
            if (!root.optBoolean("success", false)) {
                return Result.failure(IllegalStateException(root.optString("error", "Bill generation failed.")))
            }
            val billObj = root.optJSONObject("bill")
                ?: return Result.failure(IllegalStateException("Malformed server response: missing 'bill' object."))
            val currencySymbol = root.optString("currencySymbol", "₹").ifBlank { "₹" }
            val alreadySettled = root.optBoolean("alreadySettled", false)
            Result.success(parseBillJson(billObj, currencySymbol, alreadySettled))
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Unable to parse bill response: ${e.message}", e))
        }
    }

    open suspend fun splitBillEqual(
        tenantId: String,
        branchId: String,
        billId: String,
        coversCount: Int
    ): Result<List<CoverSplit>> {
        if (coversCount < 2) {
            return Result.failure(IllegalArgumentException("Need at least 2 covers."))
        }
        val payload = JSONObject().apply {
            put("tenantId", tenantId.trim())
            put("branchId", branchId.trim().ifEmpty { "main" })
            put("billId", billId.trim())
            put("splitType", "EQUAL")
            put("coversCount", coversCount)
        }
        return executeSplitRequest(payload)
    }

    open suspend fun splitBillCustom(
        tenantId: String,
        branchId: String,
        billId: String,
        customAmountsCents: List<Long>
    ): Result<List<CoverSplit>> {
        if (customAmountsCents.size < 2) {
            return Result.failure(IllegalArgumentException("At least 2 custom cover amounts are required."))
        }
        val payload = JSONObject().apply {
            put("tenantId", tenantId.trim())
            put("branchId", branchId.trim().ifEmpty { "main" })
            put("billId", billId.trim())
            put("splitType", "CUSTOM_AMOUNT")
            put("customAmountsCents", JSONArray().apply { customAmountsCents.forEach { put(it) } })
        }
        return executeSplitRequest(payload)
    }

    open suspend fun splitBillByItem(
        tenantId: String,
        branchId: String,
        billId: String,
        assignments: Map<String, List<String>>
    ): Result<List<CoverSplit>> {
        val assignmentsObj = JSONObject()
        assignments.forEach { (coverId, itemIds) ->
            assignmentsObj.put(coverId, JSONArray().apply { itemIds.forEach { put(it) } })
        }
        val payload = JSONObject().apply {
            put("tenantId", tenantId.trim())
            put("branchId", branchId.trim().ifEmpty { "main" })
            put("billId", billId.trim())
            put("splitType", "BY_ITEM")
            put("itemAssignments", assignmentsObj)
        }
        return executeSplitRequest(payload)
    }

    open suspend fun splitBillBySeat(
        tenantId: String,
        branchId: String,
        billId: String,
        seatAssignments: Map<String, Int>
    ): Result<List<CoverSplit>> {
        val seatObj = JSONObject()
        seatAssignments.forEach { (orderItemId, seatNum) ->
            seatObj.put(orderItemId, seatNum)
        }
        val payload = JSONObject().apply {
            put("tenantId", tenantId.trim())
            put("branchId", branchId.trim().ifEmpty { "main" })
            put("billId", billId.trim())
            put("splitType", "BY_SEAT")
            put("seatAssignments", seatObj)
        }
        return executeSplitRequest(payload)
    }

    open suspend fun clearSplit(
        tenantId: String,
        branchId: String,
        billId: String
    ): Result<Unit> {
        val payload = JSONObject().apply {
            put("tenantId", tenantId.trim())
            put("branchId", branchId.trim().ifEmpty { "main" })
            put("billId", billId.trim())
            put("splitType", "CLEAR")
        }
        return executeSplitRequest(payload).map { Unit }
    }

    open suspend fun settlePayment(request: PaymentSubmissionRequest): Result<PaymentSettlementResult> {
        val apiResult = apiClient.post("/api/waiter/billing/settle", request.toJsonString())
        if (apiResult.isFailure) {
            return Result.failure(mapApiFailure(apiResult.exceptionOrNull(), "Payment settlement failed."))
        }

        return try {
            val root = JSONObject(apiResult.getOrThrow())
            if (!root.optBoolean("success", false)) {
                return Result.failure(IllegalStateException(root.optString("error", "Payment settlement failed.")))
            }
            Result.success(
                PaymentSettlementResult(
                    success = true,
                    transactionId = root.optString("transactionId", ""),
                    billId = root.optString("billId", request.billId),
                    paymentMethod = root.optString("paymentMethod", request.paymentMethod),
                    amountPaidCents = root.optLong("amountPaidCents", request.amountCents),
                    remainingBalanceCents = root.optLong("remainingBalanceCents", 0L),
                    changeDueCents = root.optLong("changeDueCents", 0L),
                    isFullySettled = root.optBoolean("isFullySettled", false),
                    paymentStatus = root.optString("paymentStatus", "paid"),
                    transactionRef = root.optString("transactionRef", ""),
                    receiptNumber = root.optString("receiptNumber", ""),
                    paidAt = root.optString("paidAt", ""),
                    isDuplicate = root.optBoolean("isDuplicate", false)
                )
            )
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Unable to parse settlement response: ${e.message}", e))
        }
    }

    private suspend fun executeSplitRequest(payload: JSONObject): Result<List<CoverSplit>> {
        val apiResult = apiClient.post("/api/waiter/billing/split", payload.toString())
        if (apiResult.isFailure) {
            return Result.failure(mapApiFailure(apiResult.exceptionOrNull(), "Failed to split bill."))
        }

        return try {
            val root = JSONObject(apiResult.getOrThrow())
            if (!root.optBoolean("success", false)) {
                return Result.failure(IllegalStateException(root.optString("error", "Bill split failed.")))
            }
            val coversArr = root.optJSONArray("covers") ?: JSONArray()
            val parsed = mutableListOf<CoverSplit>()
            for (i in 0 until coversArr.length()) {
                val covObj = coversArr.optJSONObject(i) ?: continue
                parsed.add(CoverSplit.fromJson(covObj))
            }
            Result.success(parsed)
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Unable to parse split bill response: ${e.message}", e))
        }
    }

    private fun parseBillJson(
        obj: JSONObject,
        currencySymbol: String,
        alreadySettledHint: Boolean
    ): WaiterBill {
        val itemsArr = obj.optJSONArray("items") ?: JSONArray()
        val parsedItems = mutableListOf<BillItem>()
        for (i in 0 until itemsArr.length()) {
            val itm = itemsArr.optJSONObject(i) ?: continue
            parsedItems.add(BillItem.fromJson(itm))
        }

        val splitsArr = obj.optJSONArray("splits") ?: JSONArray()
        val parsedSplits = mutableListOf<CoverSplit>()
        for (i in 0 until splitsArr.length()) {
            val cov = splitsArr.optJSONObject(i) ?: continue
            parsedSplits.add(CoverSplit.fromJson(cov))
        }

        val billId = obj.optString("billId").ifBlank { obj.optString("id") }
        val subtotalCents = readNumericLong(obj, "subtotalCents", "subtotal")
        val taxCents = readNumericLong(obj, "taxCents", "tax")
        val scCents = readNumericLong(obj, "serviceChargeCents", "serviceCharge")
        val discountCents = readNumericLong(obj, "discountCents", "discount")
        val tipCents = readNumericLong(obj, "tipCents", "tip")
        val totalCents = readNumericLong(obj, "totalCents", "total")
        val paymentStatus = obj.optString("paymentStatus", "unpaid").lowercase()
        val paidAmountCents = if (obj.has("paidAmountCents") && !obj.isNull("paidAmountCents")) {
            obj.optLong("paidAmountCents", 0L)
        } else if (paymentStatus == "paid") {
            totalCents
        } else {
            0L
        }
        val remainingAmountCents = if (obj.has("remainingAmountCents") && !obj.isNull("remainingAmountCents")) {
            obj.optLong("remainingAmountCents", 0L)
        } else {
            (totalCents - paidAmountCents).coerceAtLeast(0L)
        }

        return WaiterBill(
            id = billId,
            billId = billId,
            orderId = obj.optString("orderId", ""),
            tenantId = obj.optString("tenantId", ""),
            branchId = obj.optString("branchId", "main").ifBlank { "main" },
            tableId = obj.optString("tableId", ""),
            tableNumber = WaiterServiceRemoteDataSource.normalizeTableNumber(obj.optString("tableNumber", "")),
            sessionId = obj.optString("sessionId", ""),
            invoiceNumber = obj.optString("invoiceNumber", ""),
            subtotalCents = subtotalCents,
            taxCents = taxCents,
            serviceChargeCents = scCents,
            discountCents = discountCents,
            tipCents = tipCents,
            totalCents = totalCents,
            paidAmountCents = paidAmountCents,
            remainingAmountCents = remainingAmountCents,
            paymentStatus = paymentStatus,
            currency = obj.optString("currency", "INR").ifBlank { "INR" },
            currencySymbol = currencySymbol,
            items = parsedItems,
            splits = parsedSplits,
            isSplit = obj.optBoolean("isSplit", parsedSplits.isNotEmpty()),
            splitType = obj.optString("splitType").takeIf { it.isNotBlank() },
            alreadySettled = alreadySettledHint || paymentStatus == "paid"
        )
    }

    private fun readNumericLong(obj: JSONObject, primaryKey: String, secondaryKey: String): Long {
        if (obj.has(primaryKey) && !obj.isNull(primaryKey)) {
            return obj.optDouble(primaryKey, 0.0).roundToLong()
        }
        if (obj.has(secondaryKey) && !obj.isNull(secondaryKey)) {
            return obj.optDouble(secondaryKey, 0.0).roundToLong()
        }
        return 0L
    }

    private fun mapApiFailure(err: Throwable?, defaultMessage: String): Throwable {
        if (err is ApiException) {
            val serverError = try {
                err.responseBody?.takeIf { it.isNotBlank() }?.let { JSONObject(it).optString("error") }
            } catch (_: Exception) {
                null
            }?.takeIf { it.isNotBlank() }

            val mapped = when (err.statusCode) {
                401 -> serverError ?: "Session expired. Please sign in again."
                403 -> serverError ?: "Permission denied for this billing action."
                404 -> serverError ?: "Billing endpoint or record was not found."
                409 -> serverError ?: "Conflict detected while updating billing record. Please refresh."
                else -> serverError ?: "Billing server error (HTTP ${err.statusCode})."
            }
            return if (err.statusCode == 401 || err.statusCode == 403) {
                SecurityException(mapped)
            } else {
                IllegalStateException(mapped)
            }
        }
        return err ?: IllegalStateException(defaultMessage)
    }
}
