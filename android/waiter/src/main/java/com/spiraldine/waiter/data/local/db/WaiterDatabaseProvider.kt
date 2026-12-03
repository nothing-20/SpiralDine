package com.spiraldine.waiter.data.local.db

import android.content.Context
import androidx.room.Room

/**
 * Thread-safe Singleton provider for WaiterDatabase.
 * Provides application-scoped database instance and in-memory test factory.
 */
object WaiterDatabaseProvider {

    @Volatile
    private var INSTANCE: WaiterDatabase? = null

    fun getDatabase(context: Context): WaiterDatabase {
        return INSTANCE ?: synchronized(this) {
            val instance = Room.databaseBuilder(
                context.applicationContext,
                WaiterDatabase::class.java,
                "spiraldine_waiter.db"
            )
            .addMigrations(
                WaiterDatabase.MIGRATION_1_2,
                WaiterDatabase.MIGRATION_2_3,
                WaiterDatabase.MIGRATION_3_4,
                WaiterDatabase.MIGRATION_4_5,
                WaiterDatabase.MIGRATION_5_6
            )
            .fallbackToDestructiveMigration()
            .build()
            INSTANCE = instance
            instance
        }
    }

    /**
     * Creates an isolated in-memory database instance for testing.
     */
    fun createInMemoryDatabase(context: Context): WaiterDatabase {
        return Room.inMemoryDatabaseBuilder(
            context.applicationContext,
            WaiterDatabase::class.java
        )
        .allowMainThreadQueries()
        .build()
    }

    fun closeDatabase() {
        synchronized(this) {
            INSTANCE?.close()
            INSTANCE = null
        }
    }
}
