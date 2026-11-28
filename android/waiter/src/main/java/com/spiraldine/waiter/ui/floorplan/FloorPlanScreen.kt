package com.spiraldine.waiter.ui.floorplan

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestaurantMenu
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WifiOff
import com.spiraldine.waiter.ui.theme.SuccessGreen
import com.spiraldine.waiter.ui.theme.TextMuted
import com.spiraldine.waiter.ui.theme.WarningAmber
import com.spiraldine.waiter.ui.theme.WarningAmberLight
import com.spiraldine.waiter.util.NetworkStatus
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Snackbar
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.window.Dialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.waiter.data.model.TableStatus
import com.spiraldine.waiter.data.model.WaiterTable
import com.spiraldine.waiter.data.model.WaiterUserProfile
import com.spiraldine.waiter.ui.theme.BackgroundLight
import com.spiraldine.waiter.ui.theme.ErrorRed
import com.spiraldine.waiter.ui.theme.ErrorRedLight
import com.spiraldine.waiter.ui.theme.TextMuted
import com.spiraldine.waiter.ui.theme.TextPrimary
import com.spiraldine.waiter.ui.theme.TextSecondary
import com.spiraldine.waiter.ui.theme.WaiterNavy
import com.spiraldine.waiter.ui.theme.WaiterTeal
import com.spiraldine.waiter.ui.theme.WarningAmber
import com.spiraldine.waiter.ui.theme.WarningAmberLight

