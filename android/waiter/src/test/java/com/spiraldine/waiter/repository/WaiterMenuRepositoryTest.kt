package com.spiraldine.waiter.repository

import com.spiraldine.waiter.data.api.AuthenticatedApiClient
import com.spiraldine.waiter.data.datasource.WaiterMenuRemoteDataSource
import com.spiraldine.waiter.data.local.dao.WaiterMenuDao
import com.spiraldine.waiter.data.local.entity.*
import com.spiraldine.waiter.data.model.WaiterMenuSnapshot
import com.spiraldine.waiter.data.repository.WaiterMenuRepositoryImpl
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class WaiterMenuRepositoryTest {

    private class FakeMenuDao : WaiterMenuDao {
        val categoriesMap = mutableMapOf<Pair<String, String>, WaiterCategoryEntity>()
        val itemsMap = mutableMapOf<Pair<String, String>, WaiterMenuItemEntity>()
        val variantsMap = mutableMapOf<Pair<String, String>, WaiterVariantEntity>()
        val addonsMap = mutableMapOf<Pair<String, String>, WaiterAddonEntity>()
        val combosMap = mutableMapOf<Pair<String, String>, WaiterComboEntity>()

        val categoriesFlow = MutableStateFlow<List<WaiterCategoryEntity>>(emptyList())
        val itemsFlow = MutableStateFlow<List<WaiterMenuItemEntity>>(emptyList())
        val variantsFlow = MutableStateFlow<List<WaiterVariantEntity>>(emptyList())
        val addonsFlow = MutableStateFlow<List<WaiterAddonEntity>>(emptyList())
        val combosFlow = MutableStateFlow<List<WaiterComboEntity>>(emptyList())

        fun updateFlows() {
            categoriesFlow.value = categoriesMap.values.toList()
            itemsFlow.value = itemsMap.values.toList()
            variantsFlow.value = variantsMap.values.toList()
            addonsFlow.value = addonsMap.values.toList()
            combosFlow.value = combosMap.values.toList()
        }

        override fun observeCategories(tenantId: String): Flow<List<WaiterCategoryEntity>> {
            return categoriesFlow.map { list -> list.filter { it.tenantId == tenantId && it.isActive } }
        }

        override fun observeMenuItems(tenantId: String, branchId: String): Flow<List<WaiterMenuItemEntity>> {
            return itemsFlow.map { list ->
                list.filter {
                    it.tenantId == tenantId && it.isPublished &&
                    (it.branchId.isNullOrEmpty() || it.branchId == branchId || branchId == "*" || branchId == "all")
                }
            }
        }

        override fun observeMenuItemsByCategory(tenantId: String, branchId: String, categoryId: String): Flow<List<WaiterMenuItemEntity>> {
            return itemsFlow.map { list ->
                list.filter { it.tenantId == tenantId && it.categoryId == categoryId && it.isPublished }
            }
        }

        override fun observeVariantsForItem(tenantId: String, itemId: String): Flow<List<WaiterVariantEntity>> {
            return variantsFlow.map { list -> list.filter { it.tenantId == tenantId && it.itemId == itemId } }
        }

        override fun observeAddonsForItem(tenantId: String, itemId: String): Flow<List<WaiterAddonEntity>> {
            return addonsFlow.map { list -> list.filter { it.tenantId == tenantId && (it.itemId == itemId || it.isGlobal) } }
        }

        override fun observeCombos(tenantId: String): Flow<List<WaiterComboEntity>> {
            return combosFlow.map { list -> list.filter { it.tenantId == tenantId && it.isPublished } }
        }

        override suspend fun insertCategories(categories: List<WaiterCategoryEntity>) {
            categories.forEach { categoriesMap[Pair(it.tenantId, it.id)] = it }
            updateFlows()
        }

        override suspend fun insertItems(items: List<WaiterMenuItemEntity>) {
            items.forEach { itemsMap[Pair(it.tenantId, it.id)] = it }
            updateFlows()
        }

        override suspend fun insertVariants(variants: List<WaiterVariantEntity>) {
            variants.forEach { variantsMap[Pair(it.tenantId, it.id)] = it }
            updateFlows()
        }

        override suspend fun insertAddons(addons: List<WaiterAddonEntity>) {
            addons.forEach { addonsMap[Pair(it.tenantId, it.id)] = it }
            updateFlows()
        }

        override suspend fun insertCombos(combos: List<WaiterComboEntity>) {
            combos.forEach { combosMap[Pair(it.tenantId, it.id)] = it }
            updateFlows()
        }

        override suspend fun deleteCategoriesByTenant(tenantId: String) {
            categoriesMap.keys.filter { it.first == tenantId }.forEach { categoriesMap.remove(it) }
            updateFlows()
        }

        override suspend fun deleteItemsByTenant(tenantId: String) {
            itemsMap.keys.filter { it.first == tenantId }.forEach { itemsMap.remove(it) }
            updateFlows()
        }

        override suspend fun deleteItemsByTenantAndBranch(tenantId: String, branchId: String) {
            itemsMap.keys.filter {
                val item = itemsMap[it]
                it.first == tenantId && (item?.branchId == branchId || item?.branchId.isNullOrEmpty())
            }.forEach { itemsMap.remove(it) }
            updateFlows()
        }

        override suspend fun deleteVariantsByTenant(tenantId: String) {
            variantsMap.keys.filter { it.first == tenantId }.forEach { variantsMap.remove(it) }
            updateFlows()
        }

        override suspend fun deleteAddonsByTenant(tenantId: String) {
            addonsMap.keys.filter { it.first == tenantId }.forEach { addonsMap.remove(it) }
            updateFlows()
        }

        override suspend fun deleteCombosByTenant(tenantId: String) {
            combosMap.keys.filter { it.first == tenantId }.forEach { combosMap.remove(it) }
            updateFlows()
        }

        override suspend fun syncMenu(
            tenantId: String,
            branchId: String,
            categories: List<WaiterCategoryEntity>,
            items: List<WaiterMenuItemEntity>,
            variants: List<WaiterVariantEntity>,
            addons: List<WaiterAddonEntity>,
            combos: List<WaiterComboEntity>
        ) {
            deleteCategoriesByTenant(tenantId)
            if (branchId == "*" || branchId == "all" || branchId.isBlank()) {
                deleteItemsByTenant(tenantId)
            } else {
                deleteItemsByTenantAndBranch(tenantId, branchId)
            }
            deleteVariantsByTenant(tenantId)
            deleteAddonsByTenant(tenantId)
            deleteCombosByTenant(tenantId)

            insertCategories(categories)
            insertItems(items)
            insertVariants(variants)
            insertAddons(addons)
            insertCombos(combos)
        }

        override suspend fun syncMenu(
            tenantId: String,
            categories: List<WaiterCategoryEntity>,
            items: List<WaiterMenuItemEntity>,
            variants: List<WaiterVariantEntity>,
            addons: List<WaiterAddonEntity>,
            combos: List<WaiterComboEntity>
        ) {
            syncMenu(tenantId, "*", categories, items, variants, addons, combos)
        }

        override suspend fun clearAllCategories() { categoriesMap.clear(); updateFlows() }
        override suspend fun clearAllItems() { itemsMap.clear(); updateFlows() }
        override suspend fun clearAllVariants() { variantsMap.clear(); updateFlows() }
        override suspend fun clearAllAddons() { addonsMap.clear(); updateFlows() }
        override suspend fun clearAllCombos() { combosMap.clear(); updateFlows() }
        override suspend fun clearAll() {
            categoriesMap.clear()
            itemsMap.clear()
            variantsMap.clear()
            addonsMap.clear()
            combosMap.clear()
            updateFlows()
        }
        override suspend fun clearTenantMenu(tenantId: String) {
            deleteCategoriesByTenant(tenantId)
            deleteItemsByTenant(tenantId)
            deleteVariantsByTenant(tenantId)
            deleteAddonsByTenant(tenantId)
            deleteCombosByTenant(tenantId)
        }
    }

    private class MockApiClient : AuthenticatedApiClient() {
        var responseToReturn: Result<String> = Result.success("{}")

        override suspend fun get(path: String): Result<String> {
            return responseToReturn
        }
    }

    private lateinit var fakeDao: FakeMenuDao
    private lateinit var mockApiClient: MockApiClient
    private lateinit var repository: WaiterMenuRepositoryImpl

    @Before
    fun setup() {
        fakeDao = FakeMenuDao()
        mockApiClient = MockApiClient()
        val remoteDataSource = WaiterMenuRemoteDataSource(mockApiClient)
        repository = WaiterMenuRepositoryImpl(fakeDao, remoteDataSource)
    }

    @Test
    fun testSuccessfulMenuSyncPersistsToDao() = runBlocking {
        val serverJson = JSONObject().apply {
            put("success", true)
            put("tenantId", "rest_01")
            put("branchId", "branch_downtown")
            put("syncedAt", 1716200000000L)
            put("categories", JSONArray().apply {
                put(JSONObject().apply {
                    put("id", "CAT-1")
                    put("name", "Starters")
                    put("displayOrder", 1)
                    put("isActive", true)
                })
            })
            put("items", JSONArray().apply {
                put(JSONObject().apply {
                    put("id", "ITEM-1")
                    put("name", "Spring Rolls")
                    put("categoryId", "CAT-1")
                    put("categoryName", "Starters")
                    put("priceCents", 750)
                    put("isVeg", true)
                    put("isAvailable", true)
                    put("isPublished", true)
                })
            })
            put("variants", JSONArray())
            put("addons", JSONArray())
            put("combos", JSONArray())
        }

        mockApiClient.responseToReturn = Result.success(serverJson.toString())

        val result = repository.syncMenu("rest_01", "branch_downtown")
        assertTrue(result.isSuccess)

        val items = repository.observeMenuItems("rest_01", "branch_downtown").first()
        assertEquals(1, items.size)
        assertEquals("ITEM-1", items[0].id)
        assertEquals(750L, items[0].priceCents)
    }

    @Test
    fun testNetworkOutagePreservesLocalRoomCache() = runBlocking {
        // Pre-populate Room cache with existing valid records
        fakeDao.insertCategories(listOf(WaiterCategoryEntity(tenantId = "rest_01", id = "CAT-CACHED", name = "Cached Cat")))
        fakeDao.insertItems(listOf(WaiterMenuItemEntity(tenantId = "rest_01", id = "ITEM-CACHED", name = "Cached Dish", categoryId = "CAT-CACHED", categoryName = "Cached Cat", priceCents = 1200)))

        // Network returns failure
        mockApiClient.responseToReturn = Result.failure(Exception("503 Service Unavailable"))

        val syncResult = repository.syncMenu("rest_01", "branch_downtown")
        assertTrue(syncResult.isFailure)

        // Existing cache MUST be preserved
        val cachedItems = repository.observeMenuItems("rest_01", "branch_downtown").first()
        assertEquals(1, cachedItems.size)
        assertEquals("ITEM-CACHED", cachedItems[0].id)
    }

    @Test
    fun testSessionCacheCleanup() = runBlocking {
        fakeDao.insertCategories(listOf(WaiterCategoryEntity(tenantId = "rest_01", id = "CAT-1", name = "Cat 1")))
        fakeDao.insertItems(listOf(WaiterMenuItemEntity(tenantId = "rest_01", id = "ITEM-1", name = "Item 1", categoryId = "CAT-1", categoryName = "Cat 1", priceCents = 1000)))

        repository.clearAllCache()

        val items = repository.observeMenuItems("rest_01", "branch_downtown").first()
        assertTrue(items.isEmpty())
    }
}
