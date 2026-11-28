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
import com.spiraldine.waiter.data.datasource.WaiterOrderLocalDataSource
import com.spiraldine.waiter.data.datasource.WaiterServiceLocalDataSource
import com.spiraldine.waiter.data.datasource.WaiterShiftLocalDataSource
import com.spiraldine.waiter.data.datasource.WaiterTableLocalDataSource
import com.spiraldine.waiter.data.local.db.WaiterDatabaseProvider
import com.spiraldine.waiter.data.model.SessionState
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
import com.spiraldine.waiter.ui.common.UnauthorizedScreen
import com.spiraldine.waiter.ui.floorplan.FloorPlanScreen
import com.spiraldine.waiter.ui.floorplan.FloorPlanViewModel
import com.spiraldine.waiter.ui.menu.MenuBrowsingScreen
import com.spiraldine.waiter.ui.menu.MenuBrowsingViewModel
import com.spiraldine.waiter.ui.order.OrderTakingScreen
import com.spiraldine.waiter.ui.order.OrderTakingViewModel
import com.spiraldine.waiter.ui.pin.PinLockScreen
import com.spiraldine.waiter.ui.service.ServiceAlertsHubScreen
import com.spiraldine.waiter.ui.service.ServiceAlertsViewModel
import com.spiraldine.waiter.ui.shift.ShiftManagementScreen
import com.spiraldine.waiter.ui.shift.ShiftViewModel
import com.spiraldine.waiter.ui.theme.SpiralDineWaiterTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val sessionManager = SessionManager()
    private var loginErrorMessage by mutableStateOf<String?>(null)
    private var isAuthenticating by mutableStateOf(false)

    private var soundManager: WaiterSoundManager? = null
    private var hapticManager: WaiterHapticManager? = null
    private var networkMonitor: NetworkConnectivityMonitor? = null

    private fun applyImmersiveMode() {
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insetsController.hide(WindowInsetsCompat.Type.systemBars())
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

        // Mandatory Frame-0 FLAG_SECURE protection against screen recording & task switcher leak
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )

        // Terminal screen retention & fullscreen immersive mode for handheld operations
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        applyImmersiveMode()

        // Initialize audio, haptics, and connectivity services
        soundManager = WaiterSoundManager(applicationContext)
        hapticManager = WaiterHapticManager(applicationContext)
        networkMonitor = NetworkConnectivityMonitor(applicationContext)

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

        setContent {
            SpiralDineWaiterTheme {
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
                                        val result = sessionManager.loginWithEmail(email, pass)
                                        isAuthenticating = false
                                        if (result.isFailure) {
                                            loginErrorMessage = result.exceptionOrNull()?.message ?: "Login failed."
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

                                when (currentTab) {
                                    "FLOOR_PLAN" -> {
                                        val context = LocalContext.current
                                        val floorPlanViewModel = remember(state.profile.tenantId, branchId) {
                                            val db = WaiterDatabaseProvider.getDatabase(context)
                                            val localDataSource = WaiterTableLocalDataSource(db.tableDao())
                                            val repository = WaiterTableRepositoryImpl(localDataSource)
                                            FloorPlanViewModel(
                                                tenantId = state.profile.tenantId,
                                                branchId = branchId,
                                                repository = repository
                                            )
                                        }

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
                                            onNavigateToMenu = {
                                                currentTab = "MENU"
                                            },
                                            onNavigateToAlerts = {
                                                currentTab = "SERVICE_ALERTS"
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
                                            }
                                        )
                                    }

                                    "BILLING_PAYMENT" -> {
                                        val targetTable = activeBillingTable
                                        if (targetTable != null) {
                                            val context = LocalContext.current
                                            val billingViewModel = remember(state.profile.tenantId, branchId, targetTable.id) {
                                                val db = WaiterDatabaseProvider.getDatabase(context)
                                                val billingLocal = WaiterBillingLocalDataSource(db.billingDao())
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
                                            val context = LocalContext.current
                                            val orderTakingViewModel = remember(state.profile.tenantId, branchId, targetTable.id) {
                                                val db = WaiterDatabaseProvider.getDatabase(context)
                                                val menuRepo = WaiterMenuRepositoryImpl(db.menuDao())
                                                val orderLocalDataSource = WaiterOrderLocalDataSource(db.orderDao())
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
                                        val context = LocalContext.current
                                        val serviceViewModel = remember(state.profile.tenantId, branchId) {
                                            val db = WaiterDatabaseProvider.getDatabase(context)
                                            val localDataSource = WaiterServiceLocalDataSource(db.alertDao())
                                            val repository = WaiterServiceRepositoryImpl(localDataSource)
                                            ServiceAlertsViewModel(
                                                tenantId = state.profile.tenantId,
                                                branchId = branchId,
                                                repository = repository
                                            )
                                        }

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
                                            hapticManager = hptManager
                                        )
                                    }

                                    "SHIFT_MANAGEMENT" -> {
                                        val context = LocalContext.current
                                        val shiftViewModel = remember(state.profile.tenantId, branchId, state.profile.staffId) {
                                            val db = WaiterDatabaseProvider.getDatabase(context)
                                            val localDataSource = WaiterShiftLocalDataSource(db.shiftDao())
                                            val repository = WaiterShiftRepositoryImpl(localDataSource)
                                            val tableLocalDataSource = WaiterTableLocalDataSource(db.tableDao())
                                            val tableRepository = WaiterTableRepositoryImpl(tableLocalDataSource)
                                            ShiftViewModel(
                                                tenantId = state.profile.tenantId,
                                                branchId = branchId,
                                                staffId = state.profile.staffId,
                                                staffName = state.profile.displayName ?: state.profile.email ?: "Staff",
                                                shiftRepository = repository,
                                                tableRepository = tableRepository
                                            )
                                        }

                                        ShiftManagementScreen(
                                            profile = state.profile,
                                            viewModel = shiftViewModel,
                                            onBackToFloorPlan = {
                                                currentTab = "FLOOR_PLAN"
                                            },
                                            onLockNow = {
                                                sessionManager.lockManager.lockNow()
                                            }
                                        )
                                    }

                                    else -> {
                                        val context = LocalContext.current
                                        val menuViewModel = remember(state.profile.tenantId, branchId) {
                                            val db = WaiterDatabaseProvider.getDatabase(context)
                                            val repository = WaiterMenuRepositoryImpl(db.menuDao())
                                            MenuBrowsingViewModel(
                                                tenantId = state.profile.tenantId,
                                                branchId = branchId,
                                                repository = repository
                                            )
                                        }

                                        MenuBrowsingScreen(
                                            profile = state.profile,
                                            viewModel = menuViewModel,
                                            onNavigateToFloorPlan = {
                                                currentTab = "FLOOR_PLAN"
                                            },
                                            onLockNow = {
                                                sessionManager.lockManager.lockNow()
                                            },
                                            onSignOut = {
                                                handleSignOut()
                                            }
                                        )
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