/**
 * Main Dining Floor Plan Screen for SpiralDine Waiter.
 *
 * Implements Phase 2.2 specifications:
 * 1. Responsive table grid across phone and tablet form factors.
 * 2. Floor and Section navigation filters.
 * 3. Offline cache preservation and non-blocking status banners.
 * 4. Read-only table details drawer (zero mutation clicks).
 * 5. Complete exclusion of customer PII and live order financial amounts.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FloorPlanScreen(
    profile: WaiterUserProfile,
    viewModel: FloorPlanViewModel,
    onLockNow: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
    isVerificationDegraded: Boolean = false,
    degradationReason: String? = null,
    onNavigateToMenu: (() -> Unit)? = null,
    onNavigateToAlerts: (() -> Unit)? = null,
    onNavigateToShift: (() -> Unit)? = null,
    onTakeOrderClick: ((WaiterTable) -> Unit)? = null,
    onBillAndPayClick: ((WaiterTable) -> Unit)? = null,
    isMuted: Boolean = false,
    onToggleMute: (() -> Unit)? = null,
    isHapticsEnabled: Boolean = true,
    onToggleHaptics: (() -> Unit)? = null,
    networkStatus: NetworkStatus = NetworkStatus.ONLINE,
    isKioskActive: Boolean = false,
    onToggleKiosk: (() -> Unit)? = null
) {
    val uiState by viewModel.uiState.collectAsState()
    val mutationState by viewModel.mutationState.collectAsState()
    var selectedTableForDetails by remember { mutableStateOf<WaiterTable?>(null) }
    var tableToOccupy by remember { mutableStateOf<WaiterTable?>(null) }
    var tableToRelease by remember { mutableStateOf<WaiterTable?>(null) }
    var tableToTransfer by remember { mutableStateOf<WaiterTable?>(null) }
    var tableToAssign by remember { mutableStateOf<WaiterTable?>(null) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            FloorPlanTopAppBar(
                restaurantName = profile.restaurantName ?: "SpiralDine",
                branchId = profile.branchId ?: viewModel.branchId,
                staffName = profile.displayName ?: profile.email ?: "Staff",
                isRefreshing = (uiState as? FloorPlanUiState.Success)?.isRefreshing == true,
                onRefresh = { viewModel.refresh() },
                onLockNow = onLockNow,
                onSignOut = onSignOut,
                onNavigateToMenu = onNavigateToMenu,
                onNavigateToAlerts = onNavigateToAlerts,
                onNavigateToShift = onNavigateToShift,
                isMuted = isMuted,
                onToggleMute = onToggleMute,
                isHapticsEnabled = isHapticsEnabled,
                onToggleHaptics = onToggleHaptics,
                networkStatus = networkStatus,
                isKioskActive = isKioskActive,
                onToggleKiosk = onToggleKiosk
            )
        },
        containerColor = BackgroundLight
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // Sticky Offline Mode Banner
            if (networkStatus == NetworkStatus.OFFLINE) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(WarningAmberLight)
                        .padding(vertical = 6.dp, horizontal = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.CloudOff,
                            contentDescription = null,
                            tint = WarningAmber,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Offline Mode — Operating from local cache. Will sync automatically when reconnected.",
                            color = WarningAmber,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f)
            ) {
            when (val state = uiState) {
                is FloorPlanUiState.Loading -> {
                    LoadingView()
                }

                is FloorPlanUiState.Empty -> {
                    EmptyFloorPlanView(
                        message = state.message,
                        isOffline = state.isOffline,
                        onRetry = { viewModel.refresh() }
                    )
                }

                is FloorPlanUiState.Error -> {
                    ErrorFloorPlanView(
                        message = state.message,
                        onRetry = { viewModel.refresh() }
                    )
                }

                is FloorPlanUiState.Success -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        // Profile Verification Degraded Banner
                        AnimatedVisibility(
                            visible = isVerificationDegraded,
                            enter = fadeIn(),
                            exit = fadeOut()
                        ) {
                            SessionDegradedBanner(
                                reason = degradationReason
                                    ?: "Live profile verification unavailable (offline/network). Operational actions locked."
                            )
                        }

                        // Offline Notice Banner
                        AnimatedVisibility(
                            visible = state.isOffline,
                            enter = fadeIn(),
                            exit = fadeOut()
                        ) {
                            OfflineBanner()
                        }

                        // Synchronization Error Banner (Non-blocking)
                        AnimatedVisibility(
                            visible = state.syncError != null,
                            enter = fadeIn(),
                            exit = fadeOut()
                        ) {
                            SyncErrorBanner(
                                errorMessage = state.syncError ?: "",
                                onRetry = { viewModel.refresh() },
                                onDismiss = { viewModel.clearSyncError() }
                            )
                        }

                        // Floor Selector
                        FloorSelector(
                            floors = state.floors,
                            selectedFloor = state.selectedFloor,
                            tableCountPerFloor = state.tableCountPerFloor,
                            onFloorSelected = { floor -> viewModel.selectFloor(floor) }
                        )

                        // Section Tabs
                        FloorSectionTabs(
                            sections = state.sections,
                            selectedSection = state.selectedSection,
                            onSectionSelected = { section -> viewModel.selectSection(section) }
                        )

                        // Table Summary Bar
                        TableSummaryBar(
                            tables = state.displayedTables,
                            lastSyncedAt = state.lastSyncedAt
                        )

                        // Responsive Table Grid
                        if (state.displayedTables.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "No tables found in ${state.selectedSection} on ${state.selectedFloor}.",
                                    color = TextSecondary,
                                    fontSize = 14.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(minSize = 160.dp),
                                contentPadding = PaddingValues(16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(
                                    items = state.displayedTables,
                                    key = { it.id }
                                ) { table ->
                                    TableCard(
                                        table = table,
                                        onClick = { selectedTableForDetails = table }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Table Details Bottom Sheet with Operational Actions
            if (selectedTableForDetails != null) {
                TableDetailsBottomSheet(
                    table = selectedTableForDetails,
                    sheetState = sheetState,
                    onDismiss = { selectedTableForDetails = null },
                    profile = profile,
                    isVerificationDegraded = isVerificationDegraded,
                    onClaimClick = { table ->
                        viewModel.claimTable(table)
                        selectedTableForDetails = null
                    },
                    onOccupyClick = { table ->
                        tableToOccupy = table
                        selectedTableForDetails = null
                    },
                    onReleaseClick = { table ->
                        tableToRelease = table
                        selectedTableForDetails = null
                    },
                    onTransferClick = { table ->
                        tableToTransfer = table
                        selectedTableForDetails = null
                    },
                    onAssignClick = { table ->
                        tableToAssign = table
                        selectedTableForDetails = null
                    },
                    onStartCleaningClick = { table ->
                        viewModel.startCleaning(table)
                        selectedTableForDetails = null
                    },
                    onMarkAvailableClick = { table ->
                        viewModel.markAvailable(table)
                        selectedTableForDetails = null
                    },
                    onTakeOrderClick = { table ->
                        selectedTableForDetails = null
                        onTakeOrderClick?.invoke(table)
                    },
                    onBillAndPayClick = { table ->
                        selectedTableForDetails = null
                        onBillAndPayClick?.invoke(table)
                    }
                )
            }

            // Occupy / Seating Dialog
            if (tableToOccupy != null) {
                OccupyTableDialog(
                    table = tableToOccupy!!,
                    onDismiss = { tableToOccupy = null },
                    onConfirm = { count, name, notes, override ->
                        viewModel.occupyTable(
                            table = tableToOccupy!!,
                            guestsCount = count,
                            customerName = name,
                            notes = notes,
                            managerOverride = override
                        )
                        tableToOccupy = null
                    }
                )
            }

            // Release Table Dialog
            if (tableToRelease != null) {
                ReleaseTableDialog(
                    table = tableToRelease!!,
                    onDismiss = { tableToRelease = null },
                    onConfirm = { reason ->
                        viewModel.releaseTable(tableToRelease!!, reason)
                        tableToRelease = null
                    }
                )
            }

            // Transfer Table Dialog
            if (tableToTransfer != null) {
                TransferTableDialog(
                    table = tableToTransfer!!,
                    onDismiss = { tableToTransfer = null },
                    onConfirm = { destId, destName, reason ->
                        viewModel.transferTable(tableToTransfer!!, destId, destName, reason)
                        tableToTransfer = null
                    }
                )
            }

            // Assign Staff Dialog
            if (tableToAssign != null) {
                AssignWaiterDialog(
                    table = tableToAssign!!,
                    onDismiss = { tableToAssign = null },
                    onConfirm = { targetId, targetName ->
                        viewModel.assignWaiter(tableToAssign!!, targetId, targetName)
                        tableToAssign = null
                    }
                )
            }

            // Mutation Progress Overlay
            if (mutationState is MutationState.InProgress) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.25f)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = WaiterTeal)
                }
            }

            // Mutation Error Dialog
            if (mutationState is MutationState.Error) {
                val err = mutationState as MutationState.Error
                AlertDialog(
                    onDismissRequest = { viewModel.clearMutationState() },
                    title = { Text("Mutation Error (${err.code})", fontWeight = FontWeight.Bold) },
                    text = { Text(err.message) },
                    confirmButton = {
                        if (err.canRetry) {
                            Button(
                                onClick = { viewModel.retryLastMutation() },
                                colors = ButtonDefaults.buttonColors(containerColor = WaiterTeal)
                            ) {
                                Text("Retry", color = Color.White)
                            }
                        } else {
                            Button(
                                onClick = { viewModel.clearMutationState() },
                                colors = ButtonDefaults.buttonColors(containerColor = WaiterNavy)
                            ) {
                                Text("OK", color = Color.White)
                            }
                        }
                    },
                    dismissButton = if (err.canRetry) {
                        {
                            TextButton(onClick = { viewModel.clearMutationState() }) {
                                Text("Dismiss", color = TextSecondary)
                            }
                        }
                    } else null
                )
            }
        }
    }
}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FloorPlanTopAppBar(
    restaurantName: String,
    branchId: String,
    staffName: String,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onLockNow: () -> Unit,
    onSignOut: () -> Unit,
    onNavigateToMenu: (() -> Unit)? = null,
    onNavigateToAlerts: (() -> Unit)? = null,
    onNavigateToShift: (() -> Unit)? = null,
    isMuted: Boolean = false,
    onToggleMute: (() -> Unit)? = null,
    isHapticsEnabled: Boolean = true,
    onToggleHaptics: (() -> Unit)? = null,
    networkStatus: NetworkStatus = NetworkStatus.ONLINE,
    isKioskActive: Boolean = false,
    onToggleKiosk: (() -> Unit)? = null
) {
    TopAppBar(
        title = {
            Column {
                Text(
                    text = restaurantName,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Branch: $branchId • $staffName",
                    fontSize = 11.sp,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        actions = {
            // Refresh Button
            IconButton(
                onClick = onRefresh,
                enabled = !isRefreshing,
                modifier = Modifier.semantics {
                    contentDescription = if (isRefreshing) "Refreshing floor plan" else "Refresh floor plan"
                }
            ) {
                if (isRefreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = WaiterTeal
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh",
                        tint = TextPrimary
                    )
                }
            }

            // Menu Browsing Navigation Button
            onNavigateToMenu?.let {
                IconButton(onClick = it) {
                    Icon(
                        imageVector = Icons.Default.RestaurantMenu,
                        contentDescription = "Browse Menu",
                        tint = WaiterNavy
                    )
                }
            }

            // Service Alerts Navigation Button
            onNavigateToAlerts?.let {
                IconButton(onClick = it) {
                    Icon(
                        imageVector = Icons.Default.Notifications,
                        contentDescription = "Service Requests Hub",
                        tint = WaiterNavy
                    )
                }
            }

            // Shift Management Navigation Button
            onNavigateToShift?.let {
                IconButton(onClick = it) {
                    Icon(
                        imageVector = Icons.Default.Schedule,
                        contentDescription = "Shift Management",
                        tint = WaiterNavy
                    )
                }
            }

            // Audio Mute Toggle Button
            onToggleMute?.let {
                IconButton(onClick = it) {
                    Icon(
                        imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = if (isMuted) "Unmute Audio" else "Mute Audio",
                        tint = if (isMuted) WarningAmber else WaiterNavy
                    )
                }
            }

            // Haptics Toggle Button
            onToggleHaptics?.let {
                IconButton(onClick = it) {
                    Icon(
                        imageVector = Icons.Default.Vibration,
                        contentDescription = if (isHapticsEnabled) "Disable Haptics" else "Enable Haptics",
                        tint = if (isHapticsEnabled) WaiterTeal else TextMuted
                    )
                }
            }

            // Kiosk / Fullscreen Pinning Toggle
            onToggleKiosk?.let {
                IconButton(onClick = it) {
                    Icon(
                        imageVector = if (isKioskActive) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                        contentDescription = if (isKioskActive) "Exit Kiosk Mode" else "Enter Kiosk Mode",
                        tint = if (isKioskActive) SuccessGreen else WaiterNavy
                    )
                }
            }

            // PIN Lock Shortcut
            IconButton(
                onClick = onLockNow,
                modifier = Modifier.semantics { contentDescription = "Lock application" }
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = "Lock",
                    tint = TextPrimary
                )
            }

            // Sign Out
            IconButton(
                onClick = onSignOut,
                modifier = Modifier.semantics { contentDescription = "Sign out" }
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Logout,
                    contentDescription = "Sign Out",
                    tint = TextSecondary
                )
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    )
}

@Composable
private fun TableSummaryBar(
    tables: List<WaiterTable>,
    lastSyncedAt: Long?,
    modifier: Modifier = Modifier
) {
    val availableCount = tables.count { it.status == TableStatus.AVAILABLE }
    val occupiedCount = tables.count { it.status == TableStatus.OCCUPIED }
    val cleaningCount = tables.count { it.status == TableStatus.CLEANING }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "${tables.size} tables ($availableCount avail • $occupiedCount busy • $cleaningCount cln)",
            fontSize = 11.sp,
            color = TextSecondary,
            fontWeight = FontWeight.Medium
        )

        if (lastSyncedAt != null) {
            val syncFormatted = formatSyncTime(lastSyncedAt)
            Text(
                text = "Synced $syncFormatted",
                fontSize = 10.sp,
                color = TextMuted
            )
        }
    }
}

@Composable
private fun SessionDegradedBanner(reason: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(WarningAmberLight)
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.CloudOff,
                contentDescription = null,
                tint = WarningAmber,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = reason,
                color = WarningAmber,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun OfflineBanner() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(WarningAmberLight)
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .semantics { contentDescription = "Offline mode notice: viewing cached tables" }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Default.CloudOff,
                contentDescription = null,
                tint = WarningAmber,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Working Offline — Showing cached tables. Changes will sync when reconnected.",
                color = WarningAmber,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun SyncErrorBanner(
    errorMessage: String,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(ErrorRedLight)
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = ErrorRed,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Sync failed: $errorMessage",
                    color = ErrorRed,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row {
                TextButton(onClick = onRetry) {
                    Text("Retry", fontSize = 11.sp, color = ErrorRed, fontWeight = FontWeight.Bold)
                }
                TextButton(onClick = onDismiss) {
                    Text("Dismiss", fontSize = 11.sp, color = TextSecondary)
                }
            }
        }
    }
}

@Composable
private fun LoadingView() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = WaiterTeal)
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "Loading dining floor plan...",
                color = TextSecondary,
                fontSize = 14.sp
            )
        }
    }
}

@Composable
private fun EmptyFloorPlanView(
    message: String,
    isOffline: Boolean,
    onRetry: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = if (isOffline) Icons.Default.WifiOff else Icons.Default.Refresh,
                contentDescription = null,
                tint = TextMuted,
                modifier = Modifier.size(48.dp)
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = message,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = TextPrimary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onRetry,
                colors = ButtonDefaults.buttonColors(containerColor = WaiterNavy)
            ) {
                Text("Refresh Floor Plan", color = Color.White)
            }
        }
    }
}

@Composable
private fun ErrorFloorPlanView(
    message: String,
    onRetry: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = ErrorRed,
                modifier = Modifier.size(48.dp)
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "Failed to load floor plan",
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = message,
                fontSize = 13.sp,
                color = TextSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = onRetry,
                colors = ButtonDefaults.buttonColors(containerColor = WaiterNavy)
            ) {
                Text("Retry", color = Color.White)
            }
        }
    }
}

private fun formatSyncTime(timestamp: Long): String {
    val diff = System.currentTimeMillis() - timestamp
    if (diff < 0) return "just now"
    val seconds = diff / 1000
    return when {
        seconds < 30 -> "just now"
        seconds < 60 -> "${seconds}s ago"
        else -> {
            val minutes = seconds / 60
            "${minutes}m ago"
        }
    }
}

@Composable
private fun OccupyTableDialog(
    table: WaiterTable,
    onDismiss: () -> Unit,
    onConfirm: (guestsCount: Int, customerName: String?, notes: String?, managerOverride: Boolean) -> Unit
) {
    var guestsText by remember { mutableStateOf("2") }
    var customerName by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    val guestsCount = guestsText.toIntOrNull() ?: 0
    val exceedsCapacity = table.seatingCapacity > 0 && guestsCount > table.seatingCapacity

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Seat Guests — ${table.tableNumber}", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Table capacity: ${if (table.isCapacityUnverified) "Unverified" else "${table.seatingCapacity} seats"}",
                    fontSize = 12.sp,
                    color = TextSecondary
                )
                OutlinedTextField(
                    value = guestsText,
                    onValueChange = { guestsText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Number of Guests") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                    isError = guestsCount <= 0
                )
                if (exceedsCapacity) {
                    Text(
                        text = "Party exceeds table capacity (${table.seatingCapacity}). Requires manager override.",
                        color = ErrorRed,
                        fontSize = 11.sp
                    )
                }
                OutlinedTextField(
                    value = customerName,
                    onValueChange = { customerName = it },
                    label = { Text("Customer Name (Optional)") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (Optional)") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (guestsCount > 0) {
                        onConfirm(
                            guestsCount,
                            customerName.ifBlank { null },
                            notes.ifBlank { null },
                            exceedsCapacity
                        )
                    }
                },
                enabled = guestsCount > 0,
                colors = ButtonDefaults.buttonColors(containerColor = WaiterNavy)
            ) {
                Text("Confirm Seating", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextSecondary)
            }
        }
    )
}

@Composable
private fun ReleaseTableDialog(
    table: WaiterTable,
    onDismiss: () -> Unit,
    onConfirm: (reason: String?) -> Unit
) {
    var reason by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Release Table — ${table.tableNumber}", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Release this table back to Available? All active orders must be settled and closed.",
                    fontSize = 13.sp,
                    color = TextSecondary
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Release Reason (Optional)") },
                    placeholder = { Text("e.g. Guests departed") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(reason.ifBlank { null }) },
                colors = ButtonDefaults.buttonColors(containerColor = WaiterNavy)
            ) {
                Text("Release Table", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextSecondary)
            }
        }
    )
}

@Composable
private fun TransferTableDialog(
    table: WaiterTable,
    onDismiss: () -> Unit,
    onConfirm: (destinationWaiterId: String, destinationWaiterName: String?, transferReason: String?) -> Unit
) {
    var waiterId by remember { mutableStateOf("") }
    var waiterName by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Transfer Table — ${table.tableNumber}", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Transfer this table and its active order to another staff member.",
                    fontSize = 13.sp,
                    color = TextSecondary
                )
                OutlinedTextField(
                    value = waiterId,
                    onValueChange = { waiterId = it },
                    label = { Text("Staff UID *") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = waiterName,
                    onValueChange = { waiterName = it },
                    label = { Text("Staff Name (Optional)") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Reason (Optional)") },
                    placeholder = { Text("e.g. Shift handover") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (waiterId.isNotBlank()) {
                        onConfirm(waiterId.trim(), waiterName.ifBlank { null }, reason.ifBlank { null })
                    }
                },
                enabled = waiterId.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = WaiterNavy)
            ) {
                Text("Transfer Table", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextSecondary)
            }
        }
    )
}

@Composable
private fun AssignWaiterDialog(
    table: WaiterTable,
    onDismiss: () -> Unit,
    onConfirm: (targetWaiterId: String, targetWaiterName: String?) -> Unit
) {
    var waiterId by remember { mutableStateOf("") }
    var waiterName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Assign Staff — ${table.tableNumber}", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Manager / Captain action: Assign dedicated staff to table ${table.tableNumber}.",
                    fontSize = 13.sp,
                    color = TextSecondary
                )
                OutlinedTextField(
                    value = waiterId,
                    onValueChange = { waiterId = it },
                    label = { Text("Target Staff UID *") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = waiterName,
                    onValueChange = { waiterName = it },
                    label = { Text("Target Staff Name (Optional)") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (waiterId.isNotBlank()) {
                        onConfirm(waiterId.trim(), waiterName.ifBlank { null })
                    }
                },
                enabled = waiterId.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = WaiterNavy)
            ) {
                Text("Assign Staff", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextSecondary)
            }
        }
    )
}
