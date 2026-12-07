package com.spiraldine.kitchen.data.repository

import android.util.Log
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.spiraldine.kitchen.data.model.InventoryStatusCalculator
import com.spiraldine.kitchen.data.model.KitchenEmployee
import com.spiraldine.kitchen.data.model.KitchenTimelineEvent
import com.spiraldine.kitchen.data.model.MenuBatchItem
import com.spiraldine.kitchen.data.model.OrderOperationalMeta
import com.spiraldine.kitchen.data.model.PreparedBatchHistoryItem
import com.spiraldine.kitchen.data.model.StockIngredient
import com.spiraldine.kitchen.data.model.StockMovement
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max

class KitchenOperationsRepository(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    private val tag = "KitchenOpsRepo"

    private val _orderMetaMap = MutableStateFlow<Map<String, OrderOperationalMeta>>(emptyMap())
    val orderMetaMap: StateFlow<Map<String, OrderOperationalMeta>> = _orderMetaMap.asStateFlow()

    private val _allOrderMetas = MutableStateFlow<List<OrderOperationalMeta>>(emptyList())
    val allOrderMetas: StateFlow<List<OrderOperationalMeta>> = _allOrderMetas.asStateFlow()

    private val _menuItems = MutableStateFlow<List<MenuBatchItem>>(emptyList())
    val menuItems: StateFlow<List<MenuBatchItem>> = _menuItems.asStateFlow()

    private val _ingredients = MutableStateFlow<List<StockIngredient>>(emptyList())
    val ingredients: StateFlow<List<StockIngredient>> = _ingredients.asStateFlow()

    private val _stockMovements = MutableStateFlow<List<StockMovement>>(emptyList())
    val stockMovements: StateFlow<List<StockMovement>> = _stockMovements.asStateFlow()

    private val _batchHistory = MutableStateFlow<List<PreparedBatchHistoryItem>>(emptyList())
    val batchHistory: StateFlow<List<PreparedBatchHistoryItem>> = _batchHistory.asStateFlow()

    private val _employees = MutableStateFlow<List<KitchenEmployee>>(emptyList())
    val employees: StateFlow<List<KitchenEmployee>> = _employees.asStateFlow()

    private val _ratingsByOrderId = MutableStateFlow<Map<String, Double>>(emptyMap())
    val ratingsByOrderId: StateFlow<Map<String, Double>> = _ratingsByOrderId.asStateFlow()

    private val _operationMessage = MutableStateFlow<String?>(null)
    val operationMessage: StateFlow<String?> = _operationMessage.asStateFlow()

    private var registrations: MutableList<ListenerRegistration> = mutableListOf()
    private val docIdByOrderId = ConcurrentHashMap<String, String>()
    private var activeTenantId: String = ""
    private var activeBranchId: String = "default"
    private var isMultiBranchRole: Boolean = false

    private fun resolveDocId(orderId: String): String = docIdByOrderId[orderId] ?: orderId

    fun clearOperationMessage() {
        _operationMessage.value = null
    }

    fun start(tenantId: String, branchId: String, staffRole: String) {
        if (tenantId.isBlank()) return
        val normalizedBranch = branchId.ifBlank { "default" }
        val normalizedRole = staffRole.trim().lowercase()
        val multiBranch = normalizedRole in setOf("owner", "admin", "super_admin", "superadmin", "manager")

        if (activeTenantId == tenantId && activeBranchId == normalizedBranch && registrations.isNotEmpty()) {
            return
        }
        stop()
        activeTenantId = tenantId
        activeBranchId = normalizedBranch
        isMultiBranchRole = multiBranch

        val restRef = db.collection("restaurants").document(tenantId)

        // 1. Orders Operational Metadata (timeline, assignedChef, SLA prep time, priority)
        val ordersQuery: Query = if (!multiBranch && normalizedBranch != "default") {
            restRef.collection("orders").whereEqualTo("branchId", normalizedBranch)
        } else {
            restRef.collection("orders")
        }
        registrations += ordersQuery.addSnapshotListener { snap, err ->
            if (err != null) {
                Log.w(tag, "Orders meta listener warning: ${err.message}")
                return@addSnapshotListener
            }
            val list = snap?.documents?.mapNotNull { doc ->
                val data = doc.data ?: return@mapNotNull null
                val rawBranch = data["branchId"] as? String
                if (multiBranch && normalizedBranch != "default" && !rawBranch.isNullOrBlank() && rawBranch != normalizedBranch) {
                    return@mapNotNull null
                }
                val docId = doc.id
                val canonicalOrderId = (data["orderId"] as? String)?.takeIf { it.isNotBlank() } ?: docId
                docIdByOrderId[canonicalOrderId] = docId
                docIdByOrderId[docId] = docId
                val createdAt = parseMillis(data["createdAt"]) ?: System.currentTimeMillis()
                val rawTimeline = (data["timeline"] as? List<*>)?.mapNotNull { entry ->
                    val map = entry as? Map<*, *> ?: return@mapNotNull null
                    KitchenTimelineEvent(
                        id = (map["id"] as? String).orEmpty().ifBlank { UUID.randomUUID().toString() },
                        orderId = (data["orderNumber"] as? String)?.ifBlank { canonicalOrderId } ?: canonicalOrderId,
                        type = (map["type"] as? String).orEmpty().ifBlank { "STATUS_UPDATE" },
                        title = (map["title"] as? String).orEmpty().ifBlank { "Order Updated" },
                        description = (map["description"] as? String).orEmpty(),
                        performedBy = (map["performedBy"] as? String).orEmpty().ifBlank { "SYSTEM" },
                        timestampMillis = parseMillis(map["timestamp"]) ?: createdAt
                    )
                } ?: emptyList()

                OrderOperationalMeta(
                    orderId = canonicalOrderId,
                    orderNumber = (data["orderNumber"] as? String).orEmpty().ifBlank { canonicalOrderId.takeLast(6).uppercase() },
                    rawStatus = (data["status"] as? String).orEmpty().uppercase().ifBlank { "NEW" },
                    tableNumber = (data["tableNumber"] as? String)
                        ?: (data["tableName"] as? String)
                        ?: (data["tableId"] as? String)
                        ?: "",
                    orderType = (data["orderType"] as? String) ?: "Dine-in",
                    totalAmount = (data["totalAmount"] as? Number)?.toDouble()
                        ?: (data["total"] as? Number)?.toDouble() ?: 0.0,
                    createdAtMillis = createdAt,
                    cookingStartedAtMillis = parseMillis(data["cookingStartedAt"]),
                    readyAtMillis = parseMillis(data["readyAt"]),
                    estimatedPrepTimeMins = (data["estimatedPrepTime"] as? Number)?.toInt() ?: 15,
                    assignedChefId = data["assignedChefId"] as? String,
                    assignedChefName = data["assignedChefName"] as? String,
                    priority = (data["priority"] as? String).orEmpty().ifBlank { "normal" },
                    pauseReason = data["pauseReason"] as? String,
                    pausedAtMillis = parseMillis(data["pausedAt"]),
                    recallReason = data["recallReason"] as? String,
                    kitchenNotes = (data["kitchenNotes"] as? String) ?: (data["notes"] as? String),
                    timeline = rawTimeline
                )
            } ?: emptyList()

            _allOrderMetas.value = list
            _orderMetaMap.value = list.associateBy { it.orderId }
        }

        // 2. Menu Items (Walk-in Catalog + Prepared Batch Inventory)
        registrations += restRef.collection("menu").document("default").collection("items")
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.w(tag, "Menu listener warning: ${err.message}")
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { doc ->
                    val data = doc.data ?: return@mapNotNull null
                    val prepMethod = (data["preparationMethod"] as? String)
                        ?: (data["productionMode"] as? String)
                        ?: ""
                    val isBatch = prepMethod.equals("batch", ignoreCase = true) ||
                        prepMethod.equals("Batch Production", ignoreCase = true) ||
                        (data["isBatchProduction"] as? Boolean == true)
                    val availableFlag = (data["isAvailable"] as? Boolean)
                        ?: (data["available"] as? Boolean)
                        ?: true
                    MenuBatchItem(
                        id = doc.id,
                        name = (data["name"] as? String).orEmpty().ifBlank { doc.id },
                        category = (data["category"] as? String)
                            ?: (data["categoryName"] as? String)
                            ?: "Main Course",
                        price = (data["price"] as? Number)?.toDouble() ?: 0.0,
                        isVeg = (data["isVeg"] as? Boolean) ?: true,
                        station = (data["station"] as? String)
                            ?: (data["kitchenStation"] as? String)
                            ?: (data["category"] as? String)
                            ?: "Main Course",
                        preparationMethod = prepMethod.ifBlank { "made_to_order" },
                        isBatchProduction = isBatch,
                        availableServings = (data["availableServings"] as? Number)?.toInt() ?: 0,
                        defaultBatchSize = (data["defaultBatchSize"] as? Number)?.toInt() ?: 50,
                        lowStockThreshold = (data["lowStockThreshold"] as? Number)?.toInt() ?: 10,
                        isAvailable = availableFlag,
                        lastPreparedBy = data["lastPreparedBy"] as? String,
                        lastPreparedAtMillis = parseMillis(data["lastPreparedAt"])
                    )
                }?.sortedBy { it.name.lowercase() } ?: emptyList()
                _menuItems.value = list
            }

        // 3. Kitchen Ingredients Inventory
        val invQuery: Query = if (!multiBranch && normalizedBranch != "default") {
            restRef.collection("inventory").whereEqualTo("branchId", normalizedBranch)
        } else {
            restRef.collection("inventory")
        }
        registrations += invQuery.addSnapshotListener { snap, err ->
            if (err != null) {
                Log.w(tag, "Inventory listener warning: ${err.message}")
                return@addSnapshotListener
            }
            val list = snap?.documents?.mapNotNull { doc ->
                val data = doc.data ?: return@mapNotNull null
                val rawBranch = data["branchId"] as? String
                if (multiBranch && normalizedBranch != "default" && !rawBranch.isNullOrBlank() && rawBranch != normalizedBranch) {
                    return@mapNotNull null
                }
                val curr = (data["currentStock"] as? Number)?.toDouble() ?: 0.0
                val min = (data["minimumStock"] as? Number)?.toDouble() ?: 0.0
                StockIngredient(
                    id = doc.id,
                    name = (data["name"] as? String).orEmpty().ifBlank { "Unnamed Ingredient" },
                    category = (data["category"] as? String).orEmpty().ifBlank { "Other" },
                    unit = (data["unit"] as? String).orEmpty().ifBlank { "kg" },
                    currentStock = curr,
                    minimumStock = min,
                    reorderLevel = (data["reorderLevel"] as? Number)?.toDouble() ?: (min * 2.0),
                    storageLocation = (data["storageLocation"] as? String).orEmpty().ifBlank { "Dry Storage" },
                    purchaseCost = (data["purchaseCost"] as? Number)?.toDouble() ?: 0.0,
                    status = (data["status"] as? String)?.takeIf { it.isNotBlank() }
                        ?: InventoryStatusCalculator.calculateStatus(curr, min),
                    branchId = rawBranch,
                    lastReceivedMillis = parseMillis(data["lastReceivedDate"]),
                    updatedAtMillis = parseMillis(data["updatedAt"]) ?: System.currentTimeMillis()
                )
            }?.sortedBy { it.name.lowercase() } ?: emptyList()
            _ingredients.value = list
        }

        // 4. Stock Movements Ledger
        val movQuery: Query = if (!multiBranch && normalizedBranch != "default") {
            restRef.collection("stockMovements").whereEqualTo("branchId", normalizedBranch)
        } else {
            restRef.collection("stockMovements")
        }
        registrations += movQuery.addSnapshotListener { snap, err ->
            if (err != null) {
                Log.w(tag, "Movements listener warning: ${err.message}")
                return@addSnapshotListener
            }
            val list = snap?.documents?.mapNotNull { doc ->
                val data = doc.data ?: return@mapNotNull null
                StockMovement(
                    id = doc.id,
                    ingredientId = (data["ingredientId"] as? String).orEmpty(),
                    ingredientName = (data["ingredientName"] as? String).orEmpty().ifBlank { "Ingredient" },
                    quantity = (data["quantity"] as? Number)?.toDouble() ?: 0.0,
                    previousStock = (data["previousStock"] as? Number)?.toDouble() ?: 0.0,
                    newStock = (data["newStock"] as? Number)?.toDouble() ?: 0.0,
                    unit = (data["unit"] as? String).orEmpty().ifBlank { "kg" },
                    type = (data["type"] as? String).orEmpty().ifBlank { "adjustment" },
                    reason = (data["reason"] as? String).orEmpty(),
                    submittedByName = (data["submittedByName"] as? String).orEmpty().ifBlank { "Kitchen Staff" },
                    timestampMillis = parseMillis(data["timestamp"]) ?: System.currentTimeMillis()
                )
            }?.sortedByDescending { it.timestampMillis } ?: emptyList()
            _stockMovements.value = list
        }

        // 5. Prepared Batches History
        val batchQuery: Query = if (!multiBranch && normalizedBranch != "default") {
            restRef.collection("preparedBatchesHistory").whereEqualTo("branchId", normalizedBranch)
        } else {
            restRef.collection("preparedBatchesHistory")
        }
        registrations += batchQuery.addSnapshotListener { snap, err ->
            if (err != null) {
                Log.w(tag, "Prepared batch history warning: ${err.message}")
                return@addSnapshotListener
            }
            val list = snap?.documents?.mapNotNull { doc ->
                val data = doc.data ?: return@mapNotNull null
                PreparedBatchHistoryItem(
                    id = doc.id,
                    itemId = (data["itemId"] as? String).orEmpty(),
                    itemName = (data["itemName"] as? String).orEmpty().ifBlank { "Dish" },
                    portionsAdded = (data["portionsAdded"] as? Number)?.toInt() ?: 0,
                    portionsDiscarded = (data["portionsDiscarded"] as? Number)?.toInt() ?: 0,
                    type = (data["type"] as? String).orEmpty().ifBlank { "refill" },
                    reason = data["reason"] as? String,
                    preparedBy = (data["preparedBy"] as? String).orEmpty().ifBlank { "Kitchen Staff" },
                    timestampMillis = parseMillis(data["timestamp"]) ?: System.currentTimeMillis()
                )
            }?.sortedByDescending { it.timestampMillis } ?: emptyList()
            _batchHistory.value = list
        }

        // 6. Kitchen Employees (Staff Roster for Chef Assignment & Performance)
        registrations += db.collection("employees")
            .whereEqualTo("tenantId", tenantId)
            .whereEqualTo("status", "active")
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.w(tag, "Employees listener warning: ${err.message}")
                    return@addSnapshotListener
                }
                val kitchenRoles = setOf("kitchen", "chef", "kitchen_staff", "cook", "head_chef", "line_cook")
                val list = snap?.documents?.mapNotNull { doc ->
                    val data = doc.data ?: return@mapNotNull null
                    val role = (data["role"] as? String).orEmpty().trim().lowercase()
                    if (role !in kitchenRoles) return@mapNotNull null
                    val empBranch = data["branchId"] as? String
                    if (normalizedBranch != "default" && !empBranch.isNullOrBlank() && empBranch != normalizedBranch) {
                        return@mapNotNull null
                    }
                    KitchenEmployee(
                        id = doc.id,
                        name = (data["name"] as? String) ?: (data["displayName"] as? String) ?: "Chef",
                        role = (data["role"] as? String).orEmpty().replace("_", " ").uppercase(),
                        shift = (data["shift"] as? String).orEmpty().ifBlank { "Morning Shift" },
                        status = (data["status"] as? String).orEmpty(),
                        branchId = empBranch
                    )
                } ?: emptyList()
                _employees.value = list
            }

        // 7. Satisfaction Ratings (Chef Rating computation)
        registrations += restRef.collection("satisfactionRatings")
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.w(tag, "Ratings listener warning: ${err.message}")
                    return@addSnapshotListener
                }
                val map = HashMap<String, Double>()
                snap?.documents?.forEach { doc ->
                    val data = doc.data ?: return@forEach
                    val orderId = data["orderId"] as? String ?: return@forEach
                    val rating = (data["rating"] as? Number)?.toDouble()
                        ?: (data["score"] as? Number)?.toDouble()
                        ?: return@forEach
                    map[orderId] = rating
                }
                _ratingsByOrderId.value = map
            }
    }

    fun stop() {
        registrations.forEach { runCatching { it.remove() } }
        registrations.clear()
        docIdByOrderId.clear()
        activeTenantId = ""
    }

    /**
     * Direct atomic Firestore transaction for instant real-time sync across Mobile, Tablet, and Web Laptop (~50-150ms).
     */
    suspend fun updateOrderItemsInstant(
        orderId: String,
        targetItemIds: List<String>,
        newStatus: String,
        performedBy: String
    ): Result<String> = runCatching {
        val tenantId = activeTenantId.takeIf { it.isNotBlank() } ?: error("No tenant active")
        if (targetItemIds.isEmpty()) error("No items selected")
        val targetSet = targetItemIds.toSet()
        val cleanTarget = newStatus.trim().uppercase()
        val nowIso = formatUtcIso(Date())
        val actualDocId = resolveDocId(orderId)
        val docRef = db.collection("restaurants").document(tenantId)
            .collection("orders").document(actualDocId)

        val (derivedOrderStatus, updatedCount) = db.runTransaction { tx ->
            val snap = tx.get(docRef)
            if (!snap.exists()) error("Order $orderId not found in Firestore")
            val data = snap.data ?: emptyMap<String, Any>()
            val docOrderId = (data["orderId"] as? String)?.takeIf { it.isNotBlank() } ?: snap.id
            val rawItems = (data["items"] as? List<*>) ?: emptyList<Any>()

            var changed = 0
            val nextItems = rawItems.mapIndexed { idx, raw ->
                if (raw !is Map<*, *>) return@mapIndexed raw
                val mutable = HashMap<String, Any?>()
                raw.forEach { (k, v) -> if (k is String) mutable[k] = v }

                val oItemId = (mutable["orderItemId"] as? String)?.takeIf { it.isNotBlank() }
                val idField = (mutable["id"] as? String)?.takeIf { it.isNotBlank() }
                val itemIdField = (mutable["itemId"] as? String)?.takeIf { it.isNotBlank() }
                val menuItemIdField = (mutable["menuItemId"] as? String)?.takeIf { it.isNotBlank() }
                val fallbackId = "${docOrderId}_item_${idx + 1}"
                val altFallbackId = "${snap.id}_item_${idx + 1}"

                val isMatch = listOfNotNull(oItemId, idField, itemIdField, menuItemIdField, fallbackId, altFallbackId)
                    .any { it in targetSet }

                if (isMatch) {
                    changed++
                    mutable["status"] = cleanTarget
                    mutable["prepStatus"] = cleanTarget
                    when (cleanTarget) {
                        "PREPARING" -> if (mutable["preparationStartedAt"] == null) mutable["preparationStartedAt"] = nowIso
                        "READY" -> mutable["readyAt"] = nowIso
                        "SERVED" -> mutable["servedAt"] = nowIso
                        "ON_HOLD", "PAUSED" -> mutable["pausedAt"] = nowIso
                    }
                }
                mutable
            }

            if (changed == 0) error("Selected items were not found in order")

            // Derive order-level status matching Web & KitchenOrderStatusDeriver
            val activeStatuses = nextItems.mapNotNull { entry ->
                val map = entry as? Map<*, *> ?: return@mapNotNull null
                val st = ((map["status"] as? String) ?: (map["prepStatus"] as? String) ?: "NOT_STARTED").uppercase()
                if (st == "CANCELLED") null else st
            }
            val nextOrderStatus = when {
                activeStatuses.isEmpty() -> "CANCELLED"
                activeStatuses.all { it == "SERVED" || it == "COMPLETED" || it == "DELIVERED" } -> "SERVED"
                activeStatuses.all { it == "READY" || it == "SERVED" || it == "COMPLETED" } -> "READY"
                activeStatuses.any { it == "READY" || it == "SERVED" } -> "PARTIALLY_READY"
                activeStatuses.any { it == "PREPARING" || it == "COOKING" } -> "PREPARING"
                else -> "NEW"
            }

            val existingTimeline = (data["timeline"] as? List<*>)?.toMutableList() ?: mutableListOf()
            existingTimeline.add(
                mapOf(
                    "id" to UUID.randomUUID().toString(),
                    "type" to if (nextOrderStatus == "READY") "READY" else "PREPARING",
                    "title" to if (changed == 1) "Dish -> $cleanTarget" else "$changed Dishes -> $cleanTarget",
                    "description" to "Updated $changed item(s) to $cleanTarget.",
                    "performedBy" to performedBy,
                    "timestamp" to nowIso
                )
            )

            val prevVersion = (data["orderVersion"] as? Number)?.toLong() ?: 1L
            val updates = hashMapOf<String, Any?>(
                "items" to nextItems,
                "status" to nextOrderStatus,
                "orderVersion" to (prevVersion + 1L),
                "updatedAt" to nowIso,
                "timeline" to existingTimeline
            )
            if (nextOrderStatus == "PREPARING" && data["cookingStartedAt"] == null) {
                updates["cookingStartedAt"] = nowIso
            }
            if (nextOrderStatus == "READY" && data["readyAt"] == null) {
                updates["readyAt"] = nowIso
            }

            tx.update(docRef, updates)
            nextOrderStatus to changed
        }.await()

        _operationMessage.value = "Updated $updatedCount item(s) to $cleanTarget"
        derivedOrderStatus
    }

    private fun formatUtcIso(date: Date): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(date)
    }

    suspend fun assignChef(
        orderId: String,
        chefId: String?,
        chefName: String?,
        performedBy: String
    ): Result<Unit> = runCatching {
        val tenantId = activeTenantId.takeIf { it.isNotBlank() } ?: error("No tenant active")
        val updates = hashMapOf<String, Any?>(
            "assignedChefId" to chefId,
            "assignedChefName" to chefName,
            "updatedAt" to FieldValue.serverTimestamp(),
            "timeline" to FieldValue.arrayUnion(
                timelineEntry(
                    type = "CHEF_ASSIGNED",
                    title = if (chefName != null) "Assigned to $chefName" else "Chef Unassigned",
                    description = if (chefName != null) "Order assigned to chef $chefName." else "Chef assignment cleared.",
                    performedBy = performedBy
                )
            )
        )
        db.collection("restaurants").document(tenantId)
            .collection("orders").document(resolveDocId(orderId))
            .update(updates)
            .await()
        _operationMessage.value = if (chefName != null) "Assigned to $chefName" else "Chef unassigned"
    }

    suspend fun pauseOrder(orderId: String, reason: String, performedBy: String): Result<Unit> = runCatching {
        val tenantId = activeTenantId.takeIf { it.isNotBlank() } ?: error("No tenant active")
        val cleanReason = reason.trim().ifBlank { "Kitchen Hold" }
        val updates = hashMapOf<String, Any?>(
            "status" to "PAUSED",
            "pauseReason" to cleanReason,
            "pausedAt" to Timestamp.now(),
            "updatedAt" to FieldValue.serverTimestamp(),
            "timeline" to FieldValue.arrayUnion(
                timelineEntry(
                    type = "ORDER_PAUSED",
                    title = "Ticket Placed On Hold",
                    description = "Paused: $cleanReason",
                    performedBy = performedBy
                )
            )
        )
        db.collection("restaurants").document(tenantId)
            .collection("orders").document(resolveDocId(orderId))
            .update(updates)
            .await()
        _operationMessage.value = "Ticket put on hold"
    }

    suspend fun resumeOrder(orderId: String, performedBy: String): Result<Unit> = runCatching {
        val tenantId = activeTenantId.takeIf { it.isNotBlank() } ?: error("No tenant active")
        val updates = hashMapOf<String, Any?>(
            "status" to "PREPARING",
            "pauseReason" to FieldValue.delete(),
            "resumedAt" to Timestamp.now(),
            "updatedAt" to FieldValue.serverTimestamp(),
            "timeline" to FieldValue.arrayUnion(
                timelineEntry(
                    type = "ORDER_RESUMED",
                    title = "Ticket Resumed",
                    description = "Cooking resumed in kitchen.",
                    performedBy = performedBy
                )
            )
        )
        db.collection("restaurants").document(tenantId)
            .collection("orders").document(resolveDocId(orderId))
            .update(updates)
            .await()
        _operationMessage.value = "Ticket resumed"
    }

    suspend fun recallOrder(orderId: String, reason: String, performedBy: String): Result<Unit> = runCatching {
        val tenantId = activeTenantId.takeIf { it.isNotBlank() } ?: error("No tenant active")
        val cleanReason = reason.trim().ifBlank { "Recalled back to kitchen" }
        val updates = hashMapOf<String, Any?>(
            "status" to "PREPARING",
            "recallReason" to cleanReason,
            "recalledAt" to Timestamp.now(),
            "updatedAt" to FieldValue.serverTimestamp(),
            "timeline" to FieldValue.arrayUnion(
                timelineEntry(
                    type = "ORDER_RECALLED",
                    title = "Ticket Recalled",
                    description = "Recalled: $cleanReason",
                    performedBy = performedBy
                )
            )
        )
        db.collection("restaurants").document(tenantId)
            .collection("orders").document(resolveDocId(orderId))
            .update(updates)
            .await()
        _operationMessage.value = "Order recalled to active kitchen"
    }

    suspend fun updatePriority(orderId: String, priority: String, performedBy: String): Result<Unit> = runCatching {
        val tenantId = activeTenantId.takeIf { it.isNotBlank() } ?: error("No tenant active")
        val clean = priority.lowercase().takeIf { it in setOf("normal", "high", "critical") } ?: "normal"
        val updates = hashMapOf<String, Any?>(
            "priority" to clean,
            "updatedAt" to FieldValue.serverTimestamp(),
            "timeline" to FieldValue.arrayUnion(
                timelineEntry(
                    type = "PRIORITY_CHANGED",
                    title = "Priority set to ${clean.uppercase()}",
                    description = "Kitchen priority updated to $clean.",
                    performedBy = performedBy
                )
            )
        )
        db.collection("restaurants").document(tenantId)
            .collection("orders").document(resolveDocId(orderId))
            .update(updates)
            .await()
        _operationMessage.value = "Priority updated: ${clean.uppercase()}"
    }

    suspend fun updateKitchenNotes(orderId: String, notes: String): Result<Unit> = runCatching {
        val tenantId = activeTenantId.takeIf { it.isNotBlank() } ?: error("No tenant active")
        db.collection("restaurants").document(tenantId)
            .collection("orders").document(resolveDocId(orderId))
            .update(
                mapOf(
                    "kitchenNotes" to notes.trim(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            .await()
        _operationMessage.value = "Kitchen instructions saved"
    }

    suspend fun prepareBatch(
        item: MenuBatchItem,
        portionsToAdd: Int,
        performedBy: String
    ): Result<Unit> = runCatching {
        val tenantId = activeTenantId.takeIf { it.isNotBlank() } ?: error("No tenant active")
        if (portionsToAdd <= 0) error("Portions must be positive")
        val newServings = max(0, item.availableServings) + portionsToAdd
        val restRef = db.collection("restaurants").document(tenantId)

        // Strict firestore.rules menu item kitchen allowlist:
        // ['isAvailable', 'available', 'availability', 'availableServings', 'lowStockThreshold', 'status', 'updatedAt', 'updatedBy']
        restRef.collection("menu").document("default")
            .collection("items").document(item.id)
            .update(
                mapOf(
                    "availableServings" to newServings,
                    "isAvailable" to true,
                    "available" to true,
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "updatedBy" to performedBy
                )
            )
            .await()

        restRef.collection("preparedBatchesHistory")
            .add(
                mapOf(
                    "itemId" to item.id,
                    "itemName" to item.name,
                    "portionsAdded" to portionsToAdd,
                    "portionsDiscarded" to 0,
                    "type" to "refill",
                    "reason" to "Batch prepared in mobile kitchen",
                    "preparedBy" to performedBy,
                    "branchId" to activeBranchId,
                    "timestamp" to Timestamp.now()
                )
            )
            .await()

        _operationMessage.value = "Added +$portionsToAdd servings of ${item.name}"
    }

    suspend fun reduceOrWasteBatch(
        item: MenuBatchItem,
        portions: Int,
        type: String,
        reason: String,
        performedBy: String
    ): Result<Unit> = runCatching {
        val tenantId = activeTenantId.takeIf { it.isNotBlank() } ?: error("No tenant active")
        if (portions <= 0) error("Portions must be positive")
        val newServings = max(0, item.availableServings - portions)
        val restRef = db.collection("restaurants").document(tenantId)

        restRef.collection("menu").document("default")
            .collection("items").document(item.id)
            .update(
                mapOf(
                    "availableServings" to newServings,
                    "isAvailable" to (newServings > 0),
                    "available" to (newServings > 0),
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "updatedBy" to performedBy
                )
            )
            .await()

        restRef.collection("preparedBatchesHistory")
            .add(
                mapOf(
                    "itemId" to item.id,
                    "itemName" to item.name,
                    "portionsAdded" to 0,
                    "portionsDiscarded" to portions,
                    "type" to type,
                    "reason" to reason.ifBlank { if (type == "waste") "Kitchen spoilage/waste" else "Manual reduction" },
                    "preparedBy" to performedBy,
                    "branchId" to activeBranchId,
                    "timestamp" to Timestamp.now()
                )
            )
            .await()

        _operationMessage.value = "Updated ${item.name} ($newServings left)"
    }

    suspend fun addIngredient(
        name: String,
        category: String,
        unit: String,
        currentStock: Double,
        minimumStock: Double,
        reorderLevel: Double,
        storageLocation: String,
        purchaseCost: Double,
        performedByUid: String,
        performedByName: String,
        performedByRole: String
    ): Result<Unit> = runCatching {
        val tenantId = activeTenantId.takeIf { it.isNotBlank() } ?: error("No tenant active")
        val cleanName = name.trim()
        if (cleanName.isBlank()) error("Ingredient name is required")
        val restRef = db.collection("restaurants").document(tenantId)
        val newDoc = restRef.collection("inventory").document()
        val now = Timestamp.now()
        val status = InventoryStatusCalculator.calculateStatus(currentStock, minimumStock)

        val payload = hashMapOf<String, Any?>(
            "id" to newDoc.id,
            "name" to cleanName,
            "category" to category.ifBlank { "Other" },
            "unit" to unit.ifBlank { "kg" },
            "currentStock" to max(0.0, currentStock),
            "minimumStock" to max(0.0, minimumStock),
            "reorderLevel" to max(0.0, reorderLevel),
            "storageLocation" to storageLocation.ifBlank { "Dry Storage" },
            "purchaseCost" to max(0.0, purchaseCost),
            "status" to status,
            "branchId" to activeBranchId,
            "createdAt" to now,
            "updatedAt" to now,
            "lastReceivedDate" to if (currentStock > 0) now else null
        )
        newDoc.set(payload).await()

        if (currentStock > 0) {
            val movDoc = restRef.collection("stockMovements").document()
            movDoc.set(
                mapOf(
                    "id" to movDoc.id,
                    "tenantId" to tenantId,
                    "branchId" to activeBranchId,
                    "ingredientId" to newDoc.id,
                    "ingredientName" to cleanName,
                    "quantity" to currentStock,
                    "previousStock" to 0.0,
                    "newStock" to currentStock,
                    "unit" to unit.ifBlank { "kg" },
                    "type" to "purchase",
                    "reason" to "Initial Stock",
                    "submittedBy" to performedByUid,
                    "submittedByName" to performedByName,
                    "performedByRole" to performedByRole,
                    "timestamp" to now
                )
            ).await()
        }

        _operationMessage.value = "Added $cleanName to Inventory"
    }

    suspend fun recordStockAction(
        ingredient: StockIngredient,
        quantity: Double,
        actionType: String, // receive | deduct | waste | adjust
        reason: String,
        performedByUid: String,
        performedByName: String,
        performedByRole: String
    ): Result<Unit> = runCatching {
        val tenantId = activeTenantId.takeIf { it.isNotBlank() } ?: error("No tenant active")
        if (quantity < 0 || (actionType != "adjust" && quantity <= 0)) {
            error("Enter a valid quantity")
        }
        val prev = ingredient.currentStock
        val next = when (actionType) {
            "receive" -> prev + quantity
            "deduct", "waste" -> max(0.0, prev - quantity)
            "adjust" -> max(0.0, quantity)
            else -> prev
        }
        val movType = when (actionType) {
            "receive" -> "purchase"
            "deduct" -> "usage"
            "waste" -> "waste"
            else -> "adjustment"
        }
        val newStatus = InventoryStatusCalculator.calculateStatus(next, ingredient.minimumStock)
        val now = Timestamp.now()
        val restRef = db.collection("restaurants").document(tenantId)

        val invUpdate = hashMapOf<String, Any?>(
            "currentStock" to next,
            "status" to newStatus,
            "updatedAt" to now
        )
        if (actionType == "receive") {
            invUpdate["lastReceivedDate"] = now
        }
        restRef.collection("inventory").document(ingredient.id).update(invUpdate).await()

        val movDoc = restRef.collection("stockMovements").document()
        movDoc.set(
            mapOf(
                "id" to movDoc.id,
                "tenantId" to tenantId,
                "branchId" to (ingredient.branchId ?: activeBranchId),
                "ingredientId" to ingredient.id,
                "ingredientName" to ingredient.name,
                "quantity" to quantity,
                "previousStock" to prev,
                "newStock" to next,
                "unit" to ingredient.unit,
                "type" to movType,
                "reason" to reason.ifBlank { movType.replaceFirstChar { it.uppercase() } },
                "submittedBy" to performedByUid,
                "submittedByName" to performedByName,
                "performedByRole" to performedByRole,
                "timestamp" to now
            )
        ).await()

        if (actionType == "waste") {
            restRef.collection("waste").add(
                mapOf(
                    "ingredientId" to ingredient.id,
                    "ingredientName" to ingredient.name,
                    "quantity" to quantity,
                    "unit" to ingredient.unit,
                    "reason" to reason.lowercase().ifBlank { "spoilage" },
                    "valueLost" to (quantity * ingredient.purchaseCost),
                    "submittedBy" to performedByUid,
                    "submittedByName" to performedByName,
                    "performedByRole" to performedByRole,
                    "notes" to reason,
                    "branchId" to (ingredient.branchId ?: activeBranchId),
                    "timestamp" to now
                )
            ).await()
        }

        _operationMessage.value = "${ingredient.name}: ${formatQty(next)} ${ingredient.unit}"
    }

    suspend fun seedDefaultPantryEssentials(
        performedByUid: String,
        performedByName: String,
        performedByRole: String
    ): Result<Unit> = runCatching {
        val tenantId = activeTenantId.takeIf { it.isNotBlank() } ?: error("No tenant active")
        val restRef = db.collection("restaurants").document(tenantId)
        val now = Timestamp.now()
        val batch = db.batch()

        InventoryStatusCalculator.defaultPantryEssentials.forEach { tmpl ->
            val doc = restRef.collection("inventory").document()
            val status = InventoryStatusCalculator.calculateStatus(tmpl.currentStock, tmpl.minimumStock)
            batch.set(
                doc,
                mapOf(
                    "id" to doc.id,
                    "name" to tmpl.name,
                    "category" to tmpl.category,
                    "unit" to tmpl.unit,
                    "currentStock" to tmpl.currentStock,
                    "minimumStock" to tmpl.minimumStock,
                    "reorderLevel" to tmpl.reorderLevel,
                    "storageLocation" to tmpl.storageLocation,
                    "purchaseCost" to tmpl.purchaseCost,
                    "status" to status,
                    "branchId" to activeBranchId,
                    "createdAt" to now,
                    "updatedAt" to now,
                    "lastReceivedDate" to now
                )
            )
            val movDoc = restRef.collection("stockMovements").document()
            batch.set(
                movDoc,
                mapOf(
                    "id" to movDoc.id,
                    "tenantId" to tenantId,
                    "branchId" to activeBranchId,
                    "ingredientId" to doc.id,
                    "ingredientName" to tmpl.name,
                    "quantity" to tmpl.currentStock,
                    "previousStock" to 0.0,
                    "newStock" to tmpl.currentStock,
                    "unit" to tmpl.unit,
                    "type" to "purchase",
                    "reason" to "Seeded Pantry Essentials",
                    "submittedBy" to performedByUid,
                    "submittedByName" to performedByName,
                    "performedByRole" to performedByRole,
                    "timestamp" to now
                )
            )
        }
        batch.commit().await()
        _operationMessage.value = "Seeded 12 Pantry Essentials"
    }

    private fun timelineEntry(
        type: String,
        title: String,
        description: String,
        performedBy: String
    ): Map<String, Any> = mapOf(
        "id" to UUID.randomUUID().toString(),
        "type" to type,
        "title" to title,
        "description" to description,
        "performedBy" to performedBy,
        "timestamp" to Timestamp.now()
    )

    private fun parseMillis(raw: Any?): Long? = when (raw) {
        is Timestamp -> raw.toDate().time
        is Date -> raw.time
        is Number -> raw.toLong()
        is Map<*, *> -> {
            val secs = (raw["seconds"] as? Number)?.toLong() ?: (raw["_seconds"] as? Number)?.toLong()
            secs?.let { it * 1000L }
        }
        else -> null
    }

    private fun formatQty(v: Double): String {
        return if (v % 1.0 == 0.0) v.toInt().toString() else String.format("%.1f", v)
    }
}
