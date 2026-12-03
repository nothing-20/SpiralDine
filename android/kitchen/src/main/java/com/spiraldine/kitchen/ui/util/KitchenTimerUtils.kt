package com.spiraldine.kitchen.ui.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class OrderUrgency {
    NORMAL,
    WARNING,
    CRITICAL
}

object KitchenTimerUtils {

    private val ISO_FORMATS = listOf(
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") },
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") },
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS", Locale.US),
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
    )

    fun parseIsoTimestamp(iso: String?): Long {
        if (iso.isNullOrBlank()) return 0L

        // If it's pure digits, parse as epoch ms
        iso.toLongOrNull()?.let { return it }

        // Modern ISO-8601 parsing (handles variable fractional digits, UTC 'Z', and offsets)
        try {
            return java.time.Instant.parse(iso).toEpochMilli()
        } catch (_: Exception) {}

        try {
            return java.time.OffsetDateTime.parse(iso).toInstant().toEpochMilli()
        } catch (_: Exception) {}

        for (format in ISO_FORMATS) {
            try {
                val parsed = format.parse(iso)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {}
        }
        return 0L
    }

    fun getElapsedMinutes(createdAtIso: String?, currentTimeMs: Long = System.currentTimeMillis()): Long {
        val createdMs = parseIsoTimestamp(createdAtIso)
        if (createdMs <= 0L || currentTimeMs <= createdMs) return 0L
        return (currentTimeMs - createdMs) / (60 * 1000)
    }

    fun formatElapsedDuration(createdAtIso: String?, currentTimeMs: Long = System.currentTimeMillis()): String {
        val elapsedMinutes = getElapsedMinutes(createdAtIso, currentTimeMs)
        return when {
            elapsedMinutes <= 0L -> "< 1m"
            elapsedMinutes < 60L -> "${elapsedMinutes}m"
            else -> {
                val hours = elapsedMinutes / 60
                val mins = elapsedMinutes % 60
                val minsStr = if (mins < 10) "0$mins" else "$mins"
                "${hours}h ${minsStr}m"
            }
        }
    }

    fun formatOrderTime(createdAtIso: String?): String {
        val ms = parseIsoTimestamp(createdAtIso)
        if (ms <= 0L) return "--:--"
        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        return fmt.format(Date(ms))
    }

    fun getUrgencyLevel(status: String, priority: String, elapsedMinutes: Long): OrderUrgency {
        val cleanStatus = status.trim().uppercase()
        // If order is already READY, SERVED, or COMPLETED, it is no longer waiting in kitchen
        if (cleanStatus == "READY" || cleanStatus == "SERVED" || cleanStatus == "COMPLETED" || cleanStatus == "CANCELLED") {
            return OrderUrgency.NORMAL
        }

        val cleanPriority = priority.trim().lowercase()
        return when {
            cleanPriority in listOf("critical", "rush", "urgent") || elapsedMinutes >= 20L -> OrderUrgency.CRITICAL
            cleanPriority == "high" || elapsedMinutes >= 10L -> OrderUrgency.WARNING
            else -> OrderUrgency.NORMAL
        }
    }
}
