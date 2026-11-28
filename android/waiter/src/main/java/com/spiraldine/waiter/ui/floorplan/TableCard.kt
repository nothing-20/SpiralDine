package com.spiraldine.waiter.ui.floorplan

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
import com.spiraldine.waiter.data.model.WaiterTable
import com.spiraldine.waiter.ui.theme.BorderLight
import com.spiraldine.waiter.ui.theme.ErrorRed
import com.spiraldine.waiter.ui.theme.InfoBlue
import com.spiraldine.waiter.ui.theme.TextMuted
import com.spiraldine.waiter.ui.theme.TextPrimary
import com.spiraldine.waiter.ui.theme.TextSecondary
import com.spiraldine.waiter.ui.theme.WaiterTeal
import com.spiraldine.waiter.ui.theme.WarningAmber

/**
 * Visual Table Card component rendering a single table on the dining floor.
 *
 * Invariants:
 * 1. Zero Customer PII: customer phone, customer name are NEVER displayed.
 * 2. Zero Financials: order revenue totals, bill amounts are NEVER displayed.
 * 3. Fail-Closed: Unknown/Disabled statuses render as non-actionable.
 * 4. Invalid capacity: Clearly badged as unverified.
 * 5. Read-only: Card click opens details preview only (zero direct mutations).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TableCard(
    table: WaiterTable,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isActionable = table.isActionable
    val isUnknown = table.status == TableStatus.UNKNOWN
    val isDisabled = table.status == TableStatus.DISABLED

    // Card border color reflects status and actionable state
    val borderColor = when {
        isDisabled -> ErrorRed.copy(alpha = 0.4f)
        isUnknown -> TextMuted.copy(alpha = 0.4f)
        table.status == TableStatus.AVAILABLE -> WaiterTeal.copy(alpha = 0.35f)
        table.status == TableStatus.OCCUPIED -> InfoBlue.copy(alpha = 0.35f)
        else -> BorderLight
    }

    val accessibilityDesc = buildString {
        append("Table ${table.tableNumber}, status ${table.status.name}")
        if (table.seatingCapacity > 0) append(", ${table.seatingCapacity} seats")
        if (table.isCapacityUnverified) append(", capacity unverified")
        if (table.assignedWaiterName != null) append(", assigned to ${table.assignedWaiterName}")
        if (table.guestsCount > 0) append(", ${table.guestsCount} guests")
        if (table.hasActiveOrder) append(", active kitchen order")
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
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(1.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            // Header: Table Number & Status Badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = table.tableNumber,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(modifier = Modifier.width(6.dp))
                TableStatusBadge(
                    status = table.status,
                    subStatus = table.subStatus
                )
            }

            // Section / Floor tag
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "${table.section} • ${table.floor}",
                fontSize = 11.sp,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Capacity & Guest Count Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Capacity with unverified warning if invalid
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Group,
                        contentDescription = "Seating capacity",
                        tint = if (table.isCapacityUnverified) WarningAmber else TextMuted,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    if (table.isCapacityUnverified) {
                        Text(
                            text = "Unverified",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = WarningAmber
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Icon(
                            imageVector = Icons.Default.WarningAmber,
                            contentDescription = "Unverified warning",
                            tint = WarningAmber,
                            modifier = Modifier.size(12.dp)
                        )
                    } else {
                        Text(
                            text = "${table.seatingCapacity} seats",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                }

                // Seated guest count if occupied
                if (table.guestsCount > 0 && table.status == TableStatus.OCCUPIED) {
                    Text(
                        text = "${table.guestsCount} seated",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = InfoBlue
                    )
                }
            }

            // Seating Duration
            val elapsed = formatElapsedMinutes(table.seatingTimeMillis)
            if (elapsed != null && table.status == TableStatus.OCCUPIED) {
                Spacer(modifier = Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Schedule,
                        contentDescription = "Seated time",
                        tint = TextMuted,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = elapsed,
                        fontSize = 11.sp,
                        color = TextMuted
                    )
                }
            }

            // Bottom Badges: Active Order & Assigned Waiter
            if (table.hasActiveOrder || table.assignedWaiterName != null) {
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (table.hasActiveOrder) {
                        Box(
                            modifier = Modifier
                                .background(WaiterTeal.copy(alpha = 0.12f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Restaurant,
                                    contentDescription = "Active kitchen order",
                                    tint = WaiterTeal,
                                    modifier = Modifier.size(11.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = "Order Active",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = WaiterTeal
                                )
                            }
                        }
                    }

                    if (table.assignedWaiterName != null) {
                        Box(
                            modifier = Modifier
                                .background(Color.Black.copy(alpha = 0.05f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Person,
                                    contentDescription = "Assigned waiter",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(11.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = table.assignedWaiterName,
                                    fontSize = 10.sp,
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

private fun formatElapsedMinutes(seatingTimeMillis: Long?): String? {
    if (seatingTimeMillis == null || seatingTimeMillis <= 0) return null
    val now = System.currentTimeMillis()
    val diff = now - seatingTimeMillis
    if (diff < 0) return null
    val minutes = diff / (60 * 1000)
    return when {
        minutes < 1 -> "Just seated"
        minutes < 60 -> "${minutes}m"
        else -> {
            val hours = minutes / 60
            val remMin = minutes % 60
            "${hours}h ${remMin}m"
        }
    }
}
