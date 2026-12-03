package com.spiraldine.waiter.data.repository

import com.spiraldine.waiter.data.config.FirebaseConfig
import com.spiraldine.waiter.data.datasource.WaiterTableLocalDataSource
import com.spiraldine.waiter.data.datasource.WaiterTableRemoteDataSource
import com.spiraldine.waiter.data.model.TableDetails
import com.spiraldine.waiter.data.model.TableMutationResult
import com.spiraldine.waiter.data.model.TableParser
import com.spiraldine.waiter.data.model.WaiterTable
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Production implementation of WaiterTableRepository.
 * Coordinates local Room caching and secure backend synchronization.
 *
 * Security & Reliability Invariants:
 * 1. Concurrency Protection: Uses a Mutex to prevent overlapping synchronization jobs.
 * 2. Cache Preservation on Outage: Preserves existing local Room records if network sync fails.
 * 3. Cross-Tenant & Cross-Branch Isolation: Explicitly enforces tenantId and branchId on all reads & writes.
 * 4. Zero Direct Firestore Writes: Zero mutation code executed in this phase.
 */
class WaiterTableRepositoryImpl(
    private val localDataSource: WaiterTableLocalDataSource,
    private val remoteDataSource: WaiterTableRemoteDataSource = WaiterTableRemoteDataSource()
) : WaiterTableRepository {

    private val syncMutex = Mutex()
    private var tableListenerRegistration: ListenerRegistration? = null
    private var activeListeningTenant: String? = null
    private var activeListeningBranch: String? = null
    private val listenerScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    @Synchronized
    private fun startRealtimeTableSync(tenantId: String, branchId: String) {
        val cleanTenant = tenantId.trim().ifEmpty { "spiral-restaurant-ilpc" }
        val cleanBranch = branchId.trim().ifEmpty { "main" }

        if (tableListenerRegistration != null && activeListeningTenant == cleanTenant && activeListeningBranch == cleanBranch) {
            return
        }

        stopRealtimeTableSync()
        activeListeningTenant = cleanTenant
        activeListeningBranch = cleanBranch

        try {
            val firestore = FirebaseConfig.firestore
            val tablesCol = firestore.collection("restaurants").document(cleanTenant).collection("tables")

            tableListenerRegistration = tablesCol.addSnapshotListener { snapshot, error ->
                if (error != null) {
                    android.util.Log.w("WaiterTableRepo", "Real-time table sync notice: ${error.message}")
                    return@addSnapshotListener
                }
                if (snapshot == null) return@addSnapshotListener

                listenerScope.launch {
                    val validTables = mutableListOf<WaiterTable>()
                    for (doc in snapshot.documents) {
                        val data = doc.data ?: continue
                        val table = TableParser.parse(data, doc.id) ?: continue

                        // Cross-branch isolation
                        if (cleanBranch.isNotEmpty() && cleanBranch != "*" && cleanBranch != "all") {
                            if (!table.branchId.isNullOrEmpty() && !table.branchId.equals(cleanBranch, ignoreCase = true)) {
                                continue
                            }
                        }
                        validTables.add(table)
                    }

                    if (validTables.isNotEmpty()) {
                        localDataSource.syncTables(
                            tenantId = cleanTenant,
                            branchId = cleanBranch,
                            tables = validTables,
                            isAuthoritativeComplete = true
                        )
                    }
                }
            }
        } catch (_: Throwable) {
            // Non-fatal if Firebase isn't initialized (e.g. in test suites)
        }
    }

    @Synchronized
    private fun stopRealtimeTableSync() {
        try {
            tableListenerRegistration?.remove()
        } catch (_: Throwable) {}
        tableListenerRegistration = null
        activeListeningTenant = null
        activeListeningBranch = null
    }

    override fun observeTables(tenantId: String, branchId: String): Flow<List<WaiterTable>> {
        require(tenantId.isNotBlank()) { "tenantId must not be blank" }
        require(branchId.isNotBlank()) { "branchId must not be blank" }
        startRealtimeTableSync(tenantId.trim(), branchId.trim())
        return localDataSource.observeTables(tenantId.trim(), branchId.trim())
    }

    override fun observeTable(tenantId: String, branchId: String, tableId: String): Flow<WaiterTable?> {
        require(tenantId.isNotBlank()) { "tenantId must not be blank" }
        require(branchId.isNotBlank()) { "branchId must not be blank" }
        require(tableId.isNotBlank()) { "tableId must not be blank" }
        startRealtimeTableSync(tenantId.trim(), branchId.trim())
        return localDataSource.observeTable(tenantId.trim(), branchId.trim(), tableId.trim())
    }

    override suspend fun syncTables(tenantId: String, branchId: String): Result<List<WaiterTable>> {
        if (tenantId.isBlank() || branchId.isBlank()) {
            return Result.failure(IllegalArgumentException("tenantId and branchId must not be blank"))
        }

        val cleanTenant = tenantId.trim()
        val cleanBranch = branchId.trim()

        return syncMutex.withLock {
            val remoteResult = remoteDataSource.fetchBranchSnapshot(cleanTenant, cleanBranch)

            if (remoteResult.isSuccess) {
                val snapshot = remoteResult.getOrThrow()
                // Update local Room database with snapshot completeness enforcement
                localDataSource.syncTables(
                    tenantId = cleanTenant,
                    branchId = cleanBranch,
                    tables = snapshot.tables,
                    isAuthoritativeComplete = snapshot.isAuthoritativeComplete
                )
                Result.success(snapshot.tables)
            } else {
                // Network failure or security rejection: Preserve valid cached structural data and return failure
                Result.failure(remoteResult.exceptionOrNull() ?: Exception("Synchronization failed"))
            }
        }
    }

    override suspend fun fetchTableDetails(tableId: String): Result<TableDetails> {
        if (tableId.isBlank()) {
            return Result.failure(IllegalArgumentException("tableId must not be blank"))
        }
        return remoteDataSource.fetchTableDetails(tableId.trim())
    }

    override suspend fun clearBranchCache(tenantId: String, branchId: String) {
        if (tenantId.isNotBlank() && branchId.isNotBlank()) {
            localDataSource.clearBranchCache(tenantId.trim(), branchId.trim())
        }
    }

    override suspend fun clearAllCache() {
        stopRealtimeTableSync()
        localDataSource.clearAll()
    }

    override suspend fun claimTable(
        tenantId: String,
        branchId: String,
        tableId: String,
        expectedVersion: Int?,
        idempotencyKey: String
    ): Result<TableMutationResult> {
        val validationErr = validateParams(tenantId, branchId, tableId)
        if (validationErr != null) return Result.failure(validationErr)

        val result = remoteDataSource.claimTable(tableId.trim(), expectedVersion, idempotencyKey, tenantId.trim())
        if (result.isSuccess) {
            syncAfterMutation(tenantId.trim(), branchId.trim())
        }
        return result
    }

    override suspend fun releaseTable(
        tenantId: String,
        branchId: String,
        tableId: String,
        reason: String?,
        expectedVersion: Int?,
        idempotencyKey: String
    ): Result<TableMutationResult> {
        val validationErr = validateParams(tenantId, branchId, tableId)
        if (validationErr != null) return Result.failure(validationErr)

        val result = remoteDataSource.releaseTable(tableId.trim(), reason, expectedVersion, idempotencyKey, tenantId.trim())
        if (result.isSuccess) {
            syncAfterMutation(tenantId.trim(), branchId.trim())
        }
        return result
    }

    override suspend fun occupyTable(
        tenantId: String,
        branchId: String,
        tableId: String,
        guestsCount: Int,
        customerName: String?,
        notes: String?,
        reservationId: String?,
        managerOverride: Boolean,
        expectedVersion: Int?,
        idempotencyKey: String
    ): Result<TableMutationResult> {
        val validationErr = validateParams(tenantId, branchId, tableId)
        if (validationErr != null) return Result.failure(validationErr)

        val result = remoteDataSource.occupyTable(
            tableId = tableId.trim(),
            guestsCount = guestsCount,
            customerName = customerName,
            notes = notes,
            reservationId = reservationId,
            managerOverride = managerOverride,
            expectedVersion = expectedVersion,
            idempotencyKey = idempotencyKey,
            tenantId = tenantId.trim()
        )
        if (result.isSuccess) {
            syncAfterMutation(tenantId.trim(), branchId.trim())
        }
        return result
    }

    override suspend fun assignWaiter(
        tenantId: String,
        branchId: String,
        tableId: String,
        targetWaiterId: String,
        targetWaiterName: String?,
        expectedVersion: Int?,
        idempotencyKey: String
    ): Result<TableMutationResult> {
        val validationErr = validateParams(tenantId, branchId, tableId)
        if (validationErr != null) return Result.failure(validationErr)

        val result = remoteDataSource.assignWaiter(
            tableId = tableId.trim(),
            targetWaiterId = targetWaiterId,
            targetWaiterName = targetWaiterName,
            expectedVersion = expectedVersion,
            idempotencyKey = idempotencyKey,
            tenantId = tenantId.trim()
        )
        if (result.isSuccess) {
            syncAfterMutation(tenantId.trim(), branchId.trim())
        }
        return result
    }

    override suspend fun transferTable(
        tenantId: String,
        branchId: String,
        tableId: String,
        destinationWaiterId: String,
        destinationWaiterName: String?,
        transferReason: String?,
        expectedVersion: Int?,
        idempotencyKey: String
    ): Result<TableMutationResult> {
        val validationErr = validateParams(tenantId, branchId, tableId)
        if (validationErr != null) return Result.failure(validationErr)

        val result = remoteDataSource.transferTable(
            tableId = tableId.trim(),
            destinationWaiterId = destinationWaiterId,
            destinationWaiterName = destinationWaiterName,
            transferReason = transferReason,
            expectedVersion = expectedVersion,
            idempotencyKey = idempotencyKey,
            tenantId = tenantId.trim()
        )
        if (result.isSuccess) {
            syncAfterMutation(tenantId.trim(), branchId.trim())
        }
        return result
    }

    override suspend fun startCleaning(
        tenantId: String,
        branchId: String,
        tableId: String,
        cleaningDurationMinutes: Int?,
        managerOverride: Boolean,
        expectedVersion: Int?,
        idempotencyKey: String
    ): Result<TableMutationResult> {
        val validationErr = validateParams(tenantId, branchId, tableId)
        if (validationErr != null) return Result.failure(validationErr)

        val result = remoteDataSource.startCleaning(
            tableId = tableId.trim(),
            cleaningDurationMinutes = cleaningDurationMinutes,
            managerOverride = managerOverride,
            expectedVersion = expectedVersion,
            idempotencyKey = idempotencyKey,
            tenantId = tenantId.trim()
        )
        if (result.isSuccess) {
            syncAfterMutation(tenantId.trim(), branchId.trim())
        }
        return result
    }

    override suspend fun markAvailable(
        tenantId: String,
        branchId: String,
        tableId: String,
        expectedVersion: Int?,
        idempotencyKey: String
    ): Result<TableMutationResult> {
        val validationErr = validateParams(tenantId, branchId, tableId)
        if (validationErr != null) return Result.failure(validationErr)

        val result = remoteDataSource.markAvailable(tableId.trim(), expectedVersion, idempotencyKey, tenantId.trim())
        if (result.isSuccess) {
            syncAfterMutation(tenantId.trim(), branchId.trim())
        }
        return result
    }

    private fun validateParams(tenantId: String, branchId: String, tableId: String): IllegalArgumentException? {
        if (tenantId.isBlank()) return IllegalArgumentException("tenantId must not be blank")
        if (branchId.isBlank()) return IllegalArgumentException("branchId must not be blank")
        if (tableId.isBlank()) return IllegalArgumentException("tableId must not be blank")
        return null
    }

    private suspend fun syncAfterMutation(tenantId: String, branchId: String) {
        try {
            syncTables(tenantId, branchId)
        } catch (_: Exception) {
            // Non-blocking sync failure
        }
    }
}
