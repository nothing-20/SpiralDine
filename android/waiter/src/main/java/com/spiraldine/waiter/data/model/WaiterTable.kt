package com.spiraldine.waiter.data.model

/**
 * Canonical domain model for dining floor tables.
 * Follows Phase 1.4 Floor Plan Data Contract & Fail-Closed Invariants:
 * 1. Unknown status never defaults to AVAILABLE (maps to TableStatus.UNKNOWN).
 * 2. Invalid seating capacity normalizes to 0 with isCapacityUnverified = true.
 * 3. Missing branchId is never inferred by the Android client.
 * 4. Customer phone and order revenue totals are excluded from general structural table representations.
 */
data class WaiterTable(
    val id: String,
    val tableNumber: String,
    val isTableNumberUnverified: Boolean = false,
    val tenantId: String,
    val branchId: String?,
    val floor: String = "Main Floor",
    val section: String = "General",
    val seatingCapacity: Int,
    val isCapacityUnverified: Boolean = false,
    val status: TableStatus,
    val rawStatusString: String = "",
    val subStatus: TableSubStatus = TableSubStatus.NONE,
    val assignedWaiterId: String? = null,
    val assignedWaiterName: String? = null,
    val hasActiveOrder: Boolean = false,
    val guestsCount: Int = 0,
    val seatingTimeMillis: Long? = null,
    val isSeatingTimeUnverified: Boolean = false,
    val qrCodeUrl: String? = null,
    val isActive: Boolean = true,
    val isArchived: Boolean = false,
    val version: Int = 1,
    val isVersionUnverified: Boolean = false,
    val sessionId: String? = null,
    val lastResetAtMillis: Long? = null
) {
    val isActionable: Boolean
        get() = isActive && !isArchived && branchId != null && status != TableStatus.DISABLED && status != TableStatus.UNKNOWN

    val isSeatable: Boolean
        get() = isActionable && status == TableStatus.AVAILABLE && !isCapacityUnverified
}

/**
 * Fail-closed dining table status enum.
 */
enum class TableStatus {
    AVAILABLE,
    OCCUPIED,
    CLEANING,
    RESERVED,
    DISABLED,
    UNKNOWN; // FAIL-CLOSED: Corrupted, missing, or unrecognized status maps here

    companion object {
        fun fromRaw(raw: String?): TableStatus {
            if (raw.isNullOrBlank()) return UNKNOWN
            return when (raw.trim().lowercase()) {
                "available", "empty" -> AVAILABLE
                "occupied", "seated", "dining", "browsing", "ordering", "service_requested", "bill_requested" -> OCCUPIED
                "cleaning", "needs_cleaning", "bussing" -> CLEANING
                "reserved", "booked" -> RESERVED
                "disabled", "maintenance", "out_of_service", "broken" -> DISABLED
                else -> UNKNOWN // STRICT FAIL-CLOSED INVARIANT
            }
        }
    }
}

/**
 * Dining session sub-status for occupied tables.
 */
enum class TableSubStatus {
    SEATED,
    BROWSING,
    ORDERED,
    DINING,
    BILL_REQUESTED,
    NONE;

    companion object {
        fun fromRaw(raw: String?): TableSubStatus = when (raw?.trim()?.lowercase()) {
            "seated" -> SEATED
            "browsing" -> BROWSING
            "ordering", "ordered" -> ORDERED
            "dining" -> DINING
            "bill_requested", "billing" -> BILL_REQUESTED
            else -> NONE
        }
    }
}

/**
 * Operational details for a specific table, retrieved on-demand
 * via authorized backend endpoint GET /api/waiter/tables/details.
 */
data class TableDetails(
    val tableId: String,
    val tableNumber: String,
    val tenantId: String,
    val branchId: String?,
    val floor: String,
    val section: String,
    val seatingCapacity: Int,
    val status: TableStatus,
    val subStatus: TableSubStatus,
    val customerName: String?,
    val customerPhone: String?,
    val activeOrderId: String?,
    val currentOrderTotal: Double,
    val guestsCount: Int,
    val seatingTimeMillis: Long?,
    val assignedWaiterId: String?,
    val assignedWaiterName: String?,
    val notes: String?,
    val version: Int = 1
)
