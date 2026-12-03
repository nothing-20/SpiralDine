package com.spiraldine.waiter.data.repository

import com.spiraldine.waiter.data.datasource.WaiterMenuRemoteDataSource
import com.spiraldine.waiter.data.local.dao.WaiterMenuDao
import com.spiraldine.waiter.data.local.entity.toDomainModel
import com.spiraldine.waiter.data.model.MenuParser
import com.spiraldine.waiter.data.model.WaiterMenuAddon
import com.spiraldine.waiter.data.model.WaiterMenuCategory
import com.spiraldine.waiter.data.model.WaiterMenuCombo
import com.spiraldine.waiter.data.model.WaiterMenuItem
import com.spiraldine.waiter.data.model.WaiterMenuSnapshot
import com.spiraldine.waiter.data.model.WaiterMenuVariant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Production implementation of WaiterMenuRepository.
 * Coordinates local Room database caching and backend synchronization.
 *
 * Reliability & Security Invariants:
 * 1. Mutex prevents duplicate concurrent synchronization requests.
 * 2. Cache preservation on failure: network errors never wipe valid local Room cache.
 * 3. Enforces tenant and branch isolation across every query.
 */
class WaiterMenuRepositoryImpl(
    private val menuDao: WaiterMenuDao,
    private val remoteDataSource: WaiterMenuRemoteDataSource = WaiterMenuRemoteDataSource()
) : WaiterMenuRepository {

    private val syncMutex = Mutex()

    override fun observeCategories(tenantId: String): Flow<List<WaiterMenuCategory>> {
        require(tenantId.isNotBlank()) { "tenantId must not be blank" }
        return menuDao.observeCategories(tenantId.trim())
            .map { list -> list.map { it.toDomainModel() } }
    }

    override fun observeMenuItems(tenantId: String, branchId: String): Flow<List<WaiterMenuItem>> {
        require(tenantId.isNotBlank()) { "tenantId must not be blank" }
        require(branchId.isNotBlank()) { "branchId must not be blank" }
        return menuDao.observeMenuItems(tenantId.trim(), branchId.trim())
            .map { list -> list.map { it.toDomainModel() } }
    }

    override fun observeMenuItemsByCategory(
        tenantId: String,
        branchId: String,
        categoryId: String
    ): Flow<List<WaiterMenuItem>> {
        require(tenantId.isNotBlank()) { "tenantId must not be blank" }
        require(branchId.isNotBlank()) { "branchId must not be blank" }
        require(categoryId.isNotBlank()) { "categoryId must not be blank" }
        return menuDao.observeMenuItemsByCategory(tenantId.trim(), branchId.trim(), categoryId.trim())
            .map { list -> list.map { it.toDomainModel() } }
    }

    override fun observeVariants(tenantId: String, itemId: String): Flow<List<WaiterMenuVariant>> {
        require(tenantId.isNotBlank()) { "tenantId must not be blank" }
        require(itemId.isNotBlank()) { "itemId must not be blank" }
        return menuDao.observeVariantsForItem(tenantId.trim(), itemId.trim())
            .map { list -> list.map { it.toDomainModel() } }
    }

    override fun observeAddons(tenantId: String, itemId: String): Flow<List<WaiterMenuAddon>> {
        require(tenantId.isNotBlank()) { "tenantId must not be blank" }
        require(itemId.isNotBlank()) { "itemId must not be blank" }
        return menuDao.observeAddonsForItem(tenantId.trim(), itemId.trim())
            .map { list -> list.map { it.toDomainModel() } }
    }

    override fun observeCombos(tenantId: String): Flow<List<WaiterMenuCombo>> {
        require(tenantId.isNotBlank()) { "tenantId must not be blank" }
        return menuDao.observeCombos(tenantId.trim())
            .map { list -> list.map { it.toDomainModel() } }
    }

    override suspend fun syncMenu(tenantId: String, branchId: String): Result<WaiterMenuSnapshot> {
        val cleanTenant = tenantId.trim()
        val cleanBranch = branchId.trim()
        if (cleanTenant.isEmpty() || cleanBranch.isEmpty()) {
            return Result.failure(IllegalArgumentException("tenantId and branchId must not be blank"))
        }

        return syncMutex.withLock {
            val remoteResult = remoteDataSource.fetchMenu(cleanTenant, cleanBranch)
            if (remoteResult.isSuccess) {
                val snapshot = remoteResult.getOrThrow()
                val entities = MenuParser.toEntities(snapshot)

                // Transactional update to Room SQLite cache with branch-aware replacement
                menuDao.syncMenu(
                    tenantId = cleanTenant,
                    branchId = cleanBranch,
                    categories = entities.categories,
                    items = entities.items,
                    variants = entities.variants,
                    addons = entities.addons,
                    combos = entities.combos
                )
                Result.success(snapshot)
            } else {
                // Return failure while preserving existing Room cache
                Result.failure(remoteResult.exceptionOrNull() ?: Exception("Menu synchronization failed"))
            }
        }
    }

    override suspend fun clearTenantCache(tenantId: String) {
        if (tenantId.isNotBlank()) {
            menuDao.clearTenantMenu(tenantId.trim())
        }
    }

    override suspend fun clearAllCache() {
        menuDao.clearAll()
    }
}
