package com.spiraldine.kitchen.data.model

import com.spiraldine.kitchen.data.local.KitchenOrderItemEntity
import kotlin.math.max
import kotlin.math.roundToInt

enum class KitchenSection(val label: String) {
    COOKING_TICKETS("Cooking Tickets"),
    STATIONS("Stations"),
    ORDER_QUEUE("Order Queue"),
    TIMELINE("Kitchen Timeline"),
    PERFORMANCE("Performance"),
    INVENTORY("Inventory"),
    SETTINGS("Kitchen Settings")
}

enum class DashboardViewTab(val label: String) {
    TABLE_VIEW("Table View"),
    STATION_VIEW("Station View"),
    COURSE_VIEW("Course View"),
    ORDER_QUEUE("Order Queue"),
    COMPLETED("Completed"),
    PREPARED_INVENTORY("Prepared Inventory")
}

enum class OrderQuickFilter(val label: String) {
    ALL("All Orders"),
    PREPARING("Preparing"),
    READY("Ready"),
    ON_HOLD("On Hold"),
    DELAYED("Delayed")
}

data class KitchenTimelineEvent(
    val id: String,
    val orderId: String,
    val type: String,
    val title: String,
    val description: String,
    val performedBy: String,
    val timestampMillis: Long
)

data class OrderOperationalMeta(
    val orderId: String,
    val orderNumber: String,
    val rawStatus: String,
    val tableNumber: String,
    val orderType: String,
    val totalAmount: Double,
    val createdAtMillis: Long,
    val cookingStartedAtMillis: Long? = null,
    val readyAtMillis: Long? = null,
    val estimatedPrepTimeMins: Int = 15,
    val assignedChefId: String? = null,
    val assignedChefName: String? = null,
    val priority: String = "normal",
    val pauseReason: String? = null,
    val pausedAtMillis: Long? = null,
    val recallReason: String? = null,
    val kitchenNotes: String? = null,
    val timeline: List<KitchenTimelineEvent> = emptyList()
)

data class KitchenEmployee(
    val id: String,
    val name: String,
    val role: String,
    val shift: String = "Morning Shift",
    val status: String = "active",
    val branchId: String? = null
)

data class ChefPerformanceMetric(
    val chefId: String,
    val chefName: String,
    val role: String,
    val shift: String,
    val completedCount: Int,
    val delayedCount: Int,
    val efficiencyPercent: Int,
    val avgCookTimeMinutes: Double,
    val fastestOrderMinutes: Double,
    val slowestOrderMinutes: Double,
    val activeLoadCount: Int,
    val avgRating: Double?
)

