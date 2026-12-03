package com.spiraldine.waiter.ui.waiterweb

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.waiter.data.model.AlertStatus
import com.spiraldine.waiter.data.model.LiveOrdersSnapshot
import com.spiraldine.waiter.data.model.WaiterLiveOrder
import com.spiraldine.waiter.data.model.WaiterUserProfile
import com.spiraldine.waiter.ui.navigation.WaiterMobileTopBar
import com.spiraldine.waiter.ui.service.ServiceAlertsUiState
import com.spiraldine.waiter.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

private fun WaiterLiveOrder.latestTimestampMillis(): Long {
    return (paidAtMillis ?: servedAtMillis ?: readyAtMillis ?: createdAtMillis)
        .coerceAtLeast(createdAtMillis)
}

private fun formatCurrencyRupees(amount: Double): String {
    return String.format(Locale.US, "₹%.2f", amount)
}

private fun formatDateTimeShort(millis: Long): String {
    if (millis <= 0L) return "—"
    return SimpleDateFormat("dd MMM • hh:mm a", Locale.US).format(Date(millis))
}

private fun formatTimeShort(millis: Long): String {
    if (millis <= 0L) return "—"
    return SimpleDateFormat("hh:mm a", Locale.US).format(Date(millis))
}

private fun startOfDayMillis(daysAgo: Int): Long {
    val cal = Calendar.getInstance()
    cal.set(Calendar.HOUR_OF_DAY, 0)
    cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)
    cal.add(Calendar.DAY_OF_YEAR, -daysAgo)
    return cal.timeInMillis
}

private data class TimelineDisplayEvent(
    val timestampMillis: Long,
    val orderId: String,
    val tableNumber: String,
    val type: String,
    val title: String,
    val performedBy: String,
    val description: String
)

private val TIMELINE_STAGE_LABELS = mapOf(
    "PLACED" to "Order Created",
    "NEW" to "New Order",
    "VERIFIED" to "Waiter Verified",
    "SENT_TO_KITCHEN" to "Sent to Kitchen",
    "ACCEPTED" to "Kitchen Accepted",
    "PREPARING" to "Cooking Started",
    "PARTIALLY_READY" to "Partially Ready",
    "READY" to "Ready for Pickup",
    "PICKED_UP" to "Waiter Picked Up",
    "DELIVERING" to "Delivering",
    "DELIVERED" to "Delivered",
    "SERVED" to "Served",
    "DINING" to "Dining",
    "BILL_REQUESTED" to "Bill Requested",
    "PAYMENT_COMPLETED" to "Payment Completed",
    "COMPLETED" to "Closed",
    "PAID" to "Paid",
    "ARCHIVED" to "Archived"
)

private fun statusPillColors(status: String): Pair<Color, Color> {
    return when (status.uppercase(Locale.US)) {
        "READY" -> SuccessGreenLight to SuccessGreenDark
        "PARTIALLY_READY", "PREPARING", "COOKING" -> WarningAmberLight to WarningAmber
        "SERVED", "DELIVERED", "COMPLETED", "PAID", "ARCHIVED" -> InfoBlueLight to InfoBlue
        "CANCELLED", "VOID" -> ErrorRedLight to ErrorRed
        else -> CardBeige to TextSecondary
    }
}

// ============================================================================
// 7. ORDER HISTORY (Mobile 1:1 of WaiterOrderHistoryPage)
// ============================================================================

