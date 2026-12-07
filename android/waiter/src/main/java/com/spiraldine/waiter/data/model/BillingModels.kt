package com.spiraldine.waiter.data.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * Domain representation of an individual item in a finalized or active bill.
 * All monetary values are strictly represented in integer minor units (Long cents / paise).
 */
data class BillItem(
    val orderItemId: String,
    val itemId: String,
    val name: String,
    val count: Int,
    val unitPriceCents: Long,
    val totalPriceCents: Long,
    val variantName: String? = null,
    val notes: String? = null,
    val seatNumber: Int? = null
) {
    fun toJson(): JSONObject {
        val obj = JSONObject()
        obj.put("orderItemId", orderItemId)
        obj.put("itemId", itemId)
        obj.put("name", name)
        obj.put("count", count)
        obj.put("unitPriceCents", unitPriceCents)
        obj.put("totalPriceCents", totalPriceCents)
        if (variantName != null) obj.put("variantName", variantName)
        if (notes != null) obj.put("notes", notes)
        if (seatNumber != null) obj.put("seatNumber", seatNumber)
        return obj
    }

    companion object {
        fun fromJson(obj: JSONObject): BillItem {
            val count = obj.optInt("count", obj.optInt("quantity", 1)).coerceAtLeast(1)
            val unitCents = when {
                obj.has("unitPriceCents") && !obj.isNull("unitPriceCents") -> obj.optLong("unitPriceCents", 0L)
                obj.has("pricePerUnit") && !obj.isNull("pricePerUnit") -> obj.optLong("pricePerUnit", 0L)
                obj.has("price") && !obj.isNull("price") -> obj.optLong("price", 0L)
                else -> 0L
            }
            val totalCents = if (obj.has("totalPriceCents") && !obj.isNull("totalPriceCents")) {
                obj.optLong("totalPriceCents", unitCents * count)
            } else {
                unitCents * count
            }
            return BillItem(
                orderItemId = obj.optString("orderItemId", ""),
                itemId = obj.optString("itemId", ""),
                name = obj.optString("name", "Item"),
                count = count,
                unitPriceCents = unitCents,
                totalPriceCents = totalCents,
                variantName = obj.optString("variantName").takeIf { it.isNotBlank() },
                notes = obj.optString("notes").takeIf { it.isNotBlank() },
                seatNumber = if (obj.has("seatNumber") && !obj.isNull("seatNumber")) obj.optInt("seatNumber") else null
            )
        }
    }
}

/**
 * An item assigned to a specific cover in a By-Item or By-Seat bill split.
 */
data class CoverSplitItem(
    val orderItemId: String,
    val name: String,
    val count: Int,
    val unitPriceCents: Long,
    val totalPriceCents: Long,
    val seatNumber: Int? = null
) {
    fun toJson(): JSONObject {
        val obj = JSONObject()
        obj.put("orderItemId", orderItemId)
        obj.put("name", name)
        obj.put("count", count)
        obj.put("unitPriceCents", unitPriceCents)
        obj.put("totalPriceCents", totalPriceCents)
        if (seatNumber != null) obj.put("seatNumber", seatNumber)
        return obj
    }

    companion object {
        fun fromJson(obj: JSONObject): CoverSplitItem {
            return CoverSplitItem(
                orderItemId = obj.optString("orderItemId", ""),
                name = obj.optString("name", "Item"),
                count = obj.optInt("count", 1),
                unitPriceCents = obj.optLong("unitPriceCents", 0L),
                totalPriceCents = obj.optLong("totalPriceCents", 0L),
                seatNumber = if (obj.has("seatNumber") && !obj.isNull("seatNumber")) obj.optInt("seatNumber") else null
            )
        }
    }
}

/**
 * A cover slice in a split bill.
 */
