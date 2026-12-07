package com.spiraldine.kitchen.ui.components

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.kitchen.data.local.KitchenOrderItemEntity
import com.spiraldine.kitchen.data.model.KdsOrderWithItems
import com.spiraldine.kitchen.data.model.KitchenCourseRouter
import com.spiraldine.kitchen.theme.BorderLight
import com.spiraldine.kitchen.theme.CreamBeige
import com.spiraldine.kitchen.theme.CreamSoftPill
import com.spiraldine.kitchen.theme.ErrorRed
import com.spiraldine.kitchen.theme.ErrorRedLight
import com.spiraldine.kitchen.theme.ForestGreen
import com.spiraldine.kitchen.theme.ForestGreenLight
import com.spiraldine.kitchen.theme.InfoBlue
import com.spiraldine.kitchen.theme.InfoBlueLight
import com.spiraldine.kitchen.theme.StationBeverages
import com.spiraldine.kitchen.theme.StationChinese
import com.spiraldine.kitchen.theme.StationDesserts
import com.spiraldine.kitchen.theme.StationMainKitchen
import com.spiraldine.kitchen.theme.StationStarters
import com.spiraldine.kitchen.theme.StationTandoor
import com.spiraldine.kitchen.theme.SuccessGreen
import com.spiraldine.kitchen.theme.SuccessGreenLight
import com.spiraldine.kitchen.theme.SurfaceWhite
import com.spiraldine.kitchen.theme.TerracottaOrange
import com.spiraldine.kitchen.theme.TerracottaOrangeLight
import com.spiraldine.kitchen.theme.TextMuted
import com.spiraldine.kitchen.theme.TextPrimary
import com.spiraldine.kitchen.theme.TextSecondary
import com.spiraldine.kitchen.theme.WarningAmber
import com.spiraldine.kitchen.theme.WarningAmberLight
import com.spiraldine.kitchen.ui.util.KitchenTimerUtils
import com.spiraldine.kitchen.ui.util.OrderUrgency

enum class TicketDensity(val label: String, val phoneColumns: Int) {
    COMFORTABLE("1×", 1),
    ULTRA_COMPACT("2×", 2),
    MICRO_3COL("3×", 3)
}