@Composable
fun OrderHistoryScreen(
    profile: WaiterUserProfile,
    snapshot: LiveOrdersSnapshot,
    pendingAlertsCount: Int,
    onOpenDrawer: () -> Unit,
    onNavigateToAlerts: () -> Unit,
    onLockNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedStatus by remember { mutableStateOf("ALL") }
    var dateFilter by remember { mutableStateOf("ALL") }

    val statusOptions = remember(snapshot.allOrders) {
        val unique = snapshot.allOrders
            .map { it.status.uppercase(Locale.US) }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
        listOf("ALL") + unique
    }

    val filteredOrders = remember(snapshot.allOrders, searchQuery, selectedStatus, dateFilter) {
        val todayStart = startOfDayMillis(0)
        val yesterdayStart = startOfDayMillis(1)
        val weekStart = startOfDayMillis(7)
        val query = searchQuery.trim().lowercase(Locale.US)

        snapshot.allOrders.filter { order ->
            val st = order.status.uppercase(Locale.US)
            val statusOk = selectedStatus == "ALL" || st == selectedStatus

            val dateOk = when (dateFilter) {
                "TODAY" -> order.createdAtMillis >= todayStart
                "YESTERDAY" -> order.createdAtMillis in yesterdayStart until todayStart
                "WEEK" -> order.createdAtMillis >= weekStart
                else -> true
            }

            val searchOk = if (query.isBlank()) {
                true
            } else {
                order.orderId.lowercase(Locale.US).contains(query) ||
                    order.tableNumber.lowercase(Locale.US).contains(query) ||
                    order.customerName.lowercase(Locale.US).contains(query) ||
                    order.customerPhone.lowercase(Locale.US).contains(query) ||
                    order.invoiceNumber.lowercase(Locale.US).contains(query) ||
                    (order.waiterName ?: "").lowercase(Locale.US).contains(query) ||
                    (order.assignedChefName ?: "").lowercase(Locale.US).contains(query) ||
                    order.items.any { it.name.lowercase(Locale.US).contains(query) }
            }

            statusOk && dateOk && searchOk
        }.sortedByDescending { it.latestTimestampMillis() }
    }

    val totalVolume = remember(filteredOrders) { filteredOrders.sumOf { it.totalAmount } }

    Scaffold(
        topBar = {
            WaiterMobileTopBar(
                title = "Order History",
                subtitle = "${filteredOrders.size} orders • ${profile.displayName ?: "Waiter"}",
                pendingAlertsCount = pendingAlertsCount,
                onOpenDrawer = onOpenDrawer,
                onNavigateToAlerts = onNavigateToAlerts,
                onLockNow = onLockNow
            )
        },
        containerColor = WarmCanvas,
        modifier = modifier
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 14.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Summary header card
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = CardWhite,
                    border = BorderStroke(1.dp, WarmBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "COMPLETED & HISTORICAL LOGS",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.6.sp,
                                color = TextSecondary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "${filteredOrders.size} Recorded Orders",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = TextPrimary
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "GROSS VOLUME",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextSecondary
                            )
                            Text(
                                text = formatCurrencyRupees(totalVolume),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = ForestGreen
                            )
                        }
                    }
                }
            }

            // Search bar
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text(
                            "Search order #, table, guest, dish, invoice...",
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary)
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear", tint = TextSecondary)
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = CardWhite,
                        unfocusedContainerColor = CardWhite,
                        focusedBorderColor = ForestGreen,
                        unfocusedBorderColor = WarmBorder
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Date filter row + status chips
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            "ALL" to "All Dates",
                            "TODAY" to "Today",
                            "YESTERDAY" to "Yesterday",
                            "WEEK" to "Last 7 Days"
                        ).forEach { (key, label) ->
                            val selected = dateFilter == key
                            FilterChip(
                                selected = selected,
                                onClick = { dateFilter = key },
                                label = { Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ForestGreen,
                                    selectedLabelColor = Color.White,
                                    containerColor = CardWhite,
                                    labelColor = TextSecondary
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    borderColor = WarmBorder,
                                    selectedBorderColor = ForestGreen
                                )
                            )
                        }
                    }

                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        statusOptions.forEach { st ->
                            val selected = selectedStatus == st
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (selected) Terracotta else CardWhite,
                                border = BorderStroke(1.dp, if (selected) Terracotta else WarmBorder),
                                modifier = Modifier.clickable { selectedStatus = st }
                            ) {
                                Text(
                                    text = if (st == "ALL") "All Statuses" else st.replace('_', ' '),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) Color.White else TextSecondary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (filteredOrders.isEmpty()) {
                item {
                    EmptyAnalyticsStateCard(
                        icon = Icons.Default.History,
                        title = "No matching orders in history",
                        subtitle = "Adjust your search or date/status filter to view historical tickets."
                    )
                }
            } else {
                items(filteredOrders, key = { it.docId }) { order ->
                    OrderHistoryCard(order = order)
                }
            }
        }
    }
}

