package com.spiraldine.waiter.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import com.spiraldine.waiter.data.model.WaiterMenuCategory

/**
 * Local Room Entity for synchronized menu categories.
 * Scoped by [tenantId, id] to guarantee complete multi-tenant isolation.
 */
@Entity(
    tableName = "waiter_menu_categories",
    primaryKeys = ["tenantId", "id"],
    indices = [
        Index(value = ["tenantId", "displayOrder"])
    ]
)
data class WaiterCategoryEntity(
    val tenantId: String,
    val id: String,
    val name: String,
    val description: String = "",
    val displayOrder: Int = 0,
    val isActive: Boolean = true,
    val imageUrl: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
)

fun WaiterCategoryEntity.toDomainModel(): WaiterMenuCategory {
    return WaiterMenuCategory(
        id = id,
        tenantId = tenantId,
        name = name,
        description = description,
        displayOrder = displayOrder,
        isActive = isActive,
        imageUrl = imageUrl
    )
}
