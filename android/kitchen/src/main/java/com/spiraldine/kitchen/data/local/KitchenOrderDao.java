package com.spiraldine.kitchen.data.local;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;
import java.util.List;

@Dao
public interface KitchenOrderDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsertOrder(KitchenOrderEntity order);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsertOrders(List<KitchenOrderEntity> orders);

    @Update
    void updateOrder(KitchenOrderEntity order);

    @Query("SELECT * FROM kitchen_orders WHERE orderId = :orderId LIMIT 1")
    KitchenOrderEntity getOrderById(String orderId);

    @Query("SELECT * FROM kitchen_orders WHERE tenantId = :tenantId AND branchId = :branchId ORDER BY serverCreatedAt ASC")
    List<KitchenOrderEntity> getOrdersForBranch(String tenantId, String branchId);

    @Query("SELECT * FROM kitchen_orders WHERE tenantId = :tenantId AND branchId = :branchId AND status NOT IN ('COMPLETED', 'CANCELLED', 'CLOSED', 'ARCHIVED') ORDER BY serverCreatedAt ASC")
    List<KitchenOrderEntity> getActiveOrdersForBranch(String tenantId, String branchId);

    @Query("SELECT COUNT(*) FROM kitchen_orders WHERE tenantId = :tenantId AND branchId = :branchId")
    int getOrderCountForBranch(String tenantId, String branchId);

    @Query("SELECT COUNT(*) FROM kitchen_orders WHERE tenantId = :tenantId AND branchId = :branchId AND status NOT IN ('COMPLETED', 'CANCELLED', 'CLOSED', 'ARCHIVED')")
    int getActiveOrderCountForBranch(String tenantId, String branchId);

    @Query("UPDATE kitchen_orders SET status = :status, syncStatus = :syncStatus, localUpdatedAt = :timestamp WHERE orderId = :orderId")
    void updateOrderStatusLocally(String orderId, String status, String syncStatus, long timestamp);

    @Query("DELETE FROM kitchen_orders WHERE orderId = :orderId")
    void deleteOrder(String orderId);

    @Query("DELETE FROM kitchen_orders WHERE tenantId = :tenantId")
    void deleteOrdersForTenant(String tenantId);

    @Query("DELETE FROM kitchen_orders")
    void clearAllOrders();
}
