package com.spiraldine.waiter.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import com.spiraldine.waiter.data.model.BillItem
import com.spiraldine.waiter.data.model.CoverSplit
import com.spiraldine.waiter.data.model.WaiterBill
import org.json.JSONArray
import org.json.JSONObject

/**
 * Room entity for authoritative bill cache.
 */
@Entity(
    tableName = "waiter_bills",
    primaryKeys = ["tenantId", "branchId", "tableId", "billId"],
    indices = [
        Index(value = ["tenantId", "branchId", "tableId"])
    ]
)
data class WaiterBillEntity(
    val tenantId: String,
    val branchId: String,
    val tableId: String,
    val billId: String,
    val orderId: String,
    val sessionId: String,
    val tableNumber: String,
    val invoiceNumber: String,
    val subtotalCents: Long,
    val taxCents: Long,
    val serviceChargeCents: Long,
    val discountCents: Long,
    val tipCents: Long,
    val totalCents: Long,
    val paidAmountCents: Long,
    val remainingAmountCents: Long,
    val paymentStatus: String,
    val currency: String,
    val currencySymbol: String,
    val itemsJson: String,
    val splitsJson: String,
    val isSplit: Boolean,
    val splitType: String?,
    val updatedAt: Long
) {
    fun toDomain(): WaiterBill {
        val itemsList = mutableListOf<BillItem>()
        try {
            val arr = JSONArray(itemsJson)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i)
                if (obj != null) {
                    itemsList.add(BillItem.fromJson(obj))
                }
            }
        } catch (_: Exception) {}

        val splitsList = mutableListOf<CoverSplit>()
        try {
            val arr = JSONArray(splitsJson)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i)
                if (obj != null) {
                    splitsList.add(CoverSplit.fromJson(obj))
                }
            }
        } catch (_: Exception) {}

        return WaiterBill(
            id = billId,
            billId = billId,
            orderId = orderId,
            tenantId = tenantId,
            branchId = branchId,
            tableId = tableId,
            tableNumber = tableNumber,
            sessionId = sessionId,
            invoiceNumber = invoiceNumber,
            subtotalCents = subtotalCents,
            taxCents = taxCents,
            serviceChargeCents = serviceChargeCents,
            discountCents = discountCents,
            tipCents = tipCents,
            totalCents = totalCents,
            paidAmountCents = paidAmountCents,
            remainingAmountCents = remainingAmountCents,
            paymentStatus = paymentStatus,
            currency = currency,
            currencySymbol = currencySymbol,
            items = itemsList,
            splits = splitsList,
            isSplit = isSplit,
            splitType = splitType
        )
    }

    companion object {
        fun fromDomain(domain: WaiterBill): WaiterBillEntity {
            val itemsArr = JSONArray()
            domain.items.forEach { itemsArr.put(it.toJson()) }

            val splitsArr = JSONArray()
            domain.splits.forEach { splitsArr.put(it.toJson()) }

            return WaiterBillEntity(
                tenantId = domain.tenantId,
                branchId = domain.branchId,
                tableId = domain.tableId,
                billId = domain.billId,
                orderId = domain.orderId,
                sessionId = domain.sessionId,
                tableNumber = domain.tableNumber,
                invoiceNumber = domain.invoiceNumber,
                subtotalCents = domain.subtotalCents,
                taxCents = domain.taxCents,
                serviceChargeCents = domain.serviceChargeCents,
                discountCents = domain.discountCents,
                tipCents = domain.tipCents,
                totalCents = domain.totalCents,
                paidAmountCents = domain.paidAmountCents,
                remainingAmountCents = domain.remainingAmountCents,
                paymentStatus = domain.paymentStatus,
                currency = domain.currency,
                currencySymbol = domain.currencySymbol,
                itemsJson = itemsArr.toString(),
                splitsJson = splitsArr.toString(),
                isSplit = domain.isSplit,
                splitType = domain.splitType,
                updatedAt = System.currentTimeMillis()
            )
        }
    }
}
