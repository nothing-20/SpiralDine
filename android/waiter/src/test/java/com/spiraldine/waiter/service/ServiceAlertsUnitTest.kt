package com.spiraldine.waiter.service

import com.spiraldine.waiter.data.datasource.WaiterServiceRemoteDataSource
import com.spiraldine.waiter.data.local.entity.WaiterAlertEntity
import com.spiraldine.waiter.data.model.LiveOrdersSnapshot
import com.spiraldine.waiter.data.model.TableStatus
import com.spiraldine.waiter.data.model.WaiterLiveOrder
import com.spiraldine.waiter.data.model.WaiterTable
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

    @Test
    fun testParseFirestoreOrderPickupReadyAndTerminalStates() {
        val readyOrder = mapOf(
            "orderId" to "ORD-1234",
            "status" to "READY",
            "tableId" to "tbl_1",
            "tableNumber" to "Table 1",
            "branchId" to "",
            "createdAt" to "2026-12-02T06:20:00.000Z",
            "readyAt" to "2026-12-02T06:24:00.000Z",
            "items" to listOf(
                mapOf("name" to "Chicken Biryani", "count" to 1, "station" to "MAIN_KITCHEN"),
                mapOf("name" to "Chicken Clear Soup", "count" to 2, "station" to "STARTERS")
            )
        )

        val alert = WaiterServiceRemoteDataSource.parseFirestoreOrderPickup(
            data = readyOrder,
            docId = "ORD-1234",
            tenantId = "spiral-restaurant-ilpc",
            branchId = "main"
        )
        assertNotNull(alert)
        assertEquals(AlertCategory.PICKUP, alert!!.category)
        assertEquals(AlertType.KITCHEN_PICKUP, alert.alertType)
        assertEquals("1", alert.tableNumber)
        assertEquals("main", alert.branchId) // Empty doc branch falls back to active branch
        assertEquals(2, alert.items.size)
        assertEquals("Chicken Biryani", alert.items[0].name)
        assertEquals(1, alert.items[0].quantity)
        assertEquals(2, alert.items[1].quantity)

        // Served order should not produce a pickup alert
        val servedOrder = readyOrder + ("status" to "SERVED")
        val servedAlert = WaiterServiceRemoteDataSource.parseFirestoreOrderPickup(
            data = servedOrder,
            docId = "ORD-1234",
            tenantId = "spiral-restaurant-ilpc",
            branchId = "main"
        )
        assertEquals(null, servedAlert)

        // Partially ready order (item-level READY while order status is PREPARING)
        val partialOrder = mapOf(
            "orderId" to "ORD-5678",
            "status" to "PREPARING",
            "tableId" to "tbl_2",
            "tableNumber" to "2",
            "branchId" to "main",
            "items" to listOf(
                mapOf("name" to "Crispy Corn", "count" to 1, "status" to "READY"),
                mapOf("name" to "Paneer Tikka", "count" to 1, "status" to "PREPARING")
            )
        )
        val partialAlert = WaiterServiceRemoteDataSource.parseFirestoreOrderPickup(
            data = partialOrder,
            docId = "ORD-5678",
            tenantId = "spiral-restaurant-ilpc",
            branchId = "main"
        )
        assertNotNull(partialAlert)
        assertEquals(1, partialAlert!!.items.size)
        assertEquals("Crispy Corn", partialAlert.items[0].name)
    }

    @Test
    fun testLiveOrdersSnapshotAndTableMatching() {
        val now = System.currentTimeMillis()
        val readyOrder = WaiterLiveOrder.parseFromFirestore(
            data = mapOf(
                "orderId" to "ORD-LIVE-1",
                "tableId" to "tbl_1",
                "tableNumber" to "1",
                "customerName" to "Walk-in Guest",
                "status" to "READY",
                "paymentStatus" to "pending",
                "total" to 5.37,
                "createdAt" to now,
                "items" to listOf(
                    mapOf("name" to "Chicken Biryani", "count" to 1, "pricePerUnit" to 3.0),
                    mapOf("name" to "Chicken Clear Soup", "count" to 1, "pricePerUnit" to 2.37)
                )
            ),
            docId = "ORD-LIVE-1",
            tenantId = "spiral-restaurant-ilpc",
            branchId = "main"
        )
        assertNotNull(readyOrder)
        assertTrue(readyOrder!!.isReadyForPickup)
        assertEquals(2, readyOrder.totalItemCount)

        val snap = LiveOrdersSnapshot.fromOrders(listOf(readyOrder))
        assertEquals(1, snap.readyOrdersCount)
        assertEquals(1, snap.activeOrders.size)

        val table1 = WaiterTable(
            id = "tbl_1",
            tableNumber = "Table 1",
            tenantId = "spiral-restaurant-ilpc",
            branchId = "main",
            seatingCapacity = 4,
            status = TableStatus.OCCUPIED
        )
        val matched = snap.ordersForTable(table1)
        assertEquals(1, matched.size)
        assertEquals("ORD-LIVE-1", matched[0].orderId)
    }
}
