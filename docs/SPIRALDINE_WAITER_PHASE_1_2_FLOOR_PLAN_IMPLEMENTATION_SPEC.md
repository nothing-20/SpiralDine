# SPIRALDINE WAITER — PHASE 1.2: PHASE 2 FLOOR PLAN & TABLE UI ARCHITECTURE SPECIFICATION

**Target Module:** `:waiter` (`com.spiraldine.waiter`)  
**Package:** `com.spiraldine.waiter.ui.tables`, `com.spiraldine.waiter.data.tables`  
**Scope:** Native Jetpack Compose Floor Plan Screen, Room Database, Realtime Firestore Sync & Tablet Layouts  
**Status:** Implementation Specification for Authorized Phase 2  

---

## 1. ARCHITECTURAL OVERVIEW

The Phase 2 Floor Plan and Table Management module provides waiters with a real-time, visual map of dining room tables. It reuses the authoritative restaurant table collection at `/restaurants/{tenantId}/tables`, preserving complete data schema parity with the existing SpiralDine Owner and POS web applications.

### Strict Scope Boundary: Read-Only UI vs. Mutation Features
- **Read-Only / Display Features (Safe to Implement in Phase 2):**
  - Branch header & active branch indicator.
  - Hierarchical floor & section filtering (`Ground Floor`, `First Floor`, `Rooftop`, `AC Section`, `Outdoor Patio`).
  - Table status tabs (`All`, `Available`, `Occupied`, `My Tables`, `Cleaning`, `Reserved`).
  - Table cards displaying number, capacity, occupancy time elapsed, active order total, and assigned waiter.
  - Table details bottom sheet / side panel displaying full seated diner summary and order preview.
  - Local Room database caching with reactive Firestore snapshot listener.
  - Tablet landscape adaptive master-detail layout.
- **Mutation Features (DISABLED until Serverless Endpoints Deployed):**
  - Claim Table button (disabled/preview).
  - Release Table button (disabled/preview).
  - Seat Diners / Mark Occupied dialog (disabled/preview).
  - Mark Cleaning / Mark Available (disabled/preview).
  - Place Order button (navigation to Phase 3 menu order flow).

---

## 2. DATA MODEL & SCHEMA HARMONIZATION

