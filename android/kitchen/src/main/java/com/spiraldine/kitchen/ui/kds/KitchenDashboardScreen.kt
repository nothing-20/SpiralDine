package com.spiraldine.kitchen.ui.kds

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.kitchen.data.local.KitchenOrderItemEntity
import com.spiraldine.kitchen.data.model.DashboardViewTab
import com.spiraldine.kitchen.data.model.KdsOrderWithItems
import com.spiraldine.kitchen.data.model.KitchenCourseRouter
import com.spiraldine.kitchen.data.model.KitchenEmployee
import com.spiraldine.kitchen.data.model.KitchenMetricsCalculator
import com.spiraldine.kitchen.data.model.MenuBatchItem
import com.spiraldine.kitchen.data.model.OrderOperationalMeta
import com.spiraldine.kitchen.data.model.OrderQuickFilter
import com.spiraldine.kitchen.data.model.PreparedBatchHistoryItem
import com.spiraldine.kitchen.data.model.StaffProfile
import com.spiraldine.kitchen.data.repository.WalkInOrderItemInput
import com.spiraldine.kitchen.theme.BorderLight
import com.spiraldine.kitchen.theme.CreamBeige
import com.spiraldine.kitchen.theme.CreamSoftPill
import com.spiraldine.kitchen.theme.ErrorRed
import com.spiraldine.kitchen.theme.ErrorRedLight
import com.spiraldine.kitchen.theme.ForestGreen
import com.spiraldine.kitchen.theme.ForestGreenLight
import com.spiraldine.kitchen.theme.SuccessGreen
import com.spiraldine.kitchen.theme.SuccessGreenLight
import com.spiraldine.kitchen.theme.SurfaceWhite
import com.spiraldine.kitchen.theme.TerracottaOrange
import com.spiraldine.kitchen.theme.TerracottaOrangeLight
import com.spiraldine.kitchen.theme.TextMuted
import com.spiraldine.kitchen.theme.TextPrimary
import com.spiraldine.kitchen.theme.TextSecondary
import com.spiraldine.kitchen.theme.WarmCreamBackground
import com.spiraldine.kitchen.theme.WarningAmber
import com.spiraldine.kitchen.theme.WarningAmberLight
import com.spiraldine.kitchen.ui.components.KdsViewMode
import com.spiraldine.kitchen.ui.components.OrderCard
import com.spiraldine.kitchen.ui.components.TicketDensity
import com.spiraldine.kitchen.ui.components.VegNonVegIndicator
import com.spiraldine.kitchen.ui.util.KitchenTimerUtils
import kotlinx.coroutines.delay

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
    onUpdateItemStatus: (orderId: String, orderItemId: String, newStatus: String, expectedCurrentStatus: String?) -> Unit,
    onBulkUpdateStatus: (orderId: String, itemIds: List<String>, newStatus: String) -> Unit,
    onCreateWalkInOrder: (tableNumber: String, diningOption: String, customerName: String?, notes: String?, items: List<WalkInOrderItemInput>) -> Unit,
    onReprintKot: (orderId: String, station: String, reason: String?) -> Unit,
    onRetryFailed: () -> Unit,
    onLogout: () -> Unit,
    isMuted: Boolean = false,
    onToggleMute: () -> Unit = {},
    isKioskLocked: Boolean = false,
    onToggleKioskLock: () -> Unit = {},
    orderMetaMap: Map<String, OrderOperationalMeta> = emptyMap(),
    menuItems: List<MenuBatchItem> = emptyList(),
    batchHistory: List<PreparedBatchHistoryItem> = emptyList(),
    employees: List<KitchenEmployee> = emptyList(),
    forcedViewTab: DashboardViewTab? = null,
    forcedQuickFilter: OrderQuickFilter? = null,
    currentViewMode: KdsViewMode = KdsViewMode.GRID,
    onToggleViewMode: (KdsViewMode) -> Unit = {},
    onAssignChef: (orderId: String, chefId: String?, chefName: String?) -> Unit = { _, _, _ -> },
    onPauseOrder: (orderId: String, reason: String) -> Unit = { _, _ -> },
    onResumeOrder: (orderId: String) -> Unit = {},
    onRecallOrder: (orderId: String, reason: String) -> Unit = { _, _ -> },
    onUpdatePriority: (orderId: String, priority: String) -> Unit = { _, _ -> },
    onUpdateNotes: (orderId: String, notes: String) -> Unit = { _, _ -> },
    onPrepareBatch: (item: MenuBatchItem, portions: Int) -> Unit = { _, _ -> },
    onReduceOrWasteBatch: (item: MenuBatchItem, portions: Int, type: String, reason: String) -> Unit = { _, _, _, _ -> },
    isSearchVisible: Boolean = false,
    statusBannerMessage: String? = null,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableStateOf(DashboardViewTab.TABLE_VIEW) }
    var selectedQuickFilter by remember { mutableStateOf(OrderQuickFilter.ALL) }
    var selectedDensity by remember { mutableStateOf(TicketDensity.ULTRA_COMPACT) }
    var selectedStationFocus by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedOrder by remember { mutableStateOf<KdsOrderWithItems?>(null) }
    var showWalkInDialog by remember { mutableStateOf(false) }

    LaunchedEffect(forcedViewTab) {
        if (forcedViewTab != null) {
            selectedTab = forcedViewTab
        }
    }
    LaunchedEffect(forcedQuickFilter) {
        if (forcedQuickFilter != null) {
            selectedQuickFilter = forcedQuickFilter
            selectedTab = DashboardViewTab.TABLE_VIEW
        }
    }

    var currentTimeMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000L)
            currentTimeMs = System.currentTimeMillis()
        }
    }

    val nonTerminalOrders = remember(orders, orderMetaMap) {
        orders.filter { o ->
            val raw = (orderMetaMap[o.orderId]?.rawStatus ?: o.status).uppercase()
            !KitchenMetricsCalculator.isTerminalStatus(raw)
        }
    }

    val completedOrders = remember(orders, orderMetaMap) {
        orders.filter { o ->
            val raw = (orderMetaMap[o.orderId]?.rawStatus ?: o.status).uppercase()
            KitchenMetricsCalculator.isCompletedStatus(raw)
        }.sortedByDescending {
            orderMetaMap[it.orderId]?.createdAtMillis
                ?: KitchenTimerUtils.parseIsoTimestamp(it.serverCreatedAt)
        }
    }

    val preparingCount = nonTerminalOrders.count { o ->
        val st = (orderMetaMap[o.orderId]?.rawStatus ?: o.status).uppercase()
        st in setOf("NEW", "PLACED", "ACCEPTED", "CHEF_ASSIGNED", "PREPARING", "COOKING", "PARTIALLY_READY")
    }
    val readyCount = nonTerminalOrders.count { o ->
        val st = (orderMetaMap[o.orderId]?.rawStatus ?: o.status).uppercase()
        st == "READY"
    }
    val onHoldCount = nonTerminalOrders.count { o ->
        val st = (orderMetaMap[o.orderId]?.rawStatus ?: o.status).uppercase()
        st == "PAUSED" || st == "ON_HOLD"
    }
    val delayedCount = nonTerminalOrders.count { o ->
        val meta = orderMetaMap[o.orderId]
        val created = meta?.createdAtMillis ?: KitchenTimerUtils.parseIsoTimestamp(o.serverCreatedAt)
        KitchenMetricsCalculator.isDelayedOrder(
            status = meta?.rawStatus ?: o.status,
            createdAtMillis = created,
            estimatedPrepTimeMins = meta?.estimatedPrepTimeMins ?: 15,
            nowMillis = currentTimeMs
        )
    }

    val filteredActiveOrders = remember(nonTerminalOrders, orderMetaMap, selectedQuickFilter, searchQuery, currentTimeMs) {
        nonTerminalOrders.filter { o ->
            val meta = orderMetaMap[o.orderId]
            val rawStatus = (meta?.rawStatus ?: o.status).uppercase()
            val created = meta?.createdAtMillis ?: KitchenTimerUtils.parseIsoTimestamp(o.serverCreatedAt)
            val isDelayed = KitchenMetricsCalculator.isDelayedOrder(
                status = rawStatus,
                createdAtMillis = created,
                estimatedPrepTimeMins = meta?.estimatedPrepTimeMins ?: 15,
                nowMillis = currentTimeMs
            )

            val matchesFilter = when (selectedQuickFilter) {
                OrderQuickFilter.ALL -> true
                OrderQuickFilter.PREPARING -> rawStatus in setOf("NEW", "PLACED", "ACCEPTED", "CHEF_ASSIGNED", "PREPARING", "COOKING", "PARTIALLY_READY")
                OrderQuickFilter.READY -> rawStatus == "READY"
                OrderQuickFilter.ON_HOLD -> rawStatus == "PAUSED" || rawStatus == "ON_HOLD"
                OrderQuickFilter.DELAYED -> isDelayed
            }

            val q = searchQuery.trim()
            val matchesQuery = q.isBlank() ||
                o.orderId.contains(q, ignoreCase = true) ||
                o.tableNumber.contains(q, ignoreCase = true) ||
                (o.tableName?.contains(q, ignoreCase = true) == true) ||
                (meta?.orderNumber?.contains(q, ignoreCase = true) == true) ||
                o.items.any { it.name.contains(q, ignoreCase = true) }

            matchesFilter && matchesQuery
        }.sortedBy {
            orderMetaMap[it.orderId]?.createdAtMillis
                ?: KitchenTimerUtils.parseIsoTimestamp(it.serverCreatedAt)
        }
    }

    // All-Day Fire Callout: aggregate pending/cooking dish quantities across active orders
    val fireNowSummary = remember(nonTerminalOrders) {
        val counts = LinkedHashMap<String, Int>()
        nonTerminalOrders.forEach { order ->
            order.items.filter {
                it.status in setOf("NOT_STARTED", "NEW", "PREPARING", "COOKING")
            }.forEach { item ->
                counts[item.name] = (counts[item.name] ?: 0) + item.count
            }
        }
        counts.entries.sortedByDescending { it.value }.take(8)
    }

    val stationItemsMap = remember(nonTerminalOrders) {
        val map = LinkedHashMap<String, MutableList<Pair<KdsOrderWithItems, KitchenOrderItemEntity>>>()
        KitchenCourseRouter.webStations.forEach { map[it] = mutableListOf() }
        nonTerminalOrders.forEach { order ->
            order.items.filter { it.status != "SERVED" && it.status != "CANCELLED" }.forEach { item ->
                val webStation = KitchenCourseRouter.resolveWebStationName(item.station, item.name)
                map.getOrPut(webStation) { mutableListOf() }.add(order to item)
            }
        }
        map
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(WarmCreamBackground)
    ) {
        if (!statusBannerMessage.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    color = SurfaceWhite,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.45f)),
                    shadowElevation = 3.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = SuccessGreen,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = statusBannerMessage,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                    }
                }
            }
        }

        // Expandable compact search bar (hidden by default to maximize tickets above the fold!)
        if (isSearchVisible || searchQuery.isNotEmpty()) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search table, #ID, or dish...", fontSize = 12.sp) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(16.dp)) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Clear", tint = TextSecondary, modifier = Modifier.size(15.dp))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = SurfaceWhite,
                    unfocusedContainerColor = SurfaceWhite,
                    focusedBorderColor = ForestGreen,
                    unfocusedBorderColor = BorderLight
                )
            )
        }

        // Ultra-Slim Row 1 (~34dp): Interactive KPI + Filter Pills + "+ New" CTA
        Surface(color = SurfaceWhite, border = BorderStroke(0.5.dp, BorderLight)) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SlimFilterPill("All ${nonTerminalOrders.size}", selectedQuickFilter == OrderQuickFilter.ALL, ForestGreen) {
                            selectedQuickFilter = OrderQuickFilter.ALL
                        }
                        SlimFilterPill("Prep $preparingCount", selectedQuickFilter == OrderQuickFilter.PREPARING, ForestGreen) {
                            selectedQuickFilter = OrderQuickFilter.PREPARING
                        }
                        SlimFilterPill("Ready $readyCount", selectedQuickFilter == OrderQuickFilter.READY, SuccessGreen) {
                            selectedQuickFilter = OrderQuickFilter.READY
                        }
                        if (onHoldCount > 0 || selectedQuickFilter == OrderQuickFilter.ON_HOLD) {
                            SlimFilterPill("Hold $onHoldCount", selectedQuickFilter == OrderQuickFilter.ON_HOLD, WarningAmber) {
                                selectedQuickFilter = OrderQuickFilter.ON_HOLD
                            }
                        }
                        SlimFilterPill("Late $delayedCount", selectedQuickFilter == OrderQuickFilter.DELAYED, ErrorRed) {
                            selectedQuickFilter = OrderQuickFilter.DELAYED
                        }
                    }

                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(
                        onClick = { showWalkInDialog = true },
                        color = ForestGreen,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, tint = SurfaceWhite, modifier = Modifier.size(13.dp))
                            Spacer(modifier = Modifier.width(2.dp))
                            Text("New", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = SurfaceWhite)
                        }
                    }
                }

                // Ultra-Slim Row 2 (~30dp): View Mode Tabs + Density Switcher (2× | 3× | 1× | Col)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 8.dp, end = 8.dp, bottom = 5.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val compactTabs = listOf(
                            DashboardViewTab.TABLE_VIEW to "Tickets",
                            DashboardViewTab.STATION_VIEW to "Stations",
                            DashboardViewTab.COURSE_VIEW to "Course",
                            DashboardViewTab.ORDER_QUEUE to "Queue",
                            DashboardViewTab.COMPLETED to "Done",
                            DashboardViewTab.PREPARED_INVENTORY to "Batch"
                        )
                        compactTabs.forEach { (tab, shortLabel) ->
                            val active = selectedTab == tab
                            Surface(
                                onClick = {
                                    selectedTab = tab
                                    if (tab != DashboardViewTab.STATION_VIEW) selectedStationFocus = null
                                },
                                color = if (active) ForestGreenLight else CreamBeige,
                                shape = RoundedCornerShape(7.dp),
                                border = BorderStroke(1.dp, if (active) ForestGreen else BorderLight)
                            ) {
                                Text(
                                    text = shortLabel,
                                    fontSize = 10.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    color = if (active) ForestGreen else TextSecondary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    if (selectedTab == DashboardViewTab.TABLE_VIEW) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            color = CreamBeige,
                            shape = RoundedCornerShape(7.dp),
                            border = BorderStroke(1.dp, BorderLight)
                        ) {
                            Row(modifier = Modifier.padding(2.dp)) {
                                listOf(
                                    TicketDensity.ULTRA_COMPACT to "2×",
                                    TicketDensity.MICRO_3COL to "3×",
                                    TicketDensity.COMFORTABLE to "1×"
                                ).forEach { (dens, label) ->
                                    val active = currentViewMode == KdsViewMode.GRID && selectedDensity == dens
                                    Surface(
                                        onClick = {
                                            selectedDensity = dens
                                            onToggleViewMode(KdsViewMode.GRID)
                                        },
                                        color = if (active) ForestGreen else Color.Transparent,
                                        shape = RoundedCornerShape(5.dp)
                                    ) {
                                        Text(
                                            text = label,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (active) SurfaceWhite else TextSecondary,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                val colActive = currentViewMode == KdsViewMode.COLUMN
                                Surface(
                                    onClick = { onToggleViewMode(KdsViewMode.COLUMN) },
                                    color = if (colActive) ForestGreen else Color.Transparent,
                                    shape = RoundedCornerShape(5.dp)
                                ) {
                                    Text(
                                        text = "Col",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (colActive) SurfaceWhite else TextSecondary,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 1-Line All-Day Batch Callout Ticker (~24dp, only shown when dishes are queued/cooking)
        if (fireNowSummary.isNotEmpty() && selectedTab == DashboardViewTab.TABLE_VIEW) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(TerracottaOrangeLight)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.LocalFireDepartment, contentDescription = null, tint = TerracottaOrange, modifier = Modifier.size(12.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("FIRE:", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = TerracottaOrange)
                }
                fireNowSummary.forEach { (dishName, qty) ->
                    Surface(
                        color = SurfaceWhite,
                        shape = RoundedCornerShape(5.dp),
                        border = BorderStroke(0.5.dp, TerracottaOrange.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = "$dishName ×$qty",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                }
            }
        }

        // Main Body Fill Remaining Viewport (Orders start immediately here!)
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (selectedTab) {
                DashboardViewTab.TABLE_VIEW -> {
                    if (filteredActiveOrders.isEmpty()) {
                        Box(modifier = Modifier.padding(16.dp)) {
                            KitchenAllClearCard()
                        }
                    } else if (currentViewMode == KdsViewMode.COLUMN) {
                        KdsColumnView(
                            orders = filteredActiveOrders,
                            currentTimeMs = currentTimeMs,
                            onUpdateItemStatus = onUpdateItemStatus,
                            onBulkUpdateStatus = onBulkUpdateStatus,
                            onOrderClick = { selectedOrder = it },
                            orderMetaMap = orderMetaMap
                        )
                    } else {
                        KdsGridView(
                            orders = filteredActiveOrders,
                            currentTimeMs = currentTimeMs,
                            onUpdateItemStatus = onUpdateItemStatus,
                            onBulkUpdateStatus = onBulkUpdateStatus,
                            onOrderClick = { selectedOrder = it },
                            orderMetaMap = orderMetaMap,
                            density = selectedDensity
                        )
                    }
                }

                DashboardViewTab.STATION_VIEW -> {
                    val visibleStations = if (selectedStationFocus != null) listOf(selectedStationFocus!!) else KitchenCourseRouter.webStations
                    val screenWidthDp = LocalConfiguration.current.screenWidthDp
                    val stCols = when {
                        selectedStationFocus != null -> 1
                        screenWidthDp >= 900 -> 3
                        else -> 2
                    }
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(stCols),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (selectedStationFocus != null) {
                            item(span = { GridItemSpan(stCols) }) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Station: $selectedStationFocus", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ForestGreen)
                                    TextButton(onClick = { selectedStationFocus = null }) {
                                        Text("All 6 Stations", fontSize = 11.sp, color = ForestGreen)
                                    }
                                }
                            }
                        }
                        gridItems(visibleStations, key = { it }) { stName ->
                            StationQueueCard(
                                stationName = stName,
                                entries = stationItemsMap[stName].orEmpty(),
                                onUpdateItemStatus = onUpdateItemStatus,
                                onSelectOrder = { selectedOrder = it }
                            )
                        }
                    }
                }

                DashboardViewTab.COURSE_VIEW -> {
                    val screenWidthDp = LocalConfiguration.current.screenWidthDp
                    val courseCols = if (screenWidthDp >= 1000) 4 else 2
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(courseCols),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        gridItems(KitchenCourseRouter.courses, key = { it }) { courseName ->
                            val entries = nonTerminalOrders.flatMap { ord ->
                                ord.items.filter { item ->
                                    item.status != "SERVED" && item.status != "CANCELLED" &&
                                        KitchenCourseRouter.resolveCourse(item) == courseName
                                }.map { ord to it }
                            }
                            StationQueueCard(
                                stationName = courseName,
                                entries = entries,
                                onUpdateItemStatus = onUpdateItemStatus,
                                onSelectOrder = { selectedOrder = it }
                            )
                        }
                    }
                }

                DashboardViewTab.ORDER_QUEUE -> {
                    val screenWidthDp = LocalConfiguration.current.screenWidthDp
                    val queueCols = when {
                        screenWidthDp >= 1080 -> 4
                        screenWidthDp >= 780 -> 3
                        else -> 2
                    }
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(queueCols),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item(span = { GridItemSpan(queueCols) }) {
                            Surface(
                                color = SurfaceWhite,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, BorderLight),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.AutoMirrored.Filled.FormatListBulleted, contentDescription = null, tint = ForestGreen, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "FIFO Sequence (${filteredActiveOrders.size} active)",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary
                                    )
                                }
                            }
                        }
                        gridItems(filteredActiveOrders.mapIndexed { idx, o -> idx + 1 to o }, key = { it.second.orderId }) { (pos, order) ->
                            val meta = orderMetaMap[order.orderId]
                            val created = meta?.createdAtMillis ?: KitchenTimerUtils.parseIsoTimestamp(order.serverCreatedAt)
                            Column {
                                Text("QUEUE #$pos", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = ForestGreen, modifier = Modifier.padding(start = 4.dp, bottom = 2.dp))
                                OrderCard(
                                    orderWithItems = order,
                                    currentTimeMs = currentTimeMs,
                                    onUpdateItemStatus = onUpdateItemStatus,
                                    onBulkUpdateStatus = onBulkUpdateStatus,
                                    onClick = { selectedOrder = order },
                                    assignedChefName = meta?.assignedChefName,
                                    isPaused = (meta?.rawStatus ?: order.status).equals("PAUSED", true),
                                    isDelayed = KitchenMetricsCalculator.isDelayedOrder(
                                        status = meta?.rawStatus ?: order.status,
                                        createdAtMillis = created,
                                        estimatedPrepTimeMins = meta?.estimatedPrepTimeMins ?: 15,
                                        nowMillis = currentTimeMs
                                    ),
                                    density = TicketDensity.ULTRA_COMPACT,
                                    displayOrderNumber = meta?.orderNumber
                                )
                            }
                        }
                    }
                }

                DashboardViewTab.COMPLETED -> {
                    val screenWidthDp = LocalConfiguration.current.screenWidthDp
                    val doneCols = if (screenWidthDp >= 780) 3 else 2
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(doneCols),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (completedOrders.isEmpty()) {
                            item(span = { GridItemSpan(doneCols) }) {
                                Surface(
                                    color = SurfaceWhite,
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, BorderLight),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = TextMuted, modifier = Modifier.size(30.dp))
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text("No completed tickets yet", fontWeight = FontWeight.Bold, color = TextPrimary, fontSize = 13.sp)
                                    }
                                }
                            }
                        } else {
                            gridItems(completedOrders.take(40), key = { it.orderId }) { order ->
                                Surface(
                                    color = SurfaceWhite,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, BorderLight),
                                    modifier = Modifier.fillMaxWidth().clickable { selectedOrder = order }
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                                        val tbl = order.tableNumber.takeIf { it.isNotBlank() }?.let {
                                            "T-${it.removePrefix("Table ").removePrefix("T-")}"
                                        } ?: order.orderType
                                        Text(
                                            text = "$tbl • #${order.orderId.takeLast(5).uppercase()}",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${order.items.size} items • ${KitchenTimerUtils.formatOrderTime(order.serverCreatedAt)}",
                                            fontSize = 10.sp,
                                            color = TextSecondary
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                        OutlinedButton(
                                            onClick = { onRecallOrder(order.orderId, "Recalled from Completed") },
                                            border = BorderStroke(1.dp, WarningAmber),
                                            shape = RoundedCornerShape(7.dp),
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                            modifier = Modifier.fillMaxWidth().height(26.dp)
                                        ) {
                                            Icon(Icons.Default.Replay, contentDescription = null, tint = WarningAmber, modifier = Modifier.size(12.dp))
                                            Spacer(modifier = Modifier.width(3.dp))
                                            Text("Recall", color = WarningAmber, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                DashboardViewTab.PREPARED_INVENTORY -> {
                    val batchDishes = menuItems.filter { it.isBatchProduction }
                    val screenWidthDp = LocalConfiguration.current.screenWidthDp
                    val batchCols = if (screenWidthDp >= 780) 3 else 2
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(batchCols),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (batchDishes.isEmpty()) {
                            item(span = { GridItemSpan(batchCols) }) {
                                Surface(
                                    color = SurfaceWhite,
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, BorderLight),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Icon(Icons.Default.Inventory2, contentDescription = null, tint = TextMuted, modifier = Modifier.size(30.dp))
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text("No Batch-Production Dishes", fontWeight = FontWeight.Bold, color = TextPrimary, fontSize = 13.sp)
                                        Text("Mark items as 'Batch Production' in Menu Manager to track portions here.", fontSize = 11.sp, color = TextSecondary)
                                    }
                                }
                            }
                        } else {
                            gridItems(batchDishes, key = { it.id }) { batchItem ->
                                PreparedBatchCard(item = batchItem, onPrepare = onPrepareBatch, onReduceOrWaste = onReduceOrWasteBatch)
                            }
                        }
                    }
                }
            }
        }
    }

    selectedOrder?.let { currentSel ->
        val freshOrder = orders.firstOrNull { it.orderId == currentSel.orderId } ?: currentSel
        OrderDetailsDialog(
            orderWithItems = freshOrder,
            currentTimeMs = currentTimeMs,
            onUpdateItemStatus = onUpdateItemStatus,
            onBulkUpdateStatus = onBulkUpdateStatus,
            onReprintKot = onReprintKot,
            onDismiss = { selectedOrder = null },
            orderMeta = orderMetaMap[freshOrder.orderId],
            employees = employees,
            currentChefName = profile.displayName,
            currentChefId = profile.uid,
            onAssignChef = onAssignChef,
            onPauseOrder = onPauseOrder,
            onResumeOrder = onResumeOrder,
            onRecallOrder = onRecallOrder,
            onUpdatePriority = onUpdatePriority,
            onUpdateNotes = onUpdateNotes
        )
    }

    if (showWalkInDialog) {
        WalkInOrderDialog(
            onDismiss = { showWalkInDialog = false },
            onSubmitOrder = { table, option, cust, notes, items ->
                onCreateWalkInOrder(table, option, cust, notes, items)
                showWalkInDialog = false
            },
            liveMenuItems = menuItems
        )
    }
}

