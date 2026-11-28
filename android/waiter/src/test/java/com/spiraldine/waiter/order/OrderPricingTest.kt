package com.spiraldine.waiter.order

import com.spiraldine.waiter.ui.menu.formatPriceCents
import org.junit.Assert.assertEquals
import org.junit.Test

class OrderPricingTest {

    @Test
    fun testExactIntegerMinorUnitsPricing() {
        // Base item: 35000 cents (₹350.00)
        // Variant: 20000 cents (₹200.00)
        // Addons: 5000 cents (₹50.00) + 3000 cents (₹30.00) = 8000 cents
        // Quantity: 3
        val unitPriceCents = 20000L + 8000L // 28000L
        val count = 3
        val lineTotalCents = unitPriceCents * count // 84000L
        assertEquals(84000L, lineTotalCents)

        // Subtotal: 84000 cents
        val subtotalCents = 84000L

        // Tax 5% = Math.round(84000 * 0.05) = 4200 cents
        val taxCents = Math.round(subtotalCents * 0.05)
        assertEquals(4200L, taxCents)

        // Service charge 5% = Math.round(84000 * 0.05) = 4200 cents
        val serviceChargeCents = Math.round(subtotalCents * 0.05)
        assertEquals(4200L, serviceChargeCents)

        // Total = 84000 + 4200 + 4200 = 92400 cents (₹924.00)
        val totalCents = subtotalCents + taxCents + serviceChargeCents
        assertEquals(92400L, totalCents)
    }

    @Test
    fun testCurrencyFormatting() {
        val amountCents = 125000L // 1250.00
        assertEquals("₹1250.00", formatPriceCents(amountCents, "₹"))
        assertEquals("$1250.00", formatPriceCents(amountCents, "$"))
        assertEquals("€1250.00", formatPriceCents(amountCents, "€"))
        assertEquals("£1250.00", formatPriceCents(amountCents, "£"))
        assertEquals("AED 1250.00", formatPriceCents(amountCents, "AED "))
    }

    @Test
    fun testZeroAndNegativeFormatting() {
        assertEquals("₹0.00", formatPriceCents(0L, "₹"))
        assertEquals("₹-1.00", formatPriceCents(-100L, "₹"))
    }
}
