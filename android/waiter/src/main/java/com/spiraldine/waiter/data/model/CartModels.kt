package com.spiraldine.waiter.data.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * Domain representation of an individual item in the active cart.
 * All financial amounts are held in strict integer minor units (cents / paise) using Long.
 */
data class CartItem(
    val cartItemId: String,
    val item: WaiterMenuItem,
    val selectedVariant: WaiterMenuVariant? = null,
    val selectedAddons: List<WaiterMenuAddon> = emptyList(),
    val quantity: Int = 1,
    val notes: String = "",
    val seatNumber: Int? = null
) {
    init {
        require(quantity in 1..100) { "Quantity must be between 1 and 100." }
    }

    val unitPriceCents: Long
        get() {
            val base = selectedVariant?.priceCents ?: item.effectivePriceCents
            val addons = selectedAddons.sumOf { it.priceCents }
            return base + addons
        }

    val lineTotalCents: Long
        get() = unitPriceCents * quantity

    /**
     * Serializes selected add-ons to a compact JSON string for Room caching.
     */
    fun serializeAddonsJson(): String {
        if (selectedAddons.isEmpty()) return "[]"
        val arr = JSONArray()
        for (addon in selectedAddons) {
            val obj = JSONObject()
            obj.put("id", addon.id)
            obj.put("name", addon.name)
            obj.put("priceCents", addon.priceCents)
            arr.put(obj)
        }
        return arr.toString()
    }
}

/**
 * Domain representation of an active order cart for a specific dining table.
 */
data class TableCart(
    val tenantId: String,
    val branchId: String,
    val tableId: String,
    val tableNumber: String,
    val sessionId: String,
    val items: List<CartItem> = emptyList(),
    val specialInstructions: String = "",
    val currency: String = "INR",
    val currencySymbol: String = "₹"
) {
    val totalCount: Int
        get() = items.sumOf { it.quantity }

    val estimatedSubtotalCents: Long
        get() = items.sumOf { it.lineTotalCents }

    val isEmpty: Boolean
        get() = items.isEmpty()
}

/**
 * Lifecycle states for an order submission.
 */
enum class OrderSubmissionStatus {
    EMPTY,
    DRAFT,
    READY_TO_SUBMIT,
    SUBMITTING,
    SUBMISSION_PENDING,
    SUBMISSION_CONFIRMED,
    SUBMISSION_FAILED,
    SUBMISSION_UNKNOWN
}

/**
 * Network request payload for submitting an order to POST /api/orders/create.
 */
data class OrderSubmissionRequest(
    val tenantId: String,
    val branchId: String,
    val tableId: String,
    val tableNumber: String,
    val tableName: String,
    val sessionId: String,
    val primaryOrderId: String? = null,
    val orderSequence: Int = 1,
    val isAdditionalOrder: Boolean = false,
    val idempotencyKey: String,
    val orderSource: String = "waiter",
    val orderType: String = "dine_in",
    val specialInstructions: String = "",
    val items: List<OrderItemSubmissionRequest>
) {
    fun toJsonString(): String {
        val root = JSONObject()
        root.put("tenantId", tenantId)
        root.put("branchId", branchId)
        root.put("tableId", tableId)
        root.put("tableNumber", tableNumber)
        root.put("tableName", tableName)
        root.put("sessionId", sessionId)
        if (!primaryOrderId.isNullOrBlank()) {
            root.put("primaryOrderId", primaryOrderId)
        }
        root.put("orderSequence", orderSequence)
        root.put("isAdditionalOrder", isAdditionalOrder)
        root.put("idempotencyKey", idempotencyKey)
        root.put("orderSource", orderSource)
        root.put("orderType", orderType)
        if (specialInstructions.isNotBlank()) {
            root.put("specialInstructions", specialInstructions)
        }

        val itemsArr = JSONArray()
        for (item in items) {
            val itemObj = JSONObject()
            itemObj.put("itemId", item.itemId)
            itemObj.put("orderItemId", item.orderItemId)
            itemObj.put("count", item.count)
            if (item.notes.isNotBlank()) {
                itemObj.put("notes", item.notes)
            }
            if (!item.station.isNullOrBlank()) {
                itemObj.put("station", item.station)
            }
            if (!item.variantId.isNullOrBlank()) {
                itemObj.put("variantId", item.variantId)
            }
            if (item.seatNumber != null && item.seatNumber >= 1) {
                itemObj.put("seatNumber", item.seatNumber)
            }
            if (item.addonIds.isNotEmpty()) {
                val addonsArr = JSONArray()
                item.addonIds.forEach { addonsArr.put(it) }
                itemObj.put("addonIds", addonsArr)
            }
            itemsArr.put(itemObj)
        }
        root.put("items", itemsArr)
        return root.toString()
    }
}

data class OrderItemSubmissionRequest(
    val itemId: String,
    val orderItemId: String,
    val count: Int,
    val notes: String = "",
    val station: String? = null,
    val variantId: String? = null,
    val addonIds: List<String> = emptyList(),
    val name: String? = null,
    val priceCents: Long? = null,
    val seatNumber: Int? = null
)

/**
 * Backend-confirmed order outcome returned from POST /api/orders/create.
 */
data class ConfirmedOrderResult(
    val orderId: String,
    val primaryOrderId: String,
    val sessionId: String,
    val kotTicketId: String,
    val tableNumber: String,
    val totalCents: Long,
    val status: String = "NEW",
    val isDuplicate: Boolean = false,
    val itemCount: Int = 0,
    val createdAt: String = ""
)
