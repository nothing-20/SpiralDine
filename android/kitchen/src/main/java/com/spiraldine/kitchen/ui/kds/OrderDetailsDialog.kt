package com.spiraldine.kitchen.ui.kds

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.spiraldine.kitchen.data.local.KitchenOrderItemEntity
import com.spiraldine.kitchen.data.model.KdsOrderWithItems
import com.spiraldine.kitchen.theme.*
import com.spiraldine.kitchen.ui.components.VegNonVegIndicator
import com.spiraldine.kitchen.ui.components.getStationColor
import com.spiraldine.kitchen.ui.util.KitchenTimerUtils
import com.spiraldine.kitchen.ui.util.OrderUrgency

@Composable
fun OrderDetailsDialog(
    orderWithItems: KdsOrderWithItems,
    currentTimeMs: Long = System.currentTimeMillis(),
    onUpdateItemStatus: (orderId: String, orderItemId: String, newStatus: String, expectedCurrentStatus: String?) -> Unit = { _, _, _, _ -> },
    onBulkUpdateStatus: (orderId: String, itemIds: List<String>, newStatus: String) -> Unit = { _, _, _ -> },
    onReprintKot: (orderId: String, station: String, reason: String?) -> Unit = { _, _, _ -> },
    onDismiss: () -> Unit
) {
    val order = orderWithItems.order
    val items = orderWithItems.items
    val elapsedMinutes = KitchenTimerUtils.getElapsedMinutes(order.serverCreatedAt, currentTimeMs)
    val urgency = KitchenTimerUtils.getUrgencyLevel(order.status, order.priority, elapsedMinutes)
    val formattedDuration = KitchenTimerUtils.formatElapsedDuration(order.serverCreatedAt, currentTimeMs)
    val orderTime = KitchenTimerUtils.formatOrderTime(order.serverCreatedAt)

    var showReprintDialog by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.90f),
            shape = RoundedCornerShape(20.dp),
            color = KitchenDarkSurface,
            border = BorderStroke(1.dp, KitchenBorder)
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                // Header: Table, Order ID, Close Button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            color = KitchenOrange,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = order.tableNumber.uppercase(),
                                color = SurfaceWhite,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Order #${order.orderId}",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextLight
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    color = KitchenDarkCard,
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = "v${order.orderVersion}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextMuted,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = "Placed at $orderTime • $formattedDuration elapsed",
                                fontSize = 12.sp,
                                color = TextMuted
                            )
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = TextLight
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = KitchenBorder)
                Spacer(modifier = Modifier.height(16.dp))

                // Order Meta Stats Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    MetaInfoPill(
                        label = "Order Status",
                        value = order.status.replace("_", " "),
                        color = when (order.status) {
                            "READY" -> SuccessGreen
                            "PREPARING" -> WarningAmber
                            "NEW" -> InfoBlue
                            else -> TextLight
                        }
                    )
                    MetaInfoPill(
                        label = "Customer Type",
                        value = order.orderType.replace("_", " ").uppercase(),
                        color = TextLight
                    )
                    MetaInfoPill(
                        label = "Customer",
                        value = order.customerName,
                        color = TextLight
                    )
                    MetaInfoPill(
                        label = "Priority",
                        value = order.priority.uppercase(),
                        color = if (urgency == OrderUrgency.CRITICAL) ErrorRed else TextLight
                    )
                }

                if (!order.kitchenNotes.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        color = KitchenDarkCard,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Notes, contentDescription = null, tint = WarningAmber, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Chef Instructions: ${order.kitchenNotes}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = WarningAmber
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Items List Header
                Text(
                    text = "Dishes in Order (${items.size})",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextLight,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                // Items Lazy Column
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    items(
                        items = items,
                        key = { it.orderItemId }
                    ) { item ->
                        DetailedOrderItemCard(
                            item = item,
                            onUpdateItemStatus = onUpdateItemStatus
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = KitchenBorder)
                Spacer(modifier = Modifier.height(16.dp))

                // Phase 5 Active Kitchen Operations Toolbar
                Surface(
                    color = KitchenDarkCard,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, KitchenBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Left: Cook Delay Buttons
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.Schedule, contentDescription = null, tint = TextMuted, modifier = Modifier.size(18.dp))
                            Text("Cook Delay:", fontSize = 12.sp, color = TextMuted, fontWeight = FontWeight.Medium)
                            listOf(5, 10, 15).forEach { mins ->
                                Surface(
                                    color = KitchenDarkSurface,
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, KitchenBorder),
                                    modifier = Modifier.padding(horizontal = 2.dp)
                                ) {
                                    Text(
                                        text = "+${mins}m",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = WarningAmber,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        // Right: Order Bulk Action Buttons
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            val unstartedItemIds = items.filter { it.status == "NOT_STARTED" || it.status == "NEW" }.map { it.orderItemId }
                            val unreadyItemIds = items.filter { it.status != "READY" && it.status != "SERVED" && it.status != "CANCELLED" }.map { it.orderItemId }

                            if (unstartedItemIds.isNotEmpty()) {
                                Button(
                                    onClick = { onBulkUpdateStatus(order.orderId, unstartedItemIds, "PREPARING") },
                                    colors = ButtonDefaults.buttonColors(containerColor = KitchenOrange),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null, tint = SurfaceWhite, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Start All Items (${unstartedItemIds.size})", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                            }

                            if (unreadyItemIds.isNotEmpty()) {
                                Button(
                                    onClick = { onBulkUpdateStatus(order.orderId, unreadyItemIds, "READY") },
                                    colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = SurfaceWhite, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Mark All Ready", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                            }

                            // Reprint KOT Button
                            Button(
                                onClick = { showReprintDialog = true },
                                colors = ButtonDefaults.buttonColors(containerColor = KitchenDarkSurface),
                                border = BorderStroke(1.dp, KitchenBorder),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Icon(Icons.Default.Print, contentDescription = "Reprint KOT", tint = InfoBlue, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Reprint", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = InfoBlue)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showReprintDialog) {
        ReprintStationDialog(
            order = order,
            availableStations = items.map { it.station }.distinct().filter { it.isNotBlank() },
            onConfirm = { station, reason ->
                onReprintKot(order.orderId, station, reason)
                showReprintDialog = false
            },
            onDismiss = { showReprintDialog = false }
        )
    }
}

@Composable
fun DetailedOrderItemCard(
    item: KitchenOrderItemEntity,
    onUpdateItemStatus: (orderId: String, orderItemId: String, newStatus: String, expectedCurrentStatus: String?) -> Unit = { _, _, _, _ -> },
    modifier: Modifier = Modifier
) {
    val stationColor = getStationColor(item.station)
    val itemStatusColor = when (item.status) {
        "READY" -> SuccessGreen
        "PREPARING" -> WarningAmber
        "SERVED" -> TextMuted
        "CANCELLED" -> ErrorRed
        else -> TextLight
    }

    Surface(
        color = KitchenDarkCard,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, KitchenBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                VegNonVegIndicator(isVeg = item.isVeg)
                Spacer(modifier = Modifier.width(12.dp))

                Surface(
                    color = KitchenDarkSurface,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = "${item.count}x",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = KitchenOrange,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column {
                    Text(
                        text = item.name,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextLight
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!item.course.isNullOrBlank()) {
                            Text(
                                text = item.course ?: "",
                                fontSize = 11.sp,
                                color = TextMuted
                            )
                        }
                        if (item.prepTimeMinutes > 0) {
                            Text(
                                text = "• ~${item.prepTimeMinutes}m prep",
                                fontSize = 11.sp,
                                color = TextMuted
                            )
                        }
                    }
                    if (!item.notes.isNullOrBlank()) {
                        Text(
                            text = "Special: ${item.notes}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = WarningAmber
                        )
                    }
                }
            }

            // Right: Station + Status
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    color = stationColor.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = item.station,
                        color = stationColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Surface(
                    color = itemStatusColor.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = item.status,
                        color = itemStatusColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                // Phase 5 Chef Action Buttons
                when (item.status) {
                    "NOT_STARTED", "NEW" -> {
                        Button(
                            onClick = { onUpdateItemStatus(item.orderId, item.orderItemId, "PREPARING", item.status) },
                            colors = ButtonDefaults.buttonColors(containerColor = KitchenOrange),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Text("▶ Start", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = SurfaceWhite)
                        }
                    }
                    "PREPARING" -> {
                        Button(
                            onClick = { onUpdateItemStatus(item.orderId, item.orderItemId, "READY", item.status) },
                            colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Text("✓ Ready", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = SurfaceWhite)
                        }
                    }
                    "READY" -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Button(
                                onClick = { onUpdateItemStatus(item.orderId, item.orderItemId, "SERVED", item.status) },
                                colors = ButtonDefaults.buttonColors(containerColor = KitchenDarkSurface),
                                border = BorderStroke(1.dp, SuccessGreen),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier.height(30.dp)
                            ) {
                                Text("Serve", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = SuccessGreen)
                            }
                            OutlinedButton(
                                onClick = { onUpdateItemStatus(item.orderId, item.orderItemId, "PREPARING", item.status) },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = WarningAmber),
                                border = BorderStroke(1.dp, WarningAmber),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier.height(30.dp)
                            ) {
                                Text("Remake", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MetaInfoPill(
    label: String,
    value: String,
    color: androidx.compose.ui.graphics.Color
) {
    Surface(
        color = KitchenDarkCard,
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Text(label.uppercase(), fontSize = 10.sp, color = TextMuted, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(2.dp))
            Text(value, fontSize = 12.sp, color = color, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun ReprintStationDialog(
    order: com.spiraldine.kitchen.data.local.KitchenOrderEntity,
    availableStations: List<String>,
    onConfirm: (station: String, reason: String?) -> Unit,
    onDismiss: () -> Unit
) {
    val canonicalStations = listOf(
        "ALL" to "All Kitchen Stations",
        "TANDOOR" to "Tandoor / Grill",
        "CHINESE" to "Chinese / Wok",
        "STARTERS" to "Starters & Snacks",
        "MAIN_KITCHEN" to "Main Kitchen / Curries",
        "BEVERAGES" to "Beverages / Bar",
        "DESSERTS" to "Desserts & Bakery"
    )

    var selectedStation by remember { mutableStateOf("ALL") }
    var selectedReason by remember { mutableStateOf("Kitchen staff reprint request") }
    val commonReasons = listOf(
        "Kitchen staff reprint request",
        "Printer paper jam / unreadable",
        "Lost / water damaged ticket",
        "Chef station extra copy"
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.55f)
                .wrapContentHeight(),
            shape = RoundedCornerShape(16.dp),
            color = KitchenDarkSurface,
            border = BorderStroke(1.dp, KitchenBorder)
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Print, contentDescription = null, tint = InfoBlue, modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text("Reprint Kitchen Ticket", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = SurfaceWhite)
                            Text("Order #${order.orderId} • Table ${order.tableNumber}", fontSize = 12.sp, color = TextMuted)
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = TextMuted)
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))
                HorizontalDivider(color = KitchenBorder)
                Spacer(modifier = Modifier.height(16.dp))

                // Station Selection Title
                Text("TARGET PRINTER STATION", fontWeight = FontWeight.Bold, fontSize = 11.sp, color = TextMuted)
                Spacer(modifier = Modifier.height(8.dp))

                // Radio options for stations
                canonicalStations.forEach { (stationKey, stationLabel) ->
                    val isSelected = selectedStation == stationKey
                    Surface(
                        onClick = { selectedStation = stationKey },
                        color = if (isSelected) KitchenDarkCard else KitchenDarkSurface,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, if (isSelected) InfoBlue else KitchenBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = { selectedStation = stationKey },
                                colors = RadioButtonDefaults.colors(selectedColor = InfoBlue)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stationLabel,
                                fontSize = 13.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) SurfaceWhite else TextSecondary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                // Reason Title
                Text("REPRINT REASON", fontWeight = FontWeight.Bold, fontSize = 11.sp, color = TextMuted)
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    commonReasons.take(2).forEach { reason ->
                        val isSelected = selectedReason == reason
                        Surface(
                            onClick = { selectedReason = reason },
                            shape = RoundedCornerShape(6.dp),
                            color = if (isSelected) InfoBlueLight.copy(alpha = 0.15f) else KitchenDarkCard,
                            border = BorderStroke(1.dp, if (isSelected) InfoBlue else KitchenBorder),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = reason,
                                fontSize = 11.sp,
                                color = if (isSelected) InfoBlue else TextMuted,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
                // Action Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = TextMuted, fontWeight = FontWeight.Medium)
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Button(
                        onClick = { onConfirm(selectedStation, selectedReason) },
                        colors = ButtonDefaults.buttonColors(containerColor = InfoBlue),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(Icons.Default.Print, contentDescription = null, tint = SurfaceWhite, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Send to Printer", color = SurfaceWhite, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
