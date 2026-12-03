package com.spiraldine.waiter.data.model

import com.spiraldine.waiter.data.datasource.WaiterServiceRemoteDataSource
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class WaiterLiveOrderItem(
    val itemId: String = "",
    val name: String,
    val quantity: Int,
    val priceRupees: Double,
    val station: String? = null,
    val category: String? = null,
    val status: String = "NEW",
    val notes: String? = null
)

data class WaiterOrderTimelineEvent(
    val type: String,
    val title: String,
    val description: String = "",
    val timestampMillis: Long,
    val performedBy: String = "System"
)

data class WaiterLiveOrder(
    val docId: String,
    val orderId: String,
    val tenantId: String,
    val branchId: String,
    val tableId: String,
    val tableNumber: String,
    val customerName: String,
    val customerPhone: String = "",
    val guestsCount: Int = 2,
    val status: String,         // NEW, PLACED, ACCEPTED, PREPARING, PARTIALLY_READY, READY, SERVED, DELIVERED, COMPLETED, ARCHIVED
    val paymentStatus: String,  // pending, paid
    val paymentMethod: String = "",
    val invoiceNumber: String = "",
    val subtotalAmount: Double = 0.0,
    val taxAmount: Double = 0.0,
    val totalAmount: Double,
    val items: List<WaiterLiveOrderItem>,
    val timeline: List<WaiterOrderTimelineEvent> = emptyList(),
    val waiterId: String? = null,
    val waiterName: String? = null,
    val assignedChefName: String? = null,
    val orderSequence: Int = 1,
    val primaryOrderId: String? = null,
    val createdAtMillis: Long,
    val readyAtMillis: Long? = null,
    val servedAtMillis: Long? = null,
    val paidAtMillis: Long? = null
) {
    val normalizedStatus: String get() = status.trim().uppercase()
    val isPaid: Boolean get() = paymentStatus.trim().equals("paid", ignoreCase = true)

    val isTerminal: Boolean
        get() = normalizedStatus in setOf("CANCELLED", "REJECTED", "ARCHIVED")

    val isReadyForPickup: Boolean
        get() = !isTerminal &&
            normalizedStatus !in setOf("SERVED", "DELIVERED", "DINING_COMPLETED", "COMPLETED") &&
            (normalizedStatus == "READY" ||
                normalizedStatus == "PARTIALLY_READY" ||
                items.any { it.status.equals("READY", ignoreCase = true) })

    val isServed: Boolean
        get() = normalizedStatus in setOf("SERVED", "DELIVERED", "DINING_COMPLETED", "COMPLETED", "ARCHIVED")

    val isActiveForTable: Boolean
        get() = !isTerminal && !(isServed && isPaid)

    val isCompletedHistory: Boolean
        get() = isTerminal || isPaid || normalizedStatus == "COMPLETED"

    val readyItemCount: Int
        get() = when {
            normalizedStatus == "READY" -> items.sumOf { it.quantity }.coerceAtLeast(1)
            else -> items.filter { it.status.equals("READY", ignoreCase = true) }.sumOf { it.quantity }
        }

    val totalItemCount: Int
        get() = items.sumOf { it.quantity }.coerceAtLeast(items.size)

    val itemsSnippet: String
        get() {
            if (items.isEmpty()) return ""
            val shown = items.take(3).joinToString(", ") { "${it.quantity}x ${it.name}" }
            return if (items.size > 3) "$shown..." else shown
        }

    companion object {
        fun parseFromFirestore(
            data: Map<String, Any?>,
            docId: String,
            tenantId: String,
            branchId: String,
            includeArchived: Boolean = false
        ): WaiterLiveOrder? {
            val status = (data["status"] ?: "NEW").toString().trim().uppercase()
            if (!includeArchived && (status == "CANCELLED" || status == "ARCHIVED" || status == "REJECTED")) {
                return null
            }

            val docBranch = data["branchId"]?.toString()?.trim()
            if (branchId.isNotEmpty() && branchId != "*" && branchId != "all") {
                if (!docBranch.isNullOrEmpty() && !docBranch.equals(branchId, ignoreCase = true)) {
                    return null
                }
            }
            val effectiveBranch = docBranch?.takeIf { it.isNotBlank() } ?: branchId

            val rawItems = (data["items"] as? List<*>) ?: emptyList<Any?>()
            val parsedItems = rawItems.mapNotNull { raw ->
                val map = raw as? Map<*, *> ?: return@mapNotNull null
                val qty = (map["quantity"] as? Number)?.toInt()
                    ?: (map["count"] as? Number)?.toInt()
                    ?: 1
                val price = (map["pricePerUnit"] as? Number)?.toDouble()
                    ?: (map["price"] as? Number)?.toDouble()
                    ?: 0.0
                val itemSt = (map["status"] ?: map["prepStatus"] ?: status).toString().trim().uppercase()
                WaiterLiveOrderItem(
                    itemId = (map["itemId"] ?: map["menuItemId"] ?: map["id"])?.toString().orEmpty(),
                    name = map["name"]?.toString()?.takeIf { it.isNotBlank() } ?: "Dish",
                    quantity = qty.coerceAtLeast(1),
                    priceRupees = price,
                    station = map["station"]?.toString()?.takeIf { it.isNotBlank() },
                    category = map["category"]?.toString()?.takeIf { it.isNotBlank() },
                    status = itemSt,
                    notes = (map["notes"] ?: map["specialInstructions"])?.toString()?.takeIf { it.isNotBlank() }
                )
            }

            val computedSubtotal = parsedItems.sumOf { it.priceRupees * it.quantity }
            val subtotal = (data["subtotal"] as? Number)?.toDouble() ?: computedSubtotal
            val tax = (data["tax"] as? Number)?.toDouble() ?: 0.0
            val rawTotal = (data["total"] as? Number)?.toDouble()
                ?: (data["totalAmount"] as? Number)?.toDouble()
                ?: computedSubtotal

            val createdMillis = WaiterServiceRemoteDataSource.parseAnyTimestampMillis(data["createdAt"])
            val rawTimeline = (data["timeline"] as? List<*>) ?: emptyList<Any?>()
            val parsedTimeline = rawTimeline.mapNotNull { ev ->
                val map = ev as? Map<*, *> ?: return@mapNotNull null
                val type = map["type"]?.toString()?.takeIf { it.isNotBlank() } ?: "EVENT"
                val title = map["title"]?.toString()?.takeIf { it.isNotBlank() } ?: type
                val ts = map["timestamp"]?.let { WaiterServiceRemoteDataSource.parseAnyTimestampMillis(it) } ?: createdMillis
                WaiterOrderTimelineEvent(
                    type = type,
                    title = title,
                    description = map["description"]?.toString().orEmpty(),
                    timestampMillis = ts,
                    performedBy = map["performedBy"]?.toString()?.takeIf { it.isNotBlank() } ?: "System"
                )
            }

            val orderId = (data["orderId"]?.toString()?.trim()?.takeIf { it.isNotBlank() }) ?: docId
            val tableId = (data["tableId"]?.toString()?.trim()).orEmpty()
            val tableNumber = WaiterServiceRemoteDataSource.normalizeTableNumber(
                data["tableNumber"] ?: data["table"] ?: data["tableName"]
            )
            val customerName = (data["customerName"] ?: data["userName"])
                ?.toString()?.trim()?.takeIf { it.isNotBlank() } ?: "Walk-in Guest"

            return WaiterLiveOrder(
                docId = docId,
                orderId = orderId,
                tenantId = tenantId,
                branchId = effectiveBranch,
                tableId = tableId,
                tableNumber = tableNumber,
                customerName = customerName,
                customerPhone = data["phone"]?.toString().orEmpty(),
                guestsCount = (data["guestsCount"] as? Number)?.toInt() ?: 2,
                status = status,
                paymentStatus = (data["paymentStatus"] ?: "pending").toString().trim().lowercase(),
                paymentMethod = data["paymentMethod"]?.toString().orEmpty(),
                invoiceNumber = data["invoiceNumber"]?.toString().orEmpty(),
                subtotalAmount = subtotal,
                taxAmount = tax,
                totalAmount = rawTotal,
                items = parsedItems,
                timeline = parsedTimeline,
                waiterId = (data["waiterId"] ?: data["assignedWaiterId"])?.toString()?.takeIf { it.isNotBlank() },
                waiterName = (data["waiterName"] ?: data["assignedWaiterName"] ?: data["createdByStaffName"])
                    ?.toString()?.takeIf { it.isNotBlank() },
                assignedChefName = data["assignedChefName"]?.toString()?.takeIf { it.isNotBlank() },
                orderSequence = (data["orderSequence"] as? Number)?.toInt() ?: 1,
                primaryOrderId = data["primaryOrderId"]?.toString()?.takeIf { it.isNotBlank() },
                createdAtMillis = createdMillis,
                readyAtMillis = data["readyAt"]?.let { WaiterServiceRemoteDataSource.parseAnyTimestampMillis(it) },
                servedAtMillis = (data["servedAt"] ?: data["deliveredAt"])?.let {
                    WaiterServiceRemoteDataSource.parseAnyTimestampMillis(it)
                },
                paidAtMillis = data["paidAt"]?.let { WaiterServiceRemoteDataSource.parseAnyTimestampMillis(it) }
            )
        }
    }
}

