package com.spiraldine.waiter.data.model

data class WaiterMenuAddon(
    val id: String,
    val tenantId: String,
    val itemId: String?,
    val name: String,
    val priceCents: Long,
    val isAvailable: Boolean,
    val isGlobal: Boolean,
    val applicableItems: List<String>
)
