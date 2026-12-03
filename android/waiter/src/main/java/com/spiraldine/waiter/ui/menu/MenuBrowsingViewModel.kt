package com.spiraldine.waiter.ui.menu

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.spiraldine.waiter.data.model.MenuOrderSummary
import com.spiraldine.waiter.data.model.MenuSelectionItem
import com.spiraldine.waiter.data.model.WaiterMenuAddon
import com.spiraldine.waiter.data.model.WaiterMenuCategory
import com.spiraldine.waiter.data.model.WaiterMenuCombo
import com.spiraldine.waiter.data.model.WaiterMenuItem
import com.spiraldine.waiter.data.model.WaiterMenuVariant
import com.spiraldine.waiter.data.repository.WaiterMenuRepository
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

enum class DietaryFilter { ALL, VEG_ONLY, NON_VEG_ONLY }
enum class AvailabilityFilter { ALL, AVAILABLE_ONLY, SOLD_OUT_ONLY }
enum class SpiceFilter { ALL, MILD, MEDIUM, HOT }
enum class MenuSortOption { RECOMMENDED, BEST_SELLER, PRICE_LOW_TO_HIGH, PRICE_HIGH_TO_LOW, NAME_ASC }

sealed class MenuUiState {
    object Loading : MenuUiState()

    data class Success(
        val categories: List<WaiterMenuCategory>,
        val displayedItems: List<WaiterMenuItem>,
        val allItemsCount: Int,
        val combos: List<WaiterMenuCombo>,
        val selectedCategory: String,
        val searchQuery: String,
        val dietaryFilter: DietaryFilter,
        val availabilityFilter: AvailabilityFilter,
        val spiceFilter: SpiceFilter,
        val sortOption: MenuSortOption,
        val isOffline: Boolean,
        val isRefreshing: Boolean,
        val isStale: Boolean,
        val lastSyncedAt: Long?,
        val syncError: String? = null,
        val selectedItemForDetail: WaiterMenuItem? = null,
        val selectedItemVariants: List<WaiterMenuVariant> = emptyList(),
        val selectedItemAddons: List<WaiterMenuAddon> = emptyList(),
        val orderSummary: MenuOrderSummary = MenuOrderSummary(),
        val currencySymbol: String = "₹"
    ) : MenuUiState()

    data class Empty(
        val message: String = "No menu items found matching the selected filters.",
        val isOffline: Boolean = false,
        val isRefreshing: Boolean = false,
        val categories: List<WaiterMenuCategory> = emptyList()
    ) : MenuUiState()

    data class Error(
        val message: String,
        val canRetry: Boolean = true
    ) : MenuUiState()
}

private data class FilterParams(
    val search: String,
    val category: String,
    val diet: DietaryFilter,
    val avail: AvailabilityFilter,
    val spice: SpiceFilter
)

private data class MenuData(
    val categories: List<WaiterMenuCategory>,
    val items: List<WaiterMenuItem>,
    val combos: List<WaiterMenuCombo>
)

private data class UiExtras(
    val sortOption: MenuSortOption,
    val orderSummary: MenuOrderSummary,
    val selectedItemForDetail: WaiterMenuItem?,
    val selectedItemVariants: List<WaiterMenuVariant>,
    val selectedItemAddons: List<WaiterMenuAddon>
)

/**
 * Production ViewModel for menu browsing in SpiralDine Waiter.
 */