data class LiveOrdersSnapshot(
    val allOrders: List<WaiterLiveOrder> = emptyList(),
    val activeOrders: List<WaiterLiveOrder> = emptyList(),
    val completedOrders: List<WaiterLiveOrder> = emptyList(),
    val readyOrdersCount: Int = 0,
    val preparingOrdersCount: Int = 0,
    val deliveredTodayCount: Int = 0,
    val pendingBillsCount: Int = 0,
    val pendingBillsTotalRupees: Double = 0.0,
    val settledTodayCount: Int = 0,
    val settledTodayTotalRupees: Double = 0.0
) {
    fun ordersForTable(table: WaiterTable): List<WaiterLiveOrder> {
        val normTableNum = WaiterServiceRemoteDataSource.normalizeTableNumber(table.tableNumber)
        return activeOrders.filter { order ->
            val idMatch = table.id.isNotBlank() && order.tableId == table.id
            val numMatch = normTableNum != "—" && order.tableNumber.equals(normTableNum, ignoreCase = true)
            if (!idMatch && !numMatch) return@filter false

            if (table.status == TableStatus.CLEANING && order.isServed) {
                return@filter false
            }

            // If table was cleaned, paid out, or released AFTER this order was placed, do not re-attach it.
            val resetAt = table.lastResetAtMillis
            if (resetAt != null && !table.hasActiveOrder && order.createdAtMillis in 1..resetAt) {
                return@filter false
            }

            // If a fresh seating session started after an older order (with no direct activeOrder link), ignore the older order.
            val seatedAt = table.seatingTimeMillis
            if (seatedAt != null && !table.hasActiveOrder && order.createdAtMillis in 1 until (seatedAt - 60_000L)) {
                return@filter false
            }

            // Keep unpaid SERVED / DELIVERED orders attached even if table doc lagged as AVAILABLE;
            // only hide if the order is already paid or dining_completed/completed.
            val tableAvailable = table.status == TableStatus.AVAILABLE
            if (tableAvailable && !table.hasActiveOrder && order.isServed &&
                (order.isPaid || order.normalizedStatus in setOf("DINING_COMPLETED", "COMPLETED"))
            ) {
                return@filter false
            }
            true
        }.sortedBy { it.createdAtMillis }
    }

    companion object {
        fun fromOrders(orders: List<WaiterLiveOrder>): LiveOrdersSnapshot {
            val today = LocalDate.now(ZoneId.systemDefault())
            val oneDayAgo = System.currentTimeMillis() - 24 * 60 * 60 * 1000L

            val active = orders.filter { it.isActiveForTable && it.createdAtMillis >= oneDayAgo }
                .sortedWith(
                    compareByDescending<WaiterLiveOrder> { it.isReadyForPickup }
                        .thenByDescending { it.createdAtMillis }
                )

            val completed = orders.filter { it.isCompletedHistory || !it.isActiveForTable }
                .sortedByDescending { it.createdAtMillis }

            val deliveredToday = orders.count { order ->
                order.isServed && run {
                    val ts = order.servedAtMillis ?: order.createdAtMillis
                    Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault()).toLocalDate() == today
                }
            }

            val pendingBillOrders = active.filter { order ->
                !order.isPaid && (order.isServed || order.normalizedStatus == "BILL_REQUESTED")
            }

            val settledTodayOrders = orders.filter { order ->
                order.isPaid && run {
                    val ts = order.paidAtMillis ?: order.servedAtMillis ?: order.createdAtMillis
                    Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault()).toLocalDate() == today
                }
            }

            return LiveOrdersSnapshot(
                allOrders = orders,
                activeOrders = active,
                completedOrders = completed,
                readyOrdersCount = active.count { it.isReadyForPickup },
                preparingOrdersCount = active.count { !it.isReadyForPickup && !it.isServed },
                deliveredTodayCount = deliveredToday,
                pendingBillsCount = pendingBillOrders.size,
                pendingBillsTotalRupees = pendingBillOrders.sumOf { it.totalAmount },
                settledTodayCount = settledTodayOrders.size,
                settledTodayTotalRupees = settledTodayOrders.sumOf { it.totalAmount }
            )
        }
    }
}
