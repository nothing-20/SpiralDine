package com.spiraldine.waiter.ui.menu

import java.util.Locale

/**
 * Formats integer minor-unit prices (cents / paise) into standard currency representation.
 * Zero floating-point arithmetic used.
 * Default symbol is ₹ (INR per SpiralDine core standard), dynamically overridable per restaurant settings.
 */
fun formatPriceCents(cents: Long, symbol: String = "₹"): String {
    val major = cents / 100
    val minor = Math.abs(cents % 100)
    return String.format(Locale.US, "%s%d.%02d", symbol, major, minor)
}
