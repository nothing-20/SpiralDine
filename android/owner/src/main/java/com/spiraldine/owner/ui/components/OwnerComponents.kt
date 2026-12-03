package com.spiraldine.owner.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.owner.theme.*
import com.spiraldine.owner.ui.navigation.OwnerNavDestination

data class NavigationTab(
    val destination: OwnerNavDestination,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val badgeCount: Int = 0
)

@Composable
fun OwnerBottomNavBar(
    currentDestination: OwnerNavDestination,
    onTabSelected: (OwnerNavDestination) -> Unit,
    pendingOrdersCount: Int = 0
) {
    val tabs = listOf(
        NavigationTab(OwnerNavDestination.Home, "Dashboard", Icons.Filled.GridView, Icons.Outlined.GridView),
        NavigationTab(OwnerNavDestination.Menu, "Menu", Icons.Filled.RestaurantMenu, Icons.Outlined.RestaurantMenu),
        NavigationTab(OwnerNavDestination.Tables, "Tables", Icons.Filled.TableRestaurant, Icons.Outlined.TableRestaurant),
        NavigationTab(OwnerNavDestination.Billing, "Billing", Icons.Filled.AttachMoney, Icons.Outlined.AttachMoney, badgeCount = pendingOrdersCount),
        NavigationTab(OwnerNavDestination.More, "More", Icons.Filled.Apps, Icons.Outlined.Apps),
    )

    NavigationBar(
        containerColor = SurfaceWhite,
        tonalElevation = 4.dp,
        modifier = Modifier.border(width = 1.dp, color = BorderLight)
    ) {
        tabs.forEach { tab ->
            val isSelected = currentDestination == tab.destination
            NavigationBarItem(
                selected = isSelected,
                onClick = { onTabSelected(tab.destination) },
                icon = {
                    BadgedBox(
                        badge = {
                            if (tab.badgeCount > 0) {
                                Badge(containerColor = TerracottaOrange) {
                                    Text(
                                        text = if (tab.badgeCount > 99) "99+" else tab.badgeCount.toString(),
                                        color = SurfaceWhite,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    ) {
                        Icon(
                            imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                            contentDescription = tab.label,
                            tint = if (isSelected) ForestGreen else TextSecondary
                        )
                    }
                },
                label = {
                    Text(
                        text = tab.label,
                        color = if (isSelected) ForestGreen else TextSecondary,
                        fontSize = 10.5.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    indicatorColor = ForestGreenLight
                )
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OwnerTopBar(
    userProfile: com.spiraldine.owner.data.model.UserProfile? = null,
    restaurantName: String = "SpiralDine Restaurant",
    branchName: String = "Main Dining",
    isOpen: Boolean = true,
    branches: List<com.spiraldine.owner.data.model.BranchRecord> = emptyList(),
    onSelectBranch: ((String) -> Unit)? = null,
    onOpenDrawer: (() -> Unit)? = null,
    onNotificationsClick: () -> Unit = {},
    onProfileClick: () -> Unit = {}
) {
    var showBranchMenu by remember { mutableStateOf(false) }
    val avatarInitial = (userProfile?.displayName?.firstOrNull { it.isLetter() }
        ?: userProfile?.email?.firstOrNull { it.isLetter() }
        ?: restaurantName.firstOrNull { it.isLetter() }
        ?: 'O').uppercaseChar().toString()

    Column(modifier = Modifier.background(SurfaceWhite)) {
        TopAppBar(
            navigationIcon = {
                if (onOpenDrawer != null) {
                    IconButton(onClick = onOpenDrawer) {
                        Icon(
                            imageVector = Icons.Default.Menu,
                            contentDescription = "Open Owner Menu",
                            tint = ForestGreen
                        )
                    }
                }
            },
            title = {
                Column {
                    Text(
                        text = restaurantName,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = TextPrimary,
                        maxLines = 1
                    )
                    Box {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clickable(enabled = branches.isNotEmpty() && onSelectBranch != null) {
                                    showBranchMenu = true
                                }
                                .padding(vertical = 1.dp)
                        ) {
                            Text(
                                text = "$branchName · ",
                                fontSize = 11.sp,
                                color = TextSecondary,
                                fontWeight = FontWeight.Medium
                            )
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (isOpen) SuccessGreen else ErrorRed)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isOpen) "Active" else "Closed",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isOpen) SuccessGreen else ErrorRed
                            )
                            if (branches.isNotEmpty() && onSelectBranch != null) {
                                Icon(
                                    imageVector = Icons.Default.ArrowDropDown,
                                    contentDescription = "Switch Branch",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        if (branches.isNotEmpty() && onSelectBranch != null) {
                            DropdownMenu(
                                expanded = showBranchMenu,
                                onDismissRequest = { showBranchMenu = false }
                            ) {
                                branches.forEach { branch ->
                                    val isCurrent = branch.name.equals(branchName, ignoreCase = true) || branch.isDefault
                                    DropdownMenuItem(
                                        text = {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (isCurrent) Icons.Default.Check else Icons.Default.LocationOn,
                                                    contentDescription = null,
                                                    tint = if (isCurrent) TerracottaOrange else TextSecondary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text(
                                                    text = branch.name,
                                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                                    color = if (isCurrent) TerracottaOrange else TextPrimary
                                                )
                                            }
                                        },
                                        onClick = {
                                            showBranchMenu = false
                                            onSelectBranch(branch.id)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            },
            actions = {
                IconButton(onClick = onNotificationsClick) {
                    Icon(Icons.Outlined.Notifications, contentDescription = "Alerts", tint = TextPrimary)
                }
                Box(
                    modifier = Modifier
                        .padding(end = 10.dp)
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(ForestGreen)
                        .clickable { onProfileClick() },
                    contentAlignment = Alignment.Center
                ) {
                    Text(avatarInitial, color = SurfaceWhite, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = SurfaceWhite
            )
        )
        HorizontalDivider(color = BorderLight, thickness = 1.dp)
    }
}

private data class DrawerNavItem(
    val destination: OwnerNavDestination,
    val label: String,
    val icon: ImageVector
)

@Composable
fun OwnerWebNavDrawerContent(
    currentDestination: OwnerNavDestination,
    restaurantName: String,
    branchName: String,
    isOpen: Boolean,
    ownerDisplayName: String,
    onNavigate: (OwnerNavDestination) -> Unit,
    onSignOut: () -> Unit
) {
    val primaryItems = listOf(
        DrawerNavItem(OwnerNavDestination.Home, "Dashboard", Icons.Outlined.GridView),
        DrawerNavItem(OwnerNavDestination.Menu, "Menu", Icons.Outlined.RestaurantMenu),
        DrawerNavItem(OwnerNavDestination.Tables, "Tables", Icons.Outlined.TableRestaurant),
        DrawerNavItem(OwnerNavDestination.Staff, "Staff", Icons.Outlined.People),
        DrawerNavItem(OwnerNavDestination.Billing, "Billing", Icons.Outlined.AttachMoney),
        DrawerNavItem(OwnerNavDestination.Inventory, "Inventory", Icons.Outlined.Inventory2),
        DrawerNavItem(OwnerNavDestination.Orders, "Live Orders", Icons.Outlined.ReceiptLong),
    )

    val operationsItems = listOf(
        DrawerNavItem(OwnerNavDestination.Restaurants, "Restaurants", Icons.Outlined.Storefront),
        DrawerNavItem(OwnerNavDestination.Reservations, "Reservations", Icons.Outlined.EventAvailable),
        DrawerNavItem(OwnerNavDestination.Customers, "Customers", Icons.Outlined.Group),
        DrawerNavItem(OwnerNavDestination.Feedback, "Feedback", Icons.Outlined.Forum),
        DrawerNavItem(OwnerNavDestination.Reviews, "Reviews", Icons.Outlined.StarOutline),
        DrawerNavItem(OwnerNavDestination.Promotions, "Offers & Promotions", Icons.Outlined.LocalOffer),
        DrawerNavItem(OwnerNavDestination.Marketing, "Marketing", Icons.Outlined.Campaign),
        DrawerNavItem(OwnerNavDestination.Alerts, "Alerts", Icons.Outlined.NotificationsActive),
        DrawerNavItem(OwnerNavDestination.Reports, "Reports", Icons.Outlined.Assessment),
        DrawerNavItem(OwnerNavDestination.BranchTransfers, "Branch Transfers", Icons.Outlined.SwapHoriz),
        DrawerNavItem(OwnerNavDestination.AuditLogs, "Audit Logs", Icons.Outlined.History),
    )

    ModalDrawerSheet(
        drawerContainerColor = SidebarDarkGreen,
        drawerContentColor = SurfaceWhite,
        modifier = Modifier.width(292.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 16.dp)
        ) {
            // Top Web Brand Bar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(horizontal = 4.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = TerracottaOrange,
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Restaurant,
                            contentDescription = null,
                            tint = SurfaceWhite,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Text(
                    text = "Spiral Dine",
                    color = SurfaceWhite,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 17.sp
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = SidebarItemHover
                ) {
                    Text(
                        text = "OWNER",
                        color = Color(0xFFE7DFD5),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Restaurant Context Banner (matching Web sidebar)
            Column(modifier = Modifier.padding(horizontal = 6.dp)) {
                Text(
                    text = restaurantName.ifBlank { "My Restaurant" },
                    color = SurfaceWhite,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.5.sp
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    Text(
                        text = branchName.ifBlank { "main" },
                        color = SidebarTextMuted,
                        fontSize = 11.sp
                    )
                    Text("•", color = SidebarTextMuted, fontSize = 11.sp)
                    Text(
                        text = if (isOpen) "Active" else "Closed",
                        color = Color(0xFF4ADE80),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = SidebarItemHover)
            Spacer(modifier = Modifier.height(8.dp))

            // Scrollable Sidebar Items
            androidx.compose.foundation.lazy.LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                items(primaryItems.size) { idx ->
                    val item = primaryItems[idx]
                    WebSidebarRow(
                        label = item.label,
                        icon = item.icon,
                        selected = currentDestination == item.destination,
                        onClick = { onNavigate(item.destination) }
                    )
                }

                item {
                    HorizontalDivider(
                        color = SidebarItemHover,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }

                items(operationsItems.size) { idx ->
                    val item = operationsItems[idx]
                    WebSidebarRow(
                        label = item.label,
                        icon = item.icon,
                        selected = currentDestination == item.destination,
                        onClick = { onNavigate(item.destination) }
                    )
                }
            }

            HorizontalDivider(color = SidebarItemHover, modifier = Modifier.padding(vertical = 8.dp))

            WebSidebarRow(
                label = "Settings",
                icon = Icons.Outlined.Settings,
                selected = currentDestination == OwnerNavDestination.Settings,
                onClick = { onNavigate(OwnerNavDestination.Settings) }
            )

            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onSignOut)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF4ADE80))
                    )
                    Text(
                        text = ownerDisplayName.ifBlank { "Owner Portal" },
                        color = SidebarTextMuted,
                        fontSize = 11.5.sp
                    )
                }
                Text(
                    text = "Sign Out",
                    color = Color(0xFFFCA5A5),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun WebSidebarRow(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) TerracottaOrange else Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) SurfaceWhite else SidebarTextMuted,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                color = if (selected) SurfaceWhite else Color(0xFFE0EAE5),
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            )
        }
    }
}

@Composable
fun OwnerStatusBadge(status: String) {
    val norm = status.uppercase()
    val (bg, txt, label) = when (norm) {
        "PENDING", "NEW" -> Triple(WarningAmberLight, WarningAmber, "New Order")
        "PREPARING" -> Triple(InfoBlueLight, InfoBlue, "Preparing")
        "READY" -> Triple(Color(0xFFF5F3FF), Color(0xFF7C3AED), "Ready")
        "COMPLETED", "SERVED" -> Triple(SuccessGreenLight, SuccessGreen, "Completed")
        "CANCELLED", "REJECTED" -> Triple(ErrorRedLight, ErrorRed, "Cancelled")
        "AVAILABLE" -> Triple(SuccessGreenLight, SuccessGreen, "Available")
        "OCCUPIED" -> Triple(WarningAmberLight, WarningAmber, "Occupied")
        else -> Triple(BackgroundLight, TextSecondary, norm)
    }

    Surface(
        color = bg,
        shape = RoundedCornerShape(12.dp)
    ) {
        Text(
            text = label,
            color = txt,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun OwnerCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.then(
            if (onClick != null) Modifier.clickable { onClick() } else Modifier
        ),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(BorderLight)),
        content = content
    )
}
