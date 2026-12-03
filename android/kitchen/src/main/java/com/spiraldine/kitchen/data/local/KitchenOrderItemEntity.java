package com.spiraldine.kitchen.data.local;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * Local cached representation of an Order Item in the KDS.
 * Preserves stable item identifiers and station routing.
 */
@Entity(
    tableName = "kitchen_order_items",
    indices = {
        @Index(value = {"orderId"}),
        @Index(value = {"tenantId", "branchId"}),
        @Index(value = {"station"}),
        @Index(value = {"status"}),
        @Index(value = {"syncStatus"})
    }
)
public class KitchenOrderItemEntity {

    @NonNull
    @PrimaryKey
    public String orderItemId;

    @NonNull
    public String orderId;

    @NonNull
    public String tenantId;

    @NonNull
    public String branchId;

    @NonNull
    public String itemId;

    @NonNull
    public String name;

    public int count;
    public String notes;

    @NonNull
    public String status; // "NOT_STARTED", "PREPARING", "READY", "SERVED", "ON_HOLD", "CANCELLED"

    @NonNull
    public String station; // "MAIN_KITCHEN", "TANDOOR", "CHINESE", "STARTERS", "BEVERAGES", "DESSERTS"

    public String course;
    public int prepTimeMinutes;
    public boolean isVeg;
    public String assignedChefId;
    public String assignedChefName;
    public String preparationStartedAt;
    public String readyAt;
    public String servedAt;

    @NonNull
    public String syncStatus; // "SYNCED", "DIRTY", "PENDING"

    public long localUpdatedAt;

    public KitchenOrderItemEntity() {
        this.orderItemId = "";
        this.orderId = "";
        this.tenantId = "";
        this.branchId = "";
        this.itemId = "";
        this.name = "";
        this.count = 1;
        this.status = "NOT_STARTED";
        this.station = "MAIN_KITCHEN";
        this.syncStatus = "SYNCED";
        this.localUpdatedAt = System.currentTimeMillis();
    }

    @androidx.room.Ignore
    public KitchenOrderItemEntity(
        @NonNull String orderItemId,
        @NonNull String orderId,
        @NonNull String tenantId,
        @NonNull String branchId,
        @NonNull String itemId,
        @NonNull String name,
        int count,
        String notes,
        @NonNull String status,
        @NonNull String station,
        String course,
        int prepTimeMinutes,
        boolean isVeg,
        String assignedChefId,
        String assignedChefName,
        String preparationStartedAt,
        String readyAt,
        String servedAt,
        @NonNull String syncStatus,
        long localUpdatedAt
    ) {
        this.orderItemId = orderItemId;
        this.orderId = orderId;
        this.tenantId = tenantId;
        this.branchId = branchId;
        this.itemId = itemId;
        this.name = name;
        this.count = count;
        this.notes = notes;
        this.status = status;
        this.station = station;
        this.course = course;
        this.prepTimeMinutes = prepTimeMinutes;
        this.isVeg = isVeg;
        this.assignedChefId = assignedChefId;
        this.assignedChefName = assignedChefName;
        this.preparationStartedAt = preparationStartedAt;
        this.readyAt = readyAt;
        this.servedAt = servedAt;
        this.syncStatus = syncStatus;
        this.localUpdatedAt = localUpdatedAt;
    }
}
