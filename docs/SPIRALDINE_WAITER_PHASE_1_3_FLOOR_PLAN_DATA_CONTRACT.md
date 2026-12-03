# SPIRALDINE WAITER — PHASE 1.3: FLOOR PLAN DATA CONTRACT & FAIL-CLOSED SCHEMA SPECIFICATION

**Target Module:** `:waiter` (`com.spiraldine.waiter`)  
**Scope:** Authoritative Table Schema Mapping, Malformed Document Handling, Fail-Closed Status Invariants  
**Status:** Architecture Specification (No Code Modifications in this Phase)  

---

## 1. AUTHORITATIVE TABLE SCHEMA AUDIT

An audit of the real production table data model in [src/shared/domain/tables/types.ts](file:///src/shared/domain/tables/types.ts) and the web POS grid in [src/apps/owner/components/floorplan/PosTableGridView.tsx](file:///src/apps/owner/components/floorplan/PosTableGridView.tsx) establishes the canonical schema used across SpiralDine:

```typescript
export interface ITable {
  id: string;
  tenantId: string;
  branchId?: string;
  tableNumber: string;
  number: string;
  name?: string;
  tableName?: string;
  seatingCapacity: number;
  capacity?: number;
  status: TTableStatus | string;
  subStatus?: string;
  diningStatus?: string;
  floor?: string;
  section?: string;
  assignedWaiterId?: string;
  assignedWaiterName?: string;
  guestsCount?: number;
  customerName?: string;
  customerPhone?: string;
  activeOrderId?: string;
  currentOrderId?: string;
  currentOrderTotal?: number;
  seatingTime?: string;
  seatedAt?: string;
  occupiedAt?: string;
  cleaningStartedAt?: string;
  cleaningCompletedAt?: string;
  qrCodeUrl: string;
  isActive?: boolean;
  isArchived?: boolean;
  archived?: boolean;
}
```

---

## 2. FAIL-CLOSED STATUS EVALUATION SPECIFICATION

### 2.1 The Silent Availability Flaw
In naive implementations, unknown or unsupported table status strings fall back to `AVAILABLE`:
```kotlin
// INSECURE NAIVE PATTERN - REJECTED
fun fromString(value: String?): TableStatus = when (value?.lowercase()) {
    "occupied" -> OCCUPIED
    "cleaning" -> CLEANING
    else -> AVAILABLE // VULNERABILITY: Unknown/maintenance tables marked available!
}
```
If a table is marked `"Maintenance"`, `"Under Repair"`, `"VIP Reserved"`, or corrupted with an unknown status, treating it as `AVAILABLE` allows a waiter to mistakenly seat guests at an unusable or out-of-order table.

### 2.2 The Fail-Closed Mapping Specification
To guarantee operational safety on the dining floor:

```kotlin
enum class TableStatus {
    AVAILABLE,
    OCCUPIED,
    CLEANING,
    RESERVED,
    DISABLED,
    UNKNOWN; // FAIL-CLOSED: Unrecognized or corrupted status

    val isSeatabble: Boolean
        get() = this == AVAILABLE

    companion object {
        fun fromString(value: String?): TableStatus {
            if (value.isNullOrBlank()) return UNKNOWN

            return when (value.trim().lowercase()) {
                "available", "empty" -> AVAILABLE
                
                "occupied", "seated", "dining", "browsing", "ordering", 
                "service_requested", "bill_requested" -> OCCUPIED
                
                "cleaning", "needs_cleaning", "bussing" -> CLEANING
                
                "reserved", "booked" -> RESERVED
                
                "disabled", "maintenance", "out_of_service", "broken" -> DISABLED
                
                // FAIL-CLOSED INVARIANT: Never default to AVAILABLE
                else -> UNKNOWN
            }
        }
    }
}
```

### 2.3 UI Rendering of Unknown / Disabled Tables
- Tables with `TableStatus.UNKNOWN` or `TableStatus.DISABLED` are rendered with:
  - Neutral gray background with diagonal warning hash pattern (`#64748B`).
  - Warning Icon (`AlertTriangle`) with label: `"Status Unverified / Disabled"`.
  - Seat Diners and Claim Table actions are **hard-disabled**.
  - A waiter cannot seat guests at an unverified table.

---

## 3. MALFORMED DOCUMENT RESILIENCY SPECIFICATION

In production Firestore databases with multiple web and mobile clients, occasional malformed or partial documents may occur. The parser must handle every field defensively without crashing or producing visual artifacts.

| Document Anomaly | Observed in Wild | Safe Defensive Mapping |
| :--- | :--- | :--- |
| **Missing `tableNumber`** | Legacy records where only `number` or `name` was saved. | Check `tableNumber ?: number ?: tableName ?: "Table ${doc.id.takeLast(4)}"`. |
| **Negative or Zero Capacity** | Incomplete admin creation (`seatingCapacity = 0` or `null`). | `seatingCapacity = maxOf(1, rawCapacity ?: 2)`. Flag with warning indicator in inspector. |
| **Malformed ISO Timestamp** | Invalid date string in `seatingTime` or `seatedAt`. | Wrap `Instant.parse()` in `runCatching`. Fallback to `"Seated (Time unavailable)"` without throwing `DateTimeParseException`. |
| **Missing `branchId`** | Restaurant table created before multi-branch schema was introduced. | If `branchId` is missing, check if restaurant has only 1 branch. If multiple branches exist, map to `branchId = "unassigned"`, preventing it from appearing in any active branch grid. |
| **Archived / Deactivated Tables** | `isArchived == true`, `archived == true`, or `isActive == false`. | **Completely filtered out** from the Room database sync repository. Deactivated tables never clutter the waiter's active dining map. |
| **Ghost Orders (`activeOrderId` with 0 total)** | Browser diner opened cart but never committed an order. | Check `isTableBrowsing()` logic from domain types. Mark as Occupied only if committed items or explicit dining status exists. |

---

## 4. DOMAIN ENTITY SPECIFICATION (`WaiterTable.kt`)

```kotlin
data class WaiterTable(
    val id: String,
    val tableNumber: String,
    val tenantId: String,
    val branchId: String,
    val floor: String,
    val section: String,
    val seatingCapacity: Int,
    val status: TableStatus,
    val subStatus: String?,
    val assignedWaiterId: String?,
    val assignedWaiterName: String?,
    val activeOrderId: String?,
    val currentOrderTotal: Double,
    val guestsCount: Int,
    val customerName: String?,
    val customerPhone: String?,
    val seatingTimeMillis: Long?,
    val qrCodeUrl: String?,
    val isActive: Boolean,
    val isArchived: Boolean
)
```

---

## 5. AUDIT CONCLUSION

The Floor Plan Data Contract establishes strict fail-closed status handling, guarantees unknown statuses never default to `AVAILABLE`, and defines complete defensive fallbacks for malformed documents. Implementation will be integrated into `:waiter` during Phase 2.
