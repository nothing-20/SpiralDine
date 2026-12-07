package com.spiraldine.kitchen

import android.app.ActivityManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import com.spiraldine.kitchen.audio.KitchenSoundManager
import com.spiraldine.kitchen.data.auth.StaffAuthManager
import com.spiraldine.kitchen.data.local.KitchenDatabase
import com.spiraldine.kitchen.data.model.BranchInfo
import com.spiraldine.kitchen.data.model.DashboardViewTab
import com.spiraldine.kitchen.data.model.KitchenMetricsCalculator
import com.spiraldine.kitchen.data.model.KitchenSection
import com.spiraldine.kitchen.data.model.OrderQuickFilter
import com.spiraldine.kitchen.data.model.StaffProfile
import com.spiraldine.kitchen.data.model.TenantResolutionState
import com.spiraldine.kitchen.data.repository.FirebaseConfig
import com.spiraldine.kitchen.data.repository.KitchenActionQueueManager
import com.spiraldine.kitchen.data.repository.KitchenApiClient
import com.spiraldine.kitchen.data.repository.KitchenOperationsRepository
import com.spiraldine.kitchen.data.repository.KitchenRepository
import com.spiraldine.kitchen.data.repository.KitchenSyncManager
import com.spiraldine.kitchen.data.tenant.TenantResolutionManager
import com.spiraldine.kitchen.theme.ErrorRed
import com.spiraldine.kitchen.theme.SpiralDineKitchenTheme
import com.spiraldine.kitchen.theme.SurfaceWhite
import com.spiraldine.kitchen.theme.TextPrimary
import com.spiraldine.kitchen.theme.TextSecondary
import com.spiraldine.kitchen.theme.WarmCreamBackground
import com.spiraldine.kitchen.ui.auth.StaffLoginScreen
import com.spiraldine.kitchen.ui.common.BranchSelectionScreen
import com.spiraldine.kitchen.ui.common.LoadingScreen
import com.spiraldine.kitchen.ui.common.UnauthorizedScreen
import com.spiraldine.kitchen.ui.components.KdsViewMode
import com.spiraldine.kitchen.ui.kds.DiagnosticsDialog
import com.spiraldine.kitchen.ui.kds.KitchenDashboardScreen
import com.spiraldine.kitchen.ui.navigation.KitchenNavDestination
import com.spiraldine.kitchen.ui.screens.KitchenChefPerformanceScreen
import com.spiraldine.kitchen.ui.screens.KitchenInventoryScreen
import com.spiraldine.kitchen.ui.screens.KitchenSettingsScreen
import com.spiraldine.kitchen.ui.screens.KitchenTimelineScreen
import com.spiraldine.kitchen.ui.shell.KitchenAppShell
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val authManager by lazy { StaffAuthManager() }
    private val tenantManager by lazy { TenantResolutionManager() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 1. Kitchen Terminal Requirement: Keep screen awake during restaurant operation
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // 2. Mobile-Friendly System Bars: Preserve status and navigation bars on phones
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }

        setContent {
            SpiralDineKitchenTheme(darkTheme = false) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = WarmCreamBackground
                ) {
                    KitchenApp(
                        authManager = authManager,
                        tenantManager = tenantManager,
                        onEnterKioskMode = { startKioskMode() },
                        onExitKioskMode = { stopKioskMode() },
                        isKioskActiveProvider = { isLockTaskActive() }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
    }

    /**
     * Checks if this package is authorized to lock tasks via DevicePolicyManager.
     */
    fun isLockTaskPermitted(): Boolean {
        val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        return dpm?.isLockTaskPermitted(packageName) == true
    }

    /**
     * Checks whether the application is currently in Lock Task (Kiosk) mode.
     */
    fun isLockTaskActive(): Boolean {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            am.lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE
        } else {
            @Suppress("DEPRECATION")
            am.isInLockTaskMode
        }
    }

    /**
     * Safely initiates Android Lock Task (Kiosk) mode.
     * If provisioned as Device Owner or allowlisted by MDM, enters silent kiosk mode.
     * Otherwise requests standard Android Screen Pinning.
     */
    fun startKioskMode(): Boolean {
        return try {
            startLockTask()
            Log.i("MainActivity", "LockTask mode initiated (permitted=${isLockTaskPermitted()})")
            true
        } catch (e: Exception) {
            Log.w("MainActivity", "Unable to start LockTask mode: ${e.message}")
            false
        }
    }

    /**
     * Safely terminates Android Lock Task (Kiosk) mode for authorized administrators.
     */
    fun stopKioskMode(): Boolean {
        return try {
            stopLockTask()
            Log.i("MainActivity", "LockTask mode terminated by authorized user.")
            true
        } catch (e: Exception) {
            Log.w("MainActivity", "Unable to stop LockTask mode: ${e.message}")
            false
        }
    }
}

