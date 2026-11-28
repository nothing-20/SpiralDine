# SPIRALDINE WAITER — PHASE 0: NATIVE ANDROID ARCHITECTURE BLUEPRINT
## Enterprise Clean Architecture, Room Database, Offline Queue & Jetpack Compose UI

- **Project:** SpiralDine Multi-Tenant Restaurant SaaS Platform
- **Component:** Native Android Waiter Module (`:waiter`)
- **Package:** `com.spiraldine.waiter`
- **Architecture Pattern:** Clean Architecture + MVI (Model-View-Intent) + Single Source of Truth (Room)
- **Audit Date:** November 2026
- **Status:** Phase 0 Discovery Complete — Implementation Gate Closed

---

## 1. Architectural Vision & Core Principles

The SpiralDine Native Android Waiter application is engineered for high-tempo, front-of-house restaurant operations where speed, ergonomic efficiency, and network unreliability are everyday realities.

Building upon the robust patterns proven in the `:kitchen` module, the `:waiter` app is built around four fundamental architectural pillars:
1. **Single Source of Truth (SSOT):** The UI observes local Room database tables via Kotlin `Flow`s. It never reads directly from raw network calls or unbuffered Firestore snapshots.
2. **Offline-First Mutation Queue:** All floor actions (taking an order, claiming a table, serving food, resolving a guest request) write to Room immediately with an optimistic local state and enqueue a `PendingWaiterActionEntity`. If the device is offline, actions persist safely and auto-drain via WorkManager once connectivity resumes.
3. **API-First Transactional Mutations:** All critical mutations route to backend serverless APIs (`/api/orders/...`) using Firebase Admin credentials and atomic transactions, preventing client-side price tampering and race conditions.
4. **Sub-100ms Ergonomic Compose UI:** Unidirectional Data Flow (MVI) coupled with hardware haptic feedback and SoundPool audio cues ensures instant physical feedback for servers moving briskly between tables and kitchen pass.

---

## 2. High-Level Architecture Diagram

```mermaid
graph TD
    subgraph Presentation Layer [Jetpack Compose UI & MVI]
        UI[WaiterHomeScreen / TableGrid / LiveOrders / ServiceAlerts]
        VM[WaiterViewModel]
        State[StateFlow<WaiterUiState>]
        Intent[WaiterIntent]
        UI -->|Emits Intent| Intent
        Intent -->|Dispatches| VM
        VM -->|Updates| State
        State -->|Renders| UI
    end

    subgraph Domain Layer [Business Use Cases]
        VM --> UC1[GetTablesUseCase]
        VM --> UC2[CreateOrderUseCase]
        VM --> UC3[ServeOrderItemUseCase]
        VM --> UC4[ClaimTableUseCase]
        VM --> UC5[ResolveServiceAlertUseCase]
    end

    subgraph Data Layer [Repository & Offline Engine]
        Repo[WaiterRepository]
        RoomDB[(Room Local DB)]
        Queue[WaiterActionQueueManager]
        Sync[WaiterSyncManager]
        Net[WaiterApiClient - Retrofit]
        FS[(Cloud Firestore)]
        API[Serverless Node APIs]

        UC1 & UC2 & UC3 & UC4 & UC5 --> Repo
        Repo -->|Observe SSOT| RoomDB
        Repo -->|Write Optimistic Mutation| RoomDB
        Repo -->|Enqueue Action| Queue
        Queue -->|Execute API Transaction| Net
        Net -->|HTTP PATCH/POST| API
        API -->|Atomic Write| FS
        Sync -->|onSnapshot Bounded Listeners| FS
        FS -->|Real-Time Documents| Sync
        Sync -->|Upsert Entities| RoomDB
    end
```

---

## 3. Room Local Database Blueprint (`WaiterDatabase`)

### 3.1 Entity Specifications

#### A. `WaiterTableEntity` (`tables`)
```kotlin
@Entity(
    tableName = "tables",
    indices = [
        Index(value = ["tenantId", "number"], unique = true),
        Index(value = ["status"]),
        Index(value = ["assignedWaiterId"])
    ]
)
data class WaiterTableEntity(
    @PrimaryKey val id: String,                 // "TBL-4"
    val tenantId: String,
    val branchId: String,
    val number: String,                         // "4"
    val tableName: String?,                     // "Patio Booth 4"
    val seatingCapacity: Int,
    val section: String?,                       // "Patio", "Ground Floor"
    val floor: String?,
    val status: String,                         // "Available", "Occupied", "Cleaning", etc.
    val subStatus: String?,                     // "seated", "ordering", "dining"
    val assignedWaiterId: String?,
    val assignedWaiterName: String?,
    val activeOrderId: String?,
    val guestsCount: Int,
    val seatedAt: String?,
    val billRequestedAt: String?,
    val qrCodeUrl: String?,
    val isLocalOptimistic: Boolean = false,
    val lastSyncedAt: Long = System.currentTimeMillis()
)
```

