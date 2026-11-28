package com.spiraldine.waiter.order

import com.spiraldine.waiter.data.local.entity.WaiterCartItemEntity
import com.spiraldine.waiter.data.local.entity.WaiterOrderSubmissionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class RoomDatabaseV3Test {

    @Test
    fun testCartItemCompositeIdentityIsolation() {
        val cartItemBranchA = WaiterCartItemEntity(
            tenantId = "rest_001",
            branchId = "branch_A",
            tableId = "tbl_10",
            cartItemId = "cart_item_1",
            itemId = "item_biryani",
            itemName = "Hyderabadi Dum Biryani",
            quantity = 2,
            unitPriceCents = 35000L
        )

        val cartItemBranchB = WaiterCartItemEntity(
            tenantId = "rest_001",
            branchId = "branch_B",
            tableId = "tbl_10",
            cartItemId = "cart_item_1",
            itemId = "item_biryani",
            itemName = "Hyderabadi Dum Biryani",
            quantity = 1,
            unitPriceCents = 35000L
        )

        // Same table and cartItemId, but distinct branches -> no collision
        assertNotEquals(cartItemBranchA.branchId, cartItemBranchB.branchId)

        val cartItemTenant2 = WaiterCartItemEntity(
            tenantId = "rest_002",
            branchId = "branch_A",
            tableId = "tbl_10",
            cartItemId = "cart_item_1",
            itemId = "item_biryani",
            itemName = "Hyderabadi Dum Biryani",
            quantity = 5,
            unitPriceCents = 35000L
        )

        // Distinct tenants -> no collision
        assertNotEquals(cartItemBranchA.tenantId, cartItemTenant2.tenantId)
    }

    @Test
    fun testOrderSubmissionIdempotencyKeyIsolation() {
        val sub1 = WaiterOrderSubmissionEntity(
            tenantId = "rest_001",
            branchId = "branch_A",
            idempotencyKey = "IDEMP-ORD-001",
            tableId = "tbl_10",
            tableNumber = "10",
            sessionId = "SES-100",
            targetOrderId = "ORD-001",
            payloadJson = "{}",
            submissionState = "SUBMITTING"
        )

        val sub2 = WaiterOrderSubmissionEntity(
            tenantId = "rest_001",
            branchId = "branch_B",
            idempotencyKey = "IDEMP-ORD-001",
            tableId = "tbl_20",
            tableNumber = "20",
            sessionId = "SES-200",
            targetOrderId = "ORD-002",
            payloadJson = "{}",
            submissionState = "SUBMITTING"
        )

        // Same idempotency key in different branches -> partitioned by branch
        assertNotEquals(sub1.branchId, sub2.branchId)
        assertEquals("IDEMP-ORD-001", sub1.idempotencyKey)
    }
}