The Waiter application reuses the exact schema defined in [src/shared/domain/tables/types.ts](file:///src/shared/domain/tables/types.ts).

```kotlin
data class WaiterTable(
    val id: String,
    val tableNumber: String,
    val tenantId: String,
    val branchId: String,
    val floor: String?,
    val section: String?,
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
    val seatingTime: Long?,
    val qrCodeUrl: String?,
    val isActive: Boolean = true,
    val isArchived: Boolean = false
)

enum class TableStatus {
    AVAILABLE,
    OCCUPIED,
    CLEANING,
    RESERVED,
    DISABLED;

    companion object {
        fun fromString(value: String?): TableStatus = when (value?.trim()?.lowercase()) {
            "available", "empty" -> AVAILABLE
            "occupied", "seated", "dining", "browsing", "ordering" -> OCCUPIED
            "cleaning", "needs_cleaning" -> CLEANING
            "reserved" -> RESERVED
            "disabled", "maintenance" -> DISABLED
            else -> AVAILABLE
        }
    }
}
```

---

## 3. REALTIME SYNCHRONIZATION ARCHITECTURE

```mermaid
graph TD
    Firestore["Firestore: /restaurants/{tenantId}/tables<br/>.whereEqualTo('branchId', activeProfile.branchId)"] -->|Snapshot Listener| TableRepository["TableRepository.kt"]
    TableRepository -->|Upsert Entities| RoomDB["Local Room Database: table_items"]
    RoomDB -->|Flow<List<WaiterTable>>| TableViewModel["FloorPlanViewModel.kt"]
    TableViewModel -->|StateFlow<FloorPlanUiState>| ComposeUI["FloorPlanScreen.kt (Compose)"]
    ComposeUI -->|User Touch Filter / Search| TableViewModel
```

### 3.1 Real-Time Listener Scoping
In `TableRepository.kt`:
```kotlin
fun observeTables(tenantId: String, branchId: String): Flow<List<WaiterTable>> = callbackFlow {
    val registration = FirebaseConfig.firestore
        .collection("restaurants")
        .document(tenantId)
        .collection("tables")
        .whereEqualTo("branchId", branchId)
        .addSnapshotListener { snapshot, error ->
            if (error != null) {
                close(error)
                return@addSnapshotListener
            }
            val tables = snapshot?.documents?.mapNotNull { doc ->
                mapFirestoreDocToTable(doc)
            }?.filter { !it.isArchived && it.isActive } ?: emptyList()
            trySend(tables)
        }
    awaitClose { registration.remove() }
}
```
**Invariant:** Every query explicitly enforces `.whereEqualTo("branchId", activeProfile.branchId)`.

---

## 4. UI SPECIFICATION & COMPOSE LAYOUT

### 4.1 Floor Plan Screen Components
1. **Top Bar:** Restaurant Name, Active Branch Badge, Staff Name ("Alice Waiter"), Inactivity Lock button, Logout button.
2. **Filter & Search Bar:**
   - Search text field (instant filter by table number e.g. "T-12" or customer name).
   - Horizontal scrollable Floor / Section chips (`All Floors`, `Ground Floor`, `First Floor`).
   - Quick Filter Tabs:
     - `All Tables` (count)
     - `My Tables` (filtered by `assignedWaiterId == currentUid`)
     - `Available` (green indicator)
     - `Occupied` (blue indicator)
     - `Cleaning` (amber indicator)
3. **Table Grid (Responsive Adaptive Layout):**
   - **Phones (Portrait):** 2 columns of rich cards.
   - **8-10 Inch Tablets (Landscape POS):** 3-4 columns of cards with persistent right-side Table Details pane.
4. **Table Card Anatomy:**
   - **Header:** Table Number (bold headline), Status Badge with color coding:
     - Available: Emerald green (`#10B981`)
     - Occupied: Royal blue (`#3B82F6`)
     - Cleaning: Amber warning (`#F59E0B`)
     - Reserved: Purple (`#8B5CF6`)
   - **Body:** Seating capacity icon (`Users` icon + "4 seats"), Guest count if occupied.
   - **Timer & Financials (Occupied tables only):**
     - Elapsed Seating Timer (e.g. `Seated 42m ago` or `1h 15m`).
     - Order Summary: Active Order ID (`ORD-912`) and Total (`₹1,240.00`).
   - **Footer:** Waiter Assignment Pill:
     - If assigned to caller: `"Assigned to You"` (Highlight pill).
     - If assigned to colleague: `"Waiter: Ramesh K."`.
     - If unassigned: `"Unassigned"` (Ghost pill).

---

## 5. ACCESSIBILITY & STATE HANDLING

1. **Loading State:** Skeleton shimmering grid of table cards while initial Firestore snapshot loads.
2. **Empty State:** Visual graphic with "No tables found in this section/status" and a "Clear Filters" action.
3. **Error State:** Network error banner with "Retry Connection" button, preserving cached Room data.
4. **Accessibility:**
   - Minimum touch targets of 48dp on all chips and buttons.
   - High-contrast text on status badges meeting WCAG 2.1 AA standards.
   - Content descriptions for all icons (`contentDescription = "Table 12, 4 seats, Occupied, Seated 35 minutes"`).

---

## 6. PHASE 2 DELIVERABLES SUMMARY

| Deliverable | Package | Role / Type |
| :--- | :--- | :--- |
| `WaiterTable.kt`, `TableStatus.kt` | `com.spiraldine.waiter.data.model` | Canonical domain models |
| `TableEntity.kt`, `TableDao.kt`, `WaiterDatabase.kt` | `com.spiraldine.waiter.data.db` | Room local database caching |
| `TableRepository.kt` | `com.spiraldine.waiter.data.repository` | Real-time Firestore sync & Room mediator |
| `FloorPlanViewModel.kt` | `com.spiraldine.waiter.ui.tables` | StateFlow state holder & filters |
| `FloorPlanScreen.kt`, `TableCard.kt` | `com.spiraldine.waiter.ui.tables` | Jetpack Compose grid & cards |
| `TableDetailsDrawer.kt` | `com.spiraldine.waiter.ui.tables` | Adaptive tablet inspection sheet |
| `FloorPlanViewModelTest.kt` | `com.spiraldine.waiter.tables` | Unit tests for filtering & status logic |
