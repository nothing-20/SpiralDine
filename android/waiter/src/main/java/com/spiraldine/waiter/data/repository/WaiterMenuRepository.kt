package com.spiraldine.waiter.data.repository

import com.spiraldine.waiter.data.model.WaiterMenuAddon
import com.spiraldine.waiter.data.model.WaiterMenuCategory
import com.spiraldine.waiter.data.model.WaiterMenuCombo
import com.spiraldine.waiter.data.model.WaiterMenuItem
import com.spiraldine.waiter.data.model.WaiterMenuSnapshot
import com.spiraldine.waiter.data.model.WaiterMenuVariant
import kotlinx.coroutines.flow.Flow

/**
 * Repository interface for authoritative restaurant menu browsing.
 */
interface WaiterMenuRepository {
    fun observeCategories(tenantId: String): Flow<List<WaiterMenuCategory>>
    fun observeMenuItems(tenantId: String, branchId: String): Flow<List<WaiterMenuItem>>
    fun observeMenuItemsByCategory(tenantId: String, branchId: String, categoryId: String): Flow<List<WaiterMenuItem>>
    fun observeVariants(tenantId: String, itemId: String): Flow<List<WaiterMenuVariant>>
    fun observeAddons(tenantId: String, itemId: String): Flow<List<WaiterMenuAddon>>
    fun observeCombos(tenantId: String): Flow<List<WaiterMenuCombo>>
    suspend fun syncMenu(tenantId: String, branchId: String): Result<WaiterMenuSnapshot>
    suspend fun clearTenantCache(tenantId: String)
    suspend fun clearAllCache()
}
