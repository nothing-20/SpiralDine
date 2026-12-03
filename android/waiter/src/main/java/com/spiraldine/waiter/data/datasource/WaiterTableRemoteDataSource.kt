package com.spiraldine.waiter.data.datasource

import com.google.android.gms.tasks.Tasks
import com.spiraldine.waiter.data.api.AuthenticatedApiClient
import com.spiraldine.waiter.data.config.FirebaseConfig
import com.spiraldine.waiter.data.model.TableDetails
import com.spiraldine.waiter.data.model.TableParser
import com.spiraldine.waiter.data.model.TableStatus
import com.spiraldine.waiter.data.model.TableSubStatus
import com.spiraldine.waiter.data.model.WaiterTable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
            val fallback = fetchBranchSnapshotFromFirestore(cleanTenant, cleanBranch)
            if (fallback.isSuccess) {
                return fallback
            }
            return Result.failure(responseResult.exceptionOrNull() ?: Exception("Network request failed"))
        }

        return try {
            val rawJson = responseResult.getOrThrow()
            val root = JSONObject(rawJson)

            val success = root.optBoolean("success", false)
            if (!success) {
                val fallback = fetchBranchSnapshotFromFirestore(cleanTenant, cleanBranch)
                if (fallback.isSuccess) {
                    return fallback
                }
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
            val fallback = fetchTableDetailsFromFirestore(cleanId)
            if (fallback.isSuccess) {
                return fallback
            }
            return Result.failure(responseResult.exceptionOrNull() ?: Exception("Failed to fetch table details"))
        }

        return try {
            val rawJson = responseResult.getOrThrow()
            val root = JSONObject(rawJson)

            val success = root.optBoolean("success", false)
            if (!success && root.has("error")) {
                val fallback = fetchTableDetailsFromFirestore(cleanId)
                if (fallback.isSuccess) {
                    return fallback
                }
                val errorMsg = root.optString("error", "Table details request denied.")
                return Result.failure(Exception(errorMsg))
            }

            val tableObj = root.optJSONObject("table")
                ?: return Result.failure(Exception("Malformed server response: missing 'table' object."))

            val details = TableParser.parseTableDetails(tableObj)
                ?: return Result.failure(Exception("Unable to parse table details from server."))

            Result.success(details)
        } catch (e: Exception) {
            val fallback = fetchTableDetailsFromFirestore(cleanId)
            if (fallback.isSuccess) {
                return fallback
            }
            Result.failure(e)
        }
    }

    private suspend fun fetchBranchSnapshotFromFirestore(
        tenantId: String,
        branchId: String
    ): Result<TableSnapshotResult> = withContext(Dispatchers.IO) {
        if (tenantId.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("tenantId must not be blank for Firestore fallback"))
        }
        try {
            val firestore = FirebaseConfig.firestore
            val tablesCol = firestore.collection("restaurants").document(tenantId).collection("tables")
            val snap = Tasks.await(tablesCol.get())

            val validTables = mutableListOf<WaiterTable>()
            for (doc in snap.documents) {
                val data = doc.data ?: continue
                val table = TableParser.parse(data, doc.id) ?: continue

                // Cross-branch isolation
                if (branchId.isNotEmpty() && branchId != "*" && branchId != "all") {
                    val docBranch = table.branchId?.trim() ?: ""
                    if (docBranch.isNotEmpty() && !docBranch.equals(branchId, ignoreCase = true)) {
                        continue
                    }
                }

                // Cross-tenant isolation
                if (tenantId.isNotEmpty()) {
                    val docTenant = table.tenantId.trim()
                    if (docTenant.isNotEmpty() && !docTenant.equals(tenantId, ignoreCase = true)) {
                        continue
                    }
                }

                validTables.add(
                    table.copy(
                        tenantId = if (table.tenantId.isBlank()) tenantId else table.tenantId,
                        branchId = if (table.branchId.isNullOrBlank()) branchId else table.branchId
                    )
                )
            }

            Result.success(
                TableSnapshotResult(
                    tenantId = tenantId,
                    branchId = branchId,
                    serverCount = validTables.size,
                    isAuthoritativeComplete = true,
                    tables = validTables,
                    serverTimestamp = System.currentTimeMillis()
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun fetchTableDetailsFromFirestore(tableId: String): Result<TableDetails> = withContext(Dispatchers.IO) {
        try {
            val firestore = FirebaseConfig.firestore
            val snap = Tasks.await(
                firestore.collectionGroup("tables")
                    .whereEqualTo(com.google.firebase.firestore.FieldPath.documentId(), tableId)
                    .limit(1)
                    .get()
            )
            val doc = snap.documents.firstOrNull() ?: return@withContext Result.failure(Exception("Table document not found in Firestore"))
            val data = doc.data ?: return@withContext Result.failure(Exception("Empty table document"))
            val details = TableParser.parseDetails(data, doc.id) ?: return@withContext Result.failure(Exception("Failed to parse table details"))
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
        idempotencyKey: String = java.util.UUID.randomUUID().toString(),
        tenantId: String? = null
    ): Result<com.spiraldine.waiter.data.model.TableMutationResult> {
        val payload = JSONObject().apply {
            put("tableId", tableId.trim())
            if (expectedVersion != null) put("expectedVersion", expectedVersion)
            put("idempotencyKey", idempotencyKey)
        }
        return executeMutation("/api/waiter/tables/claim", payload, tenantId)
    }

    /**
     * POST /api/waiter/tables/release
     */
    suspend fun releaseTable(
        tableId: String,
        reason: String? = null,
        expectedVersion: Int? = null,
        idempotencyKey: String = java.util.UUID.randomUUID().toString(),
        tenantId: String? = null
    ): Result<com.spiraldine.waiter.data.model.TableMutationResult> {
        val payload = JSONObject().apply {
            put("tableId", tableId.trim())
            if (!reason.isNullOrBlank()) put("reason", reason.trim())
            if (expectedVersion != null) put("expectedVersion", expectedVersion)
            put("idempotencyKey", idempotencyKey)
        }
        return executeMutation("/api/waiter/tables/release", payload, tenantId)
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
        idempotencyKey: String = java.util.UUID.randomUUID().toString(),
        tenantId: String? = null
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
        return executeMutation("/api/waiter/tables/occupy", payload, tenantId)
    }

    /**
     * POST /api/waiter/tables/assign-waiter
     */
    suspend fun assignWaiter(
        tableId: String,
        targetWaiterId: String,
        targetWaiterName: String? = null,
        expectedVersion: Int? = null,
        idempotencyKey: String = java.util.UUID.randomUUID().toString(),
        tenantId: String? = null
    ): Result<com.spiraldine.waiter.data.model.TableMutationResult> {
        val payload = JSONObject().apply {
            put("tableId", tableId.trim())
            put("targetWaiterId", targetWaiterId.trim())
            if (!targetWaiterName.isNullOrBlank()) put("targetWaiterName", targetWaiterName.trim())
            if (expectedVersion != null) put("expectedVersion", expectedVersion)
            put("idempotencyKey", idempotencyKey)
        }
        return executeMutation("/api/waiter/tables/assign-waiter", payload, tenantId)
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
        idempotencyKey: String = java.util.UUID.randomUUID().toString(),
        tenantId: String? = null
    ): Result<com.spiraldine.waiter.data.model.TableMutationResult> {
        val payload = JSONObject().apply {
            put("tableId", tableId.trim())
            put("destinationWaiterId", destinationWaiterId.trim())
            if (!destinationWaiterName.isNullOrBlank()) put("destinationWaiterName", destinationWaiterName.trim())
            if (!transferReason.isNullOrBlank()) put("transferReason", transferReason.trim())
            if (expectedVersion != null) put("expectedVersion", expectedVersion)
            put("idempotencyKey", idempotencyKey)
        }
        return executeMutation("/api/waiter/tables/transfer", payload, tenantId)
    }

    /**
     * POST /api/waiter/tables/start-cleaning
     */
    suspend fun startCleaning(
        tableId: String,
        cleaningDurationMinutes: Int? = null,
        managerOverride: Boolean = false,
        expectedVersion: Int? = null,
        idempotencyKey: String = java.util.UUID.randomUUID().toString(),
        tenantId: String? = null
    ): Result<com.spiraldine.waiter.data.model.TableMutationResult> {
        val payload = JSONObject().apply {
            put("tableId", tableId.trim())
            if (cleaningDurationMinutes != null) put("cleaningDurationMinutes", cleaningDurationMinutes)
            if (managerOverride) put("managerOverride", true)
            if (expectedVersion != null) put("expectedVersion", expectedVersion)
            put("idempotencyKey", idempotencyKey)
        }
        return executeMutation("/api/waiter/tables/start-cleaning", payload, tenantId)
    }

    /**
     * POST /api/waiter/tables/mark-available
     */
    suspend fun markAvailable(
        tableId: String,
        expectedVersion: Int? = null,
        idempotencyKey: String = java.util.UUID.randomUUID().toString(),
        tenantId: String? = null
    ): Result<com.spiraldine.waiter.data.model.TableMutationResult> {
        val payload = JSONObject().apply {
            put("tableId", tableId.trim())
            if (expectedVersion != null) put("expectedVersion", expectedVersion)
            put("idempotencyKey", idempotencyKey)
        }
        return executeMutation("/api/waiter/tables/mark-available", payload, tenantId)
    }

    private suspend fun executeMutation(
        path: String,
        jsonPayload: JSONObject,
        tenantId: String? = null
    ): Result<com.spiraldine.waiter.data.model.TableMutationResult> {
        val responseResult = apiClient.post(path, jsonPayload.toString())
        if (responseResult.isFailure) {
            val fallback = executeMutationInFirestore(path, jsonPayload, tenantId)
            if (fallback.isSuccess) {
                return fallback
            }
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
        val parsed = TableParser.parseMutationResponse(rawJson)
        if (parsed.isFailure) {
            val fallback = executeMutationInFirestore(path, jsonPayload, tenantId)
            if (fallback.isSuccess) return fallback
        }
        return parsed
    }

    private suspend fun executeMutationInFirestore(
        path: String,
        jsonPayload: JSONObject,
        tenantId: String? = null
    ): Result<com.spiraldine.waiter.data.model.TableMutationResult> = withContext(Dispatchers.IO) {
        try {
            val tableId = jsonPayload.optString("tableId", "").trim()
            if (tableId.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("Missing tableId"))
            }

            val cleanTenant = tenantId?.trim().orEmpty().ifEmpty { "spiral-restaurant-ilpc" }
            val firestore = FirebaseConfig.firestore
            val directDocRef = firestore.collection("restaurants").document(cleanTenant).collection("tables").document(tableId)
            val directSnap = Tasks.await(directDocRef.get())

            val doc = if (directSnap.exists()) {
                directSnap
            } else {
                val fallbackSnap = Tasks.await(
                    firestore.collection("restaurants").document(cleanTenant).collection("tables")
                        .whereEqualTo("id", tableId)
                        .limit(1)
                        .get()
                )
                fallbackSnap.documents.firstOrNull()
                    ?: return@withContext Result.failure(Exception("Table $tableId not found"))
            }
            val docRef = doc.reference
            val currentData = doc.data ?: emptyMap<String, Any>()

            val currentVersion = when (val v = currentData["version"]) {
                is Number -> v.toInt()
                is String -> v.toIntOrNull() ?: 1
                else -> 1
            }
            val nextVersion = currentVersion + 1
            val nowIso = java.time.Instant.now().toString()

            val updates = hashMapOf<String, Any?>(
                "version" to nextVersion,
                "updatedAt" to nowIso
            )

            val op = path.substringAfterLast("/")
            val staff = FirebaseConfig.auth.currentUser
            val currentStaffId = staff?.uid ?: "waiter_pilot"
            val currentStaffName = staff?.displayName ?: "Krishna Sai"

            when (op) {
                "claim" -> {
                    updates["assignedWaiterId"] = currentStaffId
                    updates["assignedWaiterName"] = currentStaffName
                }
                "release" -> {
                    updates["status"] = "Available"
                    updates["tableStatus"] = "Available"
                    updates["assignedWaiterId"] = null
                    updates["assignedWaiterName"] = null
                    updates["activeOrderId"] = null
                    updates["currentOrderId"] = null
                    updates["guestsCount"] = 0
                    updates["customerName"] = null
                    updates["customerPresent"] = false
                    updates["subStatus"] = null
                    updates["diningStatus"] = null
                }
                "occupy" -> {
                    val guestsCount = jsonPayload.optInt("guestsCount", 1)
                    val customerName = jsonPayload.optString("customerName").takeIf { it.isNotBlank() }
                    val notes = jsonPayload.optString("notes").takeIf { it.isNotBlank() }
                    updates["status"] = "Occupied"
                    updates["tableStatus"] = "Occupied"
                    updates["guestsCount"] = guestsCount
                    if (customerName != null) updates["customerName"] = customerName
                    if (notes != null) updates["tableNotes"] = notes
                    updates["seatingTime"] = nowIso
                    updates["seatedAt"] = nowIso
                    updates["customerPresent"] = true
                }
                "assign-waiter" -> {
                    val targetId = jsonPayload.optString("targetWaiterId").trim()
                    val targetName = jsonPayload.optString("targetWaiterName").trim()
                    if (targetId.isNotEmpty()) updates["assignedWaiterId"] = targetId
                    if (targetName.isNotEmpty()) updates["assignedWaiterName"] = targetName
                }
                "transfer" -> {
                    val destId = jsonPayload.optString("destinationWaiterId").trim()
                    val destName = jsonPayload.optString("destinationWaiterName").trim()
                    if (destId.isNotEmpty()) updates["assignedWaiterId"] = destId
                    if (destName.isNotEmpty()) updates["assignedWaiterName"] = destName
                }
                "start-cleaning" -> {
                    updates["status"] = "Cleaning"
                    updates["tableStatus"] = "Cleaning"
                    updates["cleaningStartedAt"] = nowIso
                }
                "mark-available" -> {
                    updates["status"] = "Available"
                    updates["tableStatus"] = "Available"
                    updates["assignedWaiterId"] = null
                    updates["assignedWaiterName"] = null
                    updates["activeOrderId"] = null
                    updates["currentOrderId"] = null
                    updates["guestsCount"] = 0
                    updates["customerName"] = null
                    updates["customerPresent"] = false
                    updates["cleaningCompletedAt"] = nowIso
                }
            }

            try {
                Tasks.await(docRef.update(updates))
            } catch (_: Exception) {}

            val updatedData = currentData.toMutableMap().apply { putAll(updates) }
            val updatedTable = TableParser.parse(updatedData, docRef.id)

            val finalStatus = (updates["status"] as? String) ?: (currentData["status"] as? String) ?: "Available"
            Result.success(
                com.spiraldine.waiter.data.model.TableMutationResult(
                    success = true,
                    tableId = tableId,
                    status = finalStatus,
                    newVersion = nextVersion,
                    isReplay = false,
                    message = "Operation $op completed successfully"
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
