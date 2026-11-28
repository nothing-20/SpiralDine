package com.spiraldine.waiter.data.datasource

import com.spiraldine.waiter.data.api.AuthenticatedApiClient
import com.spiraldine.waiter.data.model.ConfirmedOrderResult
import com.spiraldine.waiter.data.model.OrderSubmissionRequest
import org.json.JSONObject

open class WaiterOrderRemoteDataSource(
    private val apiClient: AuthenticatedApiClient = AuthenticatedApiClient()
) {
    open suspend fun submitOrder(request: OrderSubmissionRequest): Result<ConfirmedOrderResult> {
        val jsonPayload = request.toJsonString()
        val apiResult = apiClient.post("/api/orders/create", jsonPayload)

        return apiResult.fold(
            onSuccess = { responseJson ->
                try {
                    val root = JSONObject(responseJson)
                    val success = root.optBoolean("success", true)
                    if (!success) {
                        val errMsg = root.optString("error", "Order submission failed on server.")
                        return Result.failure(IllegalStateException(errMsg))
                    }

                    val orderId = root.optString("orderId", "")
                    val primaryOrderId = root.optString("primaryOrderId", orderId)
                    val sessionId = root.optString("sessionId", request.sessionId)
                    val kotTicketId = root.optString("kotTicketId", "")
                    val isDuplicate = root.optBoolean("isDuplicate", false)

                    val orderObj = root.optJSONObject("order")
                    val total = orderObj?.optLong("total")
                        ?: orderObj?.optLong("totalAmount")
                        ?: 0L

                    val status = orderObj?.optString("status", "NEW") ?: "NEW"
                    val createdAt = orderObj?.optString("createdAt", "") ?: ""
                    val itemsArr = orderObj?.optJSONArray("items")
                    val itemCount = itemsArr?.length() ?: request.items.size

                    Result.success(
                        ConfirmedOrderResult(
                            orderId = orderId,
                            primaryOrderId = primaryOrderId,
                            sessionId = sessionId,
                            kotTicketId = kotTicketId,
                            tableNumber = request.tableNumber,
                            totalCents = total,
                            status = status,
                            isDuplicate = isDuplicate,
                            itemCount = itemCount,
                            createdAt = createdAt
                        )
                    )
                } catch (e: Exception) {
                    Result.failure(IllegalStateException("Failed to parse order submission response: ${e.message}", e))
                }
            },
            onFailure = { error ->
                Result.failure(error)
            }
        )
    }
}
