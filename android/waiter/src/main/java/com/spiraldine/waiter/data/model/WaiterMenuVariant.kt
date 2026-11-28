package com.spiraldine.waiter.data.model

data class WaiterMenuVariant(
    val id: String,
    val tenantId: String,
    val itemId: String,
    val name: String,
    val priceCents: Long,
    val priceOffsetCents: Long?,
    val isAvailable: Boolean
)
