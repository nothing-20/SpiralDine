package com.spiraldine.waiter.ui.shift

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.spiraldine.waiter.data.model.ClosingRequestStatus
import com.spiraldine.waiter.data.model.ShiftClosingRequest
import com.spiraldine.waiter.data.model.ShiftColleague
import com.spiraldine.waiter.data.model.ShiftStatus
import com.spiraldine.waiter.data.model.TableHandoverItem
import com.spiraldine.waiter.data.model.TableStatus
import com.spiraldine.waiter.data.model.WaiterShift
import com.spiraldine.waiter.data.model.WaiterTable
import com.spiraldine.waiter.data.repository.WaiterShiftRepository
import com.spiraldine.waiter.data.repository.WaiterTableRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

data class ShiftUiState(
    val activeShift: WaiterShift? = null,
    val closingRequest: ShiftClosingRequest? = null,
    val incomingHandovers: List<TableHandoverItem> = emptyList(),
    val outgoingHandovers: List<TableHandoverItem> = emptyList(),
    val colleagues: List<ShiftColleague> = emptyList(),
    val assignedTables: List<WaiterTable> = emptyList(),
    val isLoading: Boolean = false,
    val isActionInProgress: Boolean = false,
    val actionInProgressId: String? = null,
    val errorMessage: String? = null,
    val successMessage: String? = null,
    val currentTimeMillis: Long = System.currentTimeMillis()
) {
    val isClockedIn: Boolean
        get() = activeShift != null && activeShift.status != ShiftStatus.CLOSED

    val isOnBreak: Boolean
        get() = activeShift != null && activeShift.status == ShiftStatus.ON_BREAK

    val assignedOccupiedTables: List<WaiterTable>
        get() = assignedTables.filter { it.status == TableStatus.OCCUPIED }

    val hasOpenTables: Boolean
        get() = assignedOccupiedTables.isNotEmpty()

    val pendingClosingApproval: Boolean
        get() = closingRequest != null && closingRequest.status == ClosingRequestStatus.PENDING

    val isClosingApproved: Boolean
        get() = closingRequest != null && closingRequest.status == ClosingRequestStatus.APPROVED

    fun getShiftDurationMillis(): Long {
        if (activeShift == null) return 0L
        val startMillis = parseIsoToMillis(activeShift.startTime)
        if (startMillis == 0L) return 0L
        val endMillis = if (activeShift.endTime != null) {
            parseIsoToMillis(activeShift.endTime)
        } else {
            currentTimeMillis
        }
        var totalBreakMillis = 0L
        activeShift.breaks.forEach { b ->
            val bStart = parseIsoToMillis(b.startTime)
            val bEnd = if (b.endTime != null) parseIsoToMillis(b.endTime) else currentTimeMillis
            if (bEnd > bStart && bStart >= startMillis) {
                totalBreakMillis += (bEnd - bStart)
            }
        }
        val rawDiff = endMillis - startMillis
        if (rawDiff <= 0L) return 0L
        val duration = rawDiff - totalBreakMillis.coerceAtMost(rawDiff)
        return if (duration > 0) duration else 0L
    }

    fun getCurrentBreakDurationMillis(): Long {
        if (!isOnBreak || activeShift == null || activeShift.breaks.isEmpty()) return 0L
        val lastBreak = activeShift.breaks.last()
        val bStart = parseIsoToMillis(lastBreak.startTime)
        if (bStart == 0L) return 0L
        val duration = currentTimeMillis - bStart
        return if (duration > 0) duration else 0L
    }

    private fun parseIsoToMillis(isoStr: String?): Long {
        if (isoStr.isNullOrBlank()) return 0L
        isoStr.toLongOrNull()?.let { if (it > 1_000_000_000L) return it }
        return try {
            java.time.Instant.parse(isoStr).toEpochMilli()
        } catch (_: Exception) {
            try {
                java.time.OffsetDateTime.parse(isoStr).toInstant().toEpochMilli()
            } catch (_: Exception) {
                try {
                    val clean = if (isoStr.contains(".")) {
                        val dotIdx = isoStr.indexOf('.')
                        val zIdx = isoStr.indexOf('Z')
                        if (dotIdx >= 0 && zIdx > dotIdx) {
                            val secPart = isoStr.substring(0, dotIdx)
                            val frac = isoStr.substring(dotIdx + 1, zIdx)
                            "$secPart.${frac.take(3).padEnd(3, '0')}Z"
                        } else isoStr
                    } else isoStr
                    val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
                        timeZone = TimeZone.getTimeZone("UTC")
                    }
                    format.parse(clean)?.time ?: 0L
                } catch (_: Exception) {
                    try {
                        val fallbackFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                            timeZone = TimeZone.getTimeZone("UTC")
                        }
                        fallbackFormat.parse(isoStr)?.time ?: 0L
                    } catch (_: Exception) {
                        0L
                    }
                }
            }
        }
    }
}

