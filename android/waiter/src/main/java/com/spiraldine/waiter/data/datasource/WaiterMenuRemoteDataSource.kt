package com.spiraldine.waiter.data.datasource

import com.google.android.gms.tasks.Tasks
import com.spiraldine.waiter.data.api.AuthenticatedApiClient
import com.spiraldine.waiter.data.config.FirebaseConfig
import com.spiraldine.waiter.data.model.MenuParser
import com.spiraldine.waiter.data.model.WaiterMenuAddon
import com.spiraldine.waiter.data.model.WaiterMenuCategory
import com.spiraldine.waiter.data.model.WaiterMenuCombo
import com.spiraldine.waiter.data.model.WaiterMenuItem
import com.spiraldine.waiter.data.model.WaiterMenuSnapshot
import com.spiraldine.waiter.data.model.WaiterMenuVariant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Remote Data Source accessing GET /api/waiter/menu.
 * Falls back defensively to direct Firestore read during offline or pilot pre-deployment phases.
 */
class WaiterMenuRemoteDataSource(
    private val apiClient: AuthenticatedApiClient = AuthenticatedApiClient()
) {
    suspend fun fetchMenu(tenantId: String, branchId: String): Result<WaiterMenuSnapshot> {
        val cleanTenant = tenantId.trim()
        val cleanBranch = branchId.trim()
        if (cleanTenant.isEmpty() || cleanBranch.isEmpty()) {
            return Result.failure(IllegalArgumentException("tenantId and branchId must not be blank"))
        }

        val path = "/api/waiter/menu?tenantId=$cleanTenant&branchId=$cleanBranch"
        val responseResult = apiClient.get(path)
        if (responseResult.isFailure) {
            val fallback = fetchMenuFromFirestore(cleanTenant, cleanBranch)
            if (fallback.isSuccess) {
                return fallback
            }
            return Result.failure(responseResult.exceptionOrNull() ?: Exception("Network request failed"))
        }

        return try {
            val rawJson = responseResult.getOrThrow()
            val root = JSONObject(rawJson)

            val success = root.optBoolean("success", false)
            if (!success) {
                val fallback = fetchMenuFromFirestore(cleanTenant, cleanBranch)
                if (fallback.isSuccess) {
                    return fallback
                }
                val errorMsg = root.optString("error", "Failed to retrieve menu from server.")
                return Result.failure(Exception(errorMsg))
            }

            // Cross-tenant response verification
            val respTenant = root.optString("tenantId", "").trim()
            if (respTenant.isNotEmpty() && respTenant != cleanTenant) {
                return Result.failure(SecurityException("Cross-tenant response rejected: expected $cleanTenant, received $respTenant"))
            }

            val snapshot = MenuParser.parseMenuSnapshot(
                rawJson = rawJson,
                expectedTenantId = cleanTenant,
                expectedBranchId = cleanBranch
            )
            Result.success(snapshot)
        } catch (e: Exception) {
            val fallback = fetchMenuFromFirestore(cleanTenant, cleanBranch)
            if (fallback.isSuccess) {
                return fallback
            }
            Result.failure(e)
        }
    }

    private suspend fun fetchMenuFromFirestore(
        tenantId: String,
        branchId: String
    ): Result<WaiterMenuSnapshot> = withContext(Dispatchers.IO) {
        if (tenantId.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("tenantId must not be blank"))
        }
        try {
            val firestore = FirebaseConfig.firestore
            val basePath = "restaurants/$tenantId/menu/default"

            val categoriesSnap = Tasks.await(firestore.collection("$basePath/categories").get())
            val itemsSnap = Tasks.await(firestore.collection("$basePath/items").get())
            val variantsSnap = Tasks.await(firestore.collection("$basePath/variants").get())
            val addonsSnap = Tasks.await(firestore.collection("$basePath/addons").get())
            val combosSnap = Tasks.await(firestore.collection("$basePath/combos").get())

            val categories = categoriesSnap.documents.mapNotNull { doc ->
                val d = doc.data ?: return@mapNotNull null
                val isArchived = d["isArchived"] == true || d["archived"] == true
                val isActive = d["isActive"] != false
                if (isArchived || !isActive) return@mapNotNull null

                WaiterMenuCategory(
                    id = doc.id,
                    tenantId = tenantId,
                    name = (d["name"] ?: doc.id).toString(),
                    description = (d["description"] ?: "").toString(),
                    displayOrder = ((d["displayOrder"] ?: 0) as? Number)?.toInt() ?: 0,
                    isActive = true,
                    imageUrl = d["imageUrl"]?.toString()
                )
            }.sortedBy { it.displayOrder }

            val items = itemsSnap.documents.mapNotNull { doc ->
                val d = doc.data ?: return@mapNotNull null
                val isArchived = d["isArchived"] == true || d["archived"] == true
                val isActive = d["isActive"] != false
                val isPublished = d["isPublished"] != false
                if (isArchived || !isActive || !isPublished) return@mapNotNull null

                val docBranch = d["branchId"]?.toString()?.trim()
                if (branchId.isNotEmpty() && branchId != "*" && branchId != "all") {
                    if (!docBranch.isNullOrEmpty() && !docBranch.equals(branchId, ignoreCase = true)) {
                        return@mapNotNull null
                    }
                }

                val priceRaw = d["priceCents"] ?: d["price"] ?: 0L
                val priceCents: Long = when (priceRaw) {
                    is Number -> if (priceRaw.toDouble() < 100 && priceRaw.toDouble() > 0 && d["priceCents"] == null) (priceRaw.toDouble() * 100).toLong() else priceRaw.toLong()
                    is String -> priceRaw.toLongOrNull() ?: 0L
                    else -> 0L
                }

                val discountPriceRaw = d["discountPriceCents"] ?: d["discountPrice"]
                val discountPriceCents: Long? = when (discountPriceRaw) {
                    is Number -> discountPriceRaw.toLong()
                    is String -> discountPriceRaw.toLongOrNull()
                    else -> null
                }

                WaiterMenuItem(
                    id = doc.id,
                    tenantId = tenantId,
                    branchId = docBranch ?: branchId,
                    name = (d["name"] ?: doc.id).toString(),
                    description = (d["description"] ?: "").toString(),
                    categoryId = (d["categoryId"] ?: "").toString(),
                    categoryName = (d["categoryName"] ?: "").toString(),
                    priceCents = priceCents,
                    discountPriceCents = discountPriceCents,
                    imageUrl = d["imageUrl"]?.toString(),
                    preparationTimeMinutes = ((d["preparationTimeMinutes"] ?: d["prepTime"] ?: 15) as? Number)?.toInt() ?: 15,
                    isVeg = d["isVeg"] == true,
                    isAvailable = d["isAvailable"] != false,
                    isPublished = true,
                    isBestSeller = d["isBestSeller"] == true,
                    isRecommended = d["isRecommended"] == true,
                    spiceLevel = (d["spiceLevel"] ?: "MEDIUM").toString(),
                    tags = (d["tags"] as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList(),
                    station = d["station"]?.toString(),
                    preparationMethod = (d["preparationMethod"] ?: "fresh").toString(),
                    availableServings = (d["availableServings"] as? Number)?.toInt(),
                    lowStockThreshold = (d["lowStockThreshold"] as? Number)?.toInt(),
                    autoUnavailable = d["autoUnavailable"] == true,
                    showServingsToStaff = d["showServingsToStaff"] != false,
                    allowRefill = d["allowRefill"] == true,
                    updatedAt = (d["updatedAt"] as? Number)?.toLong() ?: System.currentTimeMillis()
                )
            }

            val variants = variantsSnap.documents.mapNotNull { doc ->
                val d = doc.data ?: return@mapNotNull null
                val priceRaw = d["priceCents"] ?: d["price"] ?: 0L
                val priceCents: Long = when (priceRaw) {
                    is Number -> priceRaw.toLong()
                    is String -> priceRaw.toLongOrNull() ?: 0L
                    else -> 0L
                }
                WaiterMenuVariant(
                    id = doc.id,
                    tenantId = tenantId,
                    itemId = (d["itemId"] ?: "").toString(),
                    name = (d["name"] ?: doc.id).toString(),
                    priceCents = priceCents,
                    priceOffsetCents = (d["priceOffsetCents"] as? Number)?.toLong(),
                    isAvailable = d["isAvailable"] != false
                )
            }

            val addons = addonsSnap.documents.mapNotNull { doc ->
                val d = doc.data ?: return@mapNotNull null
                val priceRaw = d["priceCents"] ?: d["price"] ?: 0L
                val priceCents: Long = when (priceRaw) {
                    is Number -> priceRaw.toLong()
                    is String -> priceRaw.toLongOrNull() ?: 0L
                    else -> 0L
                }
                WaiterMenuAddon(
                    id = doc.id,
                    tenantId = tenantId,
                    itemId = d["itemId"]?.toString(),
                    name = (d["name"] ?: doc.id).toString(),
                    priceCents = priceCents,
                    isAvailable = d["isAvailable"] != false,
                    isGlobal = d["isGlobal"] == true,
                    applicableItems = (d["applicableItems"] as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
                )
            }

            val combos = combosSnap.documents.mapNotNull { doc ->
                val d = doc.data ?: return@mapNotNull null
                val priceRaw = d["priceCents"] ?: d["price"] ?: 0L
                val priceCents: Long = when (priceRaw) {
                    is Number -> priceRaw.toLong()
                    is String -> priceRaw.toLongOrNull() ?: 0L
                    else -> 0L
                }
                WaiterMenuCombo(
                    id = doc.id,
                    tenantId = tenantId,
                    name = (d["name"] ?: doc.id).toString(),
                    description = (d["description"] ?: "").toString(),
                    priceCents = priceCents,
                    items = emptyList(),
                    isAvailable = d["isAvailable"] != false,
                    isPublished = true,
                    imageUrl = d["imageUrl"]?.toString()
                )
            }

            Result.success(
                WaiterMenuSnapshot(
                    tenantId = tenantId,
                    branchId = branchId,
                    categories = categories,
                    items = items,
                    variants = variants,
                    addons = addons,
                    combos = combos,
                    syncedAt = System.currentTimeMillis()
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
