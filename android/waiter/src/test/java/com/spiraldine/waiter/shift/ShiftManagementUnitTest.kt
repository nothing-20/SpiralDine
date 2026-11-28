package com.spiraldine.waiter.shift

import com.spiraldine.waiter.data.local.entity.WaiterHandoverEntity
import com.spiraldine.waiter.data.local.entity.WaiterShiftEntity
import com.spiraldine.waiter.data.model.ClosingRequestStatus
import com.spiraldine.waiter.data.model.ShiftBreak
import com.spiraldine.waiter.data.model.ShiftClosingReport
import com.spiraldine.waiter.data.model.ShiftClosingRequest
import com.spiraldine.waiter.data.model.ShiftColleague
import com.spiraldine.waiter.data.model.ShiftStatus
import com.spiraldine.waiter.data.model.TableHandoverItem
import com.spiraldine.waiter.data.model.TableStatus
import com.spiraldine.waiter.data.model.WaiterShift
import com.spiraldine.waiter.data.model.WaiterTable
import com.spiraldine.waiter.ui.shift.ShiftUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

class ShiftManagementUnitTest {

    @Test
    fun testShiftStatusMapping() {
        assertEquals(ShiftStatus.OPEN, ShiftStatus.fromString("OPEN"))
        assertEquals(ShiftStatus.OPEN, ShiftStatus.fromString("open"))
        assertEquals(ShiftStatus.ON_BREAK, ShiftStatus.fromString("ON_BREAK"))
        assertEquals(ShiftStatus.ON_BREAK, ShiftStatus.fromString("BREAK"))
        assertEquals(ShiftStatus.CLOSED, ShiftStatus.fromString("CLOSED"))
        assertEquals(ShiftStatus.CLOSED, ShiftStatus.fromString("ENDED"))
        assertEquals(ShiftStatus.OPEN, ShiftStatus.fromString("UNKNOWN_FALLBACK"))
    }

    @Test
    fun testClosingRequestStatusMapping() {
        assertEquals(ClosingRequestStatus.PENDING, ClosingRequestStatus.fromString("pending"))
        assertEquals(ClosingRequestStatus.APPROVED, ClosingRequestStatus.fromString("approved"))
        assertEquals(ClosingRequestStatus.REJECTED, ClosingRequestStatus.fromString("rejected"))
        assertEquals(ClosingRequestStatus.CLOSED, ClosingRequestStatus.fromString("closed"))
        assertEquals(ClosingRequestStatus.PENDING, ClosingRequestStatus.fromString("any_unknown"))
    }

    @Test
    fun testShiftBreakSerialization() {
        val breaks = listOf(
            ShiftBreak(startTime = "2026-11-28T12:00:00.000Z", endTime = "2026-11-28T12:30:00.000Z"),
            ShiftBreak(startTime = "2026-11-28T16:00:00.000Z", endTime = null)
        )
        val jsonStr = ShiftBreak.serializeList(breaks)
        assertNotNull(jsonStr)
        assertTrue(jsonStr.contains("2026-11-28T12:00:00.000Z"))

        val parsed = ShiftBreak.parseList(jsonStr)
        assertEquals(2, parsed.size)
        assertEquals("2026-11-28T12:00:00.000Z", parsed[0].startTime)
        assertEquals("2026-11-28T12:30:00.000Z", parsed[0].endTime)
        assertEquals("2026-11-28T16:00:00.000Z", parsed[1].startTime)
        assertNull(parsed[1].endTime)
    }

    @Test
    fun testTableHandoverSerialization() {
        val tableIds = listOf("tbl_101", "tbl_102", "tbl_103")
        val serialized = TableHandoverItem.serializeStringList(tableIds)
        val deserialized = TableHandoverItem.parseStringList(serialized)

        assertEquals(3, deserialized.size)
        assertEquals("tbl_101", deserialized[0])
        assertEquals("tbl_102", deserialized[1])
        assertEquals("tbl_103", deserialized[2])
    }

