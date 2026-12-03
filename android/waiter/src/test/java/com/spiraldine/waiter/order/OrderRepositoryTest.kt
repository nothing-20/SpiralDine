package com.spiraldine.waiter.order

import com.spiraldine.waiter.data.datasource.WaiterOrderLocalDataSource
import com.spiraldine.waiter.data.datasource.WaiterOrderRemoteDataSource
import com.spiraldine.waiter.data.local.dao.WaiterOrderDao
import com.spiraldine.waiter.data.local.entity.WaiterCartItemEntity
import com.spiraldine.waiter.data.local.entity.WaiterOrderSubmissionEntity
import com.spiraldine.waiter.data.model.*
import com.spiraldine.waiter.data.repository.WaiterOrderRepositoryImpl
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

class FakeOrderDao : WaiterOrderDao {
    val cartItems = mutableListOf<WaiterCartItemEntity>()
    val submissions = mutableListOf<WaiterOrderSubmissionEntity>()

    override fun getCartItems(tenantId: String, branchId: String, tableId: String): Flow<List<WaiterCartItemEntity>> {
        return flowOf(cartItems.filter { it.tenantId == tenantId && it.branchId == branchId && it.tableId == tableId })
    }

    override suspend fun getCartItemsSync(tenantId: String, branchId: String, tableId: String): List<WaiterCartItemEntity> {
        return cartItems.filter { it.tenantId == tenantId && it.branchId == branchId && it.tableId == tableId }
    }

    override suspend fun insertOrUpdateCartItem(item: WaiterCartItemEntity) {
        cartItems.removeAll { it.tenantId == item.tenantId && it.branchId == item.branchId && it.tableId == item.tableId && it.cartItemId == item.cartItemId }
        cartItems.add(item)
    }

    override suspend fun insertCartItems(items: List<WaiterCartItemEntity>) {
        items.forEach { insertOrUpdateCartItem(it) }
    }

    override suspend fun updateCartItemQuantity(tenantId: String, branchId: String, tableId: String, cartItemId: String, newQuantity: Int, updatedAt: Long) {
        val idx = cartItems.indexOfFirst { it.tenantId == tenantId && it.branchId == branchId && it.tableId == tableId && it.cartItemId == cartItemId }
        if (idx != -1) {
            val old = cartItems[idx]
            cartItems[idx] = old.copy(quantity = newQuantity, updatedAt = updatedAt)
        }
    }

    override suspend fun deleteCartItem(tenantId: String, branchId: String, tableId: String, cartItemId: String) {
        cartItems.removeAll { it.tenantId == tenantId && it.branchId == branchId && it.tableId == tableId && it.cartItemId == cartItemId }
    }

    override suspend fun clearCart(tenantId: String, branchId: String, tableId: String) {
        cartItems.removeAll { it.tenantId == tenantId && it.branchId == branchId && it.tableId == tableId }
    }

    override suspend fun clearAllCartItemsByTenant(tenantId: String) {
        cartItems.removeAll { it.tenantId == tenantId }
    }

    override suspend fun clearAllCartItems() {
        cartItems.clear()
    }

    override suspend fun getSubmission(tenantId: String, branchId: String, idempotencyKey: String): WaiterOrderSubmissionEntity? {
        return submissions.find { it.tenantId == tenantId && it.branchId == branchId && it.idempotencyKey == idempotencyKey }
    }

    override suspend fun getSubmissionsForTable(tenantId: String, branchId: String, tableId: String): List<WaiterOrderSubmissionEntity> {
        return submissions.filter { it.tenantId == tenantId && it.branchId == branchId && it.tableId == tableId }
    }

    override suspend fun insertOrUpdateSubmission(submission: WaiterOrderSubmissionEntity) {
        submissions.removeAll { it.tenantId == submission.tenantId && it.branchId == submission.branchId && it.idempotencyKey == submission.idempotencyKey }
        submissions.add(submission)
    }

