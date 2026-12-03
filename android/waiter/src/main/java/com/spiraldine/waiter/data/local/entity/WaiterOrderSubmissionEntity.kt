package com.spiraldine.waiter.data.local.entity

import androidx.room.Entity
import androidx.room.Index

/**
 * Local Room Entity for tracking order submissions and idempotency keys.
 * Ensures that if a network interruption or app restart occurs during submission,
 * the waiter can safely retry with the exact same idempotency key without creating duplicate orders.
 */
@Entity(
    tableName = "waiter_order_submissions",
    primaryKeys = ["tenantId", "branchId", "idempotencyKey"],
    indices = [
        Index(value = ["tenantId", "branchId", "tableId"]),
        Index(value = ["tenantId", "branchId", "submissionState"])
    ]
)
data class WaiterOrderSubmissionEntity(
    val tenantId: String,
    val branchId: String,
    val idempotencyKey: String,
    val tableId: String,
    val tableNumber: String,
    val sessionId: String,
    val targetOrderId: String,
    val payloadJson: String,
    val submissionState: String, // EMPTY, DRAFT, READY_TO_SUBMIT, SUBMITTING, SUBMISSION_PENDING, SUBMISSION_CONFIRMED, SUBMISSION_FAILED, SUBMISSION_UNKNOWN
    val orderSequence: Int = 1,
    val isAdditionalOrder: Boolean = false,
    val confirmedOrderId: String? = null,
    val confirmedKotId: String? = null,
    val totalCents: Long = 0L,
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
