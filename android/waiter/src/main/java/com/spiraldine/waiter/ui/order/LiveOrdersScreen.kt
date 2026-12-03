package com.spiraldine.waiter.ui.order

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import com.spiraldine.waiter.data.model.LiveOrdersSnapshot
import com.spiraldine.waiter.data.model.WaiterLiveOrder
import com.spiraldine.waiter.data.model.WaiterTable
import com.spiraldine.waiter.ui.theme.*
import java.util.Locale

private enum class LiveOrderFilter {
    ALL, READY, PREPARING, SERVED, COMPLETED
}

/**
 * Mobile conversion of Web Waiter's WaiterLiveOrdersPage.tsx.
 * Displays real-time kitchen orders, item readiness, and one-tap "Serve Food to Table".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveOrdersScreen(
    snapshot: LiveOrdersSnapshot,
    tables: List<WaiterTable>,
    servingOrderId: String?,
    onOpenDrawer: () -> Unit,
    onNavigateToAlerts: () -> Unit,
    onServeOrderClick: (WaiterLiveOrder) -> Unit,
    onBillTableClick: (WaiterTable) -> Unit,
    onLockNow: () -> Unit,
    totalPendingAlertsCount: Int,
    modifier: Modifier = Modifier
) {
    var selectedFilter by remember { mutableStateOf(LiveOrderFilter.ALL) }
    var searchQuery by remember { mutableStateOf("") }

    val readyList = snapshot.activeOrders.filter { it.isReadyForPickup }
    val cookingList = snapshot.activeOrders.filter { !it.isReadyForPickup && !it.isServed }
    val servedList = snapshot.activeOrders.filter { it.isServed }

    val displayedOrders = remember(snapshot, selectedFilter, searchQuery) {
        val base = when (selectedFilter) {
            LiveOrderFilter.ALL -> snapshot.activeOrders
            LiveOrderFilter.READY -> readyList
            LiveOrderFilter.PREPARING -> cookingList
            LiveOrderFilter.SERVED -> servedList
            LiveOrderFilter.COMPLETED -> snapshot.completedOrders
        }
        val q = searchQuery.trim()
        if (q.isEmpty()) base else base.filter {
            it.tableNumber.contains(q, ignoreCase = true) ||
                it.orderId.contains(q, ignoreCase = true) ||
                it.items.any { item -> item.name.contains(q, ignoreCase = true) }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) {
                        Icon(Icons.Default.Menu, contentDescription = "Menu", tint = TextPrimary)
                    }
                },
                title = {
                    Column {
                        Text(
                            text = "Live Kitchen Orders",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = TextPrimary
                        )
                        Text(
                            text = "${readyList.size} ready • ${cookingList.size} cooking • ${servedList.size} served",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onNavigateToAlerts) {
                        Box {
                            Icon(Icons.Default.Notifications, contentDescription = "Alerts", tint = ForestGreen)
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
                    IconButton(onClick = onLockNow) {
                        Icon(Icons.Default.Lock, contentDescription = "Lock", tint = TextPrimary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = CardWhite)
            )
        },
        containerColor = WarmCanvas
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp)
        ) {
            Spacer(modifier = Modifier.height(10.dp))

            // Quick Summary Filter Chips (Wrapped FlowRow - Zero Horizontal Scrolling)
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OrderFilterPill(
                    label = "All Active (${snapshot.activeOrders.size})",
                    selected = selectedFilter == LiveOrderFilter.ALL,
                    selectedColor = Terracotta,
                    onClick = { selectedFilter = LiveOrderFilter.ALL }
                )
                OrderFilterPill(
                    label = "Food Ready (${readyList.size})",
                    selected = selectedFilter == LiveOrderFilter.READY,
                    selectedColor = SuccessGreen,
                    onClick = { selectedFilter = LiveOrderFilter.READY }
                )
                OrderFilterPill(
                    label = "Cooking (${cookingList.size})",
                    selected = selectedFilter == LiveOrderFilter.PREPARING,
                    selectedColor = WarningAmber,
                    onClick = { selectedFilter = LiveOrderFilter.PREPARING }
                )
                OrderFilterPill(
                    label = "Served (${servedList.size})",
                    selected = selectedFilter == LiveOrderFilter.SERVED,
                    selectedColor = ForestGreen,
                    onClick = { selectedFilter = LiveOrderFilter.SERVED }
                )
                OrderFilterPill(
                    label = "Completed (${snapshot.completedOrders.size})",
                    selected = selectedFilter == LiveOrderFilter.COMPLETED,
                    selectedColor = TextPrimary,
                    onClick = { selectedFilter = LiveOrderFilter.COMPLETED }
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search order ID, dish, table...", fontSize = 13.sp, color = TextMuted) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextMuted) },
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

            Spacer(modifier = Modifier.height(12.dp))

            if (displayedOrders.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = SuccessGreen,
                            modifier = Modifier.size(56.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "No Orders in This Queue",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Orders placed by waiters or diners sync here in real time.",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 20.dp)
                ) {
                    items(displayedOrders, key = { it.docId }) { order ->
                        val matchingTable = tables.firstOrNull { tbl ->
                            tbl.id == order.tableId ||
                                tbl.tableNumber.replace("Table ", "", ignoreCase = true)
                                    .trim().equals(order.tableNumber, ignoreCase = true)
                        }
                        val isServing = servingOrderId == order.docId || servingOrderId == order.orderId

                        LiveOrderCard(
                            order = order,
                            isServing = isServing,
                            onServeClick = { onServeOrderClick(order) },
                            onBillClick = if (matchingTable != null && order.isServed && !order.isPaid) {
                                { onBillTableClick(matchingTable) }
                            } else null
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveOrderCard(
    order: WaiterLiveOrder,
    isServing: Boolean,
    onServeClick: () -> Unit,
    onBillClick: (() -> Unit)?
) {
    val isReady = order.isReadyForPickup
    val isServed = order.isServed

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CardWhite),
        border = BorderStroke(if (isReady) 1.5.dp else 1.dp, if (isReady) SuccessGreen else WarmBorder)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .background(ForestGreen, RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "Table ${order.tableNumber}",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "#${order.orderId.takeLast(6)}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextMuted
                    )
                }

                val (stText, stBg, stFg) = when {
                    isReady -> Triple("FOOD READY", SuccessGreenLight, SuccessGreen)
                    isServed -> Triple(if (order.isPaid) "SERVED • PAID" else "SERVED", SuccessGreenLight, SuccessGreenDark)
                    order.normalizedStatus == "PREPARING" -> Triple("COOKING", WarningAmberLight, WarningAmber)
                    else -> Triple(order.normalizedStatus, InfoBlueLight, InfoBlue)
                }

                Box(
                    modifier = Modifier
                        .background(stBg, RoundedCornerShape(50))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = stText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = stFg
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Items list
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CardBeige, RoundedCornerShape(10.dp))
                    .border(1.dp, InnerBorder, RoundedCornerShape(10.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                order.items.forEach { item ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${item.quantity}x ${item.name}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (!item.station.isNullOrBlank()) {
                            Text(
                                text = item.station,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextSecondary
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${order.customerName} • ${formatElapsed(order.createdAtMillis)}",
                    fontSize = 11.sp,
                    color = TextSecondary
                )
                Text(
                    text = "₹${String.format(Locale.US, "%.2f", order.totalAmount)}",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = ForestGreen
                )
            }

            if (isReady) {
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onServeClick,
                    enabled = !isServing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldServe)
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isServing) "Marking Served..." else "Serve Food to Table ${order.tableNumber}",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            } else if (onBillClick != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onBillClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)
                ) {
                    Icon(Icons.Default.ReceiptLong, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Payment / Settle Bill", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun OrderFilterPill(
    label: String,
    selected: Boolean,
    selectedColor: Color,
    onClick: () -> Unit
) {
    val bg = if (selected) selectedColor else CardWhite
    val fg = if (selected) Color.White else TextSecondary
    val border = if (selected) selectedColor else WarmBorder

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(text = label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = fg)
    }
}

private fun formatElapsed(millis: Long): String {
    if (millis <= 0) return "Just now"
    val mins = ((System.currentTimeMillis() - millis) / 60_000L).coerceAtLeast(0L)
    return when {
        mins < 1 -> "Just now"
        mins < 60 -> "${mins}m ago"
        else -> "${mins / 60}h ${mins % 60}m ago"
    }
}
