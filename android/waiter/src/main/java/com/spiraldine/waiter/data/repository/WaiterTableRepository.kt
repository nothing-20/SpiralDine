package com.spiraldine.waiter.data.repository

import com.spiraldine.waiter.data.model.TableDetails
import com.spiraldine.waiter.data.model.TableMutationResult
import com.spiraldine.waiter.data.model.WaiterTable
import kotlinx.coroutines.flow.Flow

/**
 * Repository interface for Waiter floor plan and table data access.
 */
interface WaiterTableRepository {
    /**
     * Observes reactive cached tables for the specified tenant and branch.
     */
    fun observeTables(tenantId: String, branchId: String): Flow<List<WaiterTable>>

    /**
     * Observes a single table by document ID.
     */
    fun observeTable(tenantId: String, branchId: String, tableId: String): Flow<WaiterTable?>

    /**
     * Synchronizes structural tables from the secure backend into Room.
     * Preserves cached data during temporary network outages.
     */
    suspend fun syncTables(tenantId: String, branchId: String): Result<List<WaiterTable>>

    /**
     * Fetches sensitive operational table details on-demand.
     */
    suspend fun fetchTableDetails(tableId: String): Result<TableDetails>

    /**
     * Clears cached data for a specific branch.
     */
    suspend fun clearBranchCache(tenantId: String, branchId: String)

    /**
     * Clears all cached tables (on employee logout).
     */
    suspend fun clearAllCache()

    /**
     * Claims a table for the authenticated waiter.
     */
    suspend fun claimTable(
        tenantId: String,
        branchId: String,
        tableId: String,
        expectedVersion: Int? = null,
        idempotencyKey: String = java.util.UUID.randomUUID().toString()
    ): Result<TableMutationResult>

    /**
     * Releases an occupied table back to Available.
     */
    suspend fun releaseTable(
        tenantId: String,
        branchId: String,
        tableId: String,
        reason: String? = null,
        expectedVersion: Int? = null,
        idempotencyKey: String = java.util.UUID.randomUUID().toString()
    ): Result<TableMutationResult>

    /**
     * Seats guests at a table and creates a dining session.
     */
    suspend fun occupyTable(
        tenantId: String,
        branchId: String,
        tableId: String,
        guestsCount: Int,
        customerName: String? = null,
        notes: String? = null,
        reservationId: String? = null,
        managerOverride: Boolean = false,
        expectedVersion: Int? = null,
        idempotencyKey: String = java.util.UUID.randomUUID().toString()
    ): Result<TableMutationResult>

    /**
     * Assigns a staff member to a table (Manager/Captain only).
     */
    suspend fun assignWaiter(
        tenantId: String,
        branchId: String,
        tableId: String,
        targetWaiterId: String,
        targetWaiterName: String? = null,
        expectedVersion: Int? = null,
        idempotencyKey: String = java.util.UUID.randomUUID().toString()
    ): Result<TableMutationResult>

    /**
     * Transfers a table and its active order to another waiter.
     */
    suspend fun transferTable(
        tenantId: String,
        branchId: String,
        tableId: String,
        destinationWaiterId: String,
        destinationWaiterName: String? = null,
        transferReason: String? = null,
        expectedVersion: Int? = null,
        idempotencyKey: String = java.util.UUID.randomUUID().toString()
    ): Result<TableMutationResult>

    /**
     * Transitions an occupied table to Cleaning after billing.
     */
    suspend fun startCleaning(
        tenantId: String,
        branchId: String,
        tableId: String,
        cleaningDurationMinutes: Int? = null,
        managerOverride: Boolean = false,
        expectedVersion: Int? = null,
        idempotencyKey: String = java.util.UUID.randomUUID().toString()
    ): Result<TableMutationResult>

    /**
     * Marks a cleaned table Available for seating.
     */
    suspend fun markAvailable(
        tenantId: String,
        branchId: String,
        tableId: String,
        expectedVersion: Int? = null,
        idempotencyKey: String = java.util.UUID.randomUUID().toString()
    ): Result<TableMutationResult>
}
