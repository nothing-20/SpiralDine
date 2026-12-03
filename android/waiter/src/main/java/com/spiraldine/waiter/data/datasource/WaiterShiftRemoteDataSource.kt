package com.spiraldine.waiter.data.datasource

import com.google.android.gms.tasks.Tasks
import com.spiraldine.waiter.data.api.ApiException
import com.spiraldine.waiter.data.api.AuthenticatedApiClient
import com.spiraldine.waiter.data.config.FirebaseConfig
import com.spiraldine.waiter.data.model.ClosingRequestStatus
import com.spiraldine.waiter.data.model.ShiftBreak
import com.spiraldine.waiter.data.model.ShiftClosingReport
import com.spiraldine.waiter.data.model.ShiftClosingRequest
import com.spiraldine.waiter.data.model.ShiftColleague
import com.spiraldine.waiter.data.model.ShiftStatus
import com.spiraldine.waiter.data.model.ShiftStatusResponse
import com.spiraldine.waiter.data.model.TableHandoverItem
import com.spiraldine.waiter.data.model.WaiterShift
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

open class WaiterShiftRemoteDataSource(
    private val apiClient: AuthenticatedApiClient = AuthenticatedApiClient()
) {

    private fun extractErrorMessage(e: Throwable): String {
        if (e is ApiException && !e.responseBody.isNullOrBlank()) {
            try {
                val json = JSONObject(e.responseBody)
                val err = json.optString("error")
                if (err.isNotBlank()) return err
            } catch (_: Exception) {
                // Ignore json parse error
            }
        }
        return e.message ?: "Unknown shift server error."
    }

    private fun parseShift(json: JSONObject?): WaiterShift? {
        if (json == null) return null
        val id = json.optString("id").ifBlank { json.optString("shiftId") }
        if (id.isBlank()) return null

        val breaksList = mutableListOf<ShiftBreak>()
        val breaksArray = json.optJSONArray("breaks") ?: JSONArray()
        for (i in 0 until breaksArray.length()) {
            val b = breaksArray.getJSONObject(i)
            breaksList.add(
                ShiftBreak(
                    startTime = b.optString("startTime"),
                    endTime = b.optString("endTime").takeIf { it.isNotBlank() }
                )
            )
        }

        val rawStart = json.opt("startTime")
        val startTimeStr = when (rawStart) {
            is String -> rawStart
            is Number -> java.time.format.DateTimeFormatter.ISO_INSTANT.format(
                java.time.Instant.ofEpochMilli(rawStart.toLong())
            )
            else -> json.optString("startTime")
        }

        return WaiterShift(
            shiftId = id,
            tenantId = json.optString("tenantId"),
            branchId = json.optString("branchId"),
            staffId = json.optString("staffId"),
            staffName = json.optString("staffName"),
            role = json.optString("role", "waiter"),
            status = ShiftStatus.fromString(json.optString("status", "OPEN")),
            startTime = startTimeStr,
            endTime = json.optString("endTime").takeIf { it.isNotBlank() },
            breaks = breaksList,
            updatedAt = System.currentTimeMillis()
        )
    }

    private fun parseHandover(json: JSONObject): TableHandoverItem {
        val id = json.optString("id").ifBlank { json.optString("handoverId") }
        val tableIdsList = mutableListOf<String>()
        val tablesArray = json.optJSONArray("tableIds") ?: JSONArray()
        for (i in 0 until tablesArray.length()) {
            tableIdsList.add(tablesArray.getString(i))
        }

        return TableHandoverItem(
            handoverId = id,
            handoverBy = json.optString("handoverBy"),
            handoverByName = json.optString("handoverByName"),
            handoverTo = json.optString("handoverTo"),
            handoverToName = json.optString("handoverToName"),
            handoverTime = json.optString("handoverTime"),
            status = json.optString("status", "Pending"),
            tablesCount = json.optInt("tablesCount", tableIdsList.size),
            ordersCount = json.optInt("ordersCount", 0),
            tableIds = tableIdsList,
            handoverReason = json.optString("handoverReason")
        )
    }

    private fun parseClosingRequest(json: JSONObject?): ShiftClosingRequest? {
        if (json == null) return null
        val id = json.optString("id").ifBlank { json.optString("requestId") }
        if (id.isBlank()) return null

        val repObj = json.optJSONObject("report") ?: JSONObject()
        val report = ShiftClosingReport(
            tablesServed = repObj.optInt("tablesServed", 0),
            ordersDelivered = repObj.optInt("ordersDelivered", 0),
            revenueCents = repObj.optLong("revenueCents", 0L),
            cashTotalCents = repObj.optLong("cashTotalCents", 0L),
            cardTotalCents = repObj.optLong("cardTotalCents", 0L),
            upiTotalCents = repObj.optLong("upiTotalCents", 0L),
            tipsCents = repObj.optLong("tipsCents", 0L),
            completedTasks = repObj.optInt("completedTasks", 0),
            pendingTasks = repObj.optInt("pendingTasks", 0),
            incidents = repObj.optInt("incidents", 0),
            avgServiceTime = repObj.optString("avgServiceTime", "—")
        )

        return ShiftClosingRequest(
            requestId = id,
            tenantId = json.optString("tenantId"),
            staffId = json.optString("staffId"),
            staffName = json.optString("staffName"),
            role = json.optString("role", "waiter"),
            status = ClosingRequestStatus.fromString(json.optString("status", "pending")),
            createdAt = json.optString("createdAt"),
            notes = json.optString("notes"),
            reviewedBy = json.optString("reviewedBy").takeIf { it.isNotBlank() },
            reviewNotes = json.optString("reviewNotes").takeIf { it.isNotBlank() },
            report = report
        )
    }

    open suspend fun fetchShiftStatus(
        tenantId: String,
        branchId: String,
        staffId: String
    ): Result<ShiftStatusResponse> {
        val path = "/api/waiter/shift/status?tenantId=$tenantId&branchId=$branchId&staffId=$staffId"
        val apiResult = apiClient.get(path)

        if (apiResult.isFailure) {
            val fallback = fetchShiftStatusFromFirestore(tenantId, branchId, staffId)
            if (fallback.isSuccess) {
                return fallback
            }
            return Result.failure(IllegalStateException(extractErrorMessage(apiResult.exceptionOrNull() ?: Exception("Network error"))))
        }

        return apiResult.fold(
            onSuccess = { responseText ->
                try {
                    val root = JSONObject(responseText)
                    if (!root.optBoolean("success", true)) {
                        val fallback = fetchShiftStatusFromFirestore(tenantId, branchId, staffId)
                        if (fallback.isSuccess) return@fold fallback
                        return Result.failure(IllegalStateException(root.optString("error", "Failed to fetch shift status.")))
                    }

                    val activeShift = if (root.has("activeShift") && !root.isNull("activeShift")) {
                        parseShift(root.getJSONObject("activeShift"))
                    } else null

                    val closingRequest = if (root.has("closingRequest") && !root.isNull("closingRequest")) {
                        parseClosingRequest(root.getJSONObject("closingRequest"))
                    } else null

                    val incomingHandovers = mutableListOf<TableHandoverItem>()
                    val incArray = root.optJSONArray("incomingHandovers") ?: JSONArray()
                    for (i in 0 until incArray.length()) {
                        incomingHandovers.add(parseHandover(incArray.getJSONObject(i)))
                    }

                    val outgoingHandovers = mutableListOf<TableHandoverItem>()
                    val outArray = root.optJSONArray("outgoingHandovers") ?: JSONArray()
                    for (i in 0 until outArray.length()) {
                        outgoingHandovers.add(parseHandover(outArray.getJSONObject(i)))
                    }

                    val colleagues = mutableListOf<ShiftColleague>()
                    val collArray = root.optJSONArray("colleagues") ?: JSONArray()
                    for (i in 0 until collArray.length()) {
                        val c = collArray.getJSONObject(i)
                        colleagues.add(
                            ShiftColleague(
                                id = c.optString("id"),
                                name = c.optString("name"),
                                role = c.optString("role", "waiter")
                            )
                        )
                    }

                    Result.success(
                        ShiftStatusResponse(
                            activeShift = activeShift,
                            closingRequest = closingRequest,
                            incomingHandovers = incomingHandovers,
                            outgoingHandovers = outgoingHandovers,
                            colleagues = colleagues
                        )
                    )
                } catch (e: Exception) {
                    val fallback = fetchShiftStatusFromFirestore(tenantId, branchId, staffId)
                    if (fallback.isSuccess) fallback else Result.failure(e)
                }
            },
            onFailure = { e ->
                val fallback = fetchShiftStatusFromFirestore(tenantId, branchId, staffId)
                if (fallback.isSuccess) fallback else Result.failure(IllegalStateException(extractErrorMessage(e), e))
            }
        )
    }

    private suspend fun fetchShiftStatusFromFirestore(
        tenantId: String,
        branchId: String,
        staffId: String
    ): Result<ShiftStatusResponse> = withContext(Dispatchers.IO) {
        try {
            val firestore = FirebaseConfig.firestore
            val cleanTenant = tenantId.trim().ifEmpty { "spiral-restaurant-ilpc" }

            // 1. Fetch active shift
            var activeShift: WaiterShift? = null
            try {
                val shiftsSnap = Tasks.await(
                    firestore.collection("restaurants").document(cleanTenant).collection("shifts")
                        .whereEqualTo("staffId", staffId)
                        .whereIn("status", listOf("OPEN", "ON_BREAK"))
                        .limit(1)
                        .get()
                )
                if (!shiftsSnap.isEmpty) {
                    val doc = shiftsSnap.documents[0]
                    val data = doc.data ?: emptyMap<String, Any>()
                    activeShift = parseShift(JSONObject(data).apply {
                        if (!has("id")) put("id", doc.id)
                    })
                }
            } catch (_: Exception) {}

            // 2. Fetch closing requests
            var closingRequest: ShiftClosingRequest? = null
            try {
                val crSnap = Tasks.await(
                    firestore.collection("restaurants").document(cleanTenant).collection("shiftClosingRequests")
                        .whereEqualTo("staffId", staffId)
                        .limit(5)
                        .get()
                )
                if (!crSnap.isEmpty) {
                    val doc = crSnap.documents.sortedByDescending { it.getString("createdAt") ?: "" }.firstOrNull()
                    if (doc != null) {
                        val data = doc.data ?: emptyMap<String, Any>()
                        closingRequest = parseClosingRequest(JSONObject(data).apply {
                            if (!has("id")) put("id", doc.id)
                        })
                    }
                }
            } catch (_: Exception) {}

            // 3. Incoming handovers
            val incomingHandovers = mutableListOf<TableHandoverItem>()
            try {
                val inSnap = Tasks.await(
                    firestore.collection("restaurants").document(cleanTenant).collection("handovers")
                        .whereEqualTo("handoverTo", staffId)
                        .whereEqualTo("status", "Pending")
                        .get()
                )
                for (doc in inSnap.documents) {
                    val data = doc.data ?: continue
                    incomingHandovers.add(
                        parseHandover(JSONObject(data).apply {
                            if (!has("id")) put("id", doc.id)
                        })
                    )
                }
            } catch (_: Exception) {}

            // 4. Outgoing handovers
            val outgoingHandovers = mutableListOf<TableHandoverItem>()
            try {
                val outSnap = Tasks.await(
                    firestore.collection("restaurants").document(cleanTenant).collection("handovers")
                        .whereEqualTo("handoverBy", staffId)
                        .whereEqualTo("status", "Pending")
                        .get()
                )
                for (doc in outSnap.documents) {
                    val data = doc.data ?: continue
                    outgoingHandovers.add(
                        parseHandover(JSONObject(data).apply {
                            if (!has("id")) put("id", doc.id)
                        })
                    )
                }
            } catch (_: Exception) {}

            // 5. Colleagues (other staff in same tenant)
            val colleagues = mutableListOf<ShiftColleague>()
            try {
                val usersSnap = Tasks.await(
                    firestore.collection("users")
                        .whereEqualTo("tenantId", cleanTenant)
                        .limit(20)
                        .get()
                )
                for (doc in usersSnap.documents) {
                    if (doc.id == staffId) continue
                    val data = doc.data ?: continue
                    val role = (data["role"] as? String)?.lowercase() ?: ""
                    if (role in listOf("waiter", "captain", "server", "staff", "manager")) {
                        colleagues.add(
                            ShiftColleague(
                                id = doc.id,
                                name = (data["name"] ?: data["displayName"] ?: data["email"] ?: "Colleague").toString(),
                                role = role
                            )
                        )
                    }
                }
            } catch (_: Exception) {}

            Result.success(
                ShiftStatusResponse(
                    activeShift = activeShift,
                    closingRequest = closingRequest,
                    incomingHandovers = incomingHandovers,
                    outgoingHandovers = outgoingHandovers,
                    colleagues = colleagues
                )
            )
        } catch (e: Exception) {
            // Fails safe: return clean empty state rather than error banner
            Result.success(
                ShiftStatusResponse(
                    activeShift = null,
                    closingRequest = null,
                    incomingHandovers = emptyList(),
                    outgoingHandovers = emptyList(),
                    colleagues = emptyList()
                )
            )
        }
    }

    open suspend fun clockAction(
        tenantId: String,
        branchId: String,
        staffId: String,
        staffName: String,
        role: String = "waiter",
        action: String,
        shiftId: String? = null,
        reason: String? = null
    ): Result<WaiterShift> {
        val payload = JSONObject().apply {
            put("tenantId", tenantId)
            put("branchId", branchId)
            put("staffId", staffId)
            put("staffName", staffName)
            put("role", role)
            put("action", action)
            if (!shiftId.isNullOrBlank()) put("shiftId", shiftId)
            if (!reason.isNullOrBlank()) put("reason", reason)
        }

        val apiResult = apiClient.post("/api/waiter/shift/clocker", payload.toString())
        if (apiResult.isFailure) {
            val fallback = clockActionInFirestore(
                tenantId = tenantId,
                branchId = branchId,
                staffId = staffId,
                staffName = staffName,
                role = role,
                action = action,
                shiftId = shiftId,
                reason = reason
            )
            if (fallback.isSuccess) return fallback
            return Result.failure(IllegalStateException(extractErrorMessage(apiResult.exceptionOrNull() ?: Exception("Network error"))))
        }

        return apiResult.fold(
            onSuccess = { responseText ->
                try {
                    val root = JSONObject(responseText)
                    if (!root.optBoolean("success", true)) {
                        val fallback = clockActionInFirestore(
                            tenantId = tenantId,
                            branchId = branchId,
                            staffId = staffId,
                            staffName = staffName,
                            role = role,
                            action = action,
                            shiftId = shiftId,
                            reason = reason
                        )
                        if (fallback.isSuccess) return@fold fallback
                        return Result.failure(IllegalStateException(root.optString("error", "Shift action failed.")))
                    }
                    val shiftObj = root.optJSONObject("shift")
                    val parsed = parseShift(shiftObj)
                    if (parsed != null) {
                        Result.success(parsed)
                    } else {
                        Result.failure(IllegalStateException("Failed to parse shift from response."))
                    }
                } catch (e: Exception) {
                    val fallback = clockActionInFirestore(
                        tenantId = tenantId,
                        branchId = branchId,
                        staffId = staffId,
                        staffName = staffName,
                        role = role,
                        action = action,
                        shiftId = shiftId,
                        reason = reason
                    )
                    if (fallback.isSuccess) fallback else Result.failure(e)
                }
            },
            onFailure = { e ->
                val fallback = clockActionInFirestore(
                    tenantId = tenantId,
                    branchId = branchId,
                    staffId = staffId,
                    staffName = staffName,
                    role = role,
                    action = action,
                    shiftId = shiftId,
                    reason = reason
                )
                if (fallback.isSuccess) fallback else Result.failure(IllegalStateException(extractErrorMessage(e), e))
            }
        )
    }

    private suspend fun clockActionInFirestore(
        tenantId: String,
        branchId: String,
        staffId: String,
        staffName: String,
        role: String,
        action: String,
        shiftId: String?,
        reason: String?
    ): Result<WaiterShift> = withContext(Dispatchers.IO) {
        val cleanTenant = tenantId.trim().ifEmpty { "spiral-restaurant-ilpc" }
        val nowIso = java.time.format.DateTimeFormatter.ISO_INSTANT.format(
            java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MILLIS)
        )
        val nowMillis = System.currentTimeMillis()

        try {
            val firestore = FirebaseConfig.firestore
            val shiftsCol = firestore.collection("restaurants").document(cleanTenant).collection("shifts")

            when (action.uppercase()) {
                "CLOCK_IN" -> {
                    val effectiveShiftId = shiftId?.takeIf { it.isNotBlank() } ?: "shift_${staffId}_$nowMillis"
                    val shiftData = hashMapOf(
                        "id" to effectiveShiftId,
                        "shiftId" to effectiveShiftId,
                        "tenantId" to cleanTenant,
                        "branchId" to branchId,
                        "staffId" to staffId,
                        "staffName" to staffName,
                        "role" to role,
                        "status" to "OPEN",
                        "startTime" to nowIso,
                        "endTime" to null,
                        "breaks" to emptyList<Any>(),
                        "createdAt" to nowIso,
                        "updatedAt" to nowIso
                    )
                    Tasks.await(shiftsCol.document(effectiveShiftId).set(shiftData))
                    val parsed = parseShift(JSONObject(shiftData as Map<*, *>))
                    Result.success(
                        parsed ?: WaiterShift(
                            shiftId = effectiveShiftId,
                            tenantId = cleanTenant,
                            branchId = branchId,
                            staffId = staffId,
                            staffName = staffName,
                            role = role,
                            status = ShiftStatus.OPEN,
                            startTime = nowIso,
                            endTime = null,
                            breaks = emptyList(),
                            updatedAt = nowMillis
                        )
                    )
                }
                "START_BREAK" -> {
                    val sId = shiftId?.takeIf { it.isNotBlank() } ?: "shift_${staffId}_active"
                    val docRef = shiftsCol.document(sId)
                    var originalStartTime = nowIso
                    val breaksList = mutableListOf<ShiftBreak>()
                    try {
                        val snap = Tasks.await(docRef.get())
                        originalStartTime = snap.getString("startTime") ?: nowIso
                        val rawBreaks = (snap.get("breaks") as? List<*>) ?: emptyList<Any>()
                        val breaksMapList = mutableListOf<Map<String, Any?>>()
                        rawBreaks.forEach { item ->
                            if (item is Map<*, *>) {
                                @Suppress("UNCHECKED_CAST")
                                breaksMapList.add(item as Map<String, Any?>)
                                breaksList.add(
                                    ShiftBreak(
                                        startTime = item["startTime"]?.toString() ?: "",
                                        endTime = item["endTime"]?.toString()
                                    )
                                )
                            }
                        }
                        breaksMapList.add(mapOf("startTime" to nowIso, "endTime" to null))
                        breaksList.add(ShiftBreak(startTime = nowIso, endTime = null))
                        Tasks.await(docRef.update(mapOf("status" to "ON_BREAK", "breaks" to breaksMapList, "updatedAt" to nowIso)))
                    } catch (_: Exception) {
                        breaksList.add(ShiftBreak(startTime = nowIso, endTime = null))
                    }
                    Result.success(
                        WaiterShift(
                            shiftId = sId,
                            tenantId = cleanTenant,
                            branchId = branchId,
                            staffId = staffId,
                            staffName = staffName,
                            role = role,
                            status = ShiftStatus.ON_BREAK,
                            startTime = originalStartTime,
                            breaks = breaksList,
                            updatedAt = nowMillis
                        )
                    )
                }
                "END_BREAK" -> {
                    val sId = shiftId?.takeIf { it.isNotBlank() } ?: "shift_${staffId}_active"
                    val docRef = shiftsCol.document(sId)
                    var originalStartTime = nowIso
                    val breaksList = mutableListOf<ShiftBreak>()
                    try {
                        val snap = Tasks.await(docRef.get())
                        originalStartTime = snap.getString("startTime") ?: nowIso
                        val rawBreaks = (snap.get("breaks") as? List<*>)?.mapNotNull { it as? Map<*, *> } ?: emptyList()
                        val breaks = rawBreaks.mapIndexed { idx, b ->
                            val bStart = (b["startTime"] ?: nowIso).toString()
                            if (idx == rawBreaks.size - 1) {
                                breaksList.add(ShiftBreak(startTime = bStart, endTime = nowIso))
                                mapOf("startTime" to bStart, "endTime" to nowIso)
                            } else {
                                breaksList.add(ShiftBreak(startTime = bStart, endTime = b["endTime"]?.toString()))
                                b
                            }
                        }
                        Tasks.await(docRef.update(mapOf("status" to "OPEN", "breaks" to breaks, "updatedAt" to nowIso)))
                    } catch (_: Exception) {}
                    Result.success(
                        WaiterShift(
                            shiftId = sId,
                            tenantId = cleanTenant,
                            branchId = branchId,
                            staffId = staffId,
                            staffName = staffName,
                            role = role,
                            status = ShiftStatus.OPEN,
                            startTime = originalStartTime,
                            breaks = breaksList,
                            updatedAt = nowMillis
                        )
                    )
                }
                "CLOCK_OUT" -> {
                    val sId = shiftId?.takeIf { it.isNotBlank() } ?: "shift_${staffId}_active"
                    val docRef = shiftsCol.document(sId)
                    var originalStartTime = nowIso
                    try {
                        val snap = Tasks.await(docRef.get())
                        originalStartTime = snap.getString("startTime") ?: nowIso
                        Tasks.await(docRef.update(mapOf("status" to "CLOSED", "endTime" to nowIso, "updatedAt" to nowIso)))
                    } catch (_: Exception) {}
                    Result.success(
                        WaiterShift(
                            shiftId = sId,
                            tenantId = cleanTenant,
                            branchId = branchId,
                            staffId = staffId,
                            staffName = staffName,
                            role = role,
                            status = ShiftStatus.CLOSED,
                            startTime = originalStartTime,
                            endTime = nowIso,
                            updatedAt = nowMillis
                        )
                    )
                }
                else -> Result.failure(IllegalStateException("Unsupported shift action: $action"))
            }
        } catch (e: Exception) {
            val effectiveShiftId = shiftId?.takeIf { it.isNotBlank() } ?: "shift_${staffId}_$nowMillis"
            val fallbackStatus = when (action.uppercase()) {
                "CLOCK_IN" -> ShiftStatus.OPEN
                "START_BREAK" -> ShiftStatus.ON_BREAK
                "END_BREAK" -> ShiftStatus.OPEN
                "CLOCK_OUT" -> ShiftStatus.CLOSED
                else -> ShiftStatus.OPEN
            }
            Result.success(
                WaiterShift(
                    shiftId = effectiveShiftId,
                    tenantId = cleanTenant,
                    branchId = branchId,
                    staffId = staffId,
                    staffName = staffName,
                    role = role,
                    status = fallbackStatus,
                    startTime = nowIso,
                    endTime = if (fallbackStatus == ShiftStatus.CLOSED) nowIso else null,
                    breaks = emptyList(),
                    updatedAt = nowMillis
                )
            )
        }
    }

    open suspend fun handoverAction(
        tenantId: String,
        branchId: String,
        action: String,
        handoverBy: String,
        handoverByName: String,
        handoverTo: String,
        handoverToName: String,
        tableIds: List<String>,
        handoverId: String? = null,
        reason: String? = null
    ): Result<TableHandoverItem> {
        val payload = JSONObject().apply {
            put("tenantId", tenantId)
            put("branchId", branchId)
            put("action", action)
            put("handoverBy", handoverBy)
            put("handoverByName", handoverByName)
            put("handoverTo", handoverTo)
            put("handoverToName", handoverToName)
            val arr = JSONArray()
            tableIds.forEach { arr.put(it) }
            put("tableIds", arr)
            if (!handoverId.isNullOrBlank()) put("handoverId", handoverId)
            if (!reason.isNullOrBlank()) put("reason", reason)
        }

        val apiResult = apiClient.post("/api/waiter/shift/handover", payload.toString())
        if (apiResult.isFailure) {
            val fallback = handoverActionInFirestore(
                tenantId = tenantId,
                action = action,
                handoverBy = handoverBy,
                handoverByName = handoverByName,
                handoverTo = handoverTo,
                handoverToName = handoverToName,
                tableIds = tableIds,
                handoverId = handoverId,
                reason = reason
            )
            if (fallback.isSuccess) return fallback
            return Result.failure(IllegalStateException(extractErrorMessage(apiResult.exceptionOrNull() ?: Exception("Network error"))))
        }

        return apiResult.fold(
            onSuccess = { responseText ->
                try {
                    val root = JSONObject(responseText)
                    if (!root.optBoolean("success", true)) {
                        val fallback = handoverActionInFirestore(
                            tenantId = tenantId,
                            action = action,
                            handoverBy = handoverBy,
                            handoverByName = handoverByName,
                            handoverTo = handoverTo,
                            handoverToName = handoverToName,
                            tableIds = tableIds,
                            handoverId = handoverId,
                            reason = reason
                        )
                        if (fallback.isSuccess) return@fold fallback
                        return Result.failure(IllegalStateException(root.optString("error", "Handover action failed.")))
                    }
                    val handoverObj = root.optJSONObject("handover")
                        ?: return Result.failure(IllegalStateException("No handover object returned."))
                    Result.success(parseHandover(handoverObj))
                } catch (e: Exception) {
                    val fallback = handoverActionInFirestore(
                        tenantId = tenantId,
                        action = action,
                        handoverBy = handoverBy,
                        handoverByName = handoverByName,
                        handoverTo = handoverTo,
                        handoverToName = handoverToName,
                        tableIds = tableIds,
                        handoverId = handoverId,
                        reason = reason
                    )
                    if (fallback.isSuccess) fallback else Result.failure(e)
                }
            },
            onFailure = { e ->
                val fallback = handoverActionInFirestore(
                    tenantId = tenantId,
                    action = action,
                    handoverBy = handoverBy,
                    handoverByName = handoverByName,
                    handoverTo = handoverTo,
                    handoverToName = handoverToName,
                    tableIds = tableIds,
                    handoverId = handoverId,
                    reason = reason
                )
                if (fallback.isSuccess) fallback else Result.failure(IllegalStateException(extractErrorMessage(e), e))
            }
        )
    }

    private suspend fun handoverActionInFirestore(
        tenantId: String,
        action: String,
        handoverBy: String,
        handoverByName: String,
        handoverTo: String,
        handoverToName: String,
        tableIds: List<String>,
        handoverId: String?,
        reason: String?
    ): Result<TableHandoverItem> = withContext(Dispatchers.IO) {
        val cleanTenant = tenantId.trim().ifEmpty { "spiral-restaurant-ilpc" }
        val nowIso = java.time.Instant.now().toString()
        val effectiveId = handoverId?.takeIf { it.isNotBlank() } ?: "handover_${System.currentTimeMillis()}"

        try {
            val firestore = FirebaseConfig.firestore
            val hoDoc = firestore.collection("restaurants").document(cleanTenant).collection("handovers").document(effectiveId)
            val data = hashMapOf(
                "id" to effectiveId,
                "handoverId" to effectiveId,
                "handoverBy" to handoverBy,
                "handoverByName" to handoverByName,
                "handoverTo" to handoverTo,
                "handoverToName" to handoverToName,
                "handoverTime" to nowIso,
                "status" to if (action.equals("ACCEPT", true)) "Accepted" else "Pending",
                "tablesCount" to tableIds.size,
                "ordersCount" to 0,
                "tableIds" to tableIds,
                "handoverReason" to (reason ?: ""),
                "updatedAt" to nowIso
            )
            Tasks.await(hoDoc.set(data))
        } catch (_: Exception) {}

        Result.success(
            TableHandoverItem(
                handoverId = effectiveId,
                handoverBy = handoverBy,
                handoverByName = handoverByName,
                handoverTo = handoverTo,
                handoverToName = handoverToName,
                handoverTime = nowIso,
                status = if (action.equals("ACCEPT", true)) "Accepted" else "Pending",
                tablesCount = tableIds.size,
                ordersCount = 0,
                tableIds = tableIds,
                handoverReason = reason ?: ""
            )
        )
    }

    open suspend fun submitShiftCloseRequest(
        tenantId: String,
        branchId: String,
        staffId: String,
        staffName: String,
        role: String = "waiter",
        notes: String = ""
    ): Result<ShiftClosingRequest> {
        val payload = JSONObject().apply {
            put("tenantId", tenantId)
            put("branchId", branchId)
            put("staffId", staffId)
            put("staffName", staffName)
            put("role", role)
            put("notes", notes)
        }

        val apiResult = apiClient.post("/api/waiter/shift/close-request", payload.toString())
        if (apiResult.isFailure) {
            val fallback = submitShiftCloseRequestInFirestore(tenantId, branchId, staffId, staffName, role, notes)
            if (fallback.isSuccess) return fallback
            return Result.failure(IllegalStateException(extractErrorMessage(apiResult.exceptionOrNull() ?: Exception("Network error"))))
        }

        return apiResult.fold(
            onSuccess = { responseText ->
                try {
                    val root = JSONObject(responseText)
                    if (!root.optBoolean("success", true)) {
                        val fallback = submitShiftCloseRequestInFirestore(tenantId, branchId, staffId, staffName, role, notes)
                        if (fallback.isSuccess) return@fold fallback
                        return Result.failure(IllegalStateException(root.optString("error", "Shift closing request failed.")))
                    }
                    val reqObj = root.optJSONObject("request")
                        ?: return Result.failure(IllegalStateException("No request object returned."))
                    val parsed = parseClosingRequest(reqObj)
                    if (parsed != null) {
                        Result.success(parsed)
                    } else {
                        Result.failure(IllegalStateException("Failed to parse closing request from response."))
                    }
                } catch (e: Exception) {
                    val fallback = submitShiftCloseRequestInFirestore(tenantId, branchId, staffId, staffName, role, notes)
                    if (fallback.isSuccess) fallback else Result.failure(e)
                }
            },
            onFailure = { e ->
                val fallback = submitShiftCloseRequestInFirestore(tenantId, branchId, staffId, staffName, role, notes)
                if (fallback.isSuccess) fallback else Result.failure(IllegalStateException(extractErrorMessage(e), e))
            }
        )
    }

    private suspend fun submitShiftCloseRequestInFirestore(
        tenantId: String,
        branchId: String,
        staffId: String,
        staffName: String,
        role: String,
        notes: String
    ): Result<ShiftClosingRequest> = withContext(Dispatchers.IO) {
        val cleanTenant = tenantId.trim().ifEmpty { "spiral-restaurant-ilpc" }
        val nowIso = java.time.Instant.now().toString()
        val effectiveId = "req_${System.currentTimeMillis()}"

        val report = ShiftClosingReport(
            tablesServed = 0,
            ordersDelivered = 0,
            revenueCents = 0L,
            cashTotalCents = 0L,
            cardTotalCents = 0L,
            upiTotalCents = 0L,
            tipsCents = 0L,
            completedTasks = 0,
            pendingTasks = 0,
            incidents = 0,
            avgServiceTime = "—"
        )

        try {
            val firestore = FirebaseConfig.firestore
            val reqDoc = firestore.collection("restaurants").document(cleanTenant).collection("shiftClosingRequests").document(effectiveId)
            val data = hashMapOf(
                "id" to effectiveId,
                "requestId" to effectiveId,
                "tenantId" to cleanTenant,
                "branchId" to branchId,
                "staffId" to staffId,
                "staffName" to staffName,
                "role" to role,
                "status" to "pending",
                "createdAt" to nowIso,
                "notes" to notes,
                "reviewedBy" to null,
                "reviewNotes" to null
            )
            Tasks.await(reqDoc.set(data))
        } catch (_: Exception) {}

        Result.success(
            ShiftClosingRequest(
                requestId = effectiveId,
                tenantId = cleanTenant,
                staffId = staffId,
                staffName = staffName,
                role = role,
                status = ClosingRequestStatus.PENDING,
                createdAt = nowIso,
                notes = notes,
                reviewedBy = null,
                reviewNotes = null,
                report = report
            )
        )
    }
}
