package com.spiraldine.waiter.data.model

data class WaiterMenuCategory(
    val id: String,
    val tenantId: String,
    val name: String,
    val description: String,
    val displayOrder: Int,
    val isActive: Boolean,
    val imageUrl: String?
)
