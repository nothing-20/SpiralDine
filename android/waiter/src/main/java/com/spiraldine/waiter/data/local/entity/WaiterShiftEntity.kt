package com.spiraldine.waiter.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import com.spiraldine.waiter.data.model.ShiftBreak
import com.spiraldine.waiter.data.model.ShiftStatus
import com.spiraldine.waiter.data.model.WaiterShift

@Entity(
    tableName = "waiter_shifts",
    primaryKeys = ["tenantId", "branchId", "shiftId"],
    indices = [
        Index(value = ["tenantId", "branchId", "staffId"]),
        Index(value = ["tenantId", "branchId", "status"])
    ]
)
data class WaiterShiftEntity(
    val tenantId: String,
    val branchId: String,
    val shiftId: String,
    val staffId: String,
    val staffName: String,
    val role: String,
    val status: String,
    val startTime: String,
    val endTime: String?,
    val breaksJson: String,
    val updatedAt: Long
) {
    fun toDomain(): WaiterShift {
        return WaiterShift(
            shiftId = shiftId,
            tenantId = tenantId,
            branchId = branchId,
            staffId = staffId,
            staffName = staffName,
            role = role,
            status = ShiftStatus.fromString(status),
            startTime = startTime,
            endTime = endTime,
            breaks = ShiftBreak.parseList(breaksJson),
            updatedAt = updatedAt
        )
    }

    companion object {
        fun fromDomain(domain: WaiterShift): WaiterShiftEntity {
            return WaiterShiftEntity(
                tenantId = domain.tenantId,
                branchId = domain.branchId,
                shiftId = domain.shiftId,
                staffId = domain.staffId,
                staffName = domain.staffName,
                role = domain.role,
                status = domain.status.name,
                startTime = domain.startTime,
                endTime = domain.endTime,
                breaksJson = ShiftBreak.serializeList(domain.breaks),
                updatedAt = domain.updatedAt
            )
        }
    }
}
