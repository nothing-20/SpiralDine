package com.spiraldine.waiter.ui.service

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.spiraldine.waiter.data.model.AlertCategory
import com.spiraldine.waiter.data.model.AlertStatus
import com.spiraldine.waiter.data.model.WaiterServiceAlert
import com.spiraldine.waiter.data.repository.WaiterServiceRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

data class ServiceAlertsUiState(
    val selectedCategory: AlertCategory = AlertCategory.PICKUP,
    val allAlerts: List<WaiterServiceAlert> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val actionInProgressId: String? = null,
    val currentTimeMillis: Long = System.currentTimeMillis()
) {
    val pickupAlerts: List<WaiterServiceAlert>
        get() = allAlerts.filter { it.category == AlertCategory.PICKUP && it.status != AlertStatus.RESOLVED }

    val assistanceAlerts: List<WaiterServiceAlert>
        get() = allAlerts.filter { it.category == AlertCategory.ASSISTANCE && it.status != AlertStatus.RESOLVED }

    val displayedAlerts: List<WaiterServiceAlert>
        get() = when (selectedCategory) {
            AlertCategory.PICKUP -> pickupAlerts.sortedByDescending { it.getElapsedSeconds(currentTimeMillis) }
            AlertCategory.ASSISTANCE -> assistanceAlerts.sortedWith(
                compareBy<WaiterServiceAlert> { it.status == AlertStatus.IN_PROGRESS }
                    .thenByDescending { it.getElapsedSeconds(currentTimeMillis) }
            )
        }

    val totalPendingCount: Int
        get() = pickupAlerts.size + assistanceAlerts.filter { it.status == AlertStatus.PENDING }.size
}

class ServiceAlertsViewModel(
    private val tenantId: String,
    private val branchId: String,
    private val repository: WaiterServiceRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ServiceAlertsUiState())
    val uiState: StateFlow<ServiceAlertsUiState> = _uiState.asStateFlow()

    init {
        // 1. Observe local database stream
        viewModelScope.launch {
            repository.observeAlerts(tenantId, branchId).collect { alerts ->
                _uiState.update { it.copy(allAlerts = alerts) }
            }
        }

        // 2. Initial sync from backend
        syncAlerts()

        // 3. Periodic ticking timer for urgency countdowns & background sync every 10 seconds
        viewModelScope.launch {
            var tickCount = 0
            while (isActive) {
                delay(1000)
                _uiState.update { it.copy(currentTimeMillis = System.currentTimeMillis()) }
                tickCount++
                if (tickCount % 10 == 0) {
                    syncAlerts(showLoading = false)
                }
            }
        }
    }

    fun selectCategory(category: AlertCategory) {
        _uiState.update { it.copy(selectedCategory = category) }
    }

    fun syncAlerts(showLoading: Boolean = true) {
        viewModelScope.launch {
            if (showLoading) {
                _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            }
            val result = repository.syncAlerts(tenantId, branchId)
            _uiState.update {
                it.copy(
                    isLoading = false,
                    errorMessage = result.exceptionOrNull()?.message
                )
            }
        }
    }

    fun claimAlert(alert: WaiterServiceAlert) {
        viewModelScope.launch {
            _uiState.update { it.copy(actionInProgressId = alert.alertId, errorMessage = null) }
            val idempotencyKey = "claim_${alert.alertId}_${UUID.randomUUID().toString().substring(0, 8)}"
            val result = repository.claimAlert(tenantId, branchId, alert.alertId, idempotencyKey)
            _uiState.update {
                it.copy(
                    actionInProgressId = null,
                    errorMessage = result.exceptionOrNull()?.message
                )
            }
        }
    }

    fun resolveAlert(alert: WaiterServiceAlert) {
        viewModelScope.launch {
            _uiState.update { it.copy(actionInProgressId = alert.alertId, errorMessage = null) }
            val idempotencyKey = "resolve_${alert.alertId}_${UUID.randomUUID().toString().substring(0, 8)}"
            val result = repository.resolveAlert(tenantId, branchId, alert.alertId, idempotencyKey)
            _uiState.update {
                it.copy(
                    actionInProgressId = null,
                    errorMessage = result.exceptionOrNull()?.message
                )
            }
        }
    }

    fun markOrderDelivered(alert: WaiterServiceAlert) {
        val targetOrderId = alert.orderId ?: alert.alertId
        viewModelScope.launch {
            _uiState.update { it.copy(actionInProgressId = alert.alertId, errorMessage = null) }
            val idempotencyKey = "deliver_${targetOrderId}_${UUID.randomUUID().toString().substring(0, 8)}"
            val result = repository.markOrderDelivered(tenantId, branchId, targetOrderId, idempotencyKey)
            _uiState.update {
                it.copy(
                    actionInProgressId = null,
                    errorMessage = result.exceptionOrNull()?.message
                )
            }
        }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }
}
