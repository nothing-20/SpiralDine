package com.spiraldine.waiter.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.spiraldine.waiter.data.local.entity.WaiterHandoverEntity
import com.spiraldine.waiter.data.local.entity.WaiterShiftEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WaiterShiftDao {

    @Query("""
        SELECT * FROM waiter_shifts 
        WHERE tenantId = :tenantId AND branchId = :branchId AND staffId = :staffId AND status != 'CLOSED'
        LIMIT 1
    """)
    fun getActiveShiftFlow(tenantId: String, branchId: String, staffId: String): Flow<WaiterShiftEntity?>

    @Query("""
        SELECT * FROM waiter_shifts 
        WHERE tenantId = :tenantId AND branchId = :branchId AND staffId = :staffId AND status != 'CLOSED'
        LIMIT 1
    """)
    suspend fun getActiveShift(tenantId: String, branchId: String, staffId: String): WaiterShiftEntity?

    @Query("""
        SELECT * FROM waiter_handovers 
        WHERE tenantId = :tenantId AND branchId = :branchId AND handoverTo = :staffId AND status = 'Pending'
        ORDER BY handoverTime DESC
    """)
    fun getPendingIncomingHandoversFlow(tenantId: String, branchId: String, staffId: String): Flow<List<WaiterHandoverEntity>>

    @Query("""
        SELECT * FROM waiter_handovers 
        WHERE tenantId = :tenantId AND branchId = :branchId AND handoverBy = :staffId AND status = 'Pending'
        ORDER BY handoverTime DESC
    """)
    fun getPendingOutgoingHandoversFlow(tenantId: String, branchId: String, staffId: String): Flow<List<WaiterHandoverEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdateShift(shift: WaiterShiftEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdateHandovers(handovers: List<WaiterHandoverEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdateHandover(handover: WaiterHandoverEntity)

    @Query("DELETE FROM waiter_handovers WHERE tenantId = :tenantId AND branchId = :branchId AND handoverId = :handoverId")
    suspend fun deleteHandover(tenantId: String, branchId: String, handoverId: String)

    @Query("DELETE FROM waiter_shifts WHERE tenantId = :tenantId AND branchId = :branchId")
    suspend fun clearShiftsForBranch(tenantId: String, branchId: String)

    @Query("DELETE FROM waiter_handovers WHERE tenantId = :tenantId AND branchId = :branchId")
    suspend fun clearHandoversForBranch(tenantId: String, branchId: String)

    @Query("DELETE FROM waiter_shifts")
    suspend fun clearAllShifts()

    @Query("DELETE FROM waiter_handovers")
    suspend fun clearAllHandovers()
}
