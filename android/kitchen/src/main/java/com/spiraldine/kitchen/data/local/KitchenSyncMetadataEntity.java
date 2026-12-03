package com.spiraldine.kitchen.data.local;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * Tracks synchronization watermarks, health metrics, and listener state per branch.
 */
@Entity(
    tableName = "kitchen_sync_metadata",
    indices = {
        @Index(value = {"tenantId", "branchId"}, unique = true)
    }
)
public class KitchenSyncMetadataEntity {

    @NonNull
    @PrimaryKey
    public String id; // Format: "METADATA_{tenantId}_{branchId}"

    @NonNull
    public String tenantId;

    @NonNull
    public String branchId;

    public long lastOrderSyncTimestamp;
    public long lastTicketSyncTimestamp;
    public long lastActionSyncTimestamp;

    @NonNull
    public String activeListenerState; // "CONNECTED", "CONNECTING", "DISCONNECTED", "ERROR"

    public String lastSyncError;

    public long updatedAt;

    public KitchenSyncMetadataEntity() {
        this.id = "";
        this.tenantId = "";
        this.branchId = "";
        this.activeListenerState = "DISCONNECTED";
        this.updatedAt = System.currentTimeMillis();
    }

    @androidx.room.Ignore
    public KitchenSyncMetadataEntity(
        @NonNull String id,
        @NonNull String tenantId,
        @NonNull String branchId,
        long lastOrderSyncTimestamp,
        long lastTicketSyncTimestamp,
        long lastActionSyncTimestamp,
        @NonNull String activeListenerState,
        String lastSyncError,
        long updatedAt
    ) {
        this.id = id;
        this.tenantId = tenantId;
        this.branchId = branchId;
        this.lastOrderSyncTimestamp = lastOrderSyncTimestamp;
        this.lastTicketSyncTimestamp = lastTicketSyncTimestamp;
        this.lastActionSyncTimestamp = lastActionSyncTimestamp;
        this.activeListenerState = activeListenerState;
        this.lastSyncError = lastSyncError;
        this.updatedAt = updatedAt;
    }
}
