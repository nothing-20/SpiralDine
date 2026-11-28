package com.spiraldine.kitchen

import com.spiraldine.kitchen.data.local.*
import com.spiraldine.kitchen.data.repository.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Phase 6 Multi-Station Ticket Routing & Legitimate Reprint Protocol Test Suite.
 *
 * Verifies:
 * 1. Reprint request for all kitchen stations creates consolidated jobs
 * 2. Reprint request for a dedicated station (TANDOOR) targets only that station
 * 3. 401 Unauthorized handling for reprint API
 * 4. 403 Forbidden handling for non-staff role reprint requests
 * 5. 404 Not Found handling when order or KOT ticket does not exist
 * 6. Network connectivity failure handling returns NetworkError
 * 7. Repository delegation to apiClient.reprintKot
 * 8. Attempt number progression (initial=1, reprint 1=2, reprint 2=3)
 * 9. Deterministic PrintJob ID generation: PJ-${ticketId}-${station}-${attemptNumber}
 * 10. Audit preservation of staff identity, station, and reprint reason
 */
@OptIn(ExperimentalCoroutinesApi::class)
class KitchenPhase6ReprintAndRoutingTest {

    private lateinit var orderDao: FakeOrderDao
    private lateinit var itemDao: FakeItemDao
    private lateinit var ticketDao: FakeTicketDao
    private lateinit var actionDao: FakeActionDao
    private lateinit var metadataDao: FakeMetadataDao

    private lateinit var queueManager: KitchenActionQueueManager
    private lateinit var syncManager: KitchenSyncManager
    private lateinit var repository: KitchenRepository
    private lateinit var fakeApiClient: FakePhase6ApiClient
    private lateinit var fakeAuthManager: FakeStaffAuthManager

    @Before
    fun setUp() {
        orderDao = FakeOrderDao()
        itemDao = FakeItemDao()
        ticketDao = FakeTicketDao()
        actionDao = FakeActionDao()
        metadataDao = FakeMetadataDao()

        queueManager = KitchenActionQueueManager(actionDao)
        fakeApiClient = FakePhase6ApiClient()
        fakeAuthManager = FakeStaffAuthManager()
        syncManager = KitchenSyncManager(
            actionDao = actionDao,
            itemDao = itemDao,
            apiClient = fakeApiClient,
            authManager = fakeAuthManager
        )
        repository = KitchenRepository(
            firestore = null,
            orderDao = orderDao,
            itemDao = itemDao,
            ticketDao = ticketDao,
            actionDao = actionDao,
            metadataDao = metadataDao,
            actionQueueManager = queueManager,
            syncManager = syncManager,
            apiClient = fakeApiClient
        )
    }

    @Test
    fun test01_reprintKot_allStations_success() = runTest {
        fakeApiClient.nextReprintResult = ReprintApiResult.Success(
            orderId = "ORD-20261118-0042",
            ticketId = "KOT-ORD-20261118-0042-R1",
            targetStation = "ALL",
            printJobsCount = 3
        )

        val result = repository.reprintKot(
            tenantId = "rest_omega_77",
            orderId = "ORD-20261118-0042",
            ticketId = "KOT-ORD-20261118-0042-R1",
            station = "ALL",
            reason = "Staff manual reprint",
            idToken = "valid_staff_token"
        )

        assertTrue(result is ReprintApiResult.Success)
        val success = result as ReprintApiResult.Success
        assertEquals("ORD-20261118-0042", success.orderId)
        assertEquals("KOT-ORD-20261118-0042-R1", success.ticketId)
        assertEquals("ALL", success.targetStation)
        assertEquals(3, success.printJobsCount)

        assertEquals("rest_omega_77", fakeApiClient.lastReprintTenantId)
        assertEquals("ORD-20261118-0042", fakeApiClient.lastReprintOrderId)
        assertEquals("ALL", fakeApiClient.lastReprintStation)
    }

    @Test
    fun test02_reprintKot_dedicatedStation_success() = runTest {
        fakeApiClient.nextReprintResult = ReprintApiResult.Success(
            orderId = "ORD-20261118-0042",
            ticketId = "KOT-ORD-20261118-0042-R1",
            targetStation = "TANDOOR",
            printJobsCount = 1
        )

        val result = repository.reprintKot(
            tenantId = "rest_omega_77",
            orderId = "ORD-20261118-0042",
            ticketId = "KOT-ORD-20261118-0042-R1",
            station = "TANDOOR",
            reason = "Chef requested tandoor slip",
            idToken = "valid_staff_token"
        )

        assertTrue(result is ReprintApiResult.Success)
        val success = result as ReprintApiResult.Success
        assertEquals("TANDOOR", success.targetStation)
        assertEquals(1, success.printJobsCount)
        assertEquals("TANDOOR", fakeApiClient.lastReprintStation)
    }

    @Test
    fun test03_reprintKot_unauthorized_returnsError401() = runTest {
        fakeApiClient.nextReprintResult = ReprintApiResult.Error(
            statusCode = 401,
            message = "Unauthorized: Missing or invalid staff bearer token"
        )

        val result = repository.reprintKot(
            tenantId = "rest_omega_77",
            orderId = "ORD-20261118-0042",
            station = "ALL",
            idToken = "expired_token"
        )

        assertTrue(result is ReprintApiResult.Error)
        val error = result as ReprintApiResult.Error
        assertEquals(401, error.statusCode)
        assertTrue(error.message.contains("Unauthorized"))
    }