@Composable
fun KitchenApp(
    authManager: StaffAuthManager,
    tenantManager: TenantResolutionManager,
    onEnterKioskMode: () -> Boolean = { false },
    onExitKioskMode: () -> Boolean = { false },
    isKioskActiveProvider: () -> Boolean = { false }
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val currentUser by authManager.currentUser.collectAsState()

    // Initialize Room DB and Sync architecture
    val database = remember { KitchenDatabase.getInstance(context) }
    val apiClient = remember { KitchenApiClient() }
    val queueManager = remember { KitchenActionQueueManager(database) }
    val syncManager = remember { KitchenSyncManager(database, apiClient, authManager) }
    val kitchenRepository = remember {
        KitchenRepository(
            firestore = FirebaseConfig.firestore,
            database = database,
            actionQueueManager = queueManager,
            syncManager = syncManager
        )
    }

    // Initialize Production Audio & Text-to-Speech Engine
    val operationsRepository = remember { KitchenOperationsRepository(FirebaseConfig.firestore) }

    val soundManager = remember { KitchenSoundManager(context) }
    DisposableEffect(Unit) {
        onDispose {
            soundManager.release()
            operationsRepository.stop()
        }
    }

    val isMuted by soundManager.isMuted.collectAsState()
    val orderMetaMap by operationsRepository.orderMetaMap.collectAsState()
    val allOrderMetas by operationsRepository.allOrderMetas.collectAsState()
    val menuItems by operationsRepository.menuItems.collectAsState()
    val ingredients by operationsRepository.ingredients.collectAsState()
    val stockMovements by operationsRepository.stockMovements.collectAsState()
    val batchHistory by operationsRepository.batchHistory.collectAsState()
    val employees by operationsRepository.employees.collectAsState()
    val ratingsByOrderId by operationsRepository.ratingsByOrderId.collectAsState()
    val operationMessage by operationsRepository.operationMessage.collectAsState()

    var liveStatusBanner by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(operationMessage) {
        if (!operationMessage.isNullOrBlank()) {
            liveStatusBanner = operationMessage
            operationsRepository.clearOperationMessage()
        }
    }

    LaunchedEffect(liveStatusBanner) {
        if (liveStatusBanner != null) {
            kotlinx.coroutines.delay(2500L)
            liveStatusBanner = null
        }
    }

    var currentSection by remember { mutableStateOf(KitchenSection.COOKING_TICKETS) }
    var currentViewMode by remember { mutableStateOf(KdsViewMode.GRID) }
    var isSearchVisible by remember { mutableStateOf(false) }
    var forcedQuickFilter by remember { mutableStateOf<OrderQuickFilter?>(null) }
    var showDiagnosticsDialog by remember { mutableStateOf(false) }
    var showLogoutConfirmDialog by remember { mutableStateOf(false) }
    var isKioskLocked by remember { mutableStateOf(isKioskActiveProvider()) }

    var tenantState by remember { mutableStateOf<TenantResolutionState>(TenantResolutionState.Idle) }
    var currentDestination by remember { mutableStateOf<KitchenNavDestination>(KitchenNavDestination.Splash) }
    var activeProfile by remember { mutableStateOf<StaffProfile?>(null) }
    var availableBranches by remember { mutableStateOf<List<BranchInfo>>(emptyList()) }

    // Diagnostic and Live Order state collected from KitchenRepository
    val listenerState by kitchenRepository.listenerState.collectAsState()
    val ordersWithItems by kitchenRepository.ordersWithItems.collectAsState()
    val activeOrdersCount by kitchenRepository.activeOrdersCount.collectAsState()
    val cachedOrdersCount by kitchenRepository.cachedOrdersCount.collectAsState()
    val pendingActionsCount by kitchenRepository.pendingActionsCount.collectAsState()
    val lastSyncTimestamp by kitchenRepository.lastSyncTimestamp.collectAsState()
    val lastError by kitchenRepository.lastError.collectAsState()

    // Process incoming orders for audible earcon chime and voice announcements
    LaunchedEffect(ordersWithItems, currentDestination) {
        if (currentDestination == KitchenNavDestination.Home) {
            soundManager.processOrdersUpdate(ordersWithItems)
        }
    }

    // Resolve tenant when auth state changes
    LaunchedEffect(currentUser?.uid) {
        val user = currentUser
        if (user == null) {
            kitchenRepository.stopListeners()
            operationsRepository.stop()
        soundManager.clearAnnouncedHistory()
            tenantState = TenantResolutionState.NotAuthenticated
            currentDestination = KitchenNavDestination.Login
            activeProfile = null
        } else {
            tenantState = TenantResolutionState.Loading
            currentDestination = KitchenNavDestination.Splash
            val resolved = tenantManager.resolveStaffTenant(user.uid, user.email)
            tenantState = resolved

            when (resolved) {
                is TenantResolutionState.Resolved -> {
                    activeProfile = resolved.profile
                    availableBranches = resolved.availableBranches
                    currentDestination = KitchenNavDestination.Home
                    kitchenRepository.startListening(resolved.profile.tenantId, resolved.profile.branchId)
                    operationsRepository.start(
                        tenantId = resolved.profile.tenantId,
                        branchId = resolved.profile.branchId,
                        staffRole = resolved.profile.role
                    )
                }
                is TenantResolutionState.BranchSelectionRequired -> {
                    activeProfile = resolved.profile
                    availableBranches = resolved.availableBranches
                    currentDestination = KitchenNavDestination.BranchSelection
                }
                is TenantResolutionState.UnauthorizedRole -> {
                    currentDestination = KitchenNavDestination.Unauthorized(
                        title = "Unauthorized Role",
                        message = "Your account has role '${resolved.role}', which does not have permission to access the Kitchen Terminal. Kitchen access requires chef or manager roles."
                    )
                }
                is TenantResolutionState.NoTenantAssigned -> {
                    currentDestination = KitchenNavDestination.Unauthorized(
                        title = "No Restaurant Assigned",
                        message = "Your staff account (${user.email ?: resolved.uid}) is authenticated, but no active restaurant is mapped to your profile. Please contact your administrator."
                    )
                }
                is TenantResolutionState.AccountSuspended -> {
                    currentDestination = KitchenNavDestination.Unauthorized(
                        title = "Account Suspended",
                        message = resolved.reason ?: "Your staff account has been deactivated or suspended. Please contact your restaurant manager."
                    )
                }
                is TenantResolutionState.Error -> {
                    currentDestination = KitchenNavDestination.Unauthorized(
                        title = "Resolution Error",
                        message = resolved.message
                    )
                }
                TenantResolutionState.Idle,
                TenantResolutionState.Loading,
                TenantResolutionState.NotAuthenticated -> {
                    currentDestination = KitchenNavDestination.Login
                }
            }
        }
    }

    fun performLogout() {
        val currentTenant = activeProfile?.tenantId
        coroutineScope.launch {
            if (!currentTenant.isNullOrBlank()) {
                // Preserve pending actions so they are not wiped while offline
                kitchenRepository.clearCacheForTenant(currentTenant, preservePendingActions = true)
            } else {
                kitchenRepository.stopListeners()
            }
        }
        operationsRepository.stop()
        soundManager.clearAnnouncedHistory()
        authManager.signOut()
        tenantState = TenantResolutionState.NotAuthenticated
        currentDestination = KitchenNavDestination.Login
        activeProfile = null
    }

    when (val dest = currentDestination) {
        KitchenNavDestination.Splash -> {
            LoadingScreen(message = "Verifying kitchen staff session...")
        }
        KitchenNavDestination.Login -> {
            StaffLoginScreen(
                onLoginRequested = { email, pass ->
                    val result = authManager.signInWithEmail(email, pass)
                    result.map { it.uid }
                }
            )
        }
        KitchenNavDestination.BranchSelection -> {
            val prof = activeProfile
            if (prof != null) {
                BranchSelectionScreen(
                    profile = prof,
                    branches = availableBranches,
                    onSelectBranch = { branchId ->
                        coroutineScope.launch {
                            currentDestination = KitchenNavDestination.Splash
                            operationsRepository.stop()
        soundManager.clearAnnouncedHistory()
                            val reResolved = tenantManager.resolveStaffTenant(
                                uid = prof.uid,
                                authEmail = prof.email,
                                selectedBranchId = branchId
                            )
                            if (reResolved is TenantResolutionState.Resolved) {
                                activeProfile = reResolved.profile
                                currentDestination = KitchenNavDestination.Home
                                kitchenRepository.startListening(reResolved.profile.tenantId, reResolved.profile.branchId)
                                operationsRepository.start(
                                    tenantId = reResolved.profile.tenantId,
                                    branchId = reResolved.profile.branchId,
                                    staffRole = reResolved.profile.role
                                )
                            }
                        }
                    },
                    onLogout = { performLogout() }
                )
            } else {
                performLogout()
            }
        }
        is KitchenNavDestination.Unauthorized -> {
            UnauthorizedScreen(
                title = dest.title,
                message = dest.message,
                onLogout = { performLogout() }
            )
        }
        KitchenNavDestination.Home -> {
            val prof = activeProfile
            if (prof != null) {
                val nowMs = System.currentTimeMillis()
                val delayedOrdersCount = ordersWithItems.count { o ->
                    val meta = orderMetaMap[o.orderId]
                    val created = meta?.createdAtMillis
                        ?: com.spiraldine.kitchen.ui.util.KitchenTimerUtils.parseIsoTimestamp(o.serverCreatedAt)
                    KitchenMetricsCalculator.isDelayedOrder(
                        status = meta?.rawStatus ?: o.status,
                        createdAtMillis = created,
                        estimatedPrepTimeMins = meta?.estimatedPrepTimeMins ?: 15,
                        nowMillis = nowMs
                    )
                }

                val handleLogoutClick = {
                    if (pendingActionsCount > 0) {
                        showLogoutConfirmDialog = true
                    } else {
                        performLogout()
                    }
                }

                KitchenAppShell(
                    profile = prof,
                    currentSection = currentSection,
                    onSelectSection = { sect ->
                        currentSection = sect
                        if (sect != KitchenSection.COOKING_TICKETS) {
                            forcedQuickFilter = null
                        }
                    },
                    listenerState = listenerState,
                    pendingActionsCount = pendingActionsCount,
                    delayedCount = delayedOrdersCount,
                    isMuted = isMuted,
                    onToggleMute = { soundManager.toggleMute() },
                    onOpenDiagnostics = { showDiagnosticsDialog = true },
                    onBellClick = {
                        currentSection = KitchenSection.COOKING_TICKETS
                        forcedQuickFilter = OrderQuickFilter.DELAYED
                    },
                    onLogout = handleLogoutClick,
                    currentViewMode = currentViewMode,
                    onToggleViewMode = { currentViewMode = it },
                    onToggleSearch = { isSearchVisible = !isSearchVisible },
                    isSearchVisible = isSearchVisible
                ) {
                    when (currentSection) {
                        KitchenSection.COOKING_TICKETS,
                        KitchenSection.STATIONS,
                        KitchenSection.ORDER_QUEUE -> {
                            val forcedTab = when (currentSection) {
                                KitchenSection.STATIONS -> DashboardViewTab.STATION_VIEW
                                KitchenSection.ORDER_QUEUE -> DashboardViewTab.ORDER_QUEUE
                                else -> DashboardViewTab.TABLE_VIEW
                            }
                            KitchenDashboardScreen(
                                profile = prof,
                                orders = ordersWithItems,
                                listenerState = listenerState,
                                activeOrdersCount = activeOrdersCount,
                                cachedOrdersCount = cachedOrdersCount,
                                pendingActionsCount = pendingActionsCount,
                                lastSyncTimestamp = lastSyncTimestamp,
                                lastError = lastError,
                                isMuted = isMuted,
                                onToggleMute = { soundManager.toggleMute() },
                                isKioskLocked = isKioskLocked,
                                onToggleKioskLock = {
                                    isKioskLocked = if (isKioskLocked) !onExitKioskMode() else onEnterKioskMode()
                                },
                                orderMetaMap = orderMetaMap,
                                menuItems = menuItems,
                                batchHistory = batchHistory,
                                employees = employees,
                                forcedViewTab = forcedTab,
                                forcedQuickFilter = forcedQuickFilter,
                                currentViewMode = currentViewMode,
                                onToggleViewMode = { currentViewMode = it },
                                isSearchVisible = isSearchVisible,
                                statusBannerMessage = liveStatusBanner,
                                onUpdateItemStatus = { orderId, orderItemId, newStatus, currentStatus ->
                                    coroutineScope.launch {
                                        val instant = operationsRepository.updateOrderItemsInstant(
                                            orderId = orderId,
                                            targetItemIds = listOf(orderItemId),
                                            newStatus = newStatus,
                                            performedBy = prof.displayName
                                        )
                                        if (instant.isSuccess) {
                                            kitchenRepository.applySyncedItemsUpdate(
                                                tenantId = prof.tenantId,
                                                branchId = prof.branchId,
                                                orderId = orderId,
                                                orderItemIds = listOf(orderItemId),
                                                newStatus = newStatus
                                            )
                                        } else {
                                            kitchenRepository.updateItemStatus(
                                                tenantId = prof.tenantId,
                                                branchId = prof.branchId,
                                                orderId = orderId,
                                                orderItemId = orderItemId,
                                                newStatus = newStatus,
                                                expectedCurrentStatus = currentStatus
                                            )
                                        }
                                    }
                                },
                                onBulkUpdateStatus = { orderId, itemIds, newStatus ->
                                    coroutineScope.launch {
                                        val instant = operationsRepository.updateOrderItemsInstant(
                                            orderId = orderId,
                                            targetItemIds = itemIds,
                                            newStatus = newStatus,
                                            performedBy = prof.displayName
                                        )
                                        if (instant.isSuccess) {
                                            kitchenRepository.applySyncedItemsUpdate(
                                                tenantId = prof.tenantId,
                                                branchId = prof.branchId,
                                                orderId = orderId,
                                                orderItemIds = itemIds,
                                                newStatus = newStatus
                                            )
                                        } else {
                                            kitchenRepository.updateBulkItemStatus(
                                                tenantId = prof.tenantId,
                                                branchId = prof.branchId,
                                                orderId = orderId,
                                                orderItemIds = itemIds,
                                                newStatus = newStatus
                                            )
                                        }
                                    }
                                },
                                onCreateWalkInOrder = { tableNum, diningOpt, custName, notes, items ->
                                    coroutineScope.launch {
                                        val token = authManager.getIdToken(false) ?: return@launch
                                        kitchenRepository.createWalkInOrder(
                                            tenantId = prof.tenantId,
                                            branchId = prof.branchId,
                                            tableNumber = tableNum,
                                            diningOption = diningOpt,
                                            customerName = custName,
                                            kitchenNotes = notes,
                                            items = items,
                                            idToken = token
                                        )
                                    }
                                },
                                onReprintKot = { orderId, station, reason ->
                                    coroutineScope.launch {
                                        val token = authManager.getIdToken(false) ?: return@launch
                                        kitchenRepository.reprintKot(
                                            tenantId = prof.tenantId,
                                            orderId = orderId,
                                            ticketId = null,
                                            station = station,
                                            reason = reason,
                                            idToken = token
                                        )
                                    }
                                },
                                onAssignChef = { orderId, chefId, chefName ->
                                    coroutineScope.launch {
                                        operationsRepository.assignChef(orderId, chefId, chefName, prof.displayName)
                                    }
                                },
                                onPauseOrder = { orderId, reason ->
                                    coroutineScope.launch {
                                        operationsRepository.pauseOrder(orderId, reason, prof.displayName)
                                    }
                                },
                                onResumeOrder = { orderId ->
                                    coroutineScope.launch {
                                        operationsRepository.resumeOrder(orderId, prof.displayName)
                                    }
                                },
                                onRecallOrder = { orderId, reason ->
                                    coroutineScope.launch {
                                        operationsRepository.recallOrder(orderId, reason, prof.displayName)
                                    }
                                },
                                onUpdatePriority = { orderId, priority ->
                                    coroutineScope.launch {
                                        operationsRepository.updatePriority(orderId, priority, prof.displayName)
                                    }
                                },
                                onUpdateNotes = { orderId, notes ->
                                    coroutineScope.launch {
                                        operationsRepository.updateKitchenNotes(orderId, notes)
                                    }
                                },
                                onPrepareBatch = { item, portions ->
                                    coroutineScope.launch {
                                        operationsRepository.prepareBatch(item, portions, prof.displayName)
                                    }
                                },
                                onReduceOrWasteBatch = { item, portions, type, reason ->
                                    coroutineScope.launch {
                                        operationsRepository.reduceOrWasteBatch(item, portions, type, reason, prof.displayName)
                                    }
                                },
                                onRetryFailed = {
                                    coroutineScope.launch {
                                        kitchenRepository.retryFailedActions(prof.tenantId, prof.branchId)
                                    }
                                },
                                onLogout = handleLogoutClick
                            )
                        }

                        KitchenSection.TIMELINE -> {
                            val events = remember(allOrderMetas, batchHistory) {
                                KitchenMetricsCalculator.buildTimelineFeed(allOrderMetas, batchHistory)
                            }
                            KitchenTimelineScreen(events = events)
                        }

                        KitchenSection.PERFORMANCE -> {
                            val metrics = remember(employees, allOrderMetas, ratingsByOrderId) {
                                KitchenMetricsCalculator.computeChefPerformance(employees, allOrderMetas, ratingsByOrderId)
                            }
                            KitchenChefPerformanceScreen(metrics = metrics)
                        }

                        KitchenSection.INVENTORY -> {
                            KitchenInventoryScreen(
                                ingredients = ingredients,
                                movements = stockMovements,
                                onAddIngredient = { name, cat, unit, curr, min, reorder, loc, cost ->
                                    coroutineScope.launch {
                                        operationsRepository.addIngredient(
                                            name = name,
                                            category = cat,
                                            unit = unit,
                                            currentStock = curr,
                                            minimumStock = min,
                                            reorderLevel = reorder,
                                            storageLocation = loc,
                                            purchaseCost = cost,
                                            performedByUid = prof.uid,
                                            performedByName = prof.displayName,
                                            performedByRole = prof.role
                                        )
                                    }
                                },
                                onRecordStockAction = { ingredient, qty, actType, reason ->
                                    coroutineScope.launch {
                                        operationsRepository.recordStockAction(
                                            ingredient = ingredient,
                                            quantity = qty,
                                            actionType = actType,
                                            reason = reason,
                                            performedByUid = prof.uid,
                                            performedByName = prof.displayName,
                                            performedByRole = prof.role
                                        )
                                    }
                                },
                                onSeedPantryEssentials = {
                                    coroutineScope.launch {
                                        operationsRepository.seedDefaultPantryEssentials(
                                            performedByUid = prof.uid,
                                            performedByName = prof.displayName,
                                            performedByRole = prof.role
                                        )
                                    }
                                }
                            )
                        }

                        KitchenSection.SETTINGS -> {
                            KitchenSettingsScreen(
                                profile = prof,
                                isMuted = isMuted,
                                onToggleMute = { soundManager.toggleMute() },
                                isKioskLocked = isKioskLocked,
                                onToggleKioskLock = {
                                    isKioskLocked = if (isKioskLocked) !onExitKioskMode() else onEnterKioskMode()
                                },
                                pendingActionsCount = pendingActionsCount,
                                onOpenDiagnostics = { showDiagnosticsDialog = true },
                                onLogout = handleLogoutClick
                            )
                        }
                    }
                }

                if (showDiagnosticsDialog) {
                    DiagnosticsDialog(
                        profile = prof,
                        listenerState = listenerState,
                        activeOrdersCount = activeOrdersCount,
                        cachedOrdersCount = cachedOrdersCount,
                        pendingActionsCount = pendingActionsCount,
                        lastSyncTimestamp = lastSyncTimestamp,
                        lastError = lastError,
                        onRetryFailed = { coroutineScope.launch { kitchenRepository.retryFailedActions(prof.tenantId, prof.branchId) } },
                        onDismiss = { showDiagnosticsDialog = false }
                    )
                }

                if (showLogoutConfirmDialog) {
                    AlertDialog(
                        onDismissRequest = { showLogoutConfirmDialog = false },
                        title = { Text("Pending Offline Updates") },
                        text = {
                            Text(
                                "There are $pendingActionsCount kitchen status updates queued offline waiting to sync. Logging out preserves them in local Room cache, but they won't upload until next login. Log out anyway?"
                            )
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    showLogoutConfirmDialog = false
                                    performLogout()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = ErrorRed)
                            ) {
                                Text("Log Out Anyway", color = SurfaceWhite)
                            }
                        },
                        dismissButton = {
                            OutlinedButton(onClick = { showLogoutConfirmDialog = false }) {
                                Text("Stay")
                            }
                        },
                        containerColor = SurfaceWhite,
                        titleContentColor = TextPrimary,
                        textContentColor = TextSecondary
                    )
                }
            } else {
                performLogout()
            }
        }
    }
}
