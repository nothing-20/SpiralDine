package com.spiraldine.kitchen.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.kitchen.data.local.KitchenOrderItemEntity
import com.spiraldine.kitchen.data.model.KdsOrderWithItems
import com.spiraldine.kitchen.theme.*
import com.spiraldine.kitchen.ui.util.KitchenTimerUtils
import com.spiraldine.kitchen.ui.util.OrderUrgency

@Composable
fun OrderCard(
    orderWithItems: KdsOrderWithItems,
    filterStation: String = "ALL",
    currentTimeMs: Long = System.currentTimeMillis(),
    onUpdateItemStatus: ((orderId: String, orderItemId: String, newStatus: String, currentStatus: String) -> Unit)? = null,
    onBulkUpdateStatus: ((orderId: String, itemIds: List<String>, newStatus: String) -> Unit)? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val order = orderWithItems.order
    val displayItems = orderWithItems.itemsForStation(filterStation)
    val elapsedMinutes = KitchenTimerUtils.getElapsedMinutes(order.serverCreatedAt, currentTimeMs)
    val urgency = KitchenTimerUtils.getUrgencyLevel(order.status, order.priority, elapsedMinutes)
    val formattedTime = KitchenTimerUtils.formatElapsedDuration(order.serverCreatedAt, currentTimeMs)
    val clockTime = KitchenTimerUtils.formatOrderTime(order.serverCreatedAt)

    val borderColor = when (urgency) {
        OrderUrgency.CRITICAL -> ErrorRed
        OrderUrgency.WARNING -> WarningAmber
        OrderUrgency.NORMAL -> KitchenBorder
    }

    val cardBg = KitchenDarkSurface

    val statusPillBg = when (order.status) {
        "NEW" -> InfoBlueLight
        "PREPARING" -> WarningAmberLight
        "PARTIALLY_READY" -> KitchenOrangeLight
        "READY" -> SuccessGreenLight
        else -> KitchenDarkCard
    }

    val statusPillTextColor = when (order.status) {
        "NEW" -> InfoBlue
        "PREPARING" -> WarningAmber
        "PARTIALLY_READY" -> KitchenOrange
        "READY" -> SuccessGreen
        else -> TextLight
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        border = BorderStroke(if (urgency != OrderUrgency.NORMAL) 2.dp else 1.dp, borderColor)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Card Header: Table/Type, Order ID, Urgency Timer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = KitchenDarkCard,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = order.tableNumber.uppercase(),
                            color = KitchenOrange,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Text(
                        text = "#${order.orderId.takeLast(6).uppercase()}",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextMuted
                    )
                }

                // Timer Pill
                Surface(
                    color = when (urgency) {
                        OrderUrgency.CRITICAL -> ErrorRedLight
                        OrderUrgency.WARNING -> WarningAmberLight
                        OrderUrgency.NORMAL -> KitchenDarkCard
                    },
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Timer,
                            contentDescription = null,
                            tint = when (urgency) {
                                OrderUrgency.CRITICAL -> ErrorRed
                                OrderUrgency.WARNING -> WarningAmber
                                OrderUrgency.NORMAL -> TextLight
                            },
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "$formattedTime ($clockTime)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = when (urgency) {
                                OrderUrgency.CRITICAL -> ErrorRed
                                OrderUrgency.WARNING -> WarningAmber
                                OrderUrgency.NORMAL -> TextLight
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Sub-header: Status pill + Priority + Order Type
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = statusPillBg,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = order.status.replace("_", " "),
                        color = statusPillTextColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (order.priority.equals("critical", ignoreCase = true) || order.priority.equals("high", ignoreCase = true)) {
                        Surface(
                            color = ErrorRedLight,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "RUSH",
                                color = ErrorRed,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                    }

                    Text(
                        text = order.orderType.replace("_", " ").uppercase(),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = TextMuted
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = KitchenBorder)
            Spacer(modifier = Modifier.height(12.dp))

            // Item List (showing max 5 in card, with overflow count if larger)
            val previewItems = displayItems.take(5)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                previewItems.forEach { item ->
                    OrderItemRow(
                        item = item,
                        onUpdateStatus = if (onUpdateItemStatus != null) {
                            { newStatus, currStatus ->
                                onUpdateItemStatus(order.orderId, item.orderItemId, newStatus, currStatus)
                            }
                        } else null
                    )
                }

                if (displayItems.size > 5) {
                    Text(
                        text = "+ ${displayItems.size - 5} more items...",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = KitchenOrange,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }

            // Kitchen Notes / Special Instructions (if present)
            if (!order.kitchenNotes.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    color = KitchenDarkCard,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = WarningAmber,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = order.kitchenNotes ?: "",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = WarningAmber,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Quick Bulk Action Button on Card
            if (onBulkUpdateStatus != null) {
                val unstarted = displayItems.filter { it.status == "NOT_STARTED" || it.status == "NEW" }
                val preparing = displayItems.filter { it.status == "PREPARING" || it.status == "COOKING" }

                Spacer(modifier = Modifier.height(12.dp))
                when {
                    unstarted.isNotEmpty() -> {
                        Button(
                            onClick = {
                                onBulkUpdateStatus(order.orderId, unstarted.map { it.orderItemId }, "PREPARING")
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = KitchenOrange),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth().height(36.dp),
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, tint = SurfaceWhite, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Start Cooking (${unstarted.size})", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = SurfaceWhite)
                        }
                    }
                    preparing.isNotEmpty() -> {
                        Button(
                            onClick = {
                                onBulkUpdateStatus(order.orderId, preparing.map { it.orderItemId }, "READY")
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth().height(36.dp),
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = SurfaceWhite, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Mark All Ready", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = SurfaceWhite)
                        }
                    }
                    order.status == "READY" -> {
                        Surface(
                            color = SuccessGreen.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 6.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = SuccessGreen, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Ready for Pickup", color = SuccessGreen, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun OrderItemRow(
    item: KitchenOrderItemEntity,
    onUpdateStatus: ((newStatus: String, currentStatus: String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val itemStatusColor = when (item.status) {
        "READY" -> SuccessGreen
        "PREPARING" -> WarningAmber
        "SERVED" -> TextMuted
        "CANCELLED" -> ErrorRed
        else -> TextLight
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Veg / Non-Veg Indicator
            VegNonVegIndicator(isVeg = item.isVeg)
            Spacer(modifier = Modifier.width(8.dp))

            // Quantity pill
            Surface(
                color = KitchenDarkCard,
                shape = RoundedCornerShape(6.dp)
            ) {
                Text(
                    text = "${item.count}x",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = KitchenOrange,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Column {
                Text(
                    text = item.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (item.status == "SERVED" || item.status == "CANCELLED") TextMuted else TextLight,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!item.notes.isNullOrBlank()) {
                    Text(
                        text = item.notes ?: "",
                        fontSize = 11.sp,
                        color = WarningAmber,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Station & Item Status Pill
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                color = getStationColor(item.station).copy(alpha = 0.15f),
                shape = RoundedCornerShape(4.dp)
            ) {
                Text(
                    text = item.station.take(4).uppercase(),
                    color = getStationColor(item.station),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            val canTapStatus = onUpdateStatus != null && (item.status == "NOT_STARTED" || item.status == "NEW" || item.status == "PREPARING")

            Surface(
                color = itemStatusColor.copy(alpha = 0.2f),
                shape = RoundedCornerShape(4.dp),
                border = if (canTapStatus) BorderStroke(1.dp, itemStatusColor.copy(alpha = 0.5f)) else null,
                modifier = if (canTapStatus) {
                    Modifier.clickable {
                        val nextStatus = if (item.status == "PREPARING") "READY" else "PREPARING"
                        onUpdateStatus.invoke(nextStatus, item.status)
                    }
                } else Modifier
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    if (canTapStatus) {
                        Icon(
                            imageVector = if (item.status == "PREPARING") Icons.Default.Check else Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = itemStatusColor,
                            modifier = Modifier.size(10.dp)
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                    }
                    Text(
                        text = item.status.take(4),
                        color = itemStatusColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun VegNonVegIndicator(isVeg: Boolean) {
    val borderColor = if (isVeg) SuccessGreen else ErrorRed
    val dotColor = if (isVeg) SuccessGreen else ErrorRed

    Surface(
        modifier = Modifier.size(14.dp),
        shape = RoundedCornerShape(3.dp),
        color = Color.Transparent,
        border = BorderStroke(1.5.dp, borderColor)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .background(dotColor, shape = CircleShape)
            )
        }
    }
}

fun getStationColor(station: String?): Color {
    val clean = (station ?: "").uppercase()
    return when {
        clean.contains("TANDOOR") -> StationTandoor
        clean.contains("CHINESE") -> StationChinese
        clean.contains("STARTER") -> StationStarters
        clean.contains("BEVERAGE") -> StationBeverages
        clean.contains("DESSERT") -> StationDesserts
        else -> StationMainKitchen
    }
}
