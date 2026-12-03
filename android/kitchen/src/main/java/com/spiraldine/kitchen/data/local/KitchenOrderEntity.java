package com.spiraldine.kitchen.data.local;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * Local cached representation of an Order in the Kitchen Display System.
 * Authoritative source of truth is Firestore.
 */
@Entity(
    tableName = "kitchen_orders",
    indices = {
        @Index(value = {"tenantId", "branchId"}),
        @Index(value = {"tenantId", "status"}),
        @Index(value = {"syncStatus"}),
        @Index(value = {"serverCreatedAt"})
    }
)
public class KitchenOrderEntity {

    @NonNull
    @PrimaryKey
    public String orderId;

    @NonNull
    public String tenantId;

    @NonNull
    public String branchId;

    @NonNull
    public String tableNumber;

    public String tableName;
    public String tableId;
    public String orderType;

    @NonNull
    public String status;

    public long orderVersion;

    @NonNull
    public String serverCreatedAt;

    public String serverUpdatedAt;
    public String priority;
    public long totalAmount;
    public int itemCount;
    public String kitchenNotes;
    public String customerName;

    @NonNull
    public String syncStatus; // "SYNCED", "DIRTY", "PENDING"

    public long localUpdatedAt;

    public KitchenOrderEntity() {
        this.orderId = "";
        this.tenantId = "";
        this.branchId = "";
        this.tableNumber = "";
        this.status = "NEW";
        this.orderVersion = 1L;
        this.serverCreatedAt = "";
        this.syncStatus = "SYNCED";
        this.localUpdatedAt = System.currentTimeMillis();
    }

    @androidx.room.Ignore
    public KitchenOrderEntity(
        @NonNull String orderId,
        @NonNull String tenantId,
        @NonNull String branchId,
        @NonNull String tableNumber,
        String tableName,
        String tableId,
        String orderType,
        @NonNull String status,
        long orderVersion,
        @NonNull String serverCreatedAt,
        String serverUpdatedAt,
        String priority,
        long totalAmount,
        int itemCount,
        String kitchenNotes,
        String customerName,
        @NonNull String syncStatus,
        long localUpdatedAt
    ) {
        this.orderId = orderId;
        this.tenantId = tenantId;
        this.branchId = branchId;
        this.tableNumber = tableNumber;
        this.tableName = tableName;
        this.tableId = tableId;
        this.orderType = orderType;
        this.status = status;
        this.orderVersion = orderVersion;
        this.serverCreatedAt = serverCreatedAt;
        this.serverUpdatedAt = serverUpdatedAt;
        this.priority = priority;
        this.totalAmount = totalAmount;
        this.itemCount = itemCount;
        this.kitchenNotes = kitchenNotes;
        this.customerName = customerName;
        this.syncStatus = syncStatus;
        this.localUpdatedAt = localUpdatedAt;
    }
}
