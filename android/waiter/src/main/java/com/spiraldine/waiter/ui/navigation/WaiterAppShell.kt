package com.spiraldine.waiter.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.waiter.data.model.WaiterUserProfile
import com.spiraldine.waiter.ui.theme.*

/**
 * Web-Exact Dark Pine Navigation Drawer containing all 11 SpiralDine Waiter web routes,
 * optimized cleanly for vertical mobile scrolling.
 */
@Composable
fun WaiterSidebarDrawerSheet(
    profile: WaiterUserProfile,
    branchId: String,
    currentTab: String,
    pendingAlertsCount: Int,
    readyOrdersCount: Int,
    isShiftActive: Boolean,
    isMuted: Boolean = false,
    isHapticsEnabled: Boolean = true,
    onToggleMute: (() -> Unit)? = null,
    onToggleHaptics: (() -> Unit)? = null,
    onSelectTab: (String) -> Unit,
    onLockNow: () -> Unit,
    onSignOut: () -> Unit
) {
    ModalDrawerSheet(
        drawerContainerColor = SidebarDark,
        drawerContentColor = Color.White,
        modifier = Modifier.width(285.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 16.dp, horizontal = 14.dp)
        ) {
            // 1. SpiralDine Brand Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .background(Terracotta, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Restaurant,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "SpiralDine",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .background(Terracotta.copy(alpha = 0.25f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "WAITER",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFFCA5A5)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 2. Restaurant & Shift Status Pill
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SidebarDarkActive, RoundedCornerShape(12.dp))
                    .padding(12.dp)
            ) {
                Text(
                    text = profile.restaurantName ?: "SpiralDine",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "$branchId • ${if (isShiftActive) "Active Shift" else "Off Duty"}",
                    fontSize = 11.sp,
                    color = if (isShiftActive) Color(0xFF6EE7B7) else Color(0xFF9CA3AF)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 3. All 11 Web Waiter Routes (1:1 match with screenshot sidebar)
            DrawerMenuItem(
                icon = Icons.Default.GridView,
                label = "Tables Matrix",
                selected = currentTab == "FLOOR_PLAN",
                onClick = { onSelectTab("FLOOR_PLAN") }
            )
            DrawerMenuItem(
                icon = Icons.Default.Notifications,
                label = "Customer Alerts",
                badgeCount = pendingAlertsCount,
                selected = currentTab == "SERVICE_ALERTS",
                onClick = { onSelectTab("SERVICE_ALERTS") }
            )
            DrawerMenuItem(
                icon = Icons.Default.TableRestaurant,
                label = "My Assigned Tables",
                selected = currentTab == "ASSIGNED_TABLES",
                onClick = { onSelectTab("ASSIGNED_TABLES") }
            )
            DrawerMenuItem(
                icon = Icons.Default.ReceiptLong,
                label = "Live Orders",
                badgeCount = readyOrdersCount,
                badgeColor = Terracotta,
                selected = currentTab == "LIVE_ORDERS",
                onClick = { onSelectTab("LIVE_ORDERS") }
            )
            DrawerMenuItem(
                icon = Icons.Default.RestaurantMenu,
                label = "Menu Availability",
                selected = currentTab == "MENU",
                onClick = { onSelectTab("MENU") }
            )
            DrawerMenuItem(
                icon = Icons.Default.AttachMoney,
                label = "Billing",
                selected = currentTab == "BILLING_DESK",
                onClick = { onSelectTab("BILLING_DESK") }
            )
            DrawerMenuItem(
                icon = Icons.Default.History,
                label = "Order History",
                selected = currentTab == "ORDER_HISTORY",
                onClick = { onSelectTab("ORDER_HISTORY") }
            )
            DrawerMenuItem(
                icon = Icons.Default.BarChart,
                label = "Item History",
                selected = currentTab == "ITEM_HISTORY",
                onClick = { onSelectTab("ITEM_HISTORY") }
            )
            DrawerMenuItem(
                icon = Icons.Default.Insights,
                label = "Waiter Performance",
                selected = currentTab == "WAITER_PERFORMANCE",
                onClick = { onSelectTab("WAITER_PERFORMANCE") }
            )
            DrawerMenuItem(
                icon = Icons.Default.Timeline,
                label = "Kitchen Timeline",
                selected = currentTab == "KITCHEN_TIMELINE",
                onClick = { onSelectTab("KITCHEN_TIMELINE") }
            )
            DrawerMenuItem(
                icon = Icons.Default.Assessment,
                label = "Daily Shift Report",
                selected = currentTab == "SHIFT_MANAGEMENT",
                onClick = { onSelectTab("SHIFT_MANAGEMENT") }
            )

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
            Spacer(modifier = Modifier.height(10.dp))

            // Quick Audio & Vibration Controls
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (onToggleMute != null) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(SidebarDarkActive)
                            .clickable(onClick = onToggleMute)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = null,
                            tint = if (isMuted) WarningAmberDot else Color(0xFF6EE7B7),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isMuted) "Muted" else "Sound On",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
                if (onToggleHaptics != null) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(SidebarDarkActive)
                            .clickable(onClick = onToggleHaptics)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Vibration,
                            contentDescription = null,
                            tint = if (isHapticsEnabled) Color(0xFF6EE7B7) else Color(0xFF9CA3AF),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isHapticsEnabled) "Vibrate" else "Vibrate Off",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Staff Profile
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                val initials = (profile.displayName ?: "W")
                    .split(" ")
                    .take(2)
                    .mapNotNull { it.firstOrNull()?.uppercaseChar() }
                    .joinToString("")
                    .ifEmpty { "W" }

                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .background(Color.White.copy(alpha = 0.15f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = initials, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = profile.displayName ?: "Waiter",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = profile.role.uppercase(),
                        fontSize = 10.sp,
                        color = Color(0xFF9CA3AF)
                    )
                }
            }

            DrawerMenuItem(
                icon = Icons.Default.Lock,
                label = "Lock Terminal (PIN)",
                selected = false,
                onClick = onLockNow
            )
            DrawerMenuItem(
                icon = Icons.AutoMirrored.Filled.Logout,
                label = "Sign Out",
                selected = false,
                onClick = onSignOut
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(SuccessGreen, CircleShape)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Service Online • Real-Time Sync",
                    fontSize = 11.sp,
                    color = Color(0xFF9CA3AF)
                )
            }
        }
    }
}

