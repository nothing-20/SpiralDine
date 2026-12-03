# SPIRALDINE WAITER — PHASE 1.4: FLOOR PLAN DATA CONTRACT & FAIL-CLOSED PARSER SPECIFICATION

**Target Module:** `:waiter` (`com.spiraldine.waiter`)  
**Package:** `com.spiraldine.waiter.data.model`  
**Scope:** Canonical Domain Model, Fail-Closed Parser Invariants, Normalization & Defensive Anomaly Handling  
**Status:** Architecture Specification (No Code Modifications in this Phase)  

---

## 1. MANDATORY PARSING INVARIANTS

To protect dining floor operations from corrupted, legacy, or malicious data in Firestore, the Android Waiter data parser enforces six strict invariants:

1. **Unknown Status Never Becomes Available:** If a status is missing, unrecognized, or corrupted, it must map to `TableStatus.UNKNOWN`. It must **NEVER** silently default to `AVAILABLE`.
2. **Invalid Seating Capacity Never Becomes Seatable:** If seating capacity is null, zero, negative, or NaN, it must be normalized to `capacity = 0` with `isCapacityUnverified = true`. The UI must hard-disable the seating action until verified.
3. **Missing Branch Membership is Never Inferred:** If a table document lacks an explicit `branchId`, the Android client must **NEVER** infer or assign it to the currently logged-in branch. It must be excluded from the active dining grid.
4. **Archived Tables are Completely Non-Actionable:** Documents where `isArchived == true`, `archived == true`, or `isActive == false` must be purged from the active UI grid.
5. **Zero Crashing on Malformed Data:** Missing fields, string-to-number type mismatches, or malformed ISO date strings must be handled defensively without throwing uncaught exceptions.
6. **Preservation of Distinct Semantic States:** The data normalization layer must strictly preserve the distinction between a field that is **missing** (null), **unknown** (corrupted/unrecognized), and **valid**.

---

## 2. CANONICAL KOTLIN DOMAIN MODEL: `WaiterTable.kt`

```kotlin
package com.spiraldine.waiter.data.model

data class WaiterTable(
    val id: String,
    val tableNumber: String,
    val isTableNumberUnverified: Boolean = false,
    val tenantId: String,
    val branchId: String?,
    val floor: String,
    val section: String,
    val seatingCapacity: Int,
    val isCapacityUnverified: Boolean = false,
    val status: TableStatus,
    val rawStatusString: String,
    val subStatus: TableSubStatus,
    val assignedWaiterId: String?,
    val assignedWaiterName: String?,
    val activeOrderId: String?,
    val currentOrderTotal: Double,
    val guestsCount: Int,
    val customerName: String?,
    val seatingTimeMillis: Long?,
    val isSeatingTimeUnverified: Boolean = false,
    val qrCodeUrl: String?,
    val isActive: Boolean = true,
    val isArchived: Boolean = false
) {
    val isActionable: Boolean
        get() = isActive && !isArchived && branchId != null && status != TableStatus.DISABLED && status != TableStatus.UNKNOWN

    val isSeatabble: Boolean
        get() = isActionable && status == TableStatus.AVAILABLE && !isCapacityUnverified
}

enum class TableStatus {
    AVAILABLE,
    OCCUPIED,
    CLEANING,
    RESERVED,
    DISABLED,
    UNKNOWN; // FAIL-CLOSED: Unrecognized or corrupted status

    companion object {
        fun fromRaw(raw: String?): TableStatus {
            if (raw.isNullOrBlank()) return UNKNOWN
            return when (raw.trim().lowercase()) {
                "available", "empty" -> AVAILABLE
                "occupied", "seated", "dining", "browsing", "ordering", "service_requested", "bill_requested" -> OCCUPIED
                "cleaning", "needs_cleaning", "bussing" -> CLEANING
                "reserved", "booked" -> RESERVED
                "disabled", "maintenance", "out_of_service", "broken" -> DISABLED
                else -> UNKNOWN // STRICT FAIL-CLOSED INVARIANT
            }
        }
    }
}

enum class TableSubStatus {
    SEATED,
    BROWSING,
    ORDERED,
    DINING,
    BILL_REQUESTED,
    NONE;

    companion object {
        fun fromRaw(raw: String?): TableSubStatus = when (raw?.trim()?.lowercase()) {
            "seated" -> SEATED
            "browsing" -> BROWSING
            "ordering", "ordered" -> ORDERED
            "dining" -> DINING
            "bill_requested", "billing" -> BILL_REQUESTED
            else -> NONE
        }
    }
}
```

---

## 3. PARSER SPECIFICATION & ANOMALY HANDLING MATRIX

