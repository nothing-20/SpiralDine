package com.spiraldine.kitchen.ui.kds

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.spiraldine.kitchen.data.local.KitchenOrderEntity
import com.spiraldine.kitchen.data.local.KitchenOrderItemEntity
import com.spiraldine.kitchen.data.model.KdsOrderWithItems
import com.spiraldine.kitchen.data.model.KitchenEmployee
import com.spiraldine.kitchen.data.model.OrderOperationalMeta
import com.spiraldine.kitchen.theme.BorderLight
import com.spiraldine.kitchen.theme.CreamBeige
import com.spiraldine.kitchen.theme.CreamSoftPill
import com.spiraldine.kitchen.theme.ErrorRed
import com.spiraldine.kitchen.theme.ErrorRedLight
import com.spiraldine.kitchen.theme.ForestGreen
import com.spiraldine.kitchen.theme.ForestGreenLight
import com.spiraldine.kitchen.theme.InfoBlue
import com.spiraldine.kitchen.theme.InfoBlueLight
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
import com.spiraldine.kitchen.ui.components.VegNonVegIndicator
import com.spiraldine.kitchen.ui.components.getStationColor
import com.spiraldine.kitchen.ui.util.KitchenTimerUtils

@Composable
fun OrderDetailsDialog(
    orderWithItems: KdsOrderWithItems,
    currentTimeMs: Long = System.currentTimeMillis(),
    onUpdateItemStatus: (orderId: String, orderItemId: String, newStatus: String, expectedCurrentStatus: String?) -> Unit = { _, _, _, _ -> },
    onBulkUpdateStatus: (orderId: String, itemIds: List<String>, newStatus: String) -> Unit = { _, _, _ -> },
    onReprintKot: (orderId: String, station: String, reason: String?) -> Unit = { _, _, _ -> },
    onDismiss: () -> Unit,
    orderMeta: OrderOperationalMeta? = null,
    employees: List<KitchenEmployee> = emptyList(),
    currentChefName: String = "Chef",
    currentChefId: String = "",
    onAssignChef: (orderId: String, chefId: String?, chefName: String?) -> Unit = { _, _, _ -> },
    onPauseOrder: (orderId: String, reason: String) -> Unit = { _, _ -> },
    onResumeOrder: (orderId: String) -> Unit = {},
    onRecallOrder: (orderId: String, reason: String) -> Unit = { _, _ -> },
    onUpdatePriority: (orderId: String, priority: String) -> Unit = { _, _ -> },
    onUpdateNotes: (orderId: String, notes: String) -> Unit = { _, _ -> }
) {
    val order = orderWithItems.order
    val items = orderWithItems.items
    val elapsedMinutes = KitchenTimerUtils.getElapsedMinutes(order.serverCreatedAt, currentTimeMs)
    val isPaused = (orderMeta?.rawStatus ?: order.status).equals("PAUSED", ignoreCase = true)
    val isReadyOrDone = (orderMeta?.rawStatus ?: order.status).uppercase() in setOf("READY", "COMPLETED", "SERVED", "DELIVERED")

    var showReprintDialog by remember { mutableStateOf(false) }
    var showChefPicker by remember { mutableStateOf(false) }
    var showPauseDialog by remember { mutableStateOf(false) }
    var showRecallDialog by remember { mutableStateOf(false) }
    var showNotesDialog by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.9f),
            shape = RoundedCornerShape(20.dp),
            color = WarmCreamBackground,
            border = BorderStroke(1.dp, BorderLight)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        val tableTitle = when {
                            !order.tableName.isNullOrBlank() -> order.tableName!!
                            order.tableNumber.isNotBlank() && !order.tableNumber.equals("Takeout", ignoreCase = true) ->
                                "Table ${order.tableNumber.removePrefix("Table ").removePrefix("T-")}"
                            else -> order.orderType.replace("_", " ")
                        }
                        Text(
                            text = "$tableTitle • #${order.orderId.takeLast(6).uppercase()}",
                            fontSize = 20.sp,
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        Text(
                            text = "Placed ${KitchenTimerUtils.formatOrderTime(order.serverCreatedAt)} • ${elapsedMinutes}m elapsed • ${order.orderType.uppercase()}",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }

                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = TextPrimary)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Operational Status / Priority / Chef Chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MetaInfoPill(
                        label = "STATUS",
                        value = if (isPaused) "ON HOLD" else order.status.replace("_", " "),
                        color = if (isPaused) WarningAmber else ForestGreen
                    )

                    val activePriority = orderMeta?.priority ?: order.priority
                    MetaInfoPill(
                        label = "PRIORITY (TAP)",
                        value = activePriority.uppercase().ifBlank { "NORMAL" },
                        color = if (activePriority.equals("normal", true)) TextSecondary else TerracottaOrange,
                        onClick = {
                            val next = when (activePriority.lowercase()) {
                                "normal" -> "high"
                                "high" -> "critical"
                                else -> "normal"
                            }
                            onUpdatePriority(order.orderId, next)
                        }
                    )

                    MetaInfoPill(
                        label = "CHEF (TAP)",
                        value = orderMeta?.assignedChefName ?: "Unassigned",
                        color = ForestGreen,
                        onClick = { showChefPicker = true }
                    )

                    MetaInfoPill(
                        label = "NOTES (TAP)",
                        value = if ((orderMeta?.kitchenNotes ?: order.kitchenNotes).isNullOrBlank()) "Add Note" else "Edit Note",
                        color = InfoBlue,
                        onClick = { showNotesDialog = true }
                    )
                }

                val activeNotes = orderMeta?.kitchenNotes ?: order.kitchenNotes
                if (!activeNotes.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        color = WarningAmberLight,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, WarningAmber.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Notes, contentDescription = null, tint = WarningAmber, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Instructions: $activeNotes",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = TextPrimary
                            )
                        }
                    }
                }

                if (isPaused && !orderMeta?.pauseReason.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        color = WarningAmberLight,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "On Hold: ${orderMeta.pauseReason}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = WarningAmber,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = "Dishes in Ticket (${items.size})",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    items(items = items, key = { it.orderItemId }) { item ->
                        DetailedOrderItemCard(
                            item = item,
                            onUpdateItemStatus = onUpdateItemStatus
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = BorderLight)
                Spacer(modifier = Modifier.height(12.dp))

                // Mobile-Friendly Action Bar
                val unstartedItemIds = items.filter { it.status == "NOT_STARTED" || it.status == "NEW" }.map { it.orderItemId }
                val unreadyItemIds = items.filter { it.status != "READY" && it.status != "SERVED" && it.status != "CANCELLED" }.map { it.orderItemId }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isPaused) {
                            Button(
                                onClick = { onResumeOrder(order.orderId) },
                                colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Resume Ticket", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        } else if (isReadyOrDone) {
                            Button(
                                onClick = { showRecallDialog = true },
                                colors = ButtonDefaults.buttonColors(containerColor = WarningAmber),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Replay, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Recall Ticket", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        } else {
                            if (unstartedItemIds.isNotEmpty()) {
                                Button(
                                    onClick = { onBulkUpdateStatus(order.orderId, unstartedItemIds, "PREPARING") },
                                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Start (${unstartedItemIds.size})", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                            }
                            if (unreadyItemIds.isNotEmpty()) {
                                Button(
                                    onClick = { onBulkUpdateStatus(order.orderId, unreadyItemIds, "READY") },
                                    colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Mark Ready", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!isPaused && !isReadyOrDone) {
                            OutlinedButton(
                                onClick = { showPauseDialog = true },
                                border = BorderStroke(1.dp, WarningAmber),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Pause, contentDescription = null, tint = WarningAmber, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Put On Hold", color = WarningAmber, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }

                        OutlinedButton(
                            onClick = { showReprintDialog = true },
                            border = BorderStroke(1.dp, BorderLight),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Print, contentDescription = null, tint = ForestGreen, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Reprint KOT", color = ForestGreen, fontWeight = FontWeight.Bold, fontSize = 12.sp)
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

    if (showChefPicker) {
        AlertDialog(
            onDismissRequest = { showChefPicker = false },
            containerColor = SurfaceWhite,
            title = { Text("Assign Kitchen Chef", fontWeight = FontWeight.Bold, color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        onClick = {
                            onAssignChef(order.orderId, currentChefId.ifBlank { null }, currentChefName)
                            showChefPicker = false
                        },
                        color = ForestGreenLight,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Person, contentDescription = null, tint = ForestGreen, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Assign to Me ($currentChefName)", fontWeight = FontWeight.Bold, color = ForestGreen)
                        }
                    }
                    employees.filter { !it.name.equals(currentChefName, ignoreCase = true) }.forEach { emp ->
                        Surface(
                            onClick = {
                                onAssignChef(order.orderId, emp.id, emp.name)
                                showChefPicker = false
                            },
                            color = CreamBeige,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(emp.name, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                                Text(emp.role, fontSize = 11.sp, color = TextSecondary)
                            }
                        }
                    }
                    TextButton(
                        onClick = {
                            onAssignChef(order.orderId, null, null)
                            showChefPicker = false
                        },
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text("Unassign Chef", color = ErrorRed)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showChefPicker = false }) { Text("Close") }
            }
        )
    }

    if (showPauseDialog) {
        var reason by remember { mutableStateOf("Waiting for dish prep") }
        AlertDialog(
            onDismissRequest = { showPauseDialog = false },
            containerColor = SurfaceWhite,
            title = { Text("Put Ticket On Hold", fontWeight = FontWeight.Bold, color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text("Hold Reason") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Guest requested later", "Ingredient prep").forEach { preset ->
                            Surface(
                                onClick = { reason = preset },
                                color = CreamSoftPill,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(preset, fontSize = 11.sp, color = TextPrimary, modifier = Modifier.padding(8.dp))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onPauseOrder(order.orderId, reason)
                        showPauseDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = WarningAmber)
                ) {
                    Text("Put On Hold", color = SurfaceWhite)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPauseDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showRecallDialog) {
        var recallReason by remember { mutableStateOf("Remake / Reheat requested") }
        AlertDialog(
            onDismissRequest = { showRecallDialog = false },
            containerColor = SurfaceWhite,
            title = { Text("Recall Ticket to Kitchen", fontWeight = FontWeight.Bold, color = TextPrimary) },
            text = {
                OutlinedTextField(
                    value = recallReason,
                    onValueChange = { recallReason = it },
                    label = { Text("Recall Reason") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRecallOrder(order.orderId, recallReason)
                        showRecallDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)
                ) {
                    Text("Recall Order", color = SurfaceWhite)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRecallDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showNotesDialog) {
        var editedNote by remember { mutableStateOf(orderMeta?.kitchenNotes ?: order.kitchenNotes ?: "") }
        AlertDialog(
            onDismissRequest = { showNotesDialog = false },
            containerColor = SurfaceWhite,
            title = { Text("Kitchen Instructions", fontWeight = FontWeight.Bold, color = TextPrimary) },
            text = {
                OutlinedTextField(
                    value = editedNote,
                    onValueChange = { editedNote = it },
                    label = { Text("Special instructions / allergies") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateNotes(order.orderId, editedNote)
                        showNotesDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)
                ) {
                    Text("Save Notes", color = SurfaceWhite)
                }
            },
            dismissButton = {
                TextButton(onClick = { showNotesDialog = false }) { Text("Cancel") }
            }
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
        else -> ForestGreen
    }

    Surface(
        color = SurfaceWhite,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, BorderLight),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                VegNonVegIndicator(isVeg = item.isVeg)
                Spacer(modifier = Modifier.width(10.dp))

                Surface(
                    color = CreamBeige,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = "${item.count}x",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = ForestGreen,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column {
                    Text(
                        text = item.name,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (item.status == "SERVED" || item.status == "CANCELLED") TextMuted else TextPrimary
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = item.station.replace("_", " "),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = stationColor
                        )
                        if (!item.notes.isNullOrBlank()) {
                            Text(
                                text = "• ${item.notes}",
                                fontSize = 11.sp,
                                color = WarningAmber
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            when (item.status) {
                "NOT_STARTED", "NEW" -> {
                    Button(
                        onClick = { onUpdateItemStatus(item.orderId, item.orderItemId, "PREPARING", item.status) },
                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("Start", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = SurfaceWhite)
                    }
                }
                "PREPARING", "COOKING" -> {
                    Button(
                        onClick = { onUpdateItemStatus(item.orderId, item.orderItemId, "READY", item.status) },
                        colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("Done", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = SurfaceWhite)
                    }
                }
                else -> {
                    Surface(
                        color = itemStatusColor.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = item.status,
                            color = itemStatusColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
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
    color: Color,
    onClick: (() -> Unit)? = null
) {
    Surface(
        color = SurfaceWhite,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, BorderLight),
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text(text = label, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = TextMuted)
            Text(text = value, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = color)
        }
    }
}

@Composable
fun ReprintStationDialog(
    order: KitchenOrderEntity,
    availableStations: List<String>,
    onConfirm: (station: String, reason: String?) -> Unit,
    onDismiss: () -> Unit
) {
    val canonicalStations = listOf(
        "ALL" to "Full Order Ticket",
        "MAIN_KITCHEN" to "Main Course",
        "TANDOOR" to "Tandoor",
        "CHINESE" to "Chinese",
        "STARTERS" to "Starters",
        "BEVERAGES" to "Beverages",
        "DESSERTS" to "Desserts"
    )
    var selectedStation by remember { mutableStateOf("ALL") }
    var selectedReason by remember { mutableStateOf("Kitchen Ticket Reprint") }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = SurfaceWhite,
            border = BorderStroke(1.dp, BorderLight)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = "Reprint KOT • #${order.orderId.takeLast(6).uppercase()}",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text("TARGET PRINTER STATION", fontWeight = FontWeight.Bold, fontSize = 11.sp, color = TextMuted)
                Spacer(modifier = Modifier.height(6.dp))

                canonicalStations.forEach { (stationKey, stationLabel) ->
                    val isSelected = selectedStation == stationKey
                    Surface(
                        onClick = { selectedStation = stationKey },
                        color = if (isSelected) ForestGreenLight else CreamBeige,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, if (isSelected) ForestGreen else BorderLight),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = { selectedStation = stationKey },
                                colors = RadioButtonDefaults.colors(selectedColor = ForestGreen)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stationLabel,
                                fontSize = 13.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) ForestGreen else TextPrimary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { onConfirm(selectedStation, selectedReason) },
                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Print, contentDescription = null, tint = SurfaceWhite, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Send KOT", color = SurfaceWhite, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
