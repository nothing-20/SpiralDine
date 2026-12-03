package com.spiraldine.kitchen.data.local;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import java.util.List;

@Dao
public interface PendingKitchenActionDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertAction(PendingKitchenActionEntity action);

    @Query("SELECT * FROM pending_kitchen_actions WHERE actionId = :actionId LIMIT 1")
    PendingKitchenActionEntity getActionById(String actionId);

    @Query("SELECT * FROM pending_kitchen_actions WHERE tenantId = :tenantId AND branchId = :branchId AND syncState IN ('PENDING', 'FAILED_TEMPORARY') ORDER BY creationTimestamp ASC")
    List<PendingKitchenActionEntity> getPendingActions(String tenantId, String branchId);

    @Query("SELECT * FROM pending_kitchen_actions WHERE syncState IN ('PENDING', 'FAILED_TEMPORARY') ORDER BY creationTimestamp ASC")
    List<PendingKitchenActionEntity> getAllPendingActions();

    @Query("SELECT COUNT(*) FROM pending_kitchen_actions WHERE tenantId = :tenantId AND branchId = :branchId AND syncState IN ('PENDING', 'FAILED_TEMPORARY')")
    int getPendingCount(String tenantId, String branchId);

    @Query("SELECT * FROM pending_kitchen_actions WHERE tenantId = :tenantId AND branchId = :branchId AND orderId = :orderId AND orderItemId = :orderItemId AND requestedTransition = :requestedTransition AND syncState IN ('PENDING', 'IN_FLIGHT') LIMIT 1")
    PendingKitchenActionEntity findDuplicatePendingAction(String tenantId, String branchId, String orderId, String orderItemId, String requestedTransition);

    @Query("UPDATE pending_kitchen_actions SET syncState = :syncState, retryCount = :retryCount, lastError = :lastError, lastAttemptTimestamp = :timestamp WHERE actionId = :actionId")
    void updateActionState(String actionId, String syncState, int retryCount, String lastError, long timestamp);

    @Query("UPDATE pending_kitchen_actions SET syncState = 'SYNCED', lastAttemptTimestamp = :timestamp WHERE actionId = :actionId")
    void markActionSynced(String actionId, long timestamp);

    @Query("UPDATE pending_kitchen_actions SET syncState = 'CONFLICT_409', lastError = :error, lastAttemptTimestamp = :timestamp WHERE actionId = :actionId")
    void markActionConflict(String actionId, String error, long timestamp);

    @Query("UPDATE pending_kitchen_actions SET syncState = 'REJECTED_PERMANENT', lastError = :error, lastAttemptTimestamp = :timestamp WHERE actionId = :actionId")
    void markActionRejected(String actionId, String error, long timestamp);

    @Query("DELETE FROM pending_kitchen_actions WHERE actionId = :actionId")
    void deleteAction(String actionId);

    @Query("DELETE FROM pending_kitchen_actions WHERE tenantId = :tenantId")
    void deleteActionsForTenant(String tenantId);

    @Query("DELETE FROM pending_kitchen_actions")
    void clearAllActions();
}
