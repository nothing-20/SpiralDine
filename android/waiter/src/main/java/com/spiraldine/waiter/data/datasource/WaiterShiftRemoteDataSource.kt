package com.spiraldine.waiter.data.datasource

import com.spiraldine.waiter.data.api.ApiException
import com.spiraldine.waiter.data.api.AuthenticatedApiClient
import com.spiraldine.waiter.data.model.ClosingRequestStatus
import com.spiraldine.waiter.data.model.ShiftBreak
import com.spiraldine.waiter.data.model.ShiftClosingReport
import com.spiraldine.waiter.data.model.ShiftClosingRequest
import com.spiraldine.waiter.data.model.ShiftColleague
import com.spiraldine.waiter.data.model.ShiftStatus
import com.spiraldine.waiter.data.model.ShiftStatusResponse
import com.spiraldine.waiter.data.model.TableHandoverItem
import com.spiraldine.waiter.data.model.WaiterShift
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

        return WaiterShift(
            shiftId = id,
            tenantId = json.optString("tenantId"),
            branchId = json.optString("branchId"),
            staffId = json.optString("staffId"),
            staffName = json.optString("staffName"),
            role = json.optString("role", "waiter"),
            status = ShiftStatus.fromString(json.optString("status", "OPEN")),
            startTime = json.optString("startTime"),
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

        return apiResult.fold(
            onSuccess = { responseText ->
                try {
                    val root = JSONObject(responseText)
                    if (!root.optBoolean("success", true)) {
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
                    Result.failure(e)
                }
            },
            onFailure = { e ->
                Result.failure(IllegalStateException(extractErrorMessage(e), e))
            }
        )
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
        return apiResult.fold(
            onSuccess = { responseText ->
                try {
                    val root = JSONObject(responseText)
                    if (!root.optBoolean("success", true)) {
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
                    Result.failure(e)
                }
            },
            onFailure = { e ->
                Result.failure(IllegalStateException(extractErrorMessage(e), e))
            }
        )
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
        return apiResult.fold(
            onSuccess = { responseText ->
                try {
                    val root = JSONObject(responseText)
                    if (!root.optBoolean("success", true)) {
                        return Result.failure(IllegalStateException(root.optString("error", "Handover action failed.")))
                    }
                    val handoverObj = root.optJSONObject("handover")
                        ?: return Result.failure(IllegalStateException("No handover object returned."))
                    Result.success(parseHandover(handoverObj))
                } catch (e: Exception) {
                    Result.failure(e)
                }
            },
            onFailure = { e ->
                Result.failure(IllegalStateException(extractErrorMessage(e), e))
            }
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
        return apiResult.fold(
            onSuccess = { responseText ->
                try {
                    val root = JSONObject(responseText)
                    if (!root.optBoolean("success", true)) {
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
                    Result.failure(e)
                }
            },
            onFailure = { e ->
                Result.failure(IllegalStateException(extractErrorMessage(e), e))
            }
        )
    }
}
