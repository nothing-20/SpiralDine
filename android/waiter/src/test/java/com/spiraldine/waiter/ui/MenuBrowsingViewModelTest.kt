package com.spiraldine.waiter.ui

import com.spiraldine.waiter.data.model.*
import com.spiraldine.waiter.data.repository.WaiterMenuRepository
import com.spiraldine.waiter.ui.menu.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MenuBrowsingViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private class FakeMenuRepository : WaiterMenuRepository {
        val categoriesFlow = MutableStateFlow<List<WaiterMenuCategory>>(emptyList())
        val itemsFlow = MutableStateFlow<List<WaiterMenuItem>>(emptyList())
        val variantsFlow = MutableStateFlow<List<WaiterMenuVariant>>(emptyList())
        val addonsFlow = MutableStateFlow<List<WaiterMenuAddon>>(emptyList())
        val combosFlow = MutableStateFlow<List<WaiterMenuCombo>>(emptyList())

        var syncResult: Result<WaiterMenuSnapshot> = Result.success(
            WaiterMenuSnapshot(
                tenantId = "tenant_1",
                branchId = "branch_main",
                syncedAt = 1716200000000L,
                categories = emptyList(),
                items = emptyList(),
                variants = emptyList(),
                addons = emptyList(),
                combos = emptyList()
            )
        )
        var syncCount = 0

        override fun observeCategories(tenantId: String): Flow<List<WaiterMenuCategory>> = categoriesFlow
        override fun observeMenuItems(tenantId: String, branchId: String): Flow<List<WaiterMenuItem>> = itemsFlow
        override fun observeMenuItemsByCategory(tenantId: String, branchId: String, categoryId: String): Flow<List<WaiterMenuItem>> =
            itemsFlow.map { list -> list.filter { it.categoryId == categoryId } }

        override fun observeVariants(tenantId: String, itemId: String): Flow<List<WaiterMenuVariant>> =
            variantsFlow.map { list -> list.filter { it.itemId == itemId } }

        override fun observeAddons(tenantId: String, itemId: String): Flow<List<WaiterMenuAddon>> =
            addonsFlow.map { list -> list.filter { it.itemId == itemId || it.isGlobal } }

        override fun observeCombos(tenantId: String): Flow<List<WaiterMenuCombo>> = combosFlow

        override suspend fun syncMenu(tenantId: String, branchId: String): Result<WaiterMenuSnapshot> {
            syncCount++
            return syncResult
        }

        override suspend fun clearTenantCache(tenantId: String) {}
        override suspend fun clearAllCache() {}
    }

    private lateinit var repository: FakeMenuRepository
    private lateinit var viewModel: MenuBrowsingViewModel

    private val sampleCategories = listOf(
        WaiterMenuCategory("CAT-01", "tenant_1", "Starters", "Snacks", 1, true, null),
        WaiterMenuCategory("CAT-02", "tenant_1", "Main Course", "Entrees", 2, true, null)
    )

    private val sampleItems = listOf(
        WaiterMenuItem(
            id = "ITEM-01",
            tenantId = "tenant_1",
            branchId = "branch_main",
            name = "Crispy Paneer",
            description = "Gluten-Free cottage cheese cubes",
            categoryId = "CAT-01",
            categoryName = "Starters",
            priceCents = 1200,
            discountPriceCents = 1000,
            imageUrl = null,
            preparationTimeMinutes = 15,
            isVeg = true,
            isAvailable = true,
            isPublished = true,
            isBestSeller = true,
            isRecommended = false,
            spiceLevel = "medium",
            tags = listOf("Gluten-Free", "Vegetarian"),
            station = "Grill",
            preparationMethod = "fresh",
            availableServings = null,
            lowStockThreshold = null,
            autoUnavailable = true,
            showServingsToStaff = true,
            allowRefill = true,
            updatedAt = 1716200000000L
        ),
        WaiterMenuItem(
            id = "ITEM-02",
            tenantId = "tenant_1",
            branchId = "branch_main",
            name = "Chicken Biryani",
            description = "Spicy basmati rice layered with chicken",
            categoryId = "CAT-02",
            categoryName = "Main Course",
            priceCents = 1800,
            discountPriceCents = null,
            imageUrl = null,
            preparationTimeMinutes = 25,
            isVeg = false,
            isAvailable = true,
            isPublished = true,
            isBestSeller = false,
            isRecommended = true,
            spiceLevel = "hot",
            tags = listOf("Non-Veg", "Chef Special"),
            station = "Pantry",
            preparationMethod = "batch",
            availableServings = 4,
            lowStockThreshold = 2,
            autoUnavailable = true,
            showServingsToStaff = true,
            allowRefill = true,
            updatedAt = 1716200000000L
        )
    )

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        repository = FakeMenuRepository()
        viewModel = MenuBrowsingViewModel(
            tenantId = "tenant_1",
            branchId = "branch_main",
            repository = repository
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun testInitialLoadingAndSuccessfulDataObservation() = runTest {
        repository.categoriesFlow.value = sampleCategories
        repository.itemsFlow.value = sampleItems
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state is MenuUiState.Success)
        val success = state as MenuUiState.Success
        assertEquals(2, success.categories.size)
        assertEquals(2, success.displayedItems.size)
    }

    @Test
    fun testSearchFilteringByDishNameAndAllergens() = runTest {
        repository.categoriesFlow.value = sampleCategories
        repository.itemsFlow.value = sampleItems
        advanceUntilIdle()

        // Search by dish name
        viewModel.setSearchQuery("Paneer")
        advanceUntilIdle()
        var success = viewModel.uiState.value as MenuUiState.Success
        assertEquals(1, success.displayedItems.size)
        assertEquals("ITEM-01", success.displayedItems[0].id)

        // Search by allergen in tags
        viewModel.setSearchQuery("gluten-free")
        advanceUntilIdle()
        success = viewModel.uiState.value as MenuUiState.Success
        assertEquals(1, success.displayedItems.size)
        assertEquals("ITEM-01", success.displayedItems[0].id)
    }

    @Test
    fun testDietaryFilter() = runTest {
        repository.categoriesFlow.value = sampleCategories
        repository.itemsFlow.value = sampleItems
        advanceUntilIdle()

        viewModel.setDietaryFilter(DietaryFilter.VEG_ONLY)
        advanceUntilIdle()
        var success = viewModel.uiState.value as MenuUiState.Success
        assertEquals(1, success.displayedItems.size)
        assertTrue(success.displayedItems[0].isVeg)

        viewModel.setDietaryFilter(DietaryFilter.NON_VEG_ONLY)
        advanceUntilIdle()
        success = viewModel.uiState.value as MenuUiState.Success
        assertEquals(1, success.displayedItems.size)
        assertFalse(success.displayedItems[0].isVeg)
    }

    @Test
    fun testCategoryFilter() = runTest {
        repository.categoriesFlow.value = sampleCategories
        repository.itemsFlow.value = sampleItems
        advanceUntilIdle()

        viewModel.selectCategory("CAT-02")
        advanceUntilIdle()
        val success = viewModel.uiState.value as MenuUiState.Success
        assertEquals(1, success.displayedItems.size)
        assertEquals("ITEM-02", success.displayedItems[0].id)
    }

    @Test
    fun testSortingOptions() = runTest {
        repository.categoriesFlow.value = sampleCategories
        repository.itemsFlow.value = sampleItems
        advanceUntilIdle()

        // Price Low to High
        viewModel.setSortOption(MenuSortOption.PRICE_LOW_TO_HIGH)
        advanceUntilIdle()
        var success = viewModel.uiState.value as MenuUiState.Success
        assertEquals("ITEM-01", success.displayedItems[0].id)

        // Price High to Low
        viewModel.setSortOption(MenuSortOption.PRICE_HIGH_TO_LOW)
        advanceUntilIdle()
        success = viewModel.uiState.value as MenuUiState.Success
        assertEquals("ITEM-02", success.displayedItems[0].id)
    }

    @Test
    fun testOrderSummaryPreparationCalculation() = runTest {
        repository.categoriesFlow.value = sampleCategories
        repository.itemsFlow.value = sampleItems
        advanceUntilIdle()

        val paneer = sampleItems[0]
        val variantLarge = WaiterMenuVariant("VAR-L", "tenant_1", paneer.id, "Large Portion", 1600, null, true)
        val addonChutney = WaiterMenuAddon("ADD-1", "tenant_1", paneer.id, "Mint Chutney", 100, true, false, emptyList())

        // Add 2x Paneer Large + Chutney: (1600 + 100) * 2 = 3400 cents
        viewModel.addItemToSummary(
            item = paneer,
            variant = variantLarge,
            addons = listOf(addonChutney),
            quantity = 2,
            notes = "Extra hot"
        )
        advanceUntilIdle()

        val success = viewModel.uiState.value as MenuUiState.Success
        val summary = success.orderSummary
        assertEquals(2, summary.totalCount)
        assertEquals(3400L, summary.estimatedSubtotalCents)
        assertEquals("Extra hot", summary.items[0].notes)

        // Clear summary
        viewModel.clearSummary()
        advanceUntilIdle()
        val cleared = viewModel.uiState.value as MenuUiState.Success
        assertTrue(cleared.orderSummary.isEmpty)
    }

    @Test
    fun testOfflineAndStaleCacheStateOnSyncFailure() = runTest {
        repository.categoriesFlow.value = sampleCategories
        repository.itemsFlow.value = sampleItems
        repository.syncResult = Result.failure(Exception("Network outage"))

        viewModel.refresh()
        advanceUntilIdle()

        val state = viewModel.uiState.value as MenuUiState.Success
        assertTrue(state.isOffline)
        assertTrue(state.isStale)
        assertNotNull(state.syncError)
        // Cached data is still visible
        assertEquals(2, state.displayedItems.size)
    }

    @Test
    fun testCurrencySymbolUpdatedOnSync() = runTest {
        repository.categoriesFlow.value = sampleCategories
        repository.itemsFlow.value = sampleItems
        repository.syncResult = Result.success(
            WaiterMenuSnapshot(
                tenantId = "tenant_1",
                branchId = "branch_main",
                syncedAt = 1716200000000L,
                categories = sampleCategories,
                items = sampleItems,
                variants = emptyList(),
                addons = emptyList(),
                combos = emptyList(),
                currency = "AED",
                currencySymbol = "AED"
            )
        )

        viewModel.refresh()
        advanceUntilIdle()

        val state = viewModel.uiState.value as MenuUiState.Success
        assertEquals("AED", state.currencySymbol)
    }
}
