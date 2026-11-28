package com.spiraldine.waiter.data.model

data class WaiterMenuItem(
    val id: String,
    val tenantId: String,
    val branchId: String?,
    val name: String,
    val description: String,
    val categoryId: String,
    val categoryName: String,
    val priceCents: Long,
    val discountPriceCents: Long?,
    val imageUrl: String?,
    val preparationTimeMinutes: Int,
    val isVeg: Boolean,
    val isAvailable: Boolean,
    val isPublished: Boolean,
    val isBestSeller: Boolean,
    val isRecommended: Boolean,
    val spiceLevel: String,
    val tags: List<String>,
    val station: String?,
    val preparationMethod: String,
    val availableServings: Int?,
    val lowStockThreshold: Int?,
    val autoUnavailable: Boolean,
    val showServingsToStaff: Boolean,
    val allowRefill: Boolean,
    val updatedAt: Long
) {
    val effectivePriceCents: Long
        get() = discountPriceCents ?: priceCents

    val isSoldOut: Boolean
        get() = !isAvailable || (preparationMethod == "batch" && autoUnavailable && availableServings != null && availableServings <= 0)

    val isLowStock: Boolean
        get() = preparationMethod == "batch" && availableServings != null && lowStockThreshold != null && availableServings <= lowStockThreshold && availableServings > 0
}
