package com.spiraldine.waiter.data.repository

import com.spiraldine.waiter.data.api.AuthenticatedApiClient
import com.spiraldine.waiter.data.model.TableDetails
import com.spiraldine.waiter.data.model.TableParser
import com.spiraldine.waiter.data.model.WaiterTable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/**
 * Secure Table Repository for the Android Waiter application.
 *
 * Architectural Invariants:
 * 1. Zero Direct Firestore Reads on /tables: Communicates strictly via authenticated serverless endpoints.
 * 2. Server-Side Branch Isolation: Passes authenticated branch context; backend verifies staff assignment.
 * 3. Stripped PII Protection: General floor plan table listing receives structural fields only.
 * 4. Zero Direct Firestore Writes: All mutations are deferred until backend mutation contracts are deployed.
 */
class TableRepository(
    private val apiClient: AuthenticatedApiClient = AuthenticatedApiClient()
) {
    private val _cachedTables = MutableStateFlow<List<WaiterTable>>(emptyList())
    val cachedTables: StateFlow<List<WaiterTable>> = _cachedTables.asStateFlow()

    /**
     * Fetches branch-scoped structural tables from the secure backend.
     * GET /api/waiter/tables?branchId={branchId}
     */
    suspend fun fetchBranchTables(branchId: String): Result<List<WaiterTable>> {
        val cleanBranch = branchId.trim()
        val path = "/api/waiter/tables?branchId=$cleanBranch"

        val responseResult = apiClient.get(path)
        if (responseResult.isFailure) {
            return Result.failure(responseResult.exceptionOrNull() ?: Exception("Failed to fetch tables"))
        }

        return try {
            val rawJson = responseResult.getOrThrow()
            val root = JSONObject(rawJson)

            val success = root.optBoolean("success", false)
            if (!success && root.has("error")) {
                val errorMsg = root.optString("error", "Failed to retrieve tables from server.")
                return Result.failure(Exception(errorMsg))
            }

            val tablesArray = root.optJSONArray("tables") ?: org.json.JSONArray()
            val tables = TableParser.parseTablesList(tablesArray)

            _cachedTables.value = tables
            Result.success(tables)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Fetches sensitive operational details for a specific table.
     * GET /api/waiter/tables/details?tableId={tableId}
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

    fun clearCache() {
        _cachedTables.value = emptyList()
    }
}
