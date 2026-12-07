package com.spiraldine.kitchen.ui.shell

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.OutdoorGrill
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.RestaurantMenu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.kitchen.data.model.KitchenSection
import com.spiraldine.kitchen.data.model.StaffProfile
import com.spiraldine.kitchen.theme.BorderLight
import com.spiraldine.kitchen.theme.ForestGreen
import com.spiraldine.kitchen.theme.ForestGreenLight
import com.spiraldine.kitchen.theme.SidebarBorderGreen
import com.spiraldine.kitchen.theme.SidebarDarkGreen
import com.spiraldine.kitchen.theme.SidebarSurfaceGreen
import com.spiraldine.kitchen.theme.SuccessGreen
import com.spiraldine.kitchen.theme.SurfaceWhite
import com.spiraldine.kitchen.theme.TerracottaOrange
import com.spiraldine.kitchen.theme.TerracottaOrangeLight
import com.spiraldine.kitchen.theme.TextMuted
import com.spiraldine.kitchen.theme.TextPrimary
import com.spiraldine.kitchen.theme.TextSecondary
import com.spiraldine.kitchen.theme.WarmCreamBackground
import com.spiraldine.kitchen.ui.components.KdsHeader
import com.spiraldine.kitchen.ui.components.KdsViewMode
import kotlinx.coroutines.launch

