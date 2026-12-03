package com.spiraldine.kitchen.ui.kds

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.kitchen.data.model.KdsOrderWithItems
import com.spiraldine.kitchen.data.model.StaffProfile
import com.spiraldine.kitchen.data.repository.WalkInOrderItemInput
import com.spiraldine.kitchen.theme.*
import com.spiraldine.kitchen.ui.components.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun KitchenDashboardScreen(
    profile: StaffProfile,
    orders: List<KdsOrderWithItems>,
    listenerState: String,
    activeOrdersCount: Int,
    cachedOrdersCount: Int,
    pendingActionsCount: Int,
    lastSyncTimestamp: Long,
    lastError: String?,
    onUpdateItemStatus: (orderId: String, orderItemId: String, newStatus: String, expectedCurrentStatus: String?) -> Unit = { _, _, _, _ -> },
    onUpdateBulkItemStatus: (orderId: String, itemIds: List<String>, newStatus: String) -> Unit = { _, _, _ -> },
    onCreateWalkInOrder: ((tableNumber: String, diningOption: String, customerName: String?, notes: String?, items: List<WalkInOrderItemInput>) -> Unit)? = null,
    onReprintKot: ((orderId: String, station: String, reason: String?) -> Unit)? = null,
    onRetryFailedActions: suspend () -> Int,
    isMuted: Boolean = false,
    onToggleMute: (() -> Unit)? = null,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()

    var selectedStation by remember { mutableStateOf("ALL") }
    var selectedStatus by remember { mutableStateOf("ALL") }
    var currentViewMode by remember { mutableStateOf(KdsViewMode.GRID) }
    var selectedOrderForDetails by remember { mutableStateOf<KdsOrderWithItems?>(null) }
    var showDiagnosticsDialog by remember { mutableStateOf(false) }
    var showLogoutConfirmDialog by remember { mutableStateOf(false) }
    var showWalkInDialog by remember { mutableStateOf(false) }

    // Smooth clock ticker for elapsed waiting timer (ticks every 15 seconds)
    var currentTimeMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(15000L)
            currentTimeMs = System.currentTimeMillis()
        }
    }

    // Dynamic station item counts calculation
    val stationItemCounts = remember(orders) {
        val counts = mutableMapOf<String, Int>()
        orders.forEach { orderWithItems ->
            orderWithItems.items.forEach { item ->
                val st = item.station.uppercase()
                counts[st] = (counts[st] ?: 0) + item.count
            }
        }
        counts["ALL"] = orders.sumOf { it.items.sumOf { item -> item.count } }
        counts
    }

    // Dynamic status counts calculation
    val statusCounts = remember(orders, selectedStation) {
        val stationFiltered = orders.filter { it.matchesStation(selectedStation) }
        val counts = mutableMapOf<String, Int>()
        stationFiltered.forEach { orderWithItems ->
            val st = orderWithItems.status.uppercase()
            counts[st] = (counts[st] ?: 0) + 1
        }
        counts["ALL"] = stationFiltered.size
        counts
    }

    // Filter orders for display based on station AND status
    val filteredOrders = remember(orders, selectedStation, selectedStatus) {
        orders.filter { orderWithItems ->
            val matchesStation = orderWithItems.matchesStation(selectedStation)
            val matchesStatus = if (selectedStatus == "ALL") true else orderWithItems.status.equals(selectedStatus, ignoreCase = true)
            matchesStation && matchesStatus
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(KitchenDarkBackground)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 1. KDS Header
            KdsHeader(
                profile = profile,
                listenerState = listenerState,
                pendingActionsCount = pendingActionsCount,
                currentViewMode = currentViewMode,
                onToggleViewMode = { currentViewMode = it },
                onOpenWalkInOrder = if (onCreateWalkInOrder != null) { { showWalkInDialog = true } } else null,
                isMuted = isMuted,
                onToggleMute = onToggleMute,
                onOpenDiagnostics = { showDiagnosticsDialog = true },
                onLogout = {
                    if (pendingActionsCount > 0) {
                        showLogoutConfirmDialog = true
                    } else {
                        onLogout()
                    }
                }
            )

            // 2. Station Filter Bar
            Surface(
                color = KitchenDarkSurface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    StationFilterBar(
                        selectedStation = selectedStation,
                        stationItemCounts = stationItemCounts,
                        onSelectStation = { selectedStation = it }
                    )
                }
            }

            // 3. Status Tabs (only shown in Grid mode; Column mode inherently organizes by status)
            if (currentViewMode == KdsViewMode.GRID) {
                Surface(
                    color = KitchenDarkSurface.copy(alpha = 0.85f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        StatusFilterTabs(
                            selectedStatus = selectedStatus,
                            statusCounts = statusCounts,
                            onSelectStatus = { selectedStatus = it }
                        )
                    }
                }
            }

            // 4. Main KDS Board: Grid or Column View
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                when (currentViewMode) {
                    KdsViewMode.GRID -> {
                        KdsGridView(
                            orders = filteredOrders,
                            filterStation = selectedStation,
                            currentTimeMs = currentTimeMs,
                            onUpdateItemStatus = { orderId, orderItemId, newStatus, currentStatus ->
                                onUpdateItemStatus(orderId, orderItemId, newStatus, currentStatus)
                            },
                            onBulkUpdateStatus = { orderId, itemIds, newStatus ->
                                onUpdateBulkItemStatus(orderId, itemIds, newStatus)
                            },
                            onSelectOrder = { selectedOrderForDetails = it }
                        )
                    }
                    KdsViewMode.COLUMN -> {
                        // In Column view, filter by station, and let each column organize by status
                        val stationFiltered = orders.filter { it.matchesStation(selectedStation) }
                        KdsColumnView(
                            orders = stationFiltered,
                            filterStation = selectedStation,
                            currentTimeMs = currentTimeMs,
                            onUpdateItemStatus = { orderId, orderItemId, newStatus, currentStatus ->
                                onUpdateItemStatus(orderId, orderItemId, newStatus, currentStatus)
                            },
                            onBulkUpdateStatus = { orderId, itemIds, newStatus ->
                                onUpdateBulkItemStatus(orderId, itemIds, newStatus)
                            },
                            onSelectOrder = { selectedOrderForDetails = it }
                        )
                    }
                }
            }
        }

        // Order Details Modal Dialog
        val currentOrder = selectedOrderForDetails
        if (currentOrder != null) {
            OrderDetailsDialog(
                orderWithItems = currentOrder,
                currentTimeMs = currentTimeMs,
                onUpdateItemStatus = { orderId, orderItemId, newStatus, currentStatus ->
                    onUpdateItemStatus(orderId, orderItemId, newStatus, currentStatus)
                },
                onBulkUpdateStatus = { orderId, itemIds, newStatus ->
                    onUpdateBulkItemStatus(orderId, itemIds, newStatus)
                },
                onReprintKot = { orderId, station, reason ->
                    onReprintKot?.invoke(orderId, station, reason)
                },
                onDismiss = { selectedOrderForDetails = null }
            )
        }

        // Walk-In Order Creation Modal Dialog
        if (showWalkInDialog && onCreateWalkInOrder != null) {
            WalkInOrderDialog(
                onDismiss = { showWalkInDialog = false },
                onSubmitOrder = { tableNum, diningOpt, custName, notes, items ->
                    onCreateWalkInOrder(tableNum, diningOpt, custName, notes, items)
                    showWalkInDialog = false
                }
            )
        }

        // Diagnostics Dialog
        if (showDiagnosticsDialog) {
            DiagnosticsDialog(
                profile = profile,
                listenerState = listenerState,
                activeOrdersCount = activeOrdersCount,
                cachedOrdersCount = cachedOrdersCount,
                pendingActionsCount = pendingActionsCount,
                lastSyncTimestamp = lastSyncTimestamp,
                lastError = lastError,
                onRetryFailed = {
                    coroutineScope.launch {
                        onRetryFailedActions()
                    }
                },
                onDismiss = { showDiagnosticsDialog = false }
            )
        }

        // Logout Confirmation Dialog (Warning about unsynced actions)
        if (showLogoutConfirmDialog) {
            AlertDialog(
                onDismissRequest = { showLogoutConfirmDialog = false },
                title = { Text("Unsynced Actions Pending", fontWeight = FontWeight.Bold) },
                text = {
                    Text(
                        "You have $pendingActionsCount unsynced action(s) stored in your offline queue. If you log out now, pending actions will be preserved until your next login. Do you want to exit?"
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showLogoutConfirmDialog = false
                            onLogout()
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
                containerColor = KitchenDarkSurface,
                titleContentColor = TextLight,
                textContentColor = TextMuted
            )
        }
    }
}

