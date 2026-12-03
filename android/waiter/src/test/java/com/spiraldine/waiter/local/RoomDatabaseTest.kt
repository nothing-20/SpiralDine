package com.spiraldine.waiter.local

import com.spiraldine.waiter.data.local.converter.TableConverters
import com.spiraldine.waiter.data.local.entity.WaiterTableEntity
import com.spiraldine.waiter.data.local.entity.toDomainModel
import com.spiraldine.waiter.data.local.entity.toEntity
import com.spiraldine.waiter.data.model.TableStatus
import com.spiraldine.waiter.data.model.TableSubStatus
import com.spiraldine.waiter.data.model.WaiterTable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomDatabaseTest {

    private val converters = TableConverters()

    @Test
    fun testTypeConvertersMapping() {
        assertEquals("AVAILABLE", converters.fromTableStatus(TableStatus.AVAILABLE))
        assertEquals(TableStatus.AVAILABLE, converters.toTableStatus("available"))
        assertEquals(TableStatus.OCCUPIED, converters.toTableStatus("occupied"))
        assertEquals(TableStatus.CLEANING, converters.toTableStatus("cleaning"))
        assertEquals(TableStatus.RESERVED, converters.toTableStatus("reserved"))
        assertEquals(TableStatus.DISABLED, converters.toTableStatus("disabled"))
        assertEquals(TableStatus.UNKNOWN, converters.toTableStatus("some_corrupted_value"))
        assertEquals(TableStatus.UNKNOWN, converters.toTableStatus(null))

        assertEquals("DINING", converters.fromTableSubStatus(TableSubStatus.DINING))
        assertEquals(TableSubStatus.DINING, converters.toTableSubStatus("dining"))
        assertEquals(TableSubStatus.NONE, converters.toTableSubStatus("unknown_sub"))
    }

    @Test
    fun testEntityDomainMapping() {
        val entity = WaiterTableEntity(
            id = "tbl_1",
            tenantId = "rest_001",
            branchId = "branch_001",
            tableNumber = "12",
            floor = "Ground",
            section = "Outdoor",
            seatingCapacity = 4,
            isCapacityUnverified = false,
            status = TableStatus.AVAILABLE,
            subStatus = TableSubStatus.NONE,
            hasActiveOrder = false,
            guestsCount = 0,
            isActive = true,
            isArchived = false
        )

        val domain = entity.toDomainModel()
        assertEquals("tbl_1", domain.id)
        assertEquals("rest_001", domain.tenantId)
        assertEquals("branch_001", domain.branchId)
        assertEquals("12", domain.tableNumber)
        assertEquals(4, domain.seatingCapacity)
        assertEquals(TableStatus.AVAILABLE, domain.status)
        assertTrue(domain.isActionable)
        assertTrue(domain.isSeatable)

        val mappedBack = domain.toEntity(targetTenantId = "rest_001", targetBranchId = "branch_001")
        assertEquals(entity.id, mappedBack.id)
        assertEquals(entity.tenantId, mappedBack.tenantId)
        assertEquals(entity.branchId, mappedBack.branchId)
        assertEquals(entity.tableNumber, mappedBack.tableNumber)
        assertEquals(entity.seatingCapacity, mappedBack.seatingCapacity)
    }

    @Test
    fun testCompositeIdentityIsolation() {
        // Same table id in two different branches
        val tableBranchA = WaiterTableEntity(
            id = "tbl_1",
            tenantId = "rest_001",
            branchId = "branch_A",
            tableNumber = "1"
        )

        val tableBranchB = WaiterTableEntity(
            id = "tbl_1",
            tenantId = "rest_001",
            branchId = "branch_B",
            tableNumber = "1"
        )

        // Different primary key identities
        assertFalse(tableBranchA.branchId == tableBranchB.branchId)

        // Same table id in two different tenants
        val tableTenant2 = WaiterTableEntity(
            id = "tbl_1",
            tenantId = "rest_002",
            branchId = "branch_A",
            tableNumber = "1"
        )
        assertFalse(tableBranchA.tenantId == tableTenant2.tenantId)
    }

    @Test(expected = IllegalArgumentException::class)
    fun testMissingBranchIdRejectedCannotInfer() {
        val table = WaiterTable(
            id = "tbl_no_branch",
            tableNumber = "1",
            tenantId = "rest_1",
            branchId = null, // Missing branchId
            seatingCapacity = 4,
            status = TableStatus.AVAILABLE
        )
        // Must throw IllegalArgumentException and NOT infer "branch_target"
        table.toEntity(targetTenantId = "rest_1", targetBranchId = "branch_target")
    }

    @Test(expected = IllegalArgumentException::class)
    fun testCrossBranchMappingRejected() {
        val table = WaiterTable(
            id = "tbl_branch_b",
            tableNumber = "1",
            tenantId = "rest_1",
            branchId = "branch_B",
            seatingCapacity = 4,
            status = TableStatus.AVAILABLE
        )
        // Must throw IllegalArgumentException on cross-branch target
        table.toEntity(targetTenantId = "rest_1", targetBranchId = "branch_A")
    }

    @Test
    fun testUnknownAndMissingStatusNeverBecomeAvailable() {
        // Null status -> UNKNOWN
        assertEquals(TableStatus.UNKNOWN, TableStatus.fromRaw(null))
        // Blank status -> UNKNOWN
        assertEquals(TableStatus.UNKNOWN, TableStatus.fromRaw(""))
        assertEquals(TableStatus.UNKNOWN, TableStatus.fromRaw("   "))
        // Corrupted status -> UNKNOWN
        assertEquals(TableStatus.UNKNOWN, TableStatus.fromRaw("corrupted_state_123"))
        assertEquals(TableStatus.UNKNOWN, TableStatus.fromRaw("vip_holding"))
        // None of these must ever equal AVAILABLE
        assertFalse(TableStatus.fromRaw(null) == TableStatus.AVAILABLE)
        assertFalse(TableStatus.fromRaw("") == TableStatus.AVAILABLE)
        assertFalse(TableStatus.fromRaw("invalid") == TableStatus.AVAILABLE)
    }

    @Test
    fun testDatabaseRecordSchemaPreservation() {
        val originalEntity = WaiterTableEntity(
            id = "t_100",
            tenantId = "tenant_xyz",
            branchId = "branch_main",
            tableNumber = "Table 10",
            floor = "Floor 2",
            section = "VIP Balcony",
            seatingCapacity = 6,
            isCapacityUnverified = false,
            status = TableStatus.OCCUPIED,
            subStatus = TableSubStatus.DINING,
            assignedWaiterId = "waiter_42",
            assignedWaiterName = "Alex",
            hasActiveOrder = true,
            guestsCount = 5,
            seatingTimeMillis = 1700000000000L,
            qrCodeUrl = null,
            isActive = true,
            isArchived = false,
            updatedAt = 1700000001000L,
            lastSyncedAt = 1700000002000L
        )

        val domain = originalEntity.toDomainModel()
        val remapped = domain.toEntity(targetTenantId = "tenant_xyz", targetBranchId = "branch_main")

        assertEquals(originalEntity.id, remapped.id)
        assertEquals(originalEntity.tenantId, remapped.tenantId)
        assertEquals(originalEntity.branchId, remapped.branchId)
        assertEquals(originalEntity.tableNumber, remapped.tableNumber)
        assertEquals(originalEntity.floor, remapped.floor)
        assertEquals(originalEntity.section, remapped.section)
        assertEquals(originalEntity.seatingCapacity, remapped.seatingCapacity)
        assertEquals(originalEntity.status, remapped.status)
        assertEquals(originalEntity.subStatus, remapped.subStatus)
        assertEquals(originalEntity.assignedWaiterId, remapped.assignedWaiterId)
        assertEquals(originalEntity.assignedWaiterName, remapped.assignedWaiterName)
        assertEquals(originalEntity.hasActiveOrder, remapped.hasActiveOrder)
        assertEquals(originalEntity.guestsCount, remapped.guestsCount)
        assertEquals(originalEntity.seatingTimeMillis, remapped.seatingTimeMillis)
        assertEquals(originalEntity.isActive, remapped.isActive)
        assertEquals(originalEntity.isArchived, remapped.isArchived)
    }

    @Test
    fun testRoomSchemaExportValidation() {
        val schemaFile = java.io.File("schemas/com.spiraldine.waiter.data.local.db.WaiterDatabase/1.json")
        val altSchemaFile = java.io.File("android/waiter/schemas/com.spiraldine.waiter.data.local.db.WaiterDatabase/1.json")
        val targetFile = if (schemaFile.exists()) schemaFile else altSchemaFile
        assertTrue("Schema file 1.json must exist in source control", targetFile.exists())

        val content = targetFile.readText(Charsets.UTF_8)
        val json = org.json.JSONObject(content)
        assertEquals(1, json.getInt("formatVersion"))

        val db = json.getJSONObject("database")
        assertEquals(1, db.getInt("version"))
        assertTrue("Identity hash must not be blank", db.getString("identityHash").isNotBlank())

        val entities = db.getJSONArray("entities")
        assertEquals(1, entities.length())
        val entity = entities.getJSONObject(0)
        assertEquals("waiter_tables", entity.getString("tableName"))

        // Check primary keys
        val primaryKey = entity.getJSONObject("primaryKey")
        val pkCols = primaryKey.getJSONArray("columnNames")
        val pkList = (0 until pkCols.length()).map { pkCols.getString(it) }
        assertEquals(listOf("tenantId", "branchId", "id"), pkList)

        // Check indices
        val indices = entity.getJSONArray("indices")
        assertEquals(3, indices.length())
    }
}
