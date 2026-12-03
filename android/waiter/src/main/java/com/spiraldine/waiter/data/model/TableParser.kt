package com.spiraldine.waiter.data.model

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

/**
 * Defensive Fail-Closed JSON Parser for Table data.
 * Implements Phase 1.4 specifications:
 * - Unknown statuses NEVER default to AVAILABLE -> TableStatus.UNKNOWN
 * - Invalid/negative capacity normalizes to 0 with isCapacityUnverified = true
 * - Branch membership is NEVER inferred if absent in server response
 * - Archived tables are purged (return null)
 * - Zero uncaught exceptions on malformed server payloads
 */
object TableParser {

    fun parseTablesList(jsonArray: JSONArray): List<WaiterTable> {
        val list = mutableListOf<WaiterTable>()
        for (i in 0 until jsonArray.length()) {
            val obj = jsonArray.optJSONObject(i) ?: continue
            val table = parseTable(obj)
            if (table != null) {
                list.add(table)
            }
        }
        return list
    }

    fun parseTable(obj: JSONObject): WaiterTable? {
        val map = mutableMapOf<String, Any?>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            map[key] = obj.opt(key)
        }
        val id = obj.optString("id", "").trim()
        return parse(map, id)
    }

    fun parse(data: Map<String, Any?>, docId: String): WaiterTable? {
        val isActive = data["isActive"] as? Boolean ?: true
        val isArchived = (data["isArchived"] as? Boolean) ?: (data["archived"] as? Boolean) ?: false
        if (!isActive || isArchived) {
            return null // Purged from active dining grid
        }

        val id = docId.trim().ifEmpty { (data["id"] as? String)?.trim().orEmpty() }
        if (id.isEmpty()) return null

        val rawTableNum = ((data["tableNumber"] as? String)
            ?: (data["number"] as? String)
            ?: (data["tableName"] as? String)
            ?: (data["name"] as? String))?.trim().orEmpty()

        val isTableNumUnverified = rawTableNum.isEmpty()
        val tableNumber = if (isTableNumUnverified) "T-${id.takeLast(4)}" else rawTableNum

        val tenantId = ((data["tenantId"] as? String) ?: (data["restaurantId"] as? String))?.trim().orEmpty()

        val rawBranch = (data["branchId"] as? String)?.trim()
        val branchId = if (rawBranch.isNullOrEmpty() || rawBranch == "null") null else rawBranch

        val rawCap = when (val c = data["seatingCapacity"] ?: data["capacity"]) {
            is Number -> c.toInt()
            is String -> c.toIntOrNull() ?: -1
            else -> -1
        }
        val isCapUnverified = rawCap <= 0
        val seatingCapacity = if (isCapUnverified) 0 else rawCap

        val rawStatus = ((data["status"] as? String) ?: (data["tableStatus"] as? String))?.trim().orEmpty()
        var status = TableStatus.fromRaw(rawStatus)

        val rawSubStatus = ((data["subStatus"] as? String) ?: (data["diningStatus"] as? String))?.trim().orEmpty()
        val subStatus = TableSubStatus.fromRaw(rawSubStatus)

        val assignedWaiterId = (data["assignedWaiterId"] as? String)?.trim()?.ifEmpty { null }
        val assignedWaiterName = (data["assignedWaiterName"] as? String)?.trim()?.ifEmpty { null }

        val rawActiveOrderId = ((data["activeOrderId"] as? String) ?: (data["currentOrderId"] as? String))?.trim()?.ifEmpty { null }
        val rawSessionId = (data["sessionId"] as? String)?.trim()?.ifEmpty { null }
        val hasActiveOrder = (data["hasActiveOrder"] as? Boolean) == true || !rawActiveOrderId.isNullOrBlank()

        if (status == TableStatus.AVAILABLE && (hasActiveOrder || subStatus in setOf(
                TableSubStatus.SEATED,
                TableSubStatus.ORDERED,
                TableSubStatus.DINING,
                TableSubStatus.BILL_REQUESTED
            ))
        ) {
            status = TableStatus.OCCUPIED
        }

        val lastResetResult = parseTimestamp(
            data["lastResetAt"] ?: data["cleaningCompletedAt"] ?: data["billPaidAt"] ?: data["availableSince"]
        )

        val guestsCount = when (val g = data["guestsCount"]) {
            is Number -> g.toInt().coerceAtLeast(0)
            is String -> (g.toIntOrNull() ?: 0).coerceAtLeast(0)
            else -> 0
        }

        val timeResult = parseTimestamp(data["seatingTime"] ?: data["seatedAt"] ?: data["occupiedAt"])
        val (version, isVersionUnverified) = when (val rawVersion = data["version"]) {
            is Number -> {
                val v = rawVersion.toInt()
                if (v >= 1) Pair(v, false) else Pair(0, true)
            }
            is String -> {
                val v = rawVersion.toIntOrNull()
                if (v != null && v >= 1) Pair(v, false) else Pair(0, true)
            }
            null -> Pair(1, true) // Legacy-data compatibility for display, but flagged unverified for mutations
            else -> Pair(0, true) // Malformed, negative, or unparseable version
        }

        return WaiterTable(
            id = id,
            tableNumber = tableNumber,
            isTableNumberUnverified = isTableNumUnverified,
            tenantId = tenantId,
            branchId = branchId,
            floor = (data["floor"] as? String)?.trim()?.ifEmpty { "Main Floor" } ?: "Main Floor",
            section = (data["section"] as? String)?.trim()?.ifEmpty { "General" } ?: "General",
            seatingCapacity = seatingCapacity,
            isCapacityUnverified = isCapUnverified,
            status = status,
            rawStatusString = rawStatus,
            subStatus = subStatus,
            assignedWaiterId = assignedWaiterId,
            assignedWaiterName = assignedWaiterName,
            hasActiveOrder = hasActiveOrder,
            guestsCount = guestsCount,
            seatingTimeMillis = timeResult.millis,
            isSeatingTimeUnverified = timeResult.isUnverified,
            qrCodeUrl = (data["qrCodeUrl"] as? String)?.trim()?.ifEmpty { null },
            isActive = isActive,
            isArchived = isArchived,
            version = version,
            isVersionUnverified = isVersionUnverified,
            sessionId = rawSessionId,
            lastResetAtMillis = lastResetResult.millis
        )
    }

    fun parseTableDetails(obj: JSONObject): TableDetails? {
        val map = mutableMapOf<String, Any?>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            map[key] = obj.opt(key)
        }
        val tableId = (obj.optString("tableId").ifBlank { obj.optString("id") }).trim()
        return parseDetails(map, tableId)
    }

    fun parseDetails(data: Map<String, Any?>, id: String): TableDetails? {
        val tableId = id.trim().ifEmpty { ((data["tableId"] as? String) ?: (data["id"] as? String))?.trim().orEmpty() }
        if (tableId.isEmpty()) return null

        val tableNumber = ((data["tableNumber"] as? String)
            ?: (data["number"] as? String)
            ?: "Table ${tableId.takeLast(4)}").trim()

        val tenantId = ((data["tenantId"] as? String) ?: "").trim()
        val rawBranch = (data["branchId"] as? String)?.trim()
        val branchId = if (rawBranch.isNullOrEmpty() || rawBranch == "null") null else rawBranch

        val rawCap = when (val c = data["seatingCapacity"] ?: data["capacity"]) {
            is Number -> c.toInt().coerceAtLeast(0)
            is String -> (c.toIntOrNull() ?: 0).coerceAtLeast(0)
            else -> 0
        }

        val status = TableStatus.fromRaw((data["status"] as? String) ?: (data["tableStatus"] as? String))
        val subStatus = TableSubStatus.fromRaw((data["subStatus"] as? String) ?: (data["diningStatus"] as? String))

        val customerName = (data["customerName"] as? String)?.trim()?.ifEmpty { null }
        val customerPhone = (data["customerPhone"] as? String)?.trim()?.ifEmpty { null }
        val activeOrderId = (data["activeOrderId"] as? String)?.trim()?.ifEmpty { null }
        val currentOrderTotal = when (val t = data["currentOrderTotal"]) {
            is Number -> t.toDouble()
            is String -> t.toDoubleOrNull() ?: 0.0
            else -> 0.0
        }
        val guestsCount = when (val g = data["guestsCount"]) {
            is Number -> g.toInt().coerceAtLeast(0)
            is String -> (g.toIntOrNull() ?: 0).coerceAtLeast(0)
            else -> 0
        }

        val timeResult = parseTimestamp(data["seatingTime"] ?: data["seatedAt"])
        val assignedWaiterId = (data["assignedWaiterId"] as? String)?.trim()?.ifEmpty { null }
        val assignedWaiterName = (data["assignedWaiterName"] as? String)?.trim()?.ifEmpty { null }
        val notes = ((data["notes"] as? String) ?: (data["tableNotes"] as? String))?.trim()?.ifEmpty { null }
        val version = when (val v = data["version"]) {
            is Number -> v.toInt()
            is String -> v.toIntOrNull() ?: 1
            else -> 1
        }

        return TableDetails(
            tableId = tableId,
            tableNumber = tableNumber,
            tenantId = tenantId,
            branchId = branchId,
            floor = (data["floor"] as? String)?.trim()?.ifEmpty { "Main Floor" } ?: "Main Floor",
            section = (data["section"] as? String)?.trim()?.ifEmpty { "General" } ?: "General",
            seatingCapacity = rawCap,
            status = status,
            subStatus = subStatus,
            customerName = customerName,
            customerPhone = customerPhone,
            activeOrderId = activeOrderId,
            currentOrderTotal = currentOrderTotal,
            guestsCount = guestsCount,
            seatingTimeMillis = timeResult.millis,
            assignedWaiterId = assignedWaiterId,
            assignedWaiterName = assignedWaiterName,
            notes = notes,
            version = version
        )
    }

    /**
     * Parses the standardized table mutation JSON response.
     */
    fun parseMutationResponse(rawJson: String): Result<TableMutationResult> {
        return try {
            val root = JSONObject(rawJson)
            val success = root.optBoolean("success", false)
            if (!success) {
                val errorMsg = root.optString("error", "Table mutation failed.")
                val code = root.optString("code", "MUTATION_ERROR")
                val statusCode = root.optInt("statusCode", 400)
                return Result.failure(TableMutationException(code, statusCode, errorMsg))
            }
            val tableId = root.optString("tableId", "")
            val status = root.optString("status", "")
            val version = root.optInt("version", 1)
            val isReplay = root.optBoolean("isReplay", false)
            val sessionId = if (root.has("sessionId")) root.optString("sessionId") else null
            val message = if (root.has("message")) root.optString("message") else null

            Result.success(
                TableMutationResult(
                    success = true,
                    tableId = tableId,
                    status = status,
                    newVersion = version,
                    isReplay = isReplay,
                    sessionId = sessionId,
                    message = message
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parseTimestamp(raw: Any?): TimestampResult {
        if (raw == null || raw == JSONObject.NULL) return TimestampResult(null, false)
        if (raw is Number) return TimestampResult(raw.toLong(), false)
        if (raw is String) {
            val str = raw.trim()
            if (str.isEmpty() || str == "null") return TimestampResult(null, false)
            return try {
                TimestampResult(Instant.parse(str).toEpochMilli(), false)
            } catch (_: Exception) {
                try {
                    val numeric = str.toLong()
                    TimestampResult(numeric, false)
                } catch (_: Exception) {
                    TimestampResult(null, true)
                }
            }
        }
        return TimestampResult(null, true)
    }

    data class TimestampResult(val millis: Long?, val isUnverified: Boolean)
}