    @Test
    fun testWaiterShiftEntityRoundTrip() {
        val original = WaiterShift(
            shiftId = "shift_abc",
            tenantId = "tenant_test",
            branchId = "branch_main",
            staffId = "staff_alice",
            staffName = "Alice Waiter",
            role = "waiter",
            status = ShiftStatus.ON_BREAK,
            startTime = "2026-11-28T09:00:00.000Z",
            endTime = null,
            breaks = listOf(
                ShiftBreak(startTime = "2026-11-28T12:00:00.000Z", endTime = "2026-11-28T12:30:00.000Z")
            ),
            updatedAt = 1700000000000L
        )

        val entity = WaiterShiftEntity.fromDomain(original)
        assertEquals("tenant_test", entity.tenantId)
        assertEquals("shift_abc", entity.shiftId)
        assertEquals("ON_BREAK", entity.status)

        val domain = entity.toDomain()
        assertEquals(original.shiftId, domain.shiftId)
        assertEquals(original.staffId, domain.staffId)
        assertEquals(original.status, domain.status)
        assertEquals(1, domain.breaks.size)
        assertEquals("2026-11-28T12:00:00.000Z", domain.breaks[0].startTime)
        assertEquals("2026-11-28T12:30:00.000Z", domain.breaks[0].endTime)
    }

    @Test
    fun testWaiterHandoverEntityRoundTrip() {
        val original = TableHandoverItem(
            handoverId = "h_123",
            handoverBy = "staff_alice",
            handoverByName = "Alice",
            handoverTo = "staff_bob",
            handoverToName = "Bob",
            handoverTime = "2026-11-28T14:00:00.000Z",
            status = "Pending",
            tablesCount = 2,
            ordersCount = 1,
            tableIds = listOf("tbl_1", "tbl_2"),
            handoverReason = "End of morning shift"
        )

        val entity = WaiterHandoverEntity.fromDomain(original, "tenant_test", "branch_main")
        assertEquals("tenant_test", entity.tenantId)
        assertEquals("branch_main", entity.branchId)
        assertEquals("h_123", entity.handoverId)
        assertEquals("Pending", entity.status)
        assertEquals(2, entity.tablesCount)

        val domain = entity.toDomain()
        assertEquals(original.handoverId, domain.handoverId)
        assertEquals(original.handoverByName, domain.handoverByName)
        assertEquals(original.handoverToName, domain.handoverToName)
        assertEquals(2, domain.tableIds.size)
        assertEquals("tbl_1", domain.tableIds[0])
        assertEquals("tbl_2", domain.tableIds[1])
        assertEquals(original.handoverReason, domain.handoverReason)
    }

    @Test
    fun testShiftDurationCalculationWithBreaks() {
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val startMillis = format.parse("2026-11-28T09:00:00.000Z")!!.time
        val breakStartMillis = format.parse("2026-11-28T12:00:00.000Z")!!.time
        val breakEndMillis = format.parse("2026-11-28T12:30:00.000Z")!!.time
        val currentMillis = format.parse("2026-11-28T15:00:00.000Z")!!.time

        val shift = WaiterShift(
            shiftId = "shift_1",
            tenantId = "tenant_1",
            branchId = "branch_1",
            staffId = "staff_1",
            staffName = "Test Staff",
            status = ShiftStatus.OPEN,
            startTime = "2026-11-28T09:00:00.000Z",
            breaks = listOf(
                ShiftBreak(
                    startTime = "2026-11-28T12:00:00.000Z",
                    endTime = "2026-11-28T12:30:00.000Z"
                )
            )
        )

        val state = ShiftUiState(
            activeShift = shift,
            currentTimeMillis = currentMillis
        )

        // Total time from 09:00 to 15:00 = 6 hours = 21,600,000 ms
        // Break duration = 30 minutes = 1,800,000 ms
        // Net duration = 5.5 hours = 19,800,000 ms
        val expectedDuration = (6 * 3600 * 1000L) - (30 * 60 * 1000L)
        assertEquals(expectedDuration, state.getShiftDurationMillis())
    }

