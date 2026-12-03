package com.spiraldine.waiter.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import com.spiraldine.waiter.data.model.TableHandoverItem

@Entity(
    tableName = "waiter_handovers",
    primaryKeys = ["tenantId", "branchId", "handoverId"],
    indices = [
        Index(value = ["tenantId", "branchId", "status"]),
        Index(value = ["tenantId", "branchId", "handoverTo"]),
        Index(value = ["tenantId", "branchId", "handoverBy"])
    ]
)
data class WaiterHandoverEntity(
    val tenantId: String,
    val branchId: String,
    val handoverId: String,
    val handoverBy: String,
    val handoverByName: String,
    val handoverTo: String,
    val handoverToName: String,
    val handoverTime: String,
    val status: String,
    val tablesCount: Int,
    val ordersCount: Int,
    val tableIdsJson: String,
    val handoverReason: String,
    val updatedAt: Long
) {
    fun toDomain(): TableHandoverItem {
        return TableHandoverItem(
            handoverId = handoverId,
            handoverBy = handoverBy,
            handoverByName = handoverByName,
            handoverTo = handoverTo,
            handoverToName = handoverToName,
            handoverTime = handoverTime,
            status = status,
            tablesCount = tablesCount,
            ordersCount = ordersCount,
            tableIds = TableHandoverItem.parseStringList(tableIdsJson),
            handoverReason = handoverReason
        )
    }

    companion object {
        fun fromDomain(domain: TableHandoverItem, tenantId: String, branchId: String): WaiterHandoverEntity {
            return WaiterHandoverEntity(
                tenantId = tenantId,
                branchId = branchId,
                handoverId = domain.handoverId,
                handoverBy = domain.handoverBy,
                handoverByName = domain.handoverByName,
                handoverTo = domain.handoverTo,
                handoverToName = domain.handoverToName,
                handoverTime = domain.handoverTime,
                status = domain.status,
                tablesCount = domain.tablesCount,
                ordersCount = domain.ordersCount,
                tableIdsJson = TableHandoverItem.serializeStringList(domain.tableIds),
                handoverReason = domain.handoverReason,
                updatedAt = System.currentTimeMillis()
            )
        }
    }
}
