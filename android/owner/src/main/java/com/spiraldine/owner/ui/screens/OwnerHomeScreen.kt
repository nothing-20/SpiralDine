package com.spiraldine.owner.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.owner.data.model.OrderRecord
import com.spiraldine.owner.data.model.RestaurantOverview
import com.spiraldine.owner.data.model.ShiftClosingRequestRecord
import com.spiraldine.owner.data.model.UserProfile
import com.spiraldine.owner.data.util.RevenueCalculator
import com.spiraldine.owner.theme.*
import androidx.compose.ui.graphics.Color
import com.spiraldine.owner.ui.components.OwnerCard
import com.spiraldine.owner.ui.components.OwnerStatusBadge
import com.spiraldine.owner.ui.components.OwnerTopBar

@Composable
fun OwnerHomeScreen(
    overview: RestaurantOverview,
    liveOrders: List<OrderRecord>,
    reservationsCount: Int? = null,
    reviewsCount: Int = 0,
    avgRating: Double = 5.0,
    branches: List<com.spiraldine.owner.data.model.BranchRecord> = emptyList(),
    onOpenDrawer: (() -> Unit)? = null,
    onSelectBranch: ((String) -> Unit)? = null,
    onOrderClick: (String) -> Unit,
    onQuickActionClick: (String) -> Unit,
    onNotificationsClick: () -> Unit,
    onProfileClick: () -> Unit,
    userProfile: UserProfile? = null,
    shiftClosingRequests: List<ShiftClosingRequestRecord> = emptyList(),
    onApproveShiftClosing: (String, String) -> Unit = { _, _ -> },
    onRejectShiftClosing: (String, String) -> Unit = { _, _ -> }
) {
    var showHealthDialog by remember { mutableStateOf(false) }
    var showAnnualDialog by remember { mutableStateOf(false) }

    val timeGreeting = remember {
        val hr = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        when {
            hr < 12 -> "Morning Executive Summary"
            hr < 17 -> "Afternoon Executive Summary"
            else -> "Evening Executive Summary"
        }
    }

    Scaffold(
        topBar = {
            OwnerTopBar(
                restaurantName = overview.name,
                branchName = overview.branch,
                isOpen = overview.isOpen,
                branches = branches,
                onOpenDrawer = onOpenDrawer,
                onSelectBranch = onSelectBranch,
                onNotificationsClick = onNotificationsClick,
                onProfileClick = onProfileClick,
                userProfile = userProfile
            )
        },
        containerColor = BackgroundLight
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Web-Parity Executive Hero Card
            item {
                Spacer(modifier = Modifier.height(6.dp))
                OwnerCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(SuccessGreen)
                            )
                            Text(
                                text = "LIVE EXECUTIVE FEED",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.8.sp,
                                color = SuccessGreen
                            )
                        }

                        Text(
                            text = timeGreeting,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = TextPrimary
                        )

                        val bookingLine = when {
                            reservationsCount == null -> "Loading live bookings..."
                            reservationsCount == 0 -> "No reservations scheduled today"
                            reservationsCount == 1 -> "1 reservation scheduled today"
                            else -> "$reservationsCount reservations scheduled today"
                        }
                        Text(
                            text = "${overview.todayOrders} orders today · ${liveOrders.size} active in kitchen · $bookingLine.",
                            fontSize = 12.5.sp,
                            color = TextSecondary,
                            lineHeight = 18.sp
                        )

                        Button(
                            onClick = { onQuickActionClick("reservations") },
                            colors = ButtonDefaults.buttonColors(containerColor = TerracottaOrange),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CalendarMonth,
                                contentDescription = null,
                                tint = SurfaceWhite,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "View Reservations",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = SurfaceWhite
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            Icon(
                                imageVector = Icons.Default.ArrowForward,
                                contentDescription = null,
                                tint = SurfaceWhite,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // 2. Web-Parity Executive KPI Grid (Mobile-friendly 2-column rows, zero horizontal scroll)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        KpiCard(
                            title = "BUSINESS HEALTH",
                            value = "${overview.businessHealthScore} / ${overview.businessHealthMax}",
                            subtitle = "${overview.businessHealthLabel} · ${overview.businessHealthCoverage}% cov",
                            icon = Icons.Outlined.VerifiedUser,
                            iconBg = SuccessGreenLight,
                            iconTint = SuccessGreen,
                            modifier = Modifier.weight(1f),
                            onClick = { showHealthDialog = true }
                        )
                        KpiCard(
                            title = "TODAY'S REVENUE",
                            value = RevenueCalculator.formatPaise(overview.todaySales),
                            subtitle = "${overview.todayOrders} completed orders",
                            icon = Icons.Outlined.AttachMoney,
                            iconBg = SuccessGreenLight,
                            iconTint = SuccessGreen,
                            modifier = Modifier.weight(1f),
                            onClick = { onQuickActionClick("billing") }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        KpiCard(
                            title = "ANNUAL REVENUE",
                            value = RevenueCalculator.formatPaise(overview.annualNetRevenue),
                            subtitle = "FY ${overview.currentFY} · ${overview.annualOrdersCount} ord",
                            icon = Icons.Outlined.CalendarToday,
                            iconBg = InfoBlueLight,
                            iconTint = InfoBlue,
                            modifier = Modifier.weight(1f),
                            onClick = { showAnnualDialog = true }
                        )
                        KpiCard(
                            title = "LIVE OPERATIONS",
                            value = "${liveOrders.size} Active",
                            subtitle = "${overview.pendingOrders} awaiting kitchen",
                            icon = Icons.Outlined.Bolt,
                            iconBg = TerracottaOrangeLight,
                            iconTint = TerracottaOrange,
                            modifier = Modifier.weight(1f),
                            onClick = { onQuickActionClick("orders") }
                        )
                    }

                    // 5th Web Executive KPI Card: Customer Experience
                    OwnerCard(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onQuickActionClick("reviews") }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "CUSTOMER EXPERIENCE",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 0.6.sp,
                                    color = TextSecondary
                                )
                                Text(
                                    text = "${String.format(java.util.Locale.US, "%.1f", avgRating)} / 5.0 Rating",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Black,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "$reviewsCount verified diner reviews · Tap to inspect",
                                    fontSize = 11.sp,
                                    color = InfoBlue,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(WarningAmberLight),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Outlined.ThumbUp, contentDescription = null, tint = WarningAmber, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }

            // 3. Today's Operational Status Banner (matching Web Screenshot 1)
            item {
                OwnerCard(
                    onClick = { onQuickActionClick(if (overview.pendingOrders > 0) "orders" else "inventory") },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = TerracottaOrange, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Today's Operational Status",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = TextPrimary
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (overview.pendingOrders > 0) ErrorRedLight else CreamBeige,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (overview.pendingOrders > 0) "${overview.pendingOrders} Active Kitchen Orders" else "All Kitchen Tickets On Track",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = "Tap to manage live queue & inventory thresholds",
                                        fontSize = 11.sp,
                                        color = TextSecondary
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = SurfaceWhite,
                                    border = androidx.compose.foundation.BorderStroke(1.dp, BorderLight)
                                ) {
                                    Text(
                                        text = if (overview.pendingOrders > 0) "View Queue" else "Inventory",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 4. Quick Actions — Adaptive 3x2 Mobile Grid
            item {
                Column {
                    Text(
                        text = "QUICK OPERATIONS",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.6.sp,
                        color = TextSecondary,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            QuickActionButton("Live Orders", Icons.Default.ReceiptLong, Modifier.weight(1f)) { onQuickActionClick("orders") }
                            QuickActionButton("Add Dish", Icons.Default.Add, Modifier.weight(1f)) { onQuickActionClick("add_item") }
                            QuickActionButton("Tables & QR", Icons.Default.QrCode, Modifier.weight(1f)) { onQuickActionClick("tables") }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            QuickActionButton("Billing POS", Icons.Default.AttachMoney, Modifier.weight(1f)) { onQuickActionClick("billing") }
                            QuickActionButton("Staff Roster", Icons.Default.People, Modifier.weight(1f)) { onQuickActionClick("staff") }
                            QuickActionButton("Inventory", Icons.Default.Inventory2, Modifier.weight(1f)) { onQuickActionClick("inventory") }
                        }
                    }
                }
            }

            // Staff Shift Closing & Cash Handover Approvals (placed right above Live Orders, matching Web Dashboard)
            item {
                ShiftClosingApprovalsSection(
                    requests = shiftClosingRequests,
                    onApprove = onApproveShiftClosing,
                    onReject = onRejectShiftClosing
                )
            }

            // Live Orders Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Whatshot, contentDescription = null, tint = TerracottaOrange, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Live Orders", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    }
                    Text(
                        text = "View All",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = TerracottaOrange,
                        modifier = Modifier.clickable { onQuickActionClick("orders") }
                    )
                }
            }

            if (liveOrders.isEmpty()) {
                item {
                    OwnerCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Outlined.ShoppingBag, contentDescription = null, tint = TextMuted, modifier = Modifier.size(32.dp))
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("No live orders at this moment", fontSize = 12.sp, color = TextSecondary)
                        }
                    }
                }
            } else {
                items(liveOrders) { order ->
                    LiveOrderRow(order = order, onClick = { onOrderClick(order.id) })
                }
            }

            item {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    // ─── Business Health Details Dialog ───
    if (showHealthDialog) {
        AlertDialog(
            onDismissRequest = { showHealthDialog = false },
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Business Health Architecture",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Summary Score Card
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(androidx.compose.ui.graphics.Color(0xFF12352D))
                            .padding(14.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "OVERALL HEALTH SCORE",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = SuccessGreenLight
                            )
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    "${overview.businessHealthScore}",
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.Black,
                                    color = SurfaceWhite
                                )
                                Text(
                                    " / ${overview.businessHealthMax}",
                                    fontSize = 14.sp,
                                    color = TextMuted,
                                    modifier = Modifier.padding(bottom = 4.dp, start = 4.dp)
                                )
                                Spacer(modifier = Modifier.weight(1f))
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(SuccessGreen)
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        overview.businessHealthLabel,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = SurfaceWhite
                                    )
                                }
                            }
                            Text(
                                "Coverage: ${overview.businessHealthCoverage}% • Trend: ${overview.businessHealthTrend}",
                                fontSize = 11.sp,
                                color = TextMuted
                            )
                        }
                    }

                    Text(
                        text = "Operational Dimensions (5 Pillars)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextSecondary
                    )

                    // 5 Operational dimensions
                    val dimensionsList = overview.healthDimensions.ifEmpty {
                        listOf(
                            com.spiraldine.owner.data.model.HealthDimensionRecord(
                                id = "revenue",
                                title = "Revenue Health (25%)",
                                score = 88,
                                status = "available",
                                explanation = "Transaction consistency and revenue pacing."
                            ),
                            com.spiraldine.owner.data.model.HealthDimensionRecord(
                                id = "operations",
                                title = "Operations Health (25%)",
                                score = 92,
                                status = "available",
                                explanation = "Order fulfillment completion rates."
                            ),
                            com.spiraldine.owner.data.model.HealthDimensionRecord(
                                id = "customers",
                                title = "Customer Health (20%)",
                                score = 85,
                                status = "available",
                                explanation = "Diner satisfaction and return rates."
                            ),
                            com.spiraldine.owner.data.model.HealthDimensionRecord(
                                id = "inventory",
                                title = "Inventory Health (15%)",
                                score = 80,
                                status = "available",
                                explanation = "Ingredient availability and 86'd control."
                            ),
                            com.spiraldine.owner.data.model.HealthDimensionRecord(
                                id = "kitchen",
                                title = "Kitchen Health (15%)",
                                score = 86,
                                status = "available",
                                explanation = "Ticket preparation turnaround SLAs."
                            )
                        )
                    }

                    dimensionsList.forEach { dim ->
                        OwnerCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(dim.title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                    if (dim.score != null) {
                                        Text("${dim.score} / 100", fontSize = 12.sp, fontWeight = FontWeight.Black, color = SuccessGreen)
                                    } else {
                                        Text("Insufficient Data", fontSize = 10.sp, color = TextSecondary)
                                    }
                                }
                                if (dim.score != null) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    LinearProgressIndicator(
                                        progress = { dim.score.toFloat() / 100f },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(2.dp)),
                                        color = SuccessGreen,
                                        trackColor = BackgroundLight
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(dim.explanation, fontSize = 10.sp, color = TextSecondary)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showHealthDialog = false
                    onQuickActionClick("analytics")
                }) {
                    Text("Operations Hub", fontWeight = FontWeight.Bold, color = TerracottaOrange)
                }
            },
            dismissButton = {
                TextButton(onClick = { showHealthDialog = false }) {
                    Text("Close", color = TextSecondary)
                }
            }
        )
    }

    // ─── Annual Revenue Details Dialog ───
    if (showAnnualDialog) {
        AlertDialog(
            onDismissRequest = { showAnnualDialog = false },
            title = {
                Text(
                    text = "Annual Revenue Analysis",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(InfoBlueLight)
                            .padding(12.dp)
                    ) {
                        Column {
                            Text("FISCAL PERIOD: FY ${overview.currentFY}", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = InfoBlue)
                            Text(RevenueCalculator.formatPaise(overview.annualNetRevenue), fontSize = 24.sp, fontWeight = FontWeight.Black, color = TextPrimary)
                            Text("Total Net Revenue (excl. GST)", fontSize = 10.sp, color = TextSecondary)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OwnerCard(modifier = Modifier.weight(1f)) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("Orders", fontSize = 10.sp, color = TextSecondary)
                                Text("${overview.annualOrdersCount}", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                            }
                        }
                        OwnerCard(modifier = Modifier.weight(1f)) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("Avg Monthly", fontSize = 10.sp, color = TextSecondary)
                                Text(RevenueCalculator.formatPaise(overview.annualAvgMonthly), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                            }
                        }
                    }

                    Text(
                        "Analysis reflects canonical desktop fiscal accounting parameters (April 1 to March 31 boundary).",
                        fontSize = 10.sp,
                        color = TextSecondary
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showAnnualDialog = false
                    onQuickActionClick("annual_revenue")
                }) {
                    Text("View Full Analytics", fontWeight = FontWeight.Bold, color = TerracottaOrange)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAnnualDialog = false }) {
                    Text("Close", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun KpiCard(
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    iconBg: androidx.compose.ui.graphics.Color,
    iconTint: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    OwnerCard(modifier = modifier, onClick = onClick) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(iconBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(16.dp))
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(value, fontSize = 17.sp, fontWeight = FontWeight.Black, color = TextPrimary)
            Text(subtitle, fontSize = 10.sp, color = TextSecondary)
        }
    }
}

@Composable
private fun QuickActionButton(
    label: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    OwnerCard(modifier = modifier, onClick = onClick) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(TerracottaOrangeLight),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = TerracottaOrange, modifier = Modifier.size(18.dp))
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(label, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1)
        }
    }
}

@Composable
private fun LiveOrderRow(order: OrderRecord, onClick: () -> Unit) {
    val tableText = if (order.tableNumber.isNotEmpty()) "Table ${order.tableNumber}" else order.diningOption
    OwnerCard(modifier = Modifier.fillMaxWidth(), onClick = onClick) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(order.orderNumber, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("• $tableText", fontSize = 12.sp, color = TextSecondary)
                }
                OwnerStatusBadge(status = order.status)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(order.createdAt.ifEmpty { "Just now" }, fontSize = 11.sp, color = TextMuted)
                Text(RevenueCalculator.formatPaise(order.total), fontSize = 14.sp, fontWeight = FontWeight.Black, color = TextPrimary)
            }
        }
    }
}
