package com.spiraldine.waiter.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import com.spiraldine.waiter.data.model.TableStatus
import com.spiraldine.waiter.data.model.TableSubStatus
import com.spiraldine.waiter.data.model.WaiterTable

/**
 * Local Room Entity for synchronized structural table data.
 *
 * Security & Isolation Invariants:
 * 1. Composite Primary Key [tenantId, branchId, id]: Guarantees cross-tenant and cross-branch data
 *    can never overwrite or collide with each other in the local database.
 * 2. Zero PII: Customer telephone numbers and customer names are NOT stored in this entity.
 * 3. Zero Financials: Order revenue totals and live bill amounts are NOT stored in this entity.
 * 4. Indexes: Optimized for branch-scoped and status-filtered floor plan queries.
 */
@Entity(
    tableName = "waiter_tables",
    primaryKeys = ["tenantId", "branchId", "id"],
    indices = [
        Index(value = ["tenantId", "branchId"]),
        Index(value = ["tenantId", "branchId", "status"]),
        Index(value = ["tenantId", "branchId", "floor"])
    ]
)
data class WaiterTableEntity(
    val id: String,
    val tenantId: String,
    val branchId: String,
    val tableNumber: String,
    val floor: String = "Main Floor",
    val section: String = "General",
    val seatingCapacity: Int = 0,
    val isCapacityUnverified: Boolean = false,
    val status: TableStatus = TableStatus.UNKNOWN,
    val subStatus: TableSubStatus = TableSubStatus.NONE,
    val assignedWaiterId: String? = null,
    val assignedWaiterName: String? = null,
    val hasActiveOrder: Boolean = false,
    val guestsCount: Int = 0,
    val seatingTimeMillis: Long? = null,
    val qrCodeUrl: String? = null,
    val isActive: Boolean = true,
    val isArchived: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis(),
    val lastSyncedAt: Long = System.currentTimeMillis()
)

/**
 * Maps a Room entity to the canonical UI/domain model.
 */
fun WaiterTableEntity.toDomainModel(): WaiterTable {
    return WaiterTable(
        id = id,
        tableNumber = tableNumber,
        isTableNumberUnverified = false,
        tenantId = tenantId,
        branchId = branchId,
        floor = floor,
        section = section,
        seatingCapacity = seatingCapacity,
        isCapacityUnverified = isCapacityUnverified,
        status = status,
        rawStatusString = status.name,
        subStatus = subStatus,
        assignedWaiterId = assignedWaiterId,
        assignedWaiterName = assignedWaiterName,
        hasActiveOrder = hasActiveOrder,
        guestsCount = guestsCount,
        seatingTimeMillis = seatingTimeMillis,
        isSeatingTimeUnverified = false,
        qrCodeUrl = qrCodeUrl,
        isActive = isActive,
        isArchived = isArchived
    )
}

/**
 * Maps a canonical UI/domain model to a Room database entity.
 * Fail-Closed Invariants:
 * 1. Missing branchId is strictly rejected (never inferred).
 * 2. Cross-branch mapping is strictly rejected.
 * 3. Cross-tenant mapping is strictly rejected.
 */
fun WaiterTable.toEntity(
    targetTenantId: String,
    targetBranchId: String,
    lastSyncedAt: Long = System.currentTimeMillis()
): WaiterTableEntity {
    require(tenantId.isBlank() || tenantId == targetTenantId) {
        "Cross-tenant mapping rejected: table tenantId '$tenantId' does not match target '$targetTenantId'"
    }
    require(!branchId.isNullOrBlank()) {
        "Missing branchId rejected: table '$id' has no branchId; cannot infer from targetBranchId"
    }
    require(branchId == targetBranchId) {
        "Cross-branch mapping rejected: table branchId '$branchId' does not match target '$targetBranchId'"
    }

    val effectiveTenant = if (tenantId.isNotBlank()) tenantId else targetTenantId

    return WaiterTableEntity(
        id = id,
        tenantId = effectiveTenant,
        branchId = branchId,
        tableNumber = tableNumber,
        floor = floor,
        section = section,
        seatingCapacity = seatingCapacity,
        isCapacityUnverified = isCapacityUnverified,
        status = status,
        subStatus = subStatus,
        assignedWaiterId = assignedWaiterId,
        assignedWaiterName = assignedWaiterName,
        hasActiveOrder = hasActiveOrder,
        guestsCount = guestsCount,
        seatingTimeMillis = seatingTimeMillis,
        qrCodeUrl = qrCodeUrl,
        isActive = isActive,
        isArchived = isArchived,
        updatedAt = System.currentTimeMillis(),
        lastSyncedAt = lastSyncedAt
    )
}
