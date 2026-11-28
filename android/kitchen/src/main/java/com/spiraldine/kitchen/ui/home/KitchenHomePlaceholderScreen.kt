package com.spiraldine.kitchen.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.kitchen.data.model.StaffProfile
import com.spiraldine.kitchen.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class KitchenSyncDiagnostics(
    val connectionStatus: String = "DISCONNECTED",
    val restaurantName: String = "",
    val branchName: String = "",
    val activeOrdersCount: Int = 0,
    val cachedOrdersCount: Int = 0,
    val pendingActionsCount: Int = 0,
    val lastSyncTimestamp: Long = 0L,
    val lastSyncError: String? = null
)

@Composable
fun KitchenHomePlaceholderScreen(
    profile: StaffProfile,
    diagnostics: KitchenSyncDiagnostics = KitchenSyncDiagnostics(),
    onLogout: () -> Unit
) {
    val timeFormatter = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    val lastSyncDisplay = if (diagnostics.lastSyncTimestamp > 0L) {
        timeFormatter.format(Date(diagnostics.lastSyncTimestamp))
    } else {
        "Never"
    }

    val isConnected = diagnostics.connectionStatus == "CONNECTED"
    val statusBadgeColor = when (diagnostics.connectionStatus) {
        "CONNECTED" -> SuccessGreen
        "CONNECTING" -> WarningAmber
        "ERROR" -> ErrorRed
        else -> TextMuted
    }
    val statusBadgeBg = when (diagnostics.connectionStatus) {
        "CONNECTED" -> SuccessGreenLight
        "CONNECTING" -> WarningAmberLight
        "ERROR" -> ErrorRedLight
        else -> KitchenDarkCard
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(KitchenDarkBackground)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp)
        ) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        modifier = Modifier.size(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = KitchenOrange
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.SoupKitchen,
                                contentDescription = null,
                                tint = SurfaceWhite,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(14.dp))

                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = profile.restaurantName,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextLight
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                color = KitchenDarkCard,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = profile.branchId.uppercase(),
                                    color = KitchenOrange,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = "SpiralDine KDS • Station Terminal",
                            fontSize = 12.sp,
                            color = TextMuted
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Connection State Badge
                    Surface(
                        color = statusBadgeBg,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .background(statusBadgeColor, shape = CircleShape)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = diagnostics.connectionStatus,
                                color = statusBadgeColor,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(16.dp))

                    OutlinedButton(
                        onClick = onLogout,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextLight),
                        border = BorderStroke(1.dp, KitchenBorder)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = "Log out", modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Log Out", fontSize = 13.sp)
                    }
                }
            }

            // Staff Profile & Terminal Info Card
            Card(
                colors = CardDefaults.cardColors(containerColor = KitchenDarkSurface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                modifier = Modifier.size(44.dp),
                                shape = CircleShape,
                                color = KitchenDarkCard
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Person,
                                        contentDescription = null,
                                        tint = TextLight,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column {
                                Text(
                                    text = profile.displayName,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextLight
                                )
                                Text(
                                    text = profile.email,
                                    fontSize = 12.sp,
                                    color = TextMuted
                                )
                            }
                        }

                        Surface(
                            color = KitchenDarkCard,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Badge, contentDescription = null, tint = KitchenOrange, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = profile.role.uppercase(),
                                    color = TextLight,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Diagnostic & Real-Time Sync Dashboard Card (Prompt Requirement 8)
            Card(
                colors = CardDefaults.cardColors(containerColor = KitchenDarkSurface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().weight(1f)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Dns, contentDescription = null, tint = KitchenOrange, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Phase 3 Real-Time Sync & Local Cache Diagnostics",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextLight
                            )
                        }
                        Text(
                            text = "Room SQLite Cache Active",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = SuccessGreen
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    HorizontalDivider(color = KitchenBorder)
                    Spacer(modifier = Modifier.height(16.dp))

                    // 8 Core Diagnostic Items
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        DiagnosticMetricBox(
                            title = "Active Live Orders",
                            value = "${diagnostics.activeOrdersCount}",
                            subtitle = "KDS queue orders",
                            icon = Icons.AutoMirrored.Filled.ReceiptLong,
                            color = KitchenOrange,
                            modifier = Modifier.weight(1f)
                        )
                        DiagnosticMetricBox(
                            title = "Local Cached Orders",
                            value = "${diagnostics.cachedOrdersCount}",
                            subtitle = "Room SQLite storage",
                            icon = Icons.Default.Storage,
                            color = InfoBlue,
                            modifier = Modifier.weight(1f)
                        )
                        DiagnosticMetricBox(
                            title = "Offline Pending Actions",
                            value = "${diagnostics.pendingActionsCount}",
                            subtitle = "Durable mutation queue",
                            icon = Icons.Default.PendingActions,
                            color = if (diagnostics.pendingActionsCount > 0) WarningAmber else SuccessGreen,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        DiagnosticInfoRow(
                            label = "Connection Status",
                            value = diagnostics.connectionStatus,
                            isOk = isConnected,
                            modifier = Modifier.weight(1f)
                        )
                        DiagnosticInfoRow(
                            label = "Selected Restaurant",
                            value = "${profile.restaurantName} (${profile.tenantId})",
                            isOk = true,
                            modifier = Modifier.weight(1f)
                        )
                        DiagnosticInfoRow(
                            label = "Selected Branch",
                            value = profile.branchId,
                            isOk = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        DiagnosticInfoRow(
                            label = "Last Successful Sync",
                            value = lastSyncDisplay,
                            isOk = diagnostics.lastSyncTimestamp > 0L,
                            modifier = Modifier.weight(1f)
                        )
                        DiagnosticInfoRow(
                            label = "Last Sync Error",
                            value = diagnostics.lastSyncError ?: "None (Clean)",
                            isOk = diagnostics.lastSyncError == null,
                            modifier = Modifier.weight(2f)
                        )
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    Surface(
                        color = KitchenDarkCard,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Info, contentDescription = null, tint = TextMuted, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Authoritative Source of Truth: Firestore & Serverless APIs. Room acts strictly as local cache and durable offline action queue.",
                                fontSize = 12.sp,
                                color = TextMuted
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DiagnosticMetricBox(
    title: String,
    value: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    color: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = KitchenDarkCard,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, fontSize = 12.sp, color = TextMuted, fontWeight = FontWeight.Bold)
                Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(value, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextLight)
            Spacer(modifier = Modifier.height(4.dp))
            Text(subtitle, fontSize = 11.sp, color = TextMuted)
        }
    }
}

@Composable
fun DiagnosticInfoRow(
    label: String,
    value: String,
    isOk: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        color = KitchenDarkCard,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(label.uppercase(), fontSize = 10.sp, color = TextMuted, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = if (isOk) TextLight else ErrorRed,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        }
    }
}
