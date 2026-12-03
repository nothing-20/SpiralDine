package com.spiraldine.owner

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.owner.data.model.TenantResolutionState
import com.spiraldine.owner.data.repository.FirebaseConfig
import com.spiraldine.owner.data.repository.OwnerRepository
import com.spiraldine.owner.theme.*
import com.spiraldine.owner.ui.components.OwnerBottomNavBar
import com.spiraldine.owner.ui.components.OwnerWebNavDrawerContent
import com.spiraldine.owner.ui.navigation.OwnerNavDestination
import com.spiraldine.owner.ui.screens.*
import com.spiraldine.owner.data.util.RevenueCalculator
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val repository by lazy { OwnerRepository() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        try {
            FirebaseConfig.initialize(applicationContext)
        } catch (e: Exception) {
            android.util.Log.e("OwnerMainActivity", "FirebaseConfig initialization warning in onCreate", e)
        }

        setContent {
            SpiralDineOwnerTheme {
                OwnerApp(repository)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        repository.clearListeners()
    }
}

@Composable
fun OwnerApp(repository: OwnerRepository) {
    val orders by repository.orders.collectAsState()
    val menuItems by repository.menuItems.collectAsState()
    val categories by repository.categories.collectAsState()
    val variants by repository.variants.collectAsState()
    val addons by repository.addons.collectAsState()
    val combos by repository.combos.collectAsState()
    val tables by repository.tables.collectAsState()
    val floors by repository.floors.collectAsState()
    val sections by repository.sections.collectAsState()
    val floorPlans by repository.floorPlans.collectAsState()
    val staff by repository.staff.collectAsState()
    val shifts by repository.shifts.collectAsState()
    val shiftClosingRequests by repository.shiftClosingRequests.collectAsState()
    val refunds by repository.refunds.collectAsState()
    val transactions by repository.transactions.collectAsState()
    val inventory by repository.inventory.collectAsState()
    val recipes by repository.recipes.collectAsState()
    val stockMovements by repository.stockMovements.collectAsState()
    val suppliers by repository.suppliers.collectAsState()
    val purchaseOrders by repository.purchaseOrders.collectAsState()
    val goodsReceipts by repository.goodsReceipts.collectAsState()
    val wasteLogs by repository.wasteLogs.collectAsState()
    val promotions by repository.promotions.collectAsState()
    val reservations by repository.reservations.collectAsState()
    val overview by repository.overview.collectAsState()
    val tenantState by repository.tenantState.collectAsState()
    val branches by repository.branches.collectAsState()
    val branchTransfers by repository.branchTransfers.collectAsState()
    val customers by repository.customers.collectAsState()
    val feedback by repository.feedback.collectAsState()
    val reviews by repository.reviews.collectAsState()
    val campaigns by repository.campaigns.collectAsState()
    val alerts by repository.alerts.collectAsState()
    val auditLogs by repository.auditLogs.collectAsState()
    val authorizedRestaurants by repository.authorizedRestaurants.collectAsState()
    val automationRules by repository.automationRules.collectAsState()
    val automationSchedules by repository.automationSchedules.collectAsState()
    val automationLogs by repository.automationLogs.collectAsState()
    val dailyBriefs by repository.dailyBriefs.collectAsState()
    val businessGoals by repository.businessGoals.collectAsState()
    val strategyPlans by repository.strategyPlans.collectAsState()
    val aiRecommendations by repository.aiRecommendations.collectAsState()
    val currentUserProfile by repository.currentUserProfile.collectAsState()

    var currentUser by remember { mutableStateOf(FirebaseConfig.auth.currentUser) }
    DisposableEffect(Unit) {
        val auth = FirebaseConfig.auth
        val listener = com.google.firebase.auth.FirebaseAuth.AuthStateListener { fAuth ->
            currentUser = fAuth.currentUser
        }
        auth.addAuthStateListener(listener)
        onDispose {
            auth.removeAuthStateListener(listener)
        }
    }
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val todayIso = remember {
        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(java.util.Date())
    }
    val todayBookingsCount = remember(reservations, todayIso) {
        reservations.count {
            !it.id.startsWith("LOCK_") &&
            (it.date == todayIso || (it.date.isBlank() && it.createdAt.startsWith(todayIso))) &&
            it.status != "Cancelled"
        }
    }

    var currentDestination by remember {
        mutableStateOf<OwnerNavDestination>(
            if (currentUser != null) OwnerNavDestination.Home else OwnerNavDestination.Login
        )
    }
    val backStack = remember {
        mutableStateListOf<OwnerNavDestination>(
            if (currentUser != null) OwnerNavDestination.Home else OwnerNavDestination.Login
        )
    }
    var selectedOrderId by remember { mutableStateOf<String?>(null) }
    var selectedMenuItemId by remember { mutableStateOf<String?>(null) }

    // Resolve tenant dynamically on initial launch or auth change
    LaunchedEffect(currentUser?.uid) {
        val user = currentUser
        if (user != null) {
            repository.resolveTenantForUser(user.uid)
        } else {
            repository.resetSession()
            currentDestination = OwnerNavDestination.Login
        }
    }

    val pendingOrdersCount = remember(orders) {
        orders.count { it.status == "PENDING" || it.status == "NEW" }
    }

    fun navigateTo(dest: OwnerNavDestination) {
        if (currentDestination != dest) {
            backStack.add(dest)
            currentDestination = dest
        }
    }

    fun navigateBack() {
        if (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)
            currentDestination = backStack.last()
        } else {
            currentDestination = OwnerNavDestination.Home
        }
    }

    fun selectTab(dest: OwnerNavDestination) {
        backStack.clear()
        backStack.add(dest)
        currentDestination = dest
    }

    fun performLogout() {
        try {
            FirebaseConfig.auth.signOut()
        } catch (_: Exception) {}
        repository.resetSession()
        backStack.clear()
        backStack.add(OwnerNavDestination.Login)
        currentDestination = OwnerNavDestination.Login
    }

    // Android Hardware Back button handling
    val canGoBack = backStack.size > 1 && currentDestination !in listOf(
        OwnerNavDestination.Home,
        OwnerNavDestination.Login
    )
    BackHandler(enabled = canGoBack) {
        navigateBack()
    }

    // Safe Failure State: If authenticated but no restaurant tenant is assigned to this user
    if (currentUser != null && tenantState is TenantResolutionState.NoTenantAssigned) {
        val noTenant = tenantState as TenantResolutionState.NoTenantAssigned
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(BackgroundLight)
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Icon(
                        Icons.Default.Warning,
                        contentDescription = "No Tenant",
                        tint = ErrorRed,
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        "No Restaurant Assigned",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        "Your account (${currentUser?.email ?: noTenant.uid}) is verified, but no active restaurant tenant is mapped to your profile. Please contact your platform administrator.",
                        fontSize = 13.sp,
                        color = TextSecondary,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    Button(
                        onClick = { performLogout() },
                        colors = ButtonDefaults.buttonColors(containerColor = TerracottaOrange),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Log Out")
                    }
                }
            }
        }
        return
    }

    // Loading State
    if (currentUser != null && tenantState is TenantResolutionState.Loading) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(BackgroundLight),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = TerracottaOrange, strokeWidth = 3.dp)
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    "Resolving restaurant workspace...",
                    fontSize = 14.sp,
                    color = TextSecondary,
                    fontWeight = FontWeight.Medium
                )
            }
        }
        return
    }

    val isTopLevelTab = currentDestination in listOf(
        OwnerNavDestination.Home,
        OwnerNavDestination.Menu,
        OwnerNavDestination.Tables,
        OwnerNavDestination.Billing,
        OwnerNavDestination.More
    )
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = currentDestination != OwnerNavDestination.Login,
        drawerContent = {
            if (currentDestination != OwnerNavDestination.Login) {
                OwnerWebNavDrawerContent(
                    currentDestination = currentDestination,
                    restaurantName = overview.name,
                    branchName = overview.branch,
                    isOpen = overview.isOpen,
                    ownerDisplayName = currentUserProfile?.displayName ?: currentUser?.email ?: "Owner",
                    onNavigate = { dest ->
                        coroutineScope.launch { drawerState.close() }
                        if (dest in listOf(
                                OwnerNavDestination.Home,
                                OwnerNavDestination.Menu,
                                OwnerNavDestination.Tables,
                                OwnerNavDestination.Billing,
                                OwnerNavDestination.More
                            )
                        ) {
                            selectTab(dest)
                        } else {
                            navigateTo(dest)
                        }
                    },
                    onSignOut = {
                        coroutineScope.launch { drawerState.close() }
                        performLogout()
                    }
                )
            }
        }
    ) {
        Scaffold(
            bottomBar = {
                if (isTopLevelTab && currentDestination != OwnerNavDestination.Login) {
                    OwnerBottomNavBar(
                        currentDestination = currentDestination,
                        onTabSelected = { tabDest -> selectTab(tabDest) },
                        pendingOrdersCount = pendingOrdersCount
                    )
                }
            },
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when (currentDestination) {
                    OwnerNavDestination.Login -> {
                        OwnerLoginScreen(
                            onLoginSuccess = { uid ->
                                coroutineScope.launch {
                                    repository.resolveTenantForUser(uid)
                                    selectTab(OwnerNavDestination.Home)
                                }
                            }
                        )
                    }

                    OwnerNavDestination.Home -> {
                        OwnerHomeScreen(
                            overview = overview,
                            liveOrders = orders.filter {
                                val st = it.status.uppercase()
                                st == "PENDING" || st == "NEW" || st == "PLACED" || st == "PREPARING"
                            },
                            reservationsCount = todayBookingsCount,
                            reviewsCount = reviews.size,
                            avgRating = if (reviews.isNotEmpty()) reviews.map { it.rating }.average() else 5.0,
                            branches = branches,
                            onOpenDrawer = { coroutineScope.launch { drawerState.open() } },
                            onSelectBranch = { branchId ->
                                repository.switchBranch(branchId)
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar("Switched workspace to $branchId")
                                }
                            },
                            onOrderClick = { orderId ->
                                selectedOrderId = orderId
                                navigateTo(OwnerNavDestination.OrderDetails)
                            },
                            onQuickActionClick = { actionKey ->
                                when (actionKey) {
                                    "orders" -> navigateTo(OwnerNavDestination.Orders)
                                    "add_item" -> {
                                        selectedMenuItemId = null
                                        navigateTo(OwnerNavDestination.AddEditItem)
                                    }
                                    "tables" -> selectTab(OwnerNavDestination.Tables)
                                    "billing" -> selectTab(OwnerNavDestination.Billing)
                                    "inventory" -> navigateTo(OwnerNavDestination.Inventory)
                                    "reviews" -> navigateTo(OwnerNavDestination.Reviews)
                                    "analytics" -> navigateTo(OwnerNavDestination.Analytics)
                                    "annual_revenue" -> navigateTo(OwnerNavDestination.AnnualRevenue)
                                    "staff" -> navigateTo(OwnerNavDestination.Staff)
                                    "reservations" -> navigateTo(OwnerNavDestination.Reservations)
                                    "menu_tools" -> navigateTo(OwnerNavDestination.MenuTools)
                                    else -> navigateTo(OwnerNavDestination.Orders)
                                }
                            },
                            onNotificationsClick = {
                                navigateTo(OwnerNavDestination.Alerts)
                            },
                            onProfileClick = {
                                navigateTo(OwnerNavDestination.Settings)
                            },
                            userProfile = currentUserProfile,
                            shiftClosingRequests = shiftClosingRequests,
                            onApproveShiftClosing = { reqId, notes ->
                                repository.approveShiftClosing(reqId, notes) { ok ->
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar(if (ok) "Shift handover approved" else "Approval failed")
                                    }
                                }
                            },
                            onRejectShiftClosing = { reqId, reason ->
                                repository.rejectShiftClosing(reqId, reason) { ok ->
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar(if (ok) "Revision request sent to staff" else "Unable to send revision")
                                    }
                                }
                            }
                        )
                    }

                OwnerNavDestination.Orders -> {
                    OwnerOrdersScreen(
                        orders = orders,
                        onOrderClick = { orderId ->
                            selectedOrderId = orderId
                            navigateTo(OwnerNavDestination.OrderDetails)
                        },
                        onAdvanceStatus = { orderId, nextStatus ->
                            repository.updateOrderStatus(orderId, nextStatus) { success ->
                                if (success) {
                                    coroutineScope.launch { snackbarHostState.showSnackbar("Order updated to $nextStatus") }
                                }
                            }
                        },
                        tables = tables,
                        menuItems = menuItems,
                        onCreateWalkInOrder = { table, guest, type, itemsWithQty, notes ->
                            repository.createWalkInOrder(table, guest, type, itemsWithQty, notes) { ok, info ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (ok) "Walk-in order #${info?.takeLast(8) ?: ""} sent to kitchen"
                                        else (info ?: "Unable to create order")
                                    )
                                }
                            }
                        }
                    )
                }

                OwnerNavDestination.OrderDetails -> {
                    val currentOrder = orders.find { it.id == selectedOrderId }
                    OwnerOrderDetailsScreen(
                        order = currentOrder,
                        onBack = { navigateBack() },
                        onUpdateStatus = { nextStatus ->
                            selectedOrderId?.let { id ->
                                repository.updateOrderStatus(id, nextStatus) { success ->
                                    if (success) {
                                        coroutineScope.launch { snackbarHostState.showSnackbar("Order updated to $nextStatus") }
                                    }
                                }
                            }
                        }
                    )
                }

                OwnerNavDestination.Menu -> {
                    OwnerMenuScreen(
                        items = menuItems,
                        categories = categories,
                        restaurantName = overview.name,
                        branchName = overview.branch,
                        onAddItemClick = {
                            selectedMenuItemId = null
                            navigateTo(OwnerNavDestination.AddEditItem)
                        },
                        onEditItemClick = { itemId ->
                            selectedMenuItemId = itemId
                            navigateTo(OwnerNavDestination.AddEditItem)
                        },
                        onDuplicateItem = { item ->
                            repository.duplicateMenuItem(item) { success ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(if (success) "Duplicated ${item.name}" else "Item duplicated")
                                }
                            }
                        },
                        onDeleteItem = { itemId ->
                            repository.deleteMenuItem(itemId)
                            coroutineScope.launch { snackbarHostState.showSnackbar("Menu item deleted") }
                        },
                        onCategoriesClick = {
                            navigateTo(OwnerNavDestination.Categories)
                        },
                        onMenuToolsClick = {
                            navigateTo(OwnerNavDestination.MenuTools)
                        },
                        onToggleAvailability = { itemId, currentStatus ->
                            repository.toggleItemAvailability(itemId, currentStatus)
                        },
                        onTogglePublished = { itemId, currentPublished ->
                            repository.toggleItemPublished(itemId, currentPublished)
                        }
                    )
                }

                OwnerNavDestination.MenuTools -> {
                    OwnerMenuToolsScreen(
                        items = menuItems,
                        categories = categories,
                        variants = variants,
                        addons = addons,
                        combos = combos,
                        orders = orders,
                        restaurantName = overview.name,
                        branchName = overview.branch,
                        onBack = { navigateBack() },
                        onSaveCategory = { name, desc, order ->
                            repository.saveCategory(name, order)
                            coroutineScope.launch { snackbarHostState.showSnackbar("Category \"$name\" saved") }
                        },
                        onDeleteCategory = { catId ->
                            repository.deleteCategory(catId)
                            coroutineScope.launch { snackbarHostState.showSnackbar("Category removed") }
                        },
                        onToggleCategoryActive = { catId, currentActive ->
                            repository.toggleCategoryActive(catId, currentActive)
                        },
                        onReorderCategory = { catId, newOrder ->
                            repository.reorderCategory(catId, newOrder)
                        },
                        onSaveVariant = { itemId, itemName, name, price ->
                            repository.saveVariant(
                                com.spiraldine.owner.data.model.MenuVariantRecord(
                                    itemId = itemId,
                                    itemName = itemName,
                                    name = name,
                                    price = price,
                                    isAvailable = true
                                )
                            ) { success ->
                                coroutineScope.launch { snackbarHostState.showSnackbar(if (success) "Portion saved" else "Saved locally") }
                            }
                        },
                        onDeleteVariant = { variantId ->
                            repository.deleteVariant(variantId) {
                                coroutineScope.launch { snackbarHostState.showSnackbar("Portion removed") }
                            }
                        },
                        onToggleVariantAvailability = { variantId, currentAvailable ->
                            repository.toggleVariantAvailability(variantId, currentAvailable)
                        },
                        onSaveAddon = { name, price, isGlobal, applicableItems ->
                            repository.saveAddon(
                                com.spiraldine.owner.data.model.MenuAddonRecord(
                                    name = name,
                                    price = price,
                                    isGlobal = isGlobal,
                                    applicableItems = applicableItems,
                                    isAvailable = true
                                )
                            ) { success ->
                                coroutineScope.launch { snackbarHostState.showSnackbar(if (success) "Add-on saved" else "Saved locally") }
                            }
                        },
                        onDeleteAddon = { addonId ->
                            repository.deleteAddon(addonId) {
                                coroutineScope.launch { snackbarHostState.showSnackbar("Add-on removed") }
                            }
                        },
                        onToggleAddonAvailability = { addonId, currentAvailable ->
                            repository.toggleAddonAvailability(addonId, currentAvailable)
                        },
                        onSaveCombo = { name, desc, price, comboItems ->
                            repository.saveCombo(
                                com.spiraldine.owner.data.model.MenuComboRecord(
                                    name = name,
                                    description = desc,
                                    price = price,
                                    items = comboItems,
                                    isAvailable = true,
                                    isPublished = true
                                )
                            ) { success ->
                                coroutineScope.launch { snackbarHostState.showSnackbar(if (success) "Combo meal saved" else "Saved locally") }
                            }
                        },
                        onDeleteCombo = { comboId ->
                            repository.deleteCombo(comboId) {
                                coroutineScope.launch { snackbarHostState.showSnackbar("Combo removed") }
                            }
                        },
                        onToggleComboAvailability = { comboId, currentAvailable ->
                            repository.toggleComboAvailability(comboId, currentAvailable)
                        },
                        onToggleItemAvailability = { itemId, currentAvailable ->
                            repository.toggleItemAvailability(itemId, currentAvailable)
                        },
                        onUpdateItemPrice = { itemId, newPrice, discPrice ->
                            repository.updateItemPrice(itemId, newPrice, discPrice) { success ->
                                coroutineScope.launch { snackbarHostState.showSnackbar(if (success) "Price updated" else "Price updated locally") }
                            }
                        }
                    )
                }

                OwnerNavDestination.AddEditItem -> {
                    val itemToEdit = menuItems.find { it.id == selectedMenuItemId }
                    OwnerAddEditItemScreen(
                        item = itemToEdit,
                        categories = categories,
                        onBack = { navigateBack() },
                        onSave = { savedItem ->
                            repository.saveMenuItem(savedItem) { success ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(if (success) "Menu item saved" else "Saved locally")
                                }
                            }
                            navigateBack()
                        },
                        onDelete = { itemId ->
                            repository.deleteMenuItem(itemId)
                            coroutineScope.launch { snackbarHostState.showSnackbar("Menu item removed") }
                            navigateBack()
                        }
                    )
                }

                OwnerNavDestination.Categories -> {
                    OwnerCategoriesScreen(
                        categories = categories,
                        onBack = { navigateBack() },
                        onSaveCategory = { cat ->
                            repository.saveCategory(cat) { success ->
                                coroutineScope.launch { snackbarHostState.showSnackbar(if (success) "Category saved" else "Saved locally") }
                            }
                        },
                        onAddCategory = { name, order ->
                            repository.saveCategory(name, order)
                            coroutineScope.launch { snackbarHostState.showSnackbar("Category created") }
                        },
                        onDeleteCategory = { catId ->
                            repository.deleteCategory(catId)
                            coroutineScope.launch { snackbarHostState.showSnackbar("Category removed") }
                        }
                    )
                }

                OwnerNavDestination.Business -> {
                    OwnerBusinessScreen(
                        onNavigateToModule = { moduleId ->
                            when (moduleId) {
                                "intelligence" -> navigateTo(OwnerNavDestination.Intelligence)
                                "automation" -> navigateTo(OwnerNavDestination.Automation)
                                "strategy" -> navigateTo(OwnerNavDestination.Strategy)
                                "analytics" -> navigateTo(OwnerNavDestination.Analytics)
                                "annual_revenue" -> navigateTo(OwnerNavDestination.AnnualRevenue)
                                "tables" -> navigateTo(OwnerNavDestination.Tables)
                                "reservations" -> navigateTo(OwnerNavDestination.Reservations)
                                "staff" -> navigateTo(OwnerNavDestination.Staff)
                                "billing" -> navigateTo(OwnerNavDestination.Billing)
                                "inventory" -> navigateTo(OwnerNavDestination.Inventory)
                                "promotions" -> navigateTo(OwnerNavDestination.Promotions)
                                "settings" -> navigateTo(OwnerNavDestination.Settings)
                                else -> navigateTo(OwnerNavDestination.Analytics)
                            }
                        }
                    )
                }

                OwnerNavDestination.Analytics -> {
                    OwnerAnalyticsScreen(
                        orders = orders,
                        onBack = { navigateBack() }
                    )
                }

                OwnerNavDestination.Tables -> {
                    OwnerTablesScreen(
                        tables = tables,
                        floors = floors,
                        sections = sections,
                        floorPlans = floorPlans,
                        orders = orders,
                        onBack = { navigateBack() },
                        onSaveTable = { table ->
                            repository.saveTableDetails(table) {
                                coroutineScope.launch { snackbarHostState.showSnackbar("Table ${table.tableNumber} saved") }
                            }
                        },
                        onDeleteTable = { tableId ->
                            repository.deleteTable(tableId) {
                                coroutineScope.launch { snackbarHostState.showSnackbar("Table deleted") }
                            }
                        },
                        onToggleStatus = { tableId, currentStatus ->
                            repository.toggleTableStatus(tableId, currentStatus)
                        },
                        onReleaseTable = { tableId, nextStatus ->
                            repository.releaseTable(tableId, nextStatus) { ok ->
                                if (ok) {
                                    coroutineScope.launch { snackbarHostState.showSnackbar("Table marked $nextStatus") }
                                }
                            }
                        },
                        onSettleOrder = { orderId, method ->
                            repository.settleBill(orderId, method) { ok ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(if (ok) "Bill marked paid via $method" else "Unable to settle bill")
                                }
                            }
                        },
                        onUpdatePosition = { tableId, x, y ->
                            repository.updateTablePosition(tableId, x, y)
                        },
                        onSaveFloor = { name, level ->
                            repository.saveFloor(name, level) {
                                coroutineScope.launch { snackbarHostState.showSnackbar("Floor \"$name\" saved") }
                            }
                        },
                        onDeleteFloor = { floorId ->
                            repository.deleteFloor(floorId) {
                                coroutineScope.launch { snackbarHostState.showSnackbar("Floor deleted") }
                            }
                        },
                        onSaveSection = { name, floorId ->
                            repository.saveSection(name, floorId) {
                                coroutineScope.launch { snackbarHostState.showSnackbar("Section \"$name\" saved") }
                            }
                        },
                        onDeleteSection = { sectionId ->
                            repository.deleteSection(sectionId) {
                                coroutineScope.launch { snackbarHostState.showSnackbar("Section deleted") }
                            }
                        }
                    )
                }

                OwnerNavDestination.Reservations -> {
                    OwnerReservationsScreen(
                        reservations = reservations,
                        tables = tables,
                        staffList = staff,
                        onBack = { navigateBack() },
                        onUpdateStatus = { resId, newStatus, tableId ->
                            repository.updateReservationStatus(resId, newStatus, tableId) { success ->
                                if (success) {
                                    coroutineScope.launch { snackbarHostState.showSnackbar("Reservation marked $newStatus") }
                                }
                            }
                        },
                        onAddReservation = { name, phone, date, time, guests, tableNum ->
                            repository.saveReservation(name, phone, date, time, guests, tableNum) { success ->
                                if (success) {
                                    coroutineScope.launch { snackbarHostState.showSnackbar("Reservation confirmed for $name") }
                                }
                            }
                        },
                        onAssignTable = { resId, table ->
                            repository.assignReservationTable(resId, table) { ok ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(if (ok) "Assigned ${table.tableName.ifBlank { "Table ${table.tableNumber}" }}" else "Unable to assign table")
                                }
                            }
                        },
                        onAssignWaiter = { resId, staffMember ->
                            repository.assignReservationWaiter(resId, staffMember) { ok ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(if (ok) "Assigned waiter ${staffMember.name}" else "Unable to assign waiter")
                                }
                            }
                        },
                        onModifyReservation = { resId, date, time, guests, zone, notes ->
                            repository.modifyReservationDetails(resId, date, time, guests, zone, notes) { ok ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(if (ok) "Booking details updated" else "Failed to update booking")
                                }
                            }
                        }
                    )
                }

                OwnerNavDestination.Staff -> {
                    OwnerStaffScreen(
                        staffList = staff,
                        onBack = { navigateBack() },
                        onInviteStaff = { name, email, phone, role, dept ->
                            repository.inviteStaffMember(name, role, email, phone, dept).also { res ->
                                res.onSuccess {
                                    snackbarHostState.showSnackbar("Invitation created for $name!")
                                }
                            }
                        },
                        onRequestActivationLink = { staffMember ->
                            repository.getOrGenerateActivationLink(staffMember)
                        },
                        onUpdateStaff = { id, name, role, dept, phone ->
                            repository.updateStaffMember(id, name, role, dept, phone) {
                                coroutineScope.launch { snackbarHostState.showSnackbar("Staff member updated") }
                            }
                        },
                        onToggleStatus = { staffId, currentActive ->
                            repository.toggleStaffStatus(staffId, currentActive)
                        },
                        onArchiveStaff = { staffId ->
                            repository.archiveStaffMember(staffId) {
                                coroutineScope.launch { snackbarHostState.showSnackbar("Staff member archived") }
                            }
                        },
                        shiftClosingRequests = shiftClosingRequests,
                        onApproveShiftClosing = { reqId, notes ->
                            repository.approveShiftClosing(reqId, notes) { ok ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(if (ok) "Shift handover approved" else "Approval failed")
                                }
                            }
                        },
                        onRejectShiftClosing = { reqId, reason ->
                            repository.rejectShiftClosing(reqId, reason) { ok ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(if (ok) "Revision request sent to staff" else "Unable to send revision")
                                }
                            }
                        }
                    )
                }

                OwnerNavDestination.Billing -> {
                    OwnerBillingScreen(
                        orders = orders,
                        transactions = transactions,
                        shifts = shifts,
                        refunds = refunds,
                        onBack = { navigateBack() },
                        onOpenShift = { cash, notes ->
                            repository.openShift(cash, notes) {
                                coroutineScope.launch { snackbarHostState.showSnackbar("Shift drawer opened with ${RevenueCalculator.formatPaise(cash)}") }
                            }
                        },
                        onCloseShift = { actualCash, notes ->
                            repository.closeShift(actualCash, notes) {
                                coroutineScope.launch { snackbarHostState.showSnackbar("Shift drawer closed and reconciled") }
                            }
                        },
                        onSettleBill = { orderId, method ->
                            repository.settleBill(orderId, method) {
                                coroutineScope.launch { snackbarHostState.showSnackbar("Bill marked paid via $method") }
                            }
                        },
                        onSaveBillSplit = { orderId, splitType, splits, totalCents ->
                            repository.saveBillSplit(orderId, splitType, splits, totalCents) { ok ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (ok) "Updated bill split & cover settlements" else "Unable to sync split right now"
                                    )
                                }
                            }
                        },
                        onProcessRefund = { orderId, amount, reason, type ->
                            repository.processRefund(orderId, amount, reason, type) {
                                coroutineScope.launch { snackbarHostState.showSnackbar("Refund authorized") }
                            }
                        },
                        shiftClosingRequests = shiftClosingRequests,
                        onApproveShiftClosing = { reqId, notes ->
                            repository.approveShiftClosing(reqId, notes) { ok ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(if (ok) "Shift handover approved" else "Approval failed")
                                }
                            }
                        },
                        onRejectShiftClosing = { reqId, reason ->
                            repository.rejectShiftClosing(reqId, reason) { ok ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(if (ok) "Revision request sent to staff" else "Unable to send revision")
                                }
                            }
                        },
                        restaurantOverview = overview,
                        onReprintInvoice = { orderId, currentCount, reason ->
                            repository.reprintInvoice(orderId, currentCount, reason)
                        },
                        onEmailInvoice = { recipientEmail, ord, subStr, taxStr, totStr ->
                            val invNo = ord.invoiceNumber.ifBlank {
                                ord.orderNumber.ifBlank { "INV-${ord.id.takeLast(6).uppercase()}" }
                            }
                            repository.sendInvoiceEmail(
                                recipientEmail = recipientEmail,
                                customerName = ord.customerName,
                                invoiceId = invNo,
                                itemsFormatted = ord.items.map {
                                    Triple(it.name, it.quantity, RevenueCalculator.formatPaise(it.price * it.quantity))
                                },
                                subtotalFormatted = subStr,
                                taxFormatted = taxStr,
                                totalFormatted = totStr,
                                restaurantName = overview.name,
                                orderId = ord.id
                            )
                        }
                    )
                }

                OwnerNavDestination.Inventory -> {
                    OwnerInventoryScreen(
                        ingredients = inventory,
                        recipes = recipes,
                        movements = stockMovements,
                        suppliers = suppliers,
                        wasteLogs = wasteLogs,
                        onBack = { navigateBack() },
                        onSaveIngredient = { item ->
                            repository.saveIngredient(item) {
                                coroutineScope.launch { snackbarHostState.showSnackbar("Ingredient \"${item.name}\" saved") }
                            }
                        },
                        onDeleteIngredient = { id ->
                            repository.deleteIngredient(id) {
                                coroutineScope.launch { snackbarHostState.showSnackbar("Ingredient deleted") }
                            }
                        },
                        onRecordMovement = { id, name, change, type, reason ->
                            repository.recordStockMovement(id, name, change, type, reason) {
                                coroutineScope.launch { snackbarHostState.showSnackbar("Stock movement recorded") }
                            }
                        },
                        onSaveSupplier = { supplier ->
                            repository.saveSupplier(supplier) {
                                coroutineScope.launch { snackbarHostState.showSnackbar("Supplier \"${supplier.name}\" saved") }
                            }
                        },
                        onDeleteSupplier = { id ->
                            repository.deleteSupplier(id) {
                                coroutineScope.launch { snackbarHostState.showSnackbar("Supplier removed") }
                            }
                        },
                        onRecordWaste = { id, name, qty, unit, reason, notes, cost ->
                            repository.recordWaste(id, name, qty, unit, reason, notes, cost) {
                                coroutineScope.launch { snackbarHostState.showSnackbar("Logged $qty $unit waste for $name") }
                            }
                        },
                        onSaveRecipe = { recipe ->
                            repository.saveRecipe(recipe) {
                                coroutineScope.launch { snackbarHostState.showSnackbar("Recipe for ${recipe.menuItemName} saved") }
                            }
                        },
                        purchaseOrders = purchaseOrders,
                        goodsReceipts = goodsReceipts,
                        onOpenBranchTransfers = { navigateTo(OwnerNavDestination.BranchTransfers) },
                        onCreatePurchaseOrder = { supplier, items, eta, notes, sendNow, deliveryChargePaise, deliveryAddr, instr ->
                            repository.createPurchaseOrder(
                                supplier = supplier,
                                items = items,
                                expectedDeliveryDate = eta,
                                internalNotes = notes,
                                sendImmediately = sendNow,
                                deliveryChargePaise = deliveryChargePaise,
                                deliveryAddress = deliveryAddr,
                                supplierInstructions = instr
                            ) { ok, info ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (ok) "PO ${info ?: ""} ${if (sendNow) "sent" else "saved as draft"}"
                                        else (info ?: "Unable to save PO")
                                    )
                                }
                            }
                        },
                        onUpdatePurchaseOrderStatus = { poId, status ->
                            repository.updatePurchaseOrderStatus(poId, status) { ok ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(if (ok) "PO marked $status" else "Failed to update PO status")
                                }
                            }
                        },
                        onReceivePurchaseOrder = { po, invoice, notes, qtyMap, batchNo, expiryDt ->
                            repository.receivePurchaseOrder(po, invoice, notes, qtyMap, batchNo, expiryDt) { ok, grn ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (ok) "Received ${po.poNumber} ($grn) & updated stock"
                                        else (grn ?: "Failed to receive stock")
                                    )
                                }
                            }
                        }
                    )
                }

                OwnerNavDestination.Promotions -> {
                    OwnerPromotionsScreen(
                        promotions = promotions,
                        categories = categories,
                        onBack = { navigateBack() },
                        onSavePromotion = { promo ->
                            val isEdit = promo.id.isNotBlank()
                            repository.saveFullPromotion(promo) { ok, err ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (ok) {
                                            if (isEdit) "Promotion updated successfully!" else "Promotion created and published!"
                                        } else {
                                            err ?: "Failed to save promotion"
                                        }
                                    )
                                }
                            }
                        },
                        onTogglePromotionStatus = { promo ->
                            repository.togglePromotionStatus(promo) { ok, newStatus ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (ok) "Promotion ${if (newStatus == "active") "activated" else "paused"}"
                                        else "Failed to change status"
                                    )
                                }
                            }
                        },
                        onDuplicatePromotion = { promo ->
                            repository.duplicatePromotion(promo) { ok ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (ok) "Promotion duplicated as Draft" else "Failed to duplicate promotion"
                                    )
                                }
                            }
                        },
                        onDeletePromotion = { promo ->
                            repository.deletePromotion(promo) { ok ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (ok) "Promotion deleted" else "Failed to delete promotion"
                                    )
                                }
                            }
                        },
                        onCodeCopied = { code ->
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar("Copied \"$code\" to clipboard")
                            }
                        }
                    )
                }

                OwnerNavDestination.More -> {
                    OwnerMoreScreen(
                        overview = overview,
                        branches = branches,
                        onSelectBranch = { branchId ->
                            repository.switchBranch(branchId)
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar("Switched branch to $branchId")
                            }
                        },
                        onToggleOpenStatus = { currentOpen ->
                            repository.toggleRestaurantOpenStatus(currentOpen)
                        },
                        onNavigate = { destKey ->
                            when (destKey) {
                                "intelligence" -> navigateTo(OwnerNavDestination.Intelligence)
                                "automation" -> navigateTo(OwnerNavDestination.Automation)
                                "strategy" -> navigateTo(OwnerNavDestination.Strategy)
                                "analytics" -> navigateTo(OwnerNavDestination.Analytics)
                                "tables" -> navigateTo(OwnerNavDestination.Tables)
                                "reservations" -> navigateTo(OwnerNavDestination.Reservations)
                                "staff" -> navigateTo(OwnerNavDestination.Staff)
                                "billing" -> navigateTo(OwnerNavDestination.Billing)
                                "inventory" -> navigateTo(OwnerNavDestination.Inventory)
                                "promotions" -> navigateTo(OwnerNavDestination.Promotions)
                                "settings" -> navigateTo(OwnerNavDestination.Settings)
                                "restaurants" -> navigateTo(OwnerNavDestination.Restaurants)
                                "branch_transfers" -> navigateTo(OwnerNavDestination.BranchTransfers)
                                "customers" -> navigateTo(OwnerNavDestination.Customers)
                                "feedback" -> navigateTo(OwnerNavDestination.Feedback)
                                "reviews" -> navigateTo(OwnerNavDestination.Reviews)
                                "marketing" -> navigateTo(OwnerNavDestination.Marketing)
                                "alerts" -> navigateTo(OwnerNavDestination.Alerts)
                                "reports" -> navigateTo(OwnerNavDestination.Reports)
                                "audit_logs" -> navigateTo(OwnerNavDestination.AuditLogs)
                                else -> {}
                            }
                        },
                        onLogout = {
                            performLogout()
                        }
                    )
                }

                OwnerNavDestination.Restaurants -> {
                    val resolvedTenantId = (tenantState as? TenantResolutionState.Resolved)?.tenantId ?: ""
                    OwnerRestaurantsScreen(
                        currentRestaurantName = overview.name,
                        currentBranchName = overview.branch,
                        currentTenantId = resolvedTenantId,
                        restaurants = authorizedRestaurants,
                        branches = branches,
                        staff = staff,
                        onBack = { navigateBack() },
                        onSelectBranch = { branchId ->
                            repository.switchBranch(branchId)
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar("Switched active branch to $branchId")
                            }
                        },
                        onSaveBranch = { branchRecord ->
                            repository.saveBranch(branchRecord) { success ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(if (success) "Branch \"${branchRecord.name}\" saved" else "Failed to save branch")
                                }
                            }
                        },
                        onToggleBranchActive = { branchId, currentActive ->
                            repository.toggleBranchActive(branchId, currentActive) {
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar("Branch status updated")
                                }
                            }
                        },
                        onSaveRestaurant = { restRecord, isEditing ->
                            repository.saveRestaurant(restRecord, isEditing) { success ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (success) "${if (isEditing) "Updated" else "Created"} restaurant \"${restRecord.name}\""
                                        else "Failed to save restaurant"
                                    )
                                }
                            }
                        },
                        onToggleRestaurantStatus = { restId, currentStatus ->
                            repository.toggleRestaurantStatus(restId, currentStatus) { success ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(if (success) "Restaurant status changed" else "Failed to change status")
                                }
                            }
                        },
                        onAssignManager = { restId, managerId, managerName ->
                            repository.assignRestaurantManager(restId, managerId, managerName) { success ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(if (success) "Branch manager assigned" else "Failed to assign manager")
                                }
                            }
                        },
                        onSwitchWorkspace = { targetRestId, targetRestName ->
                            repository.setAuthorizedTenant(targetRestId, targetRestName)
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar("Active workspace switched to $targetRestName")
                            }
                        },
                        onFetchBranches = { restId, callback ->
                            repository.fetchRestaurantBranches(restId, callback)
                        }
                    )
                }

                OwnerNavDestination.BranchTransfers -> {
                    OwnerBranchTransfersScreen(
                        transfers = branchTransfers,
                        branches = branches,
                        restaurants = authorizedRestaurants,
                        ingredients = inventory,
                        onBack = { navigateBack() },
                        onCreateTransfer = { transfer ->
                            repository.saveBranchTransfer(transfer) { ok ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (ok) "Branch transfer request created" else "Failed to create transfer request"
                                    )
                                }
                            }
                        },
                        onUpdateStatus = { transferId, newStatus ->
                            repository.updateTransferStatus(transferId, newStatus) { ok ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (ok) "Transfer status updated to $newStatus" else "Failed to update status"
                                    )
                                }
                            }
                        }
                    )
                }

                OwnerNavDestination.Customers -> {
                    OwnerCustomersScreen(
                        customers = customers,
                        onBack = { navigateBack() }
                    )
                }

                OwnerNavDestination.Feedback -> {
                    OwnerFeedbackScreen(
                        feedbacks = feedback,
                        staff = staff,
                        onBack = { navigateBack() },
                        onUpdateStatus = { feedbackId, newStatus, assignedTo, notes, assignedToId ->
                            repository.updateFeedbackStatus(feedbackId, newStatus, assignedTo, notes, assignedToId) { ok ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (ok) "Feedback status & resolution recorded"
                                        else "Failed to update resolution"
                                    )
                                }
                            }
                        },
                        onDeleteFeedback = { feedbackId ->
                            repository.deleteReview(feedbackId) { ok ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (ok) "Feedback record deleted" else "Failed to delete feedback"
                                    )
                                }
                            }
                        },
                        onPurgeTestFeedback = {
                            repository.purgeTestReviews { ok, count ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (ok) "Purged $count test feedback record(s)"
                                        else "Failed to purge test feedback"
                                    )
                                }
                            }
                        }
                    )
                }

                OwnerNavDestination.Reviews -> {
                    OwnerReviewsScreen(
                        reviews = reviews,
                        onBack = { navigateBack() },
                        onDeleteReview = { reviewId ->
                            repository.deleteReview(reviewId) { ok ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(if (ok) "Review deleted" else "Failed to delete review")
                                }
                            }
                        },
                        onPurgeTestReviews = {
                            repository.purgeTestReviews { ok, count ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (ok) "Removed $count test review${if (count == 1) "" else "s"}"
                                        else "Failed to purge test reviews"
                                    )
                                }
                            }
                        }
                    )
                }

                OwnerNavDestination.Marketing -> {
                    OwnerMarketingScreen(
                        campaigns = campaigns,
                        branches = branches,
                        onBack = { navigateBack() },
                        onSaveCampaign = { campaign ->
                            val isEdit = campaign.id.isNotBlank()
                            repository.saveCampaign(campaign) { ok ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (ok) {
                                            if (isEdit) "Campaign updated" else "Campaign created & activated"
                                        } else {
                                            "Failed to save campaign"
                                        }
                                    )
                                }
                            }
                        },
                        onUpdateCampaignStatus = { campaign, newStatus ->
                            repository.updateCampaignStatus(campaign, newStatus) { ok ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (ok) "Campaign $newStatus" else "Failed to perform campaign action"
                                    )
                                }
                            }
                        },
                        onDeleteCampaign = { campaignId ->
                            repository.deleteCampaign(campaignId) { ok ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (ok) "Campaign deleted" else "Failed to perform campaign action"
                                    )
                                }
                            }
                        }
                    )
                }

                OwnerNavDestination.Alerts -> {
                    OwnerAlertsScreen(
                        alerts = alerts,
                        staffList = staff,
                        onBack = { navigateBack() },
                        onMarkAllRead = { ids ->
                            repository.markAlertsReadBatch(ids) { ok, count ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (ok) "Marked $count alert(s) as read" else "Failed to mark alerts as read"
                                    )
                                }
                            }
                        },
                        onToggleResolved = { alert, newResolved ->
                            repository.toggleAlertResolved(alert.id, newResolved) { ok ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (ok) {
                                            if (newResolved) "Alert resolved" else "Alert reopened"
                                        } else {
                                            "Failed to update resolution status"
                                        }
                                    )
                                }
                            }
                        },
                        onResolveBatch = { ids ->
                            repository.resolveAlertsBatch(ids) { ok, count ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (ok) "Resolved $count selected alert(s)" else "Failed to resolve selected alerts"
                                    )
                                }
                            }
                        },
                        onAssignAlertStaff = { alert, staffId, staffName ->
                            repository.assignAlertStaff(alert.id, staffId, staffName) { ok ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (ok) {
                                            if (!staffName.isNullOrBlank()) "Alert assigned to $staffName"
                                            else "Alert unassigned"
                                        } else {
                                            "Failed to assign alert"
                                        }
                                    )
                                }
                            }
                        },
                        onDeleteAlert = { alertId ->
                            repository.deleteAlert(alertId) { ok ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (ok) "Alert deleted from Firestore" else "Failed to delete alert"
                                    )
                                }
                            }
                        },
                        onDeleteAlertsBatch = { ids ->
                            repository.deleteAlertsBatch(ids) { ok, count ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (ok) "Deleted $count alert(s)" else "Failed to delete selected alerts"
                                    )
                                }
                            }
                        },
                        onPurgeAlerts = { filterType ->
                            repository.purgeAlerts(filterType) { ok, count ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (ok) "Purge completed: removed $count alert(s)" else "Failed to purge alerts"
                                    )
                                }
                            }
                        },
                        onNavigateEntity = { path ->
                            when {
                                path.contains("inventory", ignoreCase = true) -> navigateTo(OwnerNavDestination.Inventory)
                                path.contains("feedback", ignoreCase = true) -> navigateTo(OwnerNavDestination.Feedback)
                                path.contains("orders", ignoreCase = true) -> navigateTo(OwnerNavDestination.Orders)
                                path.contains("tables", ignoreCase = true) -> navigateTo(OwnerNavDestination.Tables)
                                path.contains("staff", ignoreCase = true) -> navigateTo(OwnerNavDestination.Staff)
                                path.contains("billing", ignoreCase = true) -> navigateTo(OwnerNavDestination.Billing)
                            }
                        }
                    )
                }

                OwnerNavDestination.Reports -> {
                    val initialPayload = remember(orders, inventory, staff, tables, customers, reservations, feedback, transactions, branches) {
                        repository.generateReportPayload("sales", "month")
                    }
                    OwnerReportsScreen(
                        initialPayload = initialPayload,
                        onBack = { navigateBack() },
                        onBuildReport = { type, preset, cStart, cEnd ->
                            repository.generateReportPayload(type, preset, cStart, cEnd)
                        },
                        onExportNotice = { msg ->
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar(msg)
                            }
                        }
                    )
                }

                OwnerNavDestination.AuditLogs -> {
                    OwnerAuditLogsScreen(
                        logs = auditLogs,
                        onBack = { navigateBack() }
                    )
                }

                OwnerNavDestination.Settings -> {
                    OwnerSettingsScreen(
                        userEmail = currentUser?.email ?: currentUserProfile?.email ?: overview.email,
                        restaurantName = overview.name,
                        branchName = overview.branch,
                        logoUrl = overview.logoUrl,
                        userProfile = currentUserProfile,
                        onBack = { navigateBack() },
                        onLogout = {
                            performLogout()
                        }
                    )
                }

                OwnerNavDestination.AnnualRevenue -> {
                    val transactions by repository.transactions.collectAsState()
                    OwnerAnnualRevenueScreen(
                        transactions = transactions,
                        onBack = { navigateBack() }
                    )
                }

                OwnerNavDestination.Automation -> {
                    OwnerAutomationScreen(
                        rules = automationRules,
                        schedules = automationSchedules,
                        logs = automationLogs,
                        dailyBriefs = dailyBriefs,
                        onBack = { navigateBack() },
                        onToggleRule = { ruleId, currentEnabled ->
                            repository.toggleAutomationRule(ruleId, currentEnabled)
                        },
                        onTriggerRule = { ruleName ->
                            repository.triggerManualAutomation(ruleName) { success, msg ->
                                coroutineScope.launch { snackbarHostState.showSnackbar(msg) }
                            }
                        }
                    )
                }

                OwnerNavDestination.Strategy -> {
                    OwnerStrategyScreen(
                        goals = businessGoals,
                        plans = strategyPlans,
                        onBack = { navigateBack() },
                        onSaveGoal = { goal ->
                            repository.saveBusinessGoal(goal) { success ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(if (success) "Goal \"${goal.title}\" saved" else "Saved locally")
                                }
                            }
                        },
                        onUpdateProgress = { goalId, newVal ->
                            repository.updateBusinessGoalProgress(goalId, newVal)
                        },
                        onDeleteGoal = { goalId ->
                            repository.deleteBusinessGoal(goalId) {
                                coroutineScope.launch { snackbarHostState.showSnackbar("Goal deleted") }
                            }
                        }
                    )
                }

                OwnerNavDestination.Intelligence -> {
                    OwnerIntelligenceScreen(
                        recommendations = aiRecommendations,
                        onBack = { navigateBack() },
                        onToggleRecommendation = { recId, isImplemented ->
                            repository.toggleAIRecommendation(recId, isImplemented)
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar(if (isImplemented) "Recommendation marked as implemented" else "Recommendation reset")
                            }
                        }
                    )
                }
            }
        }
    }
    }
}
