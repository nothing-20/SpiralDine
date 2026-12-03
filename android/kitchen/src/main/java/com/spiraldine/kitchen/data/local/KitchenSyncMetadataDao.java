package com.spiraldine.kitchen.data.local;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

@Dao
public interface KitchenSyncMetadataDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsertMetadata(KitchenSyncMetadataEntity metadata);

    @Query("SELECT * FROM kitchen_sync_metadata WHERE tenantId = :tenantId AND branchId = :branchId LIMIT 1")
    KitchenSyncMetadataEntity getMetadata(String tenantId, String branchId);

    @Query("UPDATE kitchen_sync_metadata SET activeListenerState = :state, lastSyncError = :error, updatedAt = :timestamp WHERE id = :id")
    void updateListenerState(String id, String state, String error, long timestamp);

    @Query("DELETE FROM kitchen_sync_metadata WHERE tenantId = :tenantId")
    void clearMetadataForTenant(String tenantId);

    @Query("DELETE FROM kitchen_sync_metadata")
    void clearAll();
}
