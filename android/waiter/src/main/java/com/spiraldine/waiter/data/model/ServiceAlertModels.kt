package com.spiraldine.waiter.data.model

import org.json.JSONArray
import org.json.JSONObject

enum class AlertCategory {
    PICKUP,
    ASSISTANCE
}

enum class AlertType {
    KITCHEN_PICKUP,
    CALL_WAITER,
    WATER,
    BILL_REQUEST,
    HELP,
    CUSTOM;

    companion object {
        fun fromString(value: String): AlertType {
            val clean = value.trim().lowercase()
            return when {
                clean.contains("pickup") || clean.contains("ready") || clean.contains("dish") -> KITCHEN_PICKUP
                clean.contains("water") -> WATER
                clean.contains("bill") || clean.contains("check") -> BILL_REQUEST
                clean.contains("help") || clean.contains("assist") -> HELP
                clean.contains("waiter") || clean.contains("call") -> CALL_WAITER
                else -> CUSTOM
            }
        }
    }
}

enum class AlertStatus {
    PENDING,
    IN_PROGRESS,
    RESOLVED,
    CANCELLED;

    companion object {
        fun fromString(value: String): AlertStatus {
            return when (value.trim().lowercase()) {
                "accepted", "in_progress", "claimed" -> IN_PROGRESS
                "completed", "resolved", "served" -> RESOLVED
                "cancelled", "rejected" -> CANCELLED
                else -> PENDING
            }
        }
    }
}

enum class UrgencyTier {
    NORMAL,   // < 1 min (0-59s) -> Green
    WARNING,  // 1-2 mins (60-119s) -> Amber
    URGENT    // > 2 mins (120s+) -> Flashing Red
}

data class PickupItem(
    val name: String,
    val quantity: Int,
    val station: String? = null,
    val notes: String? = null
) {
    fun toJson(): JSONObject {
        val obj = JSONObject()
        obj.put("name", name)
        obj.put("quantity", quantity)
        if (station != null) obj.put("station", station)
        if (notes != null) obj.put("notes", notes)
        return obj
    }

    companion object {
        fun fromJson(json: JSONObject): PickupItem {
            return PickupItem(
                name = json.optString("name", "Dish"),
                quantity = json.optInt("quantity", 1),
                station = json.optString("station").takeIf { it.isNotBlank() },
                notes = json.optString("notes").takeIf { it.isNotBlank() }
            )
        }

        fun parseList(jsonString: String): List<PickupItem> {
            if (jsonString.isBlank()) return emptyList()
            return try {
                val array = JSONArray(jsonString)
                val list = mutableListOf<PickupItem>()
                for (i in 0 until array.length()) {
                    list.add(fromJson(array.getJSONObject(i)))
                }
                list
            } catch (_: Exception) {
                emptyList()
            }
        }

        fun serializeList(items: List<PickupItem>): String {
            val array = JSONArray()
            items.forEach { array.put(it.toJson()) }
            return array.toString()
        }
    }
}

data class WaiterServiceAlert(
    val alertId: String,
    val tenantId: String,
    val branchId: String,
    val category: AlertCategory,
    val alertType: AlertType,
    val status: AlertStatus,
    val tableId: String,
    val tableNumber: String,
    val orderId: String? = null,
    val description: String,
    val priority: String = "normal",
    val createdAt: Long,
    val readyAt: Long? = null,
    val claimedBy: String? = null,
    val claimedById: String? = null,
    val claimedAt: Long? = null,
    val items: List<PickupItem> = emptyList(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val isClaimed: Boolean
        get() = status == AlertStatus.IN_PROGRESS || !claimedById.isNullOrBlank()

    fun getElapsedSeconds(currentTimestamp: Long = System.currentTimeMillis()): Long {
        val referenceTime = readyAt ?: createdAt
        return maxOf(0L, (currentTimestamp - referenceTime) / 1000L)
    }

    fun getUrgencyTier(currentTimestamp: Long = System.currentTimeMillis()): UrgencyTier {
        val elapsed = getElapsedSeconds(currentTimestamp)
        return when {
            elapsed >= 120L -> UrgencyTier.URGENT
            elapsed >= 60L -> UrgencyTier.WARNING
            else -> UrgencyTier.NORMAL
        }
    }

    fun getFormattedElapsed(currentTimestamp: Long = System.currentTimeMillis()): String {
        val seconds = getElapsedSeconds(currentTimestamp)
        val mins = seconds / 60
        val remainingSecs = seconds % 60
        return if (mins > 0) {
            "${mins}m ${remainingSecs}s"
        } else {
            "${remainingSecs}s"
        }
    }
}
