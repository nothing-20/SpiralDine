package com.spiraldine.kitchen.data.local;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import java.util.List;

@Dao
public interface KitchenTicketDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsertTicket(KitchenTicketEntity ticket);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsertTickets(List<KitchenTicketEntity> tickets);

    @Query("SELECT * FROM kitchen_tickets WHERE ticketId = :ticketId LIMIT 1")
    KitchenTicketEntity getTicketById(String ticketId);

    @Query("SELECT * FROM kitchen_tickets WHERE tenantId = :tenantId AND branchId = :branchId ORDER BY serverCreatedAt ASC")
    List<KitchenTicketEntity> getTicketsForBranch(String tenantId, String branchId);

    @Query("SELECT * FROM kitchen_tickets WHERE orderId = :orderId ORDER BY round ASC")
    List<KitchenTicketEntity> getTicketsForOrder(String orderId);

    @Query("SELECT COUNT(*) FROM kitchen_tickets WHERE tenantId = :tenantId AND branchId = :branchId")
    int getTicketCountForBranch(String tenantId, String branchId);

    @Query("DELETE FROM kitchen_tickets WHERE ticketId = :ticketId")
    void deleteTicket(String ticketId);

    @Query("DELETE FROM kitchen_tickets WHERE tenantId = :tenantId")
    void deleteTicketsForTenant(String tenantId);

    @Query("DELETE FROM kitchen_tickets")
    void clearAllTickets();
}
