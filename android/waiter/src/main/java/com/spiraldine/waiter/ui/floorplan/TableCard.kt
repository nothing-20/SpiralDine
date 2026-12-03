package com.spiraldine.waiter.ui.floorplan

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.waiter.data.model.TableStatus
import com.spiraldine.waiter.data.model.WaiterLiveOrder
import com.spiraldine.waiter.data.model.WaiterServiceAlert
import com.spiraldine.waiter.data.model.WaiterTable
import com.spiraldine.waiter.ui.theme.*
import java.util.Locale

/**
 * Web-Exact Tables Matrix Card for SpiralDine Waiter.
 * Surfaces live order snippets, financial total, ready alerts, and direct one-tap inline actions
 * (Serve Food to Table, Seat Guests, + Order, Settle Bill, Mark Clean) directly on each card.
 */
@Composable
fun TableCard(
    table: WaiterTable,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    readyOrderAlert: WaiterServiceAlert? = null,
    tableOrders: List<WaiterLiveOrder> = emptyList(),
    tableAssistanceAlert: WaiterServiceAlert? = null,
    isServingFood: Boolean = false,
    onServeFoodClick: (() -> Unit)? = null,
    onSeatGuestsClick: (() -> Unit)? = null,
    onTakeOrderClick: (() -> Unit)? = null,
    onBillAndPayClick: (() -> Unit)? = null,
    onReleaseClick: (() -> Unit)? = null,
    onMarkAvailableClick: (() -> Unit)? = null,
    onClaimClick: (() -> Unit)? = null
) {
    val isUnknown = table.status == TableStatus.UNKNOWN
    val isDisabled = table.status == TableStatus.DISABLED
    val isCleaning = table.status == TableStatus.CLEANING

    val readyOrder = tableOrders.firstOrNull { it.isReadyForPickup }
    val primaryOrder = tableOrders.firstOrNull()
    val latestOrder = tableOrders.lastOrNull()
    val isFoodReady = readyOrderAlert != null || readyOrder != null
    val hasActiveOrders = tableOrders.isNotEmpty()
    val allOrdersServed = hasActiveOrders && tableOrders.all { it.isServed }
    val isOccupiedVisual = table.status == TableStatus.OCCUPIED || hasActiveOrders

    val borderColor = when {
        isFoodReady -> SuccessGreen
        isDisabled -> ErrorRed.copy(alpha = 0.4f)
        isUnknown -> TextMuted.copy(alpha = 0.4f)
        isCleaning -> CleaningPurpleBorder
        isOccupiedVisual -> WarmBorder
        else -> WarmBorder
    }

    val accessibilityDesc = buildString {
        append("Table ${table.tableNumber}, status ${table.status.name}")
        if (isFoodReady) append(", food ready to serve")
        if (table.seatingCapacity > 0) append(", ${table.seatingCapacity} seats")
        if (table.assignedWaiterName != null) append(", server ${table.assignedWaiterName}")
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .semantics {
                role = Role.Button
                contentDescription = accessibilityDesc
            }
            .alpha(if (isDisabled || isUnknown) 0.85f else 1.0f),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = CardWhite),
        border = BorderStroke(if (isFoodReady) 1.5.dp else 1.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            // 1. Header Row: Table Name, Floor/Section & Status Pill + Menu
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    val title = if (table.tableNumber.startsWith("Table", ignoreCase = true)) {
                        table.tableNumber
                    } else {
                        "Table ${table.tableNumber}"
                    }
                    Text(
                        text = title,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.LocationOn,
                            contentDescription = null,
                            tint = TextMuted,
                            modifier = Modifier.size(11.dp)
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(
                            text = table.section.ifBlank { table.floor },
                            fontSize = 11.sp,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    MatrixStatusPill(
                        table = table,
                        isFoodReady = isFoodReady,
                        hasActiveOrders = hasActiveOrders
                    )
                    IconButton(
                        onClick = onClick,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "Table Options",
                            tint = TextMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 2. Body Content: Mirrors Web WaiterMatrix Card Body
            if (isCleaning) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CleaningPurpleLight, RoundedCornerShape(12.dp))
                        .border(1.dp, CleaningPurpleBorder, RoundedCornerShape(12.dp))
                        .padding(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "SANITIZING / CLEANING",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = CleaningPurple
                        )
                        Icon(
                            imageVector = Icons.Default.CleaningServices,
                            contentDescription = null,
                            tint = CleaningPurple,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Dining complete & bill settled. Sanitize table.",
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                }
            } else if (hasActiveOrders && primaryOrder != null) {
                val totalOrderAmount = tableOrders.sumOf { it.totalAmount }
                val totalItemsCount = tableOrders.sumOf { it.totalItemCount }
                val combinedSnippet = tableOrders.flatMap { it.items }
                    .take(2)
                    .joinToString(", ") { "${it.quantity}x ${it.name}" } +
                    if (tableOrders.flatMap { it.items }.size > 2) "..." else ""

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CardBeige, RoundedCornerShape(12.dp))
                        .border(1.dp, InnerBorder, RoundedCornerShape(12.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // Guest name & Total
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Person,
                                contentDescription = null,
                                tint = TextSecondary,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = primaryOrder.customerName,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "₹${String.format(Locale.US, "%.2f", totalOrderAmount)}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = SuccessGreen
                        )
                    }

                    // Order ID / Rounds + Kitchen Status Pill
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (tableOrders.size > 1) {
                                "${tableOrders.size} Rounds • #${primaryOrder.orderId.takeLast(6)}"
                            } else {
                                "#${primaryOrder.orderId.takeLast(6)}"
                            },
                            fontSize = 11.sp,
                            color = TextMuted,
                            fontWeight = FontWeight.Medium
                        )

                        val (badgeText, badgeBg, badgeFg) = when {
                            isFoodReady -> Triple("READY", SuccessGreenLight, SuccessGreen)
                            allOrdersServed -> Triple("SERVED", SuccessGreenLight, SuccessGreenDark)
                            latestOrder?.normalizedStatus == "PREPARING" -> Triple("PREPARING", WarningAmberLight, WarningAmber)
                            else -> Triple(latestOrder?.normalizedStatus ?: "NEW", WarningAmberLight, WarningAmber)
                        }
                        Box(
                            modifier = Modifier
                                .background(badgeBg, RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = badgeText,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = badgeFg
                            )
                        }
                    }

                    if (combinedSnippet.isNotBlank()) {
                        Text(
                            text = "$totalItemsCount item${if (totalItemsCount > 1) "s" else ""}: $combinedSnippet",
                            fontSize = 11.sp,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Text(
                        text = "Ordered ${formatRelativeAgo(primaryOrder.createdAtMillis)}",
                        fontSize = 10.sp,
                        color = TextMuted
                    )
                }
            } else if (table.status == TableStatus.OCCUPIED) {
                // Seated without order yet
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(WarningAmberLight, RoundedCornerShape(12.dp))
                        .border(1.dp, WarningAmberBorder, RoundedCornerShape(12.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${table.guestsCount.coerceAtLeast(1)} Guests Seated",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = WarningAmber
                        )
                        Box(
                            modifier = Modifier
                                .background(Color.White, RoundedCornerShape(6.dp))
                                .border(1.dp, WarningAmberBorder, RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "Awaiting Order",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = WarningAmber
                            )
                        }
                    }
                    Text(
                        text = formatElapsedMinutes(table.seatingTimeMillis)?.let { "Seated $it ago" } ?: "Just seated • Ready for waiter",
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                }
            } else {
                // Available Card Body (Exact match to Web Table 2, 3, 4)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.EventSeat,
                            contentDescription = null,
                            tint = SuccessGreen,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Ready for Dining",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = SuccessGreen
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Capacity: ",
                            fontSize = 12.sp,
                            color = TextMuted
                        )
                        Text(
                            text = if (table.isCapacityUnverified) "Unverified" else "${table.seatingCapacity} seats",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (table.isCapacityUnverified) WarningAmber else TextPrimary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = InnerBorder)
            Spacer(modifier = Modifier.height(8.dp))

            // 3. Server Attribution Line
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.Default.PersonOutline,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Server: ",
                        fontSize = 11.sp,
                        color = TextMuted
                    )
                    Text(
                        text = table.assignedWaiterName ?: "Unassigned",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (table.assignedWaiterName == null && onClaimClick != null && table.isActionable) {
                    Text(
                        text = "+ Claim",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Terracotta,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onClaimClick)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            // 4. Food Ready or Assistance Call Highlight Pill
            if (isFoodReady) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SuccessGreenLight, RoundedCornerShape(8.dp))
                        .border(1.dp, SuccessGreenBorder, RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Restaurant,
                        contentDescription = null,
                        tint = SuccessGreen,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Food Ready for Pick-up!",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = SuccessGreenDark
                    )
                }
            } else if (tableAssistanceAlert != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(WarningAmberLight, RoundedCornerShape(8.dp))
                        .border(1.dp, WarningAmberBorder, RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.NotificationsActive,
                        contentDescription = null,
                        tint = WarningAmber,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Alert: ${tableAssistanceAlert.description}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = WarningAmber,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = InnerBorder)
            Spacer(modifier = Modifier.height(10.dp))

            // 5. Direct Inline Footer Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when {
                    isFoodReady && onServeFoodClick != null -> {
                        Button(
                            onClick = onServeFoodClick,
                            enabled = !isServingFood,
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldServe),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.RoomService,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isServingFood) "Serving..." else "Serve Food to Table",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1
                            )
                        }
                    }

                    isCleaning && onMarkAvailableClick != null -> {
                        Button(
                            onClick = onMarkAvailableClick,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(38.dp),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CleaningServices,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Mark Clean & Available",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }

                    hasActiveOrders -> {
                        if (onTakeOrderClick != null) {
                            OutlinedButton(
                                onClick = onTakeOrderClick,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, WarmBorder),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                Text(
                                    text = "+ Order",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                )
                            }
                        }
                        if (onBillAndPayClick != null) {
                            Button(
                                onClick = onBillAndPayClick,
                                modifier = Modifier
                                    .weight(1.3f)
                                    .height(38.dp),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ReceiptLong,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Settle Bill",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                    }

                    table.status == TableStatus.OCCUPIED -> {
                        if (onTakeOrderClick != null) {
                            Button(
                                onClick = onTakeOrderClick,
                                modifier = Modifier
                                    .weight(1.3f)
                                    .height(38.dp),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Restaurant,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "+ Take Order",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                        if (onReleaseClick != null) {
                            OutlinedButton(
                                onClick = onReleaseClick,
                                modifier = Modifier
                                    .weight(0.9f)
                                    .height(38.dp),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, WarmBorder),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                Text(
                                    text = "Release",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                )
                            }
                        }
                    }

                    else -> {
                        // Available Card Actions: "Seat Guests" (#183B2B) + "+ Order" (#FDF0E6)
                        if (onSeatGuestsClick != null) {
                            Button(
                                onClick = onSeatGuestsClick,
                                modifier = Modifier
                                    .weight(1.3f)
                                    .height(38.dp),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                                enabled = table.isActionable,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PersonAdd,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = "Seat Guests",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1
                                )
                            }
                        }
                        if (onTakeOrderClick != null) {
                            Button(
                                onClick = onTakeOrderClick,
                                modifier = Modifier
                                    .weight(0.9f)
                                    .height(38.dp),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = TerracottaSoft,
                                    contentColor = Terracotta
                                ),
                                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                Text(
                                    text = "+ Order",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Terracotta,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MatrixStatusPill(
    table: WaiterTable,
    isFoodReady: Boolean,
    hasActiveOrders: Boolean
) {
    val (label, dotColor, bgColor, textColor) = when {
        table.status == TableStatus.CLEANING -> Quad("Cleaning", CleaningPurpleDot, CleaningPurpleLight, CleaningPurple)
        isFoodReady -> Quad("Ready", SuccessGreen, SuccessGreenLight, SuccessGreenDark)
        table.status == TableStatus.OCCUPIED || hasActiveOrders -> Quad("Dining", WarningAmberDot, WarningAmberLight, WarningAmber)
        table.status == TableStatus.RESERVED -> Quad("Reserved", TextSecondary, CardBeige, TextSecondary)
        table.status == TableStatus.DISABLED -> Quad("Offline", ErrorRed, ErrorRedLight, ErrorRed)
        table.status == TableStatus.UNKNOWN -> Quad("Unknown", TextMuted, CardBeige, TextMuted)
        else -> Quad("Available", SuccessGreen, SuccessGreenLight, SuccessGreenDark)
    }

    Row(
        modifier = Modifier
            .background(bgColor, RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .background(dotColor, CircleShape)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = textColor
        )
    }
}

private data class Quad(
    val label: String,
    val dotColor: Color,
    val bgColor: Color,
    val textColor: Color
)

private fun formatRelativeAgo(millis: Long): String {
    if (millis <= 0) return "Just now"
    val diffMins = ((System.currentTimeMillis() - millis) / 60_000L).coerceAtLeast(0L)
    return when {
        diffMins < 1 -> "Just now"
        diffMins < 60 -> "~${diffMins}m ago"
        diffMins < 1440 -> "~${diffMins / 60}h ago"
        else -> "~${diffMins / 1440}d ago"
    }
}

private fun formatElapsedMinutes(seatingTimeMillis: Long?): String? {
    if (seatingTimeMillis == null || seatingTimeMillis <= 0) return null
    val diff = System.currentTimeMillis() - seatingTimeMillis
    if (diff < 0) return null
    val minutes = diff / (60 * 1000)
    return when {
        minutes < 1 -> "Just now"
        minutes < 60 -> "${minutes}m"
        else -> "${minutes / 60}h ${minutes % 60}m"
    }
}
