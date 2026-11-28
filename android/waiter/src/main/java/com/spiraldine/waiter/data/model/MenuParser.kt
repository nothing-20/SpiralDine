package com.spiraldine.waiter.data.model

import com.spiraldine.waiter.data.local.entity.WaiterAddonEntity
import com.spiraldine.waiter.data.local.entity.WaiterCategoryEntity
import com.spiraldine.waiter.data.local.entity.WaiterComboEntity
import com.spiraldine.waiter.data.local.entity.WaiterMenuItemEntity
import com.spiraldine.waiter.data.local.entity.WaiterVariantEntity
import org.json.JSONArray
import org.json.JSONObject

/**
 * Defensive JSON Parser for Waiter Menu API responses.
 *
 * Invariants:
 * 1. Safe extraction of missing optional fields with sensible fallbacks.
 * 2. Complete tolerance for legacy field naming aliases.
 * 3. Enforces integer priceCents arithmetic (zero floats).
 * 4. Filters out malformed documents without crashing.
 */
object MenuParser {

    fun parseMenuSnapshot(rawJson: String, expectedTenantId: String, expectedBranchId: String): WaiterMenuSnapshot {
        val root = JSONObject(rawJson)

        val success = root.optBoolean("success", false)
        if (!success) {
            val errorMsg = root.optString("error", "Server returned unsuccessful response.")
            throw IllegalArgumentException(errorMsg)
        }

        val tenantId = root.optString("tenantId", expectedTenantId).trim()
        val branchId = root.optString("branchId", expectedBranchId).trim()
        val syncedAt = root.optLong("syncedAt", System.currentTimeMillis())
        val currency = root.optString("currency", "INR").trim().ifEmpty { "INR" }
        val currencySymbol = root.optString("currencySymbol", "₹").trim().ifEmpty { "₹" }

        val categories = mutableListOf<WaiterMenuCategory>()
        val categoriesArray = root.optJSONArray("categories")
        if (categoriesArray != null) {
            for (i in 0 until categoriesArray.length()) {
                val catObj = categoriesArray.optJSONObject(i) ?: continue
                parseCategory(catObj, tenantId)?.let { categories.add(it) }
            }
        }

        val items = mutableListOf<WaiterMenuItem>()
        val itemsArray = root.optJSONArray("items")
        if (itemsArray != null) {
            for (i in 0 until itemsArray.length()) {
                val itemObj = itemsArray.optJSONObject(i) ?: continue
                parseMenuItem(itemObj, tenantId, branchId)?.let { items.add(it) }
            }
        }

        // Integrity guard: If counts object indicates non-zero items but parsed list is empty,
        // treat response as incomplete/corrupted to prevent wiping valid local Room cache.
        val countsObj = root.optJSONObject("counts")
        if (countsObj != null) {
            val expectedItems = countsObj.optInt("items", -1)
            if (expectedItems > 0 && items.isEmpty()) {
                throw IllegalStateException("Incomplete menu response: counts indicate $expectedItems items but items array is empty.")
            }
        }

        val variants = mutableListOf<WaiterMenuVariant>()
        val variantsArray = root.optJSONArray("variants")
        if (variantsArray != null) {
            for (i in 0 until variantsArray.length()) {
                val varObj = variantsArray.optJSONObject(i) ?: continue
                parseVariant(varObj, tenantId)?.let { variants.add(it) }
            }
        }

        val addons = mutableListOf<WaiterMenuAddon>()
        val addonsArray = root.optJSONArray("addons")
        if (addonsArray != null) {
            for (i in 0 until addonsArray.length()) {
                val addObj = addonsArray.optJSONObject(i) ?: continue
                parseAddon(addObj, tenantId)?.let { addons.add(it) }
            }
        }

        val combos = mutableListOf<WaiterMenuCombo>()
        val combosArray = root.optJSONArray("combos")
        if (combosArray != null) {
            for (i in 0 until combosArray.length()) {
                val comboObj = combosArray.optJSONObject(i) ?: continue
                parseCombo(comboObj, tenantId)?.let { combos.add(it) }
            }
        }

        return WaiterMenuSnapshot(
            tenantId = tenantId,
            branchId = branchId,
            syncedAt = syncedAt,
            categories = categories,
            items = items,
            variants = variants,
            addons = addons,
            combos = combos,
            currency = currency,
            currencySymbol = currencySymbol
        )
    }

