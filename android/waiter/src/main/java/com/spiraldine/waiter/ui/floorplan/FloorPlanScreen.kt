package com.spiraldine.waiter.ui.floorplan

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.spiraldine.waiter.data.datasource.WaiterServiceRemoteDataSource
import com.spiraldine.waiter.data.model.LiveOrdersSnapshot
import com.spiraldine.waiter.data.model.ShiftStatus
import com.spiraldine.waiter.data.model.TableStatus
import com.spiraldine.waiter.data.model.WaiterServiceAlert
import com.spiraldine.waiter.data.model.WaiterShift
import com.spiraldine.waiter.data.model.WaiterTable
import com.spiraldine.waiter.data.model.WaiterUserProfile
import com.spiraldine.waiter.ui.theme.*
import com.spiraldine.waiter.util.NetworkStatus
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private enum class MatrixTableFilter {
    ALL, AVAILABLE, BROWSING, DINING, READY, CLEANING, MY_TABLES
}

/**
 * Web-Exact SpiralDine Waiter "Tables Matrix" Screen.
 * Combines Shift Greeting & Quick Controls, KPI Metrics Strip, Status Filter Pills,
 * and Interactive Table Cards with direct inline actions.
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
    onNavigateToLiveOrders: (() -> Unit)? = null,
    onNavigateToShift: (() -> Unit)? = null,
    onOpenDrawer: (() -> Unit)? = null,
    onTakeOrderClick: ((WaiterTable) -> Unit)? = null,
    onBillAndPayClick: ((WaiterTable) -> Unit)? = null,
    isMuted: Boolean = false,
    onToggleMute: (() -> Unit)? = null,
    isHapticsEnabled: Boolean = true,
    onToggleHaptics: (() -> Unit)? = null,
    networkStatus: NetworkStatus = NetworkStatus.ONLINE,
    isKioskActive: Boolean = false,
    onToggleKiosk: (() -> Unit)? = null,
    pickupAlerts: List<WaiterServiceAlert> = emptyList(),
    assistanceAlerts: List<WaiterServiceAlert> = emptyList(),
    totalPendingAlertsCount: Int = 0,
    isServingOrderId: String? = null,
    onServeOrderClick: ((WaiterServiceAlert) -> Unit)? = null,
    liveOrdersSnapshot: LiveOrdersSnapshot = LiveOrdersSnapshot(),
    activeShift: WaiterShift? = null,
    isShiftActionInProgress: Boolean = false,
    onClockInClick: (() -> Unit)? = null,
    onStartBreakClick: (() -> Unit)? = null,
    onEndBreakClick: (() -> Unit)? = null,
    onEndShiftClick: (() -> Unit)? = null,
    showTopBar: Boolean = true
) {
    val uiState by viewModel.uiState.collectAsState()
    val mutationState by viewModel.mutationState.collectAsState()
    var selectedTableForDetails by remember { mutableStateOf<WaiterTable?>(null) }
    var tableToOccupy by remember { mutableStateOf<WaiterTable?>(null) }
    var tableToRelease by remember { mutableStateOf<WaiterTable?>(null) }
    var tableToTransfer by remember { mutableStateOf<WaiterTable?>(null) }
    var tableToAssign by remember { mutableStateOf<WaiterTable?>(null) }
    var matrixFilter by remember { mutableStateOf(MatrixTableFilter.ALL) }
    var tableSearchQuery by remember { mutableStateOf("") }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            if (showTopBar) {
                FloorPlanTopAppBar(
                    restaurantName = profile.restaurantName ?: "SpiralDine",
                    branchId = profile.branchId ?: viewModel.branchId,
                    staffName = profile.displayName ?: profile.email ?: "Staff",
                    isRefreshing = (uiState as? FloorPlanUiState.Success)?.isRefreshing == true,
                    onRefresh = { viewModel.refresh() },
                    onLockNow = onLockNow,
                    onSignOut = onSignOut,
                    onOpenDrawer = onOpenDrawer,
                    onNavigateToMenu = onNavigateToMenu,
                    onNavigateToAlerts = onNavigateToAlerts,
                    onNavigateToShift = onNavigateToShift,
                    isMuted = isMuted,
                    onToggleMute = onToggleMute,
                    isHapticsEnabled = isHapticsEnabled,
                    onToggleHaptics = onToggleHaptics,
                    networkStatus = networkStatus,
                    isKioskActive = isKioskActive,
                    onToggleKiosk = onToggleKiosk,
                    totalPendingAlertsCount = totalPendingAlertsCount
                )
            }
        },
        containerColor = WarmCanvas
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            if (networkStatus == NetworkStatus.OFFLINE) {
                OfflineBanner()
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f)
            ) {
                when (val state = uiState) {
                    is FloorPlanUiState.Loading -> LoadingView()

                    is FloorPlanUiState.Empty -> EmptyFloorPlanView(
                        message = state.message,
                        isOffline = state.isOffline,
                        onRetry = { viewModel.refresh() }
                    )

                    is FloorPlanUiState.Error -> ErrorFloorPlanView(
                        message = state.message,
                        onRetry = { viewModel.refresh() }
                    )

                    is FloorPlanUiState.Success -> {
                        val allFloorTables = state.displayedTables
                        val availableCount = allFloorTables.count { tbl ->
                            val orders = liveOrdersSnapshot.ordersForTable(tbl)
                            tbl.status == TableStatus.AVAILABLE && orders.isEmpty()
                        }
                        val browsingCount = allFloorTables.count { tbl ->
                            tbl.rawStatusString.equals("browsing", ignoreCase = true)
                        }
                        val diningCount = allFloorTables.count { tbl ->
                            val orders = liveOrdersSnapshot.ordersForTable(tbl)
                            tbl.status == TableStatus.OCCUPIED || orders.isNotEmpty()
                        }
                        val readyTablesCount = allFloorTables.count { tbl ->
                            val readyAlert = findReadyAlertForTable(tbl, pickupAlerts)
                            val orders = liveOrdersSnapshot.ordersForTable(tbl)
                            readyAlert != null || orders.any { it.isReadyForPickup }
                        }
                        val cleaningCount = allFloorTables.count { it.status == TableStatus.CLEANING }
                        val myTablesCount = allFloorTables.count { tbl ->
                            tbl.assignedWaiterId == profile.staffId ||
                                (!profile.displayName.isNullOrBlank() &&
                                    tbl.assignedWaiterName.equals(profile.displayName, ignoreCase = true))
                        }

                        val filteredMatrixTables = remember(
                            allFloorTables,
                            matrixFilter,
                            tableSearchQuery,
                            liveOrdersSnapshot,
                            pickupAlerts
                        ) {
                            allFloorTables.filter { tbl ->
                                val orders = liveOrdersSnapshot.ordersForTable(tbl)
                                val readyAlert = findReadyAlertForTable(tbl, pickupAlerts)
                                val hasReady = readyAlert != null || orders.any { it.isReadyForPickup }

                                val matchesFilter = when (matrixFilter) {
                                    MatrixTableFilter.ALL -> true
                                    MatrixTableFilter.AVAILABLE -> tbl.status == TableStatus.AVAILABLE && orders.isEmpty()
                                    MatrixTableFilter.BROWSING -> tbl.rawStatusString.equals("browsing", ignoreCase = true)
                                    MatrixTableFilter.DINING -> tbl.status == TableStatus.OCCUPIED || orders.isNotEmpty()
                                    MatrixTableFilter.READY -> hasReady
                                    MatrixTableFilter.CLEANING -> tbl.status == TableStatus.CLEANING
                                    MatrixTableFilter.MY_TABLES -> tbl.assignedWaiterId == profile.staffId ||
                                        (!profile.displayName.isNullOrBlank() &&
                                            tbl.assignedWaiterName.equals(profile.displayName, ignoreCase = true))
                                }

                                val q = tableSearchQuery.trim()
                                val matchesSearch = q.isEmpty() ||
                                    tbl.tableNumber.contains(q, ignoreCase = true) ||
                                    tbl.section.contains(q, ignoreCase = true) ||
                                    tbl.floor.contains(q, ignoreCase = true)

                                matchesFilter && matchesSearch
                            }
                        }

                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 260.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            // 1. Degraded / Sync Warning Banners
                            if (isVerificationDegraded || state.isOffline || state.syncError != null) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        if (isVerificationDegraded) {
                                            SessionDegradedBanner(
                                                reason = degradationReason
                                                    ?: "Live profile verification unavailable. Operational actions locked."
                                            )
                                        }
                                        if (state.isOffline) {
                                            OfflineBanner()
                                        }
                                        if (state.syncError != null) {
                                            SyncErrorBanner(
                                                errorMessage = state.syncError,
                                                onRetry = { viewModel.refresh() },
                                                onDismiss = { viewModel.clearSyncError() }
                                            )
                                        }
                                    }
                                }
                            }

                            // 2. Greeting & Shift Quick Control Header Card
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                ShiftGreetingHeroCard(
                                    profile = profile,
                                    branchId = viewModel.branchId,
                                    activeShift = activeShift,
                                    isActionInProgress = isShiftActionInProgress,
                                    onClockInClick = onClockInClick,
                                    onStartBreakClick = onStartBreakClick,
                                    onEndBreakClick = onEndBreakClick,
                                    onEndShiftClick = onEndShiftClick ?: onNavigateToShift
                                )
                            }

                            // 3. KPI Overview Strip (6 Horizontal Metric Cards)
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                KpiMetricsCarousel(
                                    seatedCount = diningCount,
                                    totalTables = allFloorTables.size,
                                    activeAlertsCount = totalPendingAlertsCount,
                                    readyCount = pickupAlerts.size.coerceAtLeast(liveOrdersSnapshot.readyOrdersCount),
                                    deliveredCount = liveOrdersSnapshot.deliveredTodayCount,
                                    pendingBillsCount = liveOrdersSnapshot.pendingBillsCount,
                                    pendingBillsTotal = liveOrdersSnapshot.pendingBillsTotalRupees,
                                    activeOrdersCount = liveOrdersSnapshot.activeOrders.size,
                                    onAlertsClick = { onNavigateToAlerts?.invoke() },
                                    onReadyClick = {
                                        matrixFilter = if (matrixFilter == MatrixTableFilter.READY) {
                                            MatrixTableFilter.ALL
                                        } else {
                                            MatrixTableFilter.READY
                                        }
                                    },
                                    onOrdersClick = { onNavigateToLiveOrders?.invoke() }
                                )
                            }

                            // 4. Food Ready Urgent Callout Banner
                            if (pickupAlerts.isNotEmpty()) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onNavigateToAlerts?.invoke() },
                                        shape = RoundedCornerShape(14.dp),
                                        color = SuccessGreenLight,
                                        border = BorderStroke(1.dp, SuccessGreen)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Restaurant,
                                                    contentDescription = null,
                                                    tint = SuccessGreen,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = "${pickupAlerts.size} Order${if (pickupAlerts.size > 1) "s" else ""} Ready to Serve • Table ${pickupAlerts.joinToString(", ") { it.tableNumber }}",
                                                    color = SuccessGreenDark,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                            Text(
                                                text = "Open Pickups →",
                                                color = SuccessGreen,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                        }
                                    }
                                }
                            }

                            // 5. Filter Pills & Inline Search + Floor/Section Pickers
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    // Floor / Section selectors when multiple exist
                                    if (state.floors.size > 1) {
                                        FloorSelector(
                                            floors = state.floors,
                                            selectedFloor = state.selectedFloor,
                                            tableCountPerFloor = state.tableCountPerFloor,
                                            onFloorSelected = { floor -> viewModel.selectFloor(floor) }
                                        )
                                    }
                                    if (state.sections.size > 1) {
                                        FloorSectionTabs(
                                            sections = state.sections,
                                            selectedSection = state.selectedSection,
                                            onSectionSelected = { section -> viewModel.selectSection(section) }
                                        )
                                    }

                                    // Web-Style Status Filter Pills (Wrapped FlowRow - Zero Horizontal Scrolling)
                                    @OptIn(ExperimentalLayoutApi::class)
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        MatrixFilterPill(
                                            label = "All Tables (${allFloorTables.size})",
                                            selected = matrixFilter == MatrixTableFilter.ALL,
                                            selectedBg = Terracotta,
                                            unselectedBg = CardWhite,
                                            unselectedFg = TextSecondary,
                                            unselectedBorder = WarmBorder,
                                            dotColor = null,
                                            onClick = { matrixFilter = MatrixTableFilter.ALL }
                                        )
                                        MatrixFilterPill(
                                            label = "Available ($availableCount)",
                                            selected = matrixFilter == MatrixTableFilter.AVAILABLE,
                                            selectedBg = ForestGreen,
                                            unselectedBg = SuccessGreenLight,
                                            unselectedFg = SuccessGreenDark,
                                            unselectedBorder = SuccessGreenBorder,
                                            dotColor = SuccessGreen,
                                            onClick = { matrixFilter = MatrixTableFilter.AVAILABLE }
                                        )
                                        MatrixFilterPill(
                                            label = "Browsing ($browsingCount)",
                                            selected = matrixFilter == MatrixTableFilter.BROWSING,
                                            selectedBg = InfoBlue,
                                            unselectedBg = InfoBlueLight,
                                            unselectedFg = InfoBlue,
                                            unselectedBorder = InfoBlueBorder,
                                            dotColor = InfoBlue,
                                            onClick = { matrixFilter = MatrixTableFilter.BROWSING }
                                        )
                                        MatrixFilterPill(
                                            label = "Dining ($diningCount)",
                                            selected = matrixFilter == MatrixTableFilter.DINING,
                                            selectedBg = WarningAmber,
                                            unselectedBg = WarningAmberLight,
                                            unselectedFg = WarningAmber,
                                            unselectedBorder = WarningAmberBorder,
                                            dotColor = WarningAmberDot,
                                            onClick = { matrixFilter = MatrixTableFilter.DINING }
                                        )
                                        if (readyTablesCount > 0) {
                                            MatrixFilterPill(
                                                label = "Ready ($readyTablesCount)",
                                                selected = matrixFilter == MatrixTableFilter.READY,
                                                selectedBg = SuccessGreen,
                                                unselectedBg = SuccessGreenLight,
                                                unselectedFg = SuccessGreenDark,
                                                unselectedBorder = SuccessGreen,
                                                dotColor = SuccessGreen,
                                                onClick = { matrixFilter = MatrixTableFilter.READY }
                                            )
                                        }
                                        MatrixFilterPill(
                                            label = "Cleaning ($cleaningCount)",
                                            selected = matrixFilter == MatrixTableFilter.CLEANING,
                                            selectedBg = CleaningPurple,
                                            unselectedBg = CleaningPurpleLight,
                                            unselectedFg = CleaningPurple,
                                            unselectedBorder = CleaningPurpleBorder,
                                            dotColor = CleaningPurpleDot,
                                            onClick = { matrixFilter = MatrixTableFilter.CLEANING }
                                        )
                                        MatrixFilterPill(
                                            label = "My Tables ($myTablesCount)",
                                            selected = matrixFilter == MatrixTableFilter.MY_TABLES,
                                            selectedBg = TextPrimary,
                                            unselectedBg = CardWhite,
                                            unselectedFg = TextSecondary,
                                            unselectedBorder = WarmBorder,
                                            dotColor = null,
                                            onClick = { matrixFilter = MatrixTableFilter.MY_TABLES }
                                        )
                                    }

                                    // Compact Search Bar
                                    OutlinedTextField(
                                        value = tableSearchQuery,
                                        onValueChange = { tableSearchQuery = it },
                                        placeholder = {
                                            Text(
                                                "Search table #, section...",
                                                fontSize = 13.sp,
                                                color = TextMuted
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Default.Search,
                                                contentDescription = null,
                                                tint = TextMuted,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        },
                                        trailingIcon = {
                                            if (tableSearchQuery.isNotEmpty()) {
                                                IconButton(onClick = { tableSearchQuery = "" }) {
                                                    Icon(
                                                        imageVector = Icons.Default.Close,
                                                        contentDescription = "Clear",
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }
                                        },
                                        singleLine = true,
                                        shape = RoundedCornerShape(14.dp),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedContainerColor = CardWhite,
                                            unfocusedContainerColor = CardWhite,
                                            focusedBorderColor = ForestGreen,
                                            unfocusedBorderColor = WarmBorder
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }

                            // 6. Table Cards or Filtered Empty Message
                            if (filteredMatrixTables.isEmpty()) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    Card(
                                        shape = RoundedCornerShape(16.dp),
                                        colors = CardDefaults.cardColors(containerColor = CardWhite),
                                        border = BorderStroke(1.dp, WarmBorder),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(32.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "No tables match the selected filter.",
                                                color = TextSecondary,
                                                fontSize = 14.sp,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    }
                                }
                            } else {
                                items(
                                    items = filteredMatrixTables,
                                    key = { it.id }
                                ) { table ->
                                    val readyAlert = findReadyAlertForTable(table, pickupAlerts)
                                    val tableOrders = liveOrdersSnapshot.ordersForTable(table)
                                    val tableAssistance = findAssistanceAlertForTable(table, assistanceAlerts)
                                    val isServingThis = readyAlert != null && isServingOrderId == readyAlert.alertId

                                    TableCard(
                                        table = table,
                                        readyOrderAlert = readyAlert,
                                        tableOrders = tableOrders,
                                        tableAssistanceAlert = tableAssistance,
                                        isServingFood = isServingThis,
                                        onClick = { selectedTableForDetails = table },
                                        onServeFoodClick = {
                                            val targetAlert = readyAlert ?: tableOrders.firstOrNull { it.isReadyForPickup }?.let { ord ->
                                                WaiterServiceAlert(
                                                    alertId = ord.docId,
                                                    tenantId = ord.tenantId,
                                                    branchId = ord.branchId,
                                                    category = com.spiraldine.waiter.data.model.AlertCategory.PICKUP,
                                                    alertType = com.spiraldine.waiter.data.model.AlertType.KITCHEN_PICKUP,
                                                    status = com.spiraldine.waiter.data.model.AlertStatus.PENDING,
                                                    tableId = ord.tableId,
                                                    tableNumber = ord.tableNumber,
                                                    orderId = ord.orderId,
                                                    description = "Kitchen Order Ready",
                                                    createdAt = ord.createdAtMillis
                                                )
                                            }
                                            if (targetAlert != null) {
                                                onServeOrderClick?.invoke(targetAlert)
                                            }
                                        },
                                        onSeatGuestsClick = { tableToOccupy = table },
                                        onTakeOrderClick = { onTakeOrderClick?.invoke(table) },
                                        onBillAndPayClick = { onBillAndPayClick?.invoke(table) },
                                        onReleaseClick = { tableToRelease = table },
                                        onMarkAvailableClick = { viewModel.markAvailable(table) },
                                        onClaimClick = { viewModel.claimTable(table) }
                                    )
                                }
                            }
                        }
                    }
                }

                // Table Details Bottom Sheet (Advanced Actions via card/three-dot tap)
                if (selectedTableForDetails != null) {
                    val activeSheetTable = selectedTableForDetails!!
                    val sheetOrders = liveOrdersSnapshot.ordersForTable(activeSheetTable)
                    val effectiveSheetTable = if (
                        sheetOrders.isNotEmpty() &&
                        (activeSheetTable.status == TableStatus.AVAILABLE || activeSheetTable.status == TableStatus.UNKNOWN)
                    ) {
                        activeSheetTable.copy(status = TableStatus.OCCUPIED, hasActiveOrder = true)
                    } else {
                        activeSheetTable
                    }
                    val sheetReadyAlert = findReadyAlertForTable(effectiveSheetTable, pickupAlerts)
                    val isServingThis = sheetReadyAlert != null && isServingOrderId == sheetReadyAlert.alertId
                    TableDetailsBottomSheet(
                        table = effectiveSheetTable,
                        sheetState = sheetState,
                        onDismiss = { selectedTableForDetails = null },
                        profile = profile,
                        isVerificationDegraded = isVerificationDegraded,
                        readyOrderAlert = sheetReadyAlert,
                        isServingFood = isServingThis,
                        onServeFoodClick = { alert ->
                            onServeOrderClick?.invoke(alert)
                            selectedTableForDetails = null
                        },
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

                if (mutationState is MutationState.InProgress) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.25f)),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = ForestGreen)
                    }
                }

                if (mutationState is MutationState.Error) {
                    val err = mutationState as MutationState.Error
                    AlertDialog(
                        onDismissRequest = { viewModel.clearMutationState() },
                        title = { Text("Table Action Notice", fontWeight = FontWeight.Bold) },
                        text = { Text(err.message) },
                        confirmButton = {
                            if (err.canRetry) {
                                Button(
                                    onClick = { viewModel.retryLastMutation() },
                                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)
                                ) {
                                    Text("Retry", color = Color.White)
                                }
                            } else {
                                Button(
                                    onClick = { viewModel.clearMutationState() },
                                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)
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

@Composable
private fun ShiftGreetingHeroCard(
    profile: WaiterUserProfile,
    branchId: String,
    activeShift: WaiterShift?,
    isActionInProgress: Boolean,
    onClockInClick: (() -> Unit)?,
    onStartBreakClick: (() -> Unit)?,
    onEndBreakClick: (() -> Unit)?,
    onEndShiftClick: (() -> Unit)?
) {
    val hour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    val greeting = when {
        hour < 12 -> "Good Morning"
        hour < 17 -> "Good Afternoon"
        else -> "Good Evening"
    }
    val waiterName = (profile.displayName ?: profile.email?.substringBefore("@") ?: "Waiter")
        .replaceFirstChar { it.uppercase() }
    val restName = profile.restaurantName?.takeIf { it.isNotBlank() } ?: "SpiralDine"
    val dateStr = remember { SimpleDateFormat("EEE, MMM d, yyyy", Locale.US).format(Date()) }

    val isClockedIn = activeShift != null && activeShift.status != ShiftStatus.CLOSED
    val isOnBreak = activeShift?.status == ShiftStatus.ON_BREAK

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = CardWhite),
        border = BorderStroke(1.dp, WarmBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .background(WarningAmberLight, RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.WbSunny,
                            contentDescription = null,
                            tint = WarningAmberDot,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "$greeting, $waiterName!",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Here's what's happening on the floor today.",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                }
            }

            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Restaurant Location Pill
                Row(
                    modifier = Modifier
                        .background(WarmCanvas, RoundedCornerShape(10.dp))
                        .border(1.dp, WarmBorder, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.LocationOn,
                        contentDescription = null,
                        tint = WarningAmber,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "$restName ($branchId)",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                }

                // Date Pill
                Row(
                    modifier = Modifier
                        .background(WarmCanvas, RoundedCornerShape(10.dp))
                        .border(1.dp, WarmBorder, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = dateStr,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextSecondary
                    )
                }

                // Shift Quick Buttons
                if (isClockedIn) {
                    if (isOnBreak) {
                        OutlinedButton(
                            onClick = { onEndBreakClick?.invoke() },
                            enabled = !isActionInProgress,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, WarningAmber),
                            colors = ButtonDefaults.outlinedButtonColors(containerColor = WarningAmberLight),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, tint = WarningAmber, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Resume", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = WarningAmber)
                        }
                    } else if (onStartBreakClick != null) {
                        OutlinedButton(
                            onClick = onStartBreakClick,
                            enabled = !isActionInProgress,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, WarmBorder),
                            colors = ButtonDefaults.outlinedButtonColors(containerColor = CardWhite),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Icon(Icons.Default.FreeBreakfast, contentDescription = null, tint = WarningAmber, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Break", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                        }
                    }

                    if (onEndShiftClick != null) {
                        OutlinedButton(
                            onClick = onEndShiftClick,
                            enabled = !isActionInProgress,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.35f)),
                            colors = ButtonDefaults.outlinedButtonColors(containerColor = ErrorRedLight),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = null, tint = ErrorRed, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("End Shift", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ErrorRed)
                        }
                    }
                } else if (onClockInClick != null) {
                    Button(
                        onClick = onClockInClick,
                        enabled = !isActionInProgress,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = WarningAmberDot),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Clock In", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
                    }
                }
            }
        }
    }
}

@Composable
private fun KpiMetricsCarousel(
    seatedCount: Int,
    totalTables: Int,
    activeAlertsCount: Int,
    readyCount: Int,
    deliveredCount: Int,
    pendingBillsCount: Int,
    pendingBillsTotal: Double,
    activeOrdersCount: Int,
    onAlertsClick: () -> Unit,
    onReadyClick: () -> Unit,
    onOrdersClick: () -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        // Row 1 (3 columns)
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            KpiMetricCard(
                title = "SEATED",
                value = "$seatedCount",
                subtitle = "of $totalTables tables",
                icon = Icons.Default.People,
                iconBg = InfoBlueLight,
                iconTint = InfoBlue,
                modifier = Modifier.weight(1f)
            )
            KpiMetricCard(
                title = "ALERTS",
                value = "$activeAlertsCount",
                subtitle = if (activeAlertsCount > 0) "$activeAlertsCount pending" else "All clear",
                icon = Icons.Default.NotificationsActive,
                iconBg = if (activeAlertsCount > 0) WarningAmberLight else SuccessGreenLight,
                iconTint = if (activeAlertsCount > 0) WarningAmber else SuccessGreen,
                highlightBorder = if (activeAlertsCount > 0) WarningAmber else null,
                onClick = onAlertsClick,
                modifier = Modifier.weight(1f)
            )
            KpiMetricCard(
                title = "READY",
                value = "$readyCount",
                subtitle = if (readyCount > 0) "Serve now" else "Clear",
                icon = Icons.Default.Restaurant,
                iconBg = SuccessGreenLight,
                iconTint = SuccessGreen,
                highlightBorder = if (readyCount > 0) SuccessGreen else null,
                onClick = onReadyClick,
                modifier = Modifier.weight(1f)
            )
        }

        // Row 2 (3 columns)
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            KpiMetricCard(
                title = "LIVE ORDERS",
                value = "$activeOrdersCount",
                subtitle = "In kitchen",
                icon = Icons.Default.Receipt,
                iconBg = TerracottaSoft,
                iconTint = Terracotta,
                onClick = onOrdersClick,
                modifier = Modifier.weight(1f)
            )
            KpiMetricCard(
                title = "DELIVERED",
                value = "$deliveredCount",
                subtitle = "Today shift",
                icon = Icons.Default.CheckCircle,
                iconBg = SuccessGreenLight,
                iconTint = EmeraldServe,
                modifier = Modifier.weight(1f)
            )
            KpiMetricCard(
                title = "BILLS DUE",
                value = "$pendingBillsCount",
                subtitle = "₹${String.format(Locale.US, "%.0f", pendingBillsTotal)} due",
                icon = Icons.Default.AttachMoney,
                iconBg = ErrorRedLight,
                iconTint = ErrorRed,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun KpiMetricCard(
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    iconBg: Color,
    iconTint: Color,
    modifier: Modifier = Modifier,
    highlightBorder: Color? = null,
    onClick: (() -> Unit)? = null
) {
    Card(
        modifier = modifier
            .let { if (onClick != null) it.clickable(onClick = onClick) else it },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = CardWhite),
        border = BorderStroke(if (highlightBorder != null) 1.5.dp else 1.dp, highlightBorder ?: WarmBorder)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .background(iconBg, RoundedCornerShape(7.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(13.dp)
                    )
                }
                Text(
                    text = title,
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
            }
            Text(
                text = value,
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (highlightBorder != null) highlightBorder else TextPrimary,
                maxLines = 1
            )
            Text(
                text = subtitle,
                fontSize = 9.5.sp,
                color = TextMuted,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MatrixFilterPill(
    label: String,
    selected: Boolean,
    selectedBg: Color,
    unselectedBg: Color,
    unselectedFg: Color,
    unselectedBorder: Color,
    dotColor: Color?,
    onClick: () -> Unit
) {
    val bg = if (selected) selectedBg else unselectedBg
    val fg = if (selected) Color.White else unselectedFg
    val border = if (selected) selectedBg else unselectedBorder

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (dotColor != null) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .background(if (selected) Color.White else dotColor, CircleShape)
            )
            Spacer(modifier = Modifier.width(5.dp))
        }
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            color = fg,
            maxLines = 1
        )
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
    onOpenDrawer: (() -> Unit)? = null,
    onNavigateToMenu: (() -> Unit)? = null,
    onNavigateToAlerts: (() -> Unit)? = null,
    onNavigateToShift: (() -> Unit)? = null,
    isMuted: Boolean = false,
    onToggleMute: (() -> Unit)? = null,
    isHapticsEnabled: Boolean = true,
    onToggleHaptics: (() -> Unit)? = null,
    networkStatus: NetworkStatus = NetworkStatus.ONLINE,
    isKioskActive: Boolean = false,
    onToggleKiosk: (() -> Unit)? = null,
    totalPendingAlertsCount: Int = 0
) {
    TopAppBar(
        navigationIcon = {
            onOpenDrawer?.let {
                IconButton(onClick = it) {
                    Icon(
                        imageVector = Icons.Default.Menu,
                        contentDescription = "Open Menu",
                        tint = TextPrimary
                    )
                }
            }
        },
        title = {
            Column {
                Text(
                    text = restaurantName,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Tables Matrix • $branchId • $staffName",
                    fontSize = 11.sp,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        actions = {
            IconButton(onClick = onRefresh, enabled = !isRefreshing) {
                if (isRefreshing) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = ForestGreen)
                } else {
                    Icon(imageVector = Icons.Default.Refresh, contentDescription = "Refresh", tint = TextPrimary)
                }
            }

            onNavigateToAlerts?.let {
                IconButton(onClick = it) {
                    Box {
                        Icon(
                            imageVector = Icons.Default.Notifications,
                            contentDescription = "Service Requests Hub",
                            tint = ForestGreen
                        )
                        if (totalPendingAlertsCount > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(16.dp)
                                    .background(ErrorRed, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (totalPendingAlertsCount > 9) "9+" else "$totalPendingAlertsCount",
                                    color = Color.White,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            IconButton(onClick = onLockNow) {
                Icon(imageVector = Icons.Default.Lock, contentDescription = "Lock", tint = TextPrimary)
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = CardWhite)
    )
}

@Composable
private fun SessionDegradedBanner(reason: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(WarningAmberLight, RoundedCornerShape(10.dp))
            .border(1.dp, WarningAmberBorder, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.CloudOff, contentDescription = null, tint = WarningAmber, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = reason, color = WarningAmber, fontSize = 11.sp, fontWeight = FontWeight.Medium)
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
            Icon(Icons.Default.CloudOff, contentDescription = null, tint = WarningAmber, modifier = Modifier.size(16.dp))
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
            .background(ErrorRedLight, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Warning, contentDescription = null, tint = ErrorRed, modifier = Modifier.size(16.dp))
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
                TextButton(onClick = onRetry) { Text("Retry", fontSize = 11.sp, color = ErrorRed, fontWeight = FontWeight.Bold) }
                TextButton(onClick = onDismiss) { Text("Dismiss", fontSize = 11.sp, color = TextSecondary) }
            }
        }
    }
}

@Composable
private fun LoadingView() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = ForestGreen)
            Spacer(modifier = Modifier.height(16.dp))
            Text(text = "Loading dining floor plan...", color = TextSecondary, fontSize = 14.sp)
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
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = if (isOffline) Icons.Default.WifiOff else Icons.Default.Refresh,
                contentDescription = null,
                tint = TextMuted,
                modifier = Modifier.size(48.dp)
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(text = message, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = TextPrimary, textAlign = TextAlign.Center)
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = onRetry, colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)) {
                Text("Refresh Floor Plan", color = Color.White)
            }
        }
    }
}

@Composable
private fun ErrorFloorPlanView(message: String, onRetry: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Default.Warning, contentDescription = null, tint = ErrorRed, modifier = Modifier.size(48.dp))
            Spacer(modifier = Modifier.height(16.dp))
            Text(text = "Failed to load floor plan", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = message, fontSize = 13.sp, color = TextSecondary, textAlign = TextAlign.Center)
            Spacer(modifier = Modifier.height(20.dp))
            Button(onClick = onRetry, colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)) {
                Text("Retry", color = Color.White)
            }
        }
    }
}

@Composable
private fun OccupyTableDialog(
    table: WaiterTable,
    onDismiss: () -> Unit,
    onConfirm: (guestsCount: Int, customerName: String?, notes: String?, managerOverride: Boolean) -> Unit
) {
    val standardCapacity = if (table.seatingCapacity > 0) table.seatingCapacity else 4
    val maxAllowed = (standardCapacity * 2).coerceAtLeast(8)
    var guestsCount by remember(table.id) {
        mutableIntStateOf(
            (if (table.guestsCount > 0) table.guestsCount else standardCapacity).coerceIn(1, maxAllowed)
        )
    }
    var customerName by remember(table.id) { mutableStateOf("") }
    var notes by remember(table.id) { mutableStateOf("") }
    val exceedsCapacity = table.seatingCapacity > 0 && guestsCount > table.seatingCapacity
    val shortCode = "T${table.tableNumber.removePrefix("T").removePrefix("t").trim()}"
    val sectionName = table.section.ifBlank { table.floor.ifBlank { "Indoor Main" } }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp),
            shape = RoundedCornerShape(22.dp),
            color = CardWhite,
            border = BorderStroke(1.dp, WarmBorder),
            shadowElevation = 10.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                // Header row (matching Web Seating Setup modal)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .background(Terracotta, RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = shortCode,
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 14.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Seating Setup — Table ${table.tableNumber}",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$sectionName • Capacity: ${if (table.isCapacityUnverified) "Unverified" else "$standardCapacity Guests"}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = TextSecondary
                        )
                    }
                }

                HorizontalDivider(color = InnerBorder)

                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // 1. Number of Guests Stepper
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "NUMBER OF GUESTS",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.6.sp,
                                color = TextPrimary
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = CardBeige,
                                border = BorderStroke(1.dp, WarmBorder)
                            ) {
                                Text(
                                    text = "Max: $maxAllowed",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextSecondary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = CardBeige,
                            border = BorderStroke(1.dp, WarmBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = CardWhite,
                                    border = BorderStroke(1.dp, WarmBorder),
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clickable(enabled = guestsCount > 1) {
                                            guestsCount = (guestsCount - 1).coerceAtLeast(1)
                                        }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "−",
                                            fontSize = 22.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (guestsCount > 1) TextPrimary else TextMuted
                                        )
                                    }
                                }

                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = "$guestsCount",
                                        fontSize = 28.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = if (guestsCount == 1) "GUEST" else "GUESTS",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.8.sp,
                                        color = TextSecondary
                                    )
                                }

                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = CardWhite,
                                    border = BorderStroke(1.dp, WarmBorder),
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clickable(enabled = guestsCount < maxAllowed) {
                                            guestsCount = (guestsCount + 1).coerceAtMost(maxAllowed)
                                        }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "+",
                                            fontSize = 22.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (guestsCount < maxAllowed) TextPrimary else TextMuted
                                        )
                                    }
                                }
                            }
                        }

                        Text(
                            text = if (exceedsCapacity) {
                                "Party exceeds standard $standardCapacity seats (will use manager override)."
                            } else {
                                "Standard table capacity is $standardCapacity guests."
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (exceedsCapacity) WarningAmber else TextSecondary
                        )
                    }

                    // 2. Floor Section (Auto-Selected display matching Web)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "FLOOR SECTION",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.6.sp,
                                color = TextPrimary
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = SuccessGreenLight,
                                border = BorderStroke(1.dp, SuccessGreenBorder)
                            ) {
                                Text(
                                    text = "✓ Auto-Selected",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = SuccessGreenDark,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = CardBeige,
                            border = BorderStroke(1.dp, WarmBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.LocationOn,
                                    contentDescription = null,
                                    tint = Terracotta,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = sectionName,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                )
                            }
                        }
                    }

                    // 3. Special Seating Notes
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "SPECIAL SEATING NOTES (VIP, ALLERGY, KIDS)",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.6.sp,
                            color = TextPrimary
                        )
                        OutlinedTextField(
                            value = notes,
                            onValueChange = { notes = it },
                            placeholder = {
                                Text(
                                    "Allergy to nuts, VIP guest, Wheelchair space...",
                                    fontSize = 13.sp,
                                    color = TextMuted
                                )
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = CardBeige,
                                unfocusedContainerColor = CardBeige,
                                focusedBorderColor = Terracotta,
                                unfocusedBorderColor = WarmBorder
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // 4. Optional Guest Name (compact, preserves existing field)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "GUEST NAME (OPTIONAL)",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.6.sp,
                            color = TextSecondary
                        )
                        OutlinedTextField(
                            value = customerName,
                            onValueChange = { customerName = it },
                            placeholder = {
                                Text("Walk-in Guest", fontSize = 13.sp, color = TextMuted)
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = CardBeige,
                                unfocusedContainerColor = CardBeige,
                                focusedBorderColor = Terracotta,
                                unfocusedBorderColor = WarmBorder
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    HorizontalDivider(color = InnerBorder)

                    // 5. Action Buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, WarmBorder),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = CardBeige,
                                contentColor = TextPrimary
                            ),
                            modifier = Modifier
                                .weight(0.85f)
                                .height(48.dp)
                        ) {
                            Text("Cancel", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                        Button(
                            onClick = {
                                onConfirm(
                                    guestsCount,
                                    customerName.ifBlank { null },
                                    notes.ifBlank { null },
                                    exceedsCapacity
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Terracotta),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            modifier = Modifier
                                .weight(1.25f)
                                .height(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.People,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Seat & Seize Table",
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 13.sp,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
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
                colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)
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
                colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)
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
                colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)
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

private fun findReadyAlertForTable(
    table: WaiterTable,
    pickupAlerts: List<WaiterServiceAlert>
): WaiterServiceAlert? {
    if (pickupAlerts.isEmpty()) return null
    val normTableNum = WaiterServiceRemoteDataSource.normalizeTableNumber(table.tableNumber)
    return pickupAlerts.firstOrNull { alert ->
        (alert.tableId.isNotBlank() && alert.tableId == table.id) ||
            (normTableNum != "—" && alert.tableNumber.equals(normTableNum, ignoreCase = true))
    }
}

private fun findAssistanceAlertForTable(
    table: WaiterTable,
    assistanceAlerts: List<WaiterServiceAlert>
): WaiterServiceAlert? {
    if (assistanceAlerts.isEmpty()) return null
    val normTableNum = WaiterServiceRemoteDataSource.normalizeTableNumber(table.tableNumber)
    return assistanceAlerts.firstOrNull { alert ->
        alert.status != com.spiraldine.waiter.data.model.AlertStatus.RESOLVED &&
            ((alert.tableId.isNotBlank() && alert.tableId == table.id) ||
                (normTableNum != "—" && alert.tableNumber.equals(normTableNum, ignoreCase = true)))
    }
}
