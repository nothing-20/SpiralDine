package com.spiraldine.waiter.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.spiraldine.waiter.data.local.entity.WaiterAddonEntity
import com.spiraldine.waiter.data.local.entity.WaiterCategoryEntity
import com.spiraldine.waiter.data.local.entity.WaiterComboEntity
import com.spiraldine.waiter.data.local.entity.WaiterMenuItemEntity
import com.spiraldine.waiter.data.local.entity.WaiterVariantEntity
import kotlinx.coroutines.flow.Flow

/**
 * Room Data Access Object for local menu caching.
 * Enforces tenant and branch isolation across all queries.
 */
@Dao
interface WaiterMenuDao {

    @Query("""
        SELECT * FROM waiter_menu_categories 
        WHERE tenantId = :tenantId AND isActive = 1 
        ORDER BY displayOrder ASC, name ASC
    """)
    fun observeCategories(tenantId: String): Flow<List<WaiterCategoryEntity>>

    @Query("""
        SELECT * FROM waiter_menu_items 
        WHERE tenantId = :tenantId AND isPublished = 1 
          AND (branchId IS NULL OR branchId = '' OR branchId = :branchId OR :branchId = '*' OR :branchId = 'all')
        ORDER BY name ASC
    """)
    fun observeMenuItems(tenantId: String, branchId: String): Flow<List<WaiterMenuItemEntity>>

    @Query("""
        SELECT * FROM waiter_menu_items 
        WHERE tenantId = :tenantId AND categoryId = :categoryId AND isPublished = 1 
          AND (branchId IS NULL OR branchId = '' OR branchId = :branchId OR :branchId = '*' OR :branchId = 'all')
        ORDER BY name ASC
    """)
    fun observeMenuItemsByCategory(tenantId: String, branchId: String, categoryId: String): Flow<List<WaiterMenuItemEntity>>

    @Query("""
        SELECT * FROM waiter_menu_variants 
        WHERE tenantId = :tenantId AND itemId = :itemId 
        ORDER BY priceCents ASC
    """)
    fun observeVariantsForItem(tenantId: String, itemId: String): Flow<List<WaiterVariantEntity>>

    @Query("""
        SELECT * FROM waiter_menu_addons 
        WHERE tenantId = :tenantId 
          AND (itemId = :itemId OR isGlobal = 1 OR applicableItemsJson LIKE '%' || :itemId || '%')
        ORDER BY name ASC
    """)
    fun observeAddonsForItem(tenantId: String, itemId: String): Flow<List<WaiterAddonEntity>>

    @Query("""
        SELECT * FROM waiter_menu_combos 
        WHERE tenantId = :tenantId AND isPublished = 1 
        ORDER BY name ASC
    """)
    fun observeCombos(tenantId: String): Flow<List<WaiterComboEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategories(categories: List<WaiterCategoryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItems(items: List<WaiterMenuItemEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVariants(variants: List<WaiterVariantEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAddons(addons: List<WaiterAddonEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCombos(combos: List<WaiterComboEntity>)

    @Query("DELETE FROM waiter_menu_categories WHERE tenantId = :tenantId")
    suspend fun deleteCategoriesByTenant(tenantId: String)

    @Query("DELETE FROM waiter_menu_items WHERE tenantId = :tenantId")
    suspend fun deleteItemsByTenant(tenantId: String)

    @Query("""
        DELETE FROM waiter_menu_items 
        WHERE tenantId = :tenantId 
          AND (branchId = :branchId OR branchId IS NULL OR branchId = '')
    """)
    suspend fun deleteItemsByTenantAndBranch(tenantId: String, branchId: String)

    @Query("DELETE FROM waiter_menu_variants WHERE tenantId = :tenantId")
    suspend fun deleteVariantsByTenant(tenantId: String)

    @Query("DELETE FROM waiter_menu_addons WHERE tenantId = :tenantId")
    suspend fun deleteAddonsByTenant(tenantId: String)

    @Query("DELETE FROM waiter_menu_combos WHERE tenantId = :tenantId")
    suspend fun deleteCombosByTenant(tenantId: String)

    @Transaction
    suspend fun syncMenu(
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

    @Transaction
    suspend fun syncMenu(
        tenantId: String,
        categories: List<WaiterCategoryEntity>,
        items: List<WaiterMenuItemEntity>,
        variants: List<WaiterVariantEntity>,
        addons: List<WaiterAddonEntity>,
        combos: List<WaiterComboEntity>
    ) {
        syncMenu(tenantId, "*", categories, items, variants, addons, combos)
    }

    @Query("DELETE FROM waiter_menu_categories")
    suspend fun clearAllCategories()

    @Query("DELETE FROM waiter_menu_items")
    suspend fun clearAllItems()

    @Query("DELETE FROM waiter_menu_variants")
    suspend fun clearAllVariants()

    @Query("DELETE FROM waiter_menu_addons")
    suspend fun clearAllAddons()

    @Query("DELETE FROM waiter_menu_combos")
    suspend fun clearAllCombos()

    @Transaction
    suspend fun clearAll() {
        clearAllCategories()
        clearAllItems()
        clearAllVariants()
        clearAllAddons()
        clearAllCombos()
    }

    @Transaction
    suspend fun clearTenantMenu(tenantId: String) {
        deleteCategoriesByTenant(tenantId)
        deleteItemsByTenant(tenantId)
        deleteVariantsByTenant(tenantId)
        deleteAddonsByTenant(tenantId)
        deleteCombosByTenant(tenantId)
    }
}