    fun parseCategory(obj: JSONObject, tenantId: String): WaiterMenuCategory? {
        val id = obj.optString("id", "").trim()
        if (id.isEmpty()) return null

        val name = obj.optString("name", id).trim()
        val description = obj.optString("description", "").trim()
        val displayOrder = obj.optInt("displayOrder", 0)
        val isActive = obj.optBoolean("isActive", true)
        val imageUrl = obj.optString("imageUrl", "").takeIf { it.isNotBlank() }
            ?: obj.optString("image", "").takeIf { it.isNotBlank() }

        return WaiterMenuCategory(
            id = id,
            tenantId = tenantId,
            name = name,
            description = description,
            displayOrder = displayOrder,
            isActive = isActive,
            imageUrl = imageUrl
        )
    }

    fun parseMenuItem(obj: JSONObject, tenantId: String, defaultBranchId: String): WaiterMenuItem? {
        val id = obj.optString("id", "").trim()
        if (id.isEmpty()) return null

        val name = obj.optString("name", id).trim()
        val description = obj.optString("description", "").trim()
        val categoryId = obj.optString("categoryId", "").trim()
        val categoryName = obj.optString("categoryName", "General").trim()

        // Authoritative minor-unit price
        val priceCents = if (obj.has("priceCents")) {
            obj.optLong("priceCents", 0L)
        } else if (obj.has("priceInCents")) {
            obj.optLong("priceInCents", 0L)
        } else {
            obj.optLong("price", 0L)
        }
        if (priceCents <= 0) return null

        val discountPriceCents = if (obj.has("discountPriceCents") && !obj.isNull("discountPriceCents")) {
            val d = obj.optLong("discountPriceCents", -1L)
            if (d in 1 until priceCents) d else null
        } else null

        val imageUrl = obj.optString("imageUrl", "").takeIf { it.isNotBlank() }
            ?: obj.optString("image", "").takeIf { it.isNotBlank() }

        val prepTime = if (obj.has("preparationTimeMinutes")) {
            obj.optInt("preparationTimeMinutes", 15)
        } else if (obj.has("preparationTime")) {
            obj.optInt("preparationTime", 15)
        } else {
            obj.optInt("prepTime", 15)
        }.coerceAtLeast(1)

        val isVeg = obj.optBoolean("isVeg", obj.optBoolean("veg", false))
        val isAvailable = obj.optBoolean("isAvailable", obj.optBoolean("available", true))
        val isPublished = obj.optBoolean("isPublished", obj.optBoolean("published", true))
        val isBestSeller = obj.optBoolean("isBestSeller", obj.optBoolean("bestseller", false))
        val isRecommended = obj.optBoolean("isRecommended", obj.optBoolean("recommended", false))
        val spiceLevel = obj.optString("spiceLevel", "none").trim().lowercase()

        val tagsList = mutableListOf<String>()
        val tagsArr = obj.optJSONArray("tags")
        if (tagsArr != null) {
            for (i in 0 until tagsArr.length()) {
                val t = tagsArr.optString(i, "").trim()
                if (t.isNotEmpty()) tagsList.add(t)
            }
        }

        val station = obj.optString("station", "").trim().takeIf { it.isNotEmpty() }
        val prepMethod = if (obj.optString("preparationMethod", "fresh").lowercase() == "batch") "batch" else "fresh"

        val availableServings = if (obj.has("availableServings") && !obj.isNull("availableServings")) {
            obj.optInt("availableServings")
        } else null

        val lowStockThreshold = if (obj.has("lowStockThreshold") && !obj.isNull("lowStockThreshold")) {
            obj.optInt("lowStockThreshold")
        } else null

        val autoUnavailable = obj.optBoolean("autoUnavailable", true)
        val showServingsToStaff = obj.optBoolean("showServingsToStaff", true)
        val allowRefill = obj.optBoolean("allowRefill", true)
        val branchId = obj.optString("branchId", defaultBranchId).trim().takeIf { it.isNotEmpty() }
        val updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())

