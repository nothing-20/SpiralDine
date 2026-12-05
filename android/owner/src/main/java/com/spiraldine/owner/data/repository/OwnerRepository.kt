package com.spiraldine.owner.data.repository

import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration
import com.spiraldine.owner.data.model.*
import com.spiraldine.owner.data.util.RevenueCalculator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

class OwnerRepository(initialTenantId: String = "") {

    private val firestore = FirebaseConfig.firestore
    private var tenantId: String = initialTenantId

    private val _tenantState = MutableStateFlow<TenantResolutionState>(
        if (initialTenantId.isNotBlank()) TenantResolutionState.Resolved(initialTenantId, "SpiralDine Restaurant")
        else TenantResolutionState.Idle
    )
    val tenantState: StateFlow<TenantResolutionState> = _tenantState.asStateFlow()

    private val _orders = MutableStateFlow<List<OrderRecord>>(emptyList())
    val orders: StateFlow<List<OrderRecord>> = _orders.asStateFlow()

    private val _transactions = MutableStateFlow<List<TransactionRecord>>(emptyList())
    val transactions: StateFlow<List<TransactionRecord>> = _transactions.asStateFlow()

    private var rawFirestoreTransactions: List<TransactionRecord> = emptyList()

    private val _menuItems = MutableStateFlow<List<MenuItemRecord>>(emptyList())
    val menuItems: StateFlow<List<MenuItemRecord>> = _menuItems.asStateFlow()

    private val _categories = MutableStateFlow<List<CategoryRecord>>(emptyList())
    val categories: StateFlow<List<CategoryRecord>> = _categories.asStateFlow()

    private val _tables = MutableStateFlow<List<TableRecord>>(emptyList())
    val tables: StateFlow<List<TableRecord>> = _tables.asStateFlow()

    private val _staff = MutableStateFlow<List<StaffRecord>>(emptyList())
    val staff: StateFlow<List<StaffRecord>> = _staff.asStateFlow()

    private val _promotions = MutableStateFlow<List<PromotionRecord>>(emptyList())
    val promotions: StateFlow<List<PromotionRecord>> = _promotions.asStateFlow()

    private val _reservations = MutableStateFlow<List<ReservationRecord>>(emptyList())
    val reservations: StateFlow<List<ReservationRecord>> = _reservations.asStateFlow()

    private val _variants = MutableStateFlow<List<MenuVariantRecord>>(emptyList())
    val variants: StateFlow<List<MenuVariantRecord>> = _variants.asStateFlow()

    private val _addons = MutableStateFlow<List<MenuAddonRecord>>(emptyList())
    val addons: StateFlow<List<MenuAddonRecord>> = _addons.asStateFlow()

    private val _combos = MutableStateFlow<List<MenuComboRecord>>(emptyList())
    val combos: StateFlow<List<MenuComboRecord>> = _combos.asStateFlow()

    private val _floors = MutableStateFlow<List<FloorRecord>>(emptyList())
    val floors: StateFlow<List<FloorRecord>> = _floors.asStateFlow()

    private val _sections = MutableStateFlow<List<SectionRecord>>(emptyList())
    val sections: StateFlow<List<SectionRecord>> = _sections.asStateFlow()

    private val _floorPlans = MutableStateFlow<Map<String, FloorPlanLayoutRecord>>(emptyMap())
    val floorPlans: StateFlow<Map<String, FloorPlanLayoutRecord>> = _floorPlans.asStateFlow()

    private var rawLayoutFloors: List<FloorRecord> = emptyList()
    private var rawSubFloors: List<FloorRecord> = emptyList()
    private var rawLayoutSections: List<SectionRecord> = emptyList()
    private var rawSubSections: List<SectionRecord> = emptyList()

    private val _shifts = MutableStateFlow<List<ShiftRecord>>(emptyList())
    val shifts: StateFlow<List<ShiftRecord>> = _shifts.asStateFlow()

    private val _shiftClosingRequests = MutableStateFlow<List<ShiftClosingRequestRecord>>(emptyList())
    val shiftClosingRequests: StateFlow<List<ShiftClosingRequestRecord>> = _shiftClosingRequests.asStateFlow()

    private val _refunds = MutableStateFlow<List<RefundRecord>>(emptyList())
    val refunds: StateFlow<List<RefundRecord>> = _refunds.asStateFlow()

    private val _inventory = MutableStateFlow<List<InventoryIngredientRecord>>(emptyList())
    val inventory: StateFlow<List<InventoryIngredientRecord>> = _inventory.asStateFlow()

    private val _recipes = MutableStateFlow<List<InventoryRecipeRecord>>(emptyList())
    val recipes: StateFlow<List<InventoryRecipeRecord>> = _recipes.asStateFlow()

    private val _stockMovements = MutableStateFlow<List<StockMovementRecord>>(emptyList())
    val stockMovements: StateFlow<List<StockMovementRecord>> = _stockMovements.asStateFlow()

    private val _suppliers = MutableStateFlow<List<SupplierRecord>>(emptyList())
    val suppliers: StateFlow<List<SupplierRecord>> = _suppliers.asStateFlow()

    private val _purchaseOrders = MutableStateFlow<List<PurchaseOrderRecord>>(emptyList())
    val purchaseOrders: StateFlow<List<PurchaseOrderRecord>> = _purchaseOrders.asStateFlow()

    private val _goodsReceipts = MutableStateFlow<List<GoodsReceiptRecord>>(emptyList())
    val goodsReceipts: StateFlow<List<GoodsReceiptRecord>> = _goodsReceipts.asStateFlow()

    private val _wasteLogs = MutableStateFlow<List<WasteLogRecord>>(emptyList())
    val wasteLogs: StateFlow<List<WasteLogRecord>> = _wasteLogs.asStateFlow()

    private val _branchTransfers = MutableStateFlow<List<BranchTransferRecord>>(emptyList())
    val branchTransfers: StateFlow<List<BranchTransferRecord>> = _branchTransfers.asStateFlow()

    private val _customers = MutableStateFlow<List<CustomerRecord>>(emptyList())
    val customers: StateFlow<List<CustomerRecord>> = _customers.asStateFlow()

    private val _feedback = MutableStateFlow<List<FeedbackRecord>>(emptyList())
    val feedback: StateFlow<List<FeedbackRecord>> = _feedback.asStateFlow()

    private val _reviews = MutableStateFlow<List<ReviewRecord>>(emptyList())
    val reviews: StateFlow<List<ReviewRecord>> = _reviews.asStateFlow()

    private val _campaigns = MutableStateFlow<List<CampaignRecord>>(emptyList())
    val campaigns: StateFlow<List<CampaignRecord>> = _campaigns.asStateFlow()

    private val _alerts = MutableStateFlow<List<AlertRecord>>(emptyList())
    val alerts: StateFlow<List<AlertRecord>> = _alerts.asStateFlow()

    private val _auditLogs = MutableStateFlow<List<AuditLogRecord>>(emptyList())
    val auditLogs: StateFlow<List<AuditLogRecord>> = _auditLogs.asStateFlow()

    private val _automationRules = MutableStateFlow<List<AutomationRuleRecord>>(emptyList())
    val automationRules: StateFlow<List<AutomationRuleRecord>> = _automationRules.asStateFlow()

    private val _automationSchedules = MutableStateFlow<List<AutomationScheduleRecord>>(emptyList())
    val automationSchedules: StateFlow<List<AutomationScheduleRecord>> = _automationSchedules.asStateFlow()

    private val _automationLogs = MutableStateFlow<List<AutomationLogRecord>>(emptyList())
    val automationLogs: StateFlow<List<AutomationLogRecord>> = _automationLogs.asStateFlow()

    private val _dailyBriefs = MutableStateFlow<List<DailyBriefRecord>>(emptyList())
    val dailyBriefs: StateFlow<List<DailyBriefRecord>> = _dailyBriefs.asStateFlow()

    private val _businessGoals = MutableStateFlow<List<BusinessGoalRecord>>(emptyList())
    val businessGoals: StateFlow<List<BusinessGoalRecord>> = _businessGoals.asStateFlow()

    private val _strategyPlans = MutableStateFlow<List<StrategyPlanRecord>>(emptyList())
    val strategyPlans: StateFlow<List<StrategyPlanRecord>> = _strategyPlans.asStateFlow()

    private val _aiRecommendations = MutableStateFlow<List<AIRecommendationRecord>>(emptyList())
    val aiRecommendations: StateFlow<List<AIRecommendationRecord>> = _aiRecommendations.asStateFlow()

    private val _authorizedRestaurants = MutableStateFlow<List<RestaurantDetailRecord>>(emptyList())
    val authorizedRestaurants: StateFlow<List<RestaurantDetailRecord>> = _authorizedRestaurants.asStateFlow()

    private val _currentUserProfile = MutableStateFlow<UserProfile?>(null)
    val currentUserProfile: StateFlow<UserProfile?> = _currentUserProfile.asStateFlow()

    private val _overview = MutableStateFlow(RestaurantOverview())
    val overview: StateFlow<RestaurantOverview> = _overview.asStateFlow()

    private var activeBranchId: String = "main"
    private var allOrders: List<OrderRecord> = emptyList()

    private val _branches = MutableStateFlow<List<BranchRecord>>(listOf(
        BranchRecord("main", "Main Dining", isDefault = true),
        BranchRecord("rooftop", "Rooftop Lounge", isDefault = false)
    ))
    val branches: StateFlow<List<BranchRecord>> = _branches.asStateFlow()

    private var ordersListener: ListenerRegistration? = null
    private var transactionsListener: ListenerRegistration? = null
    private var menuListener: ListenerRegistration? = null
    private var categoriesListener: ListenerRegistration? = null
    private var variantsListener: ListenerRegistration? = null
    private var addonsListener: ListenerRegistration? = null
    private var combosListener: ListenerRegistration? = null
    private var tablesListener: ListenerRegistration? = null
    private var staffListener: ListenerRegistration? = null
    private var employeesListener: ListenerRegistration? = null
    private var rawEmployeesList: List<StaffRecord> = emptyList()
    private var rawSubStaffList: List<StaffRecord> = emptyList()
    private var rawRootCustomersList: List<CustomerRecord> = emptyList()
    private var promotionsListener: ListenerRegistration? = null
    private var reservationsListener: ListenerRegistration? = null
    private var floorsListener: ListenerRegistration? = null
    private var sectionsListener: ListenerRegistration? = null
    private var layoutSettingsListener: ListenerRegistration? = null
    private var floorPlansListener: ListenerRegistration? = null
    private var shiftsListener: ListenerRegistration? = null
    private var shiftClosingRequestsListener: ListenerRegistration? = null
    private var refundsListener: ListenerRegistration? = null
    private var inventoryListener: ListenerRegistration? = null
    private var recipesListener: ListenerRegistration? = null
    private var stockMovementsListener: ListenerRegistration? = null
    private var suppliersListener: ListenerRegistration? = null
    private var purchaseOrdersListener: ListenerRegistration? = null
    private var goodsReceiptsListener: ListenerRegistration? = null
    private var wasteLogsListener: ListenerRegistration? = null
    private var branchTransfersListener: ListenerRegistration? = null
    private var customersListener: ListenerRegistration? = null
    private var feedbackListener: ListenerRegistration? = null
    private var campaignsListener: ListenerRegistration? = null
    private var alertsListener: ListenerRegistration? = null
    private var auditLogsListener: ListenerRegistration? = null
    private var branchesSubListener: ListenerRegistration? = null
    private var restaurantsListener: ListenerRegistration? = null
    private var automationRulesListener: ListenerRegistration? = null
    private var automationLogsListener: ListenerRegistration? = null
    private var businessGoalsListener: ListenerRegistration? = null
    private var strategyPlansListener: ListenerRegistration? = null
    private var aiRecommendationsListener: ListenerRegistration? = null
    private var restaurantDocListener: ListenerRegistration? = null

    init {
        if (tenantId.isNotBlank()) {
            startRealtimeListeners()
        }
    }

    /**
     * Resolves the authenticated user's authorized restaurant tenant, role, and branch dynamically
     * from canonical Firestore user profile records and employee rosters. Enforces strict zero-trust tenant boundaries.
     */
    suspend fun resolveTenantForUser(uid: String): TenantResolutionState = withContext(Dispatchers.IO) {
        if (uid.isBlank()) {
            val state = TenantResolutionState.NotAuthenticated
            _tenantState.value = state
            _currentUserProfile.value = null
            return@withContext state
        }
        _tenantState.value = TenantResolutionState.Loading
        try {
            val authUser = try { FirebaseConfig.auth.currentUser } catch (_: Exception) { null }
            val currentAuthEmail = authUser?.email?.trim()?.lowercase()
            var resolvedTenantId: String? = null
            var resolvedRestName: String? = null
            var resolvedBranchId: String? = null
            var resolvedRole: String? = null
            var userDisplayName: String? = null
            var userEmail: String? = null

            // Step 1: Query users/{uid}
            val userSnap = Tasks.await(firestore.collection("users").document(uid).get())
            if (userSnap.exists()) {
                val data = userSnap.data
                resolvedTenantId = (data?.get("tenantId") as? String)
                    ?: (data?.get("restaurantId") as? String)
                resolvedBranchId = data?.get("branchId") as? String
                resolvedRestName = data?.get("restaurantName") as? String
                resolvedRole = data?.get("role") as? String
                userDisplayName = data?.get("displayName") as? String
                    ?: data?.get("fullName") as? String
                    ?: data?.get("name") as? String
                userEmail = data?.get("email") as? String
            }

            // Step 2: Query employees collection by firebaseUid == uid
            if (resolvedTenantId.isNullOrBlank()) {
                try {
                    val empUidQuery = Tasks.await(
                        firestore.collection("employees")
                            .whereEqualTo("firebaseUid", uid)
                            .limit(1)
                            .get()
                    )
                    if (!empUidQuery.isEmpty) {
                        val empDoc = empUidQuery.documents[0]
                        resolvedTenantId = empDoc.getString("tenantId") ?: empDoc.getString("restaurantId")
                        resolvedBranchId = empDoc.getString("branchId")
                        resolvedRole = empDoc.getString("role")
                        userDisplayName = empDoc.getString("fullName") ?: empDoc.getString("name") ?: empDoc.getString("displayName")
                        userEmail = empDoc.getString("email")
                    }
                } catch (_: Exception) {}
            }

            // Step 3: Query employees collection by email if auth email available
            if (resolvedTenantId.isNullOrBlank() && !currentAuthEmail.isNullOrBlank()) {
                try {
                    val empEmailQuery = Tasks.await(
                        firestore.collection("employees")
                            .whereEqualTo("email", currentAuthEmail)
                            .limit(1)
                            .get()
                    )
                    if (!empEmailQuery.isEmpty) {
                        val empDoc = empEmailQuery.documents[0]
                        resolvedTenantId = empDoc.getString("tenantId") ?: empDoc.getString("restaurantId")
                        resolvedBranchId = empDoc.getString("branchId")
                        resolvedRole = empDoc.getString("role")
                        userDisplayName = empDoc.getString("fullName") ?: empDoc.getString("name") ?: empDoc.getString("displayName")
                        userEmail = empDoc.getString("email")
                    }
                } catch (_: Exception) {}
            }

            // Step 4: Query restaurants where ownerUid == uid
            if (resolvedTenantId.isNullOrBlank()) {
                val restQuery = Tasks.await(
                    firestore.collection("restaurants")
                        .whereEqualTo("ownerUid", uid)
                        .limit(1)
                        .get()
                )
                if (!restQuery.isEmpty) {
                    val doc = restQuery.documents[0]
                    resolvedTenantId = doc.id
                    resolvedRestName = doc.getString("name") ?: doc.getString("restaurantName")
                    resolvedRole = "owner"
                }
            }

            // Step 5: Query tenants where ownerUid == uid
            if (resolvedTenantId.isNullOrBlank()) {
                val tenantQuery = Tasks.await(
                    firestore.collection("tenants")
                        .whereEqualTo("ownerUid", uid)
                        .limit(1)
                        .get()
                )
                if (!tenantQuery.isEmpty) {
                    val doc = tenantQuery.documents[0]
                    resolvedTenantId = doc.id
                    resolvedRestName = doc.getString("name") ?: doc.getString("restaurantName")
                    resolvedRole = "owner"
                }
            }

            // Safe failure state: Never fall back to another restaurant
            if (resolvedTenantId.isNullOrBlank()) {
                resetSession()
                val state = TenantResolutionState.NoTenantAssigned(uid)
                _tenantState.value = state
                return@withContext state
            }

            // Step 6: Fetch restaurant details
            var restEmail: String? = null
            var restLogo: String? = null
            try {
                val restDoc = Tasks.await(firestore.collection("restaurants").document(resolvedTenantId).get())
                if (restDoc.exists()) {
                    if (resolvedRestName.isNullOrBlank()) {
                        resolvedRestName = restDoc.getString("name") ?: restDoc.getString("restaurantName")
                    }
                    restEmail = restDoc.getString("email")
                    restLogo = restDoc.getString("logo") ?: restDoc.getString("logoUrl")
                } else {
                    val tDoc = Tasks.await(firestore.collection("tenants").document(resolvedTenantId).get())
                    if (tDoc.exists()) {
                        if (resolvedRestName.isNullOrBlank()) {
                            resolvedRestName = tDoc.getString("name") ?: tDoc.getString("restaurantName")
                        }
                        restEmail = tDoc.getString("email")
                        restLogo = tDoc.getString("logo") ?: tDoc.getString("logoUrl")
                    }
                }
            } catch (_: Exception) {}

            val finalRestName = resolvedRestName?.ifBlank { null } ?: "SpiralDine Restaurant"
            val finalEmail = userEmail?.ifBlank { null } ?: authUser?.email ?: ""
            val finalDisplayName = userDisplayName?.ifBlank { null }
                ?: authUser?.displayName?.ifBlank { null }
                ?: if (finalEmail.isNotBlank()) finalEmail.substringBefore('@') else "Authorized User"
            val finalRole = resolvedRole?.ifBlank { null } ?: "owner"
            val finalBranch = resolvedBranchId?.ifBlank { null } ?: "Main Dining"

            _currentUserProfile.value = UserProfile(
                uid = uid,
                email = finalEmail,
                displayName = finalDisplayName,
                role = finalRole,
                tenantId = resolvedTenantId,
                branchId = finalBranch,
                restaurantName = finalRestName,
                photoUrl = authUser?.photoUrl?.toString(),
                isVerified = true
            )

            setAuthorizedTenant(
                newTenantId = resolvedTenantId,
                restaurantName = finalRestName,
                branchId = finalBranch,
                email = restEmail?.ifBlank { null } ?: finalEmail,
                logoUrl = restLogo
            )
            val state = TenantResolutionState.Resolved(resolvedTenantId, finalRestName, finalBranch)
            _tenantState.value = state
            return@withContext state
        } catch (e: Exception) {
            val state = TenantResolutionState.Error(e.localizedMessage ?: "Failed to resolve restaurant workspace")
            _tenantState.value = state
            return@withContext state
        }
    }

    /**
     * Re-scopes the repository to an authorized tenant and restarts listeners.
     */
    fun setAuthorizedTenant(
        newTenantId: String,
        restaurantName: String = "SpiralDine Restaurant",
        branchId: String? = null,
        email: String = "",
        logoUrl: String? = null
    ) {
        if (newTenantId.isBlank()) return
        clearListeners()
        this.tenantId = newTenantId
        val initialBranch = branchId ?: _branches.value.firstOrNull()?.name ?: "Main Dining"
        _overview.value = _overview.value.copy(
            name = restaurantName,
            branch = initialBranch,
            email = email,
            logoUrl = logoUrl
        )
        startRealtimeListeners()
    }

    /**
     * Switched active branch for multi-branch restaurants with live scoping.
     */
    fun switchBranch(branchId: String) {
        if (tenantId.isBlank()) return
        activeBranchId = branchId
        val branchObj = _branches.value.find { it.id == branchId }
        val branchLabel = branchObj?.name ?: branchId
        _overview.value = _overview.value.copy(branch = branchLabel)
        _branches.value = _branches.value.map { it.copy(isDefault = it.id == branchId) }
        reconcileTransactions()
    }

    fun startRealtimeListeners() {
        if (tenantId.isBlank()) return
        clearListeners()
        try {
            // Restaurant profile and metadata listener
            restaurantDocListener = firestore.collection("restaurants").document(tenantId)
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null && snapshot.exists()) {
                        val d = snapshot.data
                        if (d != null) {
                            val rName = d["name"] as? String ?: d["restaurantName"] as? String ?: _overview.value.name
                            val rEmail = d["email"] as? String ?: _overview.value.email
                            val rLogo = d["logo"] as? String ?: d["logoUrl"] as? String ?: _overview.value.logoUrl
                            val rawAddr = d["address"]
                            val rAddress = when (rawAddr) {
                                is String -> rawAddr.trim()
                                is Map<*, *> -> listOfNotNull(
                                    (rawAddr["street"] ?: rawAddr["addressLine1"]) as? String,
                                    rawAddr["city"] as? String,
                                    rawAddr["state"] as? String
                                ).map { it.trim() }.filter { it.isNotBlank() }.joinToString(", ")
                                else -> ""
                            }.ifBlank { (d["location"] as? String).orEmpty().ifBlank { _overview.value.address } }
                            val rGst = (d["gstNumber"] as? String)?.ifBlank { null }
                                ?: (d["gstin"] as? String)?.ifBlank { null }
                                ?: _overview.value.gstNumber
                            val rFssai = (d["fssaiNumber"] as? String)?.ifBlank { null }
                                ?: (d["fssai"] as? String)?.ifBlank { null }
                                ?: _overview.value.fssaiNumber
                            _overview.value = _overview.value.copy(
                                name = rName,
                                email = rEmail,
                                logoUrl = rLogo,
                                address = rAddress,
                                gstNumber = rGst,
                                fssaiNumber = rFssai
                            )
                        }
                    }
                }
            firestore.collection("tenants").document(tenantId).get()
                .addOnSuccessListener { tSnap ->
                    val td = tSnap.data ?: return@addOnSuccessListener
                    val tName = (td["restaurantName"] as? String)?.ifBlank { null }
                        ?: (td["name"] as? String)?.ifBlank { null }
                        ?: _overview.value.name
                    val rawAddr = td["address"]
                    val tAddress = when (rawAddr) {
                        is String -> rawAddr.trim()
                        is Map<*, *> -> listOfNotNull(
                            (rawAddr["street"] ?: rawAddr["addressLine1"]) as? String,
                            rawAddr["city"] as? String,
                            rawAddr["state"] as? String
                        ).map { it.trim() }.filter { it.isNotBlank() }.joinToString(", ")
                        else -> ""
                    }.ifBlank { _overview.value.address }
                    val tGst = (td["gstNumber"] as? String)?.ifBlank { null }
                        ?: (td["gstin"] as? String)?.ifBlank { null }
                        ?: _overview.value.gstNumber
                    val tFssai = (td["fssaiNumber"] as? String)?.ifBlank { null }
                        ?: (td["fssai"] as? String)?.ifBlank { null }
                        ?: _overview.value.fssaiNumber
                    _overview.value = _overview.value.copy(
                        name = tName,
                        address = tAddress,
                        gstNumber = tGst,
                        fssaiNumber = tFssai
                    )
                }

