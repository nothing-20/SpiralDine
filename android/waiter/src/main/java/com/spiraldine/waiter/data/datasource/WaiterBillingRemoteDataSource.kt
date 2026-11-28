package com.spiraldine.waiter.data.datasource

import com.spiraldine.waiter.data.api.AuthenticatedApiClient
import com.spiraldine.waiter.data.model.BillItem
import com.spiraldine.waiter.data.model.CoverSplit
import com.spiraldine.waiter.data.model.PaymentSettlementResult
import com.spiraldine.waiter.data.model.PaymentSubmissionRequest
import com.spiraldine.waiter.data.model.SplitType
import com.spiraldine.waiter.data.model.WaiterBill
import org.json.JSONArray
import org.json.JSONObject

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
        val payload = JSONObject().apply {
            put("tenantId", tenantId)
            put("branchId", branchId)
            put("tableId", tableId)
            put("tableNumber", tableNumber)
            put("sessionId", sessionId)
            if (orderId != null) put("orderId", orderId)
        }

        val apiResult = apiClient.post("/api/waiter/billing/generate", payload.toString())
        return apiResult.fold(
            onSuccess = { responseText ->
                try {
                    val root = JSONObject(responseText)
                    if (!root.optBoolean("success", true)) {
                        return Result.failure(IllegalStateException(root.optString("error", "Bill generation failed.")))
                    }

                    val billObj = root.optJSONObject("bill")
                        ?: return Result.failure(IllegalStateException("Missing bill object in response."))

                    val currencySymbol = root.optString("currencySymbol", "₹")
                    val alreadySettled = root.optBoolean("alreadySettled", false)

                    val bill = parseBill(billObj, currencySymbol, alreadySettled)
                    Result.success(bill)
                } catch (e: Exception) {
                    Result.failure(IllegalStateException("Failed to parse bill response: ${e.message}", e))
                }
            },
            onFailure = { Result.failure(it) }
        )
    }

    open suspend fun splitBillEqual(
        tenantId: String,
        branchId: String,
        billId: String,
        coversCount: Int
    ): Result<List<CoverSplit>> {
        val payload = JSONObject().apply {
            put("tenantId", tenantId)
            put("branchId", branchId)
            put("billId", billId)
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
        val payload = JSONObject().apply {
            put("tenantId", tenantId)
            put("branchId", branchId)
            put("billId", billId)
            put("splitType", "CUSTOM_AMOUNT")
            val amountsArr = JSONArray()
            customAmountsCents.forEach { amountsArr.put(it) }
            put("customAmountsCents", amountsArr)
        }

        return executeSplitRequest(payload)
    }

    open suspend fun splitBillByItem(
        tenantId: String,
        branchId: String,
        billId: String,
        assignments: Map<String, List<String>>
    ): Result<List<CoverSplit>> {
        val payload = JSONObject().apply {
            put("tenantId", tenantId)
            put("branchId", branchId)
            put("billId", billId)
            put("splitType", "BY_ITEM")
            val assignObj = JSONObject()
            for ((coverId, itemIds) in assignments) {
                val arr = JSONArray()
                itemIds.forEach { arr.put(it) }
                assignObj.put(coverId, arr)
            }
            put("itemAssignments", assignObj)
        }

        return executeSplitRequest(payload)
    }

    private suspend fun executeSplitRequest(payload: JSONObject): Result<List<CoverSplit>> {
        val apiResult = apiClient.post("/api/waiter/billing/split", payload.toString())
        return apiResult.fold(
            onSuccess = { responseText ->
                try {
                    val root = JSONObject(responseText)
                    if (!root.optBoolean("success", true)) {
                        return Result.failure(IllegalStateException(root.optString("error", "Split bill failed.")))
                    }

                    val coversArr = root.optJSONArray("covers") ?: JSONArray()
                    val resultList = mutableListOf<CoverSplit>()
                    for (i in 0 until coversArr.length()) {
                        val obj = coversArr.optJSONObject(i)
                        if (obj != null) {
                            resultList.add(CoverSplit.fromJson(obj))
                        }
                    }
                    Result.success(resultList)
                } catch (e: Exception) {
                    Result.failure(IllegalStateException("Failed to parse split response: ${e.message}", e))
                }
            },
            onFailure = { Result.failure(it) }
        )
    }

    open suspend fun settlePayment(request: PaymentSubmissionRequest): Result<PaymentSettlementResult> {
        val apiResult = apiClient.post("/api/waiter/billing/settle", request.toJsonString())
        return apiResult.fold(
            onSuccess = { responseText ->
                try {
                    val root = JSONObject(responseText)
                    if (!root.optBoolean("success", true)) {
                        return Result.failure(IllegalStateException(root.optString("error", "Payment settlement failed.")))
                    }

                    val result = PaymentSettlementResult(
                        success = root.optBoolean("success", true),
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
                    Result.success(result)
                } catch (e: Exception) {
                    Result.failure(IllegalStateException("Failed to parse settlement response: ${e.message}", e))
                }
            },
            onFailure = { Result.failure(it) }
        )
    }

    private fun parseBill(obj: JSONObject, defaultCurrencySymbol: String, defaultAlreadySettled: Boolean): WaiterBill {
        val itemsArr = obj.optJSONArray("items") ?: JSONArray()
        val itemsList = mutableListOf<BillItem>()
        for (i in 0 until itemsArr.length()) {
            val itmObj = itemsArr.optJSONObject(i)
            if (itmObj != null) {
                itemsList.add(
                    BillItem(
                        orderItemId = itmObj.optString("orderItemId", ""),
                        itemId = itmObj.optString("itemId", ""),
                        name = itmObj.optString("name", "Item"),
                        count = itmObj.optInt("count", 1),
                        unitPriceCents = itmObj.optLong("unitPriceCents", 0L),
                        totalPriceCents = itmObj.optLong("totalPriceCents", 0L),
                        variantName = itmObj.optString("variantName").takeIf { it.isNotBlank() },
                        notes = itmObj.optString("notes").takeIf { it.isNotBlank() }
                    )
                )
            }
        }

        val splitsArr = obj.optJSONArray("splits") ?: JSONArray()
        val splitsList = mutableListOf<CoverSplit>()
        for (i in 0 until splitsArr.length()) {
            val covObj = splitsArr.optJSONObject(i)
            if (covObj != null) {
                splitsList.add(CoverSplit.fromJson(covObj))
            }
        }

        val billId = obj.optString("billId", obj.optString("id", ""))
        val paymentStatus = obj.optString("paymentStatus", "unpaid")
        val totalCents = obj.optLong("total", 0L)
        val paidAmountCents = obj.optLong("paidAmountCents", 0L)
        val remainingAmountCents = obj.optLong("remainingAmountCents", (totalCents - paidAmountCents).coerceAtLeast(0L))

        return WaiterBill(
            id = billId,
            billId = billId,
            orderId = obj.optString("orderId", ""),
            tenantId = obj.optString("tenantId", ""),
            branchId = obj.optString("branchId", "main"),
            tableId = obj.optString("tableId", ""),
            tableNumber = obj.optString("tableNumber", ""),
            sessionId = obj.optString("sessionId", ""),
            invoiceNumber = obj.optString("invoiceNumber", ""),
            subtotalCents = obj.optLong("subtotal", 0L),
            taxCents = obj.optLong("tax", 0L),
            serviceChargeCents = obj.optLong("serviceCharge", 0L),
            discountCents = obj.optLong("discount", 0L),
            tipCents = obj.optLong("tip", 0L),
            totalCents = totalCents,
            paidAmountCents = paidAmountCents,
            remainingAmountCents = remainingAmountCents,
            paymentStatus = paymentStatus,
            currency = obj.optString("currency", "INR"),
            currencySymbol = defaultCurrencySymbol,
            items = itemsList,
            splits = splitsList,
            isSplit = obj.optBoolean("isSplit", splitsList.isNotEmpty()),
            splitType = obj.optString("splitType").takeIf { it.isNotBlank() },
            alreadySettled = defaultAlreadySettled || paymentStatus.equals("paid", ignoreCase = true)
        )
    }
}
