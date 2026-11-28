package com.spiraldine.waiter.data.local.entity

import androidx.room.Entity
import androidx.room.Index

/**
 * Room entity recording local settlement transactions and idempotency state.
 */
@Entity(
    tableName = "waiter_payments",
    primaryKeys = ["tenantId", "branchId", "idempotencyKey"],
    indices = [
        Index(value = ["tenantId", "branchId", "billId"])
    ]
)
data class WaiterPaymentEntity(
    val tenantId: String,
    val branchId: String,
    val idempotencyKey: String,
    val billId: String,
    val tableId: String,
    val tableNumber: String,
    val coverId: String?,
    val paymentMethod: String,
    val amountCents: Long,
    val cashTenderedCents: Long?,
    val changeDueCents: Long?,
    val transactionRef: String,
    val status: String, // "PENDING" | "SUCCESS" | "FAILED"
    val errorMessage: String?,
    val createdAt: Long
)
