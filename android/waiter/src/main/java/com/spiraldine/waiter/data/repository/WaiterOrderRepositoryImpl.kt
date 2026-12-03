package com.spiraldine.waiter.data.repository

import com.spiraldine.waiter.data.api.ApiException
import com.spiraldine.waiter.data.datasource.WaiterOrderLocalDataSource
import com.spiraldine.waiter.data.datasource.WaiterOrderRemoteDataSource
import com.spiraldine.waiter.data.local.entity.WaiterCartItemEntity
import com.spiraldine.waiter.data.local.entity.WaiterOrderSubmissionEntity
import com.spiraldine.waiter.data.model.CartItem
import com.spiraldine.waiter.data.model.ConfirmedOrderResult
import com.spiraldine.waiter.data.model.OrderSubmissionRequest
import com.spiraldine.waiter.data.model.TableCart
import com.spiraldine.waiter.data.model.WaiterMenuAddon
import com.spiraldine.waiter.data.model.WaiterMenuItem
import com.spiraldine.waiter.data.model.WaiterMenuVariant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import java.io.IOException

class WaiterOrderRepositoryImpl(
    private val localDataSource: WaiterOrderLocalDataSource,
    private val remoteDataSource: WaiterOrderRemoteDataSource = WaiterOrderRemoteDataSource()
) : WaiterOrderRepository {

    override fun getCart(
        tenantId: String,
        branchId: String,
        tableId: String,
        tableNumber: String,
        sessionId: String
    ): Flow<TableCart> {
        return localDataSource.getCartItems(tenantId, branchId, tableId).map { entities ->
            val cartItems = entities.map { it.toDomainCartItem() }
            TableCart(
                tenantId = tenantId,
                branchId = branchId,
                tableId = tableId,
                tableNumber = tableNumber,
                sessionId = sessionId,
                items = cartItems
            )
        }
    }

    override suspend fun getCartSync(
        tenantId: String,
        branchId: String,
        tableId: String,
        tableNumber: String,
        sessionId: String
    ): TableCart {
        val entities = localDataSource.getCartItemsSync(tenantId, branchId, tableId)
        val cartItems = entities.map { it.toDomainCartItem() }
        return TableCart(
            tenantId = tenantId,
            branchId = branchId,
            tableId = tableId,
            tableNumber = tableNumber,
            sessionId = sessionId,
            items = cartItems
        )
    }

    override suspend fun addItemToCart(
        tenantId: String,
        branchId: String,
        tableId: String,
        item: WaiterMenuItem,
        variant: WaiterMenuVariant?,
        addons: List<WaiterMenuAddon>,
        quantity: Int,
        notes: String
    ) {
        require(quantity in 1..100) { "Quantity must be between 1 and 100." }

        // Deterministic cart item key: grouping by item, portion variant, add-ons set, and instructions
        val sortedAddons = addons.sortedBy { it.id }
        val rawKey = "${item.id}_${variant?.id ?: "none"}_${sortedAddons.joinToString(",") { it.id }}_${notes.trim()}"
        val cartItemId = "cart_${rawKey.hashCode().toUInt().toString(16)}"

        val existingItems = localDataSource.getCartItemsSync(tenantId, branchId, tableId)
        val existing = existingItems.find { it.cartItemId == cartItemId }

        if (existing != null) {
            val newQty = (existing.quantity + quantity).coerceAtMost(100)
            localDataSource.updateCartItemQuantity(tenantId, branchId, tableId, cartItemId, newQty)
        } else {
            val domainCartItem = CartItem(
                cartItemId = cartItemId,
                item = item,
                selectedVariant = variant,
                selectedAddons = sortedAddons,
                quantity = quantity,
                notes = notes.trim()
            )

            val entity = WaiterCartItemEntity(
                tenantId = tenantId,
                branchId = branchId,
                tableId = tableId,
                cartItemId = cartItemId,
                itemId = item.id,
                itemName = item.name,
                quantity = quantity,
                variantId = variant?.id,
                variantName = variant?.name,
                variantPriceCents = variant?.priceCents,
                selectedAddonsJson = domainCartItem.serializeAddonsJson(),
                notes = notes.trim(),
                unitPriceCents = domainCartItem.unitPriceCents,
                station = item.station,
                isVeg = item.isVeg,
                imageUrl = item.imageUrl,
                updatedAt = System.currentTimeMillis()
            )
            localDataSource.saveCartItem(entity)
        }
    }

    override suspend fun updateQuantity(
        tenantId: String,
        branchId: String,
        tableId: String,
        cartItemId: String,
        newQuantity: Int
    ) {
        localDataSource.updateCartItemQuantity(tenantId, branchId, tableId, cartItemId, newQuantity)
    }

    override suspend fun removeCartItem(
        tenantId: String,
        branchId: String,
        tableId: String,
        cartItemId: String
    ) {
        localDataSource.deleteCartItem(tenantId, branchId, tableId, cartItemId)
    }

    override suspend fun clearCart(tenantId: String, branchId: String, tableId: String) {
        localDataSource.clearCart(tenantId, branchId, tableId)
    }

    override suspend fun submitOrder(request: OrderSubmissionRequest): Result<ConfirmedOrderResult> {
        val now = System.currentTimeMillis()

        // 1. Persist initial submission record in Room to record idempotency key & prevent re-submission collisions
        val initialSubmission = WaiterOrderSubmissionEntity(
            tenantId = request.tenantId,
            branchId = request.branchId,
            idempotencyKey = request.idempotencyKey,
            tableId = request.tableId,
            tableNumber = request.tableNumber,
            sessionId = request.sessionId,
            targetOrderId = request.idempotencyKey,
            payloadJson = request.toJsonString(),
            submissionState = "SUBMITTING",
            orderSequence = request.orderSequence,
            isAdditionalOrder = request.isAdditionalOrder,
            createdAt = now,
            updatedAt = now
        )
        localDataSource.saveSubmission(initialSubmission)

        // 2. Dispatch to backend API
        val remoteResult = remoteDataSource.submitOrder(request)

        return remoteResult.fold(
            onSuccess = { confirmed ->
                // 3. Mark submission confirmed and atomically clear local cart for this table
                localDataSource.updateSubmissionOutcome(
                    tenantId = request.tenantId,
                    branchId = request.branchId,
                    idempotencyKey = request.idempotencyKey,
                    state = "SUBMISSION_CONFIRMED",
                    confirmedOrderId = confirmed.orderId,
                    confirmedKotId = confirmed.kotTicketId,
                    error = null
                )
                localDataSource.clearCart(request.tenantId, request.branchId, request.tableId)
                Result.success(confirmed)
            },
            onFailure = { error ->
                val isNetworkOrServerTimeout = error is IOException ||
                    (error is ApiException && (error.statusCode == 0 || error.statusCode in 500..599))

                val state = if (isNetworkOrServerTimeout) "SUBMISSION_PENDING" else "SUBMISSION_FAILED"

                localDataSource.updateSubmissionOutcome(
                    tenantId = request.tenantId,
                    branchId = request.branchId,
                    idempotencyKey = request.idempotencyKey,
                    state = state,
                    confirmedOrderId = null,
                    confirmedKotId = null,
                    error = error.message
                )
                Result.failure(error)
            }
        )
    }

    override suspend fun getPendingSubmission(
        tenantId: String,
        branchId: String,
        idempotencyKey: String
    ): WaiterOrderSubmissionEntity? {
        return localDataSource.getSubmission(tenantId, branchId, idempotencyKey)
    }

    private fun WaiterCartItemEntity.toDomainCartItem(): CartItem {
        val dummyItem = WaiterMenuItem(
            id = itemId,
            tenantId = tenantId,
            branchId = branchId,
            name = itemName,
            description = "",
            categoryId = "",
            categoryName = "",
            priceCents = unitPriceCents,
            discountPriceCents = null,
            imageUrl = imageUrl,
            preparationTimeMinutes = 15,
            isVeg = isVeg,
            isAvailable = true,
            isPublished = true,
            isBestSeller = false,
            isRecommended = false,
            spiceLevel = "none",
            tags = emptyList(),
            station = station,
            preparationMethod = "fresh",
            availableServings = null,
            lowStockThreshold = null,
            autoUnavailable = true,
            showServingsToStaff = true,
            allowRefill = true,
            updatedAt = System.currentTimeMillis()
        )

        val variant = if (!variantId.isNullOrBlank()) {
            WaiterMenuVariant(
                id = variantId,
                tenantId = tenantId,
                itemId = itemId,
                name = variantName ?: variantId,
                priceCents = variantPriceCents ?: unitPriceCents,
                priceOffsetCents = null,
                isAvailable = true
            )
        } else null

        val addons = parseAddonsJson(tenantId, itemId, selectedAddonsJson)

        return CartItem(
            cartItemId = cartItemId,
            item = dummyItem,
            selectedVariant = variant,
            selectedAddons = addons,
            quantity = quantity,
            notes = notes
        )
    }

    private fun parseAddonsJson(tenantId: String, itemId: String, jsonStr: String): List<WaiterMenuAddon> {
        if (jsonStr.isBlank() || jsonStr == "[]") return emptyList()
        val list = mutableListOf<WaiterMenuAddon>()
        try {
            val arr = JSONArray(jsonStr)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    WaiterMenuAddon(
                        id = obj.getString("id"),
                        tenantId = tenantId,
                        itemId = itemId,
                        name = obj.getString("name"),
                        priceCents = obj.getLong("priceCents"),
                        isAvailable = true,
                        isGlobal = true,
                        applicableItems = emptyList()
                    )
                )
            }
        } catch (_: Exception) {}
        return list
    }
}
