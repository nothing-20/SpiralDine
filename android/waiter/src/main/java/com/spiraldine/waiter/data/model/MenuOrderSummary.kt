package com.spiraldine.waiter.data.model

/**
 * Temporary in-memory selection summary for floor staff to review diner selections
 * before Phase 2.5 order creation.
 *
 * NON-NEGOTIABLE SAFETY GUARANTEE:
 * 1. This is a local preview only. Zero orders, KOTs, or payments are created in Phase 2.4.
 * 2. Uses integer minor units (cents) for exact arithmetic.
 */
data class MenuSelectionItem(
    val item: WaiterMenuItem,
    val selectedVariant: WaiterMenuVariant? = null,
    val selectedAddons: List<WaiterMenuAddon> = emptyList(),
    val quantity: Int = 1,
    val notes: String = ""
) {
    val unitPriceCents: Long
        get() {
            val basePrice = selectedVariant?.priceCents ?: item.effectivePriceCents
            val addonsPrice = selectedAddons.sumOf { it.priceCents }
            return basePrice + addonsPrice
        }

    val lineTotalCents: Long
        get() = unitPriceCents * quantity
}

data class MenuOrderSummary(
    val items: List<MenuSelectionItem> = emptyList()
) {
    val totalCount: Int
        get() = items.sumOf { it.quantity }

    val estimatedSubtotalCents: Long
        get() = items.sumOf { it.lineTotalCents }

    val isEmpty: Boolean
        get() = items.isEmpty()
}