@Composable
fun KitchenAppShell(
    profile: StaffProfile,
    currentSection: KitchenSection,
    onSelectSection: (KitchenSection) -> Unit,
    listenerState: String,
    pendingActionsCount: Int,
    delayedCount: Int,
    isMuted: Boolean,
    onToggleMute: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onBellClick: () -> Unit,
    onLogout: () -> Unit,
    currentViewMode: KdsViewMode,
    onToggleViewMode: (KdsViewMode) -> Unit,
    onToggleSearch: (() -> Unit)? = null,
    isSearchVisible: Boolean = false,
    content: @Composable () -> Unit
) {
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    val navItems = listOf(
        Triple(KitchenSection.COOKING_TICKETS, Icons.AutoMirrored.Filled.ReceiptLong, "Cooking Tickets"),
        Triple(KitchenSection.STATIONS, Icons.Default.OutdoorGrill, "Stations"),
        Triple(KitchenSection.ORDER_QUEUE, Icons.AutoMirrored.Filled.FormatListBulleted, "Order Queue"),
        Triple(KitchenSection.TIMELINE, Icons.Default.History, "Kitchen Timeline"),
        Triple(KitchenSection.PERFORMANCE, Icons.Default.BarChart, "Performance"),
        Triple(KitchenSection.INVENTORY, Icons.Default.Inventory2, "Inventory"),
        Triple(KitchenSection.SETTINGS, Icons.Default.Settings, "Kitchen Settings")
    )

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = SidebarDarkGreen,
                drawerContentColor = SurfaceWhite,
                modifier = Modifier.width(285.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .background(SidebarDarkGreen)
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        // Top Brand matching Web Left Sidebar
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
                        ) {
                            Surface(
                                color = SurfaceWhite,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.size(34.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.RestaurantMenu,
                                        contentDescription = null,
                                        tint = SidebarDarkGreen,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "SpiralDine",
                                fontSize = 18.sp,
                                fontFamily = FontFamily.Serif,
                                fontWeight = FontWeight.Bold,
                                color = SurfaceWhite
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                color = TerracottaOrange.copy(alpha = 0.25f),
                                shape = RoundedCornerShape(5.dp)
                            ) {
                                Text(
                                    text = "KITCHEN",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TerracottaOrangeLight,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        HorizontalDivider(color = SidebarBorderGreen)
                        Spacer(modifier = Modifier.height(12.dp))

                        // Restaurant & Active Shift Block
                        Surface(
                            color = SidebarSurfaceGreen,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, SidebarBorderGreen),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = profile.restaurantName,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = SurfaceWhite,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .background(SuccessGreen, CircleShape)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Active Shift • ${profile.displayName}",
                                        fontSize = 11.sp,
                                        color = SurfaceWhite.copy(alpha = 0.78f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // 7 Sidebar Nav Links
                        navItems.forEach { (section, icon, title) ->
                            val isSelected = currentSection == section
                            Surface(
                                onClick = {
                                    onSelectSection(section)
                                    scope.launch { drawerState.close() }
                                },
                                color = if (isSelected) SurfaceWhite else Color.Transparent,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = title,
                                        tint = if (isSelected) SidebarDarkGreen else SurfaceWhite.copy(alpha = 0.72f),
                                        modifier = Modifier.size(19.dp)
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text(
                                        text = title,
                                        fontSize = 14.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelected) SidebarDarkGreen else SurfaceWhite.copy(alpha = 0.88f)
                                    )
                                }
                            }
                        }
                    }

                    // Footer Status & Sign Out
                    Column {
                        HorizontalDivider(color = SidebarBorderGreen)
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val online = listenerState == "CONNECTED"
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .background(if (online) SuccessGreen else TerracottaOrange, CircleShape)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (online) "Kitchen Online" else "Reconnecting",
                                    fontSize = 12.sp,
                                    color = SurfaceWhite.copy(alpha = 0.85f),
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            Text(
                                text = "v1.0.0",
                                fontSize = 11.sp,
                                color = SurfaceWhite.copy(alpha = 0.55f)
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            onClick = {
                                scope.launch { drawerState.close() }
                                onLogout()
                            },
                            color = SidebarSurfaceGreen,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                                    contentDescription = "Sign Out",
                                    tint = SurfaceWhite.copy(alpha = 0.85f),
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Sign Out",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = SurfaceWhite
                                )
                            }
                        }
                    }
                }
            }
        }
    ) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .background(WarmCreamBackground)
                .statusBarsPadding(),
            containerColor = WarmCreamBackground,
            topBar = {
                KdsHeader(
                    profile = profile,
                    listenerState = listenerState,
                    pendingActionsCount = pendingActionsCount,
                    currentViewMode = currentViewMode,
                    onToggleViewMode = onToggleViewMode,
                    onOpenDiagnostics = onOpenDiagnostics,
                    onLogout = onLogout,
                    isMuted = isMuted,
                    onToggleMute = onToggleMute,
                    delayedCount = delayedCount,
                    onOpenMenu = { scope.launch { drawerState.open() } },
                    onBellClick = onBellClick,
                    onAvatarClick = { onSelectSection(KitchenSection.SETTINGS) },
                    onToggleSearch = onToggleSearch,
                    isSearchVisible = isSearchVisible
                )
            },
            bottomBar = {
                Surface(
                    color = SurfaceWhite,
                    border = BorderStroke(1.dp, BorderLight),
                    modifier = Modifier.navigationBarsPadding()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BottomNavItem(
                            selected = currentSection == KitchenSection.COOKING_TICKETS,
                            icon = Icons.AutoMirrored.Filled.ReceiptLong,
                            label = "Tickets",
                            onClick = { onSelectSection(KitchenSection.COOKING_TICKETS) }
                        )
                        BottomNavItem(
                            selected = currentSection == KitchenSection.STATIONS,
                            icon = Icons.Default.OutdoorGrill,
                            label = "Stations",
                            onClick = { onSelectSection(KitchenSection.STATIONS) }
                        )
                        BottomNavItem(
                            selected = currentSection == KitchenSection.ORDER_QUEUE,
                            icon = Icons.AutoMirrored.Filled.FormatListBulleted,
                            label = "Queue",
                            onClick = { onSelectSection(KitchenSection.ORDER_QUEUE) }
                        )
                        BottomNavItem(
                            selected = currentSection == KitchenSection.INVENTORY,
                            icon = Icons.Default.Inventory2,
                            label = "Inventory",
                            onClick = { onSelectSection(KitchenSection.INVENTORY) }
                        )
                        BottomNavItem(
                            selected = currentSection == KitchenSection.TIMELINE ||
                                currentSection == KitchenSection.PERFORMANCE ||
                                currentSection == KitchenSection.SETTINGS,
                            icon = Icons.Default.Menu,
                            label = "More",
                            onClick = { scope.launch { drawerState.open() } }
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                content()
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.BottomNavItem(
    selected: Boolean,
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = if (selected) ForestGreenLight else Color.Transparent,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .weight(1f)
            .padding(horizontal = 2.dp, vertical = 4.dp)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) ForestGreen else TextMuted,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                fontSize = 10.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) ForestGreen else TextSecondary,
                maxLines = 1
            )
        }
    }
}
