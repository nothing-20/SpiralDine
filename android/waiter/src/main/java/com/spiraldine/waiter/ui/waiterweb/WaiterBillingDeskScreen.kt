package com.spiraldine.waiter.ui.waiterweb

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.waiter.data.model.LiveOrdersSnapshot
import com.spiraldine.waiter.data.model.WaiterTable
import com.spiraldine.waiter.data.model.WaiterUserProfile
import com.spiraldine.waiter.ui.navigation.WaiterMobileTopBar
import com.spiraldine.waiter.ui.theme.*
import java.util.Locale

/**
 * Mobile conversion of Web Waiter's Waiter Billing Desk (Screenshot 5).
 */
@Composable
fun WaiterBillingDeskScreen(
    profile: WaiterUserProfile,
    tables: List<WaiterTable>,
    liveOrdersSnapshot: LiveOrdersSnapshot,
    pendingAlertsCount: Int,
    onOpenDrawer: () -> Unit,
    onNavigateToAlerts: () -> Unit,
    onLockNow: () -> Unit,
    onOpenTableBilling: (WaiterTable) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableStateOf(0) } // 0 = Pending Bills, 1 = Settled Today
    var searchQuery by remember { mutableStateOf("") }

    val pendingOrders = remember(liveOrdersSnapshot) {
        liveOrdersSnapshot.activeOrders.filter { !it.isPaid }
    }
    val settledOrders = remember(liveOrdersSnapshot) {
        liveOrdersSnapshot.completedOrders.filter { it.isPaid }
    }

    val displayedOrders = remember(selectedTab, searchQuery, pendingOrders, settledOrders) {
        val base = if (selectedTab == 0) pendingOrders else settledOrders
        val q = searchQuery.trim()
        if (q.isEmpty()) base else base.filter {
            it.tableNumber.contains(q, ignoreCase = true) ||
                it.customerName.contains(q, ignoreCase = true) ||
                it.orderId.contains(q, ignoreCase = true)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            WaiterMobileTopBar(
                title = "Waiter Billing Desk",
                subtitle = "POS & Table Settlement",
                pendingAlertsCount = pendingAlertsCount,
                onOpenDrawer = onOpenDrawer,
                onNavigateToAlerts = onNavigateToAlerts,
                onLockNow = onLockNow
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

            // 3 Summary Cards (Full-width 3-column grid - Zero horizontal scrolling)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                BillingSummaryCard(
                    title = "PENDING BILLS",
                    value = "₹${String.format(Locale.US, "%.0f", liveOrdersSnapshot.pendingBillsTotalRupees)}",
                    subtitle = "${pendingOrders.size} active",
                    accent = Terracotta,
                    modifier = Modifier.weight(1f)
                )
                BillingSummaryCard(
                    title = "SETTLED TODAY",
                    value = "₹${String.format(Locale.US, "%.0f", liveOrdersSnapshot.settledTodayTotalRupees)}",
                    subtitle = "${liveOrdersSnapshot.settledTodayCount} paid",
                    accent = SuccessGreen,
                    modifier = Modifier.weight(1f)
                )
                BillingSummaryCard(
                    title = "METHODS",
                    value = "UPI • Cash",
                    subtitle = "Card & Ledger",
                    accent = ForestGreen,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Switcher Pills
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BillingTabPill(
                    label = "Pending Bills (${pendingOrders.size})",
                    selected = selectedTab == 0,
                    activeColor = Terracotta,
                    onClick = { selectedTab = 0 }
                )
                BillingTabPill(
                    label = "Settled Today (${settledOrders.size})",
                    selected = selectedTab == 1,
                    activeColor = ForestGreen,
                    onClick = { selectedTab = 1 }
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search table #, guest, or order ID...", fontSize = 13.sp, color = TextMuted) },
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
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = CardWhite),
                    border = BorderStroke(1.dp, WarmBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Default.ReceiptLong, contentDescription = null, tint = Terracotta, modifier = Modifier.size(40.dp))
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = if (selectedTab == 0) "No pending bills right now" else "No settled bills found",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Tables requesting checkout or with active served orders appear here.",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 20.dp)
                ) {
                    items(displayedOrders, key = { it.docId }) { order ->
                        val matchingTable = tables.firstOrNull { tbl ->
                            tbl.id == order.tableId ||
                                tbl.tableNumber.replace("Table ", "", ignoreCase = true)
                                    .trim().equals(order.tableNumber, ignoreCase = true)
                        }
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = CardWhite),
                            border = BorderStroke(1.dp, WarmBorder),
                            modifier = Modifier.fillMaxWidth()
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
                                            Text("Table ${order.tableNumber}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = order.customerName,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            color = TextPrimary
                                        )
                                    }
                                    Text(
                                        text = "₹${String.format(Locale.US, "%.2f", order.totalAmount)}",
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 16.sp,
                                        color = if (order.isPaid) SuccessGreen else Terracotta
                                    )
                                }

                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "#${order.orderId.takeLast(8)} • ${order.totalItemCount} items • ${order.normalizedStatus}",
                                    fontSize = 11.sp,
                                    color = TextSecondary
                                )

                                if (!order.isPaid && matchingTable != null) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Button(
                                        onClick = { onOpenTableBilling(matchingTable) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(40.dp),
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)
                                    ) {
                                        Icon(Icons.Default.Payments, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Open Bill & Collect Payment", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    }
                                } else if (order.isPaid) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "Paid${if (order.paymentMethod.isNotBlank()) " via ${order.paymentMethod.uppercase()}" else ""} ${if (order.invoiceNumber.isNotBlank()) "• ${order.invoiceNumber}" else ""}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = SuccessGreen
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

@Composable
private fun BillingSummaryCard(
    title: String,
    value: String,
    subtitle: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = CardWhite),
        border = BorderStroke(1.dp, WarmBorder)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(
                text = title,
                fontSize = 8.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = TextSecondary,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                color = accent,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontSize = 10.sp,
                color = TextMuted,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun BillingTabPill(
    label: String,
    selected: Boolean,
    activeColor: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) activeColor else CardWhite)
            .border(1.dp, if (selected) activeColor else WarmBorder, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = if (selected) Color.White else TextSecondary
        )
    }
}