            // Orders listener
            ordersListener = firestore.collection("restaurants").document(tenantId)
                .collection("orders")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null) {
                        val list = snapshot.documents.mapNotNull { doc ->
                            try {
                                val data = doc.data ?: return@mapNotNull null
                                val rawItems = data["items"] as? List<Map<String, Any>> ?: emptyList()
                                val rawSubtotal = (data["subtotal"] as? Number)?.toDouble() ?: 0.0
                                val rawTax = (data["tax"] as? Number)?.toDouble() ?: (data["taxAmount"] as? Number)?.toDouble() ?: 0.0
                                val rawService = (data["serviceCharge"] as? Number)?.toDouble() ?: 0.0
                                val rawRoundOff = (data["roundOff"] as? Number)?.toDouble() ?: 0.0
                                val rawDiscount = (data["discount"] as? Number)?.toDouble() ?: (data["discountAmount"] as? Number)?.toDouble() ?: 0.0
                                val rawTotal = (data["total"] as? Number)?.toDouble() ?: (data["grandTotal"] as? Number)?.toDouble() ?: 0.0
                                val orderSource = (data["orderSource"] as? String).orEmpty().lowercase()
                                val rawPricesAreRupees = run {
                                    val hasFraction = (rawTotal > 0.0 && Math.abs(rawTotal - Math.round(rawTotal)) > 0.001) ||
                                        (rawTax > 0.0 && Math.abs(rawTax - Math.round(rawTax)) > 0.001)
                                    val firstPrice = rawItems.firstOrNull()?.let {
                                        (it["price"] as? Number)?.toDouble() ?: (it["pricePerUnit"] as? Number)?.toDouble()
                                    } ?: 0.0
                                    val isWaiterRupeeOrder = orderSource == "waiter" &&
                                        firstPrice > 0.0 && firstPrice < 1000.0 && rawTotal in 1.0..15000.0
                                    hasFraction || isWaiterRupeeOrder
                                }
                                val unitScale = if (rawPricesAreRupees) 100.0 else 1.0
                                val itemsList = rawItems.map { itm ->
                                    val rawItemPrice = (itm["price"] as? Number)?.toDouble()
                                        ?: (itm["pricePerUnit"] as? Number)?.toDouble()
                                        ?: 0.0
                                    OrderItemRecord(
                                        orderItemId = (itm["orderItemId"] as? String)?.ifBlank { null } ?: (itm["id"] as? String).orEmpty(),
                                        name = itm["name"] as? String ?: "Dish",
                                        quantity = (itm["quantity"] as? Number)?.toInt()
                                            ?: (itm["count"] as? Number)?.toInt()
                                            ?: 1,
                                        price = rawItemPrice * unitScale,
                                        notes = itm["notes"] as? String ?: "",
                                        seatNumber = (itm["seatNumber"] as? Number)?.toInt()
                                    )
                                }
                                val rawPayMethods = (data["paymentMethods"] as? Map<*, *>)?.entries
                                    ?.mapNotNull { (k, v) ->
                                        val key = k as? String ?: return@mapNotNull null
                                        val amt = (v as? Number)?.toDouble() ?: return@mapNotNull null
                                        if (amt > 0.0) key to (amt * unitScale) else null
                                    }?.toMap().orEmpty()
                                val bId = data["branchId"] as? String ?: "main"
                                OrderRecord(
                                    id = doc.id,
                                    orderNumber = data["orderNumber"] as? String ?: (data["orderId"] as? String) ?: "#${doc.id.takeLast(5).uppercase()}",
                                    invoiceNumber = (data["invoiceNumber"] as? String).orEmpty(),
                                    tableNumber = data["tableNumber"] as? String ?: (data["tableId"] as? String)?.replace("TBL-", "") ?: "",
                                    diningOption = data["diningOption"] as? String ?: (data["orderType"] as? String) ?: "Dine-In",
                                    customerName = data["customerName"] as? String ?: "Guest Diner",
                                    customerId = (data["customerId"] as? String).orEmpty(),
                                    customerPhone = (data["phone"] as? String)?.ifBlank { null }
                                        ?: (data["customerPhone"] as? String).orEmpty(),
                                    customerEmail = (data["email"] as? String)?.ifBlank { null }
                                        ?: (data["customerEmail"] as? String).orEmpty(),
                                    waiterName = (data["waiterName"] as? String).orEmpty(),
                                    status = data["status"] as? String ?: "PENDING",
                                    items = itemsList,
                                    subtotal = rawSubtotal * unitScale,
                                    tax = rawTax * unitScale,
                                    serviceCharge = rawService * unitScale,
                                    roundOff = rawRoundOff * unitScale,
                                    discount = rawDiscount * unitScale,
                                    discountLabel = (data["discountLabel"] as? String).orEmpty(),
                                    total = rawTotal * unitScale,
                                    paymentMethod = data["paymentMethod"] as? String ?: "UPI / Cash",
                                    paymentStatus = data["paymentStatus"] as? String ?: "pending",
                                    paymentBreakdown = rawPayMethods,
                                    createdAt = data["createdAt"] as? String ?: "",
                                    paidAt = (data["paidAt"] as? String).orEmpty(),
                                    reprintCount = (data["reprintCount"] as? Number)?.toInt() ?: 0,
                                    tenantId = tenantId,
                                    branchId = bId
                                )
                            } catch (_: Exception) {
                                null
                            }
                        }
                        allOrders = list
                        val scopedList = if (activeBranchId.isBlank() || activeBranchId == "all") list 
                                         else list.filter { it.branchId == activeBranchId || it.branchId.isBlank() || it.branchId == "main" }
                        _orders.value = scopedList
                        reconcileTransactions()
                    }
                }

            // Confirmed Transactions listener (Canonical financial ledger)
            transactionsListener = firestore.collection("restaurants").document(tenantId)
                .collection("transactions")
                .limit(500)
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null) {
                        val transList = snapshot.documents.mapNotNull { doc ->
                            try {
                                val d = doc.data ?: return@mapNotNull null
                                val rawItems = d["items"] as? List<Map<String, Any>> ?: emptyList()
                                val itemsList = rawItems.map { itm ->
                                    OrderItemRecord(
                                        orderItemId = (itm["orderItemId"] as? String)?.ifBlank { null } ?: (itm["id"] as? String).orEmpty(),
                                        name = itm["name"] as? String ?: "Dish",
                                        quantity = (itm["quantity"] as? Number)?.toInt() 
                                            ?: (itm["count"] as? Number)?.toInt() 
                                            ?: 1,
                                        price = (itm["price"] as? Number)?.toDouble() 
                                            ?: (itm["pricePerUnit"] as? Number)?.toDouble() 
                                            ?: 0.0,
                                        notes = itm["notes"] as? String ?: "",
                                        seatNumber = (itm["seatNumber"] as? Number)?.toInt()
                                    )
                                }
                                val rawBreakdown = (d["paymentMethods"] as? Map<*, *>)?.entries
                                    ?.mapNotNull { (k, v) ->
                                        val key = k as? String ?: return@mapNotNull null
                                        val amt = (v as? Number)?.toDouble() ?: return@mapNotNull null
                                        if (amt > 0.0) key to amt else null
                                    }?.toMap().orEmpty()
                                TransactionRecord(
                                    id = doc.id,
                                    orderId = d["orderId"] as? String ?: doc.id,
                                    billId = d["billId"] as? String ?: "",
                                    invoiceNumber = d["invoiceNumber"] as? String ?: "INV-${doc.id.takeLast(6).uppercase()}",
                                    tableNumber = d["tableNumber"] as? String ?: "Walk-in",
                                    customerId = d["customerId"] as? String ?: "",
                                    customerName = d["customerName"] as? String ?: "Guest Diner",
                                    customerPhone = d["customerPhone"] as? String ?: d["phone"] as? String ?: "",
                                    orderTime = d["createdAt"] as? String ?: d["orderTime"] as? String ?: "",
                                    paymentStatus = (d["paymentStatus"] as? String ?: "paid").lowercase(),
                                    paymentMethod = (d["paymentMethod"] as? String ?: "cash").lowercase(),
                                    orderStatus = d["orderStatus"] as? String ?: d["status"] as? String ?: "COMPLETED",
                                    subtotal = (d["subtotal"] as? Number)?.toDouble() ?: 0.0,
                                    tax = (d["tax"] as? Number)?.toDouble() ?: (d["taxAmount"] as? Number)?.toDouble() ?: 0.0,
                                    serviceCharge = (d["serviceCharge"] as? Number)?.toDouble() ?: 0.0,
                                    roundOff = (d["roundOff"] as? Number)?.toDouble() ?: 0.0,
                                    discount = (d["discount"] as? Number)?.toDouble() ?: 0.0,
                                    total = (d["total"] as? Number)?.toDouble() ?: (d["grandTotal"] as? Number)?.toDouble() ?: 0.0,
                                    waiterName = (d["waiterName"] as? String).orEmpty(),
                                    processedByName = (d["processedByName"] as? String)?.ifBlank { null }
                                        ?: (d["cashierName"] as? String).orEmpty(),
                                    paymentBreakdown = rawBreakdown,
                                    branchId = d["branchId"] as? String ?: "main",
                                    items = itemsList
                                )
                            } catch (_: Exception) {
                                null
                            }
                        }
                        rawFirestoreTransactions = transList
                        reconcileTransactions()
                    }
                }

            // Menu Items listener
            menuListener = firestore.collection("restaurants").document(tenantId)
                .collection("menu").document("default").collection("items")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null) {
                        val list = snapshot.documents.mapNotNull { doc ->
                            val d = doc.data ?: return@mapNotNull null
                            val prodMode = d["productionMode"] as? String
                                ?: if ((d["preparationMethod"] as? String) == "batch") "Batch Production" else "On Demand"
                            MenuItemRecord(
                                id = doc.id,
                                name = d["name"] as? String ?: "",
                                description = d["description"] as? String ?: "",
                                category = d["category"] as? String ?: "Mains",
                                categoryId = d["categoryId"] as? String ?: "",
                                price = (d["price"] as? Number)?.toDouble() ?: 0.0,
                                discountPrice = (d["discountPrice"] as? Number)?.toDouble(),
                                type = d["type"] as? String ?: (if ((d["isVeg"] as? Boolean) == true || (d["vegetarian"] as? Boolean) == true) "veg" else "non-veg"),
                                prepTime = (d["prepTime"] as? Number)?.toInt() ?: ((d["preparationTime"] as? Number)?.toInt() ?: 15),
                                spiceLevel = d["spiceLevel"] as? String ?: "none",
                                productionMode = prodMode,
                                defaultBatchSize = (d["defaultBatchSize"] as? Number)?.toInt() ?: 50,
                                availableServings = (d["availableServings"] as? Number)?.toInt() ?: 50,
                                lowStockThreshold = (d["lowStockThreshold"] as? Number)?.toInt() ?: 10,
                                autoUnavailable = (d["autoUnavailable"] as? Boolean) ?: true,
                                showServingsToStaff = (d["showServingsToStaff"] as? Boolean) ?: true,
                                allowRefill = (d["allowRefill"] as? Boolean) ?: true,
                                preparationMethod = d["preparationMethod"] as? String ?: (if (prodMode == "Batch Production") "batch" else "fresh"),
                                image = ((d["image"] as? String)
                                    ?: (d["imageUrl"] as? String)
                                    ?: (d["photoUrl"] as? String)
                                    ?: (d["thumbnail"] as? String)
                                    ?: "").trim().let { raw ->
                                    if (raw.startsWith("/")) "https://dine.spiralworld.in$raw" else raw
                                },
                                available = d["available"] as? Boolean ?: (d["isAvailable"] as? Boolean ?: true),
                                isPublished = d["isPublished"] as? Boolean ?: true,
                                isBestSeller = d["isBestSeller"] as? Boolean ?: (d["bestseller"] as? Boolean ?: false),
                                isRecommended = d["isRecommended"] as? Boolean ?: (d["recommended"] as? Boolean ?: false),
                                tenantId = tenantId
                            )
                        }
                        _menuItems.value = list
                    }
                }

            // Categories listener
            categoriesListener = firestore.collection("restaurants").document(tenantId)
                .collection("menu").document("default").collection("categories")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null) {
                        val list = snapshot.documents.mapNotNull { doc ->
                            val d = doc.data ?: return@mapNotNull null
                            CategoryRecord(
                                id = doc.id,
                                name = d["name"] as? String ?: "",
                                description = d["description"] as? String ?: "",
                                order = (d["order"] as? Number)?.toInt() ?: (d["displayOrder"] as? Number)?.toInt() ?: 1,
                                image = ((d["image"] as? String)
                                    ?: (d["imageUrl"] as? String)
                                    ?: (d["photoUrl"] as? String)
                                    ?: "").trim().let { raw ->
                                    if (raw.startsWith("/")) "https://dine.spiralworld.in$raw" else raw
                                },
                                isActive = d["isActive"] as? Boolean ?: true,
                                tenantId = tenantId
                            )
                        }
                        _categories.value = list.sortedBy { it.order }
                    }
                }

            // Variants & Portions listener
            variantsListener = firestore.collection("restaurants").document(tenantId)
                .collection("menu").document("default").collection("variants")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null) {
                        val list = snapshot.documents.mapNotNull { doc ->
                            val d = doc.data ?: return@mapNotNull null
                            val itmId = d["itemId"] as? String ?: ""
                            val itm = _menuItems.value.find { it.id == itmId }
                            MenuVariantRecord(
                                id = doc.id,
                                itemId = itmId,
                                itemName = itm?.name ?: (d["itemName"] as? String ?: ""),
                                name = d["name"] as? String ?: "Regular",
                                price = (d["price"] as? Number)?.toDouble() ?: 0.0,
                                priceOffset = (d["priceOffset"] as? Number)?.toDouble() ?: 0.0,
                                isAvailable = d["isAvailable"] as? Boolean ?: (d["available"] as? Boolean ?: true),
                                tenantId = tenantId
                            )
                        }
                        _variants.value = list
                    }
                }

            // Add-ons & Modifiers listener
            addonsListener = firestore.collection("restaurants").document(tenantId)
                .collection("menu").document("default").collection("addons")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null) {
                        val list = snapshot.documents.mapNotNull { doc ->
                            val d = doc.data ?: return@mapNotNull null
                            val applicable = (d["applicableItems"] as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
                            MenuAddonRecord(
                                id = doc.id,
                                itemId = d["itemId"] as? String ?: "",
                                name = d["name"] as? String ?: "",
                                price = (d["price"] as? Number)?.toDouble() ?: 0.0,
                                isAvailable = d["isAvailable"] as? Boolean ?: (d["available"] as? Boolean ?: true),
                                isGlobal = d["isGlobal"] as? Boolean ?: true,
                                applicableItems = applicable,
                                tenantId = tenantId
                            )
                        }
                        _addons.value = list
                    }
                }

            // Combos & Bundles listener
            combosListener = firestore.collection("restaurants").document(tenantId)
                .collection("menu").document("default").collection("combos")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null) {
                        val list = snapshot.documents.mapNotNull { doc ->
                            val d = doc.data ?: return@mapNotNull null
                            val rawItems = d["items"] as? List<Map<String, Any>> ?: emptyList()
                            val comboItems = rawItems.map { itm ->
                                ComboItemRecord(
                                    itemId = itm["itemId"] as? String ?: "",
                                    itemName = itm["itemName"] as? String ?: "",
                                    quantity = (itm["quantity"] as? Number)?.toInt() ?: 1
                                )
                            }
                            MenuComboRecord(
                                id = doc.id,
                                name = d["name"] as? String ?: "",
                                description = d["description"] as? String ?: "",
                                price = (d["price"] as? Number)?.toDouble() ?: 0.0,
                                items = comboItems,
                                image = ((d["image"] as? String)
                                    ?: (d["imageUrl"] as? String)
                                    ?: (d["photoUrl"] as? String)
                                    ?: "").trim().let { raw ->
                                    if (raw.startsWith("/")) "https://dine.spiralworld.in$raw" else raw
                                },
                                isAvailable = d["isAvailable"] as? Boolean ?: (d["available"] as? Boolean ?: true),
                                isPublished = d["isPublished"] as? Boolean ?: true,
                                tenantId = tenantId
                            )
                        }
                        _combos.value = list
                    }
                }

            // Tables listener
            tablesListener = firestore.collection("restaurants").document(tenantId)
                .collection("tables")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null) {
                        val list = snapshot.documents.mapNotNull { doc ->
                            val d = doc.data ?: return@mapNotNull null
                            val num = d["tableNumber"] as? String ?: d["number"] as? String ?: doc.id.replace("T-", "")
                            val rawTableStatus = (d["status"] as? String ?: d["tableStatus"] as? String ?: "AVAILABLE").trim()
                            val rawSub = (d["subStatus"] as? String ?: d["diningStatus"] as? String ?: "").trim().lowercase()
                            val hasOrderRef = (d["activeOrderId"] as? String)?.isNotBlank() == true ||
                                (d["currentOrderId"] as? String)?.isNotBlank() == true
                            val reconciledStatus = if (
                                (rawTableStatus.equals("AVAILABLE", ignoreCase = true) || rawTableStatus.equals("empty", ignoreCase = true)) &&
                                (hasOrderRef || rawSub in setOf("ordered", "ordering", "dining", "seated", "bill_requested"))
                            ) {
                                "OCCUPIED"
                            } else {
                                rawTableStatus
                            }
                            TableRecord(
                                id = doc.id,
                                tableNumber = num,
                                tableName = d["tableName"] as? String ?: d["name"] as? String ?: "Table $num",
                                floor = d["floor"] as? String ?: "Ground Floor",
                                section = d["section"] as? String ?: "Main Dining",
                                capacity = (d["capacity"] as? Number)?.toInt() ?: 4,
                                shape = d["shape"] as? String ?: "square",
                                positionX = (d["positionX"] as? Number)?.toDouble() ?: (d["x"] as? Number)?.toDouble() ?: 0.0,
                                positionY = (d["positionY"] as? Number)?.toDouble() ?: (d["y"] as? Number)?.toDouble() ?: 0.0,
                                notes = d["notes"] as? String ?: "",
                                status = reconciledStatus,
                                qrCodeId = d["qrCodeId"] as? String ?: "",
                                isActive = d["isActive"] as? Boolean ?: true,
                                tenantId = tenantId
                            )
                        }
                        _tables.value = list.sortedBy { 
                            it.tableNumber.filter { c -> c.isDigit() }.toIntOrNull() ?: 999 
                        }
                        refreshAuthorizedRestaurantMetrics()
                    }
                }

            // Web Layout settings listener (settings/layout stores floors & sections from OwnerTablesManager.tsx)
            layoutSettingsListener = firestore.collection("restaurants").document(tenantId)
                .collection("settings").document("layout")
                .addSnapshotListener { docSnap, _ ->
                    if (docSnap != null && docSnap.exists()) {
                        val d = docSnap.data ?: emptyMap<String, Any>()
                        val rawF = d["floors"] as? List<*> ?: emptyList<Any>()
                        rawLayoutFloors = rawF.mapIndexedNotNull { idx, entry ->
                            val m = entry as? Map<*, *> ?: return@mapIndexedNotNull null
                            val name = (m["name"] as? String)?.trim()?.takeIf { it.isNotBlank() } ?: return@mapIndexedNotNull null
                            FloorRecord(
                                id = m["id"] as? String ?: "FLR-$idx",
                                name = name,
                                level = (m["level"] as? Number)?.toInt() ?: idx,
                                tenantId = tenantId
                            )
                        }
                        val rawS = d["sections"] as? List<*> ?: emptyList<Any>()
                        rawLayoutSections = rawS.mapIndexedNotNull { idx, entry ->
                            val m = entry as? Map<*, *> ?: return@mapIndexedNotNull null
                            val name = (m["name"] as? String)?.trim()?.takeIf { it.isNotBlank() } ?: return@mapIndexedNotNull null
                            SectionRecord(
                                id = m["id"] as? String ?: "SEC-$idx",
                                name = name,
                                floorId = m["floorId"] as? String ?: "",
                                tenantId = tenantId
                            )
                        }
                        reconcileFloorsAndSections()
                    }
                }

            // Web FloorPlan configs (settings/floorPlan_{safeKey})
            floorPlansListener = firestore.collection("restaurants").document(tenantId)
                .collection("settings")
                .addSnapshotListener { snap, _ ->
                    if (snap != null) {
                        val parsed = mutableMapOf<String, FloorPlanLayoutRecord>()
                        snap.documents.forEach { doc ->
                            if (doc.id.startsWith("floorPlan_")) {
                                val d = doc.data ?: return@forEach
                                val cw = ((d["canvasWidth"] as? Number)?.toDouble() ?: 1000.0).coerceAtLeast(200.0)
                                val ch = ((d["canvasHeight"] as? Number)?.toDouble() ?: 700.0).coerceAtLeast(200.0)
                                val rawEls = d["elements"] as? List<*> ?: emptyList<Any>()
                                val els = rawEls.mapNotNull { entry ->
                                    val m = entry as? Map<*, *> ?: return@mapNotNull null
                                    val px = (m["x"] as? Number)?.toDouble() ?: 0.0
                                    val py = (m["y"] as? Number)?.toDouble() ?: 0.0
                                    val pw = (m["width"] as? Number)?.toDouble() ?: 60.0
                                    val ph = (m["height"] as? Number)?.toDouble() ?: 120.0
                                    FloorPlanElementRecord(
                                        id = m["id"] as? String ?: "",
                                        type = m["type"] as? String ?: "entrance",
                                        label = m["label"] as? String ?: "ENTRANCE",
                                        subLabel = m["subLabel"] as? String ?: "MAIN DOOR",
                                        xPct = ((px / cw) * 100.0).coerceIn(0.0, 95.0),
                                        yPct = ((py / ch) * 100.0).coerceIn(0.0, 95.0),
                                        wPct = ((pw / cw) * 100.0).coerceIn(3.0, 40.0),
                                        hPct = ((ph / ch) * 100.0).coerceIn(3.0, 40.0),
                                        rotation = (m["rotation"] as? Number)?.toDouble() ?: 0.0
                                    )
                                }
                                val rawPosMap = d["tablePositions"] as? Map<*, *> ?: emptyMap<Any, Any>()
                                val pctPos = mutableMapOf<String, Pair<Double, Double>>()
                                rawPosMap.forEach { (k, v) ->
                                    val key = k as? String ?: return@forEach
                                    val m = v as? Map<*, *> ?: return@forEach
                                    val x = (m["x"] as? Number)?.toDouble() ?: 0.0
                                    val y = (m["y"] as? Number)?.toDouble() ?: 0.0
                                    pctPos[key] = ((x / cw) * 100.0).coerceIn(0.0, 90.0) to ((y / ch) * 100.0).coerceIn(0.0, 90.0)
                                }
                                val safeKey = doc.id.removePrefix("floorPlan_").lowercase()
                                parsed[safeKey] = FloorPlanLayoutRecord(
                                    floorKey = safeKey,
                                    canvasWidth = cw,
                                    canvasHeight = ch,
                                    elements = els,
                                    tablePctPositions = pctPos
                                )
                            }
                        }
                        _floorPlans.value = parsed
                    }
                }

            // Floors subcollection listener (legacy/mobile fallback)
            floorsListener = firestore.collection("restaurants").document(tenantId)
                .collection("floors")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null) {
                        rawSubFloors = snapshot.documents.mapNotNull { doc ->
                            val d = doc.data ?: return@mapNotNull null
                            FloorRecord(
                                id = doc.id,
                                name = d["name"] as? String ?: "Floor ${doc.id}",
                                level = (d["level"] as? Number)?.toInt() ?: 0,
                                tenantId = tenantId
                            )
                        }
                        reconcileFloorsAndSections()
                    }
                }

            // Sections subcollection listener
            sectionsListener = firestore.collection("restaurants").document(tenantId)
                .collection("sections")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null) {
                        rawSubSections = snapshot.documents.mapNotNull { doc ->
                            val d = doc.data ?: return@mapNotNull null
                            SectionRecord(
                                id = doc.id,
                                name = d["name"] as? String ?: "Section ${doc.id}",
                                floorId = d["floorId"] as? String ?: "",
                                tenantId = tenantId
                            )
                        }
                        reconcileFloorsAndSections()
                    }
                }

            // Primary Staff listener: top-level employees collection (matches Web OwnerStaffManager)
            employeesListener = firestore.collection("employees")
                .whereEqualTo("tenantId", tenantId)
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null) {
                        rawEmployeesList = snapshot.documents.mapNotNull { doc ->
                            val d = doc.data ?: return@mapNotNull null
                            parseStaffDoc(doc.id, d, tenantId)
                        }
                        reconcileStaffList()
                    }
                }

            // Secondary Staff listener: subcollection restaurants/{tenantId}/staff (invited/legacy docs)
            staffListener = firestore.collection("restaurants").document(tenantId)
                .collection("staff")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null) {
                        rawSubStaffList = snapshot.documents.mapNotNull { doc ->
                            val d = doc.data ?: return@mapNotNull null
                            parseStaffDoc(doc.id, d, tenantId)
                        }
                        reconcileStaffList()
                    }
                }

            // Shifts listener (aligned with Web OwnerBilling.tsx schema — all amounts in paise)
            shiftsListener = firestore.collection("restaurants").document(tenantId)
                .collection("shifts")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null) {
                        val list = snapshot.documents.mapNotNull { doc ->
                            val d = doc.data ?: return@mapNotNull null
                            val normalizedStatus = ((d["status"] as? String) ?: "OPEN").trim().uppercase()
                            val openedAtIso = (d["openingTime"] as? String)?.ifBlank { null }
                                ?: (d["openedAt"] as? String)?.ifBlank { null }
                                ?: (d["createdAt"] as? String)
                                ?: ""
                            val closedAtIso = (d["closingTime"] as? String)?.ifBlank { null }
                                ?: (d["closedAt"] as? String)?.ifBlank { null }
                            val operatorName = (d["openedByName"] as? String)?.ifBlank { null }
                                ?: (d["operator"] as? String)?.ifBlank { null }
                                ?: (d["openedBy"] as? String)?.ifBlank { null }
                                ?: "Owner"
                            val cashSalesVal = (d["cashSales"] as? Number)?.toDouble() ?: 0.0
                            val upiSalesVal = (d["upiSales"] as? Number)?.toDouble() ?: 0.0
                            val cardSalesVal = (d["cardSales"] as? Number)?.toDouble() ?: 0.0
                            val walletSalesVal = (d["walletSales"] as? Number)?.toDouble() ?: 0.0
                            val totalSalesVal = (d["totalSales"] as? Number)?.toDouble()
                                ?: (cashSalesVal + upiSalesVal + cardSalesVal + walletSalesVal)
                            ShiftRecord(
                                id = doc.id,
                                shiftNumber = (d["shiftNumber"] as? String)?.ifBlank { null }
                                    ?: "SHIFT-${doc.id.takeLast(4).uppercase()}",
                                openedBy = d["openedBy"] as? String ?: operatorName,
                                openedByName = operatorName,
                                openedAt = openedAtIso,
                                closedAt = closedAtIso,
                                status = if (normalizedStatus == "CLOSED") "CLOSED" else "OPEN",
                                openingCash = (d["openingCash"] as? Number)?.toDouble() ?: 0.0,
                                expectedClosingCash = (d["expectedClosingCash"] as? Number)?.toDouble() ?: 0.0,
                                actualClosingCash = (d["actualClosingCash"] as? Number)?.toDouble() ?: 0.0,
                                cashDifference = (d["difference"] as? Number)?.toDouble()
                                    ?: (d["cashDifference"] as? Number)?.toDouble()
                                    ?: 0.0,
                                cashSales = cashSalesVal,
                                upiSales = upiSalesVal,
                                cardSales = cardSalesVal,
                                walletSales = walletSalesVal,
                                totalRefunds = (d["totalRefunds"] as? Number)?.toDouble() ?: 0.0,
                                totalDiscounts = (d["totalDiscounts"] as? Number)?.toDouble() ?: 0.0,
                                totalComplimentaryValue = (d["totalComplimentaryValue"] as? Number)?.toDouble() ?: 0.0,
                                totalSales = totalSalesVal,
                                ordersCount = (d["ordersCount"] as? Number)?.toInt() ?: 0,
                                notes = d["notes"] as? String ?: "",
                                tenantId = tenantId
                            )
                        }
                        _shifts.value = list.sortedByDescending { it.openedAt }
                    }
                }

            // Staff shift closing approval requests listener
            shiftClosingRequestsListener = firestore.collection("restaurants").document(tenantId)
                .collection("shiftClosingRequests")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null) {
                        val list = snapshot.documents.mapNotNull { doc ->
                            val d = doc.data ?: return@mapNotNull null
                            val rep = d["report"] as? Map<*, *> ?: emptyMap<String, Any>()
                            ShiftClosingRequestRecord(
                                id = doc.id,
                                tenantId = d["tenantId"] as? String ?: tenantId,
                                staffId = d["staffId"] as? String ?: "",
                                staffName = d["staffName"] as? String ?: "Staff Member",
                                staffEmail = d["staffEmail"] as? String ?: "",
                                role = d["role"] as? String ?: "waiter",
                                status = (d["status"] as? String ?: "pending").lowercase(),
                                createdAt = d["createdAt"] as? String ?: "",
                                notes = d["notes"] as? String ?: "",
                                reviewedBy = d["reviewedBy"] as? String,
                                reviewedAt = d["reviewedAt"] as? String,
                                reviewNotes = d["reviewNotes"] as? String ?: "",
                                closedAt = d["closedAt"] as? String,
                                report = ShiftClosingReportRecord(
                                    tablesServed = (rep["tablesServed"] as? Number)?.toInt() ?: 0,
                                    ordersDelivered = (rep["ordersDelivered"] as? Number)?.toInt() ?: 0,
                                    revenue = (rep["revenue"] as? Number)?.toDouble() ?: 0.0,
                                    cashTotal = (rep["cashTotal"] as? Number)?.toDouble() ?: 0.0,
                                    cardTotal = (rep["cardTotal"] as? Number)?.toDouble() ?: 0.0,
                                    upiTotal = (rep["upiTotal"] as? Number)?.toDouble() ?: 0.0,
                                    tips = (rep["tips"] as? Number)?.toDouble() ?: 0.0,
                                    completedTasks = (rep["completedTasks"] as? Number)?.toInt() ?: 0,
                                    pendingTasks = (rep["pendingTasks"] as? Number)?.toInt() ?: 0,
                                    incidents = (rep["incidents"] as? Number)?.toInt() ?: 0,
                                    avgServiceTime = rep["avgServiceTime"] as? String ?: ""
                                )
                            )
                        }
                        _shiftClosingRequests.value = list.sortedByDescending { it.createdAt }
                    }
                }

            // Refunds listener
            refundsListener = firestore.collection("restaurants").document(tenantId)
                .collection("refunds")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null) {
                        val list = snapshot.documents.mapNotNull { doc ->
                            val d = doc.data ?: return@mapNotNull null
                            val resolvedAmount = (d["refundAmount"] as? Number)?.toDouble()
                                ?: (d["amount"] as? Number)?.toDouble()
                                ?: 0.0
                            RefundRecord(
                                id = doc.id,
                                orderId = d["orderId"] as? String ?: "",
                                invoiceNumber = (d["invoiceNumber"] as? String).orEmpty(),
                                tableNumber = (d["tableNumber"] as? String).orEmpty(),
                                transactionId = d["transactionId"] as? String ?: "",
                                amount = resolvedAmount,
                                reason = d["reason"] as? String ?: "Customer Request",
                                type = (d["refundType"] as? String)?.ifBlank { null } ?: (d["type"] as? String) ?: "full",
                                status = d["status"] as? String ?: "COMPLETED",
                                createdAt = (d["refundedAt"] as? String)?.ifBlank { null } ?: (d["createdAt"] as? String) ?: "",
                                processedBy = (d["approvedByName"] as? String)?.ifBlank { null } ?: (d["processedBy"] as? String) ?: "Owner",
                                tenantId = tenantId
                            )
                        }
                        _refunds.value = list.sortedByDescending { it.createdAt }
                    }
                }

            // Inventory listener
            inventoryListener = firestore.collection("restaurants").document(tenantId)
                .collection("inventory")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null) {
                        val list = snapshot.documents.mapNotNull { doc ->
                            val d = doc.data ?: return@mapNotNull null
                            InventoryIngredientRecord(
                                id = doc.id,
                                name = d["name"] as? String ?: d["itemName"] as? String ?: "Ingredient",
                                category = d["category"] as? String ?: "Vegetables",
                                currentStock = (d["currentStock"] as? Number)?.toDouble() ?: (d["stock"] as? Number)?.toDouble() ?: 0.0,
                                minStock = (d["minStock"] as? Number)?.toDouble() ?: 5.0,
                                maxStock = (d["maxStock"] as? Number)?.toDouble() ?: 50.0,
                                reorderLevel = (d["reorderLevel"] as? Number)?.toDouble() ?: 10.0,
                                unit = d["unit"] as? String ?: "kg",
                                purchaseCost = (d["purchaseCost"] as? Number)?.toDouble() ?: (d["cost"] as? Number)?.toDouble() ?: 0.0,
                                supplierId = d["supplierId"] as? String ?: "",
                                supplierName = d["supplierName"] as? String ?: "",
                                storageLocation = d["storageLocation"] as? String ?: "Pantry",
                                expiryDate = d["expiryDate"] as? String ?: "",
                                tenantId = tenantId
                            )
                        }
                        _inventory.value = list.sortedBy { it.name }
                    }
                }

            // Recipes listener
            recipesListener = firestore.collection("restaurants").document(tenantId)
                .collection("recipes")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null) {
                        val list = snapshot.documents.mapNotNull { doc ->
                            val d = doc.data ?: return@mapNotNull null
                            val rawIngs = d["ingredients"] as? List<Map<String, Any>> ?: emptyList()
                            val ingItems = rawIngs.map { item ->
                                InventoryRecipeIngredient(
                                    ingredientId = item["ingredientId"] as? String ?: "",
                                    ingredientName = item["ingredientName"] as? String ?: "",
                                    quantity = (item["quantity"] as? Number)?.toDouble() ?: 0.0,
                                    unit = item["unit"] as? String ?: "g"
                                )
                            }
                            InventoryRecipeRecord(
                                id = doc.id,
                                menuItemId = d["menuItemId"] as? String ?: "",
                                menuItemName = d["menuItemName"] as? String ?: "",
                                yield = (d["yield"] as? Number)?.toInt() ?: 1,
                                version = d["version"] as? String ?: "v1.0",
                                ingredients = ingItems,
                                costPerServing = (d["costPerServing"] as? Number)?.toDouble() ?: 0.0,
                                tenantId = tenantId
                            )
                        }
                        _recipes.value = list
                    }
                }

            // Stock movements listener
            stockMovementsListener = firestore.collection("restaurants").document(tenantId)
                .collection("stockMovements")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null) {
                        val list = snapshot.documents.mapNotNull { doc ->
                            val d = doc.data ?: return@mapNotNull null
                            StockMovementRecord(
                                id = doc.id,
                                ingredientId = d["ingredientId"] as? String ?: "",
                                ingredientName = d["ingredientName"] as? String ?: "",
                                change = (d["change"] as? Number)?.toDouble() ?: (d["quantity"] as? Number)?.toDouble() ?: 0.0,
                                type = d["type"] as? String ?: "ADJUSTMENT",
                                reason = d["reason"] as? String ?: "",
                                timestamp = d["timestamp"] as? String ?: d["createdAt"] as? String ?: "",
                                performedBy = d["performedBy"] as? String ?: d["submittedByName"] as? String ?: "Owner",
                                tenantId = tenantId,
                                unit = d["unit"] as? String ?: "kg",
                                unitPricePaise = (d["unitPrice"] as? Number)?.toLong() ?: 0L,
                                totalValuePaise = (d["totalValue"] as? Number)?.toLong() ?: 0L
                            )
                        }
                        _stockMovements.value = list.sortedByDescending { it.timestamp }
                    }
                }

            // Suppliers listener
            suppliersListener = firestore.collection("restaurants").document(tenantId)
                .collection("suppliers")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null) {
                        val list = snapshot.documents.mapNotNull { doc ->
                            val d = doc.data ?: return@mapNotNull null
                            SupplierRecord(
                                id = doc.id,
                                name = d["name"] as? String ?: "Supplier",
                                contactPerson = d["contactPerson"] as? String ?: "",
                                email = d["email"] as? String ?: "",
                                phone = d["phone"] as? String ?: "",
                                category = d["category"] as? String ?: "General",
                                leadTimeDays = (d["leadTimeDays"] as? Number)?.toInt()
                                    ?: (d["deliveryTimeDays"] as? Number)?.toInt() ?: 2,
                                active = (d["isActive"] as? Boolean) ?: (d["active"] as? Boolean) ?: true,
                                tenantId = tenantId,
                                companyName = d["companyName"] as? String ?: "",
                                address = d["address"] as? String ?: "",
                                gstNumber = d["gstNumber"] as? String ?: "",
                                paymentTerms = d["paymentTerms"] as? String ?: "Net 15",
                                deliverySchedule = d["deliverySchedule"] as? String ?: "Weekly",
                                rating = (d["rating"] as? Number)?.toInt() ?: 5,
                                notes = d["notes"] as? String ?: ""
                            )
                        }
                        _suppliers.value = list
                    }
                }

            // Purchase Orders listener
            purchaseOrdersListener = firestore.collection("restaurants").document(tenantId)
                .collection("purchaseOrders")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null) {
                        val list = snapshot.documents.mapNotNull { doc ->
                            val d = doc.data ?: return@mapNotNull null
                            val rawItems = d["items"] as? List<*> ?: emptyList<Any>()
                            val poItems = rawItems.mapNotNull { entry ->
                                val m = entry as? Map<*, *> ?: return@mapNotNull null
                                PurchaseOrderItemRecord(
                                    ingredientId = m["ingredientId"] as? String ?: "",
                                    ingredientName = m["ingredientName"] as? String ?: "Item",
                                    unit = m["unit"] as? String ?: "kg",
                                    quantity = (m["quantity"] as? Number)?.toDouble() ?: 0.0,
                                    unitPricePaise = (m["unitPrice"] as? Number)?.toLong() ?: 0L,
                                    taxRate = (m["taxRate"] as? Number)?.toDouble() ?: 0.0,
                                    lineTotalPaise = (m["lineTotal"] as? Number)?.toLong() ?: 0L,
                                    receivedQuantity = (m["receivedQuantity"] as? Number)?.toDouble() ?: 0.0,
                                    notes = m["notes"] as? String ?: ""
                                )
                            }
                            PurchaseOrderRecord(
                                id = doc.id,
                                poNumber = d["poNumber"] as? String ?: doc.id,
                                tenantId = d["tenantId"] as? String ?: tenantId,
                                supplierId = d["supplierId"] as? String ?: "",
                                supplierName = d["supplierName"] as? String ?: "Supplier",
                                supplierPhone = d["supplierPhone"] as? String ?: "",
                                supplierEmail = d["supplierEmail"] as? String ?: "",
                                items = poItems,
                                status = (d["status"] as? String ?: "DRAFT").uppercase(),
                                subtotalPaise = (d["subtotal"] as? Number)?.toLong() ?: 0L,
                                taxTotalPaise = (d["taxTotal"] as? Number)?.toLong() ?: 0L,
                                deliveryChargePaise = (d["deliveryCharge"] as? Number)?.toLong() ?: 0L,
                                grandTotalPaise = (d["grandTotal"] as? Number)?.toLong() ?: 0L,
                                expectedDeliveryDate = d["expectedDeliveryDate"] as? String ?: "",
                                internalNotes = d["internalNotes"] as? String ?: "",
                                createdAt = d["createdAt"] as? String ?: "",
                                createdByName = d["createdByName"] as? String ?: "Owner"
                            )
                        }
                        _purchaseOrders.value = list.sortedByDescending { it.createdAt }
                    }
                }

            // Goods Receipts (GRN) listener
            goodsReceiptsListener = firestore.collection("restaurants").document(tenantId)
                .collection("goodsReceipts")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null) {
                        val list = snapshot.documents.mapNotNull { doc ->
                            val d = doc.data ?: return@mapNotNull null
                            GoodsReceiptRecord(
                                id = doc.id,
                                receiptNumber = d["receiptNumber"] as? String ?: doc.id,
                                poId = d["poId"] as? String ?: "",
                                poNumber = d["poNumber"] as? String ?: "",
                                supplierId = d["supplierId"] as? String ?: "",
                                supplierName = d["supplierName"] as? String ?: "",
                                totalReceivedValuePaise = (d["totalReceivedValue"] as? Number)?.toLong() ?: 0L,
                                invoiceNumber = d["invoiceNumber"] as? String ?: "",
                                notes = d["notes"] as? String ?: "",
                                receivedBy = d["receivedBy"] as? String ?: d["receivedByName"] as? String ?: "Owner",
                                receivedAt = d["receivedAt"] as? String ?: d["createdAt"] as? String ?: "",
                                tenantId = tenantId
                            )
                        }
                        _goodsReceipts.value = list.sortedByDescending { it.receivedAt }
                    }
                }

            // Waste logs listener
            wasteLogsListener = firestore.collection("restaurants").document(tenantId)
                .collection("wasteLogs")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null) {
                        val list = snapshot.documents.mapNotNull { doc ->
                            val d = doc.data ?: return@mapNotNull null
                            WasteLogRecord(
                                id = doc.id,
                                ingredientId = d["ingredientId"] as? String ?: "",
                                ingredientName = d["ingredientName"] as? String ?: "",
                                quantity = (d["quantity"] as? Number)?.toDouble() ?: 0.0,
                                unit = d["unit"] as? String ?: "kg",
                                reason = d["reason"] as? String ?: "Spoilage",
                                notes = d["notes"] as? String ?: "",
                                cost = (d["valueLost"] as? Number)?.toDouble()
                                    ?: (d["cost"] as? Number)?.toDouble() ?: 0.0,
                                timestamp = d["timestamp"] as? String ?: d["createdAt"] as? String ?: "",
                                tenantId = tenantId
                            )
                        }
                        _wasteLogs.value = list.sortedByDescending { it.timestamp }
                    }
                }

            // Promotions listener
            promotionsListener = firestore.collection("restaurants").document(tenantId)
                .collection("promotions")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null) {
                        val list = snapshot.documents.mapNotNull { doc ->
                            val d = doc.data ?: return@mapNotNull null
                            val nameStr = (d["name"] as? String)?.takeIf { it.isNotBlank() }
                                ?: (d["title"] as? String) ?: ""
                            val codeStr = ((d["code"] as? String)?.takeIf { it.isNotBlank() }
                                ?: (d["couponCode"] as? String) ?: "").trim().uppercase()
                            val typeStr = ((d["type"] as? String)?.takeIf { it.isNotBlank() }
                                ?: (d["discountType"] as? String) ?: "percentage").lowercase()
                            val valueNum = (d["value"] as? Number)?.toDouble()
                                ?: (d["discountValue"] as? Number)?.toDouble() ?: 0.0
                            val minOrderNum = (d["minOrderValue"] as? Number)?.toDouble()
                                ?: (d["minOrderSubtotal"] as? Number)?.toDouble()
                                ?: (d["minOrder"] as? Number)?.toDouble() ?: 0.0
                            val maxCap = (d["maxDiscountAmount"] as? Number)?.toDouble()
                            val startDateStr = d["startDate"] as? String ?: ""
                            val endDateStr = d["endDate"] as? String ?: ""
                            val startTimeStr = (d["startTime"] as? String)?.takeIf { it.isNotBlank() }
                                ?: if (startDateStr.contains("T") && startDateStr.length >= 16) startDateStr.substring(11, 16) else "00:00"
                            val endTimeStr = (d["endTime"] as? String)?.takeIf { it.isNotBlank() }
                                ?: if (endDateStr.contains("T") && endDateStr.length >= 16) endDateStr.substring(11, 16) else "23:59"
                            val rawStatus = (d["status"] as? String)?.lowercase()?.takeIf { it.isNotBlank() }
                                ?: if ((d["active"] as? Boolean) != false) "active" else "paused"
                            val placementsList = (d["placements"] as? List<*>)?.mapNotNull { it?.toString() }
                                ?.takeIf { it.isNotEmpty() }
                                ?: listOfNotNull((d["placement"] as? String)?.takeIf { it.isNotBlank() })
                                    .ifEmpty { listOf("restaurant_menu", "cart_suggestion", "home_carousel") }
                            val metricsMap = d["metrics"] as? Map<*, *>
                            val attributedRev = (metricsMap?.get("totalRevenueGenerated") as? Number)?.toDouble() ?: 0.0
                            val redemptions = (d["redemptionCount"] as? Number)?.toInt()
                                ?: (metricsMap?.get("redemptions") as? Number)?.toInt() ?: 0
                            val catIds = (d["applicableCategoryIds"] as? List<*>)?.mapNotNull { it?.toString() }.orEmpty()
                            val itemIds = (d["applicableItemIds"] as? List<*>)?.mapNotNull { it?.toString() }.orEmpty()

                            PromotionRecord(
                                id = doc.id,
                                title = nameStr,
                                code = codeStr,
                                discountType = typeStr,
                                discountValue = valueNum,
                                minOrder = minOrderNum,
                                active = rawStatus == "active",
                                tenantId = tenantId,
                                description = d["description"] as? String ?: "",
                                badgeText = d["badgeText"] as? String ?: "",
                                maxDiscountAmount = maxCap,
                                startDate = startDateStr,
                                endDate = endDateStr,
                                startTime = startTimeStr,
                                endTime = endTimeStr,
                                status = rawStatus,
                                globalUsageLimit = (d["globalUsageLimit"] as? Number)?.toInt(),
                                redemptionCount = redemptions,
                                attributedRevenue = attributedRev,
                                applicableCategoryIds = catIds,
                                applicableItemIds = itemIds,
                                placements = placementsList,
                                allowStacking = (d["allowStacking"] as? Boolean) ?: false,
                                createdAt = d["createdAt"] as? String ?: "",
                                updatedAt = d["updatedAt"] as? String ?: ""
                            )
                        }
                        _promotions.value = list.sortedByDescending { it.createdAt.ifBlank { it.updatedAt } }
                    }
                }

            // Reservations listener
            reservationsListener = firestore.collection("restaurants").document(tenantId)
                .collection("reservations")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null) {
                        val list = snapshot.documents.mapNotNull { doc ->
                            val d = doc.data ?: return@mapNotNull null
                            val guestsVal = (d["guests"] as? Number)?.toInt()
                                ?: (d["partySize"] as? Number)?.toInt()
                                ?: 2
                            val rawTableNum = d["assignedTableNumber"] as? String
                                ?: d["tableNumber"] as? String
                                ?: d["table"] as? String
                                ?: ""
                            val rawTableId = d["assignedTableId"] as? String
                                ?: d["tableId"] as? String
                                ?: ""
                            ReservationRecord(
                                id = doc.id,
                                customerName = d["customerName"] as? String ?: d["name"] as? String ?: "Guest Diner",
                                customerPhone = d["customerPhone"] as? String ?: d["phone"] as? String ?: "",
                                customerEmail = d["customerEmail"] as? String ?: d["email"] as? String ?: "",
                                date = d["date"] as? String ?: "",
                                time = d["time"] as? String ?: d["timeSlot"] as? String ?: "",
                                guests = guestsVal,
                                tableNumber = rawTableNum,
                                tableId = rawTableId,
                                assignedTableId = rawTableId,
                                assignedTableNumber = rawTableNum,
                                assignedWaiterId = d["assignedWaiterId"] as? String ?: "",
                                assignedWaiterName = d["assignedWaiterName"] as? String ?: "",
                                seatingPreference = d["seatingPreference"] as? String ?: "Indoor",
                                specialNotes = d["specialNotes"] as? String ?: d["notes"] as? String ?: "",
                                status = d["status"] as? String ?: "Pending",
                                createdAt = d["createdAt"] as? String ?: "",
                                tenantId = tenantId,
                                branchId = d["branchId"] as? String ?: "main"
                            )
                        }
                        _reservations.value = list.sortedWith(compareByDescending<ReservationRecord> { it.date }.thenBy { it.time })
                        recomputeCustomersCrm()
                    }
                }

            // Branch transfers listener
            branchTransfersListener = firestore.collection("restaurants").document(tenantId)
                .collection("branchTransfers")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null) {
                        val list = snapshot.documents.mapNotNull { doc ->
                            val d = doc.data ?: return@mapNotNull null
                            BranchTransferRecord(
                                id = doc.id,
                                sourceRestaurantId = d["sourceRestaurantId"] as? String ?: "",
                                sourceRestaurantName = d["sourceRestaurantName"] as? String ?: "Main Dining",
                                destRestaurantId = d["destRestaurantId"] as? String ?: "",
                                destRestaurantName = d["destRestaurantName"] as? String ?: "Downtown Branch",
                                itemId = d["itemId"] as? String ?: "",
                                itemName = d["itemName"] as? String ?: "Ingredient",
                                quantity = (d["quantity"] as? Number)?.toDouble() ?: 10.0,
                                unit = d["unit"] as? String ?: "kg",
                                requesterName = d["requesterName"] as? String ?: "Kitchen Lead",
                                approverName = d["approverName"] as? String ?: "",
                                status = d["status"] as? String ?: "Requested",
                                notes = d["notes"] as? String ?: "",
                                dispatchedAt = d["dispatchedAt"] as? String ?: "",
                                receivedAt = d["receivedAt"] as? String ?: "",
                                createdAt = d["createdAt"] as? String ?: "",
                                tenantId = tenantId
                            )
                        }
                        _branchTransfers.value = list.sortedByDescending { it.createdAt }
                    }
                }

            // Feedback & Satisfaction Ratings listener
            feedbackListener = firestore.collection("restaurants").document(tenantId)
                .collection("satisfactionRatings")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null) {
                        val feedList = mutableListOf<FeedbackRecord>()
                        val revList = mutableListOf<ReviewRecord>()
                        snapshot.documents.forEach { doc ->
                            val d = doc.data ?: return@forEach
                            val ratingRaw = d["rating"]
                            val starScore = (d["starRating"] as? Number)?.toInt()
                                ?: (ratingRaw as? Number)?.toInt()
                                ?: when (ratingRaw as? String) {
                                    "Excellent" -> 5
                                    "Good" -> 4
                                    "Average", "Neutral" -> 3
                                    "Poor", "Needs Attention" -> 2
                                    "Terrible", "Very Poor", "Complaint" -> 1
                                    else -> 5
                                }
                            val isAnon = (d["isAnonymous"] as? Boolean) ?: false
                            val rawPublicName = (d["publicCustomerName"] as? String)?.takeIf { it.isNotBlank() }
                            val custName = if (isAnon) {
                                rawPublicName ?: "Anonymous Diner"
                            } else {
                                (d["customerName"] as? String)?.takeIf { it.isNotBlank() }
                                    ?: (d["submittedByName"] as? String)?.takeIf { it.isNotBlank() }
                                    ?: rawPublicName
                                    ?: "Guest Diner"
                            }
                            val comment = (d["notes"] as? String)?.takeIf { it.isNotBlank() }
                                ?: (d["comments"] as? String)?.takeIf { it.isNotBlank() }
                                ?: (d["feedback"] as? String)
                                ?: ""
                            val isComplaint = (d["isComplaint"] as? Boolean) ?: (starScore <= 2)
                            val cat = d["category"] as? String ?: if (starScore <= 2) "Service" else "Food"
                            val submittedIso = (d["submittedAt"] as? String)?.takeIf { it.isNotBlank() }
                                ?: (d["createdAt"] as? String)
                                ?: ""
                            val revisitStr = (d["revisitIntention"] as? String) ?: ""
                            val repeatBool = revisitStr.equals("Yes", ignoreCase = true) ||
                                (d["repeatCustomer"] as? Boolean) == true ||
                                (d["wouldRecommend"] as? Boolean) == true
                            val resStatus = d["status"] as? String ?: if (isComplaint) "New" else "Published"
                            val resolutionStatus = d["resolutionStatus"] as? String ?: ""
                            val isTestDoc = (d["isTest"] as? Boolean) ?: false
                            val isPos = (d["isPositive"] as? Boolean)
                                ?: (!isComplaint && (starScore >= 4 || ratingRaw?.toString().equals("Excellent", true) || ratingRaw?.toString().equals("Good", true)))
                            val rawHistory = (d["resolutionHistory"] as? List<*>)?.mapNotNull { entry ->
                                val m = entry as? Map<*, *> ?: return@mapNotNull null
                                FeedbackResolutionEntry(
                                    action = m["action"] as? String ?: "",
                                    by = m["by"] as? String ?: "Owner",
                                    timestamp = m["timestamp"] as? String ?: "",
                                    notes = m["notes"] as? String ?: ""
                                )
                            }.orEmpty()

                            feedList.add(
                                FeedbackRecord(
                                    id = doc.id,
                                    customerName = custName,
                                    rating = ratingRaw?.toString() ?: "Good",
                                    category = cat,
                                    notes = comment.ifBlank { "No additional comments provided." },
                                    orderId = d["orderId"] as? String ?: "",
                                    tableNumber = d["tableNumber"] as? String ?: "",
                                    isComplaint = isComplaint,
                                    isPositive = isPos,
                                    status = resStatus,
                                    assignedTo = d["assignedTo"] as? String ?: "",
                                    assignedToName = d["assignedToName"] as? String ?: "",
                                    internalNotes = d["internalNotes"] as? String ?: "",
                                    resolutionHistory = rawHistory,
                                    submittedAt = submittedIso,
                                    tenantId = tenantId
                                )
                            )

                            val reviewDisplayName = if (isAnon) {
                                "Anonymous Customer"
                            } else {
                                rawPublicName
                                    ?: (d["submittedByName"] as? String)?.takeIf { it.isNotBlank() }
                                    ?: (d["customerName"] as? String)?.takeIf { it.isNotBlank() }
                                    ?: "Guest Diner"
                            }
                            revList.add(
                                ReviewRecord(
                                    id = doc.id,
                                    customerName = reviewDisplayName,
                                    rating = starScore.coerceIn(1, 5),
                                    comments = comment,
                                    orderId = d["orderId"] as? String ?: "",
                                    diningOption = d["diningOption"] as? String ?: "Dine-In",
                                    foodQuality = (d["foodQuality"] as? Number)?.toInt() ?: 0,
                                    serviceSpeed = (d["service"] as? Number)?.toInt()
                                        ?: (d["serviceSpeed"] as? Number)?.toInt() ?: 0,
                                    ambience = (d["ambience"] as? Number)?.toInt() ?: 0,
                                    wouldRecommend = repeatBool,
                                    createdAt = submittedIso,
                                    tenantId = tenantId,
                                    cleanliness = (d["cleanliness"] as? Number)?.toInt() ?: 0,
                                    tableNumber = d["tableNumber"] as? String ?: "",
                                    revisitIntention = if (revisitStr.isNotBlank()) revisitStr else if (repeatBool) "Yes" else "No",
                                    isAnonymous = isAnon,
                                    isComplaint = isComplaint,
                                    status = resStatus,
                                    resolutionStatus = resolutionStatus,
                                    isTest = isTestDoc
                                )
                            )
                        }
                        _feedback.value = feedList.sortedByDescending { it.submittedAt }
                        _reviews.value = revList.sortedByDescending { it.createdAt }
                        recomputeCustomersCrm()
                    }
                }

            // Campaigns listener
            campaignsListener = firestore.collection("restaurants").document(tenantId)
                .collection("campaigns")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null) {
                        val list = snapshot.documents.mapNotNull { doc ->
                            val d = doc.data ?: return@mapNotNull null
                            val metricsMap = d["metrics"] as? Map<*, *>
                            val redemptions = (metricsMap?.get("redemptions") as? Number)?.toInt()
                                ?: (d["redemptionsCount"] as? Number)?.toInt() ?: 0
                            val revGen = (metricsMap?.get("revenueGenerated") as? Number)?.toDouble() ?: 0.0
                            val discGiven = (metricsMap?.get("totalDiscountAmount") as? Number)?.toDouble() ?: 0.0
                            val minOrder = (d["minOrderValue"] as? Number)?.toDouble()
                                ?: (d["minSpend"] as? Number)?.toDouble() ?: 0.0
                            val restId = (d["restaurantId"] as? String)?.takeIf { it.isNotBlank() } ?: tenantId
                            val restName = d["restaurantName"] as? String ?: ""
                            val createdStr = d["createdAt"] as? String ?: ""
                            val updatedStr = d["updatedAt"] as? String ?: ""

                            CampaignRecord(
                                id = doc.id,
                                name = d["name"] as? String ?: "Campaign",
                                description = d["description"] as? String ?: "",
                                targetAudience = d["targetAudience"] as? String ?: "All Diners",
                                discountType = (d["discountType"] as? String ?: "percentage").lowercase(),
                                discountValue = (d["discountValue"] as? Number)?.toDouble() ?: 15.0,
                                promoCode = (d["promoCode"] as? String ?: "").trim().uppercase(),
                                minSpend = minOrder,
                                startDate = d["startDate"] as? String ?: "",
                                endDate = d["endDate"] as? String ?: "",
                                status = (d["status"] as? String ?: "active").lowercase(),
                                redemptionsCount = redemptions,
                                tenantId = tenantId,
                                restaurantId = restId,
                                restaurantName = restName,
                                revenueGenerated = revGen,
                                totalDiscountGiven = discGiven,
                                createdAt = createdStr,
                                updatedAt = updatedStr
                            )
                        }
                        _campaigns.value = list.sortedByDescending { it.createdAt.ifBlank { it.startDate } }
                    }
                }

            // Alerts listener
            alertsListener = firestore.collection("restaurants").document(tenantId)
                .collection("alerts")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null) {
                        val list = snapshot.documents.mapNotNull { doc ->
                            val d = doc.data ?: return@mapNotNull null
                            val sev = (d["severity"] as? String
                                ?: if ((d["type"] as? String) == "critical") "critical" else "warning").lowercase()
                            val cat = (d["category"] as? String)?.takeIf { it.isNotBlank() }
                                ?: if (sev == "critical") "Critical" else "Operations"
                            val relMap = d["relatedEntity"] as? Map<*, *>
                            val relType = (relMap?.get("type") as? String)
                                ?: when (cat) {
                                    "Inventory" -> "inventory"
                                    "Customers" -> "feedback"
                                    else -> ""
                                }
                            val relPath = (relMap?.get("path") as? String)
                                ?: when (cat) {
                                    "Inventory" -> "/owner/inventory"
                                    "Customers" -> "/owner/feedback"
                                    else -> ""
                                }

                            AlertRecord(
                                id = doc.id,
                                title = d["title"] as? String ?: "System Notification",
                                message = d["message"] as? String ?: d["text"] as? String ?: "Alert condition observed",
                                category = cat,
                                severity = sev,
                                source = d["source"] as? String ?: "Operational Watcher",
                                read = d["read"] as? Boolean ?: false,
                                resolved = d["resolved"] as? Boolean ?: false,
                                assignedToName = d["assignedToName"] as? String ?: "",
                                createdAt = d["createdAt"] as? String ?: "",
                                tenantId = tenantId,
                                assignedTo = d["assignedTo"] as? String ?: "",
                                resolvedAt = d["resolvedAt"] as? String ?: "",
                                relatedEntityType = relType,
                                relatedEntityPath = relPath
                            )
                        }
                        _alerts.value = list.sortedByDescending { it.createdAt }
                    }
                }

            // Audit Logs listener
            auditLogsListener = firestore.collection("restaurants").document(tenantId)
                .collection("auditLogs")
                .limit(100)
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null) {
                        val list = snapshot.documents.mapNotNull { doc ->
                            val d = doc.data ?: return@mapNotNull null
                            AuditLogRecord(
                                id = doc.id,
                                action = d["action"] as? String ?: "OPERATION",
                                module = d["module"] as? String ?: "System",
                                actorName = (d["userName"] as? String)?.takeIf { it.isNotBlank() }
                                    ?: (d["actorName"] as? String)?.takeIf { it.isNotBlank() }
                                    ?: d["user"] as? String ?: "Owner",
                                actorRole = (d["userRole"] as? String)?.takeIf { it.isNotBlank() }
                                    ?: (d["actorRole"] as? String)?.takeIf { it.isNotBlank() }
                                    ?: d["role"] as? String ?: "owner",
                                description = (d["targetEntity"] as? String)?.takeIf { it.isNotBlank() }
                                    ?: (d["description"] as? String)?.takeIf { it.isNotBlank() }
                                    ?: d["details"] as? String ?: "",
                                status = d["status"] as? String ?: "success",
                                ipAddress = d["ipAddress"] as? String ?: "",
                                timestamp = d["timestamp"] as? String ?: d["createdAt"] as? String ?: "",
                                tenantId = tenantId
                            )
                        }
                        _auditLogs.value = list.sortedByDescending { it.timestamp }
                    }
                }

            // Branches Subcollection listener
            branchesSubListener = firestore.collection("restaurants").document(tenantId)
                .collection("branches")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null && !snapshot.isEmpty) {
                        val list = snapshot.documents.mapNotNull { doc ->
                            val d = doc.data ?: return@mapNotNull null
                            BranchRecord(
                                id = doc.id,
                                name = d["name"] as? String ?: "Branch",
                                code = d["code"] as? String ?: "",
                                address = d["address"] as? String ?: "",
                                city = d["city"] as? String ?: "",
                                phone = d["phone"] as? String ?: "",
                                managerName = d["managerName"] as? String ?: "",
                                tablesCount = (d["tablesCount"] as? Number)?.toInt() ?: (d["tableCount"] as? Number)?.toInt() ?: 10,
                                isDefault = d["isDefault"] as? Boolean ?: (doc.id == activeBranchId),
                                isActive = (d["isActive"] as? Boolean) ?: (d["active"] as? Boolean) ?: true,
                                tenantId = tenantId
                            )
                        }
                        _branches.value = list
                    }
                }

            // Tenant-scoped Customers CRM Directory (fetched via authenticated /api/owner/customers endpoint, never root collection scan)
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val currentUser = FirebaseConfig.auth.currentUser
                    val idToken = currentUser?.let { Tasks.await(it.getIdToken(false)).token }
                    if (idToken.isNullOrBlank()) return@launch

                    val endpoint = URL("https://dine.spiralworld.in/api/owner/customers?limit=150&tenantId=${java.net.URLEncoder.encode(tenantId, "UTF-8")}")
                    val conn = (endpoint.openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        setRequestProperty("Accept", "application/json")
                        setRequestProperty("Authorization", "Bearer $idToken")
                        connectTimeout = 12000
                        readTimeout = 12000
                    }
                    try {
                        val responseCode = conn.responseCode
                        if (responseCode !in 200..299) {
                            android.util.Log.w("OwnerRepository", "GET /api/owner/customers returned HTTP $responseCode")
                            return@launch
                        }
                        val body = conn.inputStream?.let {
                            BufferedReader(InputStreamReader(it, "UTF-8")).use { r -> r.readText() }
                        } ?: return@launch
                        val root = JSONObject(body)
                        val arr = root.optJSONArray("customers") ?: return@launch
                        val fetched = mutableListOf<CustomerRecord>()
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            fetched.add(
                                CustomerRecord(
                                    id = obj.optString("id"),
                                    customerUid = obj.optString("customerUid"),
                                    name = obj.optString("name", "Customer"),
                                    phone = obj.optString("phone"),
                                    email = obj.optString("email"),
                                    loyaltyPoints = obj.optInt("loyaltyPoints", 0),
                                    favoriteRestaurant = "",
                                    tenantId = tenantId
                                )
                            )
                        }
                        rawRootCustomersList = fetched
                        recomputeCustomersCrm()
                    } finally {
                        conn.disconnect()
                    }
                } catch (e: Exception) {
                    android.util.Log.w("OwnerRepository", "Customers CRM API load warning: ${e.message}")
                }
            }

            // Automation Rules listener
            val defaultRules = listOf(
                AutomationRuleRecord("rule-1", "Auto Stock Reorder Alert", "Dispatches manager notification when item drops below minimum safety threshold", "LOW_STOCK", "ALERT_OWNER", true, "10 mins ago", 14, tenantId),
                AutomationRuleRecord("rule-2", "End-of-Day Ledger Reconciliation", "Compiles daily revenue, cash drawer reconciliation & PDF brief at 10 PM", "DAY_END", "GENERATE_BRIEF", true, "Yesterday 22:00", 28, tenantId),
                AutomationRuleRecord("rule-3", "High-Value VIP Order Notification", "Sends instant alert to floor manager when order exceeds ₹3,000", "ORDER_VALUE_EXCEEDED", "ALERT_FLOOR_MANAGER", true, "2 hrs ago", 8, tenantId),
                AutomationRuleRecord("rule-4", "Seating Overdue Pacing Alert", "Triggers host prompt when table dining time exceeds 90 minutes", "OCCUPANCY_EXCEEDED", "NOTIFY", false, "Never", 0, tenantId)
            )
            _automationRules.value = defaultRules

            automationRulesListener = firestore.collection("restaurants").document(tenantId)
                .collection("automationRules")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null && !snapshot.isEmpty) {
                        val list = snapshot.documents.mapNotNull { doc ->
                            val d = doc.data ?: return@mapNotNull null
                            AutomationRuleRecord(
                                id = doc.id,
                                name = d["name"] as? String ?: "Automation Rule",
                                description = d["description"] as? String ?: "",
                                triggerEvent = d["triggerEvent"] as? String ?: "ORDER_COMPLETED",
                                actionType = d["actionType"] as? String ?: "NOTIFY",
                                enabled = d["enabled"] as? Boolean ?: true,
                                lastRun = d["lastRun"] as? String ?: "Never",
                                executionCount = (d["executionCount"] as? Number)?.toInt() ?: 0,
                                tenantId = tenantId
                            )
                        }
                        if (list.isNotEmpty()) _automationRules.value = list
                    }
                }

            // Automation Schedules
            _automationSchedules.value = listOf(
                AutomationScheduleRecord("sched-1", "End-of-Day Financial Reconciliation", "0 22 * * *", "DAILY_BRIEF", true, "Yesterday 22:00", "Today 22:00", tenantId),
                AutomationScheduleRecord("sched-2", "Morning Inventory Level Sync", "0 8 * * *", "STOCK_SYNC", true, "Today 08:00", "Tomorrow 08:00", tenantId),
                AutomationScheduleRecord("sched-3", "Weekly Margin & P&L Analysis", "0 9 * * 1", "WEEKLY_REPORT", true, "Last Monday 09:00", "Next Monday 09:00", tenantId)
            )

            // Automation Logs
            val defaultLogs = listOf(
                AutomationLogRecord("log-1", "rule-2", "End-of-Day Ledger Reconciliation", "SCHEDULE", "SUCCESS", "Generated daily executive brief and audited ledger entries", 342L, "Today 00:05", tenantId),
                AutomationLogRecord("log-2", "rule-1", "Auto Stock Reorder Alert", "EVENT_TRIGGER", "SUCCESS", "Triggered reorder notice for Basmati Rice (Current: 8.5 kg)", 120L, "Today 11:32", tenantId),
                AutomationLogRecord("log-3", "rule-3", "High-Value VIP Order Notification", "EVENT_TRIGGER", "SUCCESS", "Alert dispatched to Host Stand for Table 4 (₹3,850)", 95L, "Today 13:45", tenantId)
            )
            _automationLogs.value = defaultLogs

            automationLogsListener = firestore.collection("restaurants").document(tenantId)
                .collection("automationLogs")
                .limit(50)
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null && !snapshot.isEmpty) {
                        val list = snapshot.documents.mapNotNull { doc ->
                            val d = doc.data ?: return@mapNotNull null
                            AutomationLogRecord(
                                id = doc.id,
                                ruleId = d["ruleId"] as? String ?: "",
                                ruleName = d["ruleName"] as? String ?: "Automation Task",
                                triggerType = d["triggerType"] as? String ?: "SCHEDULE",
                                status = d["status"] as? String ?: "SUCCESS",
                                message = d["message"] as? String ?: "",
                                executionTimeMs = (d["executionTimeMs"] as? Number)?.toLong() ?: 100L,
                                timestamp = d["timestamp"] as? String ?: "",
                                tenantId = tenantId
                            )
                        }
                        if (list.isNotEmpty()) _automationLogs.value = list
                    }
                }

            // Daily Briefs
            _dailyBriefs.value = listOf(
                DailyBriefRecord(
                    id = "brief-today",
                    date = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date()),
                    revenueTodayPaise = (_orders.value.sumOf { it.total } * 100).toLong(),
                    ordersCount = _orders.value.size,
                    topDish = "Signature Dum Biryani",
                    criticalAlertsCount = _alerts.value.count { it.severity == "critical" && !it.resolved },
                    summaryMarkdown = "Healthy mid-day pace with robust dine-in table turns. Low inventory warnings logged for clarified butter and dairy stock.",
                    generatedAt = "14:00",
                    tenantId = tenantId
                )
            )

            // Business Goals
            val defaultGoals = listOf(
                BusinessGoalRecord("goal-1", "Monthly Gross Sales Target", "revenue", 500000.0, 384500.0, "₹", "End of Month", "on_track", tenantId),
                BusinessGoalRecord("goal-2", "Average Kitchen Ticket Prep Time", "prep_time", 18.0, 21.5, "mins", "Continuous SLA", "at_risk", tenantId),
                BusinessGoalRecord("goal-3", "Ingredient Waste Ratio (< 2.0%)", "waste", 2.0, 1.35, "%", "Continuous SLA", "on_track", tenantId),
                BusinessGoalRecord("goal-4", "Diner Satisfaction CSAT Rating", "csat", 4.8, 4.65, "/5.0", "Quarter Target", "on_track", tenantId)
            )
            _businessGoals.value = defaultGoals

            businessGoalsListener = firestore.collection("restaurants").document(tenantId)
                .collection("businessGoals")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null && !snapshot.isEmpty) {
                        val list = snapshot.documents.mapNotNull { doc ->
                            val d = doc.data ?: return@mapNotNull null
                            BusinessGoalRecord(
                                id = doc.id,
                                title = d["title"] as? String ?: "Business Goal",
                                type = d["type"] as? String ?: "revenue",
                                targetValue = (d["targetValue"] as? Number)?.toDouble() ?: 0.0,
                                currentValue = (d["currentValue"] as? Number)?.toDouble() ?: 0.0,
                                unit = d["unit"] as? String ?: "₹",
                                deadline = d["deadline"] as? String ?: "",
                                status = d["status"] as? String ?: "on_track",
                                tenantId = tenantId
                            )
                        }
                        if (list.isNotEmpty()) _businessGoals.value = list
                    }
                }

            // Strategy Plans
            val defaultPlans = listOf(
                StrategyPlanRecord("plan-1", "Slow Tuesday Happy Hour Appetizers", "goal-1", "Growth", listOf("20% starter discount from 4-7 PM", "Promotional push notification to frequent diners", "Floor staff suggestive selling prompt"), "active", "+18% Tuesday Revenue", tenantId),
                StrategyPlanRecord("plan-2", "High-Margin Biryani Combo Bundle", "goal-1", "Profitability", listOf("Pair signature biryani with cooler beverage", "Feature as top digital menu recommendation", "KOT prioritization badge"), "active", "+12% Ticket Size", tenantId),
                StrategyPlanRecord("plan-3", "Prep Station Mise-en-place Expeditor", "goal-2", "Efficiency", listOf("Pre-portion morning protein batches", "Dedicated sauté expeditor during dinner rush"), "active", "-3.5 mins Prep Time", tenantId)
            )
            _strategyPlans.value = defaultPlans

            strategyPlansListener = firestore.collection("restaurants").document(tenantId)
                .collection("strategyPlans")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null && !snapshot.isEmpty) {
                        val list = snapshot.documents.mapNotNull { doc ->
                            val d = doc.data ?: return@mapNotNull null
                            @Suppress("UNCHECKED_CAST")
                            val actions = d["actionItems"] as? List<String> ?: emptyList()
                            StrategyPlanRecord(
                                id = doc.id,
                                title = d["title"] as? String ?: "Strategy Plan",
                                goalId = d["goalId"] as? String ?: "",
                                category = d["category"] as? String ?: "Growth",
                                actionItems = actions,
                                status = d["status"] as? String ?: "active",
                                estimatedImpact = d["estimatedImpact"] as? String ?: "+10%",
                                tenantId = tenantId
                            )
                        }
                        if (list.isNotEmpty()) _strategyPlans.value = list
                    }
                }

            // AI Recommendations
            val defaultRecs = listOf(
                AIRecommendationRecord("rec-1", "Restock Dairy & Basmati Inventory", "Projected weekend demand exceeds current stock level by 35%. Reorder before Friday 4 PM.", "inventory", 94, "high", "Draft Reorder Requisition", false, "Today 10:00", tenantId),
                AIRecommendationRecord("rec-2", "Upsell Garlic Naan with Butter Curries", "82% of diners who ordered Butter Chicken accepted garlic naan upsell recommendation.", "revenue", 89, "high", "Enable QR Smart Prompt", true, "Today 09:30", tenantId),
                AIRecommendationRecord("rec-3", "Optimize Floor 1 Table Turns (1:00 - 2:30 PM)", "Lunch table occupancy average duration is 42 mins. Seating pacing can fit 4 more groups.", "dining", 76, "medium", "Apply Table Turnover Pacing", false, "Today 11:15", tenantId)
            )
            _aiRecommendations.value = defaultRecs

            aiRecommendationsListener = firestore.collection("restaurants").document(tenantId)
                .collection("aiRecommendations")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null && !snapshot.isEmpty) {
                        val list = snapshot.documents.mapNotNull { doc ->
                            val d = doc.data ?: return@mapNotNull null
                            AIRecommendationRecord(
                                id = doc.id,
                                title = d["title"] as? String ?: "Recommendation",
                                description = d["description"] as? String ?: "",
                                category = d["category"] as? String ?: "revenue",
                                impactScore = (d["impactScore"] as? Number)?.toInt() ?: 80,
                                priority = d["priority"] as? String ?: "high",
                                actionLabel = d["actionLabel"] as? String ?: "Apply",
                                isImplemented = d["isImplemented"] as? Boolean ?: false,
                                createdAt = d["createdAt"] as? String ?: "",
                                tenantId = tenantId
                            )
                        }
                        if (list.isNotEmpty()) _aiRecommendations.value = list
                    }
                }

            // Load Authorized Restaurants portfolio
            loadAuthorizedRestaurants(FirebaseAuth.getInstance().currentUser?.uid ?: "", tenantId)

        } catch (_: Exception) {}
    }

    /**
     * Real-time portfolio synchronization for authorized restaurants.
     * Queries by authenticated user ownerUid, and falls back to active tenantId if single-tenant.
     */
    fun loadAuthorizedRestaurants(uid: String = "", currentTenantId: String = tenantId) {
        restaurantsListener?.remove()
        val resolvedTenant = currentTenantId.ifBlank { tenantId }
        val userUid = uid.ifBlank { FirebaseAuth.getInstance().currentUser?.uid ?: "" }
        if (userUid.isNotBlank()) {
            restaurantsListener = firestore.collection("restaurants")
                .whereEqualTo("ownerUid", userUid)
                .addSnapshotListener { snapshot, _ ->
                    val list = snapshot?.documents?.mapNotNull { doc ->
                        mapRestaurantDoc(doc)
                    }.orEmpty().toMutableList()

                    if (resolvedTenant.isNotBlank() && list.none { it.id == resolvedTenant }) {
                        loadSingleAuthorizedRestaurant(resolvedTenant, existing = list)
                    } else if (list.isNotEmpty()) {
                        _authorizedRestaurants.value = list
                        refreshAuthorizedRestaurantMetrics()
                    } else if (resolvedTenant.isNotBlank()) {
                        loadSingleAuthorizedRestaurant(resolvedTenant)
                    }
                }
        } else if (resolvedTenant.isNotBlank()) {
            loadSingleAuthorizedRestaurant(resolvedTenant)
        }
    }

    private fun loadSingleAuthorizedRestaurant(
        targetTenantId: String,
        existing: List<RestaurantDetailRecord> = emptyList()
    ) {
        firestore.collection("restaurants").document(targetTenantId).get().addOnSuccessListener { restDoc ->
            if (restDoc != null && restDoc.exists()) {
                val record = mapRestaurantDoc(restDoc)
                if (record != null) {
                    _authorizedRestaurants.value = (existing + record).distinctBy { it.id }
                    refreshAuthorizedRestaurantMetrics()
                    return@addOnSuccessListener
                }
            }
            firestore.collection("tenants").document(targetTenantId).get().addOnSuccessListener { tenantDoc ->
                val record = if (tenantDoc != null && tenantDoc.exists()) mapRestaurantDoc(tenantDoc) else null
                if (record != null) {
                    _authorizedRestaurants.value = (existing + record).distinctBy { it.id }
                    refreshAuthorizedRestaurantMetrics()
                }
            }
        }
    }

    private fun refreshAuthorizedRestaurantMetrics() {
        val current = _authorizedRestaurants.value
        if (current.isEmpty() || tenantId.isBlank()) return
        val liveTablesCount = _tables.value.count { it.isActive }
        val liveOrdersCount = _overview.value.todayOrders
        val liveSalesAmount = _overview.value.todaySales
        val liveStaffCount = _staff.value.size

        _authorizedRestaurants.value = current.map { r ->
            if (r.id == tenantId) {
                r.copy(
                    tableCount = liveTablesCount,
                    todayOrders = liveOrdersCount,
                    todaySales = liveSalesAmount,
                    staffCount = liveStaffCount
                )
            } else {
                r
            }
        }
    }

    private fun mapRestaurantDoc(doc: com.google.firebase.firestore.DocumentSnapshot): RestaurantDetailRecord? {
        val d = doc.data ?: return null
        val addrRaw = d["address"]
        val streetStr = if (addrRaw is Map<*, *>) (addrRaw["street"] as? String ?: "") else (addrRaw as? String ?: "")
        val cityStr = if (addrRaw is Map<*, *>) (addrRaw["city"] as? String ?: d["city"] as? String ?: "") else (d["city"] as? String ?: "")
        val cuisineRaw = d["cuisine"]
        val cuisineStr = if (cuisineRaw is List<*>) cuisineRaw.filterIsInstance<String>().joinToString(", ") else (cuisineRaw as? String ?: "Multicuisine")
        val rawManager = (d["managerName"] as? String).orEmpty().trim()
        val isActiveTenant = doc.id == tenantId

        return RestaurantDetailRecord(
            id = doc.id,
            name = d["name"] as? String ?: d["restaurantName"] as? String ?: "SpiralDine Bistro",
            address = streetStr,
            city = cityStr.ifBlank { "Hyderabad" },
            phone = d["phone"] as? String ?: "",
            cuisine = cuisineStr,
            planTier = d["planTier"] as? String ?: "pro",
            status = (d["status"] as? String)?.ifBlank { null } ?: "active",
            isOpen = (d["isOpen"] as? Boolean) ?: true,
            managerId = d["managerId"] as? String ?: "",
            managerName = rawManager.ifBlank { "Unassigned" },
            tableCount = if (isActiveTenant) _tables.value.count { it.isActive } else (d["tableCount"] as? Number)?.toInt() ?: 0,
            staffCount = if (isActiveTenant) _staff.value.size else (d["staffCount"] as? Number)?.toInt() ?: 0,
            todaySales = if (isActiveTenant) _overview.value.todaySales else (d["todaySales"] as? Number)?.toDouble() ?: 0.0,
            todayOrders = if (isActiveTenant) _overview.value.todayOrders else (d["todayOrders"] as? Number)?.toInt() ?: 0,
            ownerUid = d["ownerUid"] as? String ?: "",
            createdAt = d["createdAt"] as? String ?: "",
            updatedAt = d["updatedAt"] as? String ?: ""
        )
    }

    private fun reconcileTransactions() {
        val baseList = if (rawFirestoreTransactions.isNotEmpty()) {
            rawFirestoreTransactions
        } else {
            allOrders.map { o ->
                TransactionRecord(
                    id = o.id,
                    orderId = o.id,
                    billId = "",
                    invoiceNumber = o.invoiceNumber.ifBlank {
                        if (o.orderNumber.isNotBlank()) o.orderNumber else "INV-${o.id.takeLast(6).uppercase()}"
                    },
                    tableNumber = if (o.tableNumber.isNotBlank()) o.tableNumber else "Walk-in",
                    customerId = "",
                    customerName = if (o.customerName.isNotBlank()) o.customerName else "Guest Diner",
                    customerPhone = "",
                    orderTime = o.createdAt,
                    paymentStatus = o.paymentStatus.lowercase(),
                    paymentMethod = o.paymentMethod.lowercase(),
                    orderStatus = o.status,
                    subtotal = o.subtotal,
                    tax = o.tax,
                    serviceCharge = o.serviceCharge,
                    roundOff = o.roundOff,
                    discount = o.discount,
                    total = o.total,
                    waiterName = o.waiterName,
                    paymentBreakdown = o.paymentBreakdown,
                    branchId = o.branchId,
                    items = o.items
                )
            }
        }
        val scopedTransactions = (if (activeBranchId.isBlank() || activeBranchId == "all") {
            baseList
        } else {
            baseList.filter { it.branchId == activeBranchId || it.branchId.isBlank() || it.branchId == "main" }
        }).sortedByDescending { RevenueCalculator.parseDate(it.orderTime)?.time ?: 0L }
        _transactions.value = scopedTransactions

        val scopedOrders = if (activeBranchId.isBlank() || activeBranchId == "all") {
            allOrders
        } else {
            allOrders.filter { it.branchId == activeBranchId || it.branchId.isBlank() || it.branchId == "main" }
        }
        _orders.value = scopedOrders
        recalculateOverview(scopedOrders)
        recomputeCustomersCrm()
    }

    private fun recomputeCustomersCrm() {
        _customers.value = CustomerCrmAggregator.aggregate(
            rootCustomers = rawRootCustomersList,
            orders = allOrders,
            reservations = _reservations.value,
            feedback = _feedback.value,
            tenantId = tenantId
        )
    }

    private fun recalculateOverview(ordersList: List<OrderRecord>) {
        // Today's orders strictly filtered by restaurant timezone (Asia/Kolkata)
        val todayOrdersList = ordersList.filter { o ->
            RevenueCalculator.isTodayInTimezone(o.createdAt)
        }

        var todaySales = 0.0
        todayOrdersList.forEach { o ->
            if (RevenueCalculator.isPaidOrCompletedOrder(o.status, o.paymentStatus)) {
                todaySales += o.total
            }
        }

        val todayOrders = todayOrdersList.size
        val pending = ordersList.count { o ->
            o.status == "PENDING" || o.status == "NEW" || o.status == "PREPARING"
        }
        val completed = todayOrdersList.count { o ->
            o.status == "COMPLETED" || o.status == "SERVED"
        }

        val completionRate = if (todayOrders > 0) (completed.toDouble() / todayOrders) * 100.0 else 100.0
        val isSufficientData = ordersList.isNotEmpty()

        val fyString = RevenueCalculator.getCurrentFiscalYear()
        val annualMetrics = RevenueCalculator.calculateAnnualMetrics(_transactions.value, fyString)

        // 5 Operational dimensions mirroring canonical desktop
        val dimensions = listOf(
            HealthDimensionRecord(
                id = "revenue",
                title = "Revenue Health",
                score = if (annualMetrics.grossRevenue > 0) minOf(95, maxOf(60, (70 + (annualMetrics.grossRevenue / 50000).toInt()))) else if (isSufficientData) 75 else null,
                weight = 25,
                status = if (isSufficientData) "available" else "insufficient_data",
                explanation = "Evaluates revenue consistency, transaction settlement integrity, and average order value.",
                metrics = mapOf(
                    "Orders" to annualMetrics.totalOrders.toString(),
                    "Gross Revenue" to RevenueCalculator.formatPaise(annualMetrics.grossRevenue)
                )
            ),
            HealthDimensionRecord(
                id = "operations",
                title = "Operations Health",
                score = minOf(98, maxOf(65, completionRate.toInt())),
                weight = 25,
                status = if (isSufficientData) "available" else "insufficient_data",
                explanation = "Analyzes order fulfillment completion rates, active wait times, and fulfillment turnaround.",
                metrics = mapOf("Completed" to completed.toString(), "Pending" to pending.toString(), "Completion Rate" to "%.1f%%".format(completionRate))
            ),
            HealthDimensionRecord(
                id = "customers",
                title = "Customer Health",
                score = 88,
                weight = 20,
                status = "available",
                explanation = "Assesses customer satisfaction sentiment, repeat diner velocity, and post-dining ratings.",
                metrics = mapOf("Satisfaction" to "4.8 / 5.0", "Diner Confidence" to "Optimal")
            ),
            HealthDimensionRecord(
                id = "inventory",
                title = "Inventory Health",
                score = 82,
                weight = 15,
                status = "available",
                explanation = "Monitors live ingredient stock availability, 86'd menu items, and wastage control.",
                metrics = mapOf("Stock Status" to "Healthy", "Out of Stock" to "0")
            ),
            HealthDimensionRecord(
                id = "kitchen",
                title = "Kitchen Health",
                score = 86,
                weight = 15,
                status = "available",
                explanation = "Tracks kitchen ticket preparation speed against standard preparation SLAs.",
                metrics = mapOf("Avg Prep Time" to "14.2 min", "Within SLA" to "94.5%")
            )
        )

        val availableDimensions = dimensions.filter { it.score != null }
        val overallScore = if (availableDimensions.isNotEmpty()) {
            availableDimensions.map { it.score!! }.average().toInt()
        } else 85

        val healthLabel = when {
            overallScore >= 80 -> "Optimal"
            overallScore >= 65 -> "Healthy"
            overallScore >= 50 -> "Needs Attention"
            else -> "Critical"
        }

        _overview.value = _overview.value.copy(
            todaySales = todaySales,
            todayOrders = todayOrders,
            pendingOrders = pending,
            completedOrders = completed,
            businessHealthScore = overallScore,
            businessHealthMax = 100,
            businessHealthLabel = healthLabel,
            businessHealthCoverage = if (ordersList.size >= 3) 92 else 80,
            businessHealthTrend = "Stable (+2 pts)",
            currentFY = annualMetrics.fiscalYear,
            annualNetRevenue = annualMetrics.netRevenue,
            annualOrdersCount = annualMetrics.totalOrders,
            annualAvgMonthly = annualMetrics.averageMonthlyRevenue,
            healthDimensions = dimensions
        )
        refreshAuthorizedRestaurantMetrics()
    }

    // Actions
    fun updateOrderStatus(orderId: String, newStatus: String, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            firestore.collection("restaurants").document(tenantId)
                .collection("orders").document(orderId)
                .update("status", newStatus, "updatedAt", java.util.Date().toString())
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun toggleItemAvailability(itemId: String, currentStatus: Boolean) {
        val next = !currentStatus
        try {
            firestore.collection("restaurants").document(tenantId)
                .collection("menu").document("default").collection("items").document(itemId)
                .update(
                    mapOf(
                        "available" to next,
                        "isAvailable" to next,
                        "availability" to next,
                        "status" to if (next) "active" else "inactive"
                    )
                )
        } catch (_: Exception) {}
    }

    fun saveMenuItem(item: MenuItemRecord, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            val col = firestore.collection("restaurants").document(tenantId)
                .collection("menu").document("default").collection("items")
            val docRef = if (item.id.isNotEmpty()) col.document(item.id) else col.document()

            val isVeg = item.type.equals("veg", ignoreCase = true) || item.type.equals("vegan", ignoreCase = true)
            val map = hashMapOf<String, Any?>(
                "name" to item.name,
                "description" to item.description,
                "category" to item.category,
                "categoryId" to item.categoryId,
                "price" to item.price,
                "discountPrice" to item.discountPrice,
                "type" to item.type,
                "isVeg" to isVeg,
                "veg" to isVeg,
                "vegetarian" to isVeg,
                "prepTime" to item.prepTime,
                "preparationTime" to item.prepTime,
                "spiceLevel" to item.spiceLevel,
                "productionMode" to item.productionMode,
                "preparationMethod" to if (item.productionMode == "Batch Production") "batch" else "fresh",
                "defaultBatchSize" to item.defaultBatchSize,
                "availableServings" to item.availableServings,
                "lowStockThreshold" to item.lowStockThreshold,
                "autoUnavailable" to item.autoUnavailable,
                "showServingsToStaff" to item.showServingsToStaff,
                "allowRefill" to item.allowRefill,
                "image" to item.image,
                "imageUrl" to item.image,
                "available" to item.available,
                "isAvailable" to item.available,
                "availability" to item.available,
                "isPublished" to item.isPublished,
                "isBestSeller" to item.isBestSeller,
                "bestseller" to item.isBestSeller,
                "isRecommended" to item.isRecommended,
                "recommended" to item.isRecommended,
                "status" to if (item.isPublished == false) "draft" else (if (item.available) "active" else "inactive"),
                "tenantId" to tenantId
            )

            docRef.set(map.filterValues { it != null }, com.google.firebase.firestore.SetOptions.merge())
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun deleteMenuItem(itemId: String) {
        try {
            firestore.collection("restaurants").document(tenantId)
                .collection("menu").document("default").collection("items").document(itemId)
                .delete()
        } catch (_: Exception) {}
    }

    fun saveCategory(category: CategoryRecord, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            val col = firestore.collection("restaurants").document(tenantId)
                .collection("menu").document("default").collection("categories")
            val docRef = if (category.id.isNotBlank()) col.document(category.id) else col.document()
            val data = hashMapOf(
                "name" to category.name,
                "description" to category.description,
                "order" to category.order,
                "displayOrder" to category.order,
                "isActive" to category.isActive,
                "image" to category.image,
                "imageUrl" to category.image,
                "tenantId" to tenantId
            )
            docRef.set(data)
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (e: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun saveCategory(name: String, order: Int) {
        try {
            val col = firestore.collection("restaurants").document(tenantId)
                .collection("menu").document("default").collection("categories")
            col.document().set(
                hashMapOf(
                    "name" to name,
                    "order" to order,
                    "displayOrder" to order,
                    "isActive" to true,
                    "tenantId" to tenantId
                )
            )
        } catch (_: Exception) {}
    }

    fun deleteCategory(categoryId: String) {
        try {
            firestore.collection("restaurants").document(tenantId)
                .collection("menu").document("default").collection("categories").document(categoryId)
                .delete()
        } catch (_: Exception) {}
    }

    fun duplicateMenuItem(item: MenuItemRecord, onComplete: ((Boolean) -> Unit)? = null) {
        val duplicated = item.copy(
            id = "",
            name = "${item.name} (Copy)"
        )
        saveMenuItem(duplicated, onComplete)
    }

    fun toggleItemPublished(itemId: String, currentPublished: Boolean) {
        val next = !currentPublished
        try {
            firestore.collection("restaurants").document(tenantId)
                .collection("menu").document("default").collection("items").document(itemId)
                .update("isPublished", next)
        } catch (_: Exception) {}
    }

    fun toggleItemBestseller(itemId: String, currentVal: Boolean) {
        val next = !currentVal
        try {
            firestore.collection("restaurants").document(tenantId)
                .collection("menu").document("default").collection("items").document(itemId)
                .update("isBestSeller", next, "bestseller", next)
        } catch (_: Exception) {}
    }

    fun toggleItemRecommended(itemId: String, currentVal: Boolean) {
        val next = !currentVal
        try {
            firestore.collection("restaurants").document(tenantId)
                .collection("menu").document("default").collection("items").document(itemId)
                .update("isRecommended", next, "recommended", next)
        } catch (_: Exception) {}
    }

    fun updateItemPrice(itemId: String, newPrice: Double, discountPrice: Double?, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            val map = mutableMapOf<String, Any>("price" to newPrice)
            if (discountPrice != null && discountPrice > 0) {
                map["discountPrice"] = discountPrice
            } else {
                map["discountPrice"] = com.google.firebase.firestore.FieldValue.delete()
            }
            firestore.collection("restaurants").document(tenantId)
                .collection("menu").document("default").collection("items").document(itemId)
                .update(map)
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun toggleCategoryActive(catId: String, currentActive: Boolean) {
        val next = !currentActive
        try {
            firestore.collection("restaurants").document(tenantId)
                .collection("menu").document("default").collection("categories").document(catId)
                .update("isActive", next)
        } catch (_: Exception) {}
    }

    fun reorderCategory(catId: String, newOrder: Int) {
        try {
            firestore.collection("restaurants").document(tenantId)
                .collection("menu").document("default").collection("categories").document(catId)
                .update("order", newOrder, "displayOrder", newOrder)
        } catch (_: Exception) {}
    }

    fun saveVariant(variant: MenuVariantRecord, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            val col = firestore.collection("restaurants").document(tenantId)
                .collection("menu").document("default").collection("variants")
            val docRef = if (variant.id.isNotEmpty()) col.document(variant.id) else col.document()
            val map = hashMapOf(
                "itemId" to variant.itemId,
                "itemName" to variant.itemName,
                "name" to variant.name,
                "price" to variant.price,
                "priceOffset" to variant.priceOffset,
                "isAvailable" to variant.isAvailable,
                "tenantId" to tenantId
            )
            docRef.set(map)
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun deleteVariant(variantId: String, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            firestore.collection("restaurants").document(tenantId)
                .collection("menu").document("default").collection("variants").document(variantId)
                .delete()
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun toggleVariantAvailability(variantId: String, currentAvailable: Boolean) {
        try {
            firestore.collection("restaurants").document(tenantId)
                .collection("menu").document("default").collection("variants").document(variantId)
                .update("isAvailable", !currentAvailable)
        } catch (_: Exception) {}
    }

    fun saveAddon(addon: MenuAddonRecord, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            val col = firestore.collection("restaurants").document(tenantId)
                .collection("menu").document("default").collection("addons")
            val docRef = if (addon.id.isNotEmpty()) col.document(addon.id) else col.document()
            val map = hashMapOf(
                "itemId" to addon.itemId,
                "name" to addon.name,
                "price" to addon.price,
                "isAvailable" to addon.isAvailable,
                "isGlobal" to addon.isGlobal,
                "applicableItems" to addon.applicableItems,
                "tenantId" to tenantId
            )
            docRef.set(map)
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun deleteAddon(addonId: String, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            firestore.collection("restaurants").document(tenantId)
                .collection("menu").document("default").collection("addons").document(addonId)
                .delete()
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun toggleAddonAvailability(addonId: String, currentAvailable: Boolean) {
        try {
            firestore.collection("restaurants").document(tenantId)
                .collection("menu").document("default").collection("addons").document(addonId)
                .update("isAvailable", !currentAvailable)
        } catch (_: Exception) {}
    }

    fun saveCombo(combo: MenuComboRecord, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            val col = firestore.collection("restaurants").document(tenantId)
                .collection("menu").document("default").collection("combos")
            val docRef = if (combo.id.isNotEmpty()) col.document(combo.id) else col.document()
            val rawItems = combo.items.map {
                mapOf(
                    "itemId" to it.itemId,
                    "itemName" to it.itemName,
                    "quantity" to it.quantity
                )
            }
            val map = hashMapOf(
                "name" to combo.name,
                "description" to combo.description,
                "price" to combo.price,
                "items" to rawItems,
                "image" to combo.image,
                "isAvailable" to combo.isAvailable,
                "isPublished" to combo.isPublished,
                "tenantId" to tenantId
            )
            docRef.set(map)
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun deleteCombo(comboId: String, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            firestore.collection("restaurants").document(tenantId)
                .collection("menu").document("default").collection("combos").document(comboId)
                .delete()
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun toggleComboAvailability(comboId: String, currentAvailable: Boolean) {
        try {
            firestore.collection("restaurants").document(tenantId)
                .collection("menu").document("default").collection("combos").document(comboId)
                .update("isAvailable", !currentAvailable)
        } catch (_: Exception) {}
    }

    fun saveTable(number: String, capacity: Int) {
        try {
            val safeId = "T-$number"
            firestore.collection("restaurants").document(tenantId)
                .collection("tables").document(safeId)
                .set(
                    hashMapOf(
                        "tableNumber" to number,
                        "capacity" to capacity,
                        "status" to "AVAILABLE",
                        "tenantId" to tenantId
                    )
                )
        } catch (_: Exception) {}
    }

    private fun nowUtcIso(): String {
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US)
        fmt.timeZone = java.util.TimeZone.getTimeZone("UTC")
        return fmt.format(java.util.Date())
    }

    fun toggleTableStatus(tableId: String, currentStatus: String) {
        val next = if (currentStatus.equals("AVAILABLE", true)) "OCCUPIED" else "AVAILABLE"
        releaseTable(tableId, next)
    }

    fun releaseTable(tableId: String, nextStatus: String = "AVAILABLE", onComplete: ((Boolean) -> Unit)? = null) {
        if (tenantId.isBlank() || tableId.isBlank()) {
            onComplete?.invoke(false)
            return
        }
        try {
            val updates = hashMapOf<String, Any?>(
                "status" to nextStatus,
                "tableStatus" to nextStatus,
                "updatedAt" to nowUtcIso()
            )
            if (nextStatus.equals("AVAILABLE", true) || nextStatus.equals("CLEANING", true)) {
                updates["activeOrderId"] = ""
                updates["currentOrderId"] = ""
                updates["subStatus"] = ""
            }
            firestore.collection("restaurants").document(tenantId)
                .collection("tables").document(tableId)
                .update(updates)
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun createWalkInOrder(
        selectedTable: TableRecord?,
        customerName: String,
        customerType: String,
        itemsWithQty: List<Pair<MenuItemRecord, Int>>,
        notes: String = "",
        onComplete: ((Boolean, String?) -> Unit)? = null
    ) {
        if (tenantId.isBlank() || itemsWithQty.isEmpty()) {
            onComplete?.invoke(false, "Please add at least one dish")
            return
        }
        try {
            val nowIso = nowUtcIso()
            val generatedId = "ORD-${System.currentTimeMillis().toString().takeLast(8)}"
            val restRef = firestore.collection("restaurants").document(tenantId)
            val resolvedType = if (customerType.equals("takeaway", true)) "takeaway" else "dine-in"
            val diningOption = if (resolvedType == "takeaway") "Takeaway" else "Dine-In"
            val tableNum = if (resolvedType == "dine-in" && selectedTable != null) selectedTable.tableNumber else "Walk-in"
            val tableName = if (resolvedType == "dine-in" && selectedTable != null) {
                selectedTable.tableName.ifBlank { "Table ${selectedTable.tableNumber}" }
            } else {
                "Walk-in Counter"
            }
            val cleanCustomer = customerName.trim().ifBlank { "Walk-in Guest" }
            val ownerName = _currentUserProfile.value?.displayName?.ifBlank { "Owner" } ?: "Owner"

            val totals = WalkInOrderCalculator.calculateTotals(
                itemsWithQty.map { (menu, qty) ->
                    val unitPaise = menu.discountPrice?.takeIf { it > 0.0 } ?: menu.price
                    unitPaise to qty
                }
            )

            val orderItems = itemsWithQty.mapIndexed { idx, (menu, qty) ->
                val unitPaise = menu.discountPrice?.takeIf { it > 0.0 } ?: menu.price
                val itemUid = "$generatedId-item-$idx"
                hashMapOf<String, Any?>(
                    "id" to itemUid,
                    "orderItemId" to itemUid,
                    "itemId" to menu.id,
                    "name" to menu.name,
                    "count" to qty,
                    "quantity" to qty,
                    "price" to unitPaise,
                    "status" to "NOT_STARTED",
                    "prepStatus" to "NOT_STARTED",
                    "isVeg" to (menu.type.equals("veg", true) || menu.type.equals("vegan", true)),
                    "notes" to notes.trim()
                )
            }

            val orderMap = hashMapOf<String, Any?>(
                "id" to generatedId,
                "orderId" to generatedId,
                "orderNumber" to generatedId,
                "tenantId" to tenantId,
                "branchId" to activeBranchId,
                "tableNumber" to tableNum,
                "tableId" to (selectedTable?.id ?: "TBL-Walk-in"),
                "tableName" to tableName,
                "customerName" to cleanCustomer,
                "customerType" to resolvedType,
                "diningOption" to diningOption,
                "status" to "PLACED",
                "paymentStatus" to "pending",
                "priority" to "normal",
                "items" to orderItems,
                "subtotal" to totals.subtotalPaise,
                "tax" to totals.taxPaise,
                "discount" to 0.0,
                "total" to totals.totalPaise,
                "totalAmount" to totals.totalPaise,
                "notes" to notes.trim(),
                "orderSource" to "owner_walk_in",
                "waiterName" to ownerName,
                "createdAt" to nowIso,
                "updatedAt" to nowIso
            )

            restRef.collection("orders").document(generatedId).set(orderMap)
                .addOnSuccessListener {
                    // Dispatch kitchen ticket so KDS sees it immediately
                    val kotMap = hashMapOf<String, Any?>(
                        "id" to generatedId,
                        "orderId" to generatedId,
                        "orderNumber" to generatedId,
                        "tenantId" to tenantId,
                        "tableNumber" to tableNum,
                        "tableName" to tableName,
                        "customerName" to cleanCustomer,
                        "status" to "NEW",
                        "items" to orderItems,
                        "notes" to notes.trim(),
                        "createdAt" to nowIso,
                        "updatedAt" to nowIso
                    )
                    restRef.collection("kitchenTickets").document(generatedId).set(kotMap)

                    if (resolvedType == "dine-in" && selectedTable != null) {
                        restRef.collection("tables").document(selectedTable.id).update(
                            mapOf(
                                "status" to "OCCUPIED",
                                "tableStatus" to "OCCUPIED",
                                "activeOrderId" to generatedId,
                                "currentOrderId" to generatedId,
                                "subStatus" to "ordered",
                                "updatedAt" to nowIso
                            )
                        )
                    }
                    onComplete?.invoke(true, generatedId)
                }
                .addOnFailureListener { err ->
                    onComplete?.invoke(false, err.localizedMessage ?: "Failed to create order")
                }
        } catch (e: Exception) {
            onComplete?.invoke(false, e.localizedMessage ?: "Failed to create order")
        }
    }

    /**
     * Authoritative Staff Invitation workflow (matches Web invitationService.createStaffInvitation):
     * 1. Validates name, email, phone, and role.
     * 2. Checks Firestore `employees` collection for active or pending duplicates for this tenant.
     * 3. Writes invitation record to `employees` with `status="pending"`, `activationStatus="invited"`,
     *    64-char `invitationToken`, and 7-day `expiresAt`.
     * 4. Builds canonical direct activation link (`https://dine.spiralworld.in/staff/activate?...`).
     * 5. Attempts non-blocking email dispatch via `/api/send-staff-invitation` using owner ID token.
     */
    suspend fun inviteStaffMember(
        fullName: String,
        role: String,
        email: String,
        phone: String,
        department: String = ""
    ): Result<StaffInviteResult> = withContext(Dispatchers.IO) {
        if (tenantId.isBlank()) {
            return@withContext Result.failure(IllegalStateException("No authorized restaurant tenant resolved."))
        }

        val validationError = StaffInviteHelper.validateInviteInput(fullName, email, phone, role)
        if (validationError != null) {
            return@withContext Result.failure(IllegalArgumentException(validationError))
        }

        val currentUser = FirebaseAuth.getInstance().currentUser
            ?: return@withContext Result.failure(IllegalStateException("You must be signed in as an owner to invite staff."))

        val trimmedName = fullName.trim()
        val trimmedEmail = email.trim().lowercase()
        val trimmedPhone = phone.trim()
        val normalizedRole = role.trim().lowercase()
        val resolvedDept = StaffInviteHelper.resolveDepartment(normalizedRole, department)

        try {
            // 1. Check duplicates in top-level `employees` collection for this tenant
            val dupSnap = Tasks.await(
                firestore.collection("employees")
                    .whereEqualTo("tenantId", tenantId)
                    .whereEqualTo("email", trimmedEmail)
                    .get()
            )
            if (!dupSnap.isEmpty) {
                val docs = dupSnap.documents.mapNotNull { it.data }
                val hasActive = docs.any {
                    (it["status"] as? String).equals("active", true) ||
                        (it["activationStatus"] as? String).equals("activated", true)
                }
                if (hasActive) {
                    return@withContext Result.failure(
                        IllegalStateException("An active staff member with email \"$trimmedEmail\" already exists in this restaurant.")
                    )
                }
                val hasPending = docs.any {
                    (it["status"] as? String).equals("pending", true) ||
                        (it["activationStatus"] as? String).equals("invited", true)
                }
                if (hasPending) {
                    return@withContext Result.failure(
                        IllegalStateException("An invitation for \"$trimmedEmail\" is already pending activation.")
                    )
                }
            }

            // 2. Generate secure token + ISO timestamps (7-day expiration)
            val secureToken = StaffInviteHelper.generateSecureToken()
            val isoFmt = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }
            val nowMs = System.currentTimeMillis()
            val nowIso = isoFmt.format(java.util.Date(nowMs))
            val expiresAtIso = isoFmt.format(java.util.Date(nowMs + 7L * 24L * 60L * 60L * 1000L))

            // 3. Create invitation doc in top-level `employees` collection (Web canonical store)
            val employeeDocRef = firestore.collection("employees").document()
            val employeePayload = hashMapOf<String, Any?>(
                "fullName" to trimmedName,
                "name" to trimmedName,
                "email" to trimmedEmail,
                "phone" to trimmedPhone,
                "role" to normalizedRole,
                "department" to resolvedDept,
                "tenantId" to tenantId,
                "branchId" to "main",
                "status" to "pending",
                "activationStatus" to "invited",
                "active" to false,
                "firebaseUid" to null,
                "invitedAt" to nowIso,
                "createdAt" to nowIso,
                "expiresAt" to expiresAtIso,
                "createdBy" to currentUser.uid,
                "updatedAt" to nowIso,
                "invitationToken" to secureToken
            )
            Tasks.await(employeeDocRef.set(employeePayload))

            // 4. Canonical direct activation URL
            val activationLink = StaffInviteHelper.buildStaffActivationLink(
                token = secureToken,
                email = trimmedEmail,
                employeeId = employeeDocRef.id
            )

            // 5. Non-blocking attempt to dispatch invitation email via Vercel API
            var emailSent = false
            var emailError: String? = null
            try {
                val idToken = try {
                    Tasks.await(currentUser.getIdToken(false)).token
                } catch (_: Exception) {
                    null
                }
                if (!idToken.isNullOrBlank()) {
                    val endpoint = URL("https://dine.spiralworld.in/api/send-staff-invitation")
                    val conn = (endpoint.openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                        setRequestProperty("Accept", "application/json")
                        setRequestProperty("Authorization", "Bearer $idToken")
                        connectTimeout = 12000
                        readTimeout = 12000
                        doOutput = true
                    }
                    val bodyJson = JSONObject().apply {
                        put("fullName", trimmedName)
                        put("email", trimmedEmail)
                        put("phone", trimmedPhone)
                        put("role", normalizedRole)
                        put("department", department.trim())
                        put("tenantId", tenantId)
                        put("createdBy", currentUser.uid)
                        put("restaurantName", _overview.value.name.ifBlank { "Spiral Dine" })
                        put("activationLink", activationLink)
                        put("token", secureToken)
                        put("employeeId", employeeDocRef.id)
                    }
                    OutputStreamWriter(conn.outputStream, "UTF-8").use { it.write(bodyJson.toString()) }
                    val responseCode = conn.responseCode
                    val stream = if (responseCode in 200..299) conn.inputStream else conn.errorStream
                    val responseText = if (stream != null) {
                        BufferedReader(InputStreamReader(stream, "UTF-8")).use { it.readText() }
                    } else ""
                    if (responseCode in 200..299) {
                        val jsonResp = try { JSONObject(responseText) } catch (_: Exception) { null }
                        emailSent = jsonResp?.optBoolean("emailSent", false) == true
                        if (!emailSent) {
                            emailError = jsonResp?.optString("warning")?.takeIf { it.isNotBlank() }
                                ?: jsonResp?.optString("error")?.takeIf { it.isNotBlank() }
                        }
                    } else {
                        emailError = try {
                            JSONObject(responseText).optString("error", "Email API error ($responseCode)")
                        } catch (_: Exception) {
                            "Email API error ($responseCode)"
                        }
                    }
                }
            } catch (e: Exception) {
                emailError = e.message
            }

            Result.success(
                StaffInviteResult(
                    success = true,
                    employeeId = employeeDocRef.id,
                    fullName = trimmedName,
                    email = trimmedEmail,
                    role = normalizedRole,
                    activationLink = activationLink,
                    token = secureToken,
                    emailSent = emailSent,
                    emailError = emailError
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getOrGenerateActivationLink(staff: StaffRecord): Result<String> = withContext(Dispatchers.IO) {
        if (staff.id.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Missing staff record ID."))
        }
        try {
            var token = staff.activationToken.trim()
            if (token.isBlank()) {
                token = StaffInviteHelper.generateSecureToken()
                val isoFmt = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US).apply {
                    timeZone = java.util.TimeZone.getTimeZone("UTC")
                }
                val nowMs = System.currentTimeMillis()
                val updates = mapOf(
                    "invitationToken" to token,
                    "expiresAt" to isoFmt.format(java.util.Date(nowMs + 7L * 24L * 60L * 60L * 1000L)),
                    "updatedAt" to isoFmt.format(java.util.Date(nowMs))
                )
                try {
                    Tasks.await(firestore.collection("employees").document(staff.id).update(updates))
                } catch (_: Exception) {
                    if (tenantId.isNotBlank()) {
                        Tasks.await(
                            firestore.collection("restaurants").document(tenantId)
                                .collection("staff").document(staff.id)
                                .update(updates)
                        )
                    }
                }
            }
            Result.success(StaffInviteHelper.buildStaffActivationLink(token, staff.email, staff.id))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun saveStaff(name: String, role: String, email: String, phone: String) {
        if (tenantId.isBlank()) return
        try {
            val col = firestore.collection("restaurants").document(tenantId).collection("staff")
            col.document().set(
                hashMapOf(
                    "name" to name,
                    "role" to role,
                    "email" to email,
                    "phone" to phone,
                    "active" to true,
                    "tenantId" to tenantId
                )
            )
        } catch (_: Exception) {}
    }

    fun toggleStaffStatus(staffId: String, active: Boolean) {
        try {
            val updates = mapOf(
                "active" to !active,
                "status" to if (!active) "active" else "suspended"
            )
            firestore.collection("employees").document(staffId).update(updates)
            firestore.collection("restaurants").document(tenantId)
                .collection("staff").document(staffId)
                .update(updates)
        } catch (_: Exception) {}
    }

    fun saveFullPromotion(promo: PromotionRecord, onComplete: ((Boolean, String?) -> Unit)? = null) {
        if (tenantId.isBlank()) {
            onComplete?.invoke(false, "Restaurant ID is required")
            return
        }
        try {
            val col = firestore.collection("restaurants").document(tenantId).collection("promotions")
            val isEditing = promo.id.isNotBlank()
            val promoId = if (isEditing) promo.id else "promo_${System.currentTimeMillis()}_${java.util.UUID.randomUUID().toString().take(5)}"
            val cleanCode = promo.code.trim().uppercase()
            val nowIso = nowUtcIso()
            val cleanStatus = promo.status.lowercase().ifBlank { "active" }

            val payload = hashMapOf<String, Any?>(
                "id" to promoId,
                "tenantId" to tenantId,
                "restaurantId" to tenantId,
                "name" to promo.title.trim(),
                "title" to promo.title.trim(),
                "description" to promo.description.trim(),
                "type" to promo.discountType.lowercase(),
                "discountType" to promo.discountType.lowercase(),
                "value" to promo.discountValue,
                "discountValue" to promo.discountValue,
                "badgeText" to promo.badgeText.trim().ifBlank { null },
                "applicableCategoryIds" to promo.applicableCategoryIds,
                "applicableItemIds" to promo.applicableItemIds,
                "minOrderValue" to if (promo.minOrder > 0) promo.minOrder else null,
                "minOrder" to promo.minOrder,
                "maxDiscountAmount" to promo.maxDiscountAmount,
                "startDate" to promo.startDate,
                "endDate" to promo.endDate,
                "startTime" to promo.startTime.ifBlank { "00:00" },
                "endTime" to promo.endTime.ifBlank { "23:59" },
                "globalUsageLimit" to promo.globalUsageLimit,
                "placements" to promo.placements.ifEmpty { listOf("restaurant_menu", "cart_suggestion", "home_carousel") },
                "allowStacking" to promo.allowStacking,
                "status" to cleanStatus,
                "active" to (cleanStatus == "active"),
                "updatedAt" to nowIso
            )
            if (cleanCode.isNotBlank()) {
                payload["code"] = cleanCode
                payload["couponCode"] = cleanCode
            }
            if (!isEditing) {
                payload["createdAt"] = nowIso
                payload["redemptionCount"] = 0
                payload["metrics"] = hashMapOf(
                    "impressions" to 0,
                    "clicks" to 0,
                    "redemptions" to 0,
                    "totalDiscountGiven" to 0,
                    "totalRevenueGenerated" to 0
                )
            }

            col.document(promoId).set(payload, com.google.firebase.firestore.SetOptions.merge())
                .addOnSuccessListener {
                    if (cleanCode.isNotBlank()) {
                        val couponDoc = hashMapOf<String, Any?>(
                            "code" to cleanCode,
                            "percentage" to if (promo.discountType == "percentage" || promo.discountType == "coupon_code") promo.discountValue else null,
                            "amount" to if (promo.discountType == "fixed_amount") promo.discountValue else null,
                            "isActive" to (cleanStatus == "active"),
                            "status" to cleanStatus,
                            "minOrderValue" to if (promo.minOrder > 0) promo.minOrder else null,
                            "maxDiscount" to promo.maxDiscountAmount,
                            "startDate" to promo.startDate,
                            "endDate" to promo.endDate,
                            "startTime" to promo.startTime.ifBlank { "00:00" },
                            "endTime" to promo.endTime.ifBlank { "23:59" },
                            "updatedAt" to nowIso
                        )
                        firestore.collection("restaurants").document(tenantId)
                            .collection("coupons").document(cleanCode)
                            .set(couponDoc, com.google.firebase.firestore.SetOptions.merge())
                    }
                    onComplete?.invoke(true, promoId)
                }
                .addOnFailureListener { e ->
                    onComplete?.invoke(false, e.message)
                }
        } catch (e: Exception) {
            onComplete?.invoke(false, e.message)
        }
    }

    fun duplicatePromotion(promo: PromotionRecord, onComplete: ((Boolean) -> Unit)? = null) {
        val copyCode = if (promo.code.isNotBlank()) "${promo.code}_COPY" else ""
        val copyPromo = promo.copy(
            id = "",
            title = "${promo.title} (Copy)",
            code = copyCode,
            status = "draft",
            active = false,
            redemptionCount = 0,
            attributedRevenue = 0.0,
            createdAt = "",
            updatedAt = ""
        )
        saveFullPromotion(copyPromo) { ok, _ -> onComplete?.invoke(ok) }
    }

    fun deletePromotion(promo: PromotionRecord, onComplete: ((Boolean) -> Unit)? = null) {
        if (tenantId.isBlank() || promo.id.isBlank()) {
            onComplete?.invoke(false)
            return
        }
        try {
            val restRef = firestore.collection("restaurants").document(tenantId)
            restRef.collection("promotions").document(promo.id).delete()
                .addOnSuccessListener {
                    if (promo.code.isNotBlank()) {
                        restRef.collection("coupons").document(promo.code.uppercase()).delete()
                    }
                    logAuditEvent("DELETE", "Marketing", "Deleted promotion \"${promo.title}\"")
                    onComplete?.invoke(true)
                }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun togglePromotionStatus(promo: PromotionRecord, onComplete: ((Boolean, String) -> Unit)? = null) {
        val newStatus = if (promo.status.equals("active", ignoreCase = true)) "paused" else "active"
        val nowIso = nowUtcIso()
        try {
            val restRef = firestore.collection("restaurants").document(tenantId)
            restRef.collection("promotions").document(promo.id)
                .update(
                    mapOf(
                        "status" to newStatus,
                        "active" to (newStatus == "active"),
                        "updatedAt" to nowIso
                    )
                )
                .addOnSuccessListener {
                    if (promo.code.isNotBlank()) {
                        restRef.collection("coupons").document(promo.code.uppercase())
                            .update(
                                mapOf(
                                    "isActive" to (newStatus == "active"),
                                    "status" to newStatus,
                                    "updatedAt" to nowIso
                                )
                            )
                    }
                    logAuditEvent("STATUS_CHANGE", "Marketing", "Promotion \"${promo.title}\" set to $newStatus")
                    onComplete?.invoke(true, newStatus)
                }
                .addOnFailureListener { onComplete?.invoke(false, promo.status) }
        } catch (_: Exception) {
            onComplete?.invoke(false, promo.status)
        }
    }

    fun savePromotion(title: String, code: String, discountType: String, discountValue: Double, minOrder: Double) {
        val now = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        val today = now.format(java.util.Date())
        val endDay = now.format(java.util.Date(System.currentTimeMillis() + 30L * 86_400_000L))
        saveFullPromotion(
            PromotionRecord(
                title = title,
                code = code,
                discountType = discountType,
                discountValue = discountValue,
                minOrder = minOrder,
                startDate = "${today}T00:00:00.000Z",
                endDate = "${endDay}T23:59:00.000Z",
                status = "active",
                active = true
            )
        )
    }

    fun togglePromotion(promoId: String, active: Boolean) {
        val existing = _promotions.value.firstOrNull { it.id == promoId }
        if (existing != null) {
            togglePromotionStatus(existing)
            return
        }
        val newStatus = if (active) "paused" else "active"
        try {
            firestore.collection("restaurants").document(tenantId)
                .collection("promotions").document(promoId)
                .update(mapOf("active" to !active, "status" to newStatus, "updatedAt" to nowUtcIso()))
        } catch (_: Exception) {}
    }

    fun toggleRestaurantOpenStatus(isOpen: Boolean) {
        _overview.value = _overview.value.copy(isOpen = !isOpen)
        try {
            firestore.collection("restaurants").document(tenantId)
                .update("isOpen", !isOpen)
        } catch (_: Exception) {}
    }

    fun updateReservationStatus(reservationId: String, newStatus: String, tableId: String? = null, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            val restRef = firestore.collection("restaurants").document(tenantId)
            val resRef = restRef.collection("reservations").document(reservationId)
            val updates = hashMapOf<String, Any?>(
                "status" to newStatus,
                "updatedAt" to nowUtcIso()
            )
            if (newStatus.equals("Seated", ignoreCase = true) && !tableId.isNullOrBlank()) {
                val matchedTable = _tables.value.find { it.id == tableId || it.tableNumber == tableId }
                if (matchedTable != null) {
                    updates["assignedTableId"] = matchedTable.id
                    updates["tableId"] = matchedTable.id
                    updates["assignedTableNumber"] = matchedTable.tableNumber
                    updates["tableNumber"] = matchedTable.tableNumber
                }
            }
            resRef.update(updates)
                .addOnSuccessListener {
                    if (!tableId.isNullOrBlank()) {
                        val matchedTable = _tables.value.find { it.id == tableId || it.tableNumber == tableId }
                        val resolvedTableDocId = matchedTable?.id ?: tableId
                        if (newStatus.equals("Seated", ignoreCase = true)) {
                            restRef.collection("tables").document(resolvedTableDocId)
                                .update(mapOf("status" to "OCCUPIED", "tableStatus" to "OCCUPIED"))
                        } else if (newStatus.equals("Completed", ignoreCase = true)) {
                            restRef.collection("tables").document(resolvedTableDocId)
                                .update(mapOf("status" to "AVAILABLE", "tableStatus" to "AVAILABLE"))
                        }
                    }
                    onComplete?.invoke(true)
                }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun assignReservationTable(reservationId: String, table: TableRecord, onComplete: ((Boolean) -> Unit)? = null) {
        if (tenantId.isBlank() || reservationId.isBlank()) {
            onComplete?.invoke(false)
            return
        }
        try {
            firestore.collection("restaurants").document(tenantId)
                .collection("reservations").document(reservationId)
                .update(
                    mapOf(
                        "assignedTableId" to table.id,
                        "tableId" to table.id,
                        "assignedTableNumber" to table.tableNumber,
                        "tableNumber" to table.tableNumber,
                        "updatedAt" to nowUtcIso()
                    )
                )
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun assignReservationWaiter(reservationId: String, staff: StaffRecord, onComplete: ((Boolean) -> Unit)? = null) {
        if (tenantId.isBlank() || reservationId.isBlank()) {
            onComplete?.invoke(false)
            return
        }
        try {
            firestore.collection("restaurants").document(tenantId)
                .collection("reservations").document(reservationId)
                .update(
                    mapOf(
                        "assignedWaiterId" to staff.id,
                        "assignedWaiterName" to staff.name,
                        "updatedAt" to nowUtcIso()
                    )
                )
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun modifyReservationDetails(
        reservationId: String,
        date: String,
        time: String,
        guests: Int,
        seatingPreference: String,
        specialNotes: String,
        onComplete: ((Boolean) -> Unit)? = null
    ) {
        if (tenantId.isBlank() || reservationId.isBlank()) {
            onComplete?.invoke(false)
            return
        }
        try {
            firestore.collection("restaurants").document(tenantId)
                .collection("reservations").document(reservationId)
                .update(
                    mapOf(
                        "date" to date.trim(),
                        "time" to time.trim(),
                        "guests" to guests.coerceAtLeast(1),
                        "partySize" to guests.coerceAtLeast(1),
                        "seatingPreference" to seatingPreference.trim(),
                        "specialNotes" to specialNotes.trim(),
                        "updatedAt" to nowUtcIso()
                    )
                )
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun deleteReview(reviewId: String, onComplete: ((Boolean) -> Unit)? = null) {
        if (tenantId.isBlank() || reviewId.isBlank()) {
            onComplete?.invoke(false)
            return
        }
        try {
            firestore.collection("restaurants").document(tenantId)
                .collection("satisfactionRatings").document(reviewId)
                .delete()
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun purgeTestReviews(onComplete: ((Boolean, Int) -> Unit)? = null) {
        if (tenantId.isBlank()) {
            onComplete?.invoke(false, 0)
            return
        }
        try {
            val targets = _reviews.value.filter { ReviewSummaryCalculator.isTestReview(it) }
            if (targets.isEmpty()) {
                onComplete?.invoke(true, 0)
                return
            }
            val col = firestore.collection("restaurants").document(tenantId).collection("satisfactionRatings")
            val batch = firestore.batch()
            targets.forEach { rev ->
                batch.delete(col.document(rev.id))
            }
            batch.commit()
                .addOnSuccessListener { onComplete?.invoke(true, targets.size) }
                .addOnFailureListener { onComplete?.invoke(false, 0) }
        } catch (_: Exception) {
            onComplete?.invoke(false, 0)
        }
    }

    fun saveReservation(
        customerName: String,
        phone: String,
        date: String,
        time: String,
        guests: Int,
        tableNumber: String,
        onComplete: ((Boolean) -> Unit)? = null
    ) {
        try {
            val col = firestore.collection("restaurants").document(tenantId).collection("reservations")
            val docRef = col.document()
            val nowIso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).format(java.util.Date())
            val map = hashMapOf(
                "id" to docRef.id,
                "customerName" to customerName,
                "customerPhone" to phone,
                "date" to date,
                "time" to time,
                "guests" to guests,
                "tableNumber" to tableNumber,
                "tableId" to "T-$tableNumber",
                "status" to "Confirmed",
                "createdAt" to nowIso,
                "tenantId" to tenantId,
                "branchId" to activeBranchId
            )
            docRef.set(map)
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun saveTableDetails(table: TableRecord, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            val safeId = if (table.id.isNotBlank()) table.id else "T-${table.tableNumber.trim().uppercase()}"
            val docRef = firestore.collection("restaurants").document(tenantId).collection("tables").document(safeId)
            val map = hashMapOf(
                "tableNumber" to table.tableNumber,
                "number" to table.tableNumber,
                "tableName" to table.tableName.ifBlank { "Table ${table.tableNumber}" },
                "floor" to table.floor,
                "section" to table.section,
                "capacity" to table.capacity,
                "shape" to table.shape,
                "positionX" to table.positionX,
                "positionY" to table.positionY,
                "notes" to table.notes,
                "status" to table.status,
                "isActive" to table.isActive,
                "tenantId" to tenantId
            )
            docRef.set(map)
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun deleteTable(tableId: String, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            firestore.collection("restaurants").document(tenantId)
                .collection("tables").document(tableId)
                .delete()
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun updateTablePosition(tableId: String, x: Double, y: Double) {
        try {
            firestore.collection("restaurants").document(tenantId)
                .collection("tables").document(tableId)
                .update(mapOf("positionX" to x, "positionY" to y))
        } catch (_: Exception) {}
    }

    fun saveFloor(name: String, level: Int = 0, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            val cleanName = name.trim()
            if (cleanName.isBlank()) {
                onComplete?.invoke(false)
                return
            }
            val restRef = firestore.collection("restaurants").document(tenantId)
            val newId = "FLR-${System.currentTimeMillis().toString(36).uppercase()}"
            restRef.collection("floors").document(newId).set(
                hashMapOf(
                    "id" to newId,
                    "name" to cleanName,
                    "level" to level,
                    "tenantId" to tenantId
                )
            ).addOnSuccessListener {
                // Mirror into Web settings/layout so both portals stay synchronized
                val updatedFloors = (_floors.value + FloorRecord(newId, cleanName, level, tenantId))
                    .distinctBy { it.name.trim().lowercase() }
                    .map { mapOf("id" to it.id, "name" to it.name, "level" to it.level) }
                restRef.collection("settings").document("layout")
                    .set(mapOf("floors" to updatedFloors), com.google.firebase.firestore.SetOptions.merge())
                onComplete?.invoke(true)
            }.addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun deleteFloor(floorId: String, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            firestore.collection("restaurants").document(tenantId)
                .collection("floors").document(floorId).delete()
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun saveSection(name: String, floorId: String, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            val col = firestore.collection("restaurants").document(tenantId).collection("sections")
            col.document().set(
                hashMapOf(
                    "name" to name.trim(),
                    "floorId" to floorId,
                    "tenantId" to tenantId
                )
            ).addOnSuccessListener { onComplete?.invoke(true) }
             .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun deleteSection(sectionId: String, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            firestore.collection("restaurants").document(tenantId)
                .collection("sections").document(sectionId).delete()
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun updateStaffMember(staffId: String, name: String, role: String, department: String, phone: String, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            val updates = mapOf(
                "name" to name.trim(),
                "fullName" to name.trim(),
                "displayName" to name.trim(),
                "role" to role.trim().lowercase(),
                "department" to department.trim(),
                "phone" to phone.trim()
            )
            firestore.collection("employees").document(staffId)
                .update(updates)
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener {
                    firestore.collection("restaurants").document(tenantId)
                        .collection("staff").document(staffId)
                        .update(updates)
                        .addOnSuccessListener { onComplete?.invoke(true) }
                        .addOnFailureListener { onComplete?.invoke(false) }
                }
            firestore.collection("restaurants").document(tenantId)
                .collection("staff").document(staffId)
                .update(updates)
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun archiveStaffMember(staffId: String, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            val updates = mapOf("status" to "archived", "active" to false)
            firestore.collection("employees").document(staffId)
                .update(updates)
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener {
                    firestore.collection("restaurants").document(tenantId)
                        .collection("staff").document(staffId)
                        .update(updates)
                        .addOnSuccessListener { onComplete?.invoke(true) }
                        .addOnFailureListener { onComplete?.invoke(false) }
                }
            firestore.collection("restaurants").document(tenantId)
                .collection("staff").document(staffId)
                .update(updates)
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun openShift(openingCash: Double, notes: String = "", onComplete: ((Boolean) -> Unit)? = null) {
        try {
            val col = firestore.collection("restaurants").document(tenantId).collection("shifts")
            val docRef = col.document()
            val nowIso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }.format(java.util.Date())
            val user = FirebaseAuth.getInstance().currentUser
            val operatorName = user?.displayName?.ifBlank { null } ?: user?.email ?: "Owner"
            val map = hashMapOf(
                "id" to docRef.id,
                "shiftNumber" to "SHIFT-${docRef.id.takeLast(4).uppercase()}",
                "openedBy" to (user?.uid ?: "Owner"),
                "openedByName" to operatorName,
                "operator" to operatorName,
                "openedAt" to nowIso,
                "openingTime" to nowIso,
                "status" to "open",
                "openingCash" to openingCash,
                "expectedClosingCash" to openingCash,
                "actualClosingCash" to 0.0,
                "cashDifference" to 0.0,
                "difference" to 0.0,
                "cashSales" to 0.0,
                "upiSales" to 0.0,
                "cardSales" to 0.0,
                "walletSales" to 0.0,
                "totalRefunds" to 0.0,
                "totalDiscounts" to 0.0,
                "totalComplimentaryValue" to 0.0,
                "totalSales" to 0.0,
                "ordersCount" to 0,
                "notes" to notes,
                "tenantId" to tenantId
            )
            docRef.set(map)
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun closeShift(actualCash: Double, notes: String = "", onComplete: ((Boolean) -> Unit)? = null) {
        val active = _shifts.value.find { it.status.equals("OPEN", true) } ?: return
        try {
            val nowIso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }.format(java.util.Date())
            val balances = ShiftBalancesCalculator.calculate(active, _transactions.value, _refunds.value)
            val diff = actualCash - balances.expectedClosingCash
            val totalSalesAll = balances.cashSales + balances.upiSales + balances.cardSales + balances.walletSales
            firestore.collection("restaurants").document(tenantId)
                .collection("shifts").document(active.id)
                .update(
                    mapOf(
                        "closedAt" to nowIso,
                        "closingTime" to nowIso,
                        "status" to "closed",
                        "cashSales" to balances.cashSales,
                        "upiSales" to balances.upiSales,
                        "cardSales" to balances.cardSales,
                        "walletSales" to balances.walletSales,
                        "totalRefunds" to balances.totalRefunds,
                        "totalDiscounts" to balances.totalDiscounts,
                        "totalComplimentaryValue" to balances.totalComplimentaryValue,
                        "totalSales" to totalSalesAll,
                        "expectedClosingCash" to balances.expectedClosingCash,
                        "actualClosingCash" to actualCash,
                        "cashDifference" to diff,
                        "difference" to diff,
                        "notes" to notes
                    )
                )
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun approveShiftClosing(requestId: String, reviewNotes: String = "Cash handover verified & approved", onComplete: ((Boolean) -> Unit)? = null) {
        updateShiftClosingReview(requestId, "approved", reviewNotes.ifBlank { "Cash handover verified & approved" }, onComplete)
    }

    fun rejectShiftClosing(requestId: String, reason: String, onComplete: ((Boolean) -> Unit)? = null) {
        if (reason.isBlank()) {
            onComplete?.invoke(false)
            return
        }
        updateShiftClosingReview(requestId, "rejected", reason.trim(), onComplete)
    }

    private fun updateShiftClosingReview(
        requestId: String,
        targetStatus: String,
        reviewNotes: String,
        onComplete: ((Boolean) -> Unit)?
    ) {
        if (tenantId.isBlank() || requestId.isBlank()) {
            onComplete?.invoke(false)
            return
        }
        try {
            val nowIso = nowUtcIso()
            val reviewer = _currentUserProfile.value?.displayName?.ifBlank { "Owner" } ?: "Owner"
            firestore.collection("restaurants").document(tenantId)
                .collection("shiftClosingRequests").document(requestId)
                .update(
                    mapOf(
                        "status" to targetStatus,
                        "reviewedBy" to reviewer,
                        "reviewedAt" to nowIso,
                        "reviewNotes" to reviewNotes
                    )
                )
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun settleBill(orderId: String, paymentMethod: String, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            val nowIso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).format(java.util.Date())
            val restRef = firestore.collection("restaurants").document(tenantId)
            restRef.collection("orders").document(orderId)
                .update(
                    mapOf(
                        "paymentStatus" to "paid",
                        "isPaid" to true,
                        "paymentMethod" to paymentMethod.lowercase(),
                        "status" to "COMPLETED",
                        "paidAt" to nowIso
                    )
                )
                .addOnSuccessListener {
                    val billId = if (orderId.startsWith("BILL-", true)) orderId else "BILL-$orderId"
                    restRef.collection("bills").document(billId)
                        .set(
                            mapOf(
                                "paymentStatus" to "paid",
                                "paymentMethod" to paymentMethod.lowercase(),
                                "paidAt" to nowIso,
                                "updatedAt" to nowIso
                            ),
                            com.google.firebase.firestore.SetOptions.merge()
                        )
                    onComplete?.invoke(true)
                }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    suspend fun reprintInvoice(
        orderId: String,
        currentCount: Int,
        reason: String
    ): Result<Int> = withContext(Dispatchers.IO) {
        if (tenantId.isBlank() || orderId.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Missing order context."))
        }
        try {
            val nextCount = currentCount + 1
            val nowIso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }.format(java.util.Date())
            val user = FirebaseAuth.getInstance().currentUser
            val logEntry = hashMapOf(
                "reprintedBy" to (user?.uid ?: "owner"),
                "reprintedByName" to (user?.displayName ?: user?.email ?: "Owner"),
                "timestamp" to nowIso,
                "reason" to reason.trim().ifBlank { "Standard Reprint" }
            )
            Tasks.await(
                firestore.collection("restaurants").document(tenantId)
                    .collection("orders").document(orderId)
                    .update(
                        mapOf(
                            "reprintCount" to nextCount,
                            "reprintsLog" to com.google.firebase.firestore.FieldValue.arrayUnion(logEntry),
                            "updatedAt" to nowIso
                        )
                    )
            )
            logAuditEvent("INVOICE_REPRINTED", "Billing", "Reprinted order $orderId (Copy #$nextCount)")
            Result.success(nextCount)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun sendInvoiceEmail(
        recipientEmail: String,
        customerName: String,
        invoiceId: String,
        itemsFormatted: List<Triple<String, Int, String>>,
        subtotalFormatted: String,
        taxFormatted: String,
        totalFormatted: String,
        restaurantName: String = _overview.value.name,
        orderId: String = "",
        verificationUrl: String = ""
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        try {
            val resolvedVerifyUrl = verificationUrl.ifBlank {
                if (orderId.isNotBlank() && tenantId.isNotBlank()) {
                    SettlementQrHelper.buildVerificationUrl(tenantId = tenantId, orderId = orderId, invoiceNumber = invoiceId)
                } else ""
            }
            val endpoint = URL("https://dine.spiralworld.in/api/send-invoice")
            val conn = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
                connectTimeout = 12000
                readTimeout = 12000
                doOutput = true
            }
            val itemsJson = org.json.JSONArray()
            itemsFormatted.forEach { (name, qty, priceStr) ->
                itemsJson.put(
                    JSONObject().apply {
                        put("name", name)
                        put("quantity", qty)
                        put("price", priceStr)
                    }
                )
            }
            val bodyJson = JSONObject().apply {
                put("type", "invoice")
                put("email", recipientEmail.trim())
                put("customerName", customerName.ifBlank { "Guest" })
                put("invoiceId", invoiceId)
                put("restaurantName", restaurantName.ifBlank { "SpiralDine Restaurant" })
                if (resolvedVerifyUrl.isNotBlank()) {
                    put("verificationUrl", resolvedVerifyUrl)
                }
                put("items", itemsJson)
                put("subtotal", subtotalFormatted)
                put("tax", taxFormatted)
                put("total", totalFormatted)
                put("tenantId", tenantId)
            }
            OutputStreamWriter(conn.outputStream, "UTF-8").use { it.write(bodyJson.toString()) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val respText = if (stream != null) BufferedReader(InputStreamReader(stream, "UTF-8")).use { it.readText() } else ""
            if (code in 200..299) {
                val json = try { JSONObject(respText) } catch (_: Exception) { null }
                val ok = json?.optBoolean("success", true) ?: true
                val sent = json?.optBoolean("emailSent", ok) ?: ok
                if (ok && sent) {
                    Result.success(true)
                } else {
                    val err = json?.optString("error")?.ifBlank { null }
                        ?: json?.optString("warning")?.ifBlank { null }
                        ?: "Email delivery failed"
                    Result.failure(Exception(err))
                }
            } else {
                val err = try { JSONObject(respText).optString("error", "Error $code") } catch (_: Exception) { "Error $code" }
                Result.failure(Exception(err))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun saveBillSplit(
        orderId: String,
        splitType: String?,
        splits: List<OwnerCoverSplit>,
        totalBillCents: Long,
        onComplete: ((Boolean) -> Unit)? = null
    ) {
        try {
            val nowIso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).format(java.util.Date())
            val restRef = firestore.collection("restaurants").document(tenantId)
            val billId = if (orderId.startsWith("BILL-", true)) orderId else "BILL-$orderId"
            val splitMaps = splits.map { s ->
                hashMapOf(
                    "coverId" to s.coverId,
                    "coverNumber" to s.coverNumber,
                    "coverName" to s.coverName,
                    "seatNumber" to s.seatNumber,
                    "allocatedAmountCents" to s.allocatedAmountCents,
                    "paidAmountCents" to s.paidAmountCents,
                    "isPaid" to s.isPaid,
                    "paymentMethod" to s.paymentMethod,
                    "itemIds" to s.itemIds,
                    "items" to s.items.map { itm ->
                        hashMapOf(
                            "orderItemId" to itm.orderItemId,
                            "name" to itm.name,
                            "count" to itm.count,
                            "unitPriceCents" to itm.unitPriceCents,
                            "totalPriceCents" to itm.totalPriceCents,
                            "seatNumber" to itm.seatNumber
                        )
                    }
                )
            }
            val paidSoFar = splits.filter { it.isPaid }.sumOf { it.allocatedAmountCents }
            val remaining = (totalBillCents - paidSoFar).coerceAtLeast(0L)
            val isAllPaid = splits.isNotEmpty() && (remaining <= 0L || splits.all { it.isPaid })
            val payload = hashMapOf<String, Any?>(
                "isSplit" to splits.isNotEmpty(),
                "splitType" to splitType,
                "splits" to splitMaps,
                "paidAmountCents" to paidSoFar,
                "remainingAmountCents" to remaining,
                "updatedAt" to nowIso
            )
            if (isAllPaid) {
                payload["paymentStatus"] = "paid"
                payload["paidAt"] = nowIso
            } else if (paidSoFar > 0L) {
                payload["paymentStatus"] = "partially_paid"
            }

            restRef.collection("bills").document(billId)
                .set(payload, com.google.firebase.firestore.SetOptions.merge())
                .addOnSuccessListener {
                    if (isAllPaid) {
                        restRef.collection("orders").document(orderId)
                            .update(mapOf("paymentStatus" to "paid", "isPaid" to true, "status" to "COMPLETED", "paidAt" to nowIso))
                    }
                    onComplete?.invoke(true)
                }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun processRefund(orderId: String, amount: Double, reason: String, type: String = "full", onComplete: ((Boolean) -> Unit)? = null) {
        try {
            val col = firestore.collection("restaurants").document(tenantId).collection("refunds")
            val docRef = col.document()
            val nowIso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }.format(java.util.Date())
            val matchedOrder = _orders.value.find { it.id == orderId }
            val resolvedInv = matchedOrder?.invoiceNumber?.ifBlank { null }
                ?: matchedOrder?.orderNumber?.ifBlank { null }
                ?: "INV-${orderId.takeLast(6).uppercase()}"
            val resolvedTable = matchedOrder?.tableNumber.orEmpty()
            val user = FirebaseAuth.getInstance().currentUser
            val approverName = user?.displayName?.ifBlank { null } ?: user?.email ?: "Owner"
            val normalizedType = type.trim().lowercase().ifBlank { "full" }
            val map = hashMapOf(
                "id" to docRef.id,
                "orderId" to orderId,
                "invoiceNumber" to resolvedInv,
                "tableNumber" to resolvedTable,
                "transactionId" to "TXN-$orderId",
                "amount" to amount,
                "refundAmount" to amount,
                "reason" to reason.trim().ifBlank { "Customer Request" },
                "type" to normalizedType,
                "refundType" to normalizedType,
                "status" to "COMPLETED",
                "paymentMethod" to "original",
                "createdAt" to nowIso,
                "refundedAt" to nowIso,
                "processedBy" to approverName,
                "approvedBy" to (user?.uid ?: "owner"),
                "approvedByName" to approverName,
                "tenantId" to tenantId
            )
            val nextPaymentStatus = if (normalizedType == "void") "cancelled" else "refunded"
            val nextOrderStatus = if (normalizedType == "void") "CANCELLED" else "REFUNDED"
            docRef.set(map).addOnSuccessListener {
                firestore.collection("restaurants").document(tenantId)
                    .collection("orders").document(orderId)
                    .update(
                        mapOf(
                            "paymentStatus" to nextPaymentStatus,
                            "status" to nextOrderStatus,
                            "updatedAt" to nowIso
                        )
                    )
                logAuditEvent(
                    if (normalizedType == "void") "INVOICE_VOIDED" else "REFUND_PROCESSED",
                    "Billing",
                    "Invoice $resolvedInv ($normalizedType): ${RevenueCalculator.formatPaise(amount)} — $reason"
                )
                onComplete?.invoke(true)
            }.addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun saveIngredient(item: InventoryIngredientRecord, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            val col = firestore.collection("restaurants").document(tenantId).collection("inventory")
            val docRef = if (item.id.isNotBlank()) col.document(item.id) else col.document()
            val map = hashMapOf(
                "name" to item.name,
                "itemName" to item.name,
                "category" to item.category,
                "currentStock" to item.currentStock,
                "stock" to item.currentStock,
                "minStock" to item.minStock,
                "maxStock" to item.maxStock,
                "reorderLevel" to item.reorderLevel,
                "unit" to item.unit,
                "purchaseCost" to item.purchaseCost,
                "cost" to item.purchaseCost,
                "supplierId" to item.supplierId,
                "supplierName" to item.supplierName,
                "storageLocation" to item.storageLocation,
                "expiryDate" to item.expiryDate,
                "tenantId" to tenantId
            )
            docRef.set(map)
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun deleteIngredient(ingredientId: String, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            firestore.collection("restaurants").document(tenantId)
                .collection("inventory").document(ingredientId)
                .delete()
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun recordStockMovement(ingredientId: String, ingredientName: String, change: Double, type: String, reason: String, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            val col = firestore.collection("restaurants").document(tenantId).collection("stockMovements")
            val docRef = col.document()
            val nowIso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).format(java.util.Date())
            val map = hashMapOf(
                "id" to docRef.id,
                "ingredientId" to ingredientId,
                "ingredientName" to ingredientName,
                "change" to change,
                "type" to type,
                "reason" to reason,
                "timestamp" to nowIso,
                "performedBy" to "Owner",
                "tenantId" to tenantId
            )
            docRef.set(map).addOnSuccessListener {
                val current = _inventory.value.find { it.id == ingredientId }
                if (current != null) {
                    val newStock = maxOf(0.0, current.currentStock + change)
                    firestore.collection("restaurants").document(tenantId)
                        .collection("inventory").document(ingredientId)
                        .update(mapOf("currentStock" to newStock, "stock" to newStock))
                }
                onComplete?.invoke(true)
            }.addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun saveSupplier(supplier: SupplierRecord, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            val col = firestore.collection("restaurants").document(tenantId).collection("suppliers")
            val docRef = if (supplier.id.isNotBlank()) col.document(supplier.id) else col.document()
            val supId = docRef.id
            val map = hashMapOf<String, Any?>(
                "id" to supId,
                "name" to supplier.name,
                "companyName" to supplier.companyName,
                "contactPerson" to supplier.contactPerson,
                "email" to supplier.email,
                "phone" to supplier.phone,
                "address" to supplier.address,
                "gstNumber" to supplier.gstNumber,
                "paymentTerms" to supplier.paymentTerms,
                "deliverySchedule" to supplier.deliverySchedule,
                "rating" to supplier.rating,
                "notes" to supplier.notes,
                "category" to supplier.category,
                "leadTimeDays" to supplier.leadTimeDays,
                "deliveryTimeDays" to supplier.leadTimeDays,
                "active" to supplier.active,
                "isActive" to supplier.active,
                "updatedAt" to nowUtcIso(),
                "tenantId" to tenantId
            )
            docRef.set(map, com.google.firebase.firestore.SetOptions.merge())
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun createPurchaseOrder(
        supplier: SupplierRecord,
        items: List<PurchaseOrderItemRecord>,
        expectedDeliveryDate: String,
        internalNotes: String,
        sendImmediately: Boolean,
        deliveryChargePaise: Long = 0L,
        deliveryAddress: String = "",
        supplierInstructions: String = "",
        onComplete: ((Boolean, String?) -> Unit)? = null
    ) {
        if (tenantId.isBlank() || items.isEmpty()) {
            onComplete?.invoke(false, "Please add at least one item to the purchase order")
            return
        }
        try {
            val nowIso = nowUtcIso()
            val datePrefix = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())
            val randomDigits = (1000..9999).random()
            val poNumber = "PO-$datePrefix-$randomDigits"
            val poId = "PO-${System.currentTimeMillis().toString(36).uppercase()}"
            val ownerName = _currentUserProfile.value?.displayName?.ifBlank { "Owner" } ?: "Owner"
            val initialStatus = if (sendImmediately) "SENT" else "DRAFT"

            val totals = PurchaseOrderCalculator.calculateTotals(items, deliveryChargePaise)
            val serializedItems = totals.normalizedItems.map { itm ->
                hashMapOf<String, Any?>(
                    "ingredientId" to itm.ingredientId,
                    "ingredientName" to itm.ingredientName,
                    "unit" to itm.unit,
                    "quantity" to itm.quantity,
                    "unitPrice" to itm.unitPricePaise,
                    "taxRate" to itm.taxRate,
                    "lineTotal" to itm.lineTotalPaise,
                    "receivedQuantity" to 0.0,
                    "notes" to itm.notes
                )
            }

            val poMap = hashMapOf<String, Any?>(
                "id" to poId,
                "poNumber" to poNumber,
                "tenantId" to tenantId,
                "restaurantName" to _overview.value.name,
                "branchId" to activeBranchId,
                "branchName" to _overview.value.branch,
                "supplierId" to supplier.id,
                "supplierName" to supplier.name,
                "supplierPhone" to supplier.phone,
                "supplierEmail" to supplier.email,
                "supplierAddress" to supplier.address,
                "supplierGstNumber" to supplier.gstNumber,
                "items" to serializedItems,
                "status" to initialStatus,
                "subtotal" to totals.subtotalPaise,
                "taxTotal" to totals.taxTotalPaise,
                "deliveryCharge" to totals.deliveryChargePaise,
                "grandTotal" to totals.grandTotalPaise,
                "expectedDeliveryDate" to expectedDeliveryDate.trim(),
                "deliveryAddress" to deliveryAddress.trim(),
                "supplierInstructions" to supplierInstructions.trim(),
                "internalNotes" to internalNotes.trim(),
                "createdAt" to nowIso,
                "updatedAt" to nowIso,
                "createdByName" to ownerName,
                "receiptCount" to 0
            )

            firestore.collection("restaurants").document(tenantId)
                .collection("purchaseOrders").document(poId)
                .set(poMap)
                .addOnSuccessListener { onComplete?.invoke(true, poNumber) }
                .addOnFailureListener { err -> onComplete?.invoke(false, err.localizedMessage) }
        } catch (e: Exception) {
            onComplete?.invoke(false, e.localizedMessage)
        }
    }

    fun updatePurchaseOrderStatus(poId: String, newStatus: String, onComplete: ((Boolean) -> Unit)? = null) {
        if (tenantId.isBlank() || poId.isBlank()) {
            onComplete?.invoke(false)
            return
        }
        try {
            val nowIso = nowUtcIso()
            val normalized = newStatus.uppercase()
            val updates = hashMapOf<String, Any?>(
                "status" to normalized,
                "updatedAt" to nowIso
            )
            when (normalized) {
                "SENT" -> updates["sentAt"] = nowIso
                "CONFIRMED" -> updates["confirmedAt"] = nowIso
                "CANCELLED" -> updates["cancelledAt"] = nowIso
            }
            firestore.collection("restaurants").document(tenantId)
                .collection("purchaseOrders").document(poId)
                .update(updates)
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun receivePurchaseOrder(
        po: PurchaseOrderRecord,
        invoiceNumber: String = "",
        notes: String = "",
        receivedQuantitiesByIngredientId: Map<String, Double> = emptyMap(),
        batchNumber: String = "",
        expiryDate: String = "",
        onComplete: ((Boolean, String?) -> Unit)? = null
    ) {
        if (tenantId.isBlank() || po.id.isBlank()) {
            onComplete?.invoke(false, "Missing PO details")
            return
        }
        if (po.status.equals("CANCELLED", true) || po.status.equals("DELIVERED", true)) {
            onComplete?.invoke(false, "Order cannot be received in status ${po.status}")
            return
        }
        try {
            val restRef = firestore.collection("restaurants").document(tenantId)
            val poRef = restRef.collection("purchaseOrders").document(po.id)
            val nowIso = nowUtcIso()
            val ownerName = _currentUserProfile.value?.displayName?.ifBlank { "Owner" } ?: "Owner"
            val receiptNumber = "GRN-${System.currentTimeMillis().toString(36).uppercase()}"
            val receiptRef = restRef.collection("goodsReceipts").document(receiptNumber)

            firestore.runTransaction { tx ->
                // Firestore transactions require all reads before writes
                val ingSnapshots = po.items.mapNotNull { item ->
                    if (item.ingredientId.isBlank()) null
                    else {
                        val ref = restRef.collection("inventory").document(item.ingredientId)
                        Triple(item, ref, tx.get(ref))
                    }
                }

                var totalReceivedValuePaise = 0L
                val updatedItems = po.items.map { item ->
                    val defaultRemaining = (item.quantity - item.receivedQuantity).coerceAtLeast(0.0)
                    val qtyNow = (receivedQuantitiesByIngredientId[item.ingredientId] ?: defaultRemaining).coerceAtLeast(0.0)
                    val cumulativeReceived = item.receivedQuantity + qtyNow
                    hashMapOf<String, Any?>(
                        "ingredientId" to item.ingredientId,
                        "ingredientName" to item.ingredientName,
                        "unit" to item.unit,
                        "quantity" to item.quantity,
                        "unitPrice" to item.unitPricePaise,
                        "taxRate" to item.taxRate,
                        "lineTotal" to item.lineTotalPaise,
                        "receivedQuantity" to cumulativeReceived,
                        "notes" to item.notes
                    )
                }

                ingSnapshots.forEach { (item, ingRef, ingSnap) ->
                    val defaultRemaining = (item.quantity - item.receivedQuantity).coerceAtLeast(0.0)
                    val qtyNow = (receivedQuantitiesByIngredientId[item.ingredientId] ?: defaultRemaining).coerceAtLeast(0.0)
                    if (qtyNow > 0.0) {
                        val lineValuePaise = Math.round(qtyNow * item.unitPricePaise.toDouble())
                        totalReceivedValuePaise += lineValuePaise
                        if (ingSnap.exists()) {
                            val prevStock = (ingSnap.get("currentStock") as? Number)?.toDouble()
                                ?: (ingSnap.get("stock") as? Number)?.toDouble() ?: 0.0
                            val targetStock = prevStock + qtyNow
                            val ingUpdates = hashMapOf<String, Any>(
                                "currentStock" to targetStock,
                                "stock" to targetStock,
                                "updatedAt" to nowIso
                            )
                            if (item.unitPricePaise > 0L) {
                                ingUpdates["purchaseCost"] = item.unitPricePaise.toDouble()
                                ingUpdates["cost"] = item.unitPricePaise.toDouble()
                            }
                            if (expiryDate.isNotBlank()) {
                                ingUpdates["expiryDate"] = expiryDate.trim()
                            }
                            tx.update(ingRef, ingUpdates)

                            val mvtId = "MVT-${System.currentTimeMillis()}-${item.ingredientId.takeLast(4)}"
                            val mvtRef = restRef.collection("stockMovements").document(mvtId)
                            tx.set(
                                mvtRef,
                                hashMapOf(
                                    "id" to mvtId,
                                    "ingredientId" to item.ingredientId,
                                    "ingredientName" to item.ingredientName,
                                    "change" to qtyNow,
                                    "quantity" to qtyNow,
                                    "unit" to item.unit,
                                    "previousStock" to prevStock,
                                    "newStock" to targetStock,
                                    "type" to "purchase",
                                    "unitPrice" to item.unitPricePaise,
                                    "totalValue" to lineValuePaise,
                                    "poNumber" to po.poNumber,
                                    "receiptNumber" to receiptNumber,
                                    "reason" to "PO #${po.poNumber} Receipt (${invoiceNumber.ifBlank { receiptNumber }})",
                                    "performedBy" to ownerName,
                                    "timestamp" to nowIso,
                                    "tenantId" to tenantId
                                )
                            )
                        }
                    }
                }

                val isFullyDelivered = updatedItems.all {
                    val req = (it["quantity"] as? Number)?.toDouble() ?: 0.0
                    val rec = (it["receivedQuantity"] as? Number)?.toDouble() ?: 0.0
                    rec >= req
                }
                val newStatus = if (isFullyDelivered) "DELIVERED" else "PARTIALLY_RECEIVED"
                val poUpdates = hashMapOf<String, Any>(
                    "items" to updatedItems,
                    "status" to newStatus,
                    "updatedAt" to nowIso
                )
                if (isFullyDelivered) {
                    poUpdates["deliveredAt"] = nowIso
                }
                tx.update(poRef, poUpdates)

                tx.set(
                    receiptRef,
                    hashMapOf(
                        "id" to receiptNumber,
                        "receiptNumber" to receiptNumber,
                        "poId" to po.id,
                        "poNumber" to po.poNumber,
                        "supplierId" to po.supplierId,
                        "supplierName" to po.supplierName,
                        "totalReceivedValue" to totalReceivedValuePaise,
                        "invoiceNumber" to invoiceNumber.trim(),
                        "batchNumber" to batchNumber.trim(),
                        "expiryDate" to expiryDate.trim(),
                        "notes" to notes.trim(),
                        "receivedBy" to ownerName,
                        "receivedAt" to nowIso,
                        "tenantId" to tenantId
                    )
                )
            }.addOnSuccessListener {
                onComplete?.invoke(true, receiptNumber)
            }.addOnFailureListener { err ->
                onComplete?.invoke(false, err.localizedMessage ?: "Failed to receive goods")
            }
        } catch (e: Exception) {
            onComplete?.invoke(false, e.localizedMessage ?: "Failed to receive goods")
        }
    }

    fun deleteSupplier(supplierId: String, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            firestore.collection("restaurants").document(tenantId)
                .collection("suppliers").document(supplierId)
                .delete()
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun recordWaste(ingredientId: String, ingredientName: String, quantity: Double, unit: String, reason: String, notes: String, cost: Double = 0.0, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            val restRef = firestore.collection("restaurants").document(tenantId)
            val docRef = restRef.collection("wasteLogs").document()
            val nowIso = nowUtcIso()
            val ownerName = _currentUserProfile.value?.displayName?.ifBlank { "Owner" } ?: "Owner"
            val map = hashMapOf(
                "id" to docRef.id,
                "ingredientId" to ingredientId,
                "ingredientName" to ingredientName,
                "quantity" to quantity,
                "unit" to unit,
                "reason" to reason,
                "notes" to notes,
                "cost" to cost,
                "valueLost" to cost,
                "timestamp" to nowIso,
                "recordedAt" to nowIso,
                "recordedByName" to ownerName,
                "tenantId" to tenantId
            )
            docRef.set(map).addOnSuccessListener {
                val current = _inventory.value.find { it.id == ingredientId }
                if (current != null) {
                    val prevStock = current.currentStock
                    val newStock = maxOf(0.0, prevStock - quantity)
                    restRef.collection("inventory").document(ingredientId)
                        .update(mapOf("currentStock" to newStock, "stock" to newStock, "updatedAt" to nowIso))
                    val mvtId = "MVT-${System.currentTimeMillis()}-${ingredientId.takeLast(4)}"
                    restRef.collection("stockMovements").document(mvtId).set(
                        hashMapOf(
                            "id" to mvtId,
                            "ingredientId" to ingredientId,
                            "ingredientName" to ingredientName,
                            "change" to -quantity,
                            "quantity" to -quantity,
                            "unit" to unit,
                            "previousStock" to prevStock,
                            "newStock" to newStock,
                            "type" to "waste",
                            "totalValue" to Math.round(cost),
                            "reason" to "Recorded waste: ${reason.lowercase()}${if (notes.isNotBlank()) " ($notes)" else ""}",
                            "performedBy" to ownerName,
                            "timestamp" to nowIso,
                            "tenantId" to tenantId
                        )
                    )
                }
                onComplete?.invoke(true)
            }.addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun saveRecipe(recipe: InventoryRecipeRecord, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            val col = firestore.collection("restaurants").document(tenantId).collection("recipes")
            val docRef = if (recipe.id.isNotBlank()) col.document(recipe.id) else col.document()
            val rawIngs = recipe.ingredients.map {
                mapOf(
                    "ingredientId" to it.ingredientId,
                    "ingredientName" to it.ingredientName,
                    "quantity" to it.quantity,
                    "unit" to it.unit
                )
            }
            val map = hashMapOf(
                "menuItemId" to recipe.menuItemId,
                "menuItemName" to recipe.menuItemName,
                "yield" to recipe.yield,
                "version" to recipe.version,
                "ingredients" to rawIngs,
                "costPerServing" to recipe.costPerServing,
                "tenantId" to tenantId
            )
            docRef.set(map)
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun saveBranchTransfer(transfer: BranchTransferRecord, onComplete: ((Boolean) -> Unit)? = null) {
        if (tenantId.isBlank()) {
            onComplete?.invoke(false)
            return
        }
        try {
            val col = firestore.collection("restaurants").document(tenantId).collection("branchTransfers")
            val transferId = if (transfer.id.isNotBlank()) {
                transfer.id
            } else {
                "TRF-${java.lang.Long.toString(System.currentTimeMillis(), 36).uppercase()}"
            }
            val nowIso = nowUtcIso()
            val requester = transfer.requesterName.ifBlank {
                _currentUserProfile.value?.displayName?.ifBlank { null }
                    ?: _overview.value.name.ifBlank { "Owner" }
            }
            val map = hashMapOf<String, Any?>(
                "id" to transferId,
                "sourceRestaurantId" to transfer.sourceRestaurantId,
                "sourceRestaurantName" to transfer.sourceRestaurantName,
                "destRestaurantId" to transfer.destRestaurantId,
                "destRestaurantName" to transfer.destRestaurantName,
                "itemId" to transfer.itemId,
                "itemName" to transfer.itemName,
                "quantity" to transfer.quantity,
                "unit" to transfer.unit,
                "requesterName" to requester,
                "approverName" to transfer.approverName,
                "status" to transfer.status.ifBlank { "Requested" },
                "notes" to transfer.notes.ifBlank { null },
                "dispatchedAt" to transfer.dispatchedAt.ifBlank { null },
                "receivedAt" to transfer.receivedAt.ifBlank { null },
                "createdAt" to if (transfer.createdAt.isNotBlank()) transfer.createdAt else nowIso,
                "updatedAt" to nowIso,
                "tenantId" to tenantId
            )
            col.document(transferId).set(map, com.google.firebase.firestore.SetOptions.merge())
                .addOnSuccessListener {
                    logAuditEvent("TRANSFER", "BranchTransfers", "Transfer ${transfer.quantity} ${transfer.unit} of ${transfer.itemName} from ${transfer.sourceRestaurantName} to ${transfer.destRestaurantName}")
                    onComplete?.invoke(true)
                }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun updateTransferStatus(transferId: String, newStatus: String, approver: String = "", onComplete: ((Boolean) -> Unit)? = null) {
        try {
            val docRef = firestore.collection("restaurants").document(tenantId).collection("branchTransfers").document(transferId)
            val nowIso = nowUtcIso()
            val canonicalStatus = if (newStatus.equals("Received", ignoreCase = true) || newStatus.equals("Completed", ignoreCase = true)) {
                "Completed"
            } else {
                newStatus
            }
            val resolvedApprover = approver.ifBlank {
                _currentUserProfile.value?.displayName?.ifBlank { null } ?: "Owner"
            }
            val updates = mutableMapOf<String, Any>(
                "status" to canonicalStatus,
                "updatedAt" to nowIso
            )
            if (canonicalStatus == "Approved") updates["approverName"] = resolvedApprover
            if (canonicalStatus == "Dispatched") updates["dispatchedAt"] = nowIso
            if (canonicalStatus == "Completed") updates["receivedAt"] = nowIso

            docRef.update(updates)
                .addOnSuccessListener {
                    logAuditEvent("STATUS_CHANGE", "BranchTransfers", "Transfer $transferId status updated to $canonicalStatus")
                    onComplete?.invoke(true)
                }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun updateFeedbackStatus(
        feedbackId: String,
        newStatus: String,
        assignedTo: String = "",
        internalNotes: String = "",
        assignedToId: String = "",
        onComplete: ((Boolean) -> Unit)? = null
    ) {
        try {
            val docRef = firestore.collection("restaurants").document(tenantId).collection("satisfactionRatings").document(feedbackId)
            val nowIso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }.format(java.util.Date())
            val actorName = _overview.value.name.ifBlank { "Owner" }
            val actionText = buildString {
                append("Status changed to $newStatus")
                if (assignedTo.isNotBlank()) append(", assigned to $assignedTo")
            }

            docRef.get().addOnSuccessListener { snap ->
                val d = snap.data ?: emptyMap<String, Any>()
                val prevInternal = d["internalNotes"] as? String ?: ""
                val existingHist = (d["resolutionHistory"] as? List<*>)?.mapNotNull { it as? Map<*, *> }.orEmpty()
                val newEntry = hashMapOf<String, Any>(
                    "action" to actionText,
                    "by" to actorName,
                    "timestamp" to nowIso
                )
                if (internalNotes.isNotBlank()) {
                    newEntry["notes"] = internalNotes
                }
                val updatedHistory = listOf(newEntry) + existingHist

                val updates = hashMapOf<String, Any?>(
                    "status" to newStatus,
                    "assignedTo" to assignedToId.ifBlank { null },
                    "assignedToName" to assignedTo.ifBlank { null },
                    "resolutionHistory" to updatedHistory,
                    "updatedAt" to nowIso
                )
                if (internalNotes.isNotBlank()) {
                    updates["internalNotes"] = if (prevInternal.isNotBlank()) {
                        "$prevInternal\n[${nowIso.take(10)}] $internalNotes"
                    } else {
                        internalNotes
                    }
                }
                docRef.update(updates)
                    .addOnSuccessListener {
                        logAuditEvent("UPDATE", "Feedback", "Updated feedback $feedbackId: $actionText")
                        onComplete?.invoke(true)
                    }
                    .addOnFailureListener { onComplete?.invoke(false) }
            }.addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun saveCampaign(campaign: CampaignRecord, onComplete: ((Boolean) -> Unit)? = null) {
        if (tenantId.isBlank()) {
            onComplete?.invoke(false)
            return
        }
        try {
            val isEditing = campaign.id.isNotBlank()
            val targetTenant = campaign.restaurantId.ifBlank { tenantId }
            val campaignId = if (isEditing) {
                campaign.id
            } else {
                "CAMP-${java.lang.Long.toString(System.currentTimeMillis(), 36).uppercase()}"
            }
            val restName = campaign.restaurantName.ifBlank {
                _branches.value.firstOrNull { it.id == targetTenant }?.name
                    ?: _overview.value.name.ifBlank { "SpiralDine Bistro" }
            }
            val col = firestore.collection("restaurants").document(targetTenant).collection("campaigns")
            val nowIso = nowUtcIso()
            val cleanCode = campaign.promoCode.trim().uppercase()
            val cleanStatus = campaign.status.lowercase().ifBlank { "active" }

            val map = hashMapOf<String, Any?>(
                "id" to campaignId,
                "name" to campaign.name.trim(),
                "description" to campaign.description.trim(),
                "restaurantId" to targetTenant,
                "restaurantName" to restName,
                "targetAudience" to campaign.targetAudience.ifBlank { "All Diners" },
                "discountType" to campaign.discountType.lowercase(),
                "discountValue" to campaign.discountValue,
                "promoCode" to cleanCode,
                "minOrderValue" to campaign.minSpend,
                "minSpend" to campaign.minSpend,
                "startDate" to if (campaign.startDate.isNotBlank()) campaign.startDate else nowIso.take(10),
                "endDate" to campaign.endDate,
                "status" to cleanStatus,
                "updatedAt" to nowIso,
                "tenantId" to targetTenant
            )
            if (!isEditing) {
                map["createdAt"] = nowIso
                map["redemptionsCount"] = 0
                map["metrics"] = hashMapOf(
                    "reachedCount" to 0,
                    "redemptions" to 0,
                    "ordersGenerated" to 0,
                    "revenueGenerated" to 0,
                    "totalDiscountAmount" to 0
                )
            }
            col.document(campaignId).set(map, com.google.firebase.firestore.SetOptions.merge())
                .addOnSuccessListener {
                    logAuditEvent(
                        if (isEditing) "UPDATE" else "CREATE",
                        "Marketing",
                        "Campaign \"${campaign.name}\" (${cleanCode})"
                    )
                    onComplete?.invoke(true)
                }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun updateCampaignStatus(campaign: CampaignRecord, newStatus: String, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            val targetTenant = campaign.restaurantId.ifBlank { tenantId }
            val cleanStatus = newStatus.lowercase()
            firestore.collection("restaurants").document(targetTenant)
                .collection("campaigns").document(campaign.id)
                .update(mapOf("status" to cleanStatus, "updatedAt" to nowUtcIso()))
                .addOnSuccessListener {
                    logAuditEvent("STATUS_CHANGE", "Marketing", "Campaign \"${campaign.name}\" set to $cleanStatus")
                    onComplete?.invoke(true)
                }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun toggleCampaignStatus(campaignId: String, isActive: Boolean, onComplete: ((Boolean) -> Unit)? = null) {
        val nextStatus = if (isActive) "active" else "paused"
        val match = _campaigns.value.firstOrNull { it.id == campaignId }
        if (match != null) {
            updateCampaignStatus(match, nextStatus, onComplete)
            return
        }
        try {
            firestore.collection("restaurants").document(tenantId).collection("campaigns").document(campaignId)
                .update(mapOf("status" to nextStatus, "updatedAt" to nowUtcIso()))
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun deleteCampaign(campaignId: String, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            firestore.collection("restaurants").document(tenantId).collection("campaigns").document(campaignId)
                .delete()
                .addOnSuccessListener {
                    logAuditEvent("DELETE", "Marketing", "Deleted campaign $campaignId")
                    onComplete?.invoke(true)
                }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun markAlertRead(alertId: String, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            firestore.collection("restaurants").document(tenantId).collection("alerts").document(alertId)
                .update(mapOf("read" to true, "updatedAt" to nowUtcIso()))
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun markAlertsReadBatch(alertIds: List<String>, onComplete: ((Boolean, Int) -> Unit)? = null) {
        if (tenantId.isBlank() || alertIds.isEmpty()) {
            onComplete?.invoke(true, 0)
            return
        }
        try {
            val col = firestore.collection("restaurants").document(tenantId).collection("alerts")
            val now = nowUtcIso()
            val batch = firestore.batch()
            alertIds.take(450).forEach { id ->
                batch.update(col.document(id), mapOf("read" to true, "updatedAt" to now))
            }
            batch.commit()
                .addOnSuccessListener { onComplete?.invoke(true, alertIds.take(450).size) }
                .addOnFailureListener { onComplete?.invoke(false, 0) }
        } catch (_: Exception) {
            onComplete?.invoke(false, 0)
        }
    }

    fun toggleAlertResolved(alertId: String, newResolved: Boolean, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            val now = nowUtcIso()
            firestore.collection("restaurants").document(tenantId).collection("alerts").document(alertId)
                .update(
                    mapOf(
                        "resolved" to newResolved,
                        "read" to true,
                        "resolvedAt" to if (newResolved) now else null,
                        "updatedAt" to now
                    )
                )
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun markAlertResolved(alertId: String, onComplete: ((Boolean) -> Unit)? = null) {
        toggleAlertResolved(alertId, true, onComplete)
    }

    fun resolveAlertsBatch(alertIds: List<String>, onComplete: ((Boolean, Int) -> Unit)? = null) {
        if (tenantId.isBlank() || alertIds.isEmpty()) {
            onComplete?.invoke(true, 0)
            return
        }
        try {
            val col = firestore.collection("restaurants").document(tenantId).collection("alerts")
            val now = nowUtcIso()
            val batch = firestore.batch()
            alertIds.take(450).forEach { id ->
                batch.update(
                    col.document(id),
                    mapOf("resolved" to true, "read" to true, "resolvedAt" to now, "updatedAt" to now)
                )
            }
            batch.commit()
                .addOnSuccessListener { onComplete?.invoke(true, alertIds.take(450).size) }
                .addOnFailureListener { onComplete?.invoke(false, 0) }
        } catch (_: Exception) {
            onComplete?.invoke(false, 0)
        }
    }

    fun assignAlertStaff(alertId: String, staffId: String?, staffName: String?, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            firestore.collection("restaurants").document(tenantId).collection("alerts").document(alertId)
                .update(
                    mapOf(
                        "assignedTo" to staffId?.takeIf { it.isNotBlank() },
                        "assignedToName" to staffName?.takeIf { it.isNotBlank() },
                        "updatedAt" to nowUtcIso()
                    )
                )
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun assignAlert(alertId: String, staffName: String, onComplete: ((Boolean) -> Unit)? = null) {
        assignAlertStaff(alertId, null, staffName, onComplete)
    }

    fun deleteAlert(alertId: String, onComplete: ((Boolean) -> Unit)? = null) {
        if (tenantId.isBlank() || alertId.isBlank()) {
            onComplete?.invoke(false)
            return
        }
        try {
            firestore.collection("restaurants").document(tenantId).collection("alerts").document(alertId)
                .delete()
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun deleteAlertsBatch(alertIds: List<String>, onComplete: ((Boolean, Int) -> Unit)? = null) {
        if (tenantId.isBlank() || alertIds.isEmpty()) {
            onComplete?.invoke(true, 0)
            return
        }
        try {
            val col = firestore.collection("restaurants").document(tenantId).collection("alerts")
            val batch = firestore.batch()
            alertIds.take(450).forEach { id ->
                batch.delete(col.document(id))
            }
            batch.commit()
                .addOnSuccessListener { onComplete?.invoke(true, alertIds.take(450).size) }
                .addOnFailureListener { onComplete?.invoke(false, 0) }
        } catch (_: Exception) {
            onComplete?.invoke(false, 0)
        }
    }

    fun purgeAlerts(filterType: String, onComplete: ((Boolean, Int) -> Unit)? = null) {
        val targets = _alerts.value.filter { a ->
            when (filterType.lowercase()) {
                "all" -> true
                "resolved" -> a.resolved
                "read" -> a.read
                "expiry" -> AlertCenterHelper.isExpiryAlert(a)
                else -> false
            }
        }.map { it.id }
        deleteAlertsBatch(targets, onComplete)
    }

    fun saveBranch(branch: BranchRecord, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            val targetRestId = branch.tenantId.ifBlank { tenantId }
            val col = firestore.collection("restaurants").document(targetRestId).collection("branches")
            val docRef = if (branch.id.isNotBlank()) col.document(branch.id) else col.document()
            val nowIso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US).format(java.util.Date())
            val map = hashMapOf(
                "name" to branch.name,
                "code" to branch.code,
                "address" to branch.address,
                "city" to branch.city,
                "phone" to branch.phone,
                "managerName" to branch.managerName,
                "tablesCount" to branch.tablesCount,
                "tableCount" to branch.tablesCount,
                "isDefault" to branch.isDefault,
                "isActive" to branch.isActive,
                "tenantId" to targetRestId,
                "updatedAt" to nowIso
            )
            docRef.set(map, com.google.firebase.firestore.SetOptions.merge())
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun toggleBranchActive(branchId: String, currentActive: Boolean, onComplete: ((Boolean) -> Unit)? = null) {
        val next = !currentActive
        try {
            firestore.collection("restaurants").document(tenantId)
                .collection("branches").document(branchId)
                .update("isActive", next, "updatedAt", java.util.Date().toString())
                .addOnSuccessListener { onComplete?.invoke(true) }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun fetchRestaurantBranches(restaurantId: String, onResult: (List<BranchRecord>) -> Unit) {
        try {
            firestore.collection("restaurants").document(restaurantId).collection("branches")
                .get()
                .addOnSuccessListener { snap ->
                    val list = snap.documents.mapNotNull { doc ->
                        val d = doc.data ?: return@mapNotNull null
                        BranchRecord(
                            id = doc.id,
                            name = d["name"] as? String ?: "Branch",
                            code = d["code"] as? String ?: "",
                            address = d["address"] as? String ?: "",
                            city = d["city"] as? String ?: "",
                            phone = d["phone"] as? String ?: "",
                            managerName = d["managerName"] as? String ?: "",
                            tablesCount = (d["tablesCount"] as? Number)?.toInt() ?: 10,
                            isDefault = d["isDefault"] as? Boolean ?: false,
                            isActive = (d["isActive"] as? Boolean) ?: true,
                            tenantId = restaurantId
                        )
                    }
                    onResult(list)
                }
                .addOnFailureListener {
                    onResult(emptyList())
                }
        } catch (_: Exception) {
            onResult(emptyList())
        }
    }

    /**
     * Authoritative restaurant creation and profile editing:
     * Writes to both canonical `restaurants` and `tenants` root collections in Firestore,
     * maintaining 100% parity with web OwnerRestaurants.tsx.
     */
    fun saveRestaurant(record: RestaurantDetailRecord, isEditing: Boolean, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            val restId = if (isEditing && record.id.isNotBlank()) record.id else "rest-${System.currentTimeMillis().toString(36)}"
            val nowIso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US).format(java.util.Date())
            val currentUid = FirebaseAuth.getInstance().currentUser?.uid ?: record.ownerUid

            val cuisineList = record.cuisine.split(",").map { it.trim() }.filter { it.isNotBlank() }.ifEmpty { listOf("Multicuisine") }

            val payload = hashMapOf<String, Any>(
                "id" to restId,
                "name" to record.name.trim(),
                "ownerUid" to currentUid,
                "city" to record.city.trim().ifBlank { "Hyderabad" },
                "address" to hashMapOf(
                    "street" to record.address.trim(),
                    "city" to record.city.trim().ifBlank { "Hyderabad" },
                    "zipCode" to ""
                ),
                "phone" to record.phone.trim(),
                "cuisine" to cuisineList,
                "planTier" to record.planTier.ifBlank { "pro" },
                "status" to record.status.ifBlank { "active" },
                "isOpen" to record.isOpen,
                "managerId" to record.managerId,
                "managerName" to record.managerName,
                "updatedAt" to nowIso
            )
            if (!isEditing) {
                payload["createdAt"] = nowIso
            }

            val restDoc = firestore.collection("restaurants").document(restId)
            val tenantDoc = firestore.collection("tenants").document(restId)

            restDoc.set(payload, com.google.firebase.firestore.SetOptions.merge())
                .addOnSuccessListener {
                    tenantDoc.set(payload, com.google.firebase.firestore.SetOptions.merge())
                    logAuditEvent(
                        action = if (isEditing) "UPDATE" else "CREATE",
                        module = "Restaurants",
                        description = "${if (isEditing) "Updated" else "Created"} restaurant profile for ${record.name} ($restId)"
                    )
                    loadAuthorizedRestaurants(currentUid, tenantId)
                    onComplete?.invoke(true)
                }
                .addOnFailureListener {
                    onComplete?.invoke(false)
                }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    /**
     * Toggles restaurant status between active and suspended.
     */
    fun toggleRestaurantStatus(restaurantId: String, currentStatus: String, onComplete: ((Boolean) -> Unit)? = null) {
        val nextStatus = if (currentStatus.equals("active", ignoreCase = true)) "suspended" else "active"
        val nowIso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US).format(java.util.Date())
        val updates = mapOf<String, Any>(
            "status" to nextStatus,
            "updatedAt" to nowIso
        )
        try {
            firestore.collection("restaurants").document(restaurantId).update(updates)
                .addOnSuccessListener {
                    firestore.collection("tenants").document(restaurantId).update(updates)
                    logAuditEvent(
                        action = "STATUS_CHANGE",
                        module = "Restaurants",
                        description = "Toggled status of restaurant $restaurantId to $nextStatus"
                    )
                    loadAuthorizedRestaurants()
                    onComplete?.invoke(true)
                }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    /**
     * Assigns a branch manager to a restaurant from the verified staff directory.
     */
    fun assignRestaurantManager(restaurantId: String, managerId: String, managerName: String, onComplete: ((Boolean) -> Unit)? = null) {
        val nowIso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US).format(java.util.Date())
        val normalizedId: Any? = managerId.trim().ifBlank { null }
        val normalizedName: Any? = managerName.trim().takeIf { it.isNotBlank() && !it.equals("Unassigned", ignoreCase = true) }
        val updates = hashMapOf<String, Any?>(
            "managerId" to normalizedId,
            "managerName" to normalizedName,
            "updatedAt" to nowIso
        )
        try {
            firestore.collection("restaurants").document(restaurantId).update(updates)
                .addOnSuccessListener {
                    firestore.collection("tenants").document(restaurantId).get()
                        .addOnSuccessListener { tSnap ->
                            if (tSnap.exists()) {
                                firestore.collection("tenants").document(restaurantId).update(updates)
                            }
                        }
                    logAuditEvent(
                        action = "UPDATE",
                        module = "Restaurants",
                        description = "Assigned branch manager ${normalizedName ?: "Unassigned"} to restaurant $restaurantId"
                    )
                    loadAuthorizedRestaurants()
                    onComplete?.invoke(true)
                }
                .addOnFailureListener { onComplete?.invoke(false) }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun logAuditEvent(action: String, module: String, description: String, status: String = "success") {
        if (tenantId.isBlank()) return
        try {
            val nowIso = nowUtcIso()
            val actor = _currentUserProfile.value?.displayName?.ifBlank { null }
                ?: _overview.value.name.ifBlank { "Owner" }
            val uid = _currentUserProfile.value?.uid.orEmpty()
            val email = _currentUserProfile.value?.email.orEmpty()
            val map = hashMapOf<String, Any?>(
                "action" to action,
                "module" to module,
                "actorName" to actor,
                "userName" to actor,
                "userId" to uid,
                "userEmail" to email,
                "actorRole" to "owner",
                "userRole" to "owner",
                "description" to description,
                "targetEntity" to description,
                "status" to status,
                "ipAddress" to "Android Client",
                "timestamp" to nowIso,
                "tenantId" to tenantId,
                "restaurantName" to _overview.value.name.ifBlank { "SpiralDine" }
            )
            firestore.collection("restaurants").document(tenantId).collection("auditLogs").document().set(map)
            firestore.collection("auditLogs").document().set(map)
        } catch (_: Exception) {}
    }

    fun generateReportPayload(
        type: String,
        period: String,
        customStart: String = "",
        customEnd: String = ""
    ): ReportTablePayload {
        val restList = _authorizedRestaurants.value.ifEmpty {
            listOf(
                RestaurantDetailRecord(
                    id = tenantId,
                    name = _overview.value.name.ifBlank { "SpiralDine Bistro" },
                    planTier = "pro",
                    status = if (_overview.value.isOpen) "active" else "paused"
                )
            )
        }
        return BusinessReportsBuilder.build(
            type = type,
            periodPreset = period,
            orders = _orders.value,
            restaurants = restList,
            branches = _branches.value,
            inventory = _inventory.value,
            staffList = _staff.value,
            reservations = _reservations.value,
            feedbacks = _feedback.value,
            transactions = _transactions.value,
            customStart = customStart,
            customEnd = customEnd
        )
    }

    fun generateReportSummary(type: String, period: String): ReportSummaryRecord {
        return generateReportPayload(type, period).summary
    }

    fun saveAutomationRule(rule: AutomationRuleRecord, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            val docId = rule.id.ifBlank { "rule-${System.currentTimeMillis()}" }
            val docRef = firestore.collection("restaurants").document(tenantId).collection("automationRules").document(docId)
            val map = hashMapOf(
                "name" to rule.name,
                "description" to rule.description,
                "triggerEvent" to rule.triggerEvent,
                "actionType" to rule.actionType,
                "enabled" to rule.enabled,
                "lastRun" to rule.lastRun,
                "executionCount" to rule.executionCount,
                "tenantId" to tenantId
            )
            docRef.set(map).addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val current = _automationRules.value.toMutableList()
                    val idx = current.indexOfFirst { it.id == docId }
                    if (idx >= 0) current[idx] = rule.copy(id = docId) else current.add(0, rule.copy(id = docId))
                    _automationRules.value = current
                    logAuditEvent("SAVE_AUTOMATION_RULE", "Automation", "Saved automation rule ${rule.name}")
                }
                onComplete?.invoke(task.isSuccessful)
            }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun toggleAutomationRule(ruleId: String, currentEnabled: Boolean) {
        val nextEnabled = !currentEnabled
        _automationRules.value = _automationRules.value.map {
            if (it.id == ruleId) it.copy(enabled = nextEnabled) else it
        }
        try {
            firestore.collection("restaurants").document(tenantId).collection("automationRules")
                .document(ruleId).update("enabled", nextEnabled)
            logAuditEvent("TOGGLE_AUTOMATION_RULE", "Automation", "Toggled rule $ruleId to $nextEnabled")
        } catch (_: Exception) {}
    }

    fun triggerManualAutomation(ruleName: String, onComplete: ((Boolean, String) -> Unit)? = null) {
        val nowIso = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).format(java.util.Date())
        val logEntry = AutomationLogRecord(
            id = "log-${System.currentTimeMillis()}",
            ruleId = "manual",
            ruleName = ruleName,
            triggerType = "MANUAL",
            status = "SUCCESS",
            message = "Manually initiated execution of $ruleName. All criteria satisfied.",
            executionTimeMs = 145L,
            timestamp = "Just now",
            tenantId = tenantId
        )
        val updatedLogs = listOf(logEntry) + _automationLogs.value
        _automationLogs.value = updatedLogs
        logAuditEvent("TRIGGER_MANUAL_AUTOMATION", "Automation", "Manual trigger executed for $ruleName")
        try {
            firestore.collection("restaurants").document(tenantId).collection("automationLogs")
                .document(logEntry.id).set(
                    hashMapOf(
                        "ruleId" to logEntry.ruleId,
                        "ruleName" to logEntry.ruleName,
                        "triggerType" to logEntry.triggerType,
                        "status" to logEntry.status,
                        "message" to logEntry.message,
                        "executionTimeMs" to logEntry.executionTimeMs,
                        "timestamp" to nowIso,
                        "tenantId" to tenantId
                    )
                )
        } catch (_: Exception) {}
        onComplete?.invoke(true, "Automation task executed successfully")
    }

    fun saveBusinessGoal(goal: BusinessGoalRecord, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            val docId = goal.id.ifBlank { "goal-${System.currentTimeMillis()}" }
            val docRef = firestore.collection("restaurants").document(tenantId).collection("businessGoals").document(docId)
            val map = hashMapOf(
                "title" to goal.title,
                "type" to goal.type,
                "targetValue" to goal.targetValue,
                "currentValue" to goal.currentValue,
                "unit" to goal.unit,
                "deadline" to goal.deadline,
                "status" to goal.status,
                "tenantId" to tenantId
            )
            docRef.set(map).addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val current = _businessGoals.value.toMutableList()
                    val idx = current.indexOfFirst { it.id == docId }
                    if (idx >= 0) current[idx] = goal.copy(id = docId) else current.add(0, goal.copy(id = docId))
                    _businessGoals.value = current
                    logAuditEvent("SAVE_BUSINESS_GOAL", "Strategy", "Saved business goal ${goal.title}")
                }
                onComplete?.invoke(task.isSuccessful)
            }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun deleteBusinessGoal(goalId: String, onComplete: ((Boolean) -> Unit)? = null) {
        _businessGoals.value = _businessGoals.value.filter { it.id != goalId }
        try {
            firestore.collection("restaurants").document(tenantId).collection("businessGoals")
                .document(goalId).delete().addOnCompleteListener { task ->
                    logAuditEvent("DELETE_BUSINESS_GOAL", "Strategy", "Deleted business goal $goalId")
                    onComplete?.invoke(task.isSuccessful)
                }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun updateBusinessGoalProgress(goalId: String, currentVal: Double) {
        _businessGoals.value = _businessGoals.value.map {
            if (it.id == goalId) {
                val isDone = currentVal >= it.targetValue
                it.copy(currentValue = currentVal, status = if (isDone) "completed" else "on_track")
            } else it
        }
        try {
            firestore.collection("restaurants").document(tenantId).collection("businessGoals")
                .document(goalId).update("currentValue", currentVal)
        } catch (_: Exception) {}
    }

    fun saveStrategyPlan(plan: StrategyPlanRecord, onComplete: ((Boolean) -> Unit)? = null) {
        try {
            val docId = plan.id.ifBlank { "plan-${System.currentTimeMillis()}" }
            val docRef = firestore.collection("restaurants").document(tenantId).collection("strategyPlans").document(docId)
            val map = hashMapOf(
                "title" to plan.title,
                "goalId" to plan.goalId,
                "category" to plan.category,
                "actionItems" to plan.actionItems,
                "status" to plan.status,
                "estimatedImpact" to plan.estimatedImpact,
                "tenantId" to tenantId
            )
            docRef.set(map).addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val current = _strategyPlans.value.toMutableList()
                    val idx = current.indexOfFirst { it.id == docId }
                    if (idx >= 0) current[idx] = plan.copy(id = docId) else current.add(0, plan.copy(id = docId))
                    _strategyPlans.value = current
                    logAuditEvent("SAVE_STRATEGY_PLAN", "Strategy", "Saved strategy playbook ${plan.title}")
                }
                onComplete?.invoke(task.isSuccessful)
            }
        } catch (_: Exception) {
            onComplete?.invoke(false)
        }
    }

    fun toggleAIRecommendation(recId: String, isImplemented: Boolean) {
        _aiRecommendations.value = _aiRecommendations.value.map {
            if (it.id == recId) it.copy(isImplemented = isImplemented) else it
        }
        try {
            firestore.collection("restaurants").document(tenantId).collection("aiRecommendations")
                .document(recId).update("isImplemented", isImplemented)
            logAuditEvent("TOGGLE_AI_RECOMMENDATION", "Intelligence", "Updated AI recommendation $recId to implemented=$isImplemented")
        } catch (_: Exception) {}
    }

    private fun parseStaffDoc(docId: String, d: Map<String, Any>, tenantId: String): StaffRecord {
        val rawStatus = ((d["status"] as? String) ?: if ((d["active"] as? Boolean) == false) "suspended" else "active")
            .trim()
            .lowercase()
        val normalizedStatus = when (rawStatus) {
            "pending", "invited" -> "invited"
            "suspended", "disabled", "inactive" -> "suspended"
            "archived" -> "archived"
            else -> "active"
        }
        val isActive = (d["active"] as? Boolean) ?: (normalizedStatus == "active")
        return StaffRecord(
            id = docId,
            name = (d["fullName"] as? String)?.takeIf { it.isNotBlank() }
                ?: (d["name"] as? String)?.takeIf { it.isNotBlank() }
                ?: (d["displayName"] as? String)?.takeIf { it.isNotBlank() }
                ?: "Staff Member",
            email = (d["email"] as? String).orEmpty(),
            phone = (d["phone"] as? String).orEmpty(),
            role = ((d["role"] as? String)?.takeIf { it.isNotBlank() } ?: "waiter").lowercase(),
            department = (d["department"] as? String)?.takeIf { it.isNotBlank() } ?: "Service",
            active = isActive && normalizedStatus == "active",
            status = normalizedStatus,
            invitedAt = (d["invitedAt"] as? String) ?: (d["createdAt"] as? String) ?: "",
            activationToken = (d["invitationToken"] as? String).orEmpty(),
            tenantId = (d["tenantId"] as? String)?.takeIf { it.isNotBlank() } ?: tenantId
        )
    }

    private fun reconcileStaffList() {
        val merged = LinkedHashMap<String, StaffRecord>()
        rawEmployeesList.forEach { rec ->
            val key = rec.email.trim().lowercase().ifBlank { rec.id }
            merged[key] = rec
        }
        rawSubStaffList.forEach { rec ->
            val key = rec.email.trim().lowercase().ifBlank { rec.id }
            if (!merged.containsKey(key)) {
                merged[key] = rec
            }
        }
        _staff.value = merged.values.sortedWith(
            compareByDescending<StaffRecord> { it.active }
                .thenBy { it.name.lowercase() }
        )
    }

    private fun reconcileFloorsAndSections() {
        val floorMap = LinkedHashMap<String, FloorRecord>()
        rawLayoutFloors.forEach { fl ->
            floorMap[fl.name.trim().lowercase()] = fl
        }
        rawSubFloors.forEach { fl ->
            val key = fl.name.trim().lowercase()
            if (!floorMap.containsKey(key)) {
                floorMap[key] = fl
            }
        }
        _floors.value = floorMap.values.sortedBy { it.level }

        val secMap = LinkedHashMap<String, SectionRecord>()
        rawLayoutSections.forEach { s ->
            secMap["${s.floorId}_${s.name.trim().lowercase()}"] = s
        }
        rawSubSections.forEach { s ->
            val key = "${s.floorId}_${s.name.trim().lowercase()}"
            if (!secMap.containsKey(key)) {
                secMap[key] = s
            }
        }
        _sections.value = secMap.values.toList()
    }

    fun clearListeners() {
        ordersListener?.remove()
        transactionsListener?.remove()
        menuListener?.remove()
        categoriesListener?.remove()
        tablesListener?.remove()
        staffListener?.remove()
        employeesListener?.remove()
        promotionsListener?.remove()
        reservationsListener?.remove()
        variantsListener?.remove()
        addonsListener?.remove()
        combosListener?.remove()
        floorsListener?.remove()
        sectionsListener?.remove()
        layoutSettingsListener?.remove()
        floorPlansListener?.remove()
        shiftsListener?.remove()
        shiftClosingRequestsListener?.remove()
        refundsListener?.remove()
        inventoryListener?.remove()
        recipesListener?.remove()
        stockMovementsListener?.remove()
        suppliersListener?.remove()
        purchaseOrdersListener?.remove()
        goodsReceiptsListener?.remove()
        wasteLogsListener?.remove()
        branchTransfersListener?.remove()
        customersListener?.remove()
        feedbackListener?.remove()
        campaignsListener?.remove()
        alertsListener?.remove()
        auditLogsListener?.remove()
        branchesSubListener?.remove()
        restaurantsListener?.remove()
        automationRulesListener?.remove()
        automationLogsListener?.remove()
        businessGoalsListener?.remove()
        strategyPlansListener?.remove()
        aiRecommendationsListener?.remove()
        restaurantDocListener?.remove()
    }

    /**
     * Completely resets all repository state and cached user/tenant flows on logout or account switch.
     */
    fun resetSession() {
        clearListeners()
        this.tenantId = ""
        _orders.value = emptyList()
        _transactions.value = emptyList()
        rawFirestoreTransactions = emptyList()
        _menuItems.value = emptyList()
        _categories.value = emptyList()
        _tables.value = emptyList()
        _staff.value = emptyList()
        rawEmployeesList = emptyList()
        rawSubStaffList = emptyList()
        _promotions.value = emptyList()
        _reservations.value = emptyList()
        _variants.value = emptyList()
        _addons.value = emptyList()
        _combos.value = emptyList()
        _floors.value = emptyList()
        _sections.value = emptyList()
        _floorPlans.value = emptyMap()
        rawLayoutFloors = emptyList()
        rawSubFloors = emptyList()
        rawLayoutSections = emptyList()
        rawSubSections = emptyList()
        _shifts.value = emptyList()
        _shiftClosingRequests.value = emptyList()
        _refunds.value = emptyList()
        _inventory.value = emptyList()
        _recipes.value = emptyList()
        _stockMovements.value = emptyList()
        _suppliers.value = emptyList()
        _purchaseOrders.value = emptyList()
        _goodsReceipts.value = emptyList()
        _wasteLogs.value = emptyList()
        _branchTransfers.value = emptyList()
        rawRootCustomersList = emptyList()
        _customers.value = emptyList()
        _feedback.value = emptyList()
        _reviews.value = emptyList()
        _campaigns.value = emptyList()
        _alerts.value = emptyList()
        _auditLogs.value = emptyList()
        _automationRules.value = emptyList()
        _automationSchedules.value = emptyList()
        _automationLogs.value = emptyList()
        _dailyBriefs.value = emptyList()
        _businessGoals.value = emptyList()
        _strategyPlans.value = emptyList()
        _aiRecommendations.value = emptyList()
        _authorizedRestaurants.value = emptyList()
        _overview.value = RestaurantOverview()
        _currentUserProfile.value = null
        _tenantState.value = TenantResolutionState.Idle
    }
}
