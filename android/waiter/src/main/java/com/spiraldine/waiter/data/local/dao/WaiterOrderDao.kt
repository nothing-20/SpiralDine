package com.spiraldine.waiter.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.spiraldine.waiter.data.local.entity.WaiterCartItemEntity
import com.spiraldine.waiter.data.local.entity.WaiterOrderSubmissionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WaiterOrderDao {

    // --- Cart Items ---

    @Query("SELECT * FROM waiter_cart_items WHERE tenantId = :tenantId AND branchId = :branchId AND tableId = :tableId ORDER BY updatedAt ASC")
    fun getCartItems(tenantId: String, branchId: String, tableId: String): Flow<List<WaiterCartItemEntity>>

    @Query("SELECT * FROM waiter_cart_items WHERE tenantId = :tenantId AND branchId = :branchId AND tableId = :tableId ORDER BY updatedAt ASC")
    suspend fun getCartItemsSync(tenantId: String, branchId: String, tableId: String): List<WaiterCartItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdateCartItem(item: WaiterCartItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCartItems(items: List<WaiterCartItemEntity>)

    @Query("UPDATE waiter_cart_items SET quantity = :newQuantity, updatedAt = :updatedAt WHERE tenantId = :tenantId AND branchId = :branchId AND tableId = :tableId AND cartItemId = :cartItemId")
    suspend fun updateCartItemQuantity(tenantId: String, branchId: String, tableId: String, cartItemId: String, newQuantity: Int, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM waiter_cart_items WHERE tenantId = :tenantId AND branchId = :branchId AND tableId = :tableId AND cartItemId = :cartItemId")
    suspend fun deleteCartItem(tenantId: String, branchId: String, tableId: String, cartItemId: String)

    @Query("DELETE FROM waiter_cart_items WHERE tenantId = :tenantId AND branchId = :branchId AND tableId = :tableId")
    suspend fun clearCart(tenantId: String, branchId: String, tableId: String)

    @Query("DELETE FROM waiter_cart_items WHERE tenantId = :tenantId")
    suspend fun clearAllCartItemsByTenant(tenantId: String)

    @Query("DELETE FROM waiter_cart_items")
    suspend fun clearAllCartItems()

    // --- Order Submissions / Idempotency ---

    @Query("SELECT * FROM waiter_order_submissions WHERE tenantId = :tenantId AND branchId = :branchId AND idempotencyKey = :idempotencyKey LIMIT 1")
    suspend fun getSubmission(tenantId: String, branchId: String, idempotencyKey: String): WaiterOrderSubmissionEntity?

    @Query("SELECT * FROM waiter_order_submissions WHERE tenantId = :tenantId AND branchId = :branchId AND tableId = :tableId ORDER BY createdAt DESC")
    suspend fun getSubmissionsForTable(tenantId: String, branchId: String, tableId: String): List<WaiterOrderSubmissionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdateSubmission(submission: WaiterOrderSubmissionEntity)

    @Query("UPDATE waiter_order_submissions SET submissionState = :state, confirmedOrderId = :confirmedOrderId, confirmedKotId = :confirmedKotId, errorMessage = :error, updatedAt = :updatedAt WHERE tenantId = :tenantId AND branchId = :branchId AND idempotencyKey = :idempotencyKey")
    suspend fun updateSubmissionOutcome(tenantId: String, branchId: String, idempotencyKey: String, state: String, confirmedOrderId: String?, confirmedKotId: String?, error: String?, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM waiter_order_submissions WHERE tenantId = :tenantId")
    suspend fun clearAllSubmissionsByTenant(tenantId: String)

    @Query("DELETE FROM waiter_order_submissions")
    suspend fun clearAllSubmissions()
}
