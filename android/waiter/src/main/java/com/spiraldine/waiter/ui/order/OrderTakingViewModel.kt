package com.spiraldine.waiter.ui.order

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.spiraldine.waiter.data.model.*
import com.spiraldine.waiter.data.repository.WaiterMenuRepository
import com.spiraldine.waiter.data.repository.WaiterOrderRepository
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.UUID

sealed class OrderSubmissionUiState {
    object Idle : OrderSubmissionUiState()
    object Submitting : OrderSubmissionUiState()
    data class Success(val result: ConfirmedOrderResult) : OrderSubmissionUiState()
    data class Error(val message: String, val idempotencyKey: String, val canRetry: Boolean = true) : OrderSubmissionUiState()
}

class OrderTakingViewModel(
    val tenantId: String,
    val branchId: String,
    val table: WaiterTable,
    private val menuRepository: WaiterMenuRepository,
    private val orderRepository: WaiterOrderRepository
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCategoryId = MutableStateFlow<String?>(null)
    val selectedCategoryId: StateFlow<String?> = _selectedCategoryId.asStateFlow()

    private val _submissionState = MutableStateFlow<OrderSubmissionUiState>(OrderSubmissionUiState.Idle)
    val submissionState: StateFlow<OrderSubmissionUiState> = _submissionState.asStateFlow()

    private val _currencySymbol = MutableStateFlow("₹")
    val currencySymbol: StateFlow<String> = _currencySymbol.asStateFlow()

    private val _seatAssignments = MutableStateFlow<Map<String, Int?>>(emptyMap())

    private var activeIdempotencyKey: String? = null

    // Observe active cart from Room database merged with server seat assignments
    val cart: StateFlow<TableCart> = combine(
        orderRepository.getCart(tenantId, branchId, table.id, table.tableNumber, table.sessionId ?: ""),
        _seatAssignments
    ) { tableCart, seatMap ->
        tableCart.copy(
            items = tableCart.items.map { item ->
                val assignedSeat = if (seatMap.containsKey(item.cartItemId)) seatMap[item.cartItemId] else item.seatNumber
                item.copy(seatNumber = assignedSeat)
            }
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = TableCart(
            tenantId = tenantId,
            branchId = branchId,
            tableId = table.id,
            tableNumber = table.tableNumber,
            sessionId = table.sessionId ?: ""
        )
    )

    // Observe Categories and Menu Items from local Room cache
    val categories: StateFlow<List<WaiterMenuCategory>> = menuRepository
        .observeCategories(tenantId)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val menuItems: StateFlow<List<WaiterMenuItem>> = menuRepository
        .observeMenuItems(tenantId, branchId)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    fun observeVariants(itemId: String): Flow<List<WaiterMenuVariant>> {
        return menuRepository.observeVariants(tenantId, itemId)
    }

    fun observeAddons(itemId: String): Flow<List<WaiterMenuAddon>> {
        return menuRepository.observeAddons(tenantId, itemId)
    }

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
    }

    fun selectCategory(categoryId: String?) {
        _selectedCategoryId.value = categoryId
    }

    fun addItemToCart(
        item: WaiterMenuItem,
        variant: WaiterMenuVariant? = null,
        addons: List<WaiterMenuAddon> = emptyList(),
        quantity: Int = 1,
        notes: String = ""
    ) {
        if (!item.isAvailable || !item.isPublished || item.isSoldOut) return
        if (item.priceCents <= 0) return

        viewModelScope.launch {
            orderRepository.addItemToCart(
                tenantId = tenantId,
                branchId = branchId,
                tableId = table.id,
                item = item,
                variant = variant,
                addons = addons,
                quantity = quantity,
                notes = notes
            )
        }
    }

    fun updateQuantity(cartItemId: String, newQuantity: Int) {
        viewModelScope.launch {
            orderRepository.updateQuantity(tenantId, branchId, table.id, cartItemId, newQuantity)
        }
    }

    fun updateSeatNumber(cartItemId: String, seatNumber: Int?) {
        _seatAssignments.value = _seatAssignments.value.toMutableMap().apply {
            this[cartItemId] = seatNumber?.takeIf { it in 1..30 }
        }
    }

    fun removeCartItem(cartItemId: String) {
        _seatAssignments.value = _seatAssignments.value - cartItemId
        viewModelScope.launch {
            orderRepository.removeCartItem(tenantId, branchId, table.id, cartItemId)
        }
    }

    fun clearCart() {
        _seatAssignments.value = emptyMap()
        viewModelScope.launch {
            orderRepository.clearCart(tenantId, branchId, table.id)
        }
    }

    fun submitOrder(specialInstructions: String = "") {
        val currentCart = cart.value
        if (currentCart.isEmpty) return
        if (_submissionState.value is OrderSubmissionUiState.Submitting) return

        // Reuse existing idempotency key if retrying a pending submission, otherwise generate new
        val key = activeIdempotencyKey ?: "IDEMP-ORD-${UUID.randomUUID()}"
        activeIdempotencyKey = key

        _submissionState.value = OrderSubmissionUiState.Submitting

        viewModelScope.launch {
            val orderItems = currentCart.items.mapIndexed { idx, it ->
                OrderItemSubmissionRequest(
                    itemId = it.item.id,
                    orderItemId = "item_${idx + 1}",
                    count = it.quantity,
                    notes = it.notes,
                    station = it.item.station,
                    variantId = it.selectedVariant?.id,
                    addonIds = it.selectedAddons.map { a -> a.id },
                    name = it.item.name,
                    priceCents = it.unitPriceCents,
                    seatNumber = it.seatNumber
                )
            }

            val isAdditional = table.hasActiveOrder
            val request = OrderSubmissionRequest(
                tenantId = tenantId,
                branchId = branchId,
                tableId = table.id,
                tableNumber = table.tableNumber,
                tableName = "Table ${table.tableNumber}",
                sessionId = table.sessionId ?: "SES-${System.currentTimeMillis()}",
                primaryOrderId = null,
                orderSequence = if (isAdditional) 2 else 1,
                isAdditionalOrder = isAdditional,
                idempotencyKey = key,
                orderSource = "waiter",
                orderType = "dine_in",
                specialInstructions = specialInstructions,
                items = orderItems
            )

            val result = orderRepository.submitOrder(request)
            result.fold(
                onSuccess = { confirmed ->
                    activeIdempotencyKey = null
                    _submissionState.value = OrderSubmissionUiState.Success(confirmed)
                },
                onFailure = { error ->
                    _submissionState.value = OrderSubmissionUiState.Error(
                        message = error.message ?: "Failed to submit order.",
                        idempotencyKey = key,
                        canRetry = true
                    )
                }
            )
        }
    }

    fun resetSubmissionState() {
        _submissionState.value = OrderSubmissionUiState.Idle
    }
}
