package com.spiralworld.spiraldine

import com.spiralworld.spiraldine.data.model.OrderItemRecord
import com.spiralworld.spiraldine.data.model.OrderRecord
import com.spiralworld.spiraldine.ui.screens.ReceiptHtmlEscaper
import com.spiralworld.spiraldine.ui.screens.generatePrintableHtml
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptHtmlEscaperTest {

    @Test
    fun `escapeHtml escapes HTML metacharacters without double encoding`() {
        val raw = """<script>alert("xss" & 'sq')</script>"""
        val escaped = ReceiptHtmlEscaper.escapeHtml(raw)

        assertEquals(
            "&lt;script&gt;alert(&quot;xss&quot; &amp; &#x27;sq&#x27;)&lt;/script&gt;",
            escaped
        )
        assertFalse(escaped.contains("<script>"))
    }

    @Test
    fun `generatePrintableHtml escapes malicious item restaurant and id fields`() {
        val order = OrderRecord(
            orderId = "ORD-1\"><script>alert(1)</script>",
            items = listOf(
                OrderItemRecord(
                    itemId = "item-1",
                    name = "<img src=x onerror=alert('pwn')>Masala Dosa & Tea",
                    count = 2,
                    pricePerUnit = 120.0
                )
            ),
            subtotal = 240.0,
            discount = 10.0,
            tax = 11.5,
            serviceCharge = 11.5,
            total = 253.0,
            status = "<b>READY</b>",
            createdAt = "2026-12-05T10:00:00Z<svg onload=alert(2)>"
        )

        val html = generatePrintableHtml(
            order = order,
            restaurantName = "Spiral<script>evil()</script>Cafe",
            restaurantAddress = "123 Main St\" onclick=\"alert(3)",
            billId = "BILL-<iframe src=evil>",
            paymentStatus = "PAID&VERIFIED",
            paymentMethod = "UPI'/><script>",
            tableLabel = "Table <b onmouseover=alert(4)>5</b>"
        )

        assertFalse("Raw <script> tag must not appear", html.contains("<script>"))
        assertFalse("Raw <img tag must not appear", html.contains("<img src=x"))
        assertFalse("Raw <svg tag must not appear", html.contains("<svg onload"))
        assertFalse("Raw <iframe tag must not appear", html.contains("<iframe"))
        assertFalse("Raw inline event attribute must not appear unescaped", html.contains("\" onclick=\""))

        assertTrue(html.contains("&lt;script&gt;evil()&lt;/script&gt;"))
        assertTrue(html.contains("&lt;img src=x onerror=alert(&#x27;pwn&#x27;)&gt;Masala Dosa &amp; Tea"))
        assertTrue(html.contains("PAID&amp;VERIFIED"))
    }

    @Test
    fun `generatePrintableHtml preserves safe readable text`() {
        val order = OrderRecord(
            orderId = "ORD-100",
            items = listOf(
                OrderItemRecord(itemId = "i1", name = "Filter Coffee", count = 1, pricePerUnit = 50.0)
            ),
            subtotal = 50.0,
            tax = 2.5,
            serviceCharge = 2.5,
            total = 55.0,
            status = "COMPLETED",
            createdAt = "2026-12-05"
        )

        val html = generatePrintableHtml(
            order = order,
            restaurantName = "SpiralDine Kitchen",
            restaurantAddress = "MG Road, Bengaluru",
            billId = "BILL-100",
            paymentStatus = "PAID",
            paymentMethod = "CARD",
            tableLabel = "Table 4"
        )

        assertTrue(html.contains("SpiralDine Kitchen"))
        assertTrue(html.contains("Filter Coffee x 1"))
        assertTrue(html.contains("OFFICIAL ORDER RECEIPT"))
    }
}