    override suspend fun updateSubmissionOutcome(
        tenantId: String,
        branchId: String,
        idempotencyKey: String,
        state: String,
        confirmedOrderId: String?,
        confirmedKotId: String?,
        error: String?,
        updatedAt: Long
    ) {
        val idx = submissions.indexOfFirst { it.tenantId == tenantId && it.branchId == branchId && it.idempotencyKey == idempotencyKey }
        if (idx != -1) {
            val old = submissions[idx]
            submissions[idx] = old.copy(
                submissionState = state,
                confirmedOrderId = confirmedOrderId,
                confirmedKotId = confirmedKotId,
                errorMessage = error,
                updatedAt = updatedAt
            )
        }
    }

    override suspend fun clearAllSubmissionsByTenant(tenantId: String) {
        submissions.removeAll { it.tenantId == tenantId }
    }

    override suspend fun clearAllSubmissions() {
        submissions.clear()
    }
}

class FakeRemoteDataSource : WaiterOrderRemoteDataSource() {
    var responseResult: Result<ConfirmedOrderResult> = Result.success(
        ConfirmedOrderResult(
            orderId = "ORD-TEST-001",
            primaryOrderId = "ORD-TEST-001",
            sessionId = "SES-TEST-100",
            kotTicketId = "KOT-TEST-R1",
            tableNumber = "10",
            totalCents = 70000L,
            status = "NEW"
        )
    )

    override suspend fun submitOrder(request: OrderSubmissionRequest): Result<ConfirmedOrderResult> {
        return responseResult
    }
}

class OrderRepositoryTest {

    private lateinit var fakeDao: FakeOrderDao
    private lateinit var fakeRemote: FakeRemoteDataSource
    private lateinit var repository: WaiterOrderRepositoryImpl

    private val testItem = WaiterMenuItem(
        id = "item_biryani",
        tenantId = "rest_001",
        branchId = "branch_001",
        name = "Hyderabadi Dum Biryani",
        description = "Spicy lamb and rice",
        categoryId = "cat_mains",
        categoryName = "Main Course",
        priceCents = 35000L,
        discountPriceCents = null,
        imageUrl = null,
        preparationTimeMinutes = 20,
        isVeg = false,
        isAvailable = true,
        isPublished = true,
        isBestSeller = true,
        isRecommended = true,
        spiceLevel = "spicy",
        tags = emptyList(),
        station = "hot_kitchen",
        preparationMethod = "fresh",
        availableServings = null,
        lowStockThreshold = null,
        autoUnavailable = true,
        showServingsToStaff = true,
        allowRefill = true,
        updatedAt = System.currentTimeMillis()
    )

    private val testVariant = WaiterMenuVariant(
        id = "var_half",
        tenantId = "rest_001",
        itemId = "item_biryani",
        name = "Half Portion",
        priceCents = 20000L,
        priceOffsetCents = null,
        isAvailable = true
    )

    @Before
    fun setup() {
        fakeDao = FakeOrderDao()
        fakeRemote = FakeRemoteDataSource()
        val localDataSource = WaiterOrderLocalDataSource(fakeDao)
        repository = WaiterOrderRepositoryImpl(localDataSource, fakeRemote)
    }

    @Test
    fun testAddItemToCart() = runBlocking {
        repository.addItemToCart(
            tenantId = "rest_001",
            branchId = "branch_001",
            tableId = "tbl_10",
            item = testItem,
            quantity = 2
        )

        val cart = repository.getCartSync("rest_001", "branch_001", "tbl_10", "10", "SES-100")
        assertEquals(1, cart.items.size)
        assertEquals(2, cart.totalCount)
        assertEquals(70000L, cart.estimatedSubtotalCents)
    }

