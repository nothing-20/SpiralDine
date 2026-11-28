package com.spiraldine.kitchen.data.local;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * Local cached representation of a Canonical Kitchen Order Ticket (KOT).
 */
@Entity(
    tableName = "kitchen_tickets",
    indices = {
        @Index(value = {"orderId"}),
        @Index(value = {"tenantId", "branchId"}),
        @Index(value = {"station"}),
        @Index(value = {"status"}),
        @Index(value = {"serverCreatedAt"})
    }
)
public class KitchenTicketEntity {

    @NonNull
    @PrimaryKey
    public String ticketId;

    @NonNull
    public String ticketNumber;

    public long numericTicketNumber;

    @NonNull
    public String orderId;

    @NonNull
    public String tenantId;

    @NonNull
    public String branchId;

    @NonNull
    public String tableNumber;

    public int round;
    public boolean isSupplementary;

    @NonNull
    public String station;

    @NonNull
    public String status; // "NEW", "PREPARING", "READY", "SERVED", "CANCELLED"

    public String source;
    public String itemsJson;
    public String specialInstructions;

    @NonNull
    public String serverCreatedAt;

    public String serverUpdatedAt;

    @NonNull
    public String syncStatus;

    public long localUpdatedAt;

    public KitchenTicketEntity() {
        this.ticketId = "";
        this.ticketNumber = "";
        this.orderId = "";
        this.tenantId = "";
        this.branchId = "";
        this.tableNumber = "";
        this.station = "ALL";
        this.status = "NEW";
        this.serverCreatedAt = "";
        this.syncStatus = "SYNCED";
        this.localUpdatedAt = System.currentTimeMillis();
    }

    @androidx.room.Ignore
    public KitchenTicketEntity(
        @NonNull String ticketId,
        @NonNull String ticketNumber,
        long numericTicketNumber,
        @NonNull String orderId,
        @NonNull String tenantId,
        @NonNull String branchId,
        @NonNull String tableNumber,
        int round,
        boolean isSupplementary,
        @NonNull String station,
        @NonNull String status,
        String source,
        String itemsJson,
        String specialInstructions,
        @NonNull String serverCreatedAt,
        String serverUpdatedAt,
        @NonNull String syncStatus,
        long localUpdatedAt
    ) {
        this.ticketId = ticketId;
        this.ticketNumber = ticketNumber;
        this.numericTicketNumber = numericTicketNumber;
        this.orderId = orderId;
        this.tenantId = tenantId;
        this.branchId = branchId;
        this.tableNumber = tableNumber;
        this.round = round;
        this.isSupplementary = isSupplementary;
        this.station = station;
        this.status = status;
        this.source = source;
        this.itemsJson = itemsJson;
        this.specialInstructions = specialInstructions;
        this.serverCreatedAt = serverCreatedAt;
        this.serverUpdatedAt = serverUpdatedAt;
        this.syncStatus = syncStatus;
        this.localUpdatedAt = localUpdatedAt;
    }
}
