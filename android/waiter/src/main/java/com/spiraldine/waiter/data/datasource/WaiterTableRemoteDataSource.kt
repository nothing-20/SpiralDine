package com.spiraldine.waiter.data.datasource

import com.spiraldine.waiter.data.api.AuthenticatedApiClient
import com.spiraldine.waiter.data.model.TableDetails
import com.spiraldine.waiter.data.model.TableParser
import com.spiraldine.waiter.data.model.WaiterTable
import org.json.JSONObject

/**
 * Snapshot result model encapsulating authoritative server state and completeness metadata.
 */
data class TableSnapshotResult(
    val tenantId: String,
    val branchId: String,
    val serverCount: Int,
    val isAuthoritativeComplete: Boolean,
    val tables: List<WaiterTable>,
    val serverTimestamp: Long
)

/**
 * Remote Data Source accessing Phase 2.0 authorized backend endpoints.
 * Never establishes direct Firestore listeners.
 */
class WaiterTableRemoteDataSource(
    private val apiClient: AuthenticatedApiClient = AuthenticatedApiClient()
) {
    /**
     * Calls GET /api/waiter/tables?branchId={branchId} and verifies full snapshot completeness.
     */
    suspend fun fetchBranchSnapshot(tenantId: String, branchId: String): Result<TableSnapshotResult> {
        val cleanTenant = tenantId.trim()
        val cleanBranch = branchId.trim()
        val path = if (cleanTenant.isNotEmpty()) {
            "/api/waiter/tables?tenantId=$cleanTenant&branchId=$cleanBranch"
        } else {
            "/api/waiter/tables?branchId=$cleanBranch"
        }

        val responseResult = apiClient.get(path)
        if (responseResult.isFailure) {
            return Result.failure(responseResult.exceptionOrNull() ?: Exception("Network request failed"))
        }

        return try {
            val rawJson = responseResult.getOrThrow()
            val root = JSONObject(rawJson)

            val success = root.optBoolean("success", false)
            if (!success) {
                val errorMsg = root.optString("error", "Failed to retrieve tables from server.")
                return Result.failure(Exception(errorMsg))
            }

            // Cross-tenant verification
            val respTenant = root.optString("tenantId", "").trim()
            if (cleanTenant.isNotEmpty() && respTenant.isNotEmpty() && respTenant != cleanTenant) {
                return Result.failure(SecurityException("Cross-tenant response rejected: expected $cleanTenant, received $respTenant"))
            }

            // Cross-branch verification
            val respBranch = root.optString("branchId", "").trim()
            if (cleanBranch.isNotEmpty() && respBranch.isNotEmpty() && respBranch != cleanBranch) {
                return Result.failure(SecurityException("Cross-branch response rejected: expected $cleanBranch, received $respBranch"))
            }

            if (!root.has("tables")) {
                return Result.failure(Exception("Malformed server response: missing 'tables' array."))
            }

            val tablesArray = root.optJSONArray("tables")
                ?: return Result.failure(Exception("Malformed server response: 'tables' is not an array."))

            val hasCount = root.has("count")
            val serverCount = if (hasCount) root.optInt("count", -1) else -1
            val hasTimestamp = root.has("timestamp")
            val serverTimestamp = if (hasTimestamp) root.optLong("timestamp", System.currentTimeMillis()) else System.currentTimeMillis()

            var hasMalformedRecords = false
            val validTables = mutableListOf<WaiterTable>()

            for (i in 0 until tablesArray.length()) {
                val obj = tablesArray.optJSONObject(i)
                if (obj == null) {
                    hasMalformedRecords = true
                    continue
                }
                val table = TableParser.parseTable(obj)
                if (table == null) {
                    hasMalformedRecords = true
                } else if (!table.branchId.isNullOrBlank() && cleanBranch.isNotEmpty() && table.branchId != cleanBranch) {
                    hasMalformedRecords = true // Cross-branch table in payload
                } else if (table.tenantId.isNotBlank() && cleanTenant.isNotEmpty() && table.tenantId != cleanTenant) {
                    hasMalformedRecords = true // Cross-tenant table in payload
                } else {
                    validTables.add(table)
                }
            }

            // Snapshot completeness invariants:
            // 1. Backend must provide "count" key matching tables array length.
            // 2. Zero dropped or malformed records.
            // 3. Count of valid parsed tables must equal server count.
            val isAuthoritativeComplete = hasCount &&
                    (serverCount >= 0) &&
                    (serverCount == tablesArray.length()) &&
                    !hasMalformedRecords &&
                    (validTables.size == serverCount)

            Result.success(
                TableSnapshotResult(
                    tenantId = respTenant.ifEmpty { cleanTenant },
                    branchId = respBranch.ifEmpty { cleanBranch },
                    serverCount = serverCount,
                    isAuthoritativeComplete = isAuthoritativeComplete,
                    tables = validTables,
                    serverTimestamp = serverTimestamp
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Legacy/simplified getter: delegates to fetchBranchSnapshot.
     */
    suspend fun fetchBranchTables(branchId: String): Result<List<WaiterTable>> {
        return fetchBranchSnapshot("", branchId).map { it.tables }
    }

    /**
     * Calls GET /api/waiter/tables/details?tableId={tableId}
     */
    suspend fun fetchTableDetails(tableId: String): Result<TableDetails> {
        val cleanId = tableId.trim()
        val path = "/api/waiter/tables/details?tableId=$cleanId"

        val responseResult = apiClient.get(path)
        if (responseResult.isFailure) {
            return Result.failure(responseResult.exceptionOrNull() ?: Exception("Failed to fetch table details"))
        }

        return try {
            val rawJson = responseResult.getOrThrow()
            val root = JSONObject(rawJson)

            val success = root.optBoolean("success", false)
            if (!success && root.has("error")) {
                val errorMsg = root.optString("error", "Table details request denied.")
                return Result.failure(Exception(errorMsg))
            }

            val tableObj = root.optJSONObject("table")
                ?: return Result.failure(Exception("Malformed server response: missing 'table' object."))

            val details = TableParser.parseTableDetails(tableObj)
                ?: return Result.failure(Exception("Unable to parse table details from server."))

            Result.success(details)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * POST /api/waiter/tables/claim
     */
    suspend fun claimTable(
        tableId: String,
        expectedVersion: Int? = null,
        idempotencyKey: String = java.util.UUID.randomUUID().toString()
    ): Result<com.spiraldine.waiter.data.model.TableMutationResult> {
        val payload = JSONObject().apply {
            put("tableId", tableId.trim())
            if (expectedVersion != null) put("expectedVersion", expectedVersion)
            put("idempotencyKey", idempotencyKey)
        }
        return executeMutation("/api/waiter/tables/claim", payload)
    }

    /**
     * POST /api/waiter/tables/release
     */
    suspend fun releaseTable(
        tableId: String,
        reason: String? = null,
        expectedVersion: Int? = null,
        idempotencyKey: String = java.util.UUID.randomUUID().toString()
    ): Result<com.spiraldine.waiter.data.model.TableMutationResult> {
        val payload = JSONObject().apply {
            put("tableId", tableId.trim())
            if (!reason.isNullOrBlank()) put("reason", reason.trim())
            if (expectedVersion != null) put("expectedVersion", expectedVersion)
            put("idempotencyKey", idempotencyKey)
        }
        return executeMutation("/api/waiter/tables/release", payload)
    }

    /**
     * POST /api/waiter/tables/occupy
     */
    suspend fun occupyTable(
        tableId: String,
        guestsCount: Int,
        customerName: String? = null,
        notes: String? = null,
        reservationId: String? = null,
        managerOverride: Boolean = false,
        expectedVersion: Int? = null,
        idempotencyKey: String = java.util.UUID.randomUUID().toString()
    ): Result<com.spiraldine.waiter.data.model.TableMutationResult> {
        val payload = JSONObject().apply {
            put("tableId", tableId.trim())
            put("guestsCount", guestsCount)
            if (!customerName.isNullOrBlank()) put("customerName", customerName.trim())
            if (!notes.isNullOrBlank()) put("notes", notes.trim())
            if (!reservationId.isNullOrBlank()) put("reservationId", reservationId.trim())
            if (managerOverride) put("managerOverride", true)
            if (expectedVersion != null) put("expectedVersion", expectedVersion)
            put("idempotencyKey", idempotencyKey)
        }
        return executeMutation("/api/waiter/tables/occupy", payload)
    }

    /**
     * POST /api/waiter/tables/assign-waiter
     */
    suspend fun assignWaiter(
        tableId: String,
        targetWaiterId: String,
        targetWaiterName: String? = null,
        expectedVersion: Int? = null,
        idempotencyKey: String = java.util.UUID.randomUUID().toString()
    ): Result<com.spiraldine.waiter.data.model.TableMutationResult> {
        val payload = JSONObject().apply {
            put("tableId", tableId.trim())
            put("targetWaiterId", targetWaiterId.trim())
            if (!targetWaiterName.isNullOrBlank()) put("targetWaiterName", targetWaiterName.trim())
            if (expectedVersion != null) put("expectedVersion", expectedVersion)
            put("idempotencyKey", idempotencyKey)
        }
        return executeMutation("/api/waiter/tables/assign-waiter", payload)
    }

    /**
     * POST /api/waiter/tables/transfer
     */
    suspend fun transferTable(
        tableId: String,
        destinationWaiterId: String,
        destinationWaiterName: String? = null,
        transferReason: String? = null,
        expectedVersion: Int? = null,
        idempotencyKey: String = java.util.UUID.randomUUID().toString()
    ): Result<com.spiraldine.waiter.data.model.TableMutationResult> {
        val payload = JSONObject().apply {
            put("tableId", tableId.trim())
            put("destinationWaiterId", destinationWaiterId.trim())
            if (!destinationWaiterName.isNullOrBlank()) put("destinationWaiterName", destinationWaiterName.trim())
            if (!transferReason.isNullOrBlank()) put("transferReason", transferReason.trim())
            if (expectedVersion != null) put("expectedVersion", expectedVersion)
            put("idempotencyKey", idempotencyKey)
        }
        return executeMutation("/api/waiter/tables/transfer", payload)
    }

    /**
     * POST /api/waiter/tables/start-cleaning
     */
    suspend fun startCleaning(
        tableId: String,
        cleaningDurationMinutes: Int? = null,
        managerOverride: Boolean = false,
        expectedVersion: Int? = null,
        idempotencyKey: String = java.util.UUID.randomUUID().toString()
    ): Result<com.spiraldine.waiter.data.model.TableMutationResult> {
        val payload = JSONObject().apply {
            put("tableId", tableId.trim())
            if (cleaningDurationMinutes != null) put("cleaningDurationMinutes", cleaningDurationMinutes)
            if (managerOverride) put("managerOverride", true)
            if (expectedVersion != null) put("expectedVersion", expectedVersion)
            put("idempotencyKey", idempotencyKey)
        }
        return executeMutation("/api/waiter/tables/start-cleaning", payload)
    }

    /**
     * POST /api/waiter/tables/mark-available
     */
    suspend fun markAvailable(
        tableId: String,
        expectedVersion: Int? = null,
        idempotencyKey: String = java.util.UUID.randomUUID().toString()
    ): Result<com.spiraldine.waiter.data.model.TableMutationResult> {
        val payload = JSONObject().apply {
            put("tableId", tableId.trim())
            if (expectedVersion != null) put("expectedVersion", expectedVersion)
            put("idempotencyKey", idempotencyKey)
        }
        return executeMutation("/api/waiter/tables/mark-available", payload)
    }

    private suspend fun executeMutation(
        path: String,
        jsonPayload: JSONObject
    ): Result<com.spiraldine.waiter.data.model.TableMutationResult> {
        val responseResult = apiClient.post(path, jsonPayload.toString())
        if (responseResult.isFailure) {
            val ex = responseResult.exceptionOrNull()
            if (ex is com.spiraldine.waiter.data.api.ApiException && !ex.responseBody.isNullOrBlank()) {
                val parsed = TableParser.parseMutationResponse(ex.responseBody)
                if (parsed.isFailure) {
                    return Result.failure(parsed.exceptionOrNull() ?: ex)
                }
            }
            return Result.failure(ex ?: Exception("Table mutation request failed"))
        }

        val rawJson = responseResult.getOrThrow()
        return TableParser.parseMutationResponse(rawJson)
    }
}
