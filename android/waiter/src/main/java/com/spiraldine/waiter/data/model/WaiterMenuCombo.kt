package com.spiraldine.waiter.data.model

data class WaiterMenuComboItem(
    val itemId: String,
    val itemName: String?,
    val quantity: Int
)

data class WaiterMenuCombo(
    val id: String,
    val tenantId: String,
    val name: String,
    val description: String,
    val priceCents: Long,
    val items: List<WaiterMenuComboItem>,
    val isAvailable: Boolean,
    val isPublished: Boolean,
    val imageUrl: String?
)