@Composable
fun OrderCard(
    orderWithItems: KdsOrderWithItems,
    filterStation: String = "ALL",
    currentTimeMs: Long = System.currentTimeMillis(),
    onUpdateItemStatus: ((orderId: String, orderItemId: String, newStatus: String, currentStatus: String) -> Unit)? = null,
    onBulkUpdateStatus: ((orderId: String, itemIds: List<String>, newStatus: String) -> Unit)? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    assignedChefName: String? = null,
    isPaused: Boolean = false,
    isDelayed: Boolean = false,
    density: TicketDensity = TicketDensity.COMFORTABLE,
    displayOrderNumber: String? = null
) {
    if (density == TicketDensity.MICRO_3COL) {
        CompactOrderCard(
            orderWithItems = orderWithItems,
            filterStation = filterStation,
            currentTimeMs = currentTimeMs,
            onUpdateItemStatus = onUpdateItemStatus,
            onBulkUpdateStatus = onBulkUpdateStatus,
            onClick = onClick,
            modifier = modifier,
            assignedChefName = assignedChefName,
            isPaused = isPaused,
            isDelayed = isDelayed,
            isMicro3Col = true
        )
        return
    }

    val order = orderWithItems.order
    val displayItems = orderWithItems.itemsForStation(filterStation)
    val elapsedMinutes = KitchenTimerUtils.getElapsedMinutes(order.serverCreatedAt, currentTimeMs)
    val urgency = KitchenTimerUtils.getUrgencyLevel(order.status, order.priority, elapsedMinutes)
    val effectiveDelayed = isDelayed || urgency == OrderUrgency.CRITICAL
    val statusClean = order.status.trim().uppercase()

    // Per-card checkbox selection state matching Web Laptop KDS
    var selectedItemIds by remember(order.orderId) { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(displayItems.map { it.orderItemId to it.status }) {
        val validSelectable = displayItems
            .filter { it.status !in setOf("READY", "SERVED", "CANCELLED") }
            .map { it.orderItemId }
            .toSet()
        selectedItemIds = selectedItemIds.intersect(validSelectable)
    }

    val selectableItems = displayItems.filter { it.status !in setOf("READY", "SERVED", "CANCELLED") }
    val allSelectableChecked = selectableItems.isNotEmpty() && selectedItemIds.size == selectableItems.size

    val headerIconBg = when {
        effectiveDelayed -> ErrorRedLight
        statusClean == "READY" -> SuccessGreenLight
        else -> WarningAmberLight
    }
    val headerIconTint = when {
        effectiveDelayed -> ErrorRed
        statusClean == "READY" -> SuccessGreen
        else -> WarningAmber
    }

    val borderColor = when {
        effectiveDelayed -> ErrorRed.copy(alpha = 0.55f)
        urgency == OrderUrgency.WARNING -> WarningAmber.copy(alpha = 0.65f)
        else -> BorderLight
    }

    // Group item counts by Web Station name matching Web card sub-header
    val stationCounts = remember(displayItems) {
        val map = LinkedHashMap<String, Int>()
        displayItems.filter { it.status != "CANCELLED" }.forEach { item ->
            val st = KitchenCourseRouter.resolveWebStationName(item.station, item.name)
            map[st] = (map[st] ?: 0) + 1
        }
        map
    }

    val isDense2Col = density == TicketDensity.ULTRA_COMPACT
    val cardPad = if (isDense2Col) 10.dp else 13.dp

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(if (effectiveDelayed) 1.5.dp else 1.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(cardPad)) {
            // 1. Header Row: Left Icon + Table 1 + #ORD-... | Right Timer + PRIORITY pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = headerIconBg,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.size(if (isDense2Col) 26.dp else 30.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Restaurant,
                                contentDescription = null,
                                tint = headerIconTint,
                                modifier = Modifier.size(if (isDense2Col) 14.dp else 16.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = formatCompactTableLabel(order, short = isDense2Col),
                            fontSize = if (isDense2Col) 13.sp else 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "#${(displayOrderNumber ?: order.orderId).uppercase()}",
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace,
                            color = TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val tColor = when {
                            effectiveDelayed -> ErrorRed
                            urgency == OrderUrgency.WARNING -> WarningAmber
                            else -> SuccessGreen
                        }
                        Icon(
                            imageVector = Icons.Default.AccessTime,
                            contentDescription = null,
                            tint = tColor,
                            modifier = Modifier.size(11.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "${elapsedMinutes} min",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = tColor
                        )
                    }
                    if (effectiveDelayed || order.priority.equals("high", true) || order.priority.equals("critical", true)) {
                        Spacer(modifier = Modifier.height(3.dp))
                        Surface(color = ErrorRed, shape = RoundedCornerShape(4.dp)) {
                            Text(
                                text = "PRIORITY",
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold,
                                color = SurfaceWhite,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
            }

            // Optional Chef / Hold / Kitchen Notes slim strip
            if (isPaused || statusClean == "PAUSED" || !assignedChefName.isNullOrBlank() || !order.kitchenNotes.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isPaused || statusClean == "PAUSED") {
                        Surface(color = WarningAmberLight, shape = RoundedCornerShape(5.dp)) {
                            Row(modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Pause, contentDescription = null, tint = WarningAmber, modifier = Modifier.size(10.dp))
                                Spacer(modifier = Modifier.width(3.dp))
                                Text("ON HOLD", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = WarningAmber)
                            }
                        }
                    }
                    if (!assignedChefName.isNullOrBlank()) {
                        Surface(color = ForestGreenLight, shape = RoundedCornerShape(5.dp)) {
                            Row(modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Person, contentDescription = null, tint = ForestGreen, modifier = Modifier.size(10.dp))
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(assignedChefName, fontSize = 9.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                            }
                        }
                    }
                    if (!order.kitchenNotes.isNullOrBlank()) {
                        Surface(color = WarningAmberLight, shape = RoundedCornerShape(5.dp)) {
                            Row(modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.AutoMirrored.Filled.Notes, contentDescription = null, tint = WarningAmber, modifier = Modifier.size(10.dp))
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(order.kitchenNotes ?: "", fontSize = 9.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 2. Station Breakdown Chips + Select All / Clear (N) Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    stationCounts.forEach { (stName, stQty) ->
                        val stColor = getStationColor(stName)
                        Surface(
                            color = stColor.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "$stName ($stQty)",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = stColor,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                if (selectableItems.isNotEmpty() && onBulkUpdateStatus != null) {
                    Spacer(modifier = Modifier.width(6.dp))
                    val hasSelected = selectedItemIds.isNotEmpty()
                    Surface(
                        onClick = {
                            selectedItemIds = if (hasSelected) {
                                emptySet()
                            } else {
                                selectableItems.map { it.orderItemId }.toSet()
                            }
                        },
                        color = if (hasSelected) WarningAmberLight else SurfaceWhite,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, if (hasSelected) WarningAmber.copy(alpha = 0.55f) else BorderLight)
                    ) {
                        Text(
                            text = if (hasSelected) "Clear (${selectedItemIds.size})" else "Select All",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (hasSelected) WarningAmber else TextSecondary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 3. Checkboxed Sub-Cards for Every Item (matching Web Screenshots 1-3!)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                displayItems.forEach { item ->
                    val isSelectable = item.status !in setOf("READY", "SERVED", "CANCELLED")
                    val isChecked = item.orderItemId in selectedItemIds
                    val itemStation = KitchenCourseRouter.resolveWebStationName(item.station, item.name)

                    val (badgeText, badgeBg, badgeBorder, badgeTextColor) = when (item.status) {
                        "READY" -> Quad("✓ Ready", SuccessGreenLight, SuccessGreen.copy(alpha = 0.35f), SuccessGreen)
                        "PREPARING", "COOKING" -> {
                            val cookingMins = if (!item.preparationStartedAt.isNullOrBlank()) {
                                KitchenTimerUtils.getElapsedMinutes(item.preparationStartedAt, currentTimeMs)
                            } else 0L
                            Quad("Preparing | ${cookingMins} min", InfoBlueLight, InfoBlue.copy(alpha = 0.4f), InfoBlue)
                        }
                        "SERVED" -> Quad("✓ Served", CreamSoftPill, BorderLight, TextMuted)
                        "CANCELLED" -> Quad("Cancelled", ErrorRedLight, ErrorRed.copy(alpha = 0.3f), ErrorRed)
                        else -> Quad("Not Started | ${item.prepTimeMinutes} min", Color(0xFFF3F4F6), BorderLight, TextSecondary)
                    }

                    Surface(
                        color = if (isChecked) Color(0xFFFFFBEB) else SurfaceWhite,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, if (isChecked) WarningAmber.copy(alpha = 0.7f) else BorderLight),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (isSelectable) {
                                    selectedItemIds = if (isChecked) {
                                        selectedItemIds - item.orderItemId
                                    } else {
                                        selectedItemIds + item.orderItemId
                                    }
                                } else {
                                    onClick()
                                }
                            }
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp)) {
                            // Item Row 1: Checkbox + Count Pill + Dish Name
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isSelectable) {
                                    Checkbox(
                                        checked = isChecked,
                                        onCheckedChange = { checked ->
                                            selectedItemIds = if (checked) {
                                                selectedItemIds + item.orderItemId
                                            } else {
                                                selectedItemIds - item.orderItemId
                                            }
                                        },
                                        colors = CheckboxDefaults.colors(
                                            checkedColor = InfoBlue,
                                            uncheckedColor = TextMuted
                                        ),
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                } else {
                                    VegNonVegIndicator(isVeg = item.isVeg)
                                    Spacer(modifier = Modifier.width(6.dp))
                                }

                                Surface(
                                    color = CreamBeige,
                                    shape = RoundedCornerShape(5.dp),
                                    border = BorderStroke(0.5.dp, BorderLight)
                                ) {
                                    Text(
                                        text = "${item.count}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(7.dp))

                                Text(
                                    text = item.name,
                                    fontSize = if (isDense2Col) 12.sp else 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (item.status == "SERVED" || item.status == "CANCELLED") TextMuted else TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )

                                if (isSelectable) {
                                    Spacer(modifier = Modifier.width(4.dp))
                                    VegNonVegIndicator(isVeg = item.isVeg)
                                }
                            }

                            Spacer(modifier = Modifier.height(5.dp))

                            // Item Row 2: Station Tag (left) + Clickable Status/Timer Chip (right)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    color = SurfaceWhite,
                                    shape = RoundedCornerShape(5.dp),
                                    border = BorderStroke(0.8.dp, BorderLight)
                                ) {
                                    Text(
                                        text = itemStation,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = TextSecondary,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }

                                Surface(
                                    color = badgeBg,
                                    shape = RoundedCornerShape(5.dp),
                                    border = BorderStroke(0.8.dp, badgeBorder),
                                    modifier = if (onUpdateItemStatus != null && isSelectable) {
                                        Modifier.clickable {
                                            val next = if (item.status == "PREPARING" || item.status == "COOKING") "READY" else "PREPARING"
                                            onUpdateItemStatus(order.orderId, item.orderItemId, next, item.status)
                                        }
                                    } else Modifier
                                ) {
                                    Text(
                                        text = badgeText,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = badgeTextColor,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 4. Footer CTA Bar: Primary Forest Green Button + "..." Menu Button
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val checkedItems = displayItems.filter { it.orderItemId in selectedItemIds }
                val unstarted = displayItems.filter { it.status == "NOT_STARTED" || it.status == "NEW" }
                val preparing = displayItems.filter { it.status == "PREPARING" || it.status == "COOKING" }

                when {
                    isPaused || statusClean == "PAUSED" -> {
                        Surface(
                            onClick = onClick,
                            color = WarningAmberLight,
                            shape = RoundedCornerShape(9.dp),
                            modifier = Modifier.weight(1f).height(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("⏸ On Hold • Tap to Resume", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = WarningAmber)
                            }
                        }
                    }
                    checkedItems.isNotEmpty() && onBulkUpdateStatus != null -> {
                        val hasUnstarted = checkedItems.any { it.status == "NOT_STARTED" || it.status == "NEW" }
                        val targetStatus = if (hasUnstarted) "PREPARING" else "READY"
                        val btnBg = if (hasUnstarted) ForestGreen else SuccessGreen
                        val btnText = if (hasUnstarted) {
                            "START SELECTED (${checkedItems.size})"
                        } else {
                            "READY SELECTED (${checkedItems.size})"
                        }
                        Button(
                            onClick = {
                                onBulkUpdateStatus(order.orderId, checkedItems.map { it.orderItemId }, targetStatus)
                                selectedItemIds = emptySet()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = btnBg),
                            shape = RoundedCornerShape(9.dp),
                            modifier = Modifier.weight(1f).height(36.dp),
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Icon(
                                imageVector = if (hasUnstarted) Icons.Default.PlayArrow else Icons.Default.Check,
                                contentDescription = null,
                                tint = SurfaceWhite,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(btnText, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = SurfaceWhite)
                        }
                    }
                    unstarted.isNotEmpty() && onUpdateItemStatus != null -> {
                        val nextItem = unstarted.first()
                        Button(
                            onClick = {
                                onUpdateItemStatus(order.orderId, nextItem.orderItemId, "PREPARING", nextItem.status)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                            shape = RoundedCornerShape(9.dp),
                            modifier = Modifier.weight(1f).height(36.dp),
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, tint = SurfaceWhite, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Start Next Item", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = SurfaceWhite)
                        }
                    }
                    preparing.isNotEmpty() && onUpdateItemStatus != null -> {
                        val nextItem = preparing.first()
                        Button(
                            onClick = {
                                onUpdateItemStatus(order.orderId, nextItem.orderItemId, "READY", nextItem.status)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen),
                            shape = RoundedCornerShape(9.dp),
                            modifier = Modifier.weight(1f).height(36.dp),
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = SurfaceWhite, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Ready Next Item", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = SurfaceWhite)
                        }
                    }
                    else -> {
                        Surface(
                            color = SuccessGreenLight,
                            shape = RoundedCornerShape(9.dp),
                            border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.35f)),
                            modifier = Modifier.weight(1f).height(36.dp)
                        ) {
                            Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = SuccessGreen, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Ready to Serve", color = SuccessGreen, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Overflow "..." button matching Web Card footer
                Surface(
                    onClick = onClick,
                    color = SurfaceWhite,
                    shape = RoundedCornerShape(9.dp),
                    border = BorderStroke(1.dp, BorderLight),
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.MoreHoriz, contentDescription = "Order Options", tint = TextPrimary, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
fun CompactOrderCard(
    orderWithItems: KdsOrderWithItems,
    filterStation: String = "ALL",
    currentTimeMs: Long = System.currentTimeMillis(),
    onUpdateItemStatus: ((orderId: String, orderItemId: String, newStatus: String, currentStatus: String) -> Unit)? = null,
    onBulkUpdateStatus: ((orderId: String, itemIds: List<String>, newStatus: String) -> Unit)? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    assignedChefName: String? = null,
    isPaused: Boolean = false,
    isDelayed: Boolean = false,
    isMicro3Col: Boolean = false
) {
    val order = orderWithItems.order
    val displayItems = orderWithItems.itemsForStation(filterStation)
    val elapsedMinutes = KitchenTimerUtils.getElapsedMinutes(order.serverCreatedAt, currentTimeMs)
    val urgency = KitchenTimerUtils.getUrgencyLevel(order.status, order.priority, elapsedMinutes)
    val effectiveDelayed = isDelayed || urgency == OrderUrgency.CRITICAL
    val statusClean = order.status.trim().uppercase()

    val accentColor = when {
        effectiveDelayed -> ErrorRed
        isPaused || statusClean == "PAUSED" -> WarningAmber
        statusClean == "READY" -> SuccessGreen
        statusClean == "PREPARING" || statusClean == "COOKING" -> ForestGreen
        else -> TerracottaOrange
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, if (effectiveDelayed) ErrorRed.copy(alpha = 0.7f) else BorderLight),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.size(6.dp).background(accentColor, CircleShape))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = formatCompactTableLabel(order, short = true),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "${elapsedMinutes}m",
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (effectiveDelayed) ErrorRed else TextSecondary
                )
            }

            Spacer(modifier = Modifier.height(4.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                displayItems.take(4).forEach { item ->
                    val canTap = onUpdateItemStatus != null &&
                        (item.status == "NOT_STARTED" || item.status == "NEW" || item.status == "PREPARING" || item.status == "COOKING")
                    val stColor = when (item.status) {
                        "READY" -> SuccessGreen
                        "PREPARING", "COOKING" -> InfoBlue
                        "SERVED", "CANCELLED" -> TextMuted
                        else -> ForestGreen
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (canTap && onUpdateItemStatus != null) {
                                    Modifier.clickable {
                                        val next = if (item.status == "PREPARING" || item.status == "COOKING") "READY" else "PREPARING"
                                        onUpdateItemStatus(order.orderId, item.orderItemId, next, item.status)
                                    }
                                } else Modifier
                            ),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${item.count}× ${item.name}",
                            fontSize = 10.sp,
                            color = if (item.status == "SERVED") TextMuted else TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = when (item.status) {
                                "NOT_STARTED", "NEW" -> "▶"
                                "PREPARING", "COOKING" -> "✓"
                                "READY" -> "OK"
                                else -> "•"
                            },
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = stColor
                        )
                    }
                }
            }

            if (onBulkUpdateStatus != null && !isPaused && statusClean != "PAUSED") {
                val unstarted = displayItems.filter { it.status == "NOT_STARTED" || it.status == "NEW" }
                val preparing = displayItems.filter { it.status == "PREPARING" || it.status == "COOKING" }
                Spacer(modifier = Modifier.height(5.dp))
                if (unstarted.isNotEmpty()) {
                    Surface(
                        onClick = { onBulkUpdateStatus(order.orderId, unstarted.map { it.orderItemId }, "PREPARING") },
                        color = ForestGreen,
                        shape = RoundedCornerShape(5.dp),
                        modifier = Modifier.fillMaxWidth().height(22.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("▶ Cook (${unstarted.size})", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = SurfaceWhite)
                        }
                    }
                } else if (preparing.isNotEmpty()) {
                    Surface(
                        onClick = { onBulkUpdateStatus(order.orderId, preparing.map { it.orderItemId }, "READY") },
                        color = SuccessGreen,
                        shape = RoundedCornerShape(5.dp),
                        modifier = Modifier.fillMaxWidth().height(22.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("✓ Ready", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = SurfaceWhite)
                        }
                    }
                }
            }
        }
    }
}

private fun formatCompactTableLabel(
    order: com.spiraldine.kitchen.data.local.KitchenOrderEntity,
    short: Boolean = false
): String {
    val cleanNum = order.tableNumber.removePrefix("Table ").removePrefix("T-").trim()
    return when {
        !order.tableName.isNullOrBlank() -> if (short) order.tableName!!.replace("Table ", "T-") else order.tableName!!
        order.tableNumber.isNotBlank() && !order.tableNumber.equals("Takeout", ignoreCase = true) ->
            if (short) "T-$cleanNum" else "Table $cleanNum"
        order.orderType.equals("takeaway", ignoreCase = true) ||
            order.orderType.equals("takeout", ignoreCase = true) -> "Takeaway"
        order.orderType.equals("walk_in", ignoreCase = true) -> "Walk-in"
        else -> "Order"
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
        "PREPARING" -> InfoBlue
        "SERVED" -> TextMuted
        "CANCELLED" -> ErrorRed
        else -> ForestGreen
    }
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            VegNonVegIndicator(isVeg = item.isVeg)
            Spacer(modifier = Modifier.width(6.dp))
            Text("${item.count}x ${item.name}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Surface(color = itemStatusColor.copy(alpha = 0.14f), shape = RoundedCornerShape(5.dp)) {
            Text(item.status.take(5), fontSize = 9.sp, fontWeight = FontWeight.Bold, color = itemStatusColor, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
        }
    }
}

@Composable
fun VegNonVegIndicator(isVeg: Boolean) {
    val color = if (isVeg) SuccessGreen else ErrorRed
    Surface(
        modifier = Modifier.size(11.dp),
        shape = RoundedCornerShape(2.dp),
        color = Color.Transparent,
        border = BorderStroke(1.2.dp, color)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Box(modifier = Modifier.size(4.5.dp).background(color, shape = CircleShape))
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