#### B. `WaiterOrderEntity` (`orders`)
```kotlin
@Entity(
    tableName = "orders",
    indices = [
        Index(value = ["tenantId", "status"]),
        Index(value = ["tableNumber"]),
        Index(value = ["createdAt"])
    ]
)
data class WaiterOrderEntity(
    @PrimaryKey val orderId: String,            // "ORD-101"
    val tenantId: String,
    val branchId: String,
    val tableId: String,
    val tableNumber: String,
    val tableName: String?,
    val sessionId: String?,
    val orderType: String,                      // "dine-in"
    val subtotal: Double,
    val discount: Double,
    val tax: Double,
    val serviceCharge: Double,
    val total: Double,
    val status: String,                         // "NEW", "PREPARING", "READY", "SERVED"
    val paymentStatus: String,                  // "pending", "paid"
    val orderVersion: Int,
    val latestKotId: String?,
    val waiterId: String?,
    val waiterName: String?,
    val customerName: String?,
    val customerPhone: String?,
    val createdAt: String,
    val updatedAt: String,
    val servedAt: String?,
    val isLocalOptimistic: Boolean = false
)
```

#### C. `WaiterOrderItemEntity` (`order_items`)
```kotlin
@Entity(
    tableName = "order_items",
    primaryKeys = ["orderId", "orderItemId"],
    foreignKeys = [
        ForeignKey(
            entity = WaiterOrderEntity::class,
            parentColumns = ["orderId"],
            childColumns = ["orderId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["orderId"]),
        Index(value = ["status"])
    ]
)
data class WaiterOrderItemEntity(
    val orderId: String,
    val orderItemId: String,
    val itemId: String,
    val name: String,
    val pricePerUnit: Double,
    val count: Int,
    val notes: String?,
    val specialInstructions: String?,
    val station: String,
    val status: String,                         // "NOT_STARTED", "PREPARING", "READY", "SERVED"
    val prepStatus: String,
    val isVeg: Boolean,
    val readyAt: String?,
    val servedAt: String?,
    val servedBy: String?
)
```

#### D. `WaiterServiceRequestEntity` (`service_requests`)
```kotlin
@Entity(
    tableName = "service_requests",
    indices = [
        Index(value = ["tenantId", "status"]),
        Index(value = ["tableNumber"])
    ]
)
data class WaiterServiceRequestEntity(
    @PrimaryKey val id: String,
    val tenantId: String,
    val tableNumber: String,
    val tableId: String?,
    val type: String,                           // "Call Waiter", "Water", "Bill"
    val status: String,                         // "pending", "in_progress", "resolved"
    val assignedWaiterId: String?,
    val assignedWaiterName: String?,
    val createdAt: String,
    val resolvedAt: String?
)
```

#### E. `PendingWaiterActionEntity` (`pending_waiter_actions`)
```kotlin
@Entity(
    tableName = "pending_waiter_actions",
    indices = [
        Index(value = ["tenantId", "actionType"]),
        Index(value = ["createdAt"])
    ]
)
data class PendingWaiterActionEntity(
    @PrimaryKey(autoGenerate = true) val localActionId: Long = 0,
    val tenantId: String,
    val actionType: String,                     // "CREATE_ORDER", "SERVE_ITEM", "BULK_SERVE", "CLAIM_TABLE", "RESOLVE_ALERT"
    val targetId: String,                       // orderId, tableId, or requestId
    val idempotencyKey: String,                 // UUID to guarantee idempotent execution
    val payloadJson: String,                    // Serialized payload
    val attemptCount: Int = 0,
    val maxAttempts: Int = 5,
    val lastError: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)
```

---

## 4. Unidirectional Data Flow (MVI) Specification