data class StockIngredient(
    val id: String,
    val name: String,
    val category: String,
    val unit: String,
    val currentStock: Double,
    val minimumStock: Double,
    val reorderLevel: Double,
    val storageLocation: String,
    val purchaseCost: Double = 0.0,
    val status: String = "healthy",
    val branchId: String? = null,
    val lastReceivedMillis: Long? = null,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

data class StockMovement(
    val id: String,
    val ingredientId: String,
    val ingredientName: String,
    val quantity: Double,
    val previousStock: Double,
    val newStock: Double,
    val unit: String,
    val type: String, // purchase | usage | waste | adjustment
    val reason: String,
    val submittedByName: String,
    val timestampMillis: Long
)

data class MenuBatchItem(
    val id: String,
    val name: String,
    val category: String,
    val price: Double,
    val isVeg: Boolean,
    val station: String,
    val preparationMethod: String,
    val isBatchProduction: Boolean,
    val availableServings: Int,
    val defaultBatchSize: Int,
    val lowStockThreshold: Int,
    val isAvailable: Boolean,
    val lastPreparedBy: String? = null,
    val lastPreparedAtMillis: Long? = null
)

data class PreparedBatchHistoryItem(
    val id: String,
    val itemId: String,
    val itemName: String,
    val portionsAdded: Int,
    val portionsDiscarded: Int,
    val type: String, // refill | reduce | waste
    val reason: String? = null,
    val preparedBy: String,
    val timestampMillis: Long
)

data class StockSeedTemplate(
    val name: String,
    val category: String,
    val unit: String,
    val currentStock: Double,
    val minimumStock: Double,
    val reorderLevel: Double,
    val storageLocation: String,
    val purchaseCost: Double
)

object InventoryStatusCalculator {
    fun calculateStatus(currentStock: Double, minimumStock: Double): String {
        val safeMin = max(0.0, minimumStock)
        return when {
            currentStock <= 0.0 -> "out_of_stock"
            currentStock <= safeMin * 0.5 -> "critical"
            currentStock <= safeMin -> "low"
            else -> "healthy"
        }
    }

    val defaultPantryEssentials: List<StockSeedTemplate> = listOf(
        StockSeedTemplate("Basmati Rice", "Grains & Flour", "kg", 25.0, 5.0, 12.0, "Dry Storage", 95.0),
        StockSeedTemplate("Chicken Boneless", "Meat & Poultry", "kg", 14.0, 4.0, 8.0, "Cold Room", 280.0),
        StockSeedTemplate("Fresh Paneer", "Dairy", "kg", 8.0, 3.0, 6.0, "Fridge", 360.0),
        StockSeedTemplate("Red Onions", "Vegetables", "kg", 18.0, 5.0, 10.0, "Dry Storage", 45.0),
        StockSeedTemplate("Tomatoes", "Vegetables", "kg", 12.0, 4.0, 8.0, "Fridge", 40.0),
        StockSeedTemplate("Sunflower Cooking Oil", "Oils & Fats", "L", 20.0, 5.0, 10.0, "Dry Storage", 140.0),
        StockSeedTemplate("Pure Cow Ghee", "Oils & Fats", "L", 6.0, 2.0, 4.0, "Dry Storage", 620.0),
        StockSeedTemplate("Ginger Garlic Paste", "Spices", "kg", 4.5, 1.5, 3.0, "Fridge", 180.0),
        StockSeedTemplate("Garam Masala Blend", "Spices", "kg", 3.0, 1.0, 2.0, "Spice Rack", 480.0),
        StockSeedTemplate("Fresh Cooking Cream", "Dairy", "L", 5.0, 2.0, 4.0, "Fridge", 220.0),
        StockSeedTemplate("Green Chillies", "Vegetables", "kg", 2.5, 1.0, 2.0, "Fridge", 85.0),
        StockSeedTemplate("Coriander Leaves", "Vegetables", "bunch", 12.0, 4.0, 8.0, "Fridge", 15.0)
    )
}

object KitchenCourseRouter {
    val webStations: List<String> = listOf(
        "Starters",
        "Tandoor",
        "Chinese",
        "Main Course",
        "Beverages",
        "Desserts"
    )

    val courses: List<String> = listOf(
        "Starters",
        "Main Course",
        "Desserts",
        "Beverages"
    )

    fun resolveWebStationName(stationOrCategory: String?, itemName: String? = null): String {
        val raw = (stationOrCategory ?: "").trim().uppercase()
        val combined = "$raw ${(itemName ?: "").trim().uppercase()}"
        return when {
            raw == "TANDOOR" || combined.contains("TANDOOR") || combined.contains("NAAN") ||
                combined.contains("ROTI") || combined.contains("KULCHA") || combined.contains("KABAB") ||
                combined.contains("KEBAB") -> "Tandoor"
            raw == "CHINESE" || combined.contains("CHINESE") || combined.contains("NOODLE") ||
                combined.contains("MANCHURIAN") || combined.contains("FRIED RICE") ||
                combined.contains("CHILLI") || combined.contains("MOMOS") -> "Chinese"
            raw == "BEVERAGES" || raw == "BEVERAGE" || raw == "BAR" || raw == "DRINKS" ||
                combined.contains("LASSI") || combined.contains("JUICE") || combined.contains("TEA") ||
                combined.contains("CHAI") || combined.contains("COFFEE") || combined.contains("SHAKE") ||
                combined.contains("SODA") || combined.contains("WATER") || combined.contains("MOJITO") -> "Beverages"
            raw == "DESSERTS" || raw == "DESSERT" || combined.contains("DESSERT") ||
                combined.contains("GULAB") || combined.contains("JAMUN") || combined.contains("ICE CREAM") ||
                combined.contains("CAKE") || combined.contains("BROWNIE") || combined.contains("HALWA") ||
                combined.contains("KHEER") -> "Desserts"
            raw == "STARTERS" || raw == "STARTER" || raw == "APPETIZERS" ||
                combined.contains("STARTER") || combined.contains("SOUP") || combined.contains("TIKKA") ||
                combined.contains("65") || combined.contains("PAKORA") || combined.contains("FRIES") -> "Starters"
            else -> "Main Course"
        }
    }

    fun resolveCourse(item: KitchenOrderItemEntity, categoryHint: String? = null): String {
        val station = resolveWebStationName(categoryHint ?: item.station, item.name)
        val combined = "${categoryHint.orEmpty()} ${item.station} ${item.name}".uppercase()
        return when {
            station == "Desserts" -> "Desserts"
            station == "Beverages" -> "Beverages"
            station == "Starters" ||
                combined.contains("KEBAB") || combined.contains("KABAB") ||
                combined.contains("TIKKA") || combined.contains("SOUP") ||
                combined.contains("ROLL") || combined.contains("CRISPY") ||
                combined.contains("SALAD") || combined.contains("CHAAT") ||
                combined.contains("MANCHURIAN") || combined.contains("65") -> "Starters"
            else -> "Main Course"
        }
    }
}

object KitchenMetricsCalculator {
    private val terminalStatuses = setOf(
        "PICKED_UP", "SERVED", "DELIVERED", "COMPLETED", "ARCHIVED", "CANCELLED"
    )

    fun isTerminalStatus(status: String): Boolean = status.uppercase() in terminalStatuses

    fun isCompletedStatus(status: String): Boolean =
        status.uppercase() in setOf("COMPLETED", "ARCHIVED", "DELIVERED", "SERVED", "PICKED_UP")

    fun isDelayedOrder(
        status: String,
        createdAtMillis: Long,
        estimatedPrepTimeMins: Int,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val clean = status.uppercase()
        if (clean == "READY" || isTerminalStatus(clean) || clean == "PAUSED") return false
        val safeEst = max(1, estimatedPrepTimeMins)
        val elapsedMins = (nowMillis - createdAtMillis) / 60_000L
        return elapsedMins >= safeEst
    }

    fun buildTimelineFeed(
        metas: List<OrderOperationalMeta>,
        batchHistory: List<PreparedBatchHistoryItem>
    ): List<KitchenTimelineEvent> {
        val orderEvents = metas.flatMap { meta ->
            if (meta.timeline.isNotEmpty()) {
                meta.timeline
            } else {
                listOf(
                    KitchenTimelineEvent(
                        id = "created-${meta.orderId}",
                        orderId = meta.orderNumber.ifBlank { meta.orderId },
                        type = "ORDER_CREATED",
                        title = "Order Placed",
                        description = "Ticket received for ${meta.tableNumber.ifBlank { meta.orderType }}",
                        performedBy = "SYSTEM",
                        timestampMillis = meta.createdAtMillis
                    )
                )
            }
        }

        val batchEvents = batchHistory.map { entry ->
            val verb = when (entry.type.lowercase()) {
                "refill" -> "Batch Refilled"
                "reduce" -> "Batch Adjusted"
                "waste" -> "Batch Waste Logged"
                else -> "Batch Updated"
            }
            val qtyStr = if (entry.portionsAdded > 0) "+${entry.portionsAdded}" else "-${entry.portionsDiscarded}"
            KitchenTimelineEvent(
                id = "batch-${entry.id}",
                orderId = "BATCH",
                type = "BATCH_${entry.type.uppercase()}",
                title = "$verb: ${entry.itemName}",
                description = "$qtyStr portions${if (!entry.reason.isNullOrBlank()) " (${entry.reason})" else ""}",
                performedBy = entry.preparedBy,
                timestampMillis = entry.timestampMillis
            )
        }

        return (orderEvents + batchEvents).sortedByDescending { it.timestampMillis }
    }

    fun computeChefPerformance(
        employees: List<KitchenEmployee>,
        metas: List<OrderOperationalMeta>,
        ratingsByOrderId: Map<String, Double>
    ): List<ChefPerformanceMetric> {
        val chefEntries = LinkedHashMap<String, KitchenEmployee>()
        employees.forEach { emp ->
            chefEntries[emp.id] = emp
        }
        // Also synthesize cards for any chef referenced on historical orders if not listed in employees
        metas.forEach { meta ->
            val chefName = meta.assignedChefName?.trim().orEmpty()
            val chefId = meta.assignedChefId?.trim().orEmpty().ifBlank { chefName }
            if (chefId.isNotBlank() && chefName.isNotBlank() && !chefEntries.containsKey(chefId)) {
                chefEntries[chefId] = KitchenEmployee(
                    id = chefId,
                    name = chefName,
                    role = "Chef",
                    shift = "Active Shift",
                    status = "active"
                )
            }
        }

        return chefEntries.values.map { chef ->
            val handledOrders = metas.filter { meta ->
                (meta.assignedChefId != null && meta.assignedChefId == chef.id) ||
                    (meta.assignedChefName != null && meta.assignedChefName.equals(chef.name, ignoreCase = true))
            }

            val completedOrders = handledOrders.filter {
                val st = it.rawStatus.uppercase()
                st == "READY" || isCompletedStatus(st)
            }
            val activeLoad = handledOrders.count {
                val st = it.rawStatus.uppercase()
                st != "READY" && !isTerminalStatus(st)
            }

            val cookTimes = completedOrders.mapNotNull { meta ->
                val start = meta.cookingStartedAtMillis ?: meta.createdAtMillis
                val end = meta.readyAtMillis
                if (end != null && end >= start) {
                    (end - start) / 60_000.0
                } else {
                    null
                }
            }

            val delayedCount = completedOrders.count { meta ->
                val start = meta.cookingStartedAtMillis ?: meta.createdAtMillis
                val end = meta.readyAtMillis ?: return@count false
                val mins = (end - start) / 60_000.0
                mins > meta.estimatedPrepTimeMins
            }

            val completedCount = completedOrders.size
            val efficiency = if (completedCount == 0) {
                100
            } else {
                (((completedCount - delayedCount).toDouble() / completedCount) * 100.0)
                    .roundToInt()
                    .coerceIn(0, 100)
            }

            val avgCook = if (cookTimes.isEmpty()) 0.0 else cookTimes.average()
            val fastest = if (cookTimes.isEmpty()) 0.0 else cookTimes.minOrNull() ?: 0.0
            val slowest = if (cookTimes.isEmpty()) 0.0 else cookTimes.maxOrNull() ?: 0.0

            val ratings = completedOrders.mapNotNull { ratingsByOrderId[it.orderId] }
            val avgRating = if (ratings.isEmpty()) null else ratings.average()

            ChefPerformanceMetric(
                chefId = chef.id,
                chefName = chef.name,
                role = chef.role,
                shift = chef.shift,
                completedCount = completedCount,
                delayedCount = delayedCount,
                efficiencyPercent = efficiency,
                avgCookTimeMinutes = avgCook,
                fastestOrderMinutes = fastest,
                slowestOrderMinutes = slowest,
                activeLoadCount = activeLoad,
                avgRating = avgRating
            )
        }.sortedByDescending { it.completedCount }
    }
}
