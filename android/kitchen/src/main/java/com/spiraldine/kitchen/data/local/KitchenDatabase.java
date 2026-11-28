package com.spiraldine.kitchen.data.local;

import android.content.Context;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

/**
 * Local Room SQLite Database for the SpiralDine Kitchen Application.
 * Acts strictly as a local cache and durable offline action queue.
 * Firestore and Backend APIs remain the sole authoritative source of truth.
 */
@Database(
    entities = {
        KitchenOrderEntity.class,
        KitchenOrderItemEntity.class,
        KitchenTicketEntity.class,
        PendingKitchenActionEntity.class,
        KitchenSyncMetadataEntity.class
    },
    version = 1,
    exportSchema = true
)
public abstract class KitchenDatabase extends RoomDatabase {

    private static volatile KitchenDatabase INSTANCE;

    public abstract KitchenOrderDao kitchenOrderDao();
    public abstract KitchenOrderItemDao kitchenOrderItemDao();
    public abstract KitchenTicketDao kitchenTicketDao();
    public abstract PendingKitchenActionDao pendingKitchenActionDao();
    public abstract KitchenSyncMetadataDao kitchenSyncMetadataDao();

    public static KitchenDatabase getInstance(Context context) {
        if (INSTANCE == null) {
            synchronized (KitchenDatabase.class) {
                if (INSTANCE == null) {
                    INSTANCE = Room.databaseBuilder(
                        context.getApplicationContext(),
                        KitchenDatabase.class,
                        "spiraldine_kitchen.db"
                    ).fallbackToDestructiveMigrationOnDowngrade().build();
                }
            }
        }
        return INSTANCE;
    }
}
