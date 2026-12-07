package com.spiraldine.kitchen.data.repository

import com.google.firebase.Timestamp
import com.spiraldine.kitchen.data.local.KitchenOrderEntity
import com.spiraldine.kitchen.data.local.KitchenOrderItemEntity
import com.spiraldine.kitchen.data.local.KitchenTicketEntity
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Mapper between raw Firestore documents and Room entities.
 * Preserves stable document identifiers and normalizes statuses and stations.
 */
object KitchenFirestoreMapper {

    fun mapOrder(
        docId: String,
        data: Map<String, Any?>,
        tenantId: String,
        branchId: String
    ): Pair<KitchenOrderEntity, List<KitchenOrderItemEntity>> {
        val orderId = (data["orderId"] as? String)?.takeIf { it.isNotBlank() } ?: docId
        val tableNumber = (data["tableNumber"] as? String)
            ?: (data["tableName"] as? String)
            ?: "Walk-in"
        val tableName = data["tableName"] as? String
        val tableId = data["tableId"] as? String
        val orderType = (data["orderType"] as? String) ?: "dine_in"
        val status = normalizeOrderStatus(data["status"] as? String)
        val orderVersion = (data["orderVersion"] as? Number)?.toLong() ?: 1L
        val serverCreatedAt = parseTimestampAsIso(data["createdAt"]) ?: ""
        val serverUpdatedAt = parseTimestampAsIso(data["updatedAt"])
        val priority = (data["priority"] as? String) ?: "normal"
        val totalAmount = (data["total"] as? Number)?.toLong()
            ?: (data["totalAmount"] as? Number)?.toLong()
            ?: 0L
        val kitchenNotes = (data["kitchenNotes"] as? String) ?: (data["notes"] as? String)
        val customerName = (data["customerName"] as? String) ?: "Guest"

        val rawItems = data["items"] as? List<*> ?: emptyList<Any>()
        val orderItems = mutableListOf<KitchenOrderItemEntity>()

        rawItems.forEachIndexed { index, rawItem ->
            if (rawItem is Map<*, *>) {
                @Suppress("UNCHECKED_CAST")
                val itemMap = rawItem as Map<String, Any?>
                val orderItemId = (itemMap["orderItemId"] as? String)
                    ?: (itemMap["id"] as? String)
                    ?: "${orderId}_item_${index + 1}"
                val itemId = (itemMap["itemId"] as? String) ?: (itemMap["menuItemId"] as? String) ?: orderItemId
                val name = (itemMap["name"] as? String) ?: "Item ${index + 1}"
                val count = (itemMap["count"] as? Number)?.toInt() ?: 1
                val notes = (itemMap["notes"] as? String) ?: (itemMap["itemNotes"] as? String)
                val itemStatus = normalizeItemStatus(itemMap["status"] ?: itemMap["prepStatus"])
                val station = normalizeStation(itemMap["station"] as? String, itemMap["category"] as? String)
                val course = itemMap["course"] as? String
                val prepTimeMinutes = (itemMap["prepTimeMinutes"] as? Number)?.toInt() ?: 15
                val isVeg = (itemMap["isVeg"] as? Boolean) ?: (itemMap["veg"] as? Boolean) ?: false
                val assignedChefId = itemMap["assignedChefId"] as? String
                val assignedChefName = itemMap["assignedChefName"] as? String
                val preparationStartedAt = parseTimestampAsIso(itemMap["preparationStartedAt"])
                val readyAt = parseTimestampAsIso(itemMap["readyAt"])
                val servedAt = parseTimestampAsIso(itemMap["servedAt"])

                orderItems.add(
                    KitchenOrderItemEntity(
                        orderItemId,
                        orderId,
                        tenantId,
                        branchId,
                        itemId,
                        name,
                        count,
                        notes,
                        itemStatus,
                        station,
                        course,
                        prepTimeMinutes,
                        isVeg,
                        assignedChefId,
                        assignedChefName,
                        preparationStartedAt,
                        readyAt,
                        servedAt,
                        "SYNCED",
                        System.currentTimeMillis()
                    )
                )
            }
        }

        val orderEntity = KitchenOrderEntity(
            orderId,
            tenantId,
            branchId,
            tableNumber,
            tableName,
            tableId,
            orderType,
            status,
            orderVersion,
            serverCreatedAt,
            serverUpdatedAt,
            priority,
            totalAmount,
            orderItems.size,
            kitchenNotes,
            customerName,
            "SYNCED",
            System.currentTimeMillis()
        )

        return Pair(orderEntity, orderItems)
    }

