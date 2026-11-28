package com.spiraldine.waiter.service

import com.spiraldine.waiter.data.local.entity.WaiterAlertEntity
import com.spiraldine.waiter.data.model.AlertCategory
import com.spiraldine.waiter.data.model.AlertStatus
import com.spiraldine.waiter.data.model.AlertType
import com.spiraldine.waiter.data.model.PickupItem
import com.spiraldine.waiter.data.model.UrgencyTier
import com.spiraldine.waiter.data.model.WaiterServiceAlert
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServiceAlertsUnitTest {

    @Test
    fun testAlertTypeFromStringMapping() {
        assertEquals(AlertType.KITCHEN_PICKUP, AlertType.fromString("Kitchen Pickup"))
        assertEquals(AlertType.KITCHEN_PICKUP, AlertType.fromString("Dish Ready"))
        assertEquals(AlertType.WATER, AlertType.fromString("Water Bottle"))
        assertEquals(AlertType.BILL_REQUEST, AlertType.fromString("Bill Request"))
        assertEquals(AlertType.BILL_REQUEST, AlertType.fromString("Check Please"))
        assertEquals(AlertType.HELP, AlertType.fromString("Need Assistance"))
        assertEquals(AlertType.CALL_WAITER, AlertType.fromString("Call Waiter"))
        assertEquals(AlertType.CUSTOM, AlertType.fromString("Extra Napkins"))
    }

    @Test
    fun testAlertStatusFromStringMapping() {
        assertEquals(AlertStatus.PENDING, AlertStatus.fromString("Pending"))
        assertEquals(AlertStatus.PENDING, AlertStatus.fromString("New"))
        assertEquals(AlertStatus.IN_PROGRESS, AlertStatus.fromString("Accepted"))
        assertEquals(AlertStatus.IN_PROGRESS, AlertStatus.fromString("Claimed"))
        assertEquals(AlertStatus.IN_PROGRESS, AlertStatus.fromString("in_progress"))
        assertEquals(AlertStatus.RESOLVED, AlertStatus.fromString("Completed"))
        assertEquals(AlertStatus.RESOLVED, AlertStatus.fromString("Served"))
        assertEquals(AlertStatus.CANCELLED, AlertStatus.fromString("Cancelled"))
    }

    @Test
    fun testUrgencyTierCalculationsAndThresholds() {
        val now = 1000000L

        // Alert A: Created 30 seconds ago (elapsed = 30s) -> NORMAL (Green)
        val normalAlert = WaiterServiceAlert(
            alertId = "alert_1",
            tenantId = "tenant_1",
            branchId = "branch_1",
            category = AlertCategory.ASSISTANCE,
            alertType = AlertType.WATER,
            status = AlertStatus.PENDING,
            tableId = "tbl_1",
            tableNumber = "1",
            description = "Water",
            createdAt = now - 30_000L
        )
        assertEquals(30L, normalAlert.getElapsedSeconds(now))
        assertEquals(UrgencyTier.NORMAL, normalAlert.getUrgencyTier(now))
        assertEquals("30s", normalAlert.getFormattedElapsed(now))

        // Alert B: Created 75 seconds ago (elapsed = 75s) -> WARNING (Amber)
        val warningAlert = WaiterServiceAlert(
            alertId = "alert_2",
            tenantId = "tenant_1",
            branchId = "branch_1",
            category = AlertCategory.ASSISTANCE,
            alertType = AlertType.CALL_WAITER,
            status = AlertStatus.PENDING,
            tableId = "tbl_2",
            tableNumber = "2",
            description = "Call Waiter",
            createdAt = now - 75_000L
        )
        assertEquals(75L, warningAlert.getElapsedSeconds(now))
        assertEquals(UrgencyTier.WARNING, warningAlert.getUrgencyTier(now))
        assertEquals("1m 15s", warningAlert.getFormattedElapsed(now))

        // Alert C: Created 150 seconds ago (elapsed = 150s) -> URGENT (Flashing Red)
        val urgentAlert = WaiterServiceAlert(
            alertId = "alert_3",
            tenantId = "tenant_1",
            branchId = "branch_1",
            category = AlertCategory.PICKUP,
            alertType = AlertType.KITCHEN_PICKUP,
            status = AlertStatus.PENDING,
            tableId = "tbl_3",
            tableNumber = "3",
            description = "Kitchen Pickup",
            createdAt = now - 600_000L,
            readyAt = now - 150_000L // 150 seconds ready
        )
        assertEquals(150L, urgentAlert.getElapsedSeconds(now))
        assertEquals(UrgencyTier.URGENT, urgentAlert.getUrgencyTier(now))
        assertEquals("2m 30s", urgentAlert.getFormattedElapsed(now))
    }

    @Test
    fun testRoomEntityRoundtripAndSerialization() {
        val pickupItems = listOf(
            PickupItem(name = "Paneer Tikka", quantity = 2, station = "TANDOOR", notes = "Spicy"),
            PickupItem(name = "Dal Makhani", quantity = 1, station = "CURRY")
        )

        val domain = WaiterServiceAlert(
            alertId = "alert_101",
            tenantId = "tenant_alpha",
            branchId = "branch_main",
            category = AlertCategory.PICKUP,
            alertType = AlertType.KITCHEN_PICKUP,
            status = AlertStatus.PENDING,
            tableId = "table_5",
            tableNumber = "5",
            orderId = "order_999",
            description = "Kitchen Order Ready",
            priority = "high",
            createdAt = 1700000000000L,
            readyAt = 1700000050000L,
            items = pickupItems
        )

        val entity = WaiterAlertEntity.fromDomain(domain)
        assertEquals("alert_101", entity.alertId)
        assertEquals("tenant_alpha", entity.tenantId)
        assertEquals("branch_main", entity.branchId)
        assertEquals("PICKUP", entity.category)
        assertTrue(entity.itemsJson.contains("Paneer Tikka"))
        assertTrue(entity.itemsJson.contains("TANDOOR"))

        val restoredDomain = entity.toDomain()
        assertEquals(domain.alertId, restoredDomain.alertId)
        assertEquals(domain.category, restoredDomain.category)
        assertEquals(domain.alertType, restoredDomain.alertType)
        assertEquals(domain.items.size, restoredDomain.items.size)
        assertEquals("Paneer Tikka", restoredDomain.items[0].name)
        assertEquals(2, restoredDomain.items[0].quantity)
        assertEquals("TANDOOR", restoredDomain.items[0].station)
        assertEquals("Spicy", restoredDomain.items[0].notes)
    }

    @Test
    fun testClaimAndResolveStateTransitions() {
        val alert = WaiterServiceAlert(
            alertId = "req_1",
            tenantId = "tenant_1",
            branchId = "branch_1",
            category = AlertCategory.ASSISTANCE,
            alertType = AlertType.BILL_REQUEST,
            status = AlertStatus.PENDING,
            tableId = "tbl_1",
            tableNumber = "1",
            description = "Bill requested",
            createdAt = 1000L
        )

        assertFalse(alert.isClaimed)

        // Claimed state
        val claimedAlert = alert.copy(
            status = AlertStatus.IN_PROGRESS,
            claimedBy = "John Server",
            claimedById = "waiter_1",
            claimedAt = 2000L
        )
        assertTrue(claimedAlert.isClaimed)
        assertEquals("John Server", claimedAlert.claimedBy)
        assertEquals("waiter_1", claimedAlert.claimedById)

        // Resolved state
        val resolvedAlert = claimedAlert.copy(
            status = AlertStatus.RESOLVED
        )
        assertEquals(AlertStatus.RESOLVED, resolvedAlert.status)
    }

    @Test
    fun testSortingOrderAndPriority() {
        val now = 1000000L

        val alertRecentPending = WaiterServiceAlert(
            alertId = "1",
            tenantId = "t",
            branchId = "b",
            category = AlertCategory.ASSISTANCE,
            alertType = AlertType.WATER,
            status = AlertStatus.PENDING,
            tableId = "t1",
            tableNumber = "1",
            description = "Water",
            createdAt = now - 20_000L // 20s old
        )

        val alertOldPending = WaiterServiceAlert(
            alertId = "2",
            tenantId = "t",
            branchId = "b",
            category = AlertCategory.ASSISTANCE,
            alertType = AlertType.CALL_WAITER,
            status = AlertStatus.PENDING,
            tableId = "t2",
            tableNumber = "2",
            description = "Call",
            createdAt = now - 150_000L // 150s old
        )

        val alertClaimed = WaiterServiceAlert(
            alertId = "3",
            tenantId = "t",
            branchId = "b",
            category = AlertCategory.ASSISTANCE,
            alertType = AlertType.BILL_REQUEST,
            status = AlertStatus.IN_PROGRESS,
            tableId = "t3",
            tableNumber = "3",
            description = "Bill",
            createdAt = now - 200_000L, // 200s old but already claimed
            claimedBy = "Waiter 1",
            claimedById = "w1"
        )

        // Sorting rule: Unclaimed/Pending before Claimed, and older pending before newer pending
        val list = listOf(alertRecentPending, alertClaimed, alertOldPending)
        val sorted = list.sortedWith(
            compareBy<WaiterServiceAlert> { it.status == AlertStatus.IN_PROGRESS }
                .thenByDescending { it.getElapsedSeconds(now) }
        )

        assertEquals("2", sorted[0].alertId) // Oldest pending first
        assertEquals("1", sorted[1].alertId) // Newer pending second
        assertEquals("3", sorted[2].alertId) // In-progress/claimed last
    }
}
