package com.spiraldine.kitchen.data.local;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * Durable offline queue record for staff kitchen actions.
 * Stored locally in Room when offline and drained idempotently when connectivity resumes.
 */
@Entity(
    tableName = "pending_kitchen_actions",
    indices = {
        @Index(value = {"tenantId", "branchId", "syncState"}),
        @Index(value = {"orderId"}),
        @Index(value = {"orderItemId"}),
        @Index(value = {"syncState"}),
        @Index(value = {"creationTimestamp"})
    }
)
public class PendingKitchenActionEntity {

    @NonNull
    @PrimaryKey
    public String actionId; // Collision-safe UUID

    @NonNull
    public String tenantId;

    @NonNull
    public String branchId;

    @NonNull
    public String orderId;

    public String orderItemId;

    @NonNull
    public String actionType; // "ITEM_STATUS_UPDATE", "BULK_ITEM_STATUS_UPDATE", "ORDER_STATUS_UPDATE"

    @NonNull
    public String requestedTransition; // Target status: "PREPARING", "READY", "SERVED", etc.

    public String expectedPreviousStatus; // Precondition for optimistic concurrency e.g. ifMatchStatus

    public long expectedOrderVersion;

    public long creationTimestamp;

    public int retryCount;

    @NonNull
    public String syncState; // "PENDING", "IN_FLIGHT", "FAILED_TEMPORARY", "CONFLICT_409", "REJECTED_PERMANENT", "SYNCED"

    public String lastError;

    public String payloadJson;

    public long lastAttemptTimestamp;

    public PendingKitchenActionEntity() {
        this.actionId = "";
        this.tenantId = "";
        this.branchId = "";
        this.orderId = "";
        this.actionType = "ITEM_STATUS_UPDATE";
        this.requestedTransition = "PREPARING";
        this.syncState = "PENDING";
        this.creationTimestamp = System.currentTimeMillis();
        this.retryCount = 0;
    }

    @androidx.room.Ignore
    public PendingKitchenActionEntity(
        @NonNull String actionId,
        @NonNull String tenantId,
        @NonNull String branchId,
        @NonNull String orderId,
        String orderItemId,
        @NonNull String actionType,
        @NonNull String requestedTransition,
        String expectedPreviousStatus,
        long expectedOrderVersion,
        long creationTimestamp,
        int retryCount,
        @NonNull String syncState,
        String lastError,
        String payloadJson,
        long lastAttemptTimestamp
    ) {
        this.actionId = actionId;
        this.tenantId = tenantId;
        this.branchId = branchId;
        this.orderId = orderId;
        this.orderItemId = orderItemId;
        this.actionType = actionType;
        this.requestedTransition = requestedTransition;
        this.expectedPreviousStatus = expectedPreviousStatus;
        this.expectedOrderVersion = expectedOrderVersion;
        this.creationTimestamp = creationTimestamp;
        this.retryCount = retryCount;
        this.syncState = syncState;
        this.lastError = lastError;
        this.payloadJson = payloadJson;
        this.lastAttemptTimestamp = lastAttemptTimestamp;
    }
}
