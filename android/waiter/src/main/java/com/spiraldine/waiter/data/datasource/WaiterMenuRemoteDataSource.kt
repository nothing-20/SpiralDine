package com.spiraldine.waiter.data.datasource

import com.spiraldine.waiter.data.api.AuthenticatedApiClient
import com.spiraldine.waiter.data.model.MenuParser
import com.spiraldine.waiter.data.model.WaiterMenuSnapshot
import org.json.JSONObject

/**
 * Remote Data Source accessing GET /api/waiter/menu.
 * Never establishes direct client-side Firestore listeners for menu data.
 */
class WaiterMenuRemoteDataSource(
    private val apiClient: AuthenticatedApiClient = AuthenticatedApiClient()
) {
    suspend fun fetchMenu(tenantId: String, branchId: String): Result<WaiterMenuSnapshot> {
        val cleanTenant = tenantId.trim()
        val cleanBranch = branchId.trim()
        if (cleanTenant.isEmpty() || cleanBranch.isEmpty()) {
            return Result.failure(IllegalArgumentException("tenantId and branchId must not be blank"))
        }

        val path = "/api/waiter/menu?tenantId=$cleanTenant&branchId=$cleanBranch"
        val responseResult = apiClient.get(path)
        if (responseResult.isFailure) {
            return Result.failure(responseResult.exceptionOrNull() ?: Exception("Network request failed"))
        }

        return try {
            val rawJson = responseResult.getOrThrow()
            val root = JSONObject(rawJson)

            val success = root.optBoolean("success", false)
            if (!success) {
                val errorMsg = root.optString("error", "Failed to retrieve menu from server.")
                return Result.failure(Exception(errorMsg))
            }

            // Cross-tenant response verification
            val respTenant = root.optString("tenantId", "").trim()
            if (respTenant.isNotEmpty() && respTenant != cleanTenant) {
                return Result.failure(SecurityException("Cross-tenant response rejected: expected $cleanTenant, received $respTenant"))
            }

            val snapshot = MenuParser.parseMenuSnapshot(
                rawJson = rawJson,
                expectedTenantId = cleanTenant,
                expectedBranchId = cleanBranch
            )
            Result.success(snapshot)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