@Composable
fun DiagnosticsDialog(
    profile: StaffProfile,
    listenerState: String,
    activeOrdersCount: Int,
    cachedOrdersCount: Int,
    pendingActionsCount: Int,
    lastSyncTimestamp: Long,
    lastError: String?,
    onRetryFailed: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("KDS Sync & Cache Diagnostics", fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Connection: $listenerState", color = if (listenerState == "CONNECTED") SuccessGreen else WarningAmber, fontWeight = FontWeight.Bold)
                Text("Restaurant: ${profile.restaurantName} (${profile.tenantId})", color = TextLight, fontSize = 13.sp)
                Text("Branch: ${profile.branchId}", color = TextLight, fontSize = 13.sp)
                Text("Active Orders: $activeOrdersCount | Cached in Room: $cachedOrdersCount", color = TextLight, fontSize = 13.sp)
                Text("Pending Offline Actions: $pendingActionsCount", color = if (pendingActionsCount > 0) WarningAmber else SuccessGreen, fontWeight = FontWeight.Bold)
                if (lastError != null) {
                    Text("Last Error: $lastError", color = ErrorRed, fontSize = 12.sp)
                }

                if (pendingActionsCount > 0) {
                    Button(
                        onClick = onRetryFailed,
                        colors = ButtonDefaults.buttonColors(containerColor = KitchenOrange),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.padding(top = 8.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Retry Pending Actions Now")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = KitchenOrange)
            }
        },
        containerColor = KitchenDarkSurface,
        titleContentColor = TextLight,
        textContentColor = TextMuted
    )
}