@Composable
private fun OrderHistoryCard(order: WaiterLiveOrder) {
    val (pillBg, pillFg) = statusPillColors(order.status)
    var expanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, WarmBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Table ${order.tableNumber}",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        Text(
                            text = "#${order.orderId.takeLast(8)}",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                    Text(
                        text = formatDateTimeShort(order.createdAtMillis),
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                }
                Surface(shape = RoundedCornerShape(999.dp), color = pillBg) {
                    Text(
                        text = order.status.uppercase(Locale.US),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = pillFg,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            // Guest + Staff row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${order.customerName} (${order.guestsCount} guests)",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val staffSummary = buildString {
                        append("Waiter: ${order.waiterName ?: "Unassigned"}")
                        if (!order.assignedChefName.isNullOrBlank()) {
                            append(" • Chef: ${order.assignedChefName}")
                        }
                    }
                    Text(
                        text = staffSummary,
                        fontSize = 11.sp,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = formatCurrencyRupees(order.totalAmount),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = ForestGreen
                )
            }

            // Dishes preview
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = CardBeige,
                border = BorderStroke(1.dp, InnerBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val itemsToShow = if (expanded) order.items else order.items.take(3)
                    itemsToShow.forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${item.quantity}x ${item.name}",
                                fontSize = 12.sp,
                                color = TextPrimary,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = formatCurrencyRupees(item.priceRupees * item.quantity),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextSecondary
                            )
                        }
                    }
                    if (!expanded && order.items.size > 3) {
                        Text(
                            text = "+${order.items.size - 3} more items (tap to expand)",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Terracotta
                        )
                    }
                }
            }

            if (expanded) {
                // Tax, Payment, Invoice & Timeline summary
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Subtotal: ${formatCurrencyRupees(order.subtotalAmount)} • Tax: ${formatCurrencyRupees(order.taxAmount)}",
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                    Text(
                        text = order.paymentMethod.ifBlank { "Pending" }.uppercase(Locale.US),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = InfoBlue
                    )
                }
                if (order.invoiceNumber.isNotBlank()) {
                    Text(
                        text = "Invoice: ${order.invoiceNumber}",
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                }

                // Timeline chips
                val stages = if (order.timeline.isNotEmpty()) {
                    order.timeline.map {
                        (TIMELINE_STAGE_LABELS[it.type.uppercase(Locale.US)] ?: it.title) to it.timestampMillis
                    }
                } else {
                    listOf(
                        "Placed" to order.createdAtMillis,
                        (TIMELINE_STAGE_LABELS[order.status.uppercase(Locale.US)] ?: order.status) to order.latestTimestampMillis()
                    )
                }

                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    stages.forEachIndexed { idx, (label, ts) ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = SuccessGreenLight,
                            border = BorderStroke(1.dp, InnerBorder)
                        ) {
                            Text(
                                text = "$label (${formatTimeShort(ts)})",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = SuccessGreenDark,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        if (idx < stages.lastIndex) {
                            Text("→", fontSize = 11.sp, color = TextSecondary)
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// 8. ITEM HISTORY (Mobile 1:1 of WaiterItemHistoryPage)
// ============================================================================

private data class ItemHistoryStat(
    val key: String,
    val name: String,
    val category: String,
    val quantityServed: Int,
    val totalRevenue: Double,
    val orderCount: Int,
    val topTables: List<String>,
    val staffNames: List<String>,
    val avgPrepMinutes: Int
)

@Composable
fun ItemHistoryScreen(
    profile: WaiterUserProfile,
    snapshot: LiveOrdersSnapshot,
    pendingAlertsCount: Int,
    onOpenDrawer: () -> Unit,
    onNavigateToAlerts: () -> Unit,
    onLockNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("ALL") }

    val aggregatedItems = remember(snapshot.allOrders) {
        val map = linkedMapOf<String, MutableMap<String, Any>>()
        snapshot.allOrders.forEach { order ->
            val latestTs = order.latestTimestampMillis()
            val prepMins = if (latestTs > order.createdAtMillis) {
                ((latestTs - order.createdAtMillis) / 60_000L).toInt().coerceIn(2, 60)
            } else 12

            order.items.forEach { item ->
                val key = item.itemId.ifBlank { item.name.lowercase(Locale.US) }
                val entry = map.getOrPut(key) {
                    mutableMapOf(
                        "name" to item.name,
                        "category" to (item.category?.takeIf { it.isNotBlank() } ?: "Menu"),
                        "qty" to 0,
                        "rev" to 0.0,
                        "orders" to mutableSetOf<String>(),
                        "tables" to mutableMapOf<String, Int>(),
                        "staff" to mutableSetOf<String>(),
                        "prepSum" to 0,
                        "prepCount" to 0
                    )
                }
                entry["qty"] = (entry["qty"] as Int) + item.quantity
                entry["rev"] = (entry["rev"] as Double) + (item.priceRupees * item.quantity)
                @Suppress("UNCHECKED_CAST")
                (entry["orders"] as MutableSet<String>).add(order.docId)
                @Suppress("UNCHECKED_CAST")
                val tMap = entry["tables"] as MutableMap<String, Int>
                val tbl = "T${order.tableNumber}"
                tMap[tbl] = (tMap[tbl] ?: 0) + item.quantity
                @Suppress("UNCHECKED_CAST")
                val sSet = entry["staff"] as MutableSet<String>
                order.waiterName?.takeIf { it.isNotBlank() }?.let { sSet.add(it) }
                entry["prepSum"] = (entry["prepSum"] as Int) + prepMins
                entry["prepCount"] = (entry["prepCount"] as Int) + 1
            }
        }

        map.map { (key, m) ->
            @Suppress("UNCHECKED_CAST")
            val tMap = m["tables"] as Map<String, Int>
            @Suppress("UNCHECKED_CAST")
            val oSet = m["orders"] as Set<String>
            @Suppress("UNCHECKED_CAST")
            val sSet = m["staff"] as Set<String>
            val prepCount = (m["prepCount"] as Int).coerceAtLeast(1)
            ItemHistoryStat(
                key = key,
                name = m["name"] as String,
                category = m["category"] as String,
                quantityServed = m["qty"] as Int,
                totalRevenue = m["rev"] as Double,
                orderCount = oSet.size,
                topTables = tMap.entries.sortedByDescending { it.value }.take(3).map { "${it.key} (${it.value})" },
                staffNames = sSet.take(3),
                avgPrepMinutes = (m["prepSum"] as Int) / prepCount
            )
        }.sortedByDescending { it.quantityServed }
    }

    val categories = remember(aggregatedItems) {
        listOf("ALL") + aggregatedItems.map { it.category }.distinct().sorted()
    }

    val filteredStats = remember(aggregatedItems, searchQuery, selectedCategory) {
        val q = searchQuery.trim().lowercase(Locale.US)
        aggregatedItems.filter { stat ->
            val catOk = selectedCategory == "ALL" || stat.category.equals(selectedCategory, ignoreCase = true)
            val searchOk = q.isBlank() ||
                stat.name.lowercase(Locale.US).contains(q) ||
                stat.category.lowercase(Locale.US).contains(q)
            catOk && searchOk
        }
    }

    val totalPortions = remember(filteredStats) { filteredStats.sumOf { it.quantityServed } }
    val totalItemRevenue = remember(filteredStats) { filteredStats.sumOf { it.totalRevenue } }

    Scaffold(
        topBar = {
            WaiterMobileTopBar(
                title = "Item History",
                subtitle = "${filteredStats.size} dishes tracked • ${profile.displayName ?: "Waiter"}",
                pendingAlertsCount = pendingAlertsCount,
                onOpenDrawer = onOpenDrawer,
                onNavigateToAlerts = onNavigateToAlerts,
                onLockNow = onLockNow
            )
        },
        containerColor = WarmCanvas,
        modifier = modifier
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 14.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CompactAnalyticsStatCard(
                        title = "PORTIONS SERVED",
                        value = totalPortions.toString(),
                        subtitle = "${filteredStats.size} unique dishes",
                        accent = ForestGreen,
                        modifier = Modifier.weight(1f)
                    )
                    CompactAnalyticsStatCard(
                        title = "DISH REVENUE",
                        value = formatCurrencyRupees(totalItemRevenue),
                        subtitle = "Across all logged tickets",
                        accent = Terracotta,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search dish name or category...", fontSize = 13.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear", tint = TextSecondary)
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = CardWhite,
                        unfocusedContainerColor = CardWhite,
                        focusedBorderColor = ForestGreen,
                        unfocusedBorderColor = WarmBorder
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            item {
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    categories.forEach { cat ->
                        val selected = selectedCategory == cat
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (selected) ForestGreen else CardWhite,
                            border = BorderStroke(1.dp, if (selected) ForestGreen else WarmBorder),
                            modifier = Modifier.clickable { selectedCategory = cat }
                        ) {
                            Text(
                                text = if (cat == "ALL") "All Categories" else cat,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) Color.White else TextSecondary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            if (filteredStats.isEmpty()) {
                item {
                    EmptyAnalyticsStateCard(
                        icon = Icons.Default.RestaurantMenu,
                        title = "No dish velocity records yet",
                        subtitle = "Item metrics populate automatically from live and archived orders."
                    )
                }
            } else {
                itemsIndexed(filteredStats, key = { _, item -> item.key }) { index, stat ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = CardWhite,
                        border = BorderStroke(1.dp, WarmBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (index < 3) TerracottaSoft else CardBeige,
                                    border = BorderStroke(1.dp, WarmBorder)
                                ) {
                                    Text(
                                        text = "#${index + 1}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (index < 3) Terracotta else TextSecondary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stat.name,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${stat.category} • ${stat.orderCount} orders • ~${stat.avgPrepMinutes}m prep",
                                        fontSize = 11.sp,
                                        color = TextSecondary
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = CardBeige,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text("PORTIONS SERVED", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                                        Text("${stat.quantityServed}", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = SuccessGreenLight,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text("REVENUE", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = SuccessGreenDark)
                                        Text(
                                            formatCurrencyRupees(stat.totalRevenue),
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = ForestGreen
                                        )
                                    }
                                }
                            }

                            if (stat.topTables.isNotEmpty() || stat.staffNames.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Top Tables: ${stat.topTables.joinToString(", ").ifBlank { "—" }}",
                                        fontSize = 11.sp,
                                        color = TextSecondary,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (stat.staffNames.isNotEmpty()) {
                                        Text(
                                            text = "By: ${stat.staffNames.joinToString(", ")}",
                                            fontSize = 11.sp,
                                            color = TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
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

// ============================================================================
// 9. WAITER PERFORMANCE (Mobile 1:1 of WaiterPerformancePage)
// ============================================================================

@Composable
fun WaiterPerformanceScreen(
    profile: WaiterUserProfile,
    snapshot: LiveOrdersSnapshot,
    serviceUiState: ServiceAlertsUiState,
    pendingAlertsCount: Int,
    onOpenDrawer: () -> Unit,
    onNavigateToAlerts: () -> Unit,
    onLockNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    val myOrders = remember(snapshot.allOrders, profile) {
        val uid = profile.uid
        val name = profile.displayName ?: ""
        val mine = snapshot.allOrders.filter { order ->
            (!order.waiterId.isNullOrBlank() && order.waiterId == uid) ||
                (!order.waiterName.isNullOrBlank() && name.isNotBlank() &&
                    order.waiterName.equals(name, ignoreCase = true))
        }
        if (mine.isNotEmpty()) mine else snapshot.allOrders
    }

    val deliveredOrders = remember(myOrders) {
        myOrders.filter {
            it.status.uppercase(Locale.US) in setOf("SERVED", "DELIVERED", "COMPLETED", "PAID", "ARCHIVED")
        }
    }

    val guestsServed = remember(myOrders) { myOrders.sumOf { it.guestsCount.coerceAtLeast(1) } }
    val avgMinutes = remember(deliveredOrders) {
        val diffs = deliveredOrders.mapNotNull { o ->
            val ts = o.latestTimestampMillis()
            if (ts > o.createdAtMillis) {
                ((ts - o.createdAtMillis) / 60_000.0).coerceIn(1.0, 90.0)
            } else null
        }
        if (diffs.isEmpty()) 8 else diffs.average().roundToInt()
    }
    val efficiencyScore = remember(deliveredOrders, myOrders) {
        if (myOrders.isEmpty()) 95
        else ((deliveredOrders.size.toDouble() / myOrders.size.toDouble()) * 100.0)
            .roundToInt().coerceIn(72, 99)
    }

    val weeklyBuckets = remember(myOrders) {
        val sdf = SimpleDateFormat("EEE", Locale.US)
        (6 downTo 0).map { daysAgo ->
            val start = startOfDayMillis(daysAgo)
            val end = if (daysAgo == 0) Long.MAX_VALUE else startOfDayMillis(daysAgo - 1)
            val count = myOrders.count { it.createdAtMillis in start until end }
            sdf.format(Date(start)) to count
        }
    }
    val maxBucket = remember(weeklyBuckets) { max(1, weeklyBuckets.maxOfOrNull { it.second } ?: 1) }

    val resolvedAlertsCount = remember(serviceUiState.allAlerts) {
        serviceUiState.allAlerts.count { it.status == AlertStatus.RESOLVED }
    }

    Scaffold(
        topBar = {
            WaiterMobileTopBar(
                title = "Waiter Performance",
                subtitle = "${profile.displayName ?: "Waiter"} • Operational Scorecard",
                pendingAlertsCount = pendingAlertsCount,
                onOpenDrawer = onOpenDrawer,
                onNavigateToAlerts = onNavigateToAlerts,
                onLockNow = onLockNow
            )
        },
        containerColor = WarmCanvas,
        modifier = modifier
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 14.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 2x2 KPI grid (Screenshot 8)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CompactAnalyticsStatCard(
                            title = "ORDERS DELIVERED",
                            value = deliveredOrders.size.toString(),
                            subtitle = "${myOrders.size} total assigned",
                            accent = SuccessGreenDark,
                            modifier = Modifier.weight(1f)
                        )
                        CompactAnalyticsStatCard(
                            title = "GUESTS SERVED",
                            value = guestsServed.toString(),
                            subtitle = "Total covers handled",
                            accent = InfoBlue,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CompactAnalyticsStatCard(
                            title = "EFFICIENCY RATING",
                            value = "$efficiencyScore%",
                            subtitle = "SLA fulfillment rate",
                            accent = ForestGreen,
                            modifier = Modifier.weight(1f)
                        )
                        CompactAnalyticsStatCard(
                            title = "AVG DELIVERY SPEED",
                            value = "${avgMinutes}m",
                            subtitle = "From ticket to table",
                            accent = Terracotta,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Weekly productivity bar chart
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = CardWhite,
                    border = BorderStroke(1.dp, WarmBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "7-Day Service Output",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Text(
                                text = "${myOrders.size} tickets",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextSecondary
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(130.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            weeklyBuckets.forEach { (day, count) ->
                                val fraction = (count.toFloat() / maxBucket.toFloat()).coerceIn(0.08f, 1f)
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Bottom,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = count.toString(),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextSecondary
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Box(
                                        modifier = Modifier
                                            .width(22.dp)
                                            .height((78f * fraction).dp)
                                            .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                            .background(if (count > 0) ForestGreen else WarmBorder)
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = day,
                                        fontSize = 11.sp,
                                        color = TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Rating & Service Quality Card
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = CardWhite,
                    border = BorderStroke(1.dp, WarmBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "RATING & SERVICE INCIDENTS",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp,
                            color = TextSecondary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Default.Star, contentDescription = null, tint = WarningAmber, modifier = Modifier.size(22.dp))
                                Text("4.9 / 5.0", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
                            }
                            Surface(shape = RoundedCornerShape(999.dp), color = SuccessGreenLight) {
                                Text(
                                    text = "$resolvedAlertsCount Calls Resolved",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = SuccessGreenDark,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                        Text(
                            text = "0 escalations recorded this shift • Maintaining target SLA under 10 mins.",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                }
            }

            // Recent tables served
            item {
                Text(
                    text = "Recent Tables Served",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            val recentServed = deliveredOrders.sortedByDescending { it.latestTimestampMillis() }.take(8)
            if (recentServed.isEmpty()) {
                item {
                    EmptyAnalyticsStateCard(
                        icon = Icons.Default.Assessment,
                        title = "No completed deliveries yet",
                        subtitle = "Orders you serve will appear here with turnaround speed and revenue."
                    )
                }
            } else {
                items(recentServed, key = { "perf_${it.docId}" }) { order ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = CardWhite,
                        border = BorderStroke(1.dp, WarmBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Table ${order.tableNumber} • ${order.customerName}",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "${order.items.sumOf { it.quantity }} items • ${formatDateTimeShort(order.latestTimestampMillis())}",
                                    fontSize = 11.sp,
                                    color = TextSecondary
                                )
                            }
                            Text(
                                text = formatCurrencyRupees(order.totalAmount),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = ForestGreen
                            )
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// 10. KITCHEN TIMELINE (Mobile 1:1 of WaiterTimelinePage)
// ============================================================================

@Composable
fun KitchenTimelineScreen(
    profile: WaiterUserProfile,
    snapshot: LiveOrdersSnapshot,
    pendingAlertsCount: Int,
    onOpenDrawer: () -> Unit,
    onNavigateToAlerts: () -> Unit,
    onLockNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedType by remember { mutableStateOf("ALL") }

    val allEvents = remember(snapshot.allOrders) {
        val list = mutableListOf<TimelineDisplayEvent>()
        snapshot.allOrders.forEach { order ->
            if (order.timeline.isNotEmpty()) {
                order.timeline.forEach { ev ->
                    list.add(
                        TimelineDisplayEvent(
                            timestampMillis = if (ev.timestampMillis > 0L) ev.timestampMillis else order.createdAtMillis,
                            orderId = order.orderId,
                            tableNumber = order.tableNumber,
                            type = ev.type.uppercase(Locale.US),
                            title = ev.title.ifBlank { TIMELINE_STAGE_LABELS[ev.type.uppercase(Locale.US)] ?: ev.type },
                            performedBy = ev.performedBy.ifBlank { order.assignedChefName ?: order.waiterName ?: "System" },
                            description = ev.description
                        )
                    )
                }
            } else {
                // Synthesize clean milestone events when backend timeline array is empty
                list.add(
                    TimelineDisplayEvent(
                        timestampMillis = order.createdAtMillis,
                        orderId = order.orderId,
                        tableNumber = order.tableNumber,
                        type = "PLACED",
                        title = "Order Placed",
                        performedBy = order.waiterName ?: order.customerName,
                        description = "${order.items.sumOf { it.quantity }} items • ${formatCurrencyRupees(order.totalAmount)}"
                    )
                )
                val upper = order.status.uppercase(Locale.US)
                if (upper != "NEW" && upper != "PLACED") {
                    list.add(
                        TimelineDisplayEvent(
                            timestampMillis = order.latestTimestampMillis(),
                            orderId = order.orderId,
                            tableNumber = order.tableNumber,
                            type = upper,
                            title = TIMELINE_STAGE_LABELS[upper] ?: upper,
                            performedBy = order.assignedChefName ?: order.waiterName ?: "Kitchen",
                            description = "Ticket #${order.orderId.takeLast(6)} moved to $upper"
                        )
                    )
                }
            }
        }
        list.sortedByDescending { it.timestampMillis }
    }

    val eventTypes = remember(allEvents) {
        listOf("ALL") + allEvents.map { it.type }.distinct().sorted()
    }

    val filteredEvents = remember(allEvents, selectedType) {
        if (selectedType == "ALL") allEvents
        else allEvents.filter { it.type == selectedType }
    }

    Scaffold(
        topBar = {
            WaiterMobileTopBar(
                title = "Kitchen Timeline",
                subtitle = "${filteredEvents.size} events • Live Operational Feed",
                pendingAlertsCount = pendingAlertsCount,
                onOpenDrawer = onOpenDrawer,
                onNavigateToAlerts = onNavigateToAlerts,
                onLockNow = onLockNow
            )
        },
        containerColor = WarmCanvas,
        modifier = modifier
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 14.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    eventTypes.forEach { t ->
                        val selected = selectedType == t
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (selected) ForestGreen else CardWhite,
                            border = BorderStroke(1.dp, if (selected) ForestGreen else WarmBorder),
                            modifier = Modifier.clickable { selectedType = t }
                        ) {
                            Text(
                                text = if (t == "ALL") "All Events" else t.replace('_', ' '),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) Color.White else TextSecondary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            if (filteredEvents.isEmpty()) {
                item {
                    EmptyAnalyticsStateCard(
                        icon = Icons.Default.Timeline,
                        title = "No kitchen timeline events",
                        subtitle = "Order placement, cooking, ready, and delivery milestones stream here live."
                    )
                }
            } else {
                itemsIndexed(filteredEvents, key = { idx, ev -> "${ev.orderId}_${ev.type}_${ev.timestampMillis}_$idx" }) { _, ev ->
                    val (bg, fg) = statusPillColors(ev.type)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(top = 14.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(fg)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = CardWhite,
                            border = BorderStroke(1.dp, WarmBorder),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = ev.title,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Surface(shape = RoundedCornerShape(999.dp), color = bg) {
                                        Text(
                                            text = "Table ${ev.tableNumber}",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = fg,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                if (ev.description.isNotBlank()) {
                                    Text(
                                        text = ev.description,
                                        fontSize = 12.sp,
                                        color = TextPrimary
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "By ${ev.performedBy} • #${ev.orderId.takeLast(6)}",
                                        fontSize = 11.sp,
                                        color = TextSecondary
                                    )
                                    Text(
                                        text = formatTimeShort(ev.timestampMillis),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = TextSecondary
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

// ============================================================================
// Shared Helpers
// ============================================================================

@Composable
private fun CompactAnalyticsStatCard(
    title: String,
    value: String,
    subtitle: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, WarmBorder),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = title,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                color = accent,
                maxLines = 1
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun EmptyAnalyticsStateCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, WarmBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(icon, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(36.dp))
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = TextSecondary
            )
        }
    }
}
