package com.spiraldine.waiter.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import com.spiraldine.waiter.data.model.WaiterMenuCombo
import com.spiraldine.waiter.data.model.WaiterMenuComboItem
import org.json.JSONArray

/**
 * Local Room Entity for bundled combo meals.
 */
@Entity(
    tableName = "waiter_menu_combos",
    primaryKeys = ["tenantId", "id"],
    indices = [
        Index(value = ["tenantId", "isAvailable"])
    ]
)
data class WaiterComboEntity(
    val tenantId: String,
    val id: String,
    val name: String,
    val description: String = "",
    val priceCents: Long,
    val itemsJson: String = "[]",
    val isAvailable: Boolean = true,
    val isPublished: Boolean = true,
    val imageUrl: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
)

fun WaiterComboEntity.toDomainModel(): WaiterMenuCombo {
    val itemsList = mutableListOf<WaiterMenuComboItem>()
    try {
        val arr = JSONArray(itemsJson)
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i)
            if (obj != null) {
                val itId = obj.optString("itemId", "").trim()
                if (itId.isNotEmpty()) {
                    itemsList.add(
                        WaiterMenuComboItem(
                            itemId = itId,
                            itemName = obj.optString("itemName").takeIf { it.isNotBlank() },
                            quantity = obj.optInt("quantity", 1)
                        )
                    )
                }
            }
        }
    } catch (_: Exception) {}

    return WaiterMenuCombo(
        id = id,
        tenantId = tenantId,
        name = name,
        description = description,
        priceCents = priceCents,
        items = itemsList,
        isAvailable = isAvailable,
        isPublished = isPublished,
        imageUrl = imageUrl
    )
}
