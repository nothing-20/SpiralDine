package com.spiraldine.kitchen.data.local;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;
import java.util.List;

@Dao
public interface KitchenOrderItemDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsertItem(KitchenOrderItemEntity item);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsertItems(List<KitchenOrderItemEntity> items);

    @Update
    void updateItem(KitchenOrderItemEntity item);

    @Query("SELECT * FROM kitchen_order_items WHERE orderItemId = :orderItemId LIMIT 1")
    KitchenOrderItemEntity getItemById(String orderItemId);

    @Query("SELECT * FROM kitchen_order_items WHERE orderId = :orderId")
    List<KitchenOrderItemEntity> getItemsForOrder(String orderId);

    @Query("SELECT * FROM kitchen_order_items WHERE tenantId = :tenantId AND branchId = :branchId AND station = :station AND status NOT IN ('SERVED', 'CANCELLED')")
    List<KitchenOrderItemEntity> getActiveItemsForStation(String tenantId, String branchId, String station);

    @Query("SELECT * FROM kitchen_order_items WHERE tenantId = :tenantId AND branchId = :branchId AND status NOT IN ('SERVED', 'CANCELLED')")
    List<KitchenOrderItemEntity> getActiveItemsForBranch(String tenantId, String branchId);

    @Query("UPDATE kitchen_order_items SET status = :newStatus, syncStatus = :syncStatus, localUpdatedAt = :timestamp WHERE orderItemId = :orderItemId")
    void updateItemStatusLocally(String orderItemId, String newStatus, String syncStatus, long timestamp);

    @Query("DELETE FROM kitchen_order_items WHERE orderId = :orderId")
    void deleteItemsForOrder(String orderId);

    @Query("DELETE FROM kitchen_order_items WHERE tenantId = :tenantId")
    void deleteItemsForTenant(String tenantId);

    @Query("DELETE FROM kitchen_order_items")
    void clearAllItems();
}
