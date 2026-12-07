package com.spiraldine.kitchen

import com.spiraldine.kitchen.data.local.KitchenOrderItemEntity
import com.spiraldine.kitchen.data.model.InventoryStatusCalculator
import com.spiraldine.kitchen.data.model.KitchenCourseRouter
import com.spiraldine.kitchen.data.model.KitchenEmployee
import com.spiraldine.kitchen.data.model.KitchenMetricsCalculator
import com.spiraldine.kitchen.data.model.KitchenTimelineEvent
import com.spiraldine.kitchen.data.model.OrderOperationalMeta
import com.spiraldine.kitchen.data.model.PreparedBatchHistoryItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KitchenParityUnitTest {

    @Test
    fun `inventory status calculator handles out_of_stock critical low and healthy`() {
        assertEquals("out_of_stock", InventoryStatusCalculator.calculateStatus(0.0, 5.0))
        assertEquals("out_of_stock", InventoryStatusCalculator.calculateStatus(-1.0, 5.0))
        assertEquals("critical", InventoryStatusCalculator.calculateStatus(2.0, 5.0))
        assertEquals("critical", InventoryStatusCalculator.calculateStatus(2.5, 5.0))
        assertEquals("low", InventoryStatusCalculator.calculateStatus(3.0, 5.0))
        assertEquals("low", InventoryStatusCalculator.calculateStatus(5.0, 5.0))
        assertEquals("healthy", InventoryStatusCalculator.calculateStatus(20.0, 5.0))
        assertEquals(12, InventoryStatusCalculator.defaultPantryEssentials.size)
    }

    @Test
    fun `course and station router maps dishes to six canonical web stations`() {
        assertEquals("Tandoor", KitchenCourseRouter.resolveWebStationName("MAIN_KITCHEN", "Garlic Naan"))
        assertEquals("Chinese", KitchenCourseRouter.resolveWebStationName("CHINESE", "Veg Hakka Noodles"))
        assertEquals("Starters", KitchenCourseRouter.resolveWebStationName("STARTERS", "Chicken 65"))
        assertEquals("Beverages", KitchenCourseRouter.resolveWebStationName("ALL", "Mango Lassi"))
        assertEquals("Desserts", KitchenCourseRouter.resolveWebStationName("ALL", "Gulab Jamun"))
        assertEquals("Main Course", KitchenCourseRouter.resolveWebStationName("MAIN_KITCHEN", "Mutton Biryani"))

        val starterItem = KitchenOrderItemEntity().apply {
            name = "Paneer Tikka"
            station = "STARTERS"
        }
        val mainItem = KitchenOrderItemEntity().apply {
            name = "Butter Naan"
            station = "TANDOOR"
        }
        assertEquals("Starters", KitchenCourseRouter.resolveCourse(starterItem))
        assertEquals("Main Course", KitchenCourseRouter.resolveCourse(mainItem))
    }

    @Test
    fun `delayed check respects SLA and ignores READY PAUSED and terminal statuses`() {
        val now = 1_700_000_000_000L
        val sixteenMinsAgo = now - 16 * 60_000L
        val fiveMinsAgo = now - 5 * 60_000L

        assertTrue(KitchenMetricsCalculator.isDelayedOrder("PREPARING", sixteenMinsAgo, 15, now))
        assertFalse(KitchenMetricsCalculator.isDelayedOrder("PREPARING", fiveMinsAgo, 15, now))
        assertFalse(KitchenMetricsCalculator.isDelayedOrder("READY", sixteenMinsAgo, 15, now))
        assertFalse(KitchenMetricsCalculator.isDelayedOrder("PAUSED", sixteenMinsAgo, 15, now))
        assertFalse(KitchenMetricsCalculator.isDelayedOrder("COMPLETED", sixteenMinsAgo, 15, now))
    }

    @Test
    fun `timeline feed merges order events and batch history sorted newest first`() {
        val metas = listOf(
            OrderOperationalMeta(
                orderId = "ord-1",
                orderNumber = "ORD-101",
                rawStatus = "READY",
                tableNumber = "Table 2",
                orderType = "Dine-in",
                totalAmount = 500.0,
                createdAtMillis = 1000L,
                timeline = listOf(
                    KitchenTimelineEvent("e1", "ORD-101", "PREPARING", "Preparation Started", "Cooking", "Sai", 2000L),
                    KitchenTimelineEvent("e2", "ORD-101", "READY", "Marked Ready", "Done", "Sai", 5000L)
                )
            )
        )
        val batches = listOf(
            PreparedBatchHistoryItem("b1", "i1", "Veg Biryani", 25, 0, "refill", "Morning prep", "Sai", 3500L)
        )

        val feed = KitchenMetricsCalculator.buildTimelineFeed(metas, batches)
        assertEquals(3, feed.size)
        assertEquals(5000L, feed[0].timestampMillis)
        assertEquals(3500L, feed[1].timestampMillis)
        assertEquals(2000L, feed[2].timestampMillis)
    }

    @Test
    fun `chef performance computes efficiency cook times active load and ratings`() {
        val emp = KitchenEmployee(id = "chef-1", name = "Sai Krishna", role = "HEAD CHEF", shift = "Morning Shift")
        val metas = listOf(
            // On-time completed order (10m vs 15m SLA)
            OrderOperationalMeta(
                orderId = "o1",
                orderNumber = "O1",
                rawStatus = "COMPLETED",
                tableNumber = "T1",
                orderType = "Dine-in",
                totalAmount = 200.0,
                createdAtMillis = 0L,
                cookingStartedAtMillis = 60_000L,
                readyAtMillis = 660_000L,
                estimatedPrepTimeMins = 15,
                assignedChefId = "chef-1",
                assignedChefName = "Sai Krishna"
            ),
            // Delayed completed order (20m vs 15m SLA)
            OrderOperationalMeta(
                orderId = "o2",
                orderNumber = "O2",
                rawStatus = "READY",
                tableNumber = "T2",
                orderType = "Dine-in",
                totalAmount = 300.0,
                createdAtMillis = 0L,
                cookingStartedAtMillis = 0L,
                readyAtMillis = 1_200_000L,
                estimatedPrepTimeMins = 15,
                assignedChefId = "chef-1",
                assignedChefName = "Sai Krishna"
            ),
            // Active order currently cooking
            OrderOperationalMeta(
                orderId = "o3",
                orderNumber = "O3",
                rawStatus = "PREPARING",
                tableNumber = "T3",
                orderType = "Dine-in",
                totalAmount = 150.0,
                createdAtMillis = 0L,
                assignedChefId = "chef-1",
                assignedChefName = "Sai Krishna"
            )
        )

        val metrics = KitchenMetricsCalculator.computeChefPerformance(
            employees = listOf(emp),
            metas = metas,
            ratingsByOrderId = mapOf("o1" to 5.0, "o2" to 4.0)
        )

        assertEquals(1, metrics.size)
        val m = metrics.first()
        assertEquals(2, m.completedCount)
        assertEquals(1, m.delayedCount)
        assertEquals(50, m.efficiencyPercent)
        assertEquals(1, m.activeLoadCount)
        assertEquals(15.0, m.avgCookTimeMinutes, 0.01)
        assertEquals(10.0, m.fastestOrderMinutes, 0.01)
        assertEquals(20.0, m.slowestOrderMinutes, 0.01)
        assertEquals(4.5, m.avgRating!!, 0.01)

        val noRatings = KitchenMetricsCalculator.computeChefPerformance(listOf(emp), metas.take(1), emptyMap())
        assertNull(noRatings.first().avgRating)
    }
}
