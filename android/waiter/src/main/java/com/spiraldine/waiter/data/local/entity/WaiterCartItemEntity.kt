package com.spiraldine.waiter.data.local.entity

import androidx.room.Entity
import androidx.room.Index

/**
 * Local Room Entity for persisting active table cart items.
 * Composite primary key [tenantId, branchId, tableId, cartItemId] guarantees strict tenant, branch,
 * and table isolation, preventing cross-table cart contamination.
 */
@Entity(
    tableName = "waiter_cart_items",
    primaryKeys = ["tenantId", "branchId", "tableId", "cartItemId"],
    indices = [
        Index(value = ["tenantId", "branchId", "tableId"])
    ]
)
data class WaiterCartItemEntity(
    val tenantId: String,
    val branchId: String,
    val tableId: String,
    val cartItemId: String,
    val itemId: String,
    val itemName: String,
    val quantity: Int,
    val variantId: String? = null,
    val variantName: String? = null,
    val variantPriceCents: Long? = null,
    val selectedAddonsJson: String = "[]",
    val notes: String = "",
    val unitPriceCents: Long,
    val station: String? = null,
    val isVeg: Boolean = false,
    val imageUrl: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
)
