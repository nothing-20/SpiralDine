package com.spiraldine.waiter.ui.floorplan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.spiraldine.waiter.data.model.TableDetails
import com.spiraldine.waiter.data.model.TableMutationException
import com.spiraldine.waiter.data.model.TableMutationResult
import com.spiraldine.waiter.data.model.TableStatus
import com.spiraldine.waiter.data.model.WaiterTable
import com.spiraldine.waiter.data.repository.WaiterTableRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Mutation operational state.
 */
sealed class MutationState {
    object Idle : MutationState()
    object InProgress : MutationState()
    data class Success(val result: TableMutationResult) : MutationState()
    data class Error(val code: String, val message: String, val canRetry: Boolean) : MutationState()
}

/**
 * UI State representation for the Dining Floor Plan.
 */
sealed class FloorPlanUiState {
    object Loading : FloorPlanUiState()

    data class Success(
        val allTables: List<WaiterTable>,
        val displayedTables: List<WaiterTable>,
        val floors: List<String>,
        val sections: List<String>,
        val selectedFloor: String,
        val selectedSection: String,
        val tableCountPerFloor: Map<String, Int>,
        val lastSyncedAt: Long?,
        val isOffline: Boolean,
        val isRefreshing: Boolean,
        val syncError: String? = null
    ) : FloorPlanUiState()

    data class Empty(
        val selectedFloor: String,
        val selectedSection: String,
        val isOffline: Boolean,
        val isRefreshing: Boolean,
        val message: String = "No tables found in this branch."
    ) : FloorPlanUiState()

    data class Error(
        val message: String,
        val canRetry: Boolean = true
    ) : FloorPlanUiState()
}

/**
 * Production ViewModel managing the dining floor plan screen.
 *
 * Invariants:
 * 1. Uses WaiterTableRepository exclusively (never accesses Room DAO directly).
 * 2. Strictly enforces tenantId and branchId on all reads and writes.
 * 3. Never mutates table documents in this phase.
 * 4. Preserves Room cache during offline/network failures.
 */
