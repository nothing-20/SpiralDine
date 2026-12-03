package com.spiraldine.waiter.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import com.spiraldine.waiter.data.model.AlertCategory
import com.spiraldine.waiter.data.model.AlertStatus
import com.spiraldine.waiter.data.model.AlertType
import com.spiraldine.waiter.data.model.PickupItem
import com.spiraldine.waiter.data.model.WaiterServiceAlert

/**
 * Local Room Entity for caching Waiter Service Alerts & Kitchen Pickups.
 */
@Entity(
    tableName = "waiter_service_alerts",
    primaryKeys = ["tenantId", "branchId", "alertId"],
    indices = [
        Index(value = ["tenantId", "branchId", "status"]),
        Index(value = ["tenantId", "branchId", "category"]),
        Index(value = ["tenantId", "branchId", "tableId"])
    ]
)
data class WaiterAlertEntity(
    val tenantId: String,
    val branchId: String,
    val alertId: String,
    val category: String, // "PICKUP" or "ASSISTANCE"
    val alertType: String,
    val status: String,   // "PENDING", "IN_PROGRESS", "RESOLVED"
    val tableId: String,
    val tableNumber: String,
    val orderId: String?,
    val description: String,
    val priority: String,
    val createdAt: Long,
    val readyAt: Long?,
    val claimedBy: String?,
    val claimedById: String?,
    val claimedAt: Long?,
    val itemsJson: String,
    val updatedAt: Long
) {
    fun toDomain(): WaiterServiceAlert {
        return WaiterServiceAlert(
            alertId = alertId,
            tenantId = tenantId,
            branchId = branchId,
            category = if (category == "PICKUP") AlertCategory.PICKUP else AlertCategory.ASSISTANCE,
            alertType = AlertType.fromString(alertType),
            status = AlertStatus.fromString(status),
            tableId = tableId,
            tableNumber = tableNumber,
            orderId = orderId,
            description = description,
            priority = priority,
            createdAt = createdAt,
            readyAt = readyAt,
            claimedBy = claimedBy,
            claimedById = claimedById,
            claimedAt = claimedAt,
            items = PickupItem.parseList(itemsJson),
            updatedAt = updatedAt
        )
    }

    companion object {
        fun fromDomain(domain: WaiterServiceAlert): WaiterAlertEntity {
            return WaiterAlertEntity(
                tenantId = domain.tenantId,
                branchId = domain.branchId,
                alertId = domain.alertId,
                category = domain.category.name,
                alertType = domain.alertType.name,
                status = domain.status.name,
                tableId = domain.tableId,
                tableNumber = domain.tableNumber,
                orderId = domain.orderId,
                description = domain.description,
                priority = domain.priority,
                createdAt = domain.createdAt,
                readyAt = domain.readyAt,
                claimedBy = domain.claimedBy,
                claimedById = domain.claimedById,
                claimedAt = domain.claimedAt,
                itemsJson = PickupItem.serializeList(domain.items),
                updatedAt = domain.updatedAt
            )
        }
    }
}
