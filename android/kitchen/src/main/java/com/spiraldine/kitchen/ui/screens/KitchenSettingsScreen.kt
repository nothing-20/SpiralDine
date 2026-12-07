package com.spiraldine.kitchen.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.DisplaySettings
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.kitchen.data.model.StaffProfile
import com.spiraldine.kitchen.theme.BorderLight
import com.spiraldine.kitchen.theme.CreamBeige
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
import com.spiraldine.kitchen.theme.TextPrimary
import com.spiraldine.kitchen.theme.TextSecondary
import com.spiraldine.kitchen.theme.WarmCreamBackground
import com.spiraldine.kitchen.theme.WarningAmber
import com.spiraldine.kitchen.theme.WarningAmberLight

private data class SettingsPreviewCard(
    val title: String,
    val description: String,
    val icon: ImageVector,
    val tint: Color,
    val bg: Color
)

@Composable
fun KitchenSettingsScreen(
    profile: StaffProfile,
    isMuted: Boolean,
    onToggleMute: () -> Unit,
    isKioskLocked: Boolean,
    onToggleKioskLock: () -> Unit,
    pendingActionsCount: Int,
    onOpenDiagnostics: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier
) {
    val previewCards = listOf(
        SettingsPreviewCard(
            title = "Display Settings",
            description = "Configure KDS display layout, font sizes, card density, and auto-refresh intervals.",
            icon = Icons.Default.DisplaySettings,
            tint = InfoBlue,
            bg = InfoBlueLight
        ),
        SettingsPreviewCard(
            title = "SLA Targets",
            description = "Set target preparation times per category, priority thresholds, and delay alerts.",
            icon = Icons.Default.Schedule,
            tint = WarningAmber,
            bg = WarningAmberLight
        ),
        SettingsPreviewCard(
            title = "Notification Preferences",
            description = "Configure sound alerts, voice notifications, push notifications, and escalation rules.",
            icon = Icons.Default.NotificationsActive,
            tint = WarningAmber,
            bg = WarningAmberLight
        ),
        SettingsPreviewCard(
            title = "Station Configuration",
            description = "Define cooking stations, assign menu categories, set station capacities and chef assignments.",
            icon = Icons.Default.Restaurant,
            tint = SuccessGreen,
            bg = SuccessGreenLight
        ),
        SettingsPreviewCard(
            title = "Shift Rules",
            description = "Configure shift duration limits, break reminders, overtime alerts, and auto-assignment rules.",
            icon = Icons.Default.Groups,
            tint = Color(0xFF7C3AED),
            bg = Color(0xFFF3E8FF)
        ),
        SettingsPreviewCard(
            title = "Capacity Settings",
            description = "Set maximum kitchen capacity, order throttling rules, and overload warnings.",
            icon = Icons.Default.Speed,
            tint = TerracottaOrange,
            bg = TerracottaOrangeLight
        )
    )

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(WarmCreamBackground),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Hero Header Card (Web Screenshot 7 Parity)
        item {
            Surface(
                color = SurfaceWhite,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, BorderLight),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text(
                        text = "KITCHEN CONFIGURATION & RULES",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Kitchen Settings",
                        fontSize = 24.sp,
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Configure kitchen display system layouts, SLAs, stations, and operations",
                        fontSize = 13.sp,
                        color = TextSecondary
                    )
                }
            }
        }

        // Amber Notice Banner
        item {
            Surface(
                color = WarningAmberLight,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, WarningAmber.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "SETTINGS MODULE — COMING SOON",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = WarningAmber
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Cloud rule editing is currently managed through restaurant defaults. Live device controls below apply immediately to this terminal.",
                        fontSize = 12.sp,
                        color = TextPrimary
                    )
                }
            }
        }

        // Live Mobile Terminal Controls Card
        item {
            Surface(
                color = SurfaceWhite,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, BorderLight),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Mobile Terminal Controls", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    Text("${profile.displayName} • ${profile.role.uppercase()} • ${profile.restaurantName}", fontSize = 12.sp, color = TextSecondary)
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Mute Kitchen Alert Sounds", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = TextPrimary)
                            Text("Silence chimes and voice callouts for new orders", fontSize = 12.sp, color = TextSecondary)
                        }
                        Switch(
                            checked = isMuted,
                            onCheckedChange = { onToggleMute() },
                            colors = SwitchDefaults.colors(checkedTrackColor = ForestGreen)
                        )
                    }

                    HorizontalDivider(color = CreamBeige, modifier = Modifier.padding(vertical = 10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Dedicated Kiosk Lock", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = TextPrimary)
                            Text("Pin KDS app screen during active kitchen shift", fontSize = 12.sp, color = TextSecondary)
                        }
                        Switch(
                            checked = isKioskLocked,
                            onCheckedChange = { onToggleKioskLock() },
                            colors = SwitchDefaults.colors(checkedTrackColor = ForestGreen)
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onOpenDiagnostics,
                            border = BorderStroke(1.dp, BorderLight),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Sync, contentDescription = null, tint = ForestGreen, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (pendingActionsCount > 0) "Sync ($pendingActionsCount)" else "Sync Queue",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = ForestGreen
                            )
                        }
                        Button(
                            onClick = onLogout,
                            colors = ButtonDefaults.buttonColors(containerColor = ErrorRedLight),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null, tint = ErrorRed, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Sign Out", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ErrorRed)
                        }
                    }
                }
            }
        }

        // 6 Rule Preview Cards matching Web
        items(previewCards) { card ->
            Surface(
                color = SurfaceWhite,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, BorderLight),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Surface(
                        color = card.bg,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(card.icon, contentDescription = null, tint = card.tint, modifier = Modifier.size(20.dp))
                        }
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column {
                        Text(card.title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(card.description, fontSize = 12.sp, color = TextSecondary)
                    }
                }
            }
        }
    }
}