@Composable
private fun SlimFilterPill(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = if (selected) accent else WarmCreamBackground,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (selected) accent else BorderLight)
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = if (selected) SurfaceWhite else TextPrimary,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun KitchenAllClearCard() {
    Surface(
        color = SurfaceWhite,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, BorderLight),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(vertical = 36.dp, horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(color = CreamBeige, shape = CircleShape, modifier = Modifier.size(42.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Check, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(20.dp))
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text("Kitchen is all clear!", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Text("No active tickets matching this filter.", fontSize = 12.sp, color = TextSecondary)
        }
    }
}

@Composable
private fun StationQueueCard(
    stationName: String,
    entries: List<Pair<KdsOrderWithItems, KitchenOrderItemEntity>>,
    onUpdateItemStatus: (orderId: String, orderItemId: String, newStatus: String, expectedCurrentStatus: String?) -> Unit,
    onSelectOrder: (KdsOrderWithItems) -> Unit
) {
    Surface(
        color = SurfaceWhite,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, BorderLight),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Surface(color = WarmCreamBackground, shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stationName,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text("${entries.size} active", fontSize = 9.sp, color = TextSecondary)
                    }
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .background(if (entries.isNotEmpty()) SuccessGreen else TextMuted.copy(alpha = 0.4f), CircleShape)
                    )
                }
            }

            if (entries.isEmpty()) {
                Text(
                    text = "No items",
                    fontSize = 10.sp,
                    color = TextMuted,
                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 10.dp)
                )
            } else {
                Column(modifier = Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    entries.forEach { (order, item) ->
                        val tbl = order.tableNumber.takeIf { it.isNotBlank() }?.let {
                            "T-${it.removePrefix("Table ").removePrefix("T-")}"
                        } ?: order.orderType
                        Surface(
                            color = WarmCreamBackground,
                            shape = RoundedCornerShape(7.dp),
                            border = BorderStroke(0.7.dp, BorderLight),
                            modifier = Modifier.fillMaxWidth().clickable { onSelectOrder(order) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                    VegNonVegIndicator(isVeg = item.isVeg)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Column {
                                        Text(
                                            text = "${item.count}× ${item.name}",
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 10.sp,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "$tbl • #${order.orderId.takeLast(4).uppercase()}",
                                            fontSize = 8.sp,
                                            color = TextSecondary,
                                            maxLines = 1
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(3.dp))
                                if (item.status == "NOT_STARTED" || item.status == "NEW") {
                                    Surface(
                                        onClick = { onUpdateItemStatus(order.orderId, item.orderItemId, "PREPARING", item.status) },
                                        color = ForestGreen,
                                        shape = RoundedCornerShape(5.dp)
                                    ) {
                                        Text(
                                            text = "▶",
                                            fontSize = 9.sp,
                                            color = SurfaceWhite,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                        )
                                    }
                                } else if (item.status == "PREPARING" || item.status == "COOKING") {
                                    Surface(
                                        onClick = { onUpdateItemStatus(order.orderId, item.orderItemId, "READY", item.status) },
                                        color = SuccessGreen,
                                        shape = RoundedCornerShape(5.dp)
                                    ) {
                                        Text(
                                            text = "✓",
                                            fontSize = 9.sp,
                                            color = SurfaceWhite,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                        )
                                    }
                                } else {
                                    Surface(color = SuccessGreenLight, shape = RoundedCornerShape(4.dp)) {
                                        Text(
                                            text = "OK",
                                            color = SuccessGreen,
                                            fontSize = 8.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreparedBatchCard(
    item: MenuBatchItem,
    onPrepare: (MenuBatchItem, Int) -> Unit,
    onReduceOrWaste: (MenuBatchItem, Int, String, String) -> Unit
) {
    var showAdjustDialog by remember { mutableStateOf<String?>(null) }
    val isOut = item.availableServings <= 0
    val isLow = !isOut && item.availableServings <= item.lowStockThreshold
    val statusColor = when {
        isOut -> ErrorRed
        isLow -> WarningAmber
        else -> SuccessGreen
    }
    val statusBg = when {
        isOut -> ErrorRedLight
        isLow -> WarningAmberLight
        else -> SuccessGreenLight
    }
    val progress = (item.availableServings.toFloat() / item.defaultBatchSize.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)

    Surface(
        color = SurfaceWhite,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, BorderLight),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    VegNonVegIndicator(isVeg = item.isVeg)
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(item.name, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary)
                        Text(item.category, fontSize = 11.sp, color = TextSecondary)
                    }
                }
                Surface(color = statusBg, shape = RoundedCornerShape(5.dp)) {
                    Text(
                        text = when {
                            isOut -> "OUT OF STOCK"
                            isLow -> "LOW STOCK"
                            else -> "IN STOCK"
                        },
                        color = statusColor,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${item.availableServings} left", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = statusColor)
                Text("Batch ${item.defaultBatchSize} • Min ${item.lowStockThreshold}", fontSize = 10.sp, color = TextSecondary)
            }
            Spacer(modifier = Modifier.height(5.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                color = statusColor,
                trackColor = CreamSoftPill
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(
                    onClick = { onPrepare(item, item.defaultBatchSize) },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1.3f),
                    contentPadding = PaddingValues(vertical = 6.dp)
                ) { Text("+${item.defaultBatchSize} Batch", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = SurfaceWhite) }
                OutlinedButton(
                    onClick = { onPrepare(item, 10) },
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, BorderLight),
                    modifier = Modifier.weight(0.7f),
                    contentPadding = PaddingValues(vertical = 6.dp)
                ) { Text("+10", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = ForestGreen) }
                OutlinedButton(
                    onClick = { showAdjustDialog = "waste" },
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.4f)),
                    modifier = Modifier.weight(0.8f),
                    contentPadding = PaddingValues(vertical = 6.dp)
                ) { Text("Waste", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = ErrorRed) }
            }
        }
    }

    showAdjustDialog?.let { mode ->
        var portionsText by remember { mutableStateOf("5") }
        var reasonText by remember { mutableStateOf("End of shift / Spoilage") }
        AlertDialog(
            onDismissRequest = { showAdjustDialog = null },
            containerColor = SurfaceWhite,
            title = { Text("Log Batch Waste • ${item.name}", fontWeight = FontWeight.Bold, color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = portionsText,
                        onValueChange = { portionsText = it },
                        label = { Text("Portions") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = reasonText,
                        onValueChange = { reasonText = it },
                        label = { Text("Reason") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                val p = portionsText.toIntOrNull() ?: 0
                Button(
                    onClick = {
                        if (p > 0) {
                            onReduceOrWaste(item, p, mode, reasonText)
                            showAdjustDialog = null
                        }
                    },
                    enabled = p > 0,
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed)
                ) { Text("Record Waste", color = SurfaceWhite) }
            },
            dismissButton = {
                TextButton(onClick = { showAdjustDialog = null }) { Text("Cancel") }
            }
        )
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
        title = { Text("KDS Sync & Cache Diagnostics", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Connection: $listenerState", color = if (listenerState == "CONNECTED") SuccessGreen else WarningAmber, fontWeight = FontWeight.Bold)
                Text("Restaurant: ${profile.restaurantName} (${profile.tenantId})", color = TextPrimary, fontSize = 13.sp)
                Text("Branch: ${profile.branchId}", color = TextPrimary, fontSize = 13.sp)
                Text("Active Orders: $activeOrdersCount | Cached in Room: $cachedOrdersCount", color = TextPrimary, fontSize = 13.sp)
                Text("Pending Offline Actions: $pendingActionsCount", color = if (pendingActionsCount > 0) WarningAmber else SuccessGreen, fontWeight = FontWeight.Bold)
                if (lastError != null) {
                    Text("Last Error: $lastError", color = ErrorRed, fontSize = 12.sp)
                }
                if (pendingActionsCount > 0) {
                    Button(
                        onClick = onRetryFailed,
                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.padding(top = 6.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Retry Pending Actions Now", color = SurfaceWhite)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = ForestGreen, fontWeight = FontWeight.Bold)
            }
        },
        containerColor = SurfaceWhite,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary
    )
}
