package com.spiraldine.waiter.ui.floorplan

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AssignmentInd
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EventSeat
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MeetingRoom
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.waiter.data.model.TableStatus
import com.spiraldine.waiter.data.model.WaiterServiceAlert
import com.spiraldine.waiter.data.model.WaiterTable
import com.spiraldine.waiter.data.model.WaiterUserProfile
import com.spiraldine.waiter.ui.theme.BorderLight
import com.spiraldine.waiter.ui.theme.ErrorRed
import com.spiraldine.waiter.ui.theme.SuccessGreen
import com.spiraldine.waiter.ui.theme.SuccessGreenLight
import com.spiraldine.waiter.ui.theme.TextMuted
import com.spiraldine.waiter.ui.theme.TextPrimary
import com.spiraldine.waiter.ui.theme.TextSecondary
import com.spiraldine.waiter.ui.theme.WaiterNavy
import com.spiraldine.waiter.ui.theme.WaiterTeal
import com.spiraldine.waiter.ui.theme.WarningAmber

/**
 * Read-Only Table Details Bottom Sheet.
 *
 * Invariants:
 * 1. Zero Direct Firestore Mutations: No claim, release, transfer, or seating actions.
 * 2. Zero Customer PII: Excludes customer phone number and customer name.
 * 3. Zero Financials: Excludes order revenue totals and live bill balances.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TableDetailsBottomSheet(
    table: WaiterTable?,
    sheetState: SheetState,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    profile: WaiterUserProfile? = null,
    isVerificationDegraded: Boolean = false,
    onClaimClick: ((WaiterTable) -> Unit)? = null,
    onOccupyClick: ((WaiterTable) -> Unit)? = null,
    onReleaseClick: ((WaiterTable) -> Unit)? = null,
    onTransferClick: ((WaiterTable) -> Unit)? = null,
    onAssignClick: ((WaiterTable) -> Unit)? = null,
    onStartCleaningClick: ((WaiterTable) -> Unit)? = null,
    onMarkAvailableClick: ((WaiterTable) -> Unit)? = null,
    onTakeOrderClick: ((WaiterTable) -> Unit)? = null,
    onBillAndPayClick: ((WaiterTable) -> Unit)? = null,
    readyOrderAlert: WaiterServiceAlert? = null,
    isServingFood: Boolean = false,
    onServeFoodClick: ((WaiterServiceAlert) -> Unit)? = null
) {
    if (table == null) return

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp)
        ) {
            // Header: Table Number & Close Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = table.tableNumber,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = "${table.section} • ${table.floor}",
                        fontSize = 13.sp,
                        color = TextSecondary
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close details",
                        tint = TextSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Status Badge Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TableStatusBadge(
                    status = table.status,
                    subStatus = table.subStatus
                )
                if (!table.isActionable) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "• Non-actionable",
                        fontSize = 12.sp,
                        color = TextMuted
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider(color = BorderLight)
            Spacer(modifier = Modifier.height(16.dp))

            // Structural Properties Grid
            DetailRow(
                icon = Icons.Default.People,
                label = "Seating Capacity",
                value = if (table.isCapacityUnverified) "0 seats (Unverified)" else "${table.seatingCapacity} seats",
                isWarning = table.isCapacityUnverified
            )

            if (table.guestsCount > 0) {
                Spacer(modifier = Modifier.height(12.dp))
                DetailRow(
                    icon = Icons.Default.Person,
                    label = "Seated Guests",
                    value = "${table.guestsCount} guests"
                )
            }

            if (table.assignedWaiterName != null) {
                Spacer(modifier = Modifier.height(12.dp))
                DetailRow(
                    icon = Icons.Default.Person,
                    label = "Assigned Waiter",
                    value = table.assignedWaiterName
                )
            }

            if (table.seatingTimeMillis != null && table.status == TableStatus.OCCUPIED) {
                Spacer(modifier = Modifier.height(12.dp))
                DetailRow(
                    icon = Icons.Default.Schedule,
                    label = "Seating Elapsed",
                    value = formatElapsedFull(table.seatingTimeMillis)
                )
            }

            if (table.hasActiveOrder) {
                Spacer(modifier = Modifier.height(12.dp))
                DetailRow(
                    icon = Icons.Default.Restaurant,
                    label = "Kitchen Order",
                    value = "Active order in kitchen queue"
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            Spacer(modifier = Modifier.height(20.dp))

            // Operational Actions Section
            if (isVerificationDegraded) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFFFFBEB), RoundedCornerShape(10.dp))
                        .padding(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Actions locked",
                            tint = WarningAmber,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Table mutations locked: Live profile verification degraded (network offline).",
                            fontSize = 12.sp,
                            color = WarningAmber,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            } else {
                val isManagerOrCaptain = profile != null && (
                    profile.role.equals("manager", ignoreCase = true) ||
                    profile.role.equals("captain", ignoreCase = true) ||
                    profile.role.equals("owner", ignoreCase = true) ||
                    profile.role.equals("super_admin", ignoreCase = true)
                )

                Text(
                    text = "Operational Actions",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(10.dp))

                if (readyOrderAlert != null && onServeFoodClick != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(SuccessGreenLight, RoundedCornerShape(10.dp))
                            .padding(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = SuccessGreen,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Food Ready for Pick-up!",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = SuccessGreen
                            )
                        }
                        if (readyOrderAlert.items.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            readyOrderAlert.items.forEach { item ->
                                Text(
                                    text = "• ${item.quantity}x ${item.name}",
                                    fontSize = 12.sp,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = { onServeFoodClick.invoke(readyOrderAlert) },
                            enabled = !isServingFood,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen)
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isServingFood) "Marking Served..." else "Serve Food to Table ${table.tableNumber}",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }

                when (table.status) {
                    TableStatus.AVAILABLE -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { onOccupyClick?.invoke(table) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = WaiterNavy)
                            ) {
                                Icon(Icons.Default.EventSeat, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Seat Guests", fontSize = 13.sp)
                            }
                            OutlinedButton(
                                onClick = { onClaimClick?.invoke(table) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Icon(Icons.Default.TouchApp, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Claim Table", fontSize = 13.sp)
                            }
                        }
                    }

                    TableStatus.OCCUPIED -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (onTakeOrderClick != null) {
                                Button(
                                    onClick = { onTakeOrderClick.invoke(table) },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = WaiterNavy)
                                ) {
                                    Icon(Icons.Default.Restaurant, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Take Order", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            if (onBillAndPayClick != null) {
                                Button(
                                    onClick = { onBillAndPayClick.invoke(table) },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = WaiterTeal)
                                ) {
                                    Icon(Icons.Default.ReceiptLong, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Bill & Pay", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { onReleaseClick?.invoke(table) },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Icon(Icons.Default.MeetingRoom, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Release", fontSize = 13.sp)
                                }
                                OutlinedButton(
                                    onClick = { onTransferClick?.invoke(table) },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Transfer", fontSize = 13.sp)
                                }
                            }
                            Button(
                                onClick = { onStartCleaningClick?.invoke(table) },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = WaiterTeal)
                            ) {
                                Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Start Cleaning", fontSize = 13.sp)
                            }
                        }
                    }

                    TableStatus.CLEANING -> {
                        Button(
                            onClick = { onMarkAvailableClick?.invoke(table) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = WaiterNavy)
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Mark Available", fontSize = 13.sp)
                        }
                    }

                    else -> {
                        Text(
                            text = "No actions available for table status '${table.status}'.",
                            fontSize = 12.sp,
                            color = TextMuted
                        )
                    }
                }

                if (isManagerOrCaptain && onAssignClick != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { onAssignClick.invoke(table) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(Icons.Default.AssignmentInd, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Assign Staff (Manager)", fontSize = 13.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF64748B))
            ) {
                Text("Close", color = Color.White)
            }
        }
    }
}

@Composable
private fun DetailRow(
    icon: ImageVector,
    label: String,
    value: String,
    isWarning: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isWarning) WarningAmber else TextMuted,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                fontSize = 13.sp,
                color = TextSecondary
            )
        }
        Text(
            text = value,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (isWarning) WarningAmber else TextPrimary
        )
    }
}

private fun formatElapsedFull(seatingTimeMillis: Long): String {
    val diff = System.currentTimeMillis() - seatingTimeMillis
    if (diff < 0) return "Just seated"
    val minutes = diff / (60 * 1000)
    return when {
        minutes < 1 -> "Just seated"
        minutes < 60 -> "$minutes minutes"
        else -> {
            val hours = minutes / 60
            val remMin = minutes % 60
            "$hours hr $remMin min"
        }
    }
}
