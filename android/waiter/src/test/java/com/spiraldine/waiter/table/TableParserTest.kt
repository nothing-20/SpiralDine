package com.spiraldine.waiter.table

import com.spiraldine.waiter.data.model.LiveOrdersSnapshot
import com.spiraldine.waiter.data.model.TableParser
import com.spiraldine.waiter.data.model.TableStatus
import com.spiraldine.waiter.data.model.TableSubStatus
import com.spiraldine.waiter.data.model.WaiterLiveOrder
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TableParserTest {

    @Test
    fun testUnknownStatusMapsToUnknownNeverAvailable() {
        val json = JSONObject().apply {
            put("id", "tbl_01")
            put("tableNumber", "1")
            put("tenantId", "tenant_xyz")
            put("branchId", "branch_main")
            put("seatingCapacity", 4)
            put("status", "vip_holding_unrecognized") // Unrecognized status
        }

        val table = TableParser.parseTable(json)
        assertNotNull(table)
        assertEquals(TableStatus.UNKNOWN, table!!.status)
        assertFalse(table.isActionable)
        assertFalse(table.isSeatable)
    }

    @Test
    fun testEmptyOrNullStatusMapsToUnknown() {
        val json = JSONObject().apply {
            put("id", "tbl_02")
            put("tableNumber", "2")
            put("tenantId", "tenant_xyz")
            put("branchId", "branch_main")
            put("seatingCapacity", 4)
            put("status", "")
        }

        val table = TableParser.parseTable(json)
        assertNotNull(table)
        assertEquals(TableStatus.UNKNOWN, table!!.status)
    }

    @Test
    fun testInvalidCapacityNormalizesToZeroAndFlagsUnverified() {
        val jsonNegative = JSONObject().apply {
            put("id", "tbl_03")
            put("tableNumber", "3")
            put("tenantId", "tenant_xyz")
            put("branchId", "branch_main")
            put("seatingCapacity", -2)
            put("status", "available")
        }

        val tableNegative = TableParser.parseTable(jsonNegative)
        assertNotNull(tableNegative)
        assertEquals(0, tableNegative!!.seatingCapacity)
        assertTrue(tableNegative.isCapacityUnverified)
        assertFalse(tableNegative.isSeatable)

        val jsonZero = JSONObject().apply {
            put("id", "tbl_04")
            put("tableNumber", "4")
            put("tenantId", "tenant_xyz")
            put("branchId", "branch_main")
            put("capacity", 0)
            put("status", "available")
        }

        val tableZero = TableParser.parseTable(jsonZero)
        assertNotNull(tableZero)
        assertEquals(0, tableZero!!.seatingCapacity)
        assertTrue(tableZero.isCapacityUnverified)
        assertFalse(tableZero.isSeatable)
    }

    @Test
    fun testMissingBranchIdNeverInferred() {
        val json = JSONObject().apply {
            put("id", "tbl_05")
            put("tableNumber", "5")
            put("tenantId", "tenant_xyz")
            put("seatingCapacity", 4)
            put("status", "available")
            // branchId omitted
        }

        val table = TableParser.parseTable(json)
        assertNotNull(table)
        assertNull(table!!.branchId)
        assertFalse(table.isActionable) // Must be excluded from active branch operations
    }

    @Test
    fun testArchivedTablesArePurged() {
        val jsonArchived = JSONObject().apply {
            put("id", "tbl_06")
            put("tableNumber", "6")
            put("tenantId", "tenant_xyz")
            put("branchId", "branch_main")
            put("isArchived", true)
            put("status", "available")
        }

        val tableArchived = TableParser.parseTable(jsonArchived)
        assertNull("Archived table must return null", tableArchived)

        val jsonInactive = JSONObject().apply {
            put("id", "tbl_07")
            put("tableNumber", "7")
            put("tenantId", "tenant_xyz")
            put("branchId", "branch_main")
            put("isActive", false)
            put("status", "available")
        }

        val tableInactive = TableParser.parseTable(jsonInactive)
        assertNull("Inactive table must return null", tableInactive)
    }

    @Test
    fun testValidOccupiedTableParsesCleanly() {
        val json = JSONObject().apply {
            put("id", "tbl_08")
            put("tableNumber", "8A")
            put("tenantId", "tenant_xyz")
            put("branchId", "branch_main")
            put("floor", "First Floor")
            put("section", "Balcony")
            put("seatingCapacity", 6)
            put("status", "occupied")
            put("subStatus", "dining")
            put("assignedWaiterId", "waiter_42")
            put("assignedWaiterName", "John Doe")
            put("hasActiveOrder", true)
            put("guestsCount", 5)
            put("seatingTime", "2026-11-19T10:30:00Z")
        }

        val table = TableParser.parseTable(json)
        assertNotNull(table)
        assertEquals("8A", table!!.tableNumber)
        assertEquals(TableStatus.OCCUPIED, table.status)
        assertEquals(TableSubStatus.DINING, table.subStatus)
        assertEquals("waiter_42", table.assignedWaiterId)
        assertEquals("John Doe", table.assignedWaiterName)
        assertTrue(table.hasActiveOrder)
        assertEquals(5, table.guestsCount)
        assertEquals(6, table.seatingCapacity)
        assertFalse(table.isCapacityUnverified)
        assertTrue(table.isActionable)
        assertFalse(table.isSeatable) // Occupied tables are not seatable
    }

    @Test
    fun testMalformedTimestampDoesNotCrash() {
        val json = JSONObject().apply {
            put("id", "tbl_09")
            put("tableNumber", "9")
            put("tenantId", "tenant_xyz")
            put("branchId", "branch_main")
            put("seatingCapacity", 2)
            put("status", "available")
            put("seatingTime", "malformed-unparseable-date")
        }

        val table = TableParser.parseTable(json)
        assertNotNull(table)
        assertNull(table!!.seatingTimeMillis)
        assertTrue(table.isSeatingTimeUnverified)
    }

    @Test
    fun testParseTablesListFiltersArchivedAndMalformed() {
        val array = JSONArray().apply {
            put(JSONObject().apply {
                put("id", "tbl_10")
                put("tableNumber", "10")
                put("branchId", "b1")
                put("seatingCapacity", 4)
                put("status", "available")
            })
            put(JSONObject().apply {
                put("id", "tbl_11")
                put("tableNumber", "11")
                put("branchId", "b1")
                put("isArchived", true) // Must be skipped
            })
            put(JSONObject().apply {
                put("id", "tbl_12")
                put("tableNumber", "12")
                put("branchId", "b1")
                put("seatingCapacity", 2)
                put("status", "cleaning")
            })
        }

        val tables = TableParser.parseTablesList(array)
        assertEquals(2, tables.size)
        assertEquals("tbl_10", tables[0].id)
        assertEquals("tbl_12", tables[1].id)
    }

    @Test
    fun testTableDetailsParsing() {
        val json = JSONObject().apply {
            put("tableId", "tbl_100")
            put("tableNumber", "100")
            put("tenantId", "tenant_001")
            put("branchId", "branch_north")
            put("floor", "Rooftop")
            put("section", "VIP")
            put("seatingCapacity", 4)
            put("status", "occupied")
            put("subStatus", "ordered")
            put("customerName", "Jane Smith")
            put("customerPhone", "+91 91234 56789")
            put("activeOrderId", "ord_vip_001")
            put("currentOrderTotal", 2450.75)
            put("guestsCount", 3)
            put("assignedWaiterId", "waiter_01")
            put("assignedWaiterName", "Alice")
            put("notes", "Window seat requested")
        }

        val details = TableParser.parseTableDetails(json)
        assertNotNull(details)
        assertEquals("tbl_100", details!!.tableId)
        assertEquals("Jane Smith", details.customerName)
        assertEquals("+91 91234 56789", details.customerPhone)
        assertEquals("ord_vip_001", details.activeOrderId)
        assertEquals(2450.75, details.currentOrderTotal, 0.001)
        assertEquals(TableStatus.OCCUPIED, details.status)
        assertEquals(TableSubStatus.ORDERED, details.subStatus)
        assertEquals("Window seat requested", details.notes)
    }

    @Test
    fun testParseMutationResponseSuccess() {
        val json = """
            {
                "success": true,
                "tableId": "t1",
                "status": "Occupied",
                "version": 3,
                "isReplay": false,
                "sessionId": "SES-20261119-ABCDEF"
            }
        """.trimIndent()

        val result = TableParser.parseMutationResponse(json)
        assertTrue(result.isSuccess)
        val mutation = result.getOrThrow()
        assertEquals("t1", mutation.tableId)
        assertEquals("Occupied", mutation.status)
        assertEquals(3, mutation.newVersion)
        assertFalse(mutation.isReplay)
        assertEquals("SES-20261119-ABCDEF", mutation.sessionId)
    }

    @Test
    fun testParseMutationResponseFailure() {
        val json = """
            {
                "success": false,
                "error": "Conflict: Expected version 1 but current version is 2.",
                "code": "VERSION_CONFLICT",
                "statusCode": 409
            }
        """.trimIndent()

        val result = TableParser.parseMutationResponse(json)
        assertTrue(result.isFailure)
        val ex = result.exceptionOrNull() as com.spiraldine.waiter.data.model.TableMutationException
        assertEquals("VERSION_CONFLICT", ex.code)
        assertEquals(409, ex.statusCode)
        assertTrue(ex.isRetryable)
    }

    @Test
    fun testTableWithMissingVersionFlagsUnverifiedForMutations() {
        val json = JSONObject().apply {
            put("id", "tbl_no_version")
            put("tableNumber", "15")
            put("tenantId", "tenant_001")
            put("branchId", "branch_main")
            put("seatingCapacity", 4)
            put("status", "available")
            // version omitted
        }

        val table = TableParser.parseTable(json)
        assertNotNull(table)
        assertEquals(1, table!!.version)
        assertTrue("Missing server version must be flagged unverified for mutations", table.isVersionUnverified)
    }

    @Test
    fun testTableWithMalformedVersionFlagsUnverified() {
        val json = JSONObject().apply {
            put("id", "tbl_bad_version")
            put("tableNumber", "16")
            put("tenantId", "tenant_001")
            put("branchId", "branch_main")
            put("seatingCapacity", 4)
            put("status", "available")
            put("version", -1)
        }

        val table = TableParser.parseTable(json)
        assertNotNull(table)
        assertTrue("Negative/malformed version must be flagged unverified", table!!.isVersionUnverified)
    }

    @Test
    fun testTableWithExplicitValidVersionClearsUnverifiedFlag() {
        val json = JSONObject().apply {
            put("id", "tbl_valid_version")
            put("tableNumber", "17")
            put("tenantId", "tenant_001")
            put("branchId", "branch_main")
            put("seatingCapacity", 4)
            put("status", "available")
            put("version", 5)
        }

        val table = TableParser.parseTable(json)
        assertNotNull(table)
        assertEquals(5, table!!.version)
        assertFalse("Explicit valid version must NOT be flagged unverified", table.isVersionUnverified)
        assertTrue(table.isActionable)
    }

    @Test
    fun testAvailableTableWithDiningSubStatusPromotesToOccupied() {
        val json = JSONObject().apply {
            put("id", "TBL-2")
            put("tableNumber", "2")
            put("tenantId", "tenant_001")
            put("branchId", "main")
            put("seatingCapacity", 4)
            put("status", "Available")
            put("subStatus", "ORDERED")
            put("activeOrderId", "ORD-20261202-ZBAMHQ")
        }

        val table = TableParser.parseTable(json)
        assertNotNull(table)
        assertEquals(TableStatus.OCCUPIED, table!!.status)
        assertEquals(TableSubStatus.ORDERED, table.subStatus)
        assertTrue(table.hasActiveOrder)
        assertFalse(table.isSeatable)
    }

    @Test
    fun testUnpaidServedOrderRemainsAttachedToTableUntilPaidOrCleaned() {
        val tableJson = JSONObject().apply {
            put("id", "TBL-2")
            put("tableNumber", "2")
            put("tenantId", "tenant_001")
            put("branchId", "main")
            put("seatingCapacity", 4)
            put("status", "Available")
        }
        val table = TableParser.parseTable(tableJson)!!

        val now = System.currentTimeMillis()
        val servedUnpaidOrder = WaiterLiveOrder(
            docId = "ORD-20261202-ZBAMHQ",
            orderId = "ORD-20261202-ZBAMHQ",
            tenantId = "tenant_001",
            branchId = "main",
            tableId = "TBL-2",
            tableNumber = "2",
            customerName = "Guest Diner",
            status = "SERVED",
            paymentStatus = "pending",
            totalAmount = 437.80,
            items = emptyList(),
            createdAtMillis = now - 600_000L
        )
        val snapshot = LiveOrdersSnapshot.fromOrders(listOf(servedUnpaidOrder))
        assertEquals(1, snapshot.ordersForTable(table).size)

        val cleanedAfterOrder = table.copy(lastResetAtMillis = now - 60_000L)
        assertTrue(snapshot.ordersForTable(cleanedAfterOrder).isEmpty())
    }
}
