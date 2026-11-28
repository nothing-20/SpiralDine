package com.spiraldine.waiter.data.datasource

import com.spiraldine.waiter.data.api.AuthenticatedApiClient
import com.spiraldine.waiter.data.model.AlertCategory
import com.spiraldine.waiter.data.model.AlertStatus
import com.spiraldine.waiter.data.model.AlertType
import com.spiraldine.waiter.data.model.PickupItem
import com.spiraldine.waiter.data.model.WaiterServiceAlert
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

open class WaiterServiceRemoteDataSource(
    private val apiClient: AuthenticatedApiClient = AuthenticatedApiClient()
) {
    private fun parseIsoToMillis(isoStr: String?): Long {
        if (isoStr.isNullOrBlank()) return System.currentTimeMillis()
        return try {
            val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            format.parse(isoStr)?.time ?: System.currentTimeMillis()
        } catch (_: Exception) {
            try {
                val fallbackFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                fallbackFormat.parse(isoStr)?.time ?: System.currentTimeMillis()
            } catch (_: Exception) {
                System.currentTimeMillis()
            }
        }
    }

    open suspend fun fetchServiceAlerts(
        tenantId: String,
        branchId: String
    ): Result<List<WaiterServiceAlert>> {
        val path = "/api/waiter/service/alerts?tenantId=$tenantId&branchId=$branchId"
        val apiResult = apiClient.get(path)

        return apiResult.fold(
            onSuccess = { responseText ->
                try {
                    val root = JSONObject(responseText)
                    if (!root.optBoolean("success", true)) {
                        return Result.failure(IllegalStateException(root.optString("error", "Failed to fetch service alerts.")))
                    }

                    val alertsList = mutableListOf<WaiterServiceAlert>()

                    // 1. Parse Kitchen Pickup Alerts
                    val pickupsArray = root.optJSONArray("pickupAlerts") ?: JSONArray()
                    for (i in 0 until pickupsArray.length()) {
                        val p = pickupsArray.getJSONObject(i)
                        val itemsArray = p.optJSONArray("items") ?: JSONArray()
                        val items = mutableListOf<PickupItem>()
                        for (j in 0 until itemsArray.length()) {
                            val it = itemsArray.getJSONObject(j)
                            items.add(
                                PickupItem(
                                    name = it.optString("name", "Dish"),
                                    quantity = it.optInt("quantity", 1),
                                    station = it.optString("station").takeIf { s -> s.isNotBlank() },
                                    notes = it.optString("notes").takeIf { s -> s.isNotBlank() }
                                )
                            )
                        }

                        val alertId = p.optString("id").ifBlank { p.optString("orderId") }
                        val readyAtMillis = parseIsoToMillis(p.optString("readyAt"))
                        val createdAtMillis = parseIsoToMillis(p.optString("createdAt"))

                        alertsList.add(
                            WaiterServiceAlert(
                                alertId = alertId,
                                tenantId = tenantId,
                                branchId = branchId,
                                category = AlertCategory.PICKUP,
                                alertType = AlertType.KITCHEN_PICKUP,
                                status = AlertStatus.PENDING,
                                tableId = p.optString("tableId"),
                                tableNumber = p.optString("tableNumber", "—"),
                                orderId = p.optString("orderId"),
                                description = "Kitchen Order Ready for Table ${p.optString("tableNumber", "—")}",
                                priority = "high",
                                createdAt = createdAtMillis,
                                readyAt = readyAtMillis,
                                claimedBy = p.optString("assignedWaiterName").takeIf { it.isNotBlank() },
                                claimedById = p.optString("assignedWaiterId").takeIf { it.isNotBlank() },
                                items = items
                            )
                        )
                    }

                    // 2. Parse Tableside Assistance Requests
                    val reqsArray = root.optJSONArray("assistanceRequests") ?: JSONArray()
                    for (i in 0 until reqsArray.length()) {
                        val r = reqsArray.getJSONObject(i)
                        val reqTypeStr = r.optString("requestType", "Call Waiter")
                        val statusStr = r.optString("status", "Pending")
                        val createdAtMillis = parseIsoToMillis(r.optString("createdAt"))
                        val claimedAtMillis = r.optString("claimedAt").takeIf { it.isNotBlank() }?.let { parseIsoToMillis(it) }

                        alertsList.add(
                            WaiterServiceAlert(
                                alertId = r.optString("id"),
                                tenantId = tenantId,
                                branchId = branchId,
                                category = AlertCategory.ASSISTANCE,
                                alertType = AlertType.fromString(reqTypeStr),
                                status = AlertStatus.fromString(statusStr),
                                tableId = r.optString("tableId"),
                                tableNumber = r.optString("tableNumber", "—"),
                                description = r.optString("description", "Assistance request"),
                                priority = r.optString("priority", "normal"),
                                createdAt = createdAtMillis,
                                claimedBy = r.optString("claimedBy").takeIf { it.isNotBlank() },
                                claimedById = r.optString("claimedById").takeIf { it.isNotBlank() },
                                claimedAt = claimedAtMillis
                            )
                        )
                    }

                    Result.success(alertsList)
                } catch (e: Exception) {
                    Result.failure(IllegalStateException("Failed to parse alerts response: ${e.message}", e))
                }
            },
            onFailure = { Result.failure(it) }
        )
    }

    open suspend fun claimAlert(
        tenantId: String,
        branchId: String,
        alertId: String,
        idempotencyKey: String? = null
    ): Result<WaiterServiceAlert> {
        val payload = JSONObject().apply {
            put("tenantId", tenantId)
            put("branchId", branchId)
            put("action", "CLAIM")
            put("alertId", alertId)
            if (idempotencyKey != null) put("idempotencyKey", idempotencyKey)
        }

        val apiResult = apiClient.post("/api/waiter/service/respond", payload.toString())
        return apiResult.fold(
            onSuccess = { responseText ->
                try {
                    val root = JSONObject(responseText)
                    if (!root.optBoolean("success", true)) {
                        return Result.failure(IllegalStateException(root.optString("error", "Failed to claim alert.")))
                    }

                    val claimedBy = root.optString("claimedBy")
                    val claimedById = root.optString("claimedById")
                    val claimedAt = parseIsoToMillis(root.optString("claimedAt"))

                    val alert = WaiterServiceAlert(
                        alertId = root.optString("alertId", alertId),
                        tenantId = tenantId,
                        branchId = branchId,
                        category = AlertCategory.ASSISTANCE,
                        alertType = AlertType.CALL_WAITER,
                        status = AlertStatus.IN_PROGRESS,
                        tableId = root.optString("tableId"),
                        tableNumber = root.optString("tableNumber", "—"),
                        description = "Claimed by $claimedBy",
                        createdAt = claimedAt,
                        claimedBy = claimedBy,
                        claimedById = claimedById,
                        claimedAt = claimedAt
                    )
                    Result.success(alert)
                } catch (e: Exception) {
                    Result.failure(IllegalStateException("Failed to parse claim response: ${e.message}", e))
                }
            },
            onFailure = { Result.failure(it) }
        )
    }

    open suspend fun resolveAlert(
        tenantId: String,
        branchId: String,
        alertId: String,
        idempotencyKey: String? = null
    ): Result<WaiterServiceAlert> {
        val payload = JSONObject().apply {
            put("tenantId", tenantId)
            put("branchId", branchId)
            put("action", "RESOLVE")
            put("alertId", alertId)
            if (idempotencyKey != null) put("idempotencyKey", idempotencyKey)
        }

        val apiResult = apiClient.post("/api/waiter/service/respond", payload.toString())
        return apiResult.fold(
            onSuccess = { responseText ->
                try {
                    val root = JSONObject(responseText)
                    if (!root.optBoolean("success", true)) {
                        return Result.failure(IllegalStateException(root.optString("error", "Failed to resolve alert.")))
                    }

                    val resolvedBy = root.optString("resolvedBy")
                    val resolvedAt = parseIsoToMillis(root.optString("resolvedAt"))

                    val alert = WaiterServiceAlert(
                        alertId = root.optString("alertId", alertId),
                        tenantId = tenantId,
                        branchId = branchId,
                        category = AlertCategory.ASSISTANCE,
                        alertType = AlertType.CALL_WAITER,
                        status = AlertStatus.RESOLVED,
                        tableId = root.optString("tableId"),
                        tableNumber = root.optString("tableNumber", "—"),
                        description = "Resolved by $resolvedBy",
                        createdAt = resolvedAt
                    )
                    Result.success(alert)
                } catch (e: Exception) {
                    Result.failure(IllegalStateException("Failed to parse resolve response: ${e.message}", e))
                }
            },
            onFailure = { Result.failure(it) }
        )
    }

    open suspend fun markOrderDelivered(
        tenantId: String,
        branchId: String,
        orderId: String,
        idempotencyKey: String? = null
    ): Result<Unit> {
        val payload = JSONObject().apply {
            put("tenantId", tenantId)
            put("branchId", branchId)
            put("action", "MARK_DELIVERED")
            put("orderId", orderId)
            if (idempotencyKey != null) put("idempotencyKey", idempotencyKey)
        }

        val apiResult = apiClient.post("/api/waiter/service/respond", payload.toString())
        return apiResult.fold(
            onSuccess = { responseText ->
                try {
                    val root = JSONObject(responseText)
                    if (!root.optBoolean("success", true)) {
                        return Result.failure(IllegalStateException(root.optString("error", "Failed to mark order delivered.")))
                    }
                    Result.success(Unit)
                } catch (e: Exception) {
                    Result.failure(IllegalStateException("Failed to parse deliver response: ${e.message}", e))
                }
            },
            onFailure = { Result.failure(it) }
        )
    }
}