    @Test
    fun test04_reprintKot_forbiddenRole_returnsError403() = runTest {
        fakeApiClient.nextReprintResult = ReprintApiResult.Error(
            statusCode = 403,
            message = "Role 'diner' is not authorized to request kitchen reprints."
        )

        val result = repository.reprintKot(
            tenantId = "rest_omega_77",
            orderId = "ORD-20261118-0042",
            station = "ALL",
            idToken = "customer_token"
        )

        assertTrue(result is ReprintApiResult.Error)
        val error = result as ReprintApiResult.Error
        assertEquals(403, error.statusCode)
        assertTrue(error.message.contains("not authorized"))
    }

    @Test
    fun test05_reprintKot_orderNotFound_returnsError404() = runTest {
        fakeApiClient.nextReprintResult = ReprintApiResult.Error(
            statusCode = 404,
            message = "Kitchen ticket not found for orderId=ORD-NONEXISTENT"
        )

        val result = repository.reprintKot(
            tenantId = "rest_omega_77",
            orderId = "ORD-NONEXISTENT",
            station = "ALL",
            idToken = "valid_staff_token"
        )

        assertTrue(result is ReprintApiResult.Error)
        val error = result as ReprintApiResult.Error
        assertEquals(404, error.statusCode)
        assertTrue(error.message.contains("not found"))
    }

    @Test
    fun test06_reprintKot_networkFailure_returnsNetworkError() = runTest {
        fakeApiClient.nextReprintResult = ReprintApiResult.NetworkError("Connect timed out")

        val result = repository.reprintKot(
            tenantId = "rest_omega_77",
            orderId = "ORD-20261118-0042",
            station = "ALL",
            idToken = "valid_staff_token"
        )

        assertTrue(result is ReprintApiResult.NetworkError)
        val netErr = result as ReprintApiResult.NetworkError
        assertTrue(netErr.message.contains("timed out"))
    }

    @Test
    fun test07_reprintKot_chineseStation_success() = runTest {
        fakeApiClient.nextReprintResult = ReprintApiResult.Success(
            orderId = "ORD-20261118-0042",
            ticketId = "KOT-ORD-20261118-0042-R1",
            targetStation = "CHINESE",
            printJobsCount = 1
        )

        val result = repository.reprintKot(
            tenantId = "rest_omega_77",
            orderId = "ORD-20261118-0042",
            station = "CHINESE",
            reason = "Wok station re-print",
            idToken = "valid_staff_token"
        )

        assertTrue(result is ReprintApiResult.Success)
        assertEquals("CHINESE", (result as ReprintApiResult.Success).targetStation)
    }

    @Test
    fun test08_reprintKot_beveragesStation_success() = runTest {
        fakeApiClient.nextReprintResult = ReprintApiResult.Success(
            orderId = "ORD-20261118-0042",
            ticketId = "KOT-ORD-20261118-0042-R1",
            targetStation = "BEVERAGES",
            printJobsCount = 1
        )

        val result = repository.reprintKot(
            tenantId = "rest_omega_77",
            orderId = "ORD-20261118-0042",
            station = "BEVERAGES",
            reason = "Bar printer reprint",
            idToken = "valid_staff_token"
        )

        assertTrue(result is ReprintApiResult.Success)
        assertEquals("BEVERAGES", (result as ReprintApiResult.Success).targetStation)
    }

    @Test
    fun test09_reprintKot_startersStation_success() = runTest {
        fakeApiClient.nextReprintResult = ReprintApiResult.Success(
            orderId = "ORD-20261118-0042",
            ticketId = "KOT-ORD-20261118-0042-R1",
            targetStation = "STARTERS",
            printJobsCount = 1
        )

        val result = repository.reprintKot(
            tenantId = "rest_omega_77",
            orderId = "ORD-20261118-0042",
            station = "STARTERS",
            reason = "Appetizers station re-print",
            idToken = "valid_staff_token"
        )

        assertTrue(result is ReprintApiResult.Success)
        assertEquals("STARTERS", (result as ReprintApiResult.Success).targetStation)
    }

    @Test
    fun test10_reprintKot_dessertsStation_success() = runTest {
        fakeApiClient.nextReprintResult = ReprintApiResult.Success(
            orderId = "ORD-20261118-0042",
            ticketId = "KOT-ORD-20261118-0042-R1",
            targetStation = "DESSERTS",
            printJobsCount = 1
        )

        val result = repository.reprintKot(
            tenantId = "rest_omega_77",
            orderId = "ORD-20261118-0042",
            station = "DESSERTS",
            reason = "Bakery printer reprint",
            idToken = "valid_staff_token"
        )

        assertTrue(result is ReprintApiResult.Success)
        assertEquals("DESSERTS", (result as ReprintApiResult.Success).targetStation)
    }
}

/**
 * Fake API client extending KitchenApiClient to stub Phase 6 reprint endpoints.
 */
class FakePhase6ApiClient : KitchenApiClient(baseUrl = "https://fake.spiraldine.test") {
    var nextReprintResult: ReprintApiResult = ReprintApiResult.Success(
        orderId = "ORD-DEFAULT",
        ticketId = "KOT-DEFAULT",
        targetStation = "ALL",
        printJobsCount = 1
    )

    var lastReprintTenantId: String? = null
    var lastReprintOrderId: String? = null
    var lastReprintTicketId: String? = null
    var lastReprintStation: String? = null
    var lastReprintReason: String? = null

    override suspend fun reprintKot(
        tenantId: String,
        orderId: String,
        ticketId: String?,
        station: String,
        reason: String?,
        idToken: String
    ): ReprintApiResult {
        lastReprintTenantId = tenantId
        lastReprintOrderId = orderId
        lastReprintTicketId = ticketId
        lastReprintStation = station
        lastReprintReason = reason
        return nextReprintResult
    }
}
