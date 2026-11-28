package com.spiraldine.waiter.table

import com.spiraldine.waiter.data.api.AuthenticatedApiClient
import com.spiraldine.waiter.data.model.TableStatus
import com.spiraldine.waiter.data.repository.TableRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TableRepositoryTest {

    private class MockApiClient(
        private val responseHandler: (String) -> Result<String>
    ) : AuthenticatedApiClient() {
        override suspend fun get(path: String): Result<String> {
            return responseHandler(path)
        }
    }

    @Test
    fun testTableRepositoryStateStartsEmpty() {
        val repo = TableRepository()
        assertTrue(repo.cachedTables.value.isEmpty())
    }

    @Test
    fun testTableRepositoryClearCacheResetsState() {
        val repo = TableRepository()
        repo.clearCache()
        assertTrue(repo.cachedTables.value.isEmpty())
    }

    @Test
    fun testFetchBranchTablesSuccessUpdatesCache() = runBlocking {
        val mockJson = """
            {
                "success": true,
                "tenantId": "t1",
                "branchId": "b1",
                "count": 2,
                "tables": [
                    {
                        "id": "t_01",
                        "tableNumber": "1",
                        "branchId": "b1",
                        "seatingCapacity": 4,
                        "status": "Available"
                    },
                    {
                        "id": "t_02",
                        "tableNumber": "2",
                        "branchId": "b1",
                        "seatingCapacity": 2,
                        "status": "Occupied",
                        "hasActiveOrder": true
                    }
                ]
            }
        """.trimIndent()

        val mockClient = MockApiClient { path ->
            assertTrue(path.contains("/api/waiter/tables?branchId=b1"))
            Result.success(mockJson)
        }

        val repo = TableRepository(apiClient = mockClient)
        val result = repo.fetchBranchTables("b1")

        assertTrue(result.isSuccess)
        val tables = result.getOrThrow()
        assertEquals(2, tables.size)
        assertEquals("t_01", tables[0].id)
        assertEquals(TableStatus.AVAILABLE, tables[0].status)
        assertEquals("t_02", tables[1].id)
        assertEquals(TableStatus.OCCUPIED, tables[1].status)
        assertTrue(tables[1].hasActiveOrder)

        // Verify cached state flow updated
        assertEquals(2, repo.cachedTables.value.size)
    }

    @Test
    fun testFetchBranchTablesNetworkErrorReturnsFailure() = runBlocking {
        val mockClient = MockApiClient { _ ->
            Result.failure(Exception("Connection timeout"))
        }

        val repo = TableRepository(apiClient = mockClient)
        val result = repo.fetchBranchTables("b1")

        assertTrue(result.isFailure)
        assertEquals("Connection timeout", result.exceptionOrNull()?.message)
        assertTrue(repo.cachedTables.value.isEmpty())
    }

    @Test
    fun testFetchBranchTablesServerErrorReturnsFailure() = runBlocking {
        val errorJson = """
            {
                "error": "Forbidden: User is not assigned to the requested branch.",
                "code": "BRANCH_ACCESS_DENIED",
                "statusCode": 403
            }
        """.trimIndent()

        val mockClient = MockApiClient { _ ->
            Result.success(errorJson)
        }

        val repo = TableRepository(apiClient = mockClient)
        val result = repo.fetchBranchTables("b_foreign")

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("BRANCH_ACCESS_DENIED") == true ||
                result.exceptionOrNull()?.message?.contains("Forbidden") == true)
    }

    @Test
    fun testFetchTableDetailsSuccess() = runBlocking {
        val detailsJson = """
            {
                "success": true,
                "table": {
                    "tableId": "t_99",
                    "tableNumber": "99",
                    "tenantId": "t1",
                    "branchId": "b1",
                    "floor": "Ground",
                    "section": "Patio",
                    "seatingCapacity": 4,
                    "status": "Occupied",
                    "subStatus": "dining",
                    "customerName": "John Doe",
                    "customerPhone": "+91 99999 88888",
                    "activeOrderId": "ord_123",
                    "currentOrderTotal": 750.00,
                    "guestsCount": 2,
                    "assignedWaiterId": "w_1"
                }
            }
        """.trimIndent()

        val mockClient = MockApiClient { path ->
            assertTrue(path.contains("/api/waiter/tables/details?tableId=t_99"))
            Result.success(detailsJson)
        }

        val repo = TableRepository(apiClient = mockClient)
        val result = repo.fetchTableDetails("t_99")

        assertTrue(result.isSuccess)
        val details = result.getOrThrow()
        assertEquals("t_99", details.tableId)
        assertEquals("John Doe", details.customerName)
        assertEquals("+91 99999 88888", details.customerPhone)
        assertEquals(750.00, details.currentOrderTotal, 0.001)
        assertEquals(TableStatus.OCCUPIED, details.status)
    }

    @Test
    fun testFetchTableDetailsNotFoundReturnsFailure() = runBlocking {
        val errorJson = """
            {
                "error": "Table 't_missing' not found in restaurant.",
                "code": "TABLE_NOT_FOUND",
                "statusCode": 404
            }
        """.trimIndent()

        val mockClient = MockApiClient { _ ->
            Result.success(errorJson)
        }

        val repo = TableRepository(apiClient = mockClient)
        val result = repo.fetchTableDetails("t_missing")

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("not found") == true)
    }
}