    @Test
    fun testAddingSameItemIncrementsQuantity() = runBlocking {
        repository.addItemToCart(
            tenantId = "rest_001",
            branchId = "branch_001",
            tableId = "tbl_10",
            item = testItem,
            quantity = 2
        )

        repository.addItemToCart(
            tenantId = "rest_001",
            branchId = "branch_001",
            tableId = "tbl_10",
            item = testItem,
            quantity = 3
        )

        val cart = repository.getCartSync("rest_001", "branch_001", "tbl_10", "10", "SES-100")
        assertEquals(1, cart.items.size)
        assertEquals(5, cart.totalCount)
        assertEquals(175000L, cart.estimatedSubtotalCents)
    }

    @Test
    fun testAddingWithDifferentVariantCreatesSeparateLine() = runBlocking {
        repository.addItemToCart(
            tenantId = "rest_001",
            branchId = "branch_001",
            tableId = "tbl_10",
            item = testItem,
            quantity = 1
        )

        repository.addItemToCart(
            tenantId = "rest_001",
            branchId = "branch_001",
            tableId = "tbl_10",
            item = testItem,
            variant = testVariant,
            quantity = 1
        )

        val cart = repository.getCartSync("rest_001", "branch_001", "tbl_10", "10", "SES-100")
        assertEquals(2, cart.items.size)
        assertEquals(2, cart.totalCount)
        assertEquals(55000L, cart.estimatedSubtotalCents)
    }

    @Test
    fun testSubmitOrderSuccessClearsCartAndConfirms() = runBlocking {
        repository.addItemToCart(
            tenantId = "rest_001",
            branchId = "branch_001",
            tableId = "tbl_10",
            item = testItem,
            quantity = 2
        )

        val request = OrderSubmissionRequest(
            tenantId = "rest_001",
            branchId = "branch_001",
            tableId = "tbl_10",
            tableNumber = "10",
            tableName = "Table 10",
            sessionId = "SES-100",
            idempotencyKey = "IDEMP-TEST-SUCCESS",
            items = listOf(OrderItemSubmissionRequest(itemId = testItem.id, orderItemId = "it_1", count = 2))
        )

        val result = repository.submitOrder(request)
        assertTrue(result.isSuccess)
        val confirmed = result.getOrThrow()
        assertEquals("ORD-TEST-001", confirmed.orderId)

        // Cart must be atomically cleared
        val cartAfter = repository.getCartSync("rest_001", "branch_001", "tbl_10", "10", "SES-100")
        assertTrue(cartAfter.isEmpty)

        // Local submission record must be confirmed
        val submission = repository.getPendingSubmission("rest_001", "branch_001", "IDEMP-TEST-SUCCESS")
        assertNotNull(submission)
        assertEquals("SUBMISSION_CONFIRMED", submission?.submissionState)
        assertEquals("ORD-TEST-001", submission?.confirmedOrderId)
    }

    @Test
    fun testSubmitOrderNetworkFailureMarksPendingAndPreservesCart() = runBlocking {
        repository.addItemToCart(
            tenantId = "rest_001",
            branchId = "branch_001",
            tableId = "tbl_10",
            item = testItem,
            quantity = 2
        )

        fakeRemote.responseResult = Result.failure(IOException("Network unreachable"))

        val request = OrderSubmissionRequest(
            tenantId = "rest_001",
            branchId = "branch_001",
            tableId = "tbl_10",
            tableNumber = "10",
            tableName = "Table 10",
            sessionId = "SES-100",
            idempotencyKey = "IDEMP-TEST-FAIL",
            items = listOf(OrderItemSubmissionRequest(itemId = testItem.id, orderItemId = "it_1", count = 2))
        )

        val result = repository.submitOrder(request)
        assertTrue(result.isFailure)

        // Cart must NOT be cleared on failure
        val cartAfter = repository.getCartSync("rest_001", "branch_001", "tbl_10", "10", "SES-100")
        assertEquals(1, cartAfter.items.size)
        assertEquals(2, cartAfter.totalCount)

        // Local submission record must be marked pending for safe retry
        val submission = repository.getPendingSubmission("rest_001", "branch_001", "IDEMP-TEST-FAIL")
        assertNotNull(submission)
        assertEquals("SUBMISSION_PENDING", submission?.submissionState)
    }
}