@OptIn(FlowPreview::class)
class MenuBrowsingViewModel(
    val tenantId: String,
    val branchId: String,
    private val repository: WaiterMenuRepository
) : ViewModel() {

    init {
        require(tenantId.isNotBlank()) { "tenantId must not be blank" }
        require(branchId.isNotBlank()) { "branchId must not be blank" }
    }

    private val _uiState = MutableStateFlow<MenuUiState>(MenuUiState.Loading)
    val uiState: StateFlow<MenuUiState> = _uiState.asStateFlow()

    // Internal filter flows
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _debouncedSearch = MutableStateFlow("")
    private val _selectedCategory = MutableStateFlow("ALL")
    private val _dietaryFilter = MutableStateFlow(DietaryFilter.ALL)
    private val _availabilityFilter = MutableStateFlow(AvailabilityFilter.ALL)
    private val _spiceFilter = MutableStateFlow(SpiceFilter.ALL)
    private val _sortOption = MutableStateFlow(MenuSortOption.RECOMMENDED)

    private val _isRefreshing = MutableStateFlow(false)
    private val _isOffline = MutableStateFlow(false)
    private val _isStale = MutableStateFlow(false)
    private val _syncError = MutableStateFlow<String?>(null)
    private val _lastSyncedAt = MutableStateFlow<Long?>(null)
    private val _currencySymbol = MutableStateFlow("₹")

    // Details & Order Summary preparation
    private val _selectedItemForDetail = MutableStateFlow<WaiterMenuItem?>(null)
    private val _selectedItemVariants = MutableStateFlow<List<WaiterMenuVariant>>(emptyList())
    private val _selectedItemAddons = MutableStateFlow<List<WaiterMenuAddon>>(emptyList())
    private val _orderSummary = MutableStateFlow(MenuOrderSummary())

    private var detailVariantsJob: Job? = null
    private var detailAddonsJob: Job? = null
    private var syncJob: Job? = null

    init {
        // Setup search debounce (~200ms)
        _searchQuery
            .debounce(200)
            .distinctUntilChanged()
            .onEach { _debouncedSearch.value = it }
            .launchIn(viewModelScope)

        // Observe Room flows & combine with filters safely
        val menuDataFlow = combine(
            repository.observeCategories(tenantId),
            repository.observeMenuItems(tenantId, branchId),
            repository.observeCombos(tenantId)
        ) { categories, allItems, combos ->
            MenuData(categories, allItems, combos)
        }

        val filterFlow = combine(
            _debouncedSearch,
            _selectedCategory,
            _dietaryFilter,
            _availabilityFilter,
            _spiceFilter
        ) { search, category, diet, avail, spice ->
            FilterParams(search, category, diet, avail, spice)
        }

        val extrasFlow = combine(
            _sortOption,
            _orderSummary,
            _selectedItemForDetail,
            _selectedItemVariants,
            _selectedItemAddons
        ) { sort, summary, detail, variants, addons ->
            UiExtras(sort, summary, detail, variants, addons)
        }

        combine(menuDataFlow, filterFlow, extrasFlow) { data, filters, extras ->
            val categories = data.categories
            val allItems = data.items
            val combos = data.combos

            val filtered = filterAndSortItems(
                items = allItems,
                search = filters.search,
                category = filters.category,
                diet = filters.diet,
                avail = filters.avail,
                spice = filters.spice,
                sort = extras.sortOption
            )

            if (categories.isEmpty() && allItems.isEmpty() && combos.isEmpty()) {
                if (_isRefreshing.value) {
                    MenuUiState.Loading
                } else {
                    MenuUiState.Empty(
                        message = "No menu items available for this branch.",
                        isOffline = _isOffline.value,
                        isRefreshing = _isRefreshing.value,
                        categories = emptyList()
                    )
                }
            } else if (filtered.isEmpty() && (filters.category != "COMBOS" || combos.isEmpty())) {
                MenuUiState.Empty(
                    message = "No dishes found matching your current filters.",
                    isOffline = _isOffline.value,
                    isRefreshing = _isRefreshing.value,
                    categories = categories
                )
            } else {
                MenuUiState.Success(
                    categories = categories,
                    displayedItems = filtered,
                    allItemsCount = allItems.size,
                    combos = combos,
                    selectedCategory = filters.category,
                    searchQuery = _searchQuery.value,
                    dietaryFilter = filters.diet,
                    availabilityFilter = filters.avail,
                    spiceFilter = filters.spice,
                    sortOption = extras.sortOption,
                    isOffline = _isOffline.value,
                    isRefreshing = _isRefreshing.value,
                    isStale = _isStale.value,
                    lastSyncedAt = _lastSyncedAt.value,
                    syncError = _syncError.value,
                    selectedItemForDetail = extras.selectedItemForDetail,
                    selectedItemVariants = extras.selectedItemVariants,
                    selectedItemAddons = extras.selectedItemAddons,
                    orderSummary = extras.orderSummary,
                    currencySymbol = _currencySymbol.value
                )
            }
        }.catch { e ->
            _uiState.value = MenuUiState.Error(e.message ?: "Failed to read menu database")
        }.onEach { state ->
            _uiState.value = state
        }.launchIn(viewModelScope)

        // Initial background sync
        refresh()
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectCategory(categoryId: String) {
        _selectedCategory.value = categoryId
    }

    fun setDietaryFilter(filter: DietaryFilter) {
        _dietaryFilter.value = filter
    }

    fun setAvailabilityFilter(filter: AvailabilityFilter) {
        _availabilityFilter.value = filter
    }

    fun setSpiceFilter(filter: SpiceFilter) {
        _spiceFilter.value = filter
    }

    fun setSortOption(sort: MenuSortOption) {
        _sortOption.value = sort
    }

    fun refresh() {
        if (syncJob?.isActive == true) return

        syncJob = viewModelScope.launch {
            _isRefreshing.value = true
            _syncError.value = null

            val result = repository.syncMenu(tenantId, branchId)
            _isRefreshing.value = false

            if (result.isSuccess) {
                val snapshot = result.getOrThrow()
                _isOffline.value = false
                _isStale.value = false
                _lastSyncedAt.value = snapshot.syncedAt
                _currencySymbol.value = snapshot.currencySymbol
            } else {
                _isOffline.value = true
                _isStale.value = true
                _syncError.value = result.exceptionOrNull()?.message ?: "Menu sync failed"
            }
        }
    }

    fun selectItemForDetail(item: WaiterMenuItem?) {
        _selectedItemForDetail.value = item
        detailVariantsJob?.cancel()
        detailAddonsJob?.cancel()

        if (item == null) {
            _selectedItemVariants.value = emptyList()
            _selectedItemAddons.value = emptyList()
            return
        }

        detailVariantsJob = repository.observeVariants(tenantId, item.id)
            .onEach { _selectedItemVariants.value = it }
            .launchIn(viewModelScope)

        detailAddonsJob = repository.observeAddons(tenantId, item.id)
            .onEach { _selectedItemAddons.value = it }
            .launchIn(viewModelScope)
    }

    fun addItemToSummary(
        item: WaiterMenuItem,
        variant: WaiterMenuVariant? = null,
        addons: List<WaiterMenuAddon> = emptyList(),
        quantity: Int = 1,
        notes: String = ""
    ) {
        if (quantity < 1) return
        val current = _orderSummary.value.items.toMutableList()
        current.add(
            MenuSelectionItem(
                item = item,
                selectedVariant = variant,
                selectedAddons = addons,
                quantity = quantity,
                notes = notes.trim()
            )
        )
        _orderSummary.value = MenuOrderSummary(items = current)
    }

    fun incrementSummaryItem(item: WaiterMenuItem) {
        if (!item.isAvailable || !item.isPublished || item.isSoldOut) return
        val current = _orderSummary.value.items.toMutableList()
        val idx = current.indexOfLast {
            it.item.id == item.id && it.selectedVariant == null && it.selectedAddons.isEmpty() && it.notes.isBlank()
        }.takeIf { it >= 0 } ?: current.indexOfLast { it.item.id == item.id }

        if (idx >= 0) {
            val existing = current[idx]
            current[idx] = existing.copy(quantity = (existing.quantity + 1).coerceAtMost(100))
            _orderSummary.value = MenuOrderSummary(items = current)
        } else {
            addItemToSummary(item = item, quantity = 1)
        }
    }

    fun decrementSummaryItem(item: WaiterMenuItem) {
        val current = _orderSummary.value.items.toMutableList()
        val idx = current.indexOfLast { it.item.id == item.id }
        if (idx >= 0) {
            val existing = current[idx]
            if (existing.quantity > 1) {
                current[idx] = existing.copy(quantity = existing.quantity - 1)
            } else {
                current.removeAt(idx)
            }
            _orderSummary.value = MenuOrderSummary(items = current)
        }
    }

    fun removeItemFromSummary(index: Int) {
        val current = _orderSummary.value.items.toMutableList()
        if (index in current.indices) {
            current.removeAt(index)
            _orderSummary.value = MenuOrderSummary(items = current)
        }
    }

    fun clearSummary() {
        _orderSummary.value = MenuOrderSummary()
    }

    private fun filterAndSortItems(
        items: List<WaiterMenuItem>,
        search: String,
        category: String,
        diet: DietaryFilter,
        avail: AvailabilityFilter,
        spice: SpiceFilter,
        sort: MenuSortOption
    ): List<WaiterMenuItem> {
        val q = search.trim().lowercase()

        return items.filter { item ->
            // Category filter
            if (category != "ALL" && category != "COMBOS" && item.categoryId != category) {
                return@filter false
            }

            // Dietary filter
            if (diet == DietaryFilter.VEG_ONLY && !item.isVeg) return@filter false
            if (diet == DietaryFilter.NON_VEG_ONLY && item.isVeg) return@filter false

            // Availability filter
            if (avail == AvailabilityFilter.AVAILABLE_ONLY && item.isSoldOut) return@filter false
            if (avail == AvailabilityFilter.SOLD_OUT_ONLY && !item.isSoldOut) return@filter false

            // Spice level filter
            if (spice != SpiceFilter.ALL) {
                val itemSpice = item.spiceLevel.lowercase()
                when (spice) {
                    SpiceFilter.MILD -> if (!itemSpice.contains("mild")) return@filter false
                    SpiceFilter.MEDIUM -> if (!itemSpice.contains("med")) return@filter false
                    SpiceFilter.HOT -> if (!itemSpice.contains("hot") && !itemSpice.contains("spicy")) return@filter false
                    SpiceFilter.ALL -> {}
                }
            }

            // Search query (dish name, description, category, tags, allergens)
            if (q.isNotEmpty()) {
                val matchesName = item.name.lowercase().contains(q)
                val matchesDesc = item.description.lowercase().contains(q)
                val matchesCat = item.categoryName.lowercase().contains(q)
                val matchesTags = item.tags.any { it.lowercase().contains(q) }
                if (!matchesName && !matchesDesc && !matchesCat && !matchesTags) {
                    return@filter false
                }
            }

            true
        }.sortedWith { a, b ->
            when (sort) {
                MenuSortOption.RECOMMENDED -> b.isRecommended.compareTo(a.isRecommended)
                MenuSortOption.BEST_SELLER -> b.isBestSeller.compareTo(a.isBestSeller)
                MenuSortOption.PRICE_LOW_TO_HIGH -> a.effectivePriceCents.compareTo(b.effectivePriceCents)
                MenuSortOption.PRICE_HIGH_TO_LOW -> b.effectivePriceCents.compareTo(a.effectivePriceCents)
                MenuSortOption.NAME_ASC -> a.name.compareTo(b.name, ignoreCase = true)
            }
        }
    }
}
