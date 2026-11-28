package com.spiraldine.waiter.data.model

data class WaiterMenuSnapshot(
    val tenantId: String,
    val branchId: String,
    val syncedAt: Long,
    val categories: List<WaiterMenuCategory>,
    val items: List<WaiterMenuItem>,
    val variants: List<WaiterMenuVariant>,
    val addons: List<WaiterMenuAddon>,
    val combos: List<WaiterMenuCombo>,
    val currency: String = "INR",
    val currencySymbol: String = "₹"
)