data class CoverSplit(
    val coverId: String,
    val coverNumber: Int,
    val coverName: String,
    val allocatedAmountCents: Long,
    val paidAmountCents: Long = 0L,
    val isPaid: Boolean = false,
    val paymentMethod: String? = null,
    val paymentRef: String? = null,
    val paidAt: String? = null,
    val itemIds: List<String> = emptyList(),
    val items: List<CoverSplitItem> = emptyList(),
    val seatNumber: Int? = null
) {
    val remainingAmountCents: Long
        get() = (allocatedAmountCents - paidAmountCents).coerceAtLeast(0L)

    fun toJson(): JSONObject {
        val obj = JSONObject()
        obj.put("coverId", coverId)
        obj.put("coverNumber", coverNumber)
        obj.put("coverName", coverName)
        obj.put("allocatedAmountCents", allocatedAmountCents)
        obj.put("paidAmountCents", paidAmountCents)
        obj.put("isPaid", isPaid)
        if (paymentMethod != null) obj.put("paymentMethod", paymentMethod)
        if (paymentRef != null) obj.put("paymentRef", paymentRef)
        if (paidAt != null) obj.put("paidAt", paidAt)

        val itemIdsArr = JSONArray()
        itemIds.forEach { itemIdsArr.put(it) }
        obj.put("itemIds", itemIdsArr)

        val itemsArr = JSONArray()
        items.forEach { itemsArr.put(it.toJson()) }
        obj.put("items", itemsArr)
        if (seatNumber != null) obj.put("seatNumber", seatNumber)

        return obj
    }

    companion object {
        fun fromJson(obj: JSONObject): CoverSplit {
            val itemIdsList = mutableListOf<String>()
            val itemIdsArr = obj.optJSONArray("itemIds")
            if (itemIdsArr != null) {
                for (i in 0 until itemIdsArr.length()) {
                    itemIdsList.add(itemIdsArr.optString(i))
                }
            }

            val itemsList = mutableListOf<CoverSplitItem>()
            val itemsArr = obj.optJSONArray("items")
            if (itemsArr != null) {
                for (i in 0 until itemsArr.length()) {
                    val itmObj = itemsArr.optJSONObject(i)
                    if (itmObj != null) {
                        itemsList.add(CoverSplitItem.fromJson(itmObj))
                    }
                }
            }

            return CoverSplit(
                coverId = obj.optString("coverId", ""),
                coverNumber = obj.optInt("coverNumber", 1),
                coverName = obj.optString("coverName", "Cover"),
                allocatedAmountCents = obj.optLong("allocatedAmountCents", 0L),
                paidAmountCents = obj.optLong("paidAmountCents", 0L),
                isPaid = obj.optBoolean("isPaid", false),
                paymentMethod = obj.optString("paymentMethod").takeIf { it.isNotBlank() },
                paymentRef = obj.optString("paymentRef").takeIf { it.isNotBlank() },
                paidAt = obj.optString("paidAt").takeIf { it.isNotBlank() },
                itemIds = itemIdsList,
                items = itemsList,
                seatNumber = if (obj.has("seatNumber") && !obj.isNull("seatNumber")) obj.optInt("seatNumber") else null
            )
        }
    }
}

/**
 * Split billing calculation models.
 */
enum class SplitType {
    EQUAL,
    CUSTOM_AMOUNT,
    BY_ITEM,
    BY_SEAT
}

/**
 * Supported waiter payment methods.
 */
enum class PaymentMethod(val id: String, val label: String) {
    CASH("cash", "Cash"),
    UPI("upi", "UPI / QR"),
    CARD("card", "Credit / Debit Card"),
    ROOM_CHARGE("room_charge", "Hotel Room Charge")
}

/**
 * Domain representation of a complete bill.
 */
data class WaiterBill(
    val id: String,
    val billId: String,
    val orderId: String,
    val tenantId: String,
    val branchId: String,
    val tableId: String,
    val tableNumber: String,
    val sessionId: String,
    val invoiceNumber: String,
    val subtotalCents: Long,
    val taxCents: Long,
    val serviceChargeCents: Long,
    val discountCents: Long = 0L,
    val tipCents: Long = 0L,
    val totalCents: Long,
    val paidAmountCents: Long = 0L,
    val remainingAmountCents: Long = totalCents - paidAmountCents,
    val paymentStatus: String = "unpaid", // "unpaid" | "partial" | "paid"
    val currency: String = "INR",
    val currencySymbol: String = "₹",
    val items: List<BillItem> = emptyList(),
    val splits: List<CoverSplit> = emptyList(),
    val isSplit: Boolean = splits.isNotEmpty(),
    val splitType: String? = null,
    val alreadySettled: Boolean = paymentStatus.equals("paid", ignoreCase = true)
) {
    val isFullyPaid: Boolean
        get() = remainingAmountCents <= 0L || paymentStatus.equals("paid", ignoreCase = true)
}

/**
 * Request payload for settling payment.
 */
data class PaymentSubmissionRequest(
    val tenantId: String,
    val branchId: String,
    val billId: String,
    val coverId: String? = null,
    val amountCents: Long,
    val paymentMethod: String,
    val cashTenderedCents: Long? = null,
    val upiTxnRef: String? = null,
    val cardRef: String? = null,
    val cardLast4: String? = null,
    val roomNumber: String? = null,
    val guestName: String? = null,
    val idempotencyKey: String,
    val notes: String? = null
) {
    fun toJsonString(): String {
        val obj = JSONObject()
        obj.put("tenantId", tenantId)
        obj.put("branchId", branchId)
        obj.put("billId", billId)
        if (coverId != null) obj.put("coverId", coverId)
        obj.put("amountCents", amountCents)
        obj.put("paymentMethod", paymentMethod)
        if (cashTenderedCents != null) obj.put("cashTenderedCents", cashTenderedCents)
        if (upiTxnRef != null) obj.put("upiTxnRef", upiTxnRef)
        if (cardRef != null) obj.put("cardRef", cardRef)
        if (cardLast4 != null) obj.put("cardLast4", cardLast4)
        if (roomNumber != null) obj.put("roomNumber", roomNumber)
        if (guestName != null) obj.put("guestName", guestName)
        obj.put("idempotencyKey", idempotencyKey)
        if (notes != null) obj.put("notes", notes)
        return obj.toString()
    }
}

/**
 * Result returned by payment settlement endpoint.
 */
data class PaymentSettlementResult(
    val success: Boolean,
    val transactionId: String,
    val billId: String,
    val paymentMethod: String,
    val amountPaidCents: Long,
    val remainingBalanceCents: Long,
    val changeDueCents: Long,
    val isFullySettled: Boolean,
    val paymentStatus: String,
    val transactionRef: String,
    val receiptNumber: String,
    val paidAt: String,
    val isDuplicate: Boolean = false
)