class ShiftViewModel(
    val tenantId: String,
    val branchId: String,
    val staffId: String,
    val staffName: String,
    private val shiftRepository: WaiterShiftRepository,
    private val tableRepository: WaiterTableRepository? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(ShiftUiState())
    val uiState: StateFlow<ShiftUiState> = _uiState.asStateFlow()

    init {
        // 1. Observe active shift from Room
        viewModelScope.launch {
            shiftRepository.observeActiveShift(tenantId, branchId, staffId).collect { shift ->
                _uiState.update { it.copy(activeShift = shift) }
            }
        }

        // 2. Observe incoming handovers
        viewModelScope.launch {
            shiftRepository.observeIncomingHandovers(tenantId, branchId, staffId).collect { incoming ->
                _uiState.update { it.copy(incomingHandovers = incoming) }
            }
        }

        // 3. Observe outgoing handovers
        viewModelScope.launch {
            shiftRepository.observeOutgoingHandovers(tenantId, branchId, staffId).collect { outgoing ->
                _uiState.update { it.copy(outgoingHandovers = outgoing) }
            }
        }

        // 4. Observe tables assigned to this waiter
        if (tableRepository != null) {
            viewModelScope.launch {
                tableRepository.observeTables(tenantId, branchId).collect { tables ->
                    val myTables = tables.filter { it.assignedWaiterId == staffId }
                    _uiState.update { it.copy(assignedTables = myTables) }
                }
            }
        }

        // 5. Initial sync
        syncShift()

        // 6. Live 1-second elapsed timer & periodic 15-second background sync
        viewModelScope.launch {
            var tick = 0
            while (isActive) {
                delay(1000)
                _uiState.update { it.copy(currentTimeMillis = System.currentTimeMillis()) }
                tick++
                if (tick % 15 == 0) {
                    syncShift(showLoading = false)
                }
            }
        }
    }

    fun syncShift(showLoading: Boolean = true) {
        viewModelScope.launch {
            if (showLoading) {
                _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            }
            val result = shiftRepository.syncShiftStatus(tenantId, branchId, staffId)
            result.fold(
                onSuccess = { res ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            closingRequest = res.closingRequest,
                            colleagues = res.colleagues,
                            incomingHandovers = res.incomingHandovers,
                            outgoingHandovers = res.outgoingHandovers
                        )
                    }
                },
                onFailure = { e ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = if (showLoading) e.message else it.errorMessage
                        )
                    }
                }
            )
        }
    }

    fun clockIn() {
        viewModelScope.launch {
            _uiState.update { it.copy(isActionInProgress = true, errorMessage = null, successMessage = null) }
            val result = shiftRepository.clockIn(tenantId, branchId, staffId, staffName)
            result.fold(
                onSuccess = { shift ->
                    _uiState.update {
                        it.copy(
                            isActionInProgress = false,
                            activeShift = shift,
                            successMessage = "Shift started successfully! Welcome on duty, $staffName."
                        )
                    }
                },
                onFailure = { e ->
                    _uiState.update {
                        it.copy(
                            isActionInProgress = false,
                            errorMessage = e.message ?: "Failed to clock in."
                        )
                    }
                }
            )
        }
    }

    fun startBreak() {
        val shiftId = _uiState.value.activeShift?.shiftId ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isActionInProgress = true, errorMessage = null, successMessage = null) }
            val result = shiftRepository.startBreak(tenantId, branchId, staffId, staffName, shiftId)
            result.fold(
                onSuccess = { shift ->
                    _uiState.update {
                        it.copy(
                            isActionInProgress = false,
                            activeShift = shift,
                            successMessage = "Break started. Enjoy your break!"
                        )
                    }
                },
                onFailure = { e ->
                    _uiState.update {
                        it.copy(
                            isActionInProgress = false,
                            errorMessage = e.message ?: "Failed to start break."
                        )
                    }
                }
            )
        }
    }

    fun endBreak() {
        val shiftId = _uiState.value.activeShift?.shiftId ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isActionInProgress = true, errorMessage = null, successMessage = null) }
            val result = shiftRepository.endBreak(tenantId, branchId, staffId, staffName, shiftId)
            result.fold(
                onSuccess = { shift ->
                    _uiState.update {
                        it.copy(
                            isActionInProgress = false,
                            activeShift = shift,
                            successMessage = "Break ended. Welcome back on the floor!"
                        )
                    }
                },
                onFailure = { e ->
                    _uiState.update {
                        it.copy(
                            isActionInProgress = false,
                            errorMessage = e.message ?: "Failed to end break."
                        )
                    }
                }
            )
        }
    }

    fun clockOut(reason: String? = null) {
        val shiftId = _uiState.value.activeShift?.shiftId ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isActionInProgress = true, errorMessage = null, successMessage = null) }
            val result = shiftRepository.clockOut(tenantId, branchId, staffId, staffName, shiftId, reason)
            result.fold(
                onSuccess = { shift ->
                    _uiState.update {
                        it.copy(
                            isActionInProgress = false,
                            activeShift = shift,
                            successMessage = "Clocked out successfully. Great job today!"
                        )
                    }
                    syncShift(showLoading = false)
                },
                onFailure = { e ->
                    _uiState.update {
                        it.copy(
                            isActionInProgress = false,
                            errorMessage = e.message ?: "Failed to clock out."
                        )
                    }
                }
            )
        }
    }

    fun requestHandover(
        toColleagueId: String,
        toColleagueName: String,
        tableIds: List<String>,
        reason: String? = null
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isActionInProgress = true, errorMessage = null, successMessage = null) }
            val result = shiftRepository.requestHandover(
                tenantId = tenantId,
                branchId = branchId,
                handoverBy = staffId,
                handoverByName = staffName,
                handoverTo = toColleagueId,
                handoverToName = toColleagueName,
                tableIds = tableIds,
                reason = reason
            )
            result.fold(
                onSuccess = { handover ->
                    _uiState.update {
                        it.copy(
                            isActionInProgress = false,
                            successMessage = "Handover request sent to $toColleagueName for ${tableIds.size} tables."
                        )
                    }
                    syncShift(showLoading = false)
                },
                onFailure = { e ->
                    _uiState.update {
                        it.copy(
                            isActionInProgress = false,
                            errorMessage = e.message ?: "Failed to send handover request."
                        )
                    }
                }
            )
        }
    }

    fun acceptHandover(handoverId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(actionInProgressId = handoverId, errorMessage = null, successMessage = null) }
            val result = shiftRepository.acceptHandover(
                tenantId = tenantId,
                branchId = branchId,
                handoverId = handoverId,
                staffId = staffId,
                staffName = staffName
            )
            result.fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            actionInProgressId = null,
                            successMessage = "Handover accepted! Tables have been transferred to you."
                        )
                    }
                    syncShift(showLoading = false)
                },
                onFailure = { e ->
                    _uiState.update {
                        it.copy(
                            actionInProgressId = null,
                            errorMessage = e.message ?: "Failed to accept handover."
                        )
                    }
                }
            )
        }
    }

    fun rejectHandover(handoverId: String, reason: String? = null) {
        viewModelScope.launch {
            _uiState.update { it.copy(actionInProgressId = handoverId, errorMessage = null, successMessage = null) }
            val result = shiftRepository.rejectHandover(
                tenantId = tenantId,
                branchId = branchId,
                handoverId = handoverId,
                staffId = staffId,
                staffName = staffName,
                reason = reason
            )
            result.fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            actionInProgressId = null,
                            successMessage = "Handover request declined."
                        )
                    }
                    syncShift(showLoading = false)
                },
                onFailure = { e ->
                    _uiState.update {
                        it.copy(
                            actionInProgressId = null,
                            errorMessage = e.message ?: "Failed to decline handover."
                        )
                    }
                }
            )
        }
    }

    fun submitShiftClosing(notes: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isActionInProgress = true, errorMessage = null, successMessage = null) }
            val result = shiftRepository.submitShiftClosingRequest(
                tenantId = tenantId,
                branchId = branchId,
                staffId = staffId,
                staffName = staffName,
                notes = notes
            )
            result.fold(
                onSuccess = { req ->
                    _uiState.update {
                        it.copy(
                            isActionInProgress = false,
                            closingRequest = req,
                            successMessage = "Shift closing request submitted for manager review."
                        )
                    }
                },
                onFailure = { e ->
                    _uiState.update {
                        it.copy(
                            isActionInProgress = false,
                            errorMessage = e.message ?: "Failed to submit closing request."
                        )
                    }
                }
            )
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, successMessage = null) }
    }
}
