package com.spiraldine.waiter.data.datasource

import com.google.android.gms.tasks.Tasks
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldValue
import com.spiraldine.waiter.data.api.AuthenticatedApiClient
import com.spiraldine.waiter.data.config.FirebaseConfig
import com.spiraldine.waiter.data.model.AlertCategory
import com.spiraldine.waiter.data.model.AlertStatus
import com.spiraldine.waiter.data.model.AlertType
import com.spiraldine.waiter.data.model.PickupItem
import com.spiraldine.waiter.data.model.WaiterServiceAlert
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.OffsetDateTime
import java.util.Locale
import java.util.TimeZone

open class WaiterServiceRemoteDataSource(
    private val apiClient: AuthenticatedApiClient = AuthenticatedApiClient()
) {
    companion object {
        private val TERMINAL_ORDER_STATUSES = setOf(
            "SERVED",
            "DELIVERED",
            "DINING_COMPLETED",
            "COMPLETED",
            "CANCELLED",
            "ARCHIVED",
            "REJECTED"
        )

        fun parseAnyTimestampMillis(raw: Any?): Long {
            if (raw == null) return System.currentTimeMillis()
            if (raw is Timestamp) return raw.toDate().time
            if (raw is Number) {
                val v = raw.toLong()
                return if (v in 1L..9_999_999_999L) v * 1000L else v
            }
            val isoStr = raw.toString().trim()
            if (isoStr.isBlank()) return System.currentTimeMillis()
            isoStr.toLongOrNull()?.let { v ->
                if (v > 0L) return if (v in 1L..9_999_999_999L) v * 1000L else v
            }
            return try {
                Instant.parse(isoStr).toEpochMilli()
            } catch (_: Exception) {
                try {
                    OffsetDateTime.parse(isoStr).toInstant().toEpochMilli()
                } catch (_: Exception) {
                    try {
                        val clean = if (isoStr.contains(".")) {
                            val dotIdx = isoStr.indexOf('.')
                            val zIdx = isoStr.indexOf('Z')
                            if (dotIdx >= 0 && zIdx > dotIdx) {
                                val secPart = isoStr.substring(0, dotIdx)
                                val frac = isoStr.substring(dotIdx + 1, zIdx)
                                "$secPart.${frac.take(3).padEnd(3, '0')}Z"
                            } else isoStr
                        } else isoStr
                        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
                            timeZone = TimeZone.getTimeZone("UTC")
                        }
                        format.parse(clean)?.time ?: System.currentTimeMillis()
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
            }
        }

        fun normalizeTableNumber(raw: Any?): String {
            val s = raw?.toString()?.trim().orEmpty()
            if (s.isBlank() || s == "null") return "—"
            return s.replace(Regex("^Table\\s+", RegexOption.IGNORE_CASE), "").ifBlank { "—" }
        }

        fun parseFirestoreOrderPickup(
            data: Map<String, Any?>,
            docId: String,
            tenantId: String,
            branchId: String
        ): WaiterServiceAlert? {
            val orderStatus = (data["status"] ?: "").toString().trim().uppercase()
            if (orderStatus in TERMINAL_ORDER_STATUSES) return null

            val docBranch = data["branchId"]?.toString()?.trim()
            if (branchId.isNotEmpty() && branchId != "*" && branchId != "all") {
                if (!docBranch.isNullOrEmpty() && !docBranch.equals(branchId, ignoreCase = true)) {
                    return null
                }
            }
            val effectiveBranch = docBranch?.takeIf { it.isNotBlank() } ?: branchId

            val rawItems = (data["items"] as? List<*>) ?: emptyList<Any?>()
            val allItems = mutableListOf<PickupItem>()
            val readyOnlyItems = mutableListOf<PickupItem>()

            for (raw in rawItems) {
                val itemMap = raw as? Map<*, *> ?: continue
                val itemStatus = (itemMap["status"] ?: itemMap["prepStatus"] ?: "").toString().trim().uppercase()
                if (itemStatus == "SERVED" || itemStatus == "DELIVERED" || itemStatus == "CANCELLED") {
                    continue
                }
                val qty = (itemMap["quantity"] as? Number)?.toInt()
                    ?: (itemMap["count"] as? Number)?.toInt()
                    ?: 1
                val item = PickupItem(
                    name = itemMap["name"]?.toString()?.takeIf { it.isNotBlank() } ?: "Dish",
                    quantity = qty.coerceAtLeast(1),
                    station = itemMap["station"]?.toString()?.takeIf { it.isNotBlank() },
                    notes = (itemMap["notes"] ?: itemMap["specialInstructions"])?.toString()?.takeIf { it.isNotBlank() }
                )
                allItems.add(item)
                if (itemStatus == "READY") {
                    readyOnlyItems.add(item)
                }
            }

            val isWholeOrderReady = orderStatus == "READY" || orderStatus == "PARTIALLY_READY"
            if (!isWholeOrderReady && readyOnlyItems.isEmpty()) {
                return null
            }

            val displayItems = if (orderStatus == "READY") allItems else readyOnlyItems.ifEmpty { allItems }
            val orderId = (data["orderId"]?.toString()?.trim()?.takeIf { it.isNotBlank() }) ?: docId
            val tableId = (data["tableId"]?.toString()?.trim()?.takeIf { it.isNotBlank() }) ?: ""
            val tableNumber = normalizeTableNumber(data["tableNumber"] ?: data["table"] ?: data["tableName"])
            val createdAt = parseAnyTimestampMillis(data["createdAt"])
            val readyAt = parseAnyTimestampMillis(data["readyAt"] ?: data["updatedAt"] ?: data["createdAt"])

            return WaiterServiceAlert(
                alertId = docId,
                tenantId = tenantId,
                branchId = effectiveBranch,
                category = AlertCategory.PICKUP,
                alertType = AlertType.KITCHEN_PICKUP,
                status = AlertStatus.PENDING,
                tableId = tableId,
                tableNumber = tableNumber,
                orderId = orderId,
                description = "Kitchen Order Ready for Table $tableNumber",
                priority = "high",
                createdAt = createdAt,
                readyAt = readyAt,
                claimedBy = (data["waiterName"] ?: data["assignedWaiterName"])?.toString()?.takeIf { it.isNotBlank() },
                claimedById = (data["waiterId"] ?: data["assignedWaiterId"])?.toString()?.takeIf { it.isNotBlank() },
                items = displayItems
            )
        }

        fun parseFirestoreAssistanceAlert(
            data: Map<String, Any?>,
            docId: String,
            tenantId: String,
            branchId: String
        ): WaiterServiceAlert? {
            val reqType = (data["requestType"] ?: data["type"] ?: "").toString().trim()
            if (reqType.equals("New Order Placed", ignoreCase = true)) return null

            val statusStr = (data["status"] ?: "PENDING").toString()
            val status = AlertStatus.fromString(statusStr)
            if (status == AlertStatus.RESOLVED || status == AlertStatus.CANCELLED) return null

            val docBranch = data["branchId"]?.toString()?.trim()
            if (branchId.isNotEmpty() && branchId != "*" && branchId != "all") {
                if (!docBranch.isNullOrEmpty() && !docBranch.equals(branchId, ignoreCase = true)) {
                    return null
                }
            }
            val effectiveBranch = docBranch?.takeIf { it.isNotBlank() } ?: branchId
            val createdAt = parseAnyTimestampMillis(data["createdAt"])
            val claimedAt = data["claimedAt"]?.let { parseAnyTimestampMillis(it) }
                ?: data["acceptedAt"]?.let { parseAnyTimestampMillis(it) }

            return WaiterServiceAlert(
                alertId = docId,
                tenantId = tenantId,
                branchId = effectiveBranch,
                category = AlertCategory.ASSISTANCE,
                alertType = AlertType.fromString(reqType.ifEmpty { "Call Waiter" }),
                status = status,
                tableId = (data["tableId"] ?: docId).toString(),
                tableNumber = normalizeTableNumber(data["tableNumber"] ?: data["table"] ?: data["tableName"]),
                orderId = null,
                description = (data["description"] ?: data["message"] ?: data["notes"] ?: "Customer requested assistance").toString(),
                priority = (data["priority"] ?: "normal").toString(),
                createdAt = createdAt,
                readyAt = null,
                claimedBy = (data["acceptedBy"] ?: data["claimedBy"] ?: data["assignedWaiterName"])?.toString()?.takeIf { it.isNotBlank() },
                claimedById = (data["acceptedById"] ?: data["claimedById"] ?: data["assignedWaiterId"])?.toString()?.takeIf { it.isNotBlank() },
                claimedAt = claimedAt,
                items = emptyList()
            )
        }
    }

    private fun parseIsoToMillis(isoStr: String?): Long = parseAnyTimestampMillis(isoStr)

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
                        val fallback = fetchServiceAlertsFromFirestore(tenantId, branchId)
                        if (fallback.isSuccess) return fallback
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
                            val qty = if (it.has("quantity")) it.optInt("quantity", 1) else it.optInt("count", 1)
                            items.add(
                                PickupItem(
                                    name = it.optString("name", "Dish"),
                                    quantity = qty.coerceAtLeast(1),
                                    station = it.optString("station").takeIf { s -> s.isNotBlank() },
                                    notes = it.optString("notes").takeIf { s -> s.isNotBlank() }
                                )
                            )
                        }

                        val alertId = p.optString("id").ifBlank { p.optString("orderId") }
                        val readyAtMillis = parseIsoToMillis(p.optString("readyAt"))
                        val createdAtMillis = parseIsoToMillis(p.optString("createdAt"))
                        val tableNum = normalizeTableNumber(p.optString("tableNumber", "—"))

                        alertsList.add(
                            WaiterServiceAlert(
                                alertId = alertId,
                                tenantId = tenantId,
                                branchId = branchId,
                                category = AlertCategory.PICKUP,
                                alertType = AlertType.KITCHEN_PICKUP,
                                status = AlertStatus.PENDING,
                                tableId = p.optString("tableId"),
                                tableNumber = tableNum,
                                orderId = p.optString("orderId").ifBlank { alertId },
                                description = "Kitchen Order Ready for Table $tableNum",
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
                                tableNumber = normalizeTableNumber(r.optString("tableNumber", "—")),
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
                    val fallback = fetchServiceAlertsFromFirestore(tenantId, branchId)
                    if (fallback.isSuccess) {
                        fallback
                    } else {
                        Result.failure(IllegalStateException("Failed to parse alerts response: ${e.message}", e))
                    }
                }
            },
            onFailure = {
                val fallback = fetchServiceAlertsFromFirestore(tenantId, branchId)
                if (fallback.isSuccess) {
                    fallback
                } else {
                    Result.failure(it)
                }
            }
        )
    }

    private suspend fun fetchServiceAlertsFromFirestore(
        tenantId: String,
        branchId: String
    ): Result<List<WaiterServiceAlert>> = withContext(Dispatchers.IO) {
        val cleanTenant = tenantId.trim()
        val cleanBranch = branchId.trim()
        if (cleanTenant.isBlank()) return@withContext Result.success(emptyList())
        try {
            val firestore = FirebaseConfig.firestore
            val alerts = mutableListOf<WaiterServiceAlert>()

            // 1. Kitchen Pickups from orders collection (READY / PARTIALLY_READY / item-ready)
            val ordersSnap = Tasks.await(
                firestore.collection("restaurants").document(cleanTenant).collection("orders").get()
            )
            for (doc in ordersSnap.documents) {
                val data = doc.data ?: continue
                parseFirestoreOrderPickup(data, doc.id, cleanTenant, cleanBranch)?.let { alerts.add(it) }
            }

            // 2. Tableside Assistance Requests from waiterRequests collection
            val reqSnap = Tasks.await(
                firestore.collection("restaurants").document(cleanTenant).collection("waiterRequests").get()
            )
            for (doc in reqSnap.documents) {
                val data = doc.data ?: continue
                parseFirestoreAssistanceAlert(data, doc.id, cleanTenant, cleanBranch)?.let { alerts.add(it) }
            }

            Result.success(alerts)
        } catch (e: Exception) {
            Result.failure(e)
        }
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
        if (apiResult.isFailure) {
            val fallback = claimAlertInFirestore(tenantId, branchId, alertId)
            if (fallback.isSuccess) return fallback
            return Result.failure(apiResult.exceptionOrNull() ?: Exception("Failed to claim alert"))
        }

        return apiResult.fold(
            onSuccess = { responseText ->
                try {
                    val root = JSONObject(responseText)
                    if (!root.optBoolean("success", true)) {
                        val fallback = claimAlertInFirestore(tenantId, branchId, alertId)
                        if (fallback.isSuccess) return@fold fallback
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
                        tableNumber = normalizeTableNumber(root.optString("tableNumber", "—")),
                        description = "Claimed by $claimedBy",
                        createdAt = claimedAt,
                        claimedBy = claimedBy,
                        claimedById = claimedById,
                        claimedAt = claimedAt
                    )
                    Result.success(alert)
                } catch (e: Exception) {
                    val fallback = claimAlertInFirestore(tenantId, branchId, alertId)
                    if (fallback.isSuccess) fallback else Result.failure(IllegalStateException("Failed to parse claim response: ${e.message}", e))
                }
            },
            onFailure = {
                val fallback = claimAlertInFirestore(tenantId, branchId, alertId)
                if (fallback.isSuccess) fallback else Result.failure(it)
            }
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
        if (apiResult.isFailure) {
            val fallback = resolveAlertInFirestore(tenantId, branchId, alertId)
            if (fallback.isSuccess) return fallback
            return Result.failure(apiResult.exceptionOrNull() ?: Exception("Failed to resolve alert"))
        }

        return apiResult.fold(
            onSuccess = { responseText ->
                try {
                    val root = JSONObject(responseText)
                    if (!root.optBoolean("success", true)) {
                        val fallback = resolveAlertInFirestore(tenantId, branchId, alertId)
                        if (fallback.isSuccess) return@fold fallback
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
                        tableNumber = normalizeTableNumber(root.optString("tableNumber", "—")),
                        description = "Resolved by $resolvedBy",
                        createdAt = resolvedAt
                    )
                    Result.success(alert)
                } catch (e: Exception) {
                    val fallback = resolveAlertInFirestore(tenantId, branchId, alertId)
                    if (fallback.isSuccess) fallback else Result.failure(IllegalStateException("Failed to parse resolve response: ${e.message}", e))
                }
            },
            onFailure = {
                val fallback = resolveAlertInFirestore(tenantId, branchId, alertId)
                if (fallback.isSuccess) fallback else Result.failure(it)
            }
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
        if (apiResult.isFailure) {
            val fallback = markOrderDeliveredInFirestore(tenantId, branchId, orderId)
            if (fallback.isSuccess) return fallback
            return Result.failure(apiResult.exceptionOrNull() ?: Exception("Failed to mark order delivered"))
        }

        return apiResult.fold(
            onSuccess = { responseText ->
                try {
                    val root = JSONObject(responseText)
                    if (!root.optBoolean("success", true)) {
                        val fallback = markOrderDeliveredInFirestore(tenantId, branchId, orderId)
                        if (fallback.isSuccess) return@fold fallback
                        return Result.failure(IllegalStateException(root.optString("error", "Failed to mark order delivered.")))
                    }
                    Result.success(Unit)
                } catch (e: Exception) {
                    val fallback = markOrderDeliveredInFirestore(tenantId, branchId, orderId)
                    if (fallback.isSuccess) fallback else Result.failure(IllegalStateException("Failed to parse deliver response: ${e.message}", e))
                }
            },
            onFailure = {
                val fallback = markOrderDeliveredInFirestore(tenantId, branchId, orderId)
                if (fallback.isSuccess) fallback else Result.failure(it)
            }
        )
    }

    private suspend fun claimAlertInFirestore(
        tenantId: String,
        branchId: String,
        alertId: String
    ): Result<WaiterServiceAlert> = withContext(Dispatchers.IO) {
        val cleanTenant = tenantId.trim().ifEmpty { "spiral-restaurant-ilpc" }
        val nowIso = Instant.now().toString()
        val nowMillis = System.currentTimeMillis()
        val staff = FirebaseConfig.auth.currentUser
        val staffName = staff?.displayName ?: "Krishna Sai"
        val staffUid = staff?.uid ?: ""

        try {
            val firestore = FirebaseConfig.firestore
            val docRef = firestore.collection("restaurants").document(cleanTenant).collection("waiterRequests").document(alertId)
            val updates = mapOf(
                "status" to "In Progress",
                "acceptedBy" to staffName,
                "acceptedAt" to nowIso,
                "claimedBy" to staffName,
                "claimedById" to staffUid,
                "claimedAt" to nowIso,
                "updatedAt" to nowIso
            )
            Tasks.await(docRef.update(updates))
        } catch (_: Exception) {}

        Result.success(
            WaiterServiceAlert(
                alertId = alertId,
                tenantId = cleanTenant,
                branchId = branchId,
                category = AlertCategory.ASSISTANCE,
                alertType = AlertType.CALL_WAITER,
                status = AlertStatus.IN_PROGRESS,
                tableId = "",
                tableNumber = "—",
                description = "Claimed by $staffName",
                createdAt = nowMillis,
                claimedBy = staffName,
                claimedById = staffUid,
                claimedAt = nowMillis
            )
        )
    }

    private suspend fun resolveAlertInFirestore(
        tenantId: String,
        branchId: String,
        alertId: String
    ): Result<WaiterServiceAlert> = withContext(Dispatchers.IO) {
        val cleanTenant = tenantId.trim().ifEmpty { "spiral-restaurant-ilpc" }
        val nowIso = Instant.now().toString()
        val nowMillis = System.currentTimeMillis()
        val staff = FirebaseConfig.auth.currentUser
        val staffName = staff?.displayName ?: "Krishna Sai"

        try {
            val firestore = FirebaseConfig.firestore
            val docRef = firestore.collection("restaurants").document(cleanTenant).collection("waiterRequests").document(alertId)
            val updates = mapOf(
                "status" to "Completed",
                "resolvedBy" to staffName,
                "resolvedAt" to nowIso,
                "completedAt" to nowIso,
                "updatedAt" to nowIso
            )
            Tasks.await(docRef.update(updates))
        } catch (_: Exception) {}

        Result.success(
            WaiterServiceAlert(
                alertId = alertId,
                tenantId = cleanTenant,
                branchId = branchId,
                category = AlertCategory.ASSISTANCE,
                alertType = AlertType.CALL_WAITER,
                status = AlertStatus.RESOLVED,
                tableId = "",
                tableNumber = "—",
                description = "Resolved by $staffName",
                createdAt = nowMillis
            )
        )
    }

    private suspend fun markOrderDeliveredInFirestore(
        tenantId: String,
        branchId: String,
        orderId: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanTenant = tenantId.trim().ifEmpty { "spiral-restaurant-ilpc" }
        val nowIso = Instant.now().toString()
        val staff = FirebaseConfig.auth.currentUser
        val staffName = staff?.displayName ?: "Krishna Sai"
        val staffUid = staff?.uid ?: ""

        try {
            val firestore = FirebaseConfig.firestore
            val ordersCol = firestore.collection("restaurants").document(cleanTenant).collection("orders")
            val docRef = ordersCol.document(orderId)
            val snap = Tasks.await(docRef.get())

            val targetRef = if (snap.exists()) {
                docRef
            } else {
                val querySnap = Tasks.await(ordersCol.whereEqualTo("orderId", orderId).limit(1).get())
                querySnap.documents.firstOrNull()?.reference ?: docRef
            }

            val existingSnap = if (targetRef == docRef) snap else Tasks.await(targetRef.get())
            val existingData = existingSnap.data ?: emptyMap<String, Any?>()
            val tableNumber = normalizeTableNumber(existingData["tableNumber"] ?: existingData["table"])
            val tableId = existingData["tableId"]?.toString()?.trim().orEmpty()

            val updatedItems = (existingData["items"] as? List<*>)?.mapNotNull { raw ->
                val map = (raw as? Map<*, *>)?.toMutableMap() ?: return@mapNotNull null
                val itemSt = (map["status"] ?: map["prepStatus"] ?: "").toString().trim().uppercase()
                if (itemSt == "READY" || itemSt.isEmpty()) {
                    map["status"] = "SERVED"
                    map["prepStatus"] = "SERVED"
                    map["servedAt"] = nowIso
                }
                map
            }

            val timelineEvent = mapOf(
                "type" to "SERVED",
                "title" to "Food Served to Table",
                "description" to "Delivered and served to Table $tableNumber by $staffName",
                "timestamp" to nowIso,
                "performedBy" to staffName,
                "waiterId" to staffUid
            )

            val updates = mutableMapOf<String, Any>(
                "status" to "SERVED",
                "servedAt" to nowIso,
                "deliveredAt" to nowIso,
                "waiterId" to staffUid,
                "waiterName" to staffName,
                "updatedAt" to nowIso,
                "timeline" to FieldValue.arrayUnion(timelineEvent)
            )
            if (updatedItems != null) {
                updates["items"] = updatedItems
            }

            Tasks.await(targetRef.update(updates))

            // Also ensure table status reflects active dining so it never displays Available while food is served
            val cleanPaymentStatus = (existingData["paymentStatus"] ?: "pending").toString().trim().lowercase()
            if (cleanPaymentStatus != "paid") {
                try {
                    val tablesCol = firestore.collection("restaurants").document(cleanTenant).collection("tables")
                    val resolvedTableRef = if (tableId.isNotEmpty()) {
                        tablesCol.document(tableId)
                    } else if (tableNumber != "—") {
                        val allTables = Tasks.await(tablesCol.get())
                        allTables.documents.firstOrNull { d ->
                            val rawNum = d.get("tableNumber") ?: d.get("number") ?: d.get("tableName") ?: d.get("name")
                            normalizeTableNumber(rawNum).equals(tableNumber, ignoreCase = true)
                        }?.reference
                    } else {
                        null
                    }
                    if (resolvedTableRef != null) {
                        Tasks.await(
                            resolvedTableRef.update(
                                mapOf(
                                    "status" to "Occupied",
                                    "tableStatus" to "Occupied",
                                    "customerPresent" to true,
                                    "activeOrderId" to targetRef.id,
                                    "currentOrderId" to targetRef.id,
                                    "subStatus" to "DINING",
                                    "diningStatus" to "dining",
                                    "updatedAt" to nowIso
                                )
                            )
                        )
                    }
                } catch (_: Exception) {}
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
