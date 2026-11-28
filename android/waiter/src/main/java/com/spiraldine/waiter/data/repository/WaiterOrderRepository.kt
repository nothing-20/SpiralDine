package com.spiraldine.waiter.data.repository

import com.spiraldine.waiter.data.local.entity.WaiterOrderSubmissionEntity
import com.spiraldine.waiter.data.model.ConfirmedOrderResult
import com.spiraldine.waiter.data.model.OrderSubmissionRequest
import com.spiraldine.waiter.data.model.TableCart
import com.spiraldine.waiter.data.model.WaiterMenuAddon
import com.spiraldine.waiter.data.model.WaiterMenuItem
import com.spiraldine.waiter.data.model.WaiterMenuVariant
import kotlinx.coroutines.flow.Flow

interface WaiterOrderRepository {
    fun getCart(tenantId: String, branchId: String, tableId: String, tableNumber: String, sessionId: String): Flow<TableCart>
    suspend fun getCartSync(tenantId: String, branchId: String, tableId: String, tableNumber: String, sessionId: String): TableCart
    suspend fun addItemToCart(
        tenantId: String,
        branchId: String,
        tableId: String,
        item: WaiterMenuItem,
        variant: WaiterMenuVariant? = null,
        addons: List<WaiterMenuAddon> = emptyList(),
        quantity: Int = 1,
        notes: String = ""
    )
    suspend fun updateQuantity(tenantId: String, branchId: String, tableId: String, cartItemId: String, newQuantity: Int)
    suspend fun removeCartItem(tenantId: String, branchId: String, tableId: String, cartItemId: String)
    suspend fun clearCart(tenantId: String, branchId: String, tableId: String)
    suspend fun submitOrder(request: OrderSubmissionRequest): Result<ConfirmedOrderResult>
    suspend fun getPendingSubmission(tenantId: String, branchId: String, idempotencyKey: String): WaiterOrderSubmissionEntity?
}
