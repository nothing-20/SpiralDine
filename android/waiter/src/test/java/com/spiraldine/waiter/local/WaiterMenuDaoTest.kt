package com.spiraldine.waiter.local

import com.spiraldine.waiter.data.local.dao.WaiterMenuDao
import com.spiraldine.waiter.data.local.entity.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class WaiterMenuDaoTest {

    private class FakeWaiterMenuDao : WaiterMenuDao {
        val categoriesFlow = MutableStateFlow<Map<Pair<String, String>, WaiterCategoryEntity>>(emptyMap())
        val itemsFlow = MutableStateFlow<Map<Pair<String, String>, WaiterMenuItemEntity>>(emptyMap())
        val variantsFlow = MutableStateFlow<Map<Pair<String, String>, WaiterVariantEntity>>(emptyMap())
        val addonsFlow = MutableStateFlow<Map<Pair<String, String>, WaiterAddonEntity>>(emptyMap())
        val combosFlow = MutableStateFlow<Map<Pair<String, String>, WaiterComboEntity>>(emptyMap())

        override fun observeCategories(tenantId: String): Flow<List<WaiterCategoryEntity>> {
            return categoriesFlow.map { map ->
                map.values.filter { it.tenantId == tenantId && it.isActive }
                    .sortedWith(compareBy({ it.displayOrder }, { it.name }))
            }
        }

        override fun observeMenuItems(tenantId: String, branchId: String): Flow<List<WaiterMenuItemEntity>> {
            return itemsFlow.map { map ->
                map.values.filter {
                    it.tenantId == tenantId && it.isPublished &&
                    (it.branchId.isNullOrEmpty() || it.branchId == branchId || branchId == "*" || branchId == "all")
                }.sortedBy { it.name }
            }
        }

        override fun observeMenuItemsByCategory(
            tenantId: String,
            branchId: String,
            categoryId: String
        ): Flow<List<WaiterMenuItemEntity>> {
            return itemsFlow.map { map ->
                map.values.filter {
                    it.tenantId == tenantId && it.categoryId == categoryId && it.isPublished &&
                    (it.branchId.isNullOrEmpty() || it.branchId == branchId || branchId == "*" || branchId == "all")
                }.sortedBy { it.name }
            }
        }

        override fun observeVariantsForItem(tenantId: String, itemId: String): Flow<List<WaiterVariantEntity>> {
            return variantsFlow.map { map ->
                map.values.filter { it.tenantId == tenantId && it.itemId == itemId }
                    .sortedBy { it.priceCents }
            }
        }

        override fun observeAddonsForItem(tenantId: String, itemId: String): Flow<List<WaiterAddonEntity>> {
            return addonsFlow.map { map ->
                map.values.filter {
                    it.tenantId == tenantId && (it.itemId == itemId || it.isGlobal || it.applicableItemsJson.contains(itemId))
                }.sortedBy { it.name }
            }
        }

        override fun observeCombos(tenantId: String): Flow<List<WaiterComboEntity>> {
            return combosFlow.map { map ->
                map.values.filter { it.tenantId == tenantId && it.isPublished }
                    .sortedBy { it.name }
            }
        }

        override suspend fun insertCategories(categories: List<WaiterCategoryEntity>) {
            val curr = categoriesFlow.value.toMutableMap()
            categories.forEach { curr[Pair(it.tenantId, it.id)] = it }
            categoriesFlow.value = curr
        }

        override suspend fun insertItems(items: List<WaiterMenuItemEntity>) {
            val curr = itemsFlow.value.toMutableMap()
            items.forEach { curr[Pair(it.tenantId, it.id)] = it }
            itemsFlow.value = curr
        }

        override suspend fun insertVariants(variants: List<WaiterVariantEntity>) {
            val curr = variantsFlow.value.toMutableMap()
            variants.forEach { curr[Pair(it.tenantId, it.id)] = it }
            variantsFlow.value = curr
        }

        override suspend fun insertAddons(addons: List<WaiterAddonEntity>) {
            val curr = addonsFlow.value.toMutableMap()
            addons.forEach { curr[Pair(it.tenantId, it.id)] = it }
            addonsFlow.value = curr
        }

        override suspend fun insertCombos(combos: List<WaiterComboEntity>) {
            val curr = combosFlow.value.toMutableMap()
            combos.forEach { curr[Pair(it.tenantId, it.id)] = it }
            combosFlow.value = curr
        }

        override suspend fun deleteCategoriesByTenant(tenantId: String) {
            val curr = categoriesFlow.value.toMutableMap()
            curr.keys.filter { it.first == tenantId }.forEach { curr.remove(it) }
            categoriesFlow.value = curr
        }

        override suspend fun deleteItemsByTenant(tenantId: String) {
            val curr = itemsFlow.value.toMutableMap()
            curr.keys.filter { it.first == tenantId }.forEach { curr.remove(it) }
            itemsFlow.value = curr
        }

        override suspend fun deleteItemsByTenantAndBranch(tenantId: String, branchId: String) {
            val curr = itemsFlow.value.toMutableMap()
            curr.keys.filter {
                val item = itemsFlow.value[it]
                it.first == tenantId && (item?.branchId == branchId || item?.branchId.isNullOrEmpty())
            }.forEach { curr.remove(it) }
            itemsFlow.value = curr
        }

        override suspend fun deleteVariantsByTenant(tenantId: String) {
            val curr = variantsFlow.value.toMutableMap()
            curr.keys.filter { it.first == tenantId }.forEach { curr.remove(it) }
            variantsFlow.value = curr
        }

        override suspend fun deleteAddonsByTenant(tenantId: String) {
            val curr = addonsFlow.value.toMutableMap()
            curr.keys.filter { it.first == tenantId }.forEach { curr.remove(it) }
            addonsFlow.value = curr
        }

        override suspend fun deleteCombosByTenant(tenantId: String) {
            val curr = combosFlow.value.toMutableMap()
            curr.keys.filter { it.first == tenantId }.forEach { curr.remove(it) }
            combosFlow.value = curr
        }

        override suspend fun clearAllCategories() {
            categoriesFlow.value = emptyMap()
        }

        override suspend fun clearAllItems() {
            itemsFlow.value = emptyMap()
        }

        override suspend fun clearAllVariants() {
            variantsFlow.value = emptyMap()
        }

        override suspend fun clearAllAddons() {
            addonsFlow.value = emptyMap()
        }

        override suspend fun clearAllCombos() {
            combosFlow.value = emptyMap()
        }
    }

    private lateinit var dao: FakeWaiterMenuDao

    @Before
    fun setup() {
        dao = FakeWaiterMenuDao()
    }

    @Test
    fun testEntityDomainMapping() {
        val catEntity = WaiterCategoryEntity(
            tenantId = "tenant_1",
            id = "cat_1",
            name = "Starters",
            description = "Appetizers",
            displayOrder = 1,
            isActive = true
        )
        val catDomain = catEntity.toDomainModel()
        assertEquals("cat_1", catDomain.id)
        assertEquals("Starters", catDomain.name)

        val itemEntity = WaiterMenuItemEntity(
            tenantId = "tenant_1",
            id = "item_1",
            name = "Garlic Bread",
            description = "Warm toasted baguette",
            categoryId = "cat_1",
            categoryName = "Starters",
            priceCents = 650,
            discountPriceCents = 550,
            tagsJson = "[\"Vegetarian\", \"Chef Special\"]",
            preparationMethod = "batch",
            availableServings = 4,
            lowStockThreshold = 2
        )
        val itemDomain = itemEntity.toDomainModel()
        assertEquals("item_1", itemDomain.id)
        assertEquals(650L, itemDomain.priceCents)
        assertEquals(550L, itemDomain.discountPriceCents)
        assertEquals(550L, itemDomain.effectivePriceCents)
        assertEquals(2, itemDomain.tags.size)
        assertTrue(itemDomain.tags.contains("Vegetarian"))
        assertFalse(itemDomain.isSoldOut)
        assertFalse(itemDomain.isLowStock)
    }

    @Test
    fun testSoldOutCalculations() {
        val soldOutEntity = WaiterMenuItemEntity(
            tenantId = "tenant_1",
            id = "item_sold_out",
            name = "Biryani",
            categoryId = "cat_1",
            categoryName = "Main",
            priceCents = 1500,
            preparationMethod = "batch",
            availableServings = 0,
            autoUnavailable = true
        )
        val domain = soldOutEntity.toDomainModel()
        assertTrue(domain.isSoldOut)
    }

    @Test
    fun testTransactionalMenuSyncAndTenantIsolation() = runBlocking {
        val tenantA = "tenant_alpha"
        val tenantB = "tenant_beta"

        dao.syncMenu(
            tenantId = tenantA,
            categories = listOf(
                WaiterCategoryEntity(tenantId = tenantA, id = "cat_a1", name = "Starters", displayOrder = 1)
            ),
            items = listOf(
                WaiterMenuItemEntity(tenantId = tenantA, id = "item_a1", name = "Dish A", categoryId = "cat_a1", categoryName = "Starters", priceCents = 1000)
            ),
            variants = emptyList(),
            addons = emptyList(),
            combos = emptyList()
        )

        dao.syncMenu(
            tenantId = tenantB,
            categories = listOf(
                WaiterCategoryEntity(tenantId = tenantB, id = "cat_b1", name = "Drinks", displayOrder = 1)
            ),
            items = listOf(
                WaiterMenuItemEntity(tenantId = tenantB, id = "item_b1", name = "Dish B", categoryId = "cat_b1", categoryName = "Drinks", priceCents = 500)
            ),
            variants = emptyList(),
            addons = emptyList(),
            combos = emptyList()
        )

        val itemsA = dao.observeMenuItems(tenantA, "main").first()
        val itemsB = dao.observeMenuItems(tenantB, "main").first()

        assertEquals(1, itemsA.size)
        assertEquals("item_a1", itemsA[0].id)

        assertEquals(1, itemsB.size)
        assertEquals("item_b1", itemsB[0].id)
    }

    @Test
    fun testBranchFiltering() = runBlocking {
        val tenant = "tenant_123"
        val items = listOf(
            WaiterMenuItemEntity(tenantId = tenant, id = "item_all", name = "Universal Dish", categoryId = "cat_1", categoryName = "Starters", priceCents = 800, branchId = null),
            WaiterMenuItemEntity(tenantId = tenant, id = "item_downtown", name = "Downtown Special", categoryId = "cat_1", categoryName = "Starters", priceCents = 900, branchId = "downtown"),
            WaiterMenuItemEntity(tenantId = tenant, id = "item_uptown", name = "Uptown Special", categoryId = "cat_1", categoryName = "Starters", priceCents = 950, branchId = "uptown")
        )

        dao.insertItems(items)

        val downtownItems = dao.observeMenuItems(tenant, "downtown").first()
        val downtownIds = downtownItems.map { it.id }
        assertTrue(downtownIds.contains("item_all"))
        assertTrue(downtownIds.contains("item_downtown"))
        assertFalse(downtownIds.contains("item_uptown"))
    }

    @Test
    fun testSessionClearAllWipesAllTables() = runBlocking {
        val tenant = "tenant_1"
        dao.insertCategories(listOf(WaiterCategoryEntity(tenantId = tenant, id = "cat_1", name = "Cat 1")))
        dao.insertItems(listOf(WaiterMenuItemEntity(tenantId = tenant, id = "item_1", name = "Item 1", categoryId = "cat_1", categoryName = "Cat 1", priceCents = 500)))

        dao.clearAll()

        val cats = dao.observeCategories(tenant).first()
        val items = dao.observeMenuItems(tenant, "main").first()

        assertTrue(cats.isEmpty())
        assertTrue(items.isEmpty())
    }

    @Test
    fun testBranchScopedSyncPreservesOtherBranchItems() = runBlocking {
        val tenant = "tenant_multi_branch"
        // Initial insert of branch_b items
        dao.insertItems(listOf(
            WaiterMenuItemEntity(tenantId = tenant, id = "item_b", branchId = "branch_b", name = "Dish B", categoryId = "cat_1", categoryName = "Food", priceCents = 1000)
        ))

        // Sync branch_a
        dao.syncMenu(
            tenantId = tenant,
            branchId = "branch_a",
            categories = listOf(WaiterCategoryEntity(tenantId = tenant, id = "cat_1", name = "Food")),
            items = listOf(
                WaiterMenuItemEntity(tenantId = tenant, id = "item_a", branchId = "branch_a", name = "Dish A", categoryId = "cat_1", categoryName = "Food", priceCents = 1200)
            ),
            variants = emptyList(),
            addons = emptyList(),
            combos = emptyList()
        )

        // Verify branch_b item is still cached
        val itemsBranchB = dao.observeMenuItems(tenant, "branch_b").first()
        assertEquals(1, itemsBranchB.size)
        assertEquals("item_b", itemsBranchB[0].id)

        // Verify branch_a item is present
        val itemsBranchA = dao.observeMenuItems(tenant, "branch_a").first()
        assertEquals(1, itemsBranchA.size)
        assertEquals("item_a", itemsBranchA[0].id)
    }
}