    @Test
    fun testUiStateInvariantsAndGuards() {
        // Off duty state
        val offDutyState = ShiftUiState(activeShift = null)
        assertFalse(offDutyState.isClockedIn)
        assertFalse(offDutyState.isOnBreak)
        assertEquals(0L, offDutyState.getShiftDurationMillis())

        // Active shift state with occupied tables
        val activeShift = WaiterShift(
            shiftId = "s_1",
            tenantId = "t_1",
            branchId = "b_1",
            staffId = "staff_1",
            staffName = "Alice",
            status = ShiftStatus.OPEN,
            startTime = "2026-11-28T10:00:00.000Z"
        )
        val occupiedTable = WaiterTable(
            id = "tbl_1",
            tableNumber = "T-1",
            tenantId = "t_1",
            branchId = "b_1",
            seatingCapacity = 4,
            status = TableStatus.OCCUPIED,
            assignedWaiterId = "staff_1"
        )
        val availableTable = WaiterTable(
            id = "tbl_2",
            tableNumber = "T-2",
            tenantId = "t_1",
            branchId = "b_1",
            seatingCapacity = 2,
            status = TableStatus.AVAILABLE,
            assignedWaiterId = "staff_1"
        )

        val onDutyState = ShiftUiState(
            activeShift = activeShift,
            assignedTables = listOf(occupiedTable, availableTable)
        )
        assertTrue(onDutyState.isClockedIn)
        assertFalse(onDutyState.isOnBreak)
        assertTrue(onDutyState.hasOpenTables)
        assertEquals(1, onDutyState.assignedOccupiedTables.size)
        assertEquals("tbl_1", onDutyState.assignedOccupiedTables[0].id)

        // Break state
        val breakShift = activeShift.copy(
            status = ShiftStatus.ON_BREAK,
            breaks = listOf(ShiftBreak(startTime = "2026-11-28T13:00:00.000Z"))
        )
        val breakState = onDutyState.copy(activeShift = breakShift)
        assertTrue(breakState.isClockedIn)
        assertTrue(breakState.isOnBreak)

        // Closing approval reflection
        val pendingClose = ShiftClosingRequest(
            requestId = "req_1",
            tenantId = "t_1",
            staffId = "staff_1",
            staffName = "Alice",
            status = ClosingRequestStatus.PENDING,
            createdAt = "2026-11-28T18:00:00.000Z"
        )
        val closePendingState = onDutyState.copy(closingRequest = pendingClose)
        assertTrue(closePendingState.pendingClosingApproval)
        assertFalse(closePendingState.isClosingApproved)

        val approvedClose = pendingClose.copy(status = ClosingRequestStatus.APPROVED, reviewedBy = "Manager Bob")
        val closeApprovedState = onDutyState.copy(closingRequest = approvedClose)
        assertFalse(closeApprovedState.pendingClosingApproval)
        assertTrue(closeApprovedState.isClosingApproved)
    }

    @Test
    fun testShiftPerformanceMetricsModel() {
        val report = ShiftClosingReport(
            tablesServed = 8,
            ordersDelivered = 15,
            revenueCents = 1250000L,
            cashTotalCents = 450000L,
            cardTotalCents = 600000L,
            upiTotalCents = 200000L,
            tipsCents = 50000L,
            completedTasks = 20,
            pendingTasks = 0,
            incidents = 0,
            avgServiceTime = "14m"
        )

        assertEquals(8, report.tablesServed)
        assertEquals(15, report.ordersDelivered)
        assertEquals(1250000L, report.revenueCents)
        assertEquals(450000L, report.cashTotalCents)
        assertEquals(800000L, report.cardTotalCents + report.upiTotalCents)
        assertEquals(50000L, report.tipsCents)
        assertEquals("14m", report.avgServiceTime)
    }
}
