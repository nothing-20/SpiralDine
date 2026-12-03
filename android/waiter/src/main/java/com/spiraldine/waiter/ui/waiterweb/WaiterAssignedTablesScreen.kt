package com.spiraldine.waiter.ui.waiterweb

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.waiter.data.model.LiveOrdersSnapshot
import com.spiraldine.waiter.data.model.TableStatus
import com.spiraldine.waiter.data.model.WaiterTable
import com.spiraldine.waiter.data.model.WaiterUserProfile
import com.spiraldine.waiter.ui.navigation.WaiterMobileTopBar
import com.spiraldine.waiter.ui.theme.*
import java.util.Locale

/**
 * Mobile conversion of Web Waiter's "My Assigned Tables" page (Screenshot 2).
 */
@Composable
fun WaiterAssignedTablesScreen(
    profile: WaiterUserProfile,
    tables: List<WaiterTable>,
    liveOrdersSnapshot: LiveOrdersSnapshot,
    pendingAlertsCount: Int,
    onOpenDrawer: () -> Unit,
    onNavigateToAlerts: () -> Unit,
    onLockNow: () -> Unit,
    onSeatCustomer: (WaiterTable) -> Unit,
    onTakeOrder: (WaiterTable) -> Unit,
    onBillAndPay: (WaiterTable) -> Unit,
    onServeReadyFood: (com.spiraldine.waiter.data.model.WaiterLiveOrder) -> Unit,
    onReleaseOrClean: (WaiterTable) -> Unit,
    modifier: Modifier = Modifier
) {
    var showOnlyMine by remember { mutableStateOf(false) }

    val assignedTables = remember(tables, showOnlyMine, profile) {
        val mine = tables.filter {
            it.assignedWaiterId == profile.staffId ||
                (!profile.displayName.isNullOrBlank() && it.assignedWaiterName.equals(profile.displayName, ignoreCase = true))
        }
        if (showOnlyMine || mine.isNotEmpty()) {
            if (showOnlyMine) mine else mine
        } else {
            tables
        }
    }
    val displayList = if (assignedTables.isNotEmpty() || showOnlyMine) assignedTables else tables

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            WaiterMobileTopBar(
                title = "My Assigned Tables",
                subtitle = "${displayList.size} station tables active",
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

            // Station scope filter pills
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !showOnlyMine,
                    onClick = { showOnlyMine = false },
                    label = { Text("All Station (${tables.size})", fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ForestGreen,
                        selectedLabelColor = Color.White
                    )
                )
                FilterChip(
                    selected = showOnlyMine,
                    onClick = { showOnlyMine = true },
                    label = {
                        val mineCount = tables.count {
                            it.assignedWaiterId == profile.staffId ||
                                (!profile.displayName.isNullOrBlank() && it.assignedWaiterName.equals(profile.displayName, ignoreCase = true))
                        }
                        Text("Assigned to Me ($mineCount)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Terracotta,
                        selectedLabelColor = Color.White
                    )
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 20.dp)
            ) {
                items(displayList, key = { it.id }) { table ->
                    val orders = liveOrdersSnapshot.ordersForTable(table)
                    val latestOrder = orders.lastOrNull()
                    val readyOrder = orders.firstOrNull { it.isReadyForPickup }
                    val billTotal = orders.sumOf { it.totalAmount }

                    AssignedTableDetailCard(
                        table = table,
                        orders = orders,
                        latestOrder = latestOrder,
                        readyOrder = readyOrder,
                        billTotal = billTotal,
                        onSeatOrServe = {
                            when {
                                readyOrder != null -> onServeReadyFood(readyOrder)
                                table.status == TableStatus.AVAILABLE -> onSeatCustomer(table)
                                else -> onTakeOrder(table)
                            }
                        },
                        onTakeOrder = { onTakeOrder(table) },
                        onBillAndPay = { onBillAndPay(table) },
                        onReleaseOrClean = { onReleaseOrClean(table) }
                    )
                }
            }
        }
    }
}

