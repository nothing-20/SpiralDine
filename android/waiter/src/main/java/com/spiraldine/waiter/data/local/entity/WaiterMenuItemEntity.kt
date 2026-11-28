package com.spiraldine.waiter.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import com.spiraldine.waiter.data.model.WaiterMenuItem
import org.json.JSONArray

/**
 * Local Room Entity for synchronized menu items.
 * Scoped by [tenantId, id] with branchId indexing for multi-tenant and multi-branch isolation.
 */
@Entity(
    tableName = "waiter_menu_items",
    primaryKeys = ["tenantId", "id"],
    indices = [
        Index(value = ["tenantId", "categoryId"]),
        Index(value = ["tenantId", "isAvailable"]),
        Index(value = ["tenantId", "isVeg"]),
        Index(value = ["tenantId", "name"]),
        Index(value = ["tenantId", "branchId"])
    ]
)
data class WaiterMenuItemEntity(
    val tenantId: String,
    val id: String,
    val branchId: String? = null,
    val name: String,
    val description: String = "",
    val categoryId: String,
    val categoryName: String,
    val priceCents: Long,
    val discountPriceCents: Long? = null,
    val imageUrl: String? = null,
    val preparationTimeMinutes: Int = 15,
    val isVeg: Boolean = false,
    val isAvailable: Boolean = true,
    val isPublished: Boolean = true,
    val isBestSeller: Boolean = false,
    val isRecommended: Boolean = false,
    val spiceLevel: String = "none",
    val tagsJson: String = "[]",
    val station: String? = null,
    val preparationMethod: String = "fresh",
    val availableServings: Int? = null,
    val lowStockThreshold: Int? = null,
    val autoUnavailable: Boolean = true,
    val showServingsToStaff: Boolean = true,
    val allowRefill: Boolean = true,
    val updatedAt: Long = System.currentTimeMillis(),
    val lastSyncedAt: Long = System.currentTimeMillis()
)

fun WaiterMenuItemEntity.toDomainModel(): WaiterMenuItem {
    val tagsList = mutableListOf<String>()
    try {
        val arr = JSONArray(tagsJson)
        for (i in 0 until arr.length()) {
            val t = arr.optString(i, "").trim()
            if (t.isNotEmpty()) tagsList.add(t)
        }
    } catch (_: Exception) {}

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
        preparationTimeMinutes = preparationTimeMinutes,
        isVeg = isVeg,
        isAvailable = isAvailable,
        isPublished = isPublished,
        isBestSeller = isBestSeller,
        isRecommended = isRecommended,
        spiceLevel = spiceLevel,
        tags = tagsList,
        station = station,
        preparationMethod = preparationMethod,
        availableServings = availableServings,
        lowStockThreshold = lowStockThreshold,
        autoUnavailable = autoUnavailable,
        showServingsToStaff = showServingsToStaff,
        allowRefill = allowRefill,
        updatedAt = updatedAt
    )
}
