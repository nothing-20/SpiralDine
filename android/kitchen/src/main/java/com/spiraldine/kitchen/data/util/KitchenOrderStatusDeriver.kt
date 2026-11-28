package com.spiraldine.kitchen.data.util

import com.spiraldine.kitchen.data.local.KitchenOrderItemEntity

/**
 * Domain engine for deriving parent order preparation statuses from individual item states.
 * Reconciles with canonical backend orderStatusGraph.ts and SpiralDine KDS business rules.
 */
object KitchenOrderStatusDeriver {

    fun deriveOrderStatus(items: List<KitchenOrderItemEntity>): String {
        if (items.isEmpty()) return "NEW"

        val activeItems = items.filter { it.status.uppercase() != "CANCELLED" }
        if (activeItems.isEmpty()) return "CANCELLED"

        val statuses = activeItems.map { it.status.uppercase() }

        return when {
            // All items have been served to diner
            statuses.all { it == "SERVED" } -> "SERVED"

            // All items are either ready for pickup or already served
            statuses.all { it == "READY" || it == "SERVED" } -> "READY"

            // Some items are ready/served while others are still cooking or not started
            statuses.any { it == "READY" || it == "SERVED" } -> "PARTIALLY_READY"

            // Any item is actively in cooking / prep
            statuses.any { it == "PREPARING" || it == "COOKING" || it == "IN_PROGRESS" } -> "PREPARING"

            // All items remain not started / unaccepted
            else -> "NEW"
        }
    }
}
