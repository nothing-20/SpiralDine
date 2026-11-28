package com.spiraldine.waiter.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.spiraldine.waiter.data.local.entity.WaiterTableEntity
import kotlinx.coroutines.flow.Flow

/**
 * Room Data Access Object for local structural table cache.
 * Every query is explicitly scoped to tenantId and branchId to guarantee multi-tenant
 * and multi-branch data isolation.
 */
@Dao
interface WaiterTableDao {

    /**
     * Observes all active, non-archived tables for a specific tenant and branch.
     */
    @Query("""
        SELECT * FROM waiter_tables 
        WHERE tenantId = :tenantId AND branchId = :branchId AND isArchived = 0 AND isActive = 1 
        ORDER BY tableNumber ASC
    """)
    fun observeTables(tenantId: String, branchId: String): Flow<List<WaiterTableEntity>>

    /**
     * Observes an individual table document.
     */
    @Query("""
        SELECT * FROM waiter_tables 
        WHERE tenantId = :tenantId AND branchId = :branchId AND id = :tableId 
        LIMIT 1
    """)
    fun observeTable(tenantId: String, branchId: String, tableId: String): Flow<WaiterTableEntity?>

    /**
     * Synchronously fetches cached tables for an authorized branch.
     */
    @Query("""
        SELECT * FROM waiter_tables 
        WHERE tenantId = :tenantId AND branchId = :branchId AND isArchived = 0 AND isActive = 1 
        ORDER BY tableNumber ASC
    """)
    suspend fun getTables(tenantId: String, branchId: String): List<WaiterTableEntity>

    /**
     * Synchronously fetches a single cached table.
     */
    @Query("""
        SELECT * FROM waiter_tables 
        WHERE tenantId = :tenantId AND branchId = :branchId AND id = :tableId 
        LIMIT 1
    """)
    suspend fun getTable(tenantId: String, branchId: String, tableId: String): WaiterTableEntity?

    /**
     * Inserts or updates an individual table.
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(table: WaiterTableEntity)

    /**
     * Inserts or replaces a batch of table records.
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTables(tables: List<WaiterTableEntity>)

    /**
     * Deletes stale table records that were removed from the server.
     */
    @Query("""
        DELETE FROM waiter_tables 
        WHERE tenantId = :tenantId AND branchId = :branchId AND id NOT IN (:activeIds)
    """)
    suspend fun deleteStaleTables(tenantId: String, branchId: String, activeIds: List<String>)

    /**
     * Clears all cached tables for a specific branch (e.g. on branch switch).
     */
    @Query("DELETE FROM waiter_tables WHERE tenantId = :tenantId AND branchId = :branchId")
    suspend fun clearBranchCache(tenantId: String, branchId: String)

    /**
     * Clears all cached tables for a tenant.
     */
    @Query("DELETE FROM waiter_tables WHERE tenantId = :tenantId")
    suspend fun clearTenantCache(tenantId: String)

    /**
     * Clears all cached tables across the application (on employee logout).
     */
    @Query("DELETE FROM waiter_tables")
    suspend fun clearAll()

    /**
     * Atomically synchronizes a branch's tables:
     * 1. If authoritative and complete:
     *    - If empty, clears the branch cache (verified empty branch).
     *    - If non-empty, upserts incoming tables and purges stale records.
     * 2. If partial, unverified, or malformed:
     *    - Upserts any valid incoming tables.
     *    - NEVER deletes stale tables or clears cache (preserves existing cache).
     */
    @Transaction
    suspend fun syncBranchTables(
        tenantId: String,
        branchId: String,
        tables: List<WaiterTableEntity>,
        isAuthoritativeComplete: Boolean
    ) {
        if (!isAuthoritativeComplete) {
            // Partial or unverified snapshot: NEVER delete stale records or clear cache
            if (tables.isNotEmpty()) {
                upsertTables(tables)
            }
            return
        }

        // Authoritative complete snapshot:
        if (tables.isEmpty()) {
            clearBranchCache(tenantId, branchId)
            return
        }
        upsertTables(tables)
        val activeIds = tables.map { it.id }
        deleteStaleTables(tenantId, branchId, activeIds)
    }
}
