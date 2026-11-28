package com.spiraldine.kitchen.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.kitchen.data.model.StaffProfile
import com.spiraldine.kitchen.theme.*
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class KdsViewMode {
    GRID,
    COLUMN
}

@Composable
fun KdsHeader(
    profile: StaffProfile,
    listenerState: String,
    pendingActionsCount: Int,
    currentViewMode: KdsViewMode,
    onToggleViewMode: (KdsViewMode) -> Unit,
    onOpenWalkInOrder: (() -> Unit)? = null,
    isMuted: Boolean = false,
    onToggleMute: (() -> Unit)? = null,
    onOpenDiagnostics: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier
) {
    var currentTimeString by remember { mutableStateOf(formatCurrentTime()) }

    // Update clock every 10 seconds (efficient, low CPU)
    LaunchedEffect(Unit) {
        while (true) {
            delay(10000L)
            currentTimeString = formatCurrentTime()
        }
    }

    val isOnline = listenerState == "CONNECTED"
    val statusColor = when (listenerState) {
        "CONNECTED" -> SuccessGreen
        "CONNECTING" -> WarningAmber
        "ERROR" -> ErrorRed
        else -> TextMuted
    }
    val statusBg = when (listenerState) {
        "CONNECTED" -> SuccessGreenLight
        "CONNECTING" -> WarningAmberLight
        "ERROR" -> ErrorRedLight
        else -> KitchenDarkCard
    }

    Surface(
        color = KitchenDarkSurface,
        border = BorderStroke(1.dp, KitchenBorder),
        shape = RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: Brand + Restaurant + Branch info
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    modifier = Modifier.size(42.dp),
                    shape = RoundedCornerShape(10.dp),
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

                Spacer(modifier = Modifier.width(12.dp))

                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = profile.restaurantName,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextLight
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            color = KitchenDarkCard,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = profile.branchId.uppercase(),
                                color = KitchenOrange,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = "Chef ${profile.displayName} • ${profile.role.uppercase()}",
                        fontSize = 12.sp,
                        color = TextMuted
                    )
                }
            }

            // Center: Live Clock & Network Sync Badge
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Live Clock
                Surface(
                    color = KitchenDarkCard,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Schedule,
                            contentDescription = null,
                            tint = TextLight,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = currentTimeString,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextLight
                        )
                    }
                }

                // Connection State Badge
                Surface(
                    color = statusBg,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(statusColor, shape = CircleShape)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isOnline) "LIVE" else listenerState,
                            color = statusColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Pending Offline Actions Counter (if > 0)
                if (pendingActionsCount > 0) {
                    Surface(
                        color = WarningAmberLight,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.CloudQueue,
                                contentDescription = null,
                                tint = WarningAmber,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "$pendingActionsCount PENDING",
                                color = WarningAmber,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Right: View Mode Toggle (Grid/Column) + Diagnostics + Logout
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // View Mode Toggle Button
                Surface(
                    color = KitchenDarkCard,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Row(modifier = Modifier.padding(4.dp)) {
                        IconButton(
                            onClick = { onToggleViewMode(KdsViewMode.GRID) },
                            modifier = Modifier
                                .size(32.dp)
                                .background(
                                    if (currentViewMode == KdsViewMode.GRID) KitchenOrange else Color.Transparent,
                                    shape = RoundedCornerShape(6.dp)
                                )
                        ) {
                            Icon(
                                imageVector = Icons.Default.GridView,
                                contentDescription = "Grid View",
                                tint = if (currentViewMode == KdsViewMode.GRID) SurfaceWhite else TextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        IconButton(
                            onClick = { onToggleViewMode(KdsViewMode.COLUMN) },
                            modifier = Modifier
                                .size(32.dp)
                                .background(
                                    if (currentViewMode == KdsViewMode.COLUMN) KitchenOrange else Color.Transparent,
                                    shape = RoundedCornerShape(6.dp)
                                )
                        ) {
                            Icon(
                                imageVector = Icons.Default.ViewColumn,
                                contentDescription = "Column View",
                                tint = if (currentViewMode == KdsViewMode.COLUMN) SurfaceWhite else TextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                // Walk-in Order Button
                if (onOpenWalkInOrder != null) {
                    Button(
                        onClick = onOpenWalkInOrder,
                        colors = ButtonDefaults.buttonColors(containerColor = KitchenOrange),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, tint = SurfaceWhite, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("+ Walk-In", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = SurfaceWhite)
                    }
                }

                // Mute / Unmute Button
                if (onToggleMute != null) {
                    IconButton(
                        onClick = onToggleMute,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = if (isMuted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                            contentDescription = if (isMuted) "Unmute Audio" else "Mute Audio",
                            tint = if (isMuted) WarningAmber else TextLight,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Diagnostics Button
                IconButton(
                    onClick = onOpenDiagnostics,
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Dns,
                        contentDescription = "Diagnostics",
                        tint = TextLight,
                        modifier = Modifier.size(20.dp)
                    )
                }

                // Logout Button
                OutlinedButton(
                    onClick = onLogout,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextLight),
                    border = BorderStroke(1.dp, KitchenBorder),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ExitToApp,
                        contentDescription = "Log out",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Exit", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

private fun formatCurrentTime(): String {
    val fmt = SimpleDateFormat("hh:mm a", Locale.getDefault())
    return fmt.format(Date())
}
