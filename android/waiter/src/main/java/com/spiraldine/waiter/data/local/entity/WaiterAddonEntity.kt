package com.spiraldine.waiter.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import com.spiraldine.waiter.data.model.WaiterMenuAddon
import org.json.JSONArray

/**
 * Local Room Entity for dish add-ons and modifiers.
 */
@Entity(
    tableName = "waiter_menu_addons",
    primaryKeys = ["tenantId", "id"],
    indices = [
        Index(value = ["tenantId", "itemId"]),
        Index(value = ["tenantId", "isGlobal"])
    ]
)
data class WaiterAddonEntity(
    val tenantId: String,
    val id: String,
    val itemId: String? = null,
    val name: String,
    val priceCents: Long,
    val isAvailable: Boolean = true,
    val isGlobal: Boolean = false,
    val applicableItemsJson: String = "[]",
    val updatedAt: Long = System.currentTimeMillis()
)

fun WaiterAddonEntity.toDomainModel(): WaiterMenuAddon {
    val applicableList = mutableListOf<String>()
    try {
        val arr = JSONArray(applicableItemsJson)
        for (i in 0 until arr.length()) {
            val it = arr.optString(i, "").trim()
            if (it.isNotEmpty()) applicableList.add(it)
        }
    } catch (_: Exception) {}

    return WaiterMenuAddon(
        id = id,
        tenantId = tenantId,
        itemId = itemId,
        name = name,
        priceCents = priceCents,
        isAvailable = isAvailable,
        isGlobal = isGlobal,
        applicableItems = applicableList
    )
}
