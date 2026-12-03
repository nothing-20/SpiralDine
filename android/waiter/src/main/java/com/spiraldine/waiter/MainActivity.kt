package com.spiraldine.waiter

import android.app.ActivityManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.spiraldine.waiter.audio.WaiterHapticManager
import com.spiraldine.waiter.audio.WaiterSoundManager
import com.spiraldine.waiter.util.NetworkConnectivityMonitor
import com.spiraldine.waiter.util.NetworkStatus
import com.spiraldine.waiter.data.datasource.WaiterBillingLocalDataSource
import com.spiraldine.waiter.data.datasource.WaiterLiveOrdersManager
import com.spiraldine.waiter.data.datasource.WaiterOrderLocalDataSource
import com.spiraldine.waiter.data.datasource.WaiterServiceLocalDataSource
import com.spiraldine.waiter.data.datasource.WaiterShiftLocalDataSource
import com.spiraldine.waiter.data.datasource.WaiterTableLocalDataSource
import com.spiraldine.waiter.data.local.db.WaiterDatabaseProvider
import com.spiraldine.waiter.data.model.AlertCategory
import com.spiraldine.waiter.data.model.AlertStatus
import com.spiraldine.waiter.data.model.AlertType
import com.spiraldine.waiter.data.model.SessionState
import com.spiraldine.waiter.data.model.TableStatus
import com.spiraldine.waiter.data.model.WaiterServiceAlert
import com.spiraldine.waiter.data.model.WaiterTable
import com.spiraldine.waiter.data.repository.WaiterBillingRepositoryImpl
import com.spiraldine.waiter.data.repository.WaiterMenuRepositoryImpl
import com.spiraldine.waiter.data.repository.WaiterOrderRepositoryImpl
import com.spiraldine.waiter.data.repository.WaiterServiceRepositoryImpl
import com.spiraldine.waiter.data.repository.WaiterShiftRepositoryImpl
import com.spiraldine.waiter.data.repository.WaiterTableRepositoryImpl
import com.spiraldine.waiter.data.session.SessionManager
import com.spiraldine.waiter.ui.auth.LoginScreen
import com.spiraldine.waiter.ui.billing.BillingScreen
import com.spiraldine.waiter.ui.billing.BillingViewModel
import com.spiraldine.waiter.ui.common.BranchSelectionScreen
import com.spiraldine.waiter.ui.common.LoadingScreen
import com.spiraldine.waiter.ui.common.StartupErrorFallbackScreen
import com.spiraldine.waiter.ui.common.UnauthorizedScreen
import com.spiraldine.waiter.ui.floorplan.FloorPlanScreen
import com.spiraldine.waiter.ui.floorplan.FloorPlanViewModel
import com.spiraldine.waiter.ui.menu.MenuBrowsingScreen
import com.spiraldine.waiter.ui.menu.MenuBrowsingViewModel
import com.spiraldine.waiter.ui.navigation.WaiterBottomNavBar
import com.spiraldine.waiter.ui.navigation.WaiterSidebarDrawerSheet
import com.spiraldine.waiter.ui.order.LiveOrdersScreen
import com.spiraldine.waiter.ui.order.OrderTakingScreen
import com.spiraldine.waiter.ui.order.OrderTakingViewModel
import com.spiraldine.waiter.ui.pin.PinLockScreen
import com.spiraldine.waiter.ui.service.ServiceAlertsHubScreen
import com.spiraldine.waiter.ui.service.ServiceAlertsViewModel
import com.spiraldine.waiter.ui.shift.ShiftManagementScreen
import com.spiraldine.waiter.ui.shift.ShiftViewModel
import com.spiraldine.waiter.ui.theme.SpiralDineWaiterTheme
import com.spiraldine.waiter.ui.waiterweb.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val sessionManager by lazy { SessionManager() }
    private var loginErrorMessage by mutableStateOf<String?>(null)
    private var isAuthenticating by mutableStateOf(false)
    private var fatalStartupError by mutableStateOf<Throwable?>(null)

    private var soundManager: WaiterSoundManager? = null
    private var hapticManager: WaiterHapticManager? = null
    private var networkMonitor: NetworkConnectivityMonitor? = null

    private fun applyImmersiveMode() {
        try {
            val insetsController = WindowCompat.getInsetsController(window, window.decorView)
            insetsController.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
        } catch (e: Throwable) {
            Log.w("MainActivity", "applyImmersiveMode warning: ${e.message}")
        }
    }

    fun isLockTaskPermitted(): Boolean {
        val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        return dpm?.isLockTaskPermitted(packageName) == true
    }

    fun isLockTaskActive(): Boolean {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            am.lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE
        } else {
            @Suppress("DEPRECATION")
            am.isInLockTaskMode
        }
    }

    fun startKioskMode(): Boolean {
        return try {
            val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            val adminComponent = android.content.ComponentName(
                this,
                com.spiraldine.waiter.receiver.WaiterDeviceAdminReceiver::class.java
            )
            if (dpm != null && dpm.isDeviceOwnerApp(packageName)) {
                dpm.setLockTaskPackages(adminComponent, arrayOf(packageName))
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    dpm.setLockTaskFeatures(
                        adminComponent,
                        DevicePolicyManager.LOCK_TASK_FEATURE_NONE
                    )
                }
            }
            startLockTask()
            Log.i("MainActivity", "LockTask mode initiated (permitted=${isLockTaskPermitted()})")
            true
        } catch (e: Exception) {
            Log.w("MainActivity", "Unable to start LockTask mode: ${e.message}")
            false
        }
    }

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

    override fun onDestroy() {
        super.onDestroy()
        soundManager?.release()
        networkMonitor?.stopMonitoring()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val priorCrash = SpiralDineWaiterApplication.getCrashLog(applicationContext)
        val isRestartedAfterCrash = intent.getBooleanExtra("is_restarted_after_crash", false)
        if (isRestartedAfterCrash) {
            SpiralDineWaiterApplication.clearCrashLog(applicationContext)
            fatalStartupError = null
        } else if (SpiralDineWaiterApplication.startupError != null) {
            fatalStartupError = SpiralDineWaiterApplication.startupError
        }

        try {
            // Ensure screenshots and screen capture are permitted across the app
            try {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            } catch (e: Throwable) {
                Log.w("MainActivity", "FLAG_SECURE clear warning: ${e.message}")
            }

            // Terminal screen retention & fullscreen immersive mode for handheld operations
            try {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                applyImmersiveMode()
            } catch (e: Throwable) {
                Log.w("MainActivity", "Immersive mode warning: ${e.message}")
            }

            // Initialize audio, haptics, and connectivity services
            try {
                soundManager = WaiterSoundManager(applicationContext)
                hapticManager = WaiterHapticManager(applicationContext)
                networkMonitor = NetworkConnectivityMonitor(applicationContext)
            } catch (e: Throwable) {
                Log.w("MainActivity", "Hardware managers init warning: ${e.message}")
            }

            // Register application-scoped Room table cache cleaner
            sessionManager.cacheCleaner = {
                val db = WaiterDatabaseProvider.getDatabase(applicationContext)
                db.tableDao().clearAll()
                db.menuDao().clearAll()
                db.orderDao().clearAllCartItems()
                db.orderDao().clearAllSubmissions()
                db.billingDao().clearAll()
                db.alertDao().clearAll()
                db.shiftDao().clearAllShifts()
                db.shiftDao().clearAllHandovers()
            }

            // Restore existing Firebase Auth session on startup
            sessionManager.restoreSession()

            // Background inactivity timer checking every 2 seconds
            lifecycleScope.launch {
                while (isActive) {
                    delay(2000)
                    if (sessionManager.sessionState.value is SessionState.Authenticated) {
                        sessionManager.lockManager.checkInactivity()
                    }
                }
            }
        } catch (t: Throwable) {
            Log.e("MainActivity", "Fatal initialization error during onCreate", t)
            fatalStartupError = t
            SpiralDineWaiterApplication.saveCrashLog(applicationContext, t)
        }

        setContent {
            SpiralDineWaiterTheme {
                val currentFatal = fatalStartupError
                if (currentFatal != null) {
                    StartupErrorFallbackScreen(
                        error = currentFatal,
                        priorCrash = priorCrash,
                        onRetry = {
                            SpiralDineWaiterApplication.clearCrashLog(applicationContext)
                            fatalStartupError = null
                            SpiralDineWaiterApplication.startupError = null
                            sessionManager.logout()
                        },
                        onClearCache = {
                            lifecycleScope.launch {
                                try {
                                    val db = WaiterDatabaseProvider.getDatabase(applicationContext)
                                    db.clearAllTables()
                                } catch (_: Throwable) {}
                                try {
                                    applicationContext.deleteDatabase("spiraldine_waiter.db")
                                } catch (_: Throwable) {}
                                SpiralDineWaiterApplication.clearCrashLog(applicationContext)
                                fatalStartupError = null
                                SpiralDineWaiterApplication.startupError = null
                                sessionManager.logout()
                            }
                        }
                    )
                } else {
                    AppContent()
                }
            }
        }
    }

    @Composable
    private fun AppContent() {
                val sessionState by sessionManager.sessionState.collectAsState()
                val lockState by sessionManager.lockManager.lockState.collectAsState()

                val sndManager = soundManager ?: remember { WaiterSoundManager(applicationContext) }
                val hptManager = hapticManager ?: remember { WaiterHapticManager(applicationContext) }
                val netMonitor = networkMonitor ?: remember { NetworkConnectivityMonitor(applicationContext) }

                val isMuted by sndManager.isMuted.collectAsState()
                val isHapticsEnabled by hptManager.isHapticsEnabled.collectAsState()
                val networkStatus by netMonitor.networkStatus.collectAsState()
                var isKioskActive by remember { mutableStateOf(isLockTaskActive()) }

                Box(modifier = Modifier.fillMaxSize()) {
                    when (val state = sessionState) {
                        is SessionState.Unauthenticated -> {
                            LoginScreen(
                                isLoading = isAuthenticating,
                                errorMessage = loginErrorMessage,
                                onLoginClick = { email, pass ->
                                    isAuthenticating = true
                                    loginErrorMessage = null
                                    lifecycleScope.launch {
                                        try {
                                            val result = sessionManager.loginWithEmail(email, pass)
                                            isAuthenticating = false
                                            if (result.isFailure) {
                                                loginErrorMessage = result.exceptionOrNull()?.message ?: "Login failed."
                                            }
                                        } catch (t: Throwable) {
                                            isAuthenticating = false
                                            loginErrorMessage = "Sign-in error: ${t.javaClass.simpleName}: ${t.message}"
                                            Log.e("MainActivity", "Sign-in uncaught error", t)
                                            SpiralDineWaiterApplication.saveCrashLog(applicationContext, t)
                                        }
                                    }
                                },
                                onClearError = { loginErrorMessage = null }
                            )
                        }

                        is SessionState.Authenticating -> {
                            LoadingScreen(message = "Verifying staff credentials & restaurant tenant...")
                        }

                        is SessionState.BranchSelection -> {
                            BranchSelectionScreen(
                                tenantId = state.state.tenantId,
                                restaurantName = state.state.profile.restaurantName,
                                availableBranches = state.state.availableBranches,
                                onBranchSelected = { branchId ->
                                    sessionManager.selectBranch(branchId)
                                },
                                onSignOut = {
                                    handleSignOut()
                                }
                            )
                        }

                        is SessionState.Unauthorized -> {
                            UnauthorizedScreen(
                                reason = state.reason,
                                onSignOut = {
                                    handleSignOut()
                                }
                            )
                        }

                        is SessionState.Suspended -> {
                            UnauthorizedScreen(
                                reason = state.reason,
                                onSignOut = {
                                    handleSignOut()
                                }
                            )
                        }

                        is SessionState.Authenticated -> {
                            val branchId = state.profile.branchId
                            if (branchId.isNullOrBlank()) {
                                LoadingScreen(message = "Resolving restaurant branch...")
                            } else {
                                var currentTab by rememberSaveable { mutableStateOf("FLOOR_PLAN") }
                                var activeOrderTable by remember { mutableStateOf<WaiterTable?>(null) }
                                var activeBillingTable by remember { mutableStateOf<WaiterTable?>(null) }
                                val sharedContext = LocalContext.current
                                val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
                                val shellScope = rememberCoroutineScope()

                                val sharedDb = remember { WaiterDatabaseProvider.getDatabase(sharedContext) }

                                val tableRepository = remember(state.profile.tenantId, branchId) {
                                    WaiterTableRepositoryImpl(WaiterTableLocalDataSource(sharedDb.tableDao()))
                                }

                                val serviceViewModel = remember(state.profile.tenantId, branchId) {
                                    val localDataSource = WaiterServiceLocalDataSource(sharedDb.alertDao())
                                    val repository = WaiterServiceRepositoryImpl(localDataSource)
                                    ServiceAlertsViewModel(
                                        tenantId = state.profile.tenantId,
                                        branchId = branchId,
                                        repository = repository
                                    )
                                }
                                val serviceUiState by serviceViewModel.uiState.collectAsState()

                                val shiftViewModel = remember(state.profile.tenantId, branchId, state.profile.staffId) {
                                    val localDataSource = WaiterShiftLocalDataSource(sharedDb.shiftDao())
                                    val repository = WaiterShiftRepositoryImpl(localDataSource)
                                    ShiftViewModel(
                                        tenantId = state.profile.tenantId,
                                        branchId = branchId,
                                        staffId = state.profile.staffId,
                                        staffName = state.profile.displayName ?: state.profile.email ?: "Staff",
                                        shiftRepository = repository,
                                        tableRepository = tableRepository
                                    )
                                }
                                val shiftUiState by shiftViewModel.uiState.collectAsState()

                                val liveOrdersManager = remember { WaiterLiveOrdersManager() }
                                val liveOrdersSnapshot by liveOrdersManager.snapshot.collectAsState()

                                DisposableEffect(state.profile.tenantId, branchId) {
                                    liveOrdersManager.startObserving(state.profile.tenantId, branchId)
                                    onDispose {
                                        liveOrdersManager.stopObserving()
                                    }
                                }

                                val sharedTables by tableRepository.observeTables(state.profile.tenantId, branchId)
                                    .collectAsState(initial = emptyList())

                                // Alert sound and vibration when new kitchen pickup or tableside request arrives
                                LaunchedEffect(serviceUiState.allAlerts) {
                                    val pickups = serviceUiState.pickupAlerts
                                    val pendingAssist = serviceUiState.assistanceAlerts.filter {
                                        it.status == AlertStatus.PENDING
                                    }
                                    if (pickups.isNotEmpty()) {
                                        val latest = pickups.first()
                                        val orderId = latest.orderId ?: latest.alertId
                                        val readyAt = latest.readyAt ?: latest.createdAt
                                        if (sndManager.notifyKitchenPickup(orderId, latest.tableNumber, readyAt)) {
                                            hptManager.vibrateKitchenPickup()
                                        }
                                    }
                                    if (pendingAssist.isNotEmpty()) {
                                        val latest = pendingAssist.first()
                                        if (sndManager.notifyAssistanceRequest(latest.alertId, latest.tableNumber, latest.category.name, latest.createdAt)) {
                                            hptManager.vibrateAssistanceRequest()
                                        }
                                    }
                                }

                                val showBottomBar = currentTab in setOf(
                                    "FLOOR_PLAN",
                                    "SERVICE_ALERTS",
                                    "ASSIGNED_TABLES",
                                    "LIVE_ORDERS",
                                    "MENU",
                                    "BILLING_DESK",
                                    "ORDER_HISTORY",
                                    "ITEM_HISTORY",
                                    "WAITER_PERFORMANCE",
                                    "KITCHEN_TIMELINE",
                                    "SHIFT_MANAGEMENT"
                                )

                                ModalNavigationDrawer(
                                    drawerState = drawerState,
                                    gesturesEnabled = showBottomBar,
                                    drawerContent = {
                                        WaiterSidebarDrawerSheet(
                                            profile = state.profile,
                                            branchId = branchId,
                                            currentTab = currentTab,
                                            pendingAlertsCount = serviceUiState.totalPendingCount,
                                            readyOrdersCount = liveOrdersSnapshot.readyOrdersCount,
                                            isShiftActive = shiftUiState.isClockedIn,
                                            isMuted = isMuted,
                                            isHapticsEnabled = isHapticsEnabled,
                                            onToggleMute = { sndManager.toggleMute() },
                                            onToggleHaptics = { hptManager.toggleHaptics() },
                                            onSelectTab = { target ->
                                                currentTab = target
                                                shellScope.launch { drawerState.close() }
                                            },
                                            onLockNow = {
                                                shellScope.launch { drawerState.close() }
                                                sessionManager.lockManager.lockNow()
                                            },
                                            onSignOut = {
                                                shellScope.launch { drawerState.close() }
                                                handleSignOut()
                                            }
                                        )
                                    }
                                ) {
                                    Scaffold(
                                        bottomBar = {
                                            if (showBottomBar) {
                                                WaiterBottomNavBar(
                                                    currentTab = currentTab,
                                                    readyOrdersCount = liveOrdersSnapshot.readyOrdersCount,
                                                    pendingAlertsCount = serviceUiState.totalPendingCount,
                                                    onSelectTab = { target -> currentTab = target }
                                                )
                                            }
                                        }
                                    ) { innerPadding ->
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(bottom = innerPadding.calculateBottomPadding())
                                        ) {
                                            when (currentTab) {
                                                "FLOOR_PLAN" -> {
                                                    var tabError by remember { mutableStateOf<Throwable?>(null) }
                                                    val floorPlanViewModel = remember(state.profile.tenantId, branchId) {
                                                        try {
                                                            FloorPlanViewModel(
                                                                tenantId = state.profile.tenantId,
                                                                branchId = branchId,
                                                                repository = tableRepository
                                                            )
                                                        } catch (t: Throwable) {
                                                            Log.e("MainActivity", "FloorPlanViewModel initialization error", t)
                                                            tabError = t
                                                            null
                                                        }
                                                    }

                                                    val currentTabError = tabError
                                                    if (currentTabError != null || floorPlanViewModel == null) {
                                                        StartupErrorFallbackScreen(
                                                            error = currentTabError ?: IllegalStateException("Floor plan service initialization failed."),
                                                            priorCrash = null,
                                                            onRetry = {
                                                                tabError = null
                                                                handleSignOut()
                                                            },
                                                            onClearCache = {
                                                                tabError = null
                                                                handleSignOut()
                                                            }
                                                        )
                                                    } else {
                                                        FloorPlanScreen(
                                                            profile = state.profile,
                                                            viewModel = floorPlanViewModel,
                                                            isVerificationDegraded = state.isVerificationDegraded,
                                                            degradationReason = state.degradationReason,
                                                            onLockNow = {
                                                                sessionManager.lockManager.lockNow()
                                                            },
                                                            onSignOut = {
                                                                handleSignOut()
                                                            },
                                                            onOpenDrawer = {
                                                                shellScope.launch { drawerState.open() }
                                                            },
                                                            onNavigateToMenu = {
                                                                currentTab = "MENU"
                                                            },
                                                            onNavigateToAlerts = {
                                                                currentTab = "SERVICE_ALERTS"
                                                            },
                                                            onNavigateToLiveOrders = {
                                                                currentTab = "LIVE_ORDERS"
                                                            },
                                                            onNavigateToShift = {
                                                                currentTab = "SHIFT_MANAGEMENT"
                                                            },
                                                            onTakeOrderClick = { table ->
                                                                activeOrderTable = table
                                                                currentTab = "ORDER_TAKING"
                                                            },
                                                            onBillAndPayClick = { table ->
                                                                activeBillingTable = table
                                                                currentTab = "BILLING_PAYMENT"
                                                            },
                                                            isMuted = isMuted,
                                                            onToggleMute = { sndManager.toggleMute() },
                                                            isHapticsEnabled = isHapticsEnabled,
                                                            onToggleHaptics = { hptManager.toggleHaptics() },
                                                            networkStatus = networkStatus,
                                                            isKioskActive = isKioskActive,
                                                            onToggleKiosk = {
                                                                if (isKioskActive) {
                                                                    stopKioskMode()
                                                                    isKioskActive = false
                                                                } else {
                                                                    if (startKioskMode()) {
                                                                        isKioskActive = true
                                                                    }
                                                                }
                                                            },
                                                            pickupAlerts = serviceUiState.pickupAlerts,
                                                            assistanceAlerts = serviceUiState.assistanceAlerts,
                                                            totalPendingAlertsCount = serviceUiState.totalPendingCount,
                                                            isServingOrderId = serviceUiState.actionInProgressId,
                                                            onServeOrderClick = { alert ->
                                                                serviceViewModel.markOrderDelivered(alert)
                                                            },
                                                            liveOrdersSnapshot = liveOrdersSnapshot,
                                                            activeShift = shiftUiState.activeShift,
                                                            isShiftActionInProgress = shiftUiState.isActionInProgress,
                                                            onClockInClick = { shiftViewModel.clockIn() },
                                                            onStartBreakClick = { shiftViewModel.startBreak() },
                                                            onEndBreakClick = { shiftViewModel.endBreak() },
                                                            onEndShiftClick = { currentTab = "SHIFT_MANAGEMENT" }
                                                        )
                                                    }
                                                }

                                                "LIVE_ORDERS" -> {
                                                    LiveOrdersScreen(
                                                        snapshot = liveOrdersSnapshot,
                                                        tables = sharedTables,
                                                        servingOrderId = serviceUiState.actionInProgressId,
                                                        onOpenDrawer = {
                                                            shellScope.launch { drawerState.open() }
                                                        },
                                                        onNavigateToAlerts = {
                                                            currentTab = "SERVICE_ALERTS"
                                                        },
                                                        onServeOrderClick = { order ->
                                                            val alert = WaiterServiceAlert(
                                                                alertId = order.docId,
                                                                tenantId = order.tenantId,
                                                                branchId = order.branchId,
                                                                category = AlertCategory.PICKUP,
                                                                alertType = AlertType.KITCHEN_PICKUP,
                                                                status = AlertStatus.PENDING,
                                                                tableId = order.tableId,
                                                                tableNumber = order.tableNumber,
                                                                orderId = order.orderId,
                                                                description = "Kitchen Order Ready",
                                                                createdAt = order.createdAtMillis
                                                            )
                                                            serviceViewModel.markOrderDelivered(alert)
                                                        },
                                                        onBillTableClick = { table ->
                                                            activeBillingTable = table
                                                            currentTab = "BILLING_PAYMENT"
                                                        },
                                                        onLockNow = {
                                                            sessionManager.lockManager.lockNow()
                                                        },
                                                        totalPendingAlertsCount = serviceUiState.totalPendingCount
                                                    )
                                                }

                                                "BILLING_PAYMENT" -> {
                                                    val targetTable = activeBillingTable
                                                    if (targetTable != null) {
                                                        val billingViewModel = remember(state.profile.tenantId, branchId, targetTable.id) {
                                                            val billingLocal = WaiterBillingLocalDataSource(sharedDb.billingDao())
                                                            val billingRepo = WaiterBillingRepositoryImpl(billingLocal)
                                                            BillingViewModel(
                                                                tenantId = state.profile.tenantId,
                                                                branchId = branchId,
                                                                table = targetTable,
                                                                billingRepository = billingRepo
                                                            )
                                                        }

                                                        BillingScreen(
                                                            profile = state.profile,
                                                            table = targetTable,
                                                            viewModel = billingViewModel,
                                                            onBackToFloorPlan = {
                                                                currentTab = "FLOOR_PLAN"
                                                                activeBillingTable = null
                                                            },
                                                            onLockNow = {
                                                                sessionManager.lockManager.lockNow()
                                                            }
                                                        )
                                                    } else {
                                                        currentTab = "FLOOR_PLAN"
                                                    }
                                                }

                                                "ORDER_TAKING" -> {
                                                    val targetTable = activeOrderTable
                                                    if (targetTable != null) {
                                                        val orderTakingViewModel = remember(state.profile.tenantId, branchId, targetTable.id) {
                                                            val menuRepo = WaiterMenuRepositoryImpl(sharedDb.menuDao())
                                                            val orderLocalDataSource = WaiterOrderLocalDataSource(sharedDb.orderDao())
                                                            val orderRepo = WaiterOrderRepositoryImpl(orderLocalDataSource)
                                                            OrderTakingViewModel(
                                                                tenantId = state.profile.tenantId,
                                                                branchId = branchId,
                                                                table = targetTable,
                                                                menuRepository = menuRepo,
                                                                orderRepository = orderRepo
                                                            )
                                                        }

                                                        OrderTakingScreen(
                                                            profile = state.profile,
                                                            table = targetTable,
                                                            viewModel = orderTakingViewModel,
                                                            onBackToFloorPlan = {
                                                                currentTab = "FLOOR_PLAN"
                                                                activeOrderTable = null
                                                            },
                                                            onLockNow = {
                                                                sessionManager.lockManager.lockNow()
                                                            }
                                                        )
                                                    } else {
                                                        currentTab = "FLOOR_PLAN"
                                                    }
                                                }

                                                "SERVICE_ALERTS" -> {
                                                    ServiceAlertsHubScreen(
                                                        profile = state.profile,
                                                        viewModel = serviceViewModel,
                                                        onBackToFloorPlan = {
                                                            currentTab = "FLOOR_PLAN"
                                                        },
                                                        onLockNow = {
                                                            sessionManager.lockManager.lockNow()
                                                        },
                                                        soundManager = sndManager,
                                                        hapticManager = hptManager,
                                                        onOpenDrawer = {
                                                            shellScope.launch { drawerState.open() }
                                                        },
                                                        activeTablesCount = sharedTables.count {
                                                            it.status != TableStatus.AVAILABLE
                                                        },
                                                        pendingBillsCount = liveOrdersSnapshot.pendingBillsCount
                                                    )
                                                }

                                                "ASSIGNED_TABLES" -> {
                                                    WaiterAssignedTablesScreen(
                                                        profile = state.profile,
                                                        tables = sharedTables,
                                                        liveOrdersSnapshot = liveOrdersSnapshot,
                                                        pendingAlertsCount = serviceUiState.totalPendingCount,
                                                        onOpenDrawer = {
                                                            shellScope.launch { drawerState.open() }
                                                        },
                                                        onNavigateToAlerts = {
                                                            currentTab = "SERVICE_ALERTS"
                                                        },
                                                        onLockNow = {
                                                            sessionManager.lockManager.lockNow()
                                                        },
                                                        onSeatCustomer = { table ->
                                                            shellScope.launch {
                                                                tableRepository.occupyTable(
                                                                    tenantId = state.profile.tenantId,
                                                                    branchId = branchId,
                                                                    tableId = table.id,
                                                                    guestsCount = 2,
                                                                    customerName = "Walk-in Guest",
                                                                    notes = null,
                                                                    reservationId = null,
                                                                    managerOverride = false,
                                                                    expectedVersion = table.version,
                                                                    idempotencyKey = "IDEMP-SEAT-${java.util.UUID.randomUUID()}"
                                                                )
                                                            }
                                                        },
                                                        onTakeOrder = { table ->
                                                            activeOrderTable = table
                                                            currentTab = "ORDER_TAKING"
                                                        },
                                                        onBillAndPay = { table ->
                                                            activeBillingTable = table
                                                            currentTab = "BILLING_PAYMENT"
                                                        },
                                                        onServeReadyFood = { order ->
                                                            val alert = WaiterServiceAlert(
                                                                alertId = order.docId,
                                                                tenantId = order.tenantId,
                                                                branchId = order.branchId,
                                                                category = AlertCategory.PICKUP,
                                                                alertType = AlertType.KITCHEN_PICKUP,
                                                                status = AlertStatus.PENDING,
                                                                tableId = order.tableId,
                                                                tableNumber = order.tableNumber,
                                                                orderId = order.orderId,
                                                                description = "Kitchen Order Ready",
                                                                createdAt = order.createdAtMillis
                                                            )
                                                            serviceViewModel.markOrderDelivered(alert)
                                                        },
                                                        onReleaseOrClean = { table ->
                                                            shellScope.launch {
                                                                if (table.status == TableStatus.CLEANING) {
                                                                    tableRepository.markAvailable(
                                                                        tenantId = state.profile.tenantId,
                                                                        branchId = branchId,
                                                                        tableId = table.id,
                                                                        expectedVersion = table.version,
                                                                        idempotencyKey = "IDEMP-CLEAN-${java.util.UUID.randomUUID()}"
                                                                    )
                                                                } else {
                                                                    tableRepository.releaseTable(
                                                                        tenantId = state.profile.tenantId,
                                                                        branchId = branchId,
                                                                        tableId = table.id,
                                                                        reason = "Released by waiter",
                                                                        expectedVersion = table.version,
                                                                        idempotencyKey = "IDEMP-REL-${java.util.UUID.randomUUID()}"
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    )
                                                }

                                                "BILLING_DESK" -> {
                                                    WaiterBillingDeskScreen(
                                                        profile = state.profile,
                                                        tables = sharedTables,
                                                        liveOrdersSnapshot = liveOrdersSnapshot,
                                                        pendingAlertsCount = serviceUiState.totalPendingCount,
                                                        onOpenDrawer = {
                                                            shellScope.launch { drawerState.open() }
                                                        },
                                                        onNavigateToAlerts = {
                                                            currentTab = "SERVICE_ALERTS"
                                                        },
                                                        onLockNow = {
                                                            sessionManager.lockManager.lockNow()
                                                        },
                                                        onOpenTableBilling = { table ->
                                                            activeBillingTable = table
                                                            currentTab = "BILLING_PAYMENT"
                                                        }
                                                    )
                                                }

                                                "ORDER_HISTORY" -> {
                                                    OrderHistoryScreen(
                                                        profile = state.profile,
                                                        snapshot = liveOrdersSnapshot,
                                                        pendingAlertsCount = serviceUiState.totalPendingCount,
                                                        onOpenDrawer = {
                                                            shellScope.launch { drawerState.open() }
                                                        },
                                                        onNavigateToAlerts = {
                                                            currentTab = "SERVICE_ALERTS"
                                                        },
                                                        onLockNow = {
                                                            sessionManager.lockManager.lockNow()
                                                        }
                                                    )
                                                }

                                                "ITEM_HISTORY" -> {
                                                    ItemHistoryScreen(
                                                        profile = state.profile,
                                                        snapshot = liveOrdersSnapshot,
                                                        pendingAlertsCount = serviceUiState.totalPendingCount,
                                                        onOpenDrawer = {
                                                            shellScope.launch { drawerState.open() }
                                                        },
                                                        onNavigateToAlerts = {
                                                            currentTab = "SERVICE_ALERTS"
                                                        },
                                                        onLockNow = {
                                                            sessionManager.lockManager.lockNow()
                                                        }
                                                    )
                                                }

                                                "WAITER_PERFORMANCE" -> {
                                                    WaiterPerformanceScreen(
                                                        profile = state.profile,
                                                        snapshot = liveOrdersSnapshot,
                                                        serviceUiState = serviceUiState,
                                                        pendingAlertsCount = serviceUiState.totalPendingCount,
                                                        onOpenDrawer = {
                                                            shellScope.launch { drawerState.open() }
                                                        },
                                                        onNavigateToAlerts = {
                                                            currentTab = "SERVICE_ALERTS"
                                                        },
                                                        onLockNow = {
                                                            sessionManager.lockManager.lockNow()
                                                        }
                                                    )
                                                }

                                                "KITCHEN_TIMELINE" -> {
                                                    KitchenTimelineScreen(
                                                        profile = state.profile,
                                                        snapshot = liveOrdersSnapshot,
                                                        pendingAlertsCount = serviceUiState.totalPendingCount,
                                                        onOpenDrawer = {
                                                            shellScope.launch { drawerState.open() }
                                                        },
                                                        onNavigateToAlerts = {
                                                            currentTab = "SERVICE_ALERTS"
                                                        },
                                                        onLockNow = {
                                                            sessionManager.lockManager.lockNow()
                                                        }
                                                    )
                                                }

                                                "SHIFT_MANAGEMENT" -> {
                                                    ShiftManagementScreen(
                                                        profile = state.profile,
                                                        viewModel = shiftViewModel,
                                                        onBackToFloorPlan = {
                                                            currentTab = "FLOOR_PLAN"
                                                        },
                                                        onLockNow = {
                                                            sessionManager.lockManager.lockNow()
                                                        },
                                                        onOpenDrawer = {
                                                            shellScope.launch { drawerState.open() }
                                                        },
                                                        liveOrdersSnapshot = liveOrdersSnapshot
                                                    )
                                                }

                                                else -> {
                                                    val menuViewModel = remember(state.profile.tenantId, branchId) {
                                                        val repository = WaiterMenuRepositoryImpl(sharedDb.menuDao())
                                                        MenuBrowsingViewModel(
                                                            tenantId = state.profile.tenantId,
                                                            branchId = branchId,
                                                            repository = repository
                                                        )
                                                    }
                                                    val orderRepo = remember(state.profile.tenantId, branchId) {
                                                        WaiterOrderRepositoryImpl(WaiterOrderLocalDataSource(sharedDb.orderDao()))
                                                    }

                                                    var isMenuOrderSubmitting by remember { mutableStateOf(false) }
                                                    var menuOrderError by remember { mutableStateOf<String?>(null) }
                                                    val coroutineScope = rememberCoroutineScope()

                                                    MenuBrowsingScreen(
                                                        profile = state.profile,
                                                        viewModel = menuViewModel,
                                                        tables = sharedTables,
                                                        onNavigateToFloorPlan = {
                                                            currentTab = "FLOOR_PLAN"
                                                        },
                                                        onLockNow = {
                                                            sessionManager.lockManager.lockNow()
                                                        },
                                                        onSignOut = {
                                                            handleSignOut()
                                                        },
                                                        onOpenDrawer = {
                                                            shellScope.launch { drawerState.open() }
                                                        },
                                                        isSubmittingOrder = isMenuOrderSubmitting,
                                                        orderSubmissionError = menuOrderError,
                                                        onSubmitOrderForTable = { table, instructions ->
                                                            val summary = (menuViewModel.uiState.value as? com.spiraldine.waiter.ui.menu.MenuUiState.Success)?.orderSummary
                                                            if (summary != null && summary.items.isNotEmpty()) {
                                                                isMenuOrderSubmitting = true
                                                                menuOrderError = null
                                                                coroutineScope.launch {
                                                                    try {
                                                                        val orderItems = summary.items.mapIndexed { idx, it ->
                                                                            com.spiraldine.waiter.data.model.OrderItemSubmissionRequest(
                                                                                itemId = it.item.id,
                                                                                orderItemId = "item_${idx + 1}",
                                                                                count = it.quantity,
                                                                                notes = it.notes,
                                                                                station = it.item.station,
                                                                                variantId = it.selectedVariant?.id,
                                                                                addonIds = it.selectedAddons.map { a -> a.id },
                                                                                name = it.item.name,
                                                                                priceCents = it.unitPriceCents
                                                                            )
                                                                        }

                                                                        val isAdditional = table.hasActiveOrder
                                                                        val request = com.spiraldine.waiter.data.model.OrderSubmissionRequest(
                                                                            tenantId = state.profile.tenantId,
                                                                            branchId = branchId,
                                                                            tableId = table.id,
                                                                            tableNumber = table.tableNumber,
                                                                            tableName = "Table ${table.tableNumber}",
                                                                            sessionId = table.sessionId ?: "SES-${System.currentTimeMillis()}",
                                                                            primaryOrderId = null,
                                                                            orderSequence = if (isAdditional) 2 else 1,
                                                                            isAdditionalOrder = isAdditional,
                                                                            idempotencyKey = "IDEMP-ORD-${java.util.UUID.randomUUID()}",
                                                                            orderSource = "waiter",
                                                                            orderType = "dine_in",
                                                                            specialInstructions = instructions,
                                                                            items = orderItems
                                                                        )

                                                                        val result = orderRepo.submitOrder(request)
                                                                        result.fold(
                                                                            onSuccess = {
                                                                                isMenuOrderSubmitting = false
                                                                                menuViewModel.clearSummary()
                                                                                currentTab = "FLOOR_PLAN"
                                                                            },
                                                                            onFailure = { err ->
                                                                                isMenuOrderSubmitting = false
                                                                                menuOrderError = err.message ?: "Failed to submit order."
                                                                            }
                                                                        )
                                                                    } catch (e: Exception) {
                                                                        isMenuOrderSubmitting = false
                                                                        menuOrderError = e.message ?: "Failed to submit order."
                                                                    }
                                                                }
                                                            }
                                                        },
                                                        onOpenTableCart = { table ->
                                                            val summary = (menuViewModel.uiState.value as? com.spiraldine.waiter.ui.menu.MenuUiState.Success)?.orderSummary
                                                            if (summary != null) {
                                                                coroutineScope.launch {
                                                                    for (sel in summary.items) {
                                                                        orderRepo.addItemToCart(
                                                                            tenantId = state.profile.tenantId,
                                                                            branchId = branchId,
                                                                            tableId = table.id,
                                                                            item = sel.item,
                                                                            variant = sel.selectedVariant,
                                                                            addons = sel.selectedAddons,
                                                                            quantity = sel.quantity,
                                                                            notes = sel.notes
                                                                        )
                                                                    }
                                                                    menuViewModel.clearSummary()
                                                                    activeOrderTable = table
                                                                    currentTab = "ORDER_TAKING"
                                                                }
                                                            }
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // If screen lock is triggered, overlay the PinLockScreen
                            if (lockState.isLocked) {
                                PinLockScreen(
                                    profile = state.profile,
                                    lockState = lockState,
                                    onPinEntered = { pin ->
                                        sessionManager.lockManager.submitPin(pin)
                                    },
                                    onSignOut = {
                                        handleSignOut()
                                    }
                                )
                            }
                        }
                    }
                }
    }

    private fun handleSignOut() {
        lifecycleScope.launch {
            try {
                val db = WaiterDatabaseProvider.getDatabase(applicationContext)
                db.tableDao().clearAll()
                db.menuDao().clearAll()
                db.orderDao().clearAllCartItems()
                db.orderDao().clearAllSubmissions()
                db.billingDao().clearAll()
                db.alertDao().clearAll()
            } catch (_: Exception) {}
            sessionManager.logout()
        }
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        sessionManager.lockManager.recordUserInteraction()
    }
}