```kotlin
// UI State observed by Jetpack Compose
data class WaiterUiState(
    val isLoading: Boolean = false,
    val staffName: String = "",
    val staffRole: String = "waiter",
    val activeSectionFilter: String = "ALL",
    val availableSections: List<String> = emptyList(),
    val tables: List<TableUiModel> = emptyList(),
    val activeOrders: List<OrderUiModel> = emptyList(),
    val serviceRequests: List<ServiceRequestUiModel> = emptyList(),
    val selectedTable: TableUiModel? = null,
    val isTableOrderSheetOpen: Boolean = false,
    val isBillingSheetOpen: Boolean = false,
    val offlinePendingActionsCount: Int = 0,
    val errorMessage: String? = null
)

// Intent dispatched by User Interactions
sealed interface WaiterIntent {
    data class SelectSection(val section: String) : WaiterIntent
    data class ClaimTable(val tableId: String) : WaiterIntent
    data class OpenTableOrder(val tableId: String) : WaiterIntent
    data class SubmitOrder(val tableId: String, val items: List<OrderItemDraft>) : WaiterIntent
    data class ServeItem(val orderId: String, val orderItemId: String) : WaiterIntent
    data class BulkServeOrder(val orderId: String, val itemIds: List<String>) : WaiterIntent
    data class ResolveServiceRequest(val requestId: String) : WaiterIntent
    data class OpenBilling(val tableId: String) : WaiterIntent
    data class SettleBill(val billId: String, val method: PaymentMethod, val amount: Double) : WaiterIntent
    data object RefreshData : WaiterIntent
}

// Side-Effects dispatched to UI
sealed interface WaiterSideEffect {
    data class ShowToast(val message: String, val isError: Boolean = false) : WaiterSideEffect
    data class PlaySound(val soundType: SoundType) : WaiterSideEffect
    data class TriggerHaptic(val hapticType: HapticType) : WaiterSideEffect
    data class NavigateTo(val destination: WaiterNavDestination) : WaiterSideEffect
}
```

---

## 5. UI Architecture: Jetpack Compose Layout Hierarchy

```
WaiterRootApp
├── StaffLoginScreen (Firebase Email/Pass / PIN Auth)
├── BranchSelectionScreen (Multi-branch selector)
└── WaiterHomeScreen (Scaffold with TopAppBar & NavigationBar)
    ├── Tab 1: TableGridScreen (LazyVerticalGrid of TableCards)
    │   ├── SectionFilterChipsBar
    │   ├── TableCard (Color badge, occupancy timer, party count, waiter badge)
    │   └── QuickActionButtons (Seat, Order, Bill, Clean)
    ├── Tab 2: LiveOrdersScreen (LazyColumn of Orders by Table)
    │   ├── OrderCardHeader (Table #, Order timer, Status Badge)
    │   ├── OrderItemRow (Status chip, Prep progress, "SERVE" button)
    │   └── BulkServeFooter ("Serve All Ready Dishes")
    ├── Tab 3: ServiceAlertsScreen (Assistance requests)
    │   ├── AlertPriorityHeader
    │   └── ServiceRequestCard (Table #, Request type, Swipe-to-Resolve)
    └── Tab 4: ShiftProfileScreen (Staff info, shift timer, order stats, handover)
```

---

## 6. Offline-First Synchronization & WorkManager Integration

1. **User Action:** Waiter marks 3 dishes `SERVED`.
2. **Local Room Update:** `WaiterOrderItemDao` updates status locally to `SERVED` immediately. UI reflects delivery in **< 16 milliseconds** (60 fps).
3. **Queue Insertion:** `PendingWaiterActionDao.insert(PendingWaiterActionEntity(actionType = "BULK_SERVE", payload = ...))`.
4. **Network Execution:**
   - If connected, `WaiterActionQueueManager` immediately calls `/api/orders/[id]/items/bulk-status`.
   - On `200 OK`, the pending action is deleted from Room.
   - If network times out, `attemptCount` increments. `WaiterSyncWorker` (WorkManager) schedules backoff retry with exponential delay.

---

## 7. Audio & Haptic Feedback Engine

- **SoundPool Audio:** Instant low-latency audio cues for critical floor events:
  - `SOUND_KITCHEN_READY`: Distinct chiming bell when a chef marks an order ready.
  - `SOUND_SERVICE_CALL`: Alert chime when a diner hits "Call Waiter".
  - `SOUND_SERVE_SUCCESS`: Subtle tactile confirmation click when food is served.
  - `SOUND_ERROR`: Low-frequency warning tone if action fails.
- **Haptic Engine (`Vibrator` API):**
  - Light tick on button taps.
  - Double pulse on food ready alert.
  - Heavy vibration on urgent assistance calls.