    fun mapTicket(
        docId: String,
        data: Map<String, Any?>,
        tenantId: String,
        branchId: String
    ): KitchenTicketEntity {
        val ticketId = (data["id"] as? String) ?: docId
        val ticketNumber = (data["ticketNumber"] as? String) ?: "#001"
        val numericTicketNumber = (data["numericTicketNumber"] as? Number)?.toLong() ?: 1L
        val orderId = (data["orderId"] as? String) ?: ""
        val tableNumber = (data["tableNumber"] as? String) ?: (data["tableName"] as? String) ?: ""
        val round = (data["round"] as? Number)?.toInt() ?: 1
        val isSupplementary = (data["isSupplementary"] as? Boolean) ?: (round > 1)
        val station = normalizeStation(data["station"] as? String, null)
        val status = normalizeKotStatus(data["status"] as? String)
        val source = (data["source"] as? String) ?: "pos"
        val specialInstructions = data["specialInstructions"] as? String
        val serverCreatedAt = parseTimestampAsIso(data["createdAt"]) ?: ""
        val serverUpdatedAt = parseTimestampAsIso(data["updatedAt"])

        val rawItems = data["items"] as? List<*> ?: emptyList<Any>()
        val itemsArray = JSONArray()
        rawItems.forEach { rawItem ->
            if (rawItem is Map<*, *>) {
                val json = JSONObject()
                rawItem.forEach { (k, v) ->
                    if (k != null) json.put(k.toString(), v)
                }
                itemsArray.put(json)
            }
        }

        return KitchenTicketEntity(
            ticketId,
            ticketNumber,
            numericTicketNumber,
            orderId,
            tenantId,
            branchId,
            tableNumber,
            round,
            isSupplementary,
            station,
            status,
            source,
            itemsArray.toString(),
            specialInstructions,
            serverCreatedAt,
            serverUpdatedAt,
            "SYNCED",
            System.currentTimeMillis()
        )
    }

    fun normalizeOrderStatus(status: String?): String {
        if (status.isNullOrBlank()) return "NEW"
        val clean = status.trim().uppercase()
        return when (clean) {
            "NEW", "PLACED", "ACCEPTED", "CHEF_ASSIGNED", "PREPARING",
            "PARTIALLY_READY", "READY", "SERVED", "COMPLETED", "PAID",
            "CLOSED", "ARCHIVED", "CANCELLED" -> clean
            "CREATED", "SENT_TO_KITCHEN" -> "NEW"
            "DELIVERED" -> "SERVED"
            else -> clean
        }
    }

    fun normalizeItemStatus(status: Any?): String {
        if (status !is String || status.isBlank()) return "NOT_STARTED"
        val clean = status.trim().uppercase()
        return when (clean) {
            "COOKING" -> "PREPARING"
            "DELIVERED", "COMPLETED" -> "SERVED"
            "PAUSED" -> "ON_HOLD"
            "PENDING" -> "NOT_STARTED"
            "NOT_STARTED", "PREPARING", "READY", "SERVED", "ON_HOLD", "CANCELLED" -> clean
            else -> "NOT_STARTED"
        }
    }

    fun normalizeStation(station: String?, category: String?): String {
        val raw = (station ?: category ?: "").trim().uppercase()
        return when {
            raw.contains("TANDOOR") || raw.contains("ROTI") || raw.contains("NAAN") || raw.contains("BREAD") -> "TANDOOR"
            raw.contains("CHINESE") || raw.contains("WOK") || raw.contains("ASIAN") || raw.contains("NOODLE") || raw.contains("MOMO") -> "CHINESE"
            raw.contains("STARTER") || raw.contains("APPETIZER") || raw.contains("GRILL") || raw.contains("BBQ") || raw.contains("FRYER") || raw.contains("SNACK") -> "STARTERS"
            raw.contains("BEVERAGE") || raw.contains("DRINK") || raw.contains("BAR") || raw.contains("JUICE") || raw.contains("COFFEE") || raw.contains("TEA") -> "BEVERAGES"
            raw.contains("DESSERT") || raw.contains("SWEET") || raw.contains("ICE CREAM") -> "DESSERTS"
            raw.contains("ALL") || raw.contains("CONSOLIDATED") -> "ALL"
            raw.contains("MAIN") || raw.contains("CURRY") || raw.contains("GRAVY") || raw.contains("RICE") || raw.contains("BIRYANI") -> "MAIN_KITCHEN"
            else -> "MAIN_KITCHEN"
        }
    }

    fun normalizeKotStatus(status: String?): String {
        if (status.isNullOrBlank()) return "NEW"
        val clean = status.trim().uppercase()
        return when (clean) {
            "NEW", "ACCEPTED", "PREPARING", "READY", "SERVED", "CANCELLED" -> clean
            "PRINTED", "SENT" -> "NEW"
            "COMPLETED" -> "SERVED"
            else -> "NEW"
        }
    }

    private fun parseTimestampAsIso(raw: Any?): String? {
        return when (raw) {
            is String -> raw.takeIf { it.isNotBlank() }
            is Timestamp -> formatUtcIso(raw.toDate())
            is Date -> formatUtcIso(raw)
            is Number -> formatUtcIso(Date(raw.toLong()))
            is Map<*, *> -> {
                val secs = (raw["seconds"] as? Number)?.toLong() ?: (raw["_seconds"] as? Number)?.toLong()
                secs?.let { formatUtcIso(Date(it * 1000L)) }
            }
            else -> null
        }
    }

    private fun formatUtcIso(date: Date): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(date)
    }
}
