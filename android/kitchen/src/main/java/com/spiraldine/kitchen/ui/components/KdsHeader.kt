package com.spiraldine.kitchen.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SyncProblem
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.kitchen.data.model.StaffProfile
import com.spiraldine.kitchen.theme.BorderLight
import com.spiraldine.kitchen.theme.CreamBeige
import com.spiraldine.kitchen.theme.ErrorRed
import com.spiraldine.kitchen.theme.ErrorRedLight
import com.spiraldine.kitchen.theme.ForestGreen
import com.spiraldine.kitchen.theme.SuccessGreen
import com.spiraldine.kitchen.theme.SurfaceWhite
import com.spiraldine.kitchen.theme.TerracottaOrange
import com.spiraldine.kitchen.theme.TerracottaOrangeLight
import com.spiraldine.kitchen.theme.TextMuted
import com.spiraldine.kitchen.theme.TextPrimary
import com.spiraldine.kitchen.theme.TextSecondary
import com.spiraldine.kitchen.theme.WarningAmber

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
    onOpenDiagnostics: () -> Unit,
    onLogout: () -> Unit,
    isMuted: Boolean = false,
    onToggleMute: () -> Unit = {},
    isKioskLocked: Boolean = false,
    onToggleKioskLock: () -> Unit = {},
    onOpenWalkInOrder: () -> Unit = {},
    delayedCount: Int = 0,
    onOpenMenu: () -> Unit = {},
    onBellClick: () -> Unit = {},
    onAvatarClick: () -> Unit = {},
    onToggleSearch: (() -> Unit)? = null,
    isSearchVisible: Boolean = false,
    modifier: Modifier = Modifier
) {
    Surface(
        color = SurfaceWhite,
        border = BorderStroke(1.dp, BorderLight),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: Hamburger + Compact SpiralDine KITCHEN
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onOpenMenu,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Menu,
                        contentDescription = "Open Kitchen Navigation",
                        tint = TextPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = profile.restaurantName.ifBlank { "SpiralDine" },
                    fontSize = 14.sp,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Surface(
                    color = TerracottaOrangeLight,
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Text(
                        text = "KDS",
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                        color = TerracottaOrange,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }

            // Right: Search / Sync / Mute / Bell / Initials
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (onToggleSearch != null) {
                    Surface(
                        onClick = onToggleSearch,
                        color = if (isSearchVisible) ForestGreen else CreamBeige,
                        shape = CircleShape,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Search Orders",
                                tint = if (isSearchVisible) SurfaceWhite else TextSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }

                val isOnline = listenerState == "CONNECTED"
                Surface(
                    onClick = onOpenDiagnostics,
                    color = if (pendingActionsCount > 0) WarningAmber.copy(alpha = 0.14f) else CreamBeige,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, BorderLight)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (pendingActionsCount > 0) {
                            Icon(
                                imageVector = Icons.Default.SyncProblem,
                                contentDescription = "Pending Sync",
                                tint = WarningAmber,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "$pendingActionsCount",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = WarningAmber
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .background(if (isOnline) SuccessGreen else ErrorRed, CircleShape)
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onToggleMute,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = if (isMuted) "Unmute Alerts" else "Mute Alerts",
                        tint = if (isMuted) ErrorRed else TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }

                Surface(
                    onClick = onBellClick,
                    color = if (delayedCount > 0) ErrorRedLight else CreamBeige,
                    shape = CircleShape,
                    modifier = Modifier.size(28.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Notifications,
                            contentDescription = "Delayed Alerts",
                            tint = if (delayedCount > 0) ErrorRed else TextSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }

                val initials = profile.displayName
                    .split(" ")
                    .filter { it.isNotBlank() }
                    .take(2)
                    .joinToString("") { it.first().uppercaseChar().toString() }
                    .ifBlank { "KC" }
                Surface(
                    onClick = onAvatarClick,
                    color = ForestGreen,
                    shape = CircleShape,
                    modifier = Modifier.size(28.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = initials,
                            color = SurfaceWhite,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CompactViewTogglePill(
    currentViewMode: KdsViewMode,
    onToggleViewMode: (KdsViewMode) -> Unit
) {
    Surface(
        color = SurfaceWhite,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, BorderLight)
    ) {
        Row(modifier = Modifier.padding(2.dp)) {
            Surface(
                onClick = { onToggleViewMode(KdsViewMode.GRID) },
                color = if (currentViewMode == KdsViewMode.GRID) ForestGreen else Color.Transparent,
                shape = RoundedCornerShape(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.GridView,
                    contentDescription = "Grid View",
                    tint = if (currentViewMode == KdsViewMode.GRID) SurfaceWhite else TextMuted,
                    modifier = Modifier.padding(4.dp).size(14.dp)
                )
            }
            Surface(
                onClick = { onToggleViewMode(KdsViewMode.COLUMN) },
                color = if (currentViewMode == KdsViewMode.COLUMN) ForestGreen else Color.Transparent,
                shape = RoundedCornerShape(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ViewColumn,
                    contentDescription = "Board View",
                    tint = if (currentViewMode == KdsViewMode.COLUMN) SurfaceWhite else TextMuted,
                    modifier = Modifier.padding(4.dp).size(14.dp)
                )
            }
        }
    }
}