class FloorPlanViewModel(
    val tenantId: String,
    val branchId: String,
    private val repository: WaiterTableRepository
) : ViewModel() {

    init {
        require(tenantId.isNotBlank()) { "tenantId must not be blank" }
        require(branchId.isNotBlank()) { "branchId must not be blank" }
    }

    private val _uiState = MutableStateFlow<FloorPlanUiState>(FloorPlanUiState.Loading)
    val uiState: StateFlow<FloorPlanUiState> = _uiState.asStateFlow()

    private val _mutationState = MutableStateFlow<MutationState>(MutationState.Idle)
    val mutationState: StateFlow<MutationState> = _mutationState.asStateFlow()

    private var rawTables: List<WaiterTable> = emptyList()
    private var selectedFloor: String = "Main Floor"
    private var selectedSection: String = ALL_SECTIONS
    private var isRefreshing: Boolean = false
    private var isOffline: Boolean = false
    private var syncError: String? = null
    private var lastSyncedAt: Long? = null

    private var observeJob: Job? = null
    private var syncJob: Job? = null

    init {
        startObservingCache()
        refresh()
    }

    /**
     * Observes the reactive Room table flow for the authorized tenant and branch.
     */
    fun startObservingCache() {
        observeJob?.cancel()
        observeJob = viewModelScope.launch {
            repository.observeTables(tenantId, branchId)
                .catch { e ->
                    _uiState.value = FloorPlanUiState.Error(
                        message = e.message ?: "Failed to observe local table cache."
                    )
                }
                .collectLatest { tables ->
                    // Exclude archived or inactive tables defensively
                    rawTables = tables.filter { it.isActive && !it.isArchived }
                    recomputeState()
                }
        }
    }

    /**
     * Switches the active floor filter.
     */
    fun selectFloor(floor: String) {
        if (selectedFloor != floor) {
            selectedFloor = floor
            selectedSection = ALL_SECTIONS // Reset section filter when switching floors
            recomputeState()
        }
    }

    /**
     * Switches the active section filter.
     */
    fun selectSection(section: String) {
        if (selectedSection != section) {
            selectedSection = section
            recomputeState()
        }
    }

    /**
     * Initiates a synchronized fetch from the authorized backend.
     * Preserves local cache on network outage or partial snapshot.
     */
    fun refresh() {
        if (isRefreshing) return

        syncJob?.cancel()
        syncJob = viewModelScope.launch {
            isRefreshing = true
            syncError = null
            recomputeState()

            val result = repository.syncTables(tenantId, branchId)

            isRefreshing = false
            if (result.isSuccess) {
                isOffline = false
                lastSyncedAt = System.currentTimeMillis()
                syncError = null
            } else {
                // Network failure or sync error: preserve existing cached tables
                isOffline = true
                syncError = result.exceptionOrNull()?.message ?: "Synchronization failed"
            }
            recomputeState()
        }
    }

    /**
     * Dismisses a transient synchronization error message.
     */
    fun clearSyncError() {
        syncError = null
        recomputeState()
    }

    /**
     * Recomputes the immutable UI state based on cached tables and active filters.
     */
    private fun recomputeState() {
        if (rawTables.isEmpty()) {
            if (isRefreshing) {
                // Keep showing loading during initial fetch if cache is completely empty
                if (_uiState.value is FloorPlanUiState.Loading) return
            }
            if (_uiState.value is FloorPlanUiState.Loading && !isOffline && syncError == null) {
                // Initial load: keep loading state until first sync completes
                return
            }

            _uiState.value = FloorPlanUiState.Empty(
                selectedFloor = selectedFloor,
                selectedSection = selectedSection,
                isOffline = isOffline,
                isRefreshing = isRefreshing,
                message = if (isOffline) {
                    "No cached tables available for this branch. Reconnect to internet and retry."
                } else {
                    "No dining tables configured for this branch."
                }
            )
            return
        }

        // 1. Extract unique floors
        val distinctFloors = rawTables.map { it.floor.ifBlank { "Main Floor" } }.distinct().sorted()
        val floors = if (distinctFloors.isEmpty()) listOf("Main Floor") else distinctFloors

        if (!floors.contains(selectedFloor)) {
            selectedFloor = floors.first()
        }

        // 2. Count tables per floor
        val floorCounts = floors.associateWith { f ->
            rawTables.count { it.floor.equals(f, ignoreCase = true) }
        }

        // 3. Extract sections for currently selected floor
        val floorTables = rawTables.filter { it.floor.equals(selectedFloor, ignoreCase = true) }
        val distinctSections = floorTables.map { it.section.ifBlank { "General" } }.distinct().sorted()

        // 4. Filter displayed tables by selected floor & section
        val displayed = floorTables.filter { table ->
            if (selectedSection.equals(ALL_SECTIONS, ignoreCase = true)) {
                true
            } else {
                table.section.equals(selectedSection, ignoreCase = true)
            }
        }.sortedWith(compareBy({ extractNumericTableNumber(it.tableNumber) }, { it.tableNumber }))

        _uiState.value = FloorPlanUiState.Success(
            allTables = rawTables,
            displayedTables = displayed,
            floors = floors,
            sections = distinctSections,
            selectedFloor = selectedFloor,
            selectedSection = selectedSection,
            tableCountPerFloor = floorCounts,
            lastSyncedAt = lastSyncedAt,
            isOffline = isOffline,
            isRefreshing = isRefreshing,
            syncError = syncError
        )
    }

    /**
     * Natural numeric sorting helper for table labels (e.g. "T-1", "T-2", "T-10").
     */
    private fun extractNumericTableNumber(str: String): Int {
        val digits = str.filter { it.isDigit() }
        return digits.toIntOrNull() ?: Int.MAX_VALUE
    }

    fun clearMutationState() {
        _mutationState.value = MutationState.Idle
    }

    data class PendingMutation(
        val actionName: String,
        val idempotencyKey: String,
        val tableId: String,
        val execute: suspend (idempotencyKey: String) -> Result<TableMutationResult>
    )

    private var pendingMutation: PendingMutation? = null

    val currentPendingIdempotencyKey: String?
        get() = pendingMutation?.idempotencyKey

    /**
     * Retries the last failed mutation using its original idempotency key.
     * Prevents duplicate execution on the server while safely handling transient timeouts.
     */
    fun retryLastMutation() {
        val pending = pendingMutation ?: return
        runMutation(pending)
    }

    private fun dispatchNewMutation(
        actionName: String,
        table: WaiterTable,
        action: suspend (idempotencyKey: String) -> Result<TableMutationResult>
    ) {
        // Prevent double submission from rapid repeated button taps
        if (_mutationState.value is MutationState.InProgress) {
            return
        }

        // Fail-Closed Validation: Reject tables with missing or unverified versions before making network calls
        if (table.isVersionUnverified || table.version < 1) {
            _mutationState.value = MutationState.Error(
                code = "INVALID_TABLE_VERSION",
                message = "Table version is unverified or invalid. Please refresh the floor plan.",
                canRetry = false
            )
            return
        }

        val newIdempotencyKey = java.util.UUID.randomUUID().toString()
        val pending = PendingMutation(actionName, newIdempotencyKey, table.id, action)
        pendingMutation = pending
        runMutation(pending)
    }

    private fun runMutation(pending: PendingMutation) {
        if (_mutationState.value is MutationState.InProgress) {
            return
        }
        // Set immediately on main thread to guarantee synchronous debouncing against rapid repeated taps
        _mutationState.value = MutationState.InProgress

        viewModelScope.launch {
            val result = pending.execute(pending.idempotencyKey)
            if (result.isSuccess) {
                pendingMutation = null
                val mutationResult = result.getOrThrow()
                _mutationState.value = MutationState.Success(mutationResult)
                refresh()
            } else {
                val ex = result.exceptionOrNull()
                val (code, msg, retryable) = when (ex) {
                    is TableMutationException -> Triple(ex.code, ex.message, ex.isRetryable)
                    else -> Triple("MUTATION_FAILED", ex?.message ?: "${pending.actionName} failed", true)
                }
                if (code == "VERSION_CONFLICT") {
                    pendingMutation = null // Version conflict requires a fresh user action after state refresh
                    refresh() // Automatically refresh stale floor plan
                }
                _mutationState.value = MutationState.Error(code, msg, retryable)
            }
        }
    }

    fun claimTable(table: WaiterTable) {
        dispatchNewMutation("Claim Table", table) { key ->
            repository.claimTable(
                tenantId = tenantId,
                branchId = branchId,
                tableId = table.id,
                expectedVersion = table.version,
                idempotencyKey = key
            )
        }
    }

    fun releaseTable(table: WaiterTable, reason: String? = null) {
        dispatchNewMutation("Release Table", table) { key ->
            repository.releaseTable(
                tenantId = tenantId,
                branchId = branchId,
                tableId = table.id,
                reason = reason,
                expectedVersion = table.version,
                idempotencyKey = key
            )
        }
    }

    fun occupyTable(
        table: WaiterTable,
        guestsCount: Int,
        customerName: String? = null,
        notes: String? = null,
        reservationId: String? = null,
        managerOverride: Boolean = false
    ) {
        dispatchNewMutation("Occupy Table", table) { key ->
            repository.occupyTable(
                tenantId = tenantId,
                branchId = branchId,
                tableId = table.id,
                guestsCount = guestsCount,
                customerName = customerName,
                notes = notes,
                reservationId = reservationId,
                managerOverride = managerOverride,
                expectedVersion = table.version,
                idempotencyKey = key
            )
        }
    }

    fun assignWaiter(
        table: WaiterTable,
        targetWaiterId: String,
        targetWaiterName: String? = null
    ) {
        dispatchNewMutation("Assign Staff", table) { key ->
            repository.assignWaiter(
                tenantId = tenantId,
                branchId = branchId,
                tableId = table.id,
                targetWaiterId = targetWaiterId,
                targetWaiterName = targetWaiterName,
                expectedVersion = table.version,
                idempotencyKey = key
            )
        }
    }

    fun transferTable(
        table: WaiterTable,
        destinationWaiterId: String,
        destinationWaiterName: String? = null,
        transferReason: String? = null
    ) {
        dispatchNewMutation("Transfer Table", table) { key ->
            repository.transferTable(
                tenantId = tenantId,
                branchId = branchId,
                tableId = table.id,
                destinationWaiterId = destinationWaiterId,
                destinationWaiterName = destinationWaiterName,
                transferReason = transferReason,
                expectedVersion = table.version,
                idempotencyKey = key
            )
        }
    }

    fun startCleaning(
        table: WaiterTable,
        cleaningDurationMinutes: Int? = null,
        managerOverride: Boolean = false
    ) {
        dispatchNewMutation("Start Cleaning", table) { key ->
            repository.startCleaning(
                tenantId = tenantId,
                branchId = branchId,
                tableId = table.id,
                cleaningDurationMinutes = cleaningDurationMinutes,
                managerOverride = managerOverride,
                expectedVersion = table.version,
                idempotencyKey = key
            )
        }
    }

    fun markAvailable(table: WaiterTable) {
        dispatchNewMutation("Mark Available", table) { key ->
            repository.markAvailable(
                tenantId = tenantId,
                branchId = branchId,
                tableId = table.id,
                expectedVersion = table.version,
                idempotencyKey = key
            )
        }
    }

    suspend fun fetchTableDetails(tableId: String): Result<TableDetails> {
        return repository.fetchTableDetails(tableId)
    }

    override fun onCleared() {
        super.onCleared()
        observeJob?.cancel()
        syncJob?.cancel()
    }
}
