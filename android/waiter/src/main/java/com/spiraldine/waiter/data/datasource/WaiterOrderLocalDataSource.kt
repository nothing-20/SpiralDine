package com.spiraldine.waiter.data.datasource

import com.spiraldine.waiter.data.local.dao.WaiterOrderDao
import com.spiraldine.waiter.data.local.entity.WaiterCartItemEntity
import com.spiraldine.waiter.data.local.entity.WaiterOrderSubmissionEntity
import kotlinx.coroutines.flow.Flow

open class WaiterOrderLocalDataSource(
    private val orderDao: WaiterOrderDao
) {
    open fun getCartItems(tenantId: String, branchId: String, tableId: String): Flow<List<WaiterCartItemEntity>> {
        return orderDao.getCartItems(tenantId, branchId, tableId)
    }

    open suspend fun getCartItemsSync(tenantId: String, branchId: String, tableId: String): List<WaiterCartItemEntity> {
        return orderDao.getCartItemsSync(tenantId, branchId, tableId)
    }

    open suspend fun saveCartItem(item: WaiterCartItemEntity) {
        orderDao.insertOrUpdateCartItem(item)
    }

    open suspend fun updateCartItemQuantity(tenantId: String, branchId: String, tableId: String, cartItemId: String, newQuantity: Int) {
        if (newQuantity <= 0) {
            orderDao.deleteCartItem(tenantId, branchId, tableId, cartItemId)
        } else {
            orderDao.updateCartItemQuantity(tenantId, branchId, tableId, cartItemId, newQuantity)
        }
    }

    open suspend fun deleteCartItem(tenantId: String, branchId: String, tableId: String, cartItemId: String) {
        orderDao.deleteCartItem(tenantId, branchId, tableId, cartItemId)
    }

    open suspend fun clearCart(tenantId: String, branchId: String, tableId: String) {
        orderDao.clearCart(tenantId, branchId, tableId)
    }

    open suspend fun getSubmission(tenantId: String, branchId: String, idempotencyKey: String): WaiterOrderSubmissionEntity? {
        return orderDao.getSubmission(tenantId, branchId, idempotencyKey)
    }

    open suspend fun saveSubmission(submission: WaiterOrderSubmissionEntity) {
        orderDao.insertOrUpdateSubmission(submission)
    }

    open suspend fun updateSubmissionOutcome(
        tenantId: String,
        branchId: String,
        idempotencyKey: String,
        state: String,
        confirmedOrderId: String?,
        confirmedKotId: String?,
        error: String?
    ) {
        orderDao.updateSubmissionOutcome(tenantId, branchId, idempotencyKey, state, confirmedOrderId, confirmedKotId, error)
    }
}