        return WaiterMenuItem(
            id = id,
            tenantId = tenantId,
            branchId = branchId,
            name = name,
            description = description,
            categoryId = categoryId,
            categoryName = categoryName,
            priceCents = priceCents,
            discountPriceCents = discountPriceCents,
            imageUrl = imageUrl,
            preparationTimeMinutes = prepTime,
            isVeg = isVeg,
            isAvailable = isAvailable,
            isPublished = isPublished,
            isBestSeller = isBestSeller,
            isRecommended = isRecommended,
            spiceLevel = spiceLevel,
            tags = tagsList,
            station = station,
            preparationMethod = prepMethod,
            availableServings = availableServings,
            lowStockThreshold = lowStockThreshold,
            autoUnavailable = autoUnavailable,
            showServingsToStaff = showServingsToStaff,
            allowRefill = allowRefill,
            updatedAt = updatedAt
        )
    }

    fun parseVariant(obj: JSONObject, tenantId: String): WaiterMenuVariant? {
        val id = obj.optString("id", "").trim()
        val itemId = obj.optString("itemId", "").trim()
        if (id.isEmpty() || itemId.isEmpty()) return null

        val name = obj.optString("name", "Standard").trim()
        val priceCents = obj.optLong("priceCents", obj.optLong("price", 0L))
        if (priceCents <= 0) return null

        val priceOffsetCents = if (obj.has("priceOffsetCents") && !obj.isNull("priceOffsetCents")) {
            obj.optLong("priceOffsetCents")
        } else null

        val isAvailable = obj.optBoolean("isAvailable", obj.optBoolean("available", true))

        return WaiterMenuVariant(
            id = id,
            tenantId = tenantId,
            itemId = itemId,
            name = name,
            priceCents = priceCents,
            priceOffsetCents = priceOffsetCents,
            isAvailable = isAvailable
        )
    }

    fun parseAddon(obj: JSONObject, tenantId: String): WaiterMenuAddon? {
        val id = obj.optString("id", "").trim()
        if (id.isEmpty()) return null

        val name = obj.optString("name", id).trim()
        val priceCents = obj.optLong("priceCents", obj.optLong("price", 0L)).coerceAtLeast(0L)
        val isAvailable = obj.optBoolean("isAvailable", obj.optBoolean("available", true))
        val isGlobal = obj.optBoolean("isGlobal", false)
        val itemId = obj.optString("itemId", "").trim().takeIf { it.isNotEmpty() }

        val applicable = mutableListOf<String>()
        val arr = obj.optJSONArray("applicableItems")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val it = arr.optString(i, "").trim()
                if (it.isNotEmpty()) applicable.add(it)
            }
        }

        return WaiterMenuAddon(
            id = id,
            tenantId = tenantId,
            itemId = itemId,
            name = name,
            priceCents = priceCents,
            isAvailable = isAvailable,
            isGlobal = isGlobal,
            applicableItems = applicable
        )
    }

    fun parseCombo(obj: JSONObject, tenantId: String): WaiterMenuCombo? {
        val id = obj.optString("id", "").trim()
        if (id.isEmpty()) return null

        val name = obj.optString("name", id).trim()
        val description = obj.optString("description", "").trim()
        val priceCents = obj.optLong("priceCents", obj.optLong("price", 0L))
        if (priceCents <= 0) return null

        val isAvailable = obj.optBoolean("isAvailable", obj.optBoolean("available", true))
        val isPublished = obj.optBoolean("isPublished", obj.optBoolean("published", true))
        val imageUrl = obj.optString("imageUrl", "").takeIf { it.isNotBlank() }
            ?: obj.optString("image", "").takeIf { it.isNotBlank() }

        val comboItems = mutableListOf<WaiterMenuComboItem>()
        val arr = obj.optJSONArray("items")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val itemObj = arr.optJSONObject(i) ?: continue
                val itemId = itemObj.optString("itemId", "").trim()
                if (itemId.isNotEmpty()) {
                    comboItems.add(
                        WaiterMenuComboItem(
                            itemId = itemId,
                            itemName = itemObj.optString("itemName").takeIf { it.isNotBlank() },
                            quantity = itemObj.optInt("quantity", 1).coerceAtLeast(1)
                        )
                    )
                }
            }
        }

        return WaiterMenuCombo(
            id = id,
            tenantId = tenantId,
            name = name,
            description = description,
            priceCents = priceCents,
            items = comboItems,
            isAvailable = isAvailable,
            isPublished = isPublished,
            imageUrl = imageUrl
        )
    }

    fun toEntities(snapshot: WaiterMenuSnapshot): SnapshotEntities {
        val categories = snapshot.categories.map {
            WaiterCategoryEntity(
                tenantId = it.tenantId,
                id = it.id,
                name = it.name,
                description = it.description,
                displayOrder = it.displayOrder,
                isActive = it.isActive,
                imageUrl = it.imageUrl,
                updatedAt = System.currentTimeMillis()
            )
        }

        val items = snapshot.items.map {
            val tagsArr = JSONArray(it.tags)
            WaiterMenuItemEntity(
                tenantId = it.tenantId,
                id = it.id,
                branchId = it.branchId,
                name = it.name,
                description = it.description,
                categoryId = it.categoryId,
                categoryName = it.categoryName,
                priceCents = it.priceCents,
                discountPriceCents = it.discountPriceCents,
                imageUrl = it.imageUrl,
                preparationTimeMinutes = it.preparationTimeMinutes,
                isVeg = it.isVeg,
                isAvailable = it.isAvailable,
                isPublished = it.isPublished,
                isBestSeller = it.isBestSeller,
                isRecommended = it.isRecommended,
                spiceLevel = it.spiceLevel,
                tagsJson = tagsArr.toString(),
                station = it.station,
                preparationMethod = it.preparationMethod,
                availableServings = it.availableServings,
                lowStockThreshold = it.lowStockThreshold,
                autoUnavailable = it.autoUnavailable,
                showServingsToStaff = it.showServingsToStaff,
                allowRefill = it.allowRefill,
                updatedAt = it.updatedAt,
                lastSyncedAt = snapshot.syncedAt
            )
        }

        val variants = snapshot.variants.map {
            WaiterVariantEntity(
                tenantId = it.tenantId,
                id = it.id,
                itemId = it.itemId,
                name = it.name,
                priceCents = it.priceCents,
                priceOffsetCents = it.priceOffsetCents,
                isAvailable = it.isAvailable,
                updatedAt = System.currentTimeMillis()
            )
        }

        val addons = snapshot.addons.map {
            val appArr = JSONArray(it.applicableItems)
            WaiterAddonEntity(
                tenantId = it.tenantId,
                id = it.id,
                itemId = it.itemId,
                name = it.name,
                priceCents = it.priceCents,
                isAvailable = it.isAvailable,
                isGlobal = it.isGlobal,
                applicableItemsJson = appArr.toString(),
                updatedAt = System.currentTimeMillis()
            )
        }

        val combos = snapshot.combos.map { combo ->
            val itemsArr = JSONArray()
            combo.items.forEach { ci ->
                val o = JSONObject()
                o.put("itemId", ci.itemId)
                ci.itemName?.let { o.put("itemName", it) }
                o.put("quantity", ci.quantity)
                itemsArr.put(o)
            }

            WaiterComboEntity(
                tenantId = combo.tenantId,
                id = combo.id,
                name = combo.name,
                description = combo.description,
                priceCents = combo.priceCents,
                itemsJson = itemsArr.toString(),
                isAvailable = combo.isAvailable,
                isPublished = combo.isPublished,
                imageUrl = combo.imageUrl,
                updatedAt = System.currentTimeMillis()
            )
        }

        return SnapshotEntities(categories, items, variants, addons, combos)
    }

    data class SnapshotEntities(
        val categories: List<WaiterCategoryEntity>,
        val items: List<WaiterMenuItemEntity>,
        val variants: List<WaiterVariantEntity>,
        val addons: List<WaiterAddonEntity>,
        val combos: List<WaiterComboEntity>
    )
}