| Anomaly / Edge Case | Observed Source Data | Parser Mapping Rule | Resulting Domain State |
| :--- | :--- | :--- | :--- |
| **Missing `tableNumber`** | `{ id: "tbl_99", name: "Window Booth" }` | Check `tableNumber ?: number ?: name ?: "Table ${id.takeLast(4)}"` | `tableNumber = "Window Booth"`, `isTableNumberUnverified = true` |
| **Invalid Capacity** | `{ capacity: -1 }` or `{ capacity: 0 }` or missing | Do not default to 2 or 4. Normalize to `0`. | `seatingCapacity = 0`, `isCapacityUnverified = true`. Seating disabled. |
| **Missing `branchId`** | `{ id: "tbl_01", tableNumber: "1" }` | Do not assign active branch. Leave `null`. | `branchId = null`. Excluded from branch-filtered Room queries. |
| **Unknown Status** | `{ status: "vip_holding" }` or corrupted | Map via `TableStatus.fromRaw()` -> `UNKNOWN`. | `status = UNKNOWN`, `isActionable = false`. UI renders gray warning card. |
| **Disabled Status** | `{ status: "maintenance" }` or `{ status: "disabled" }` | Map to `DISABLED`. | `status = DISABLED`. Seating and claiming hard-disabled. |
| **Archived Table** | `{ isArchived: true }` or `{ archived: true }` or `{ isActive: false }` | Exclude during repository mapping. | Purged from UI view entirely. |
| **Malformed Timestamp** | `{ seatingTime: "invalid-iso-string" }` | `runCatching { Instant.parse(str).toEpochMilli() }` | `seatingTimeMillis = null`, `isSeatingTimeUnverified = true`. UI shows "Time unknown". |
| **Ghost Order** | `{ activeOrderId: "ord_1", currentOrderTotal: 0, subStatus: "browsing" }` | Preserve `subStatus = BROWSING`. | Differentiates active browsing from committed dining. |
| **Active Order** | `{ activeOrderId: "ord_2", currentOrderTotal: 840.00 }` | Map `activeOrderId = "ord_2"`, `currentOrderTotal = 840.0`. | Renders order preview badge on card. |
| **Reservation** | `{ status: "reserved", customerName: "Gupta" }` | Map to `RESERVED`. | Renders purple badge with reserved customer name. |

---

## 4. PARSER IMPLEMENTATION LOGIC (`TableParser.kt`)

```kotlin
object TableParser {
    fun parse(data: Map<String, Any>, docId: String): WaiterTable? {
        val isActive = data["isActive"] as? Boolean ?: true
        val isArchived = data["isArchived"] as? Boolean ?: (data["archived"] as? Boolean ?: false)
        if (!isActive || isArchived) {
            return null // Purged from active dining operations
        }

        val rawTableNum = (data["tableNumber"] as? String) 
            ?: (data["number"] as? String) 
            ?: (data["tableName"] as? String) 
            ?: (data["name"] as? String)
        val isTableNumUnverified = rawTableNum.isNullOrBlank()
        val tableNumber = rawTableNum?.trim() ?: "T-${docId.takeLast(4)}"

        val tenantId = ((data["tenantId"] as? String) ?: (data["restaurantId"] as? String))?.trim().orEmpty()
        val branchId = (data["branchId"] as? String)?.trim() // NEVER INFERRED

        val rawCap = (data["seatingCapacity"] as? Number)?.toInt() 
            ?: (data["capacity"] as? Number)?.toInt()
        val isCapUnverified = rawCap == null || rawCap <= 0
        val seatingCapacity = if (isCapUnverified) 0 else rawCap!!

        val rawStatus = (data["status"] as? String) ?: (data["tableStatus"] as? String)
        val status = TableStatus.fromRaw(rawStatus)

        val rawSubStatus = (data["subStatus"] as? String) ?: (data["diningStatus"] as? String)
        val subStatus = TableSubStatus.fromRaw(rawSubStatus)

        val seatingTimeResult = parseTimestamp(data["seatingTime"] ?: data["seatedAt"] ?: data["occupiedAt"])

        return WaiterTable(
            id = docId,
            tableNumber = tableNumber,
            isTableNumberUnverified = isTableNumUnverified,
            tenantId = tenantId,
            branchId = branchId,
            floor = (data["floor"] as? String)?.trim() ?: "Main Floor",
            section = (data["section"] as? String)?.trim() ?: "General",
            seatingCapacity = seatingCapacity,
            isCapacityUnverified = isCapUnverified,
            status = status,
            rawStatusString = rawStatus.orEmpty(),
            subStatus = subStatus,
            assignedWaiterId = (data["assignedWaiterId"] as? String)?.trim(),
            assignedWaiterName = (data["assignedWaiterName"] as? String)?.trim(),
            activeOrderId = (data["activeOrderId"] as? String)?.trim(),
            currentOrderTotal = (data["currentOrderTotal"] as? Number)?.toDouble() ?: 0.0,
            guestsCount = (data["guestsCount"] as? Number)?.toInt() ?: 0,
            customerName = (data["customerName"] as? String)?.trim(),
            seatingTimeMillis = seatingTimeResult.millis,
            isSeatingTimeUnverified = seatingTimeResult.isUnverified,
            qrCodeUrl = (data["qrCodeUrl"] as? String)?.trim(),
            isActive = isActive,
            isArchived = isArchived
        )
    }

    private fun parseTimestamp(raw: Any?): TimestampResult {
        if (raw == null) return TimestampResult(null, false)
        if (raw is Number) return TimestampResult(raw.toLong(), false)
        if (raw is String) {
            return try {
                TimestampResult(java.time.Instant.parse(raw).toEpochMilli(), false)
            } catch (_: Exception) {
                TimestampResult(null, true)
            }
        }
        return TimestampResult(null, true)
    }

    private data class TimestampResult(val millis: Long?, val isUnverified: Boolean)
}
```

---

## 5. EXPLICIT AUDIT CLASSIFICATION

- **Verified Existing Implementation:** Web application schema in `src/shared/domain/tables/types.ts` contains various legacy fields (`number`, `capacity`, `tableStatus`). Naive status mapping maps unrecognized statuses to `AVAILABLE`.
- **Proposed Architecture:** Strict fail-closed `TableStatus.UNKNOWN` model where unknown statuses, invalid capacities, and missing branch IDs can never be silently converted to seatable tables.
- **Unresolved Questions:** None regarding data parsing.
- **Security Limitations:** Data parsing protects the client from crashes and bad data, but does not substitute for server-side write validation.
- **Required Implementation Work:** Implement `WaiterTable.kt` and `TableParser.kt` in `:waiter` during Phase 2.
