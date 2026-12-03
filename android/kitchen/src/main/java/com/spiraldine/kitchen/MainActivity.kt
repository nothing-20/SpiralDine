package com.spiraldine.kitchen

import android.app.ActivityManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.spiraldine.kitchen.audio.KitchenSoundManager
import com.spiraldine.kitchen.data.auth.StaffAuthManager
import com.spiraldine.kitchen.data.local.KitchenDatabase
import com.spiraldine.kitchen.data.model.BranchInfo
import com.spiraldine.kitchen.data.model.StaffProfile
import com.spiraldine.kitchen.data.model.TenantResolutionState
import com.spiraldine.kitchen.data.repository.FirebaseConfig
import com.spiraldine.kitchen.data.repository.KitchenActionQueueManager
import com.spiraldine.kitchen.data.repository.KitchenApiClient
import com.spiraldine.kitchen.data.repository.KitchenRepository
import com.spiraldine.kitchen.data.repository.KitchenSyncManager
import com.spiraldine.kitchen.data.tenant.TenantResolutionManager
import com.spiraldine.kitchen.theme.KitchenDarkBackground
import com.spiraldine.kitchen.theme.SpiralDineKitchenTheme
import com.spiraldine.kitchen.ui.auth.StaffLoginScreen
import com.spiraldine.kitchen.ui.common.BranchSelectionScreen
import com.spiraldine.kitchen.ui.common.LoadingScreen
import com.spiraldine.kitchen.ui.common.UnauthorizedScreen
import com.spiraldine.kitchen.ui.kds.KitchenDashboardScreen
import com.spiraldine.kitchen.ui.navigation.KitchenNavDestination
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val authManager by lazy { StaffAuthManager() }
    private val tenantManager by lazy { TenantResolutionManager() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 1. Kitchen Terminal Requirement: Keep screen awake during restaurant operation
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // 2. Fullscreen Immersive Mode: Hide system status and navigation bars
        applyImmersiveMode()

        setContent {
            SpiralDineKitchenTheme(darkTheme = true) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = KitchenDarkBackground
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
        applyImmersiveMode()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyImmersiveMode()
        }
    }

    /**
     * Applies immersive fullscreen mode using WindowInsetsControllerCompat.
     * Hides system bars and requires swipe from edge to reveal transient bars.
     */
    private fun applyImmersiveMode() {
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insetsController.hide(WindowInsetsCompat.Type.systemBars())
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
    val soundManager = remember { KitchenSoundManager(context) }
    DisposableEffect(Unit) {
        onDispose {
            soundManager.release()
        }
    }

    val isMuted by soundManager.isMuted.collectAsState()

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
                    onUpdateItemStatus = { orderId, orderItemId, newStatus, currentStatus ->
                        coroutineScope.launch {
                            kitchenRepository.updateItemStatus(
                                tenantId = prof.tenantId,
                                branchId = prof.branchId,
                                orderId = orderId,
                                orderItemId = orderItemId,
                                newStatus = newStatus,
                                expectedCurrentStatus = currentStatus
                            )
                        }
                    },
                    onUpdateBulkItemStatus = { orderId, itemIds, newStatus ->
                        coroutineScope.launch {
                            kitchenRepository.updateBulkItemStatus(
                                tenantId = prof.tenantId,
                                branchId = prof.branchId,
                                orderId = orderId,
                                orderItemIds = itemIds,
                                newStatus = newStatus
                            )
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
                    onRetryFailedActions = {
                        kitchenRepository.retryFailedActions(prof.tenantId, prof.branchId)
                    },
                    onLogout = { performLogout() }
                )
            } else {
                performLogout()
            }
        }
    }
}