@Composable
private fun DrawerMenuItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    badgeCount: Int = 0,
    badgeColor: Color = ErrorRed,
    onClick: () -> Unit
) {
    val bg = if (selected) Color.White else Color.Transparent
    val fg = if (selected) ForestGreen else Color.White.copy(alpha = 0.85f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
            color = fg,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (badgeCount > 0) {
            Box(
                modifier = Modifier
                    .background(badgeColor, CircleShape)
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "$badgeCount",
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/**
 * Shared clean Mobile Top Bar (prevents icon crowding on 360dp phone widths).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WaiterMobileTopBar(
    title: String,
    subtitle: String,
    pendingAlertsCount: Int,
    onOpenDrawer: () -> Unit,
    onNavigateToAlerts: () -> Unit,
    onLockNow: () -> Unit,
    extraAction: (@Composable () -> Unit)? = null
) {
    TopAppBar(
        navigationIcon = {
            IconButton(onClick = onOpenDrawer) {
                Icon(Icons.Default.Menu, contentDescription = "Open Menu", tint = TextPrimary)
            }
        },
        title = {
            Column {
                Text(
                    text = title,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        actions = {
            extraAction?.invoke()
            IconButton(onClick = onNavigateToAlerts) {
                Box {
                    Icon(Icons.Default.Notifications, contentDescription = "Alerts", tint = ForestGreen)
                    if (pendingAlertsCount > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(16.dp)
                                .background(ErrorRed, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (pendingAlertsCount > 9) "9+" else "$pendingAlertsCount",
                                color = Color.White,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
            IconButton(onClick = onLockNow) {
                Icon(Icons.Default.Lock, contentDescription = "Lock", tint = TextPrimary)
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = CardWhite)
    )
}

/**
 * Compact 4-tab Bottom Bar + All 11 routes inside Drawer.
 */
@Composable
fun WaiterBottomNavBar(
    currentTab: String,
    readyOrdersCount: Int,
    pendingAlertsCount: Int,
    onSelectTab: (String) -> Unit
) {
    NavigationBar(
        containerColor = CardWhite,
        tonalElevation = 0.dp
    ) {
        NavigationBarItem(
            selected = currentTab == "FLOOR_PLAN",
            onClick = { onSelectTab("FLOOR_PLAN") },
            icon = { Icon(Icons.Default.GridView, contentDescription = "Tables") },
            label = { Text("Tables", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = ForestGreen,
                selectedTextColor = ForestGreen,
                indicatorColor = SuccessGreenLight,
                unselectedIconColor = TextSecondary,
                unselectedTextColor = TextSecondary
            )
        )

        NavigationBarItem(
            selected = currentTab == "LIVE_ORDERS",
            onClick = { onSelectTab("LIVE_ORDERS") },
            icon = {
                BadgedBox(
                    badge = {
                        if (readyOrdersCount > 0) {
                            Badge(containerColor = SuccessGreen) {
                                Text("$readyOrdersCount", color = Color.White, fontSize = 10.sp)
                            }
                        }
                    }
                ) {
                    Icon(Icons.Default.ReceiptLong, contentDescription = "Orders")
                }
            },
            label = { Text("Orders", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = ForestGreen,
                selectedTextColor = ForestGreen,
                indicatorColor = SuccessGreenLight,
                unselectedIconColor = TextSecondary,
                unselectedTextColor = TextSecondary
            )
        )

        NavigationBarItem(
            selected = currentTab == "SERVICE_ALERTS",
            onClick = { onSelectTab("SERVICE_ALERTS") },
            icon = {
                BadgedBox(
                    badge = {
                        if (pendingAlertsCount > 0) {
                            Badge(containerColor = ErrorRed) {
                                Text("$pendingAlertsCount", color = Color.White, fontSize = 10.sp)
                            }
                        }
                    }
                ) {
                    Icon(Icons.Default.Notifications, contentDescription = "Alerts")
                }
            },
            label = { Text("Alerts", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = ForestGreen,
                selectedTextColor = ForestGreen,
                indicatorColor = SuccessGreenLight,
                unselectedIconColor = TextSecondary,
                unselectedTextColor = TextSecondary
            )
        )

        NavigationBarItem(
            selected = currentTab == "BILLING_DESK",
            onClick = { onSelectTab("BILLING_DESK") },
            icon = { Icon(Icons.Default.AttachMoney, contentDescription = "Billing") },
            label = { Text("Billing", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = ForestGreen,
                selectedTextColor = ForestGreen,
                indicatorColor = SuccessGreenLight,
                unselectedIconColor = TextSecondary,
                unselectedTextColor = TextSecondary
            )
        )
    }
}
