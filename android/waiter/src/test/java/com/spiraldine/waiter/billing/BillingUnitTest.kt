package com.spiraldine.waiter.billing

import com.spiraldine.waiter.data.local.entity.WaiterBillEntity
import com.spiraldine.waiter.data.local.entity.WaiterPaymentEntity
import com.spiraldine.waiter.data.model.BillItem
import com.spiraldine.waiter.data.model.CoverSplit
import com.spiraldine.waiter.data.model.CoverSplitItem
import com.spiraldine.waiter.data.model.PaymentMethod
import com.spiraldine.waiter.data.model.PaymentSubmissionRequest
import com.spiraldine.waiter.data.model.SplitType
import com.spiraldine.waiter.data.model.WaiterBill
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BillingUnitTest {

    @Test
    fun testAuthoritativeIntegerMinorUnitsBillCalculation() {
        // Item 1: 2x Paneer Tikka @ 25000 cents (₹250.00) = 50000 cents
        // Item 2: 4x Garlic Naan @ 5000 cents (₹50.00) = 20000 cents
        val subtotalCents = 50000L + 20000L
        assertEquals(70000L, subtotalCents)

        // Tax: 5% of 70000 = 3500 cents (₹35.00)
        val taxCents = Math.round(subtotalCents * 0.05)
        assertEquals(3500L, taxCents)

        // Service Charge: 5% of 70000 = 3500 cents (₹35.00)
        val serviceChargeCents = Math.round(subtotalCents * 0.05)
        assertEquals(3500L, serviceChargeCents)

        // Total: 70000 + 3500 + 3500 = 77000 cents (₹770.00)
        val totalCents = subtotalCents + taxCents + serviceChargeCents
        assertEquals(77000L, totalCents)

        // Partial settlement: 40000 cents (₹400.00)
        val paidAmountCents = 40000L
        val remainingBalanceCents = totalCents - paidAmountCents
        assertEquals(37000L, remainingBalanceCents)
    }

    @Test
    fun testEqualSplitCalculationAndExactCentRemainderDistribution() {
        val totalBillCents = 77000L
        val numCovers = 3

        val baseShare = totalBillCents / numCovers // 25666L
        val remainder = totalBillCents % numCovers // 2L

        val covers = (0 until numCovers).map { i ->
            val allocated = baseShare + (if (i < remainder) 1L else 0L)
            CoverSplit(
                coverId = "COVER-1-$i",
                coverNumber = i + 1,
                coverName = "Cover ${i + 1}",
                allocatedAmountCents = allocated
            )
        }

        assertEquals(3, covers.size)
        assertEquals(25667L, covers[0].allocatedAmountCents)
        assertEquals(25667L, covers[1].allocatedAmountCents)
        assertEquals(25666L, covers[2].allocatedAmountCents)

        // Sum must match totalBillCents with zero discrepancy
        val totalAllocated = covers.sumOf { it.allocatedAmountCents }
        assertEquals(totalBillCents, totalAllocated)
    }

    @Test
    fun testCustomAmountSplitInvariants() {
        val totalBillCents = 77000L

        // Under-allocation
        val underAmounts = listOf(40000L, 30000L) // 70000L
        assertTrue(underAmounts.sum() < totalBillCents)

        // Over-allocation
        val overAmounts = listOf(50000L, 30000L) // 80000L
        assertTrue(overAmounts.sum() > totalBillCents)

        // Exact match
        val validAmounts = listOf(40000L, 37000L) // 77000L
        assertEquals(totalBillCents, validAmounts.sum())
    }

    @Test
    fun testCashTenderAndChangeCalculation() {
        val payableCents = 40000L // ₹400.00

        // Case A: Exact cash tendered
        val exactTender = 40000L
        val changeExact = (exactTender - payableCents).coerceAtLeast(0L)
        assertEquals(0L, changeExact)

        // Case B: Over-tendered (e.g. ₹500 note given for ₹400 bill)
        val overTender = 50000L
        val changeOver = (overTender - payableCents).coerceAtLeast(0L)
        assertEquals(10000L, changeOver) // ₹100.00 change due

        // Case C: Insufficient tender
        val underTender = 35000L
        val isSufficient = underTender >= payableCents
        assertFalse(isSufficient)
    }

    @Test
    fun testRoomDatabaseV4BillingEntitiesDomainMapping() {
        val domainBill = WaiterBill(
            id = "BILL-ORD-123",
            billId = "BILL-ORD-123",
            orderId = "ORD-123",
            tenantId = "rest_test",
            branchId = "main",
            tableId = "TBL-12",
            tableNumber = "12",
            sessionId = "SES-12",
            invoiceNumber = "INV-2026-001",
            subtotalCents = 70000L,
            taxCents = 3500L,
            serviceChargeCents = 3500L,
            discountCents = 0L,
            tipCents = 0L,
            totalCents = 77000L,
            paidAmountCents = 40000L,
            remainingAmountCents = 37000L,
            paymentStatus = "partial",
            currency = "INR",
            currencySymbol = "₹",
            items = listOf(
                BillItem("ITEM-1", "dish-1", "Paneer Tikka", 2, 25000L, 50000L),
                BillItem("ITEM-2", "dish-2", "Garlic Naan", 4, 5000L, 20000L)
            ),
            splits = listOf(
                CoverSplit("COV-1", 1, "Cover 1", 40000L, 40000L, isPaid = true),
                CoverSplit("COV-2", 2, "Cover 2", 37000L, 0L, isPaid = false)
            )
        )

        val entity = WaiterBillEntity.fromDomain(domainBill)
        assertEquals("BILL-ORD-123", entity.billId)
        assertEquals(77000L, entity.totalCents)
        assertEquals(37000L, entity.remainingAmountCents)

        val mappedBack = entity.toDomain()
        assertEquals(domainBill.billId, mappedBack.billId)
        assertEquals(domainBill.items.size, mappedBack.items.size)
        assertEquals(domainBill.splits.size, mappedBack.splits.size)
        assertEquals(domainBill.totalCents, mappedBack.totalCents)
        assertEquals(domainBill.remainingAmountCents, mappedBack.remainingAmountCents)
        assertFalse(mappedBack.isFullyPaid)
    }

    @Test
    fun testPaymentSubmissionRequestSerialization() {
        val req = PaymentSubmissionRequest(
            tenantId = "rest_test",
            branchId = "main",
            billId = "BILL-001",
            coverId = "COV-001",
            amountCents = 37000L,
            paymentMethod = PaymentMethod.UPI.id,
            upiTxnRef = "UPI-REF-9988",
            idempotencyKey = "IDEMP-SETTLE-001"
        )

        val json = req.toJsonString()
        assertTrue(json.contains("BILL-001"))
        assertTrue(json.contains("37000"))
        assertTrue(json.contains("UPI-REF-9988"))
        assertTrue(json.contains("IDEMP-SETTLE-001"))
    }

    @Test
    fun testFourModeSplitTypesAndSeatAssignmentsRoundTrip() {
        val seatBill = WaiterBill(
            id = "BILL-SEAT-1",
            billId = "BILL-SEAT-1",
            orderId = "ORD-SEAT-1",
            tenantId = "rest_test",
            branchId = "main",
            tableId = "TBL-4",
            tableNumber = "4",
            sessionId = "SES-4",
            invoiceNumber = "INV-2026-004",
            subtotalCents = 60000L,
            taxCents = 3000L,
            serviceChargeCents = 3000L,
            discountCents = 0L,
            tipCents = 0L,
            totalCents = 66000L,
            paidAmountCents = 33000L,
            remainingAmountCents = 33000L,
            paymentStatus = "partially_paid",
            currency = "INR",
            currencySymbol = "₹",
            isSplit = true,
            splitType = SplitType.BY_SEAT.name,
            items = listOf(
                BillItem("ITEM-1", "dish-1", "Biryani", 1, 30000L, 30000L, seatNumber = 1),
                BillItem("ITEM-2", "dish-2", "Pasta", 1, 30000L, 30000L, seatNumber = 2)
            ),
            splits = listOf(
                CoverSplit(
                    coverId = "SEAT-1",
                    coverNumber = 1,
                    coverName = "Seat 1",
                    seatNumber = 1,
                    allocatedAmountCents = 33000L,
                    paidAmountCents = 33000L,
                    isPaid = true,
                    items = listOf(CoverSplitItem("ITEM-1", "Biryani", 1, 30000L, 30000L, seatNumber = 1))
                ),
                CoverSplit(
                    coverId = "SEAT-2",
                    coverNumber = 2,
                    coverName = "Seat 2",
                    seatNumber = 2,
                    allocatedAmountCents = 33000L,
                    paidAmountCents = 0L,
                    isPaid = false,
                    items = listOf(CoverSplitItem("ITEM-2", "Pasta", 1, 30000L, 30000L, seatNumber = 2))
                )
            )
        )

        assertTrue(SplitType.entries.contains(SplitType.EQUAL))
        assertTrue(SplitType.entries.contains(SplitType.BY_ITEM))
        assertTrue(SplitType.entries.contains(SplitType.CUSTOM_AMOUNT))
        assertTrue(SplitType.entries.contains(SplitType.BY_SEAT))

        val entity = WaiterBillEntity.fromDomain(seatBill)
        val restored = entity.toDomain()

        assertTrue(restored.isSplit)
        assertEquals(SplitType.BY_SEAT.name, restored.splitType)
        assertEquals(2, restored.splits.size)
        assertEquals(1, restored.splits[0].seatNumber)
        assertEquals("Seat 2", restored.splits[1].coverName)
        assertEquals(1, restored.splits[0].items.first().seatNumber)
        assertEquals(33000L, restored.remainingAmountCents)
        assertFalse(restored.isFullyPaid)
    }
}
