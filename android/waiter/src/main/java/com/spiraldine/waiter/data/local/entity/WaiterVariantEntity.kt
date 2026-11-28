package com.spiraldine.waiter.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import com.spiraldine.waiter.data.model.WaiterMenuVariant

/**
 * Local Room Entity for item portion variants.
 */
@Entity(
    tableName = "waiter_menu_variants",
    primaryKeys = ["tenantId", "id"],
    indices = [
        Index(value = ["tenantId", "itemId"])
    ]
)
data class WaiterVariantEntity(
    val tenantId: String,
    val id: String,
    val itemId: String,
    val name: String,
    val priceCents: Long,
    val priceOffsetCents: Long? = null,
    val isAvailable: Boolean = true,
    val updatedAt: Long = System.currentTimeMillis()
)

fun WaiterVariantEntity.toDomainModel(): WaiterMenuVariant {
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
