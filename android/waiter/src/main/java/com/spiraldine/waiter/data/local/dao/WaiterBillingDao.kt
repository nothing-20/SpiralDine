package com.spiraldine.waiter.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.spiraldine.waiter.data.local.entity.WaiterBillEntity
import com.spiraldine.waiter.data.local.entity.WaiterPaymentEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WaiterBillingDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdateBill(bill: WaiterBillEntity)

    @Query("""
        SELECT * FROM waiter_bills 
        WHERE tenantId = :tenantId AND branchId = :branchId AND tableId = :tableId 
        LIMIT 1
    """)
    fun observeBillForTable(tenantId: String, branchId: String, tableId: String): Flow<WaiterBillEntity?>

    @Query("""
        SELECT * FROM waiter_bills 
        WHERE tenantId = :tenantId AND branchId = :branchId AND tableId = :tableId 
        LIMIT 1
    """)
    suspend fun getBillForTable(tenantId: String, branchId: String, tableId: String): WaiterBillEntity?

    @Query("""
        SELECT * FROM waiter_bills 
        WHERE tenantId = :tenantId AND branchId = :branchId AND billId = :billId 
        LIMIT 1
    """)
    suspend fun getBillById(tenantId: String, branchId: String, billId: String): WaiterBillEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPayment(payment: WaiterPaymentEntity)

    @Query("""
        SELECT * FROM waiter_payments 
        WHERE tenantId = :tenantId AND branchId = :branchId AND billId = :billId 
        ORDER BY createdAt DESC
    """)
    suspend fun getPaymentsForBill(tenantId: String, branchId: String, billId: String): List<WaiterPaymentEntity>

    @Query("DELETE FROM waiter_bills WHERE tenantId = :tenantId AND branchId = :branchId AND tableId = :tableId")
    suspend fun clearBillForTable(tenantId: String, branchId: String, tableId: String)

    @Query("DELETE FROM waiter_bills")
    suspend fun clearAllBills()

    @Query("DELETE FROM waiter_payments")
    suspend fun clearAllPayments()

    suspend fun clearAll() {
        clearAllBills()
        clearAllPayments()
    }
}