@Composable
private fun AssignedTableDetailCard(
    table: WaiterTable,
    orders: List<com.spiraldine.waiter.data.model.WaiterLiveOrder>,
    latestOrder: com.spiraldine.waiter.data.model.WaiterLiveOrder?,
    readyOrder: com.spiraldine.waiter.data.model.WaiterLiveOrder?,
    billTotal: Double,
    onSeatOrServe: () -> Unit,
    onTakeOrder: () -> Unit,
    onBillAndPay: () -> Unit,
    onReleaseOrClean: () -> Unit
) {
    val isReady = readyOrder != null
    val title = if (table.tableNumber.startsWith("Table", ignoreCase = true)) table.tableNumber else "Table ${table.tableNumber}"

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = CardWhite),
        border = BorderStroke(if (isReady) 1.5.dp else 1.dp, if (isReady) SuccessGreen else WarmBorder)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Top Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(text = title, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
                    Text(text = "${table.section} • ${table.floor}", fontSize = 11.sp, color = TextMuted)
                }
                Box(
                    modifier = Modifier
                        .background(
                            when {
                                isReady -> SuccessGreen
                                table.status == TableStatus.OCCUPIED -> WarningAmber
                                table.status == TableStatus.CLEANING -> CleaningPurple
                                else -> ForestGreen
                            },
                            RoundedCornerShape(8.dp)
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = when {
                            isReady -> "FOOD READY"
                            else -> table.status.name
                        },
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = InnerBorder)
            Spacer(modifier = Modifier.height(8.dp))

            // Spec Key-Value Rows matching Screenshot 2
            StationInfoRow("Dining Session", if (orders.isNotEmpty() || table.status == TableStatus.OCCUPIED) "Active (${table.sessionId?.takeLast(6) ?: "Live"})" else "No Active Order")
            StationInfoRow("Latest Order", latestOrder?.let { "#${it.orderId.takeLast(6)}" } ?: "—")
            StationInfoRow("Guest Count", if (table.guestsCount > 0) "${table.guestsCount} seated" else "${table.seatingCapacity} cap")
            StationInfoRow("Kitchen Status", latestOrder?.normalizedStatus ?: "No Order")
            StationInfoRow("Current Bill", if (billTotal > 0) "₹${String.format(Locale.US, "%.2f", billTotal)}" else "—")
            StationInfoRow("Payment Status", latestOrder?.paymentStatus?.uppercase() ?: "—")

            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = InnerBorder)
            Spacer(modifier = Modifier.height(8.dp))

            // Dishes Ordered Box
            Text(text = "DISHES ORDERED", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TextMuted)
            Spacer(modifier = Modifier.height(4.dp))
            val dishes = orders.flatMap { it.items }
            if (dishes.isEmpty()) {
                Text(text = "None", fontSize = 12.sp, color = TextSecondary)
            } else {
                Text(
                    text = dishes.joinToString(", ") { "${it.quantity}x ${it.name}" },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Primary Green Action Button (exact match to Screenshot 2)
            Button(
                onClick = onSeatOrServe,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isReady) EmeraldServe else SuccessGreen
                )
            ) {
                Icon(
                    imageVector = if (isReady) Icons.Default.RoomService else Icons.Default.PersonAdd,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = when {
                        isReady -> "Serve Food to Table"
                        table.status == TableStatus.AVAILABLE -> "Seat Customer"
                        else -> "+ Add Items / View Order"
                    },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Compact Action Grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onTakeOrder,
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, WarmBorder),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = CardBeige),
                    contentPadding = PaddingValues(horizontal = 6.dp)
                ) {
                    Text("Add Items", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                }
                OutlinedButton(
                    onClick = onBillAndPay,
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, WarmBorder),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = CardBeige),
                    contentPadding = PaddingValues(horizontal = 6.dp)
                ) {
                    Text("Print Bill", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                }
                OutlinedButton(
                    onClick = onReleaseOrClean,
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, WarmBorder),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = CardBeige),
                    contentPadding = PaddingValues(horizontal = 6.dp)
                ) {
                    Text(
                        text = if (table.status == TableStatus.CLEANING) "Mark Clean" else "Release",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun StationInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, fontSize = 12.sp, color = TextMuted)
        Text(text = value, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
    }
}
