package com.spiraldine.waiter.data.datasource

import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.SetOptions
import com.spiraldine.waiter.data.api.AuthenticatedApiClient
import com.spiraldine.waiter.data.config.FirebaseConfig
import com.spiraldine.waiter.data.model.ConfirmedOrderResult
import com.spiraldine.waiter.data.model.OrderSubmissionRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

open class WaiterOrderRemoteDataSource(
    private val apiClient: AuthenticatedApiClient = AuthenticatedApiClient()
) {
    companion object {
        private const val TAG = "WaiterOrderRemoteDS"
    }

    open suspend fun submitOrder(request: OrderSubmissionRequest): Result<ConfirmedOrderResult> {
        val jsonPayload = request.toJsonString()
        val apiResult = apiClient.post("/api/orders/create", jsonPayload)

        if (apiResult.isSuccess) {
            val responseJson = apiResult.getOrThrow()
            try {
                val root = JSONObject(responseJson)
                val success = root.optBoolean("success", true)
                val orderId = root.optString("orderId", "")

                if (success && orderId.isNotBlank()) {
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

                    return Result.success(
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
                } else {
                    val errMsg = root.optString("error", "Order creation failed on server.")
                    return Result.failure(IllegalStateException(errMsg))
                }
            } catch (e: Exception) {
                return Result.failure(IllegalStateException("Malformed server response while creating order.", e))
            }
        }

        val err = apiResult.exceptionOrNull()
        if (err is com.spiraldine.waiter.data.api.ApiException) {
            val parsedError = try {
                err.responseBody?.takeIf { it.isNotBlank() }?.let { JSONObject(it).optString("error") }
            } catch (_: Exception) {
                null
            }?.takeIf { it.isNotBlank() }
            val fallbackMsg = when (err.statusCode) {
                401 -> "Staff session expired. Please sign in again."
                403 -> "Permission denied for this restaurant or branch."
                404 -> "Order endpoint or menu item not found."
                409 -> "Order conflict or duplicate submission detected."
                else -> "Order server error (HTTP ${err.statusCode})."
            }
            val msg = parsedError ?: fallbackMsg
            return Result.failure(
                if (err.statusCode == 401 || err.statusCode == 403) SecurityException(msg) else IllegalStateException(msg)
            )
        }
        return Result.failure(err ?: IllegalStateException("Order submission failed."))
    }

    private suspend fun submitOrderInFirestore(
        request: OrderSubmissionRequest
    ): Result<ConfirmedOrderResult> = withContext(Dispatchers.IO) {
        try {
            val cleanTenant = request.tenantId.trim().ifEmpty { "spiral-restaurant-ilpc" }
            val cleanBranch = request.branchId.trim().ifEmpty { "main" }
            val firestore = FirebaseConfig.firestore
            val currentUser = FirebaseConfig.auth.currentUser
            val staffUid = currentUser?.uid ?: "waiter-staff"
            val staffName = currentUser?.displayName ?: "Krishna Sai"
            val staffRole = "waiter"

            val nowIso = Instant.now().toString()
            val nowMillis = System.currentTimeMillis()

            // 1. Idempotency / Order ID determination
            val cleanKey = request.idempotencyKey.trim()
            val targetOrderId = if (cleanKey.isNotBlank()) {
                cleanKey.replace("IDEMP-", "ORD-").replace("IDEMP", "ORD")
            } else {
                "ORD-${LocalDate.now().toString().replace("-", "")}-${UUID.randomUUID().toString().take(6).uppercase()}"
            }

            val primaryOrderId = request.primaryOrderId?.ifBlank { null } ?: targetOrderId
            val sessionId = request.sessionId.ifBlank { "SES-$nowMillis" }

            // Check if order already exists in Firestore (Idempotent replay)
            val ordersCol = firestore.collection("restaurants").document(cleanTenant).collection("orders")
            val existingDocSnap = Tasks.await(ordersCol.document(targetOrderId).get())
            if (existingDocSnap.exists()) {
                val d = existingDocSnap.data ?: emptyMap<String, Any?>()
                val total = when (val t = d["total"] ?: d["totalAmount"]) {
                    is Number -> (t.toDouble() * 100).toLong()
                    else -> 0L
                }
                return@withContext Result.success(
                    ConfirmedOrderResult(
                        orderId = targetOrderId,
                        primaryOrderId = (d["primaryOrderId"] as? String) ?: targetOrderId,
                        sessionId = (d["sessionId"] as? String) ?: sessionId,
                        kotTicketId = (d["latestKotId"] as? String) ?: "KOT-$targetOrderId-R${request.orderSequence}",
                        tableNumber = request.tableNumber,
                        totalCents = total,
                        status = (d["status"] as? String) ?: "NEW",
                        isDuplicate = true,
                        itemCount = request.items.sumOf { it.count },
                        createdAt = (d["createdAt"] as? String) ?: nowIso
                    )
                )
            }

            // 2. Build verified items and financials
            val menuItemsCol = firestore.collection("restaurants").document(cleanTenant).collection("menu").document("default").collection("items")
            val verifiedItems = mutableListOf<Map<String, Any?>>()
            var subtotalRupees = 0.0

            for ((idx, reqItem) in request.items.withIndex()) {
                val orderItemId = reqItem.orderItemId.ifBlank { "${targetOrderId}_item_${idx + 1}" }
                var itemName = reqItem.name ?: "Item ${reqItem.itemId.takeLast(4)}"
                var pricePerUnit = if (reqItem.priceCents != null) reqItem.priceCents / 100.0 else 0.0
                var isVeg = false
                var station = reqItem.station?.ifBlank { null } ?: "MAIN_KITCHEN"

                // If price wasn't passed directly in request, fetch from menu doc
                if (pricePerUnit <= 0.0) {
                    try {
                        val itemSnap = Tasks.await(menuItemsCol.document(reqItem.itemId).get())
                        if (itemSnap.exists()) {
                            val itemData = itemSnap.data ?: emptyMap<String, Any?>()
                            itemName = (itemData["name"] as? String) ?: itemName
                            val rawPrice = itemData["price"] ?: itemData["effectivePrice"] ?: itemData["priceCents"]
                            pricePerUnit = when (rawPrice) {
                                is Number -> rawPrice.toDouble()
                                is String -> rawPrice.toDoubleOrNull() ?: 0.0
                                else -> 0.0
                            }
                            if (pricePerUnit > 1000 && itemData.containsKey("priceCents")) {
                                pricePerUnit /= 100.0
                            }
                            isVeg = itemData["isVeg"] == true
                            val itemStation = itemData["station"] as? String
                            if (!itemStation.isNullOrBlank()) {
                                station = itemStation
                            }
                        }
                    } catch (_: Exception) {}
                }

                val lineTotal = pricePerUnit * reqItem.count
                subtotalRupees += lineTotal

                verifiedItems.add(
                    mapOf(
                        "orderItemId" to orderItemId,
                        "itemId" to reqItem.itemId,
                        "name" to itemName,
                        "count" to reqItem.count,
                        "notes" to reqItem.notes,
                        "pricePerUnit" to pricePerUnit,
                        "image" to "",
                        "isVeg" to isVeg,
                        "category" to "",
                        "station" to station,
                        "status" to "NOT_STARTED",
                        "prepStatus" to "NOT_STARTED",
                        "specialInstructions" to request.specialInstructions,
                        "variantId" to (reqItem.variantId ?: ""),
                        "addonIds" to reqItem.addonIds,
                        "seatNumber" to reqItem.seatNumber
                    )
                )
            }

            // Financials: 5% Tax, 5% Service Charge
            val taxRupees = Math.round(subtotalRupees * 0.05 * 100.0) / 100.0
            val serviceChargeRupees = Math.round(subtotalRupees * 0.05 * 100.0) / 100.0
            val totalRupees = subtotalRupees + taxRupees + serviceChargeRupees

            // 3. Build KOT Ticket
            val kotTicketId = "KOT-$targetOrderId-R${request.orderSequence}"
            val kotDocRef = firestore.collection("restaurants").document(cleanTenant).collection("kitchenTickets").document(kotTicketId)
            val kotData = mapOf(
                "id" to kotTicketId,
                "ticketId" to kotTicketId,
                "ticketNumber" to kotTicketId,
                "numericTicketNumber" to (nowMillis % 10000).toInt(),
                "tenantId" to cleanTenant,
                "branchId" to cleanBranch,
                "orderId" to targetOrderId,
                "tableId" to request.tableId,
                "tableNumber" to request.tableNumber,
                "tableName" to request.tableName,
                "sessionId" to sessionId,
                "round" to request.orderSequence,
                "isSupplementary" to request.isAdditionalOrder,
                "items" to verifiedItems,
                "station" to "MAIN_KITCHEN",
                "status" to "NEW",
                "source" to "waiter",
                "waiterId" to staffUid,
                "waiterName" to staffName,
                "specialInstructions" to request.specialInstructions,
                "createdAt" to nowIso,
                "updatedAt" to nowIso
            )
            Tasks.await(kotDocRef.set(kotData))

            // 4. Build & Write Order Document
            val orderDocRef = ordersCol.document(targetOrderId)
            val orderData = mapOf(
                "id" to targetOrderId,
                "orderId" to targetOrderId,
                "primaryOrderId" to primaryOrderId,
                "sessionId" to sessionId,
                "orderSequence" to request.orderSequence,
                "isAdditionalOrder" to request.isAdditionalOrder,
                "customerId" to "WALKIN-${cleanTenant.take(6)}-$staffUid",
                "customerName" to "Walk-in Guest",
                "phone" to "",
                "tenantId" to cleanTenant,
                "restaurantId" to cleanTenant,
                "branchId" to cleanBranch,
                "tableId" to request.tableId,
                "tableNumber" to request.tableNumber,
                "tableName" to request.tableName,
                "orderType" to request.orderType,
                "orderSource" to "waiter",
                "createdByStaffId" to staffUid,
                "createdByStaffRole" to staffRole,
                "createdByStaffName" to staffName,
                "waiterId" to staffUid,
                "waiterName" to staffName,
                "items" to verifiedItems,
                "subtotal" to subtotalRupees,
                "tax" to taxRupees,
                "taxPercent" to 5,
                "serviceCharge" to serviceChargeRupees,
                "serviceChargePercent" to 5,
                "discount" to 0,
                "total" to totalRupees,
                "totalAmount" to totalRupees,
                "status" to "NEW",
                "paymentStatus" to "pending",
                "orderVersion" to 1,
                "specialInstructions" to request.specialInstructions,
                "latestKotId" to kotTicketId,
                "kotIds" to listOf(kotTicketId),
                "createdAt" to nowIso,
                "updatedAt" to nowIso
            )
            Tasks.await(orderDocRef.set(orderData))

            // 5. Update Table Document Status to Occupied & link order
            val tableDocRef = firestore.collection("restaurants").document(cleanTenant).collection("tables").document(request.tableId)
            val tableUpdate = mapOf(
                "status" to "Occupied",
                "activeOrderId" to targetOrderId,
                "currentOrderId" to targetOrderId,
                "subStatus" to "ORDERED",
                "diningStatus" to "ordered",
                "sessionId" to sessionId,
                "currentOrderTotal" to totalRupees,
                "updatedAt" to nowIso
            )
            Tasks.await(tableDocRef.set(tableUpdate, SetOptions.merge()))

            // 6. Update Dining Session Document
            val sessionDocRef = firestore.collection("restaurants").document(cleanTenant).collection("diningSessions").document(sessionId)
            val sessionUpdate = mapOf(
                "sessionId" to sessionId,
                "tenantId" to cleanTenant,
                "restaurantId" to cleanTenant,
                "branchId" to cleanBranch,
                "tableId" to request.tableId,
                "tableNumber" to request.tableNumber,
                "tableName" to request.tableName,
                "orderSource" to "waiter",
                "status" to "active",
                "activeOrderIds" to FieldValue.arrayUnion(targetOrderId),
                "primaryOrderId" to primaryOrderId,
                "updatedAt" to nowIso
            )
            Tasks.await(sessionDocRef.set(sessionUpdate, SetOptions.merge()))

            Log.i(TAG, "Successfully created order $targetOrderId and KOT $kotTicketId in Firestore.")

            Result.success(
                ConfirmedOrderResult(
                    orderId = targetOrderId,
                    primaryOrderId = primaryOrderId,
                    sessionId = sessionId,
                    kotTicketId = kotTicketId,
                    tableNumber = request.tableNumber,
                    totalCents = (totalRupees * 100).toLong(),
                    status = "NEW",
                    isDuplicate = false,
                    itemCount = request.items.sumOf { it.count },
                    createdAt = nowIso
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "Firestore order fallback failed", e)
            Result.failure(IllegalStateException("Order submission failed: ${e.message}", e))
        }
    }
}
