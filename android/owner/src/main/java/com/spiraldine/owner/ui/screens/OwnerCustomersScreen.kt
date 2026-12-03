package com.spiraldine.owner.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.owner.data.model.CustomerCrmAggregator
import com.spiraldine.owner.data.model.CustomerRecord
import com.spiraldine.owner.data.util.RevenueCalculator
import com.spiraldine.owner.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OwnerCustomersScreen(
    customers: List<CustomerRecord>,
    onBack: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedSegment by remember { mutableStateOf("all") }
    var selectedCustomer by remember { mutableStateOf<CustomerRecord?>(null) }

    val segments = remember {
        listOf(
            "all" to "All Diners",
            "frequent" to "VIP / Frequent",
            "returning" to "Returning",
            "new" to "New",
            "inactive" to "Inactive (>30d)"
        )
    }

    val kpis = remember(customers) {
        CustomerCrmAggregator.computeKpis(customers)
    }
    val filteredCustomers = remember(customers, searchQuery, selectedSegment) {
        CustomerCrmAggregator.filter(customers, searchQuery, selectedSegment)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF12352D)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.People,
                                contentDescription = null,
                                tint = Color(0xFFC9533B),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "Customer CRM & Intelligence",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = Color(0xFF17202A),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Diner profiles, spend history & segments.",
                                fontSize = 10.sp,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = TextPrimary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SurfaceWhite)
            )
        },
        containerColor = BackgroundLight
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 2x2 KPI Snapshot Grid (Matches Web)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CrmKpiCard(
                            modifier = Modifier.weight(1f),
                            title = "Total Profiles",
                            value = kpis.totalProfiles.toString(),
                            icon = Icons.Default.People,
                            iconTint = Color(0xFF12352D),
                            iconBg = Color(0x1A12352D),
                            valueColor = Color(0xFF17202A)
                        )
                        CrmKpiCard(
                            modifier = Modifier.weight(1f),
                            title = "Retention Rate",
                            value = "${kpis.retentionRatePct}%",
                            icon = Icons.AutoMirrored.Filled.TrendingUp,
                            iconTint = Color(0xFF16845B),
                            iconBg = Color(0x1A16845B),
                            valueColor = Color(0xFF16845B)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CrmKpiCard(
                            modifier = Modifier.weight(1f),
                            title = "Average Lifetime Spend",
                            value = RevenueCalculator.formatPaise(kpis.averageLifetimeSpend),
                            icon = Icons.Default.CurrencyRupee,
                            iconTint = Color(0xFFC9533B),
                            iconBg = Color(0x1AC9533B),
                            valueColor = Color(0xFF17202A)
                        )
                        CrmKpiCard(
                            modifier = Modifier.weight(1f),
                            title = "VIP / Frequent Diners",
                            value = kpis.vipFrequentCount.toString(),
                            icon = Icons.Default.EmojiEvents,
                            iconTint = Color(0xFFD97706),
                            iconBg = Color(0x1AF59E0B),
                            valueColor = Color(0xFF17202A)
                        )
                    }
                }
            }

            // Search & Segment Filter Card (Matches Web)
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = SurfaceWhite,
                    border = BorderStroke(1.dp, Color(0xFFE5E7EB))
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search diner by name, phone, email...", fontSize = 12.sp, color = TextMuted) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = null,
                                    tint = TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            trailingIcon = {
                                if (searchQuery.isNotBlank()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(
                                            imageVector = Icons.Default.Clear,
                                            contentDescription = "Clear",
                                            tint = TextSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color(0xFFC9533B),
                                unfocusedBorderColor = Color(0xFFE5E7EB),
                                focusedContainerColor = Color(0xFFF8F6F2),
                                unfocusedContainerColor = Color(0xFFF8F6F2)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(segments) { (segId, segLabel) ->
                                val isActive = selectedSegment == segId
                                Surface(
                                    onClick = { selectedSegment = segId },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isActive) Color(0xFF12352D) else Color(0xFFF8F6F2),
                                    border = if (isActive) null else BorderStroke(1.dp, Color(0xFFE5E7EB))
                                ) {
                                    Text(
                                        text = segLabel,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isActive) Color.White else TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Directory Count Header
            item {
                Text(
                    text = "DINER DIRECTORY (${filteredCustomers.size})",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.5.sp,
                    color = TextSecondary
                )
            }

            // Diner Profiles
            if (filteredCustomers.isEmpty()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = SurfaceWhite,
                        border = BorderStroke(1.dp, Color(0xFFE5E7EB))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.PeopleOutline, contentDescription = null, tint = TextMuted, modifier = Modifier.size(36.dp))
                            Text("No customer records found", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary)
                            Text(
                                text = "Customer directory updates automatically as diners place orders and reserve tables.",
                                fontSize = 12.sp,
                                color = TextSecondary
                            )
                        }
                    }
                }
            } else {
                items(filteredCustomers, key = { it.id }) { customer ->
                    CustomerCrmCard(
                        customer = customer,
                        onViewProfile = { selectedCustomer = customer }
                    )
                }
            }
        }
    }

    if (selectedCustomer != null) {
        Customer360ProfileDialog(
            customer = selectedCustomer!!,
            onDismiss = { selectedCustomer = null }
        )
    }
}

@Composable
private fun CrmKpiCard(
    modifier: Modifier = Modifier,
    title: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    iconBg: Color,
    valueColor: Color
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = SurfaceWhite,
        border = BorderStroke(1.dp, Color(0xFFE5E7EB))
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(iconBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(18.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title.uppercase(),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = value,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = valueColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun CustomerCrmCard(
    customer: CustomerRecord,
    onViewProfile: () -> Unit
) {
    val initial = customer.name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "D"
    val contactSubtitle = customer.phone.ifBlank { customer.email.ifBlank { "Walk-in customer" } }
    val (segLabel, segBg, segFg) = segmentBadgeStyle(customer.segment)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onViewProfile),
        shape = RoundedCornerShape(14.dp),
        color = SurfaceWhite,
        border = BorderStroke(1.dp, Color(0xFFE5E7EB))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color(0x1A12352D)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = initial,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = Color(0xFF12352D)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = customer.name,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = Color(0xFF17202A),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = contactSubtitle,
                            fontSize = 11.sp,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(color = segBg, shape = RoundedCornerShape(999.dp)) {
                    Text(
                        text = segLabel,
                        color = segFg,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }

            // 3-Column Metrics Strip
            Surface(
                color = Color(0xFFF8F6F2),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, Color(0xFFE5E7EB)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("TOTAL VISITS", fontSize = 8.5.sp, fontWeight = FontWeight.SemiBold, color = TextSecondary)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text("${customer.totalVisits} visits", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF17202A))
                    }
                    VerticalDivider(modifier = Modifier.height(24.dp), color = Color(0xFFE5E7EB))
                    Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("LIFETIME SPEND", fontSize = 8.5.sp, fontWeight = FontWeight.SemiBold, color = TextSecondary)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            RevenueCalculator.formatPaise(customer.totalSpend),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF16845B)
                        )
                    }
                    VerticalDivider(modifier = Modifier.height(24.dp), color = Color(0xFFE5E7EB))
                    Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("AVG ORDER VALUE", fontSize = 8.5.sp, fontWeight = FontWeight.SemiBold, color = TextSecondary)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            RevenueCalculator.formatPaise(customer.averageOrderValue),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextSecondary
                        )
                    }
                }
            }

            // Bottom Row: Last Visit + Top Favorite Item + View >
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Last: ${customer.lastVisit.ifBlank { "—" }} • Top: ${customer.topItems.firstOrNull() ?: "-"}",
                    fontSize = 11.sp,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "View",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFC9533B)
                    )
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = "View Profile",
                        tint = Color(0xFFC9533B),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

private fun segmentBadgeStyle(segment: String): Triple<String, Color, Color> {
    return when (segment.lowercase()) {
        "frequent", "vip" -> Triple("Frequent / VIP", Color(0xFFE6F6EE), Color(0xFF16845B))
        "returning" -> Triple("Returning", Color(0xFFFCF0EC), Color(0xFFC9533B))
        "new" -> Triple("New Diner", Color(0xFFFEF3C7), Color(0xFFB45309))
        "inactive" -> Triple("Inactive", Color(0xFFFEE2E2), Color(0xFFDC2626))
        else -> Triple(segment.ifBlank { "Diner" }, Color(0xFFF3F4F6), TextSecondary)
    }
}

@Composable
private fun Customer360ProfileDialog(
    customer: CustomerRecord,
    onDismiss: () -> Unit
) {
    var activeTab by remember { mutableStateOf("info") }
    val (segLabel, segBg, segFg) = segmentBadgeStyle(customer.segment)
    val initial = customer.name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "D"

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceWhite,
        title = {
            Text(
                text = "Customer 360 Profile — ${customer.name}",
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = Color(0xFF17202A),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Dark Forest Identity Card
                Surface(
                    color = Color(0xFF12352D),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFFB33E26)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(initial, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            }
                            Column {
                                Text(customer.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                if (customer.phone.isNotBlank()) {
                                    Text(customer.phone, color = Color(0xFFE2E8F0), fontSize = 11.sp)
                                }
                                if (customer.email.isNotBlank()) {
                                    Text(customer.email, color = Color(0xFFE2E8F0), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }

                        Surface(color = segBg, shape = RoundedCornerShape(999.dp)) {
                            Text(
                                text = segLabel,
                                color = segFg,
                                fontWeight = FontWeight.Bold,
                                fontSize = 9.5.sp,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                // 5-Tab Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val tabs = listOf(
                        "info" to "Summary",
                        "orders" to "Orders (${customer.ordersHistory.size})",
                        "reservations" to "Reservations (${customer.reservationsHistory.size})",
                        "feedback" to "Feedback (${customer.feedbackHistory.size})",
                        "rewards" to "Rewards"
                    )
                    tabs.forEach { (tabId, tabLabel) ->
                        val selected = activeTab == tabId
                        Surface(
                            onClick = { activeTab = tabId },
                            shape = RoundedCornerShape(8.dp),
                            color = if (selected) Color(0xFF12352D) else Color(0xFFF8F6F2)
                        ) {
                            Text(
                                text = tabLabel,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) Color.White else Color(0xFF334155)
                            )
                        }
                    }
                }

                when (activeTab) {
                    "info" -> {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ProfileStatBox(Modifier.weight(1f), "TOTAL VISITS", "${customer.totalVisits}", Color(0xFF17202A))
                            ProfileStatBox(Modifier.weight(1f), "TOTAL SPEND", RevenueCalculator.formatPaise(customer.totalSpend), Color(0xFF16845B))
                            ProfileStatBox(Modifier.weight(1f), "AOV", RevenueCalculator.formatPaise(customer.averageOrderValue), Color(0xFF17202A))
                        }

                        Surface(
                            color = SurfaceWhite,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Color(0xFFE5E7EB)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Last Visit Recorded:", fontSize = 11.sp, color = TextSecondary)
                                    Text(customer.lastVisit.ifBlank { "—" }, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Favorite Dishes:", fontSize = 11.sp, color = TextSecondary)
                                    Text(
                                        text = if (customer.topItems.isNotEmpty()) customer.topItems.joinToString(", ") else "No dishes recorded",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFC9533B)
                                    )
                                }
                            }
                        }
                    }

                    "orders" -> {
                        if (customer.ordersHistory.isEmpty()) {
                            Text("No direct digital orders logged for this profile.", fontSize = 12.sp, color = TextSecondary)
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                customer.ordersHistory.forEach { o ->
                                    Surface(
                                        color = SurfaceWhite,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, Color(0xFFE5E7EB)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("Order #${o.orderNumber.ifBlank { o.id }}", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                                Text(o.createdAt.take(10).ifBlank { "Recent order" }, fontSize = 10.sp, color = TextSecondary)
                                                Text(
                                                    text = o.items.joinToString(", ") { "${it.quantity}x ${it.name}" }.ifBlank { "Items recorded" },
                                                    fontSize = 10.5.sp,
                                                    color = Color(0xFF12352D),
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Column(horizontalAlignment = Alignment.End) {
                                                Text(
                                                    RevenueCalculator.formatPaise(o.total),
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.sp,
                                                    color = Color(0xFF16845B)
                                                )
                                                Text(o.status, fontSize = 9.5.sp, color = TextSecondary, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    "reservations" -> {
                        if (customer.reservationsHistory.isEmpty()) {
                            Text("No reservation history recorded for this diner.", fontSize = 12.sp, color = TextSecondary)
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                customer.reservationsHistory.forEach { r ->
                                    Surface(
                                        color = SurfaceWhite,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, Color(0xFFE5E7EB)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column {
                                                Text("${r.date} at ${r.time}", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                                Text("${r.guests} Guests • Table ${r.tableNumber.ifBlank { "Auto" }}", fontSize = 10.5.sp, color = TextSecondary)
                                            }
                                            Text(r.status, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFF16845B))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    "feedback" -> {
                        if (customer.feedbackHistory.isEmpty()) {
                            Text("No customer ratings or reviews submitted yet.", fontSize = 12.sp, color = TextSecondary)
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                customer.feedbackHistory.forEach { f ->
                                    Surface(
                                        color = SurfaceWhite,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, Color(0xFFE5E7EB)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text(f.rating, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = Color(0xFF12352D))
                                                Text(f.submittedAt.take(10), fontSize = 10.sp, color = TextSecondary)
                                            }
                                            Text(f.notes.ifBlank { "No written comments." }, fontSize = 11.5.sp, color = TextPrimary)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    "rewards" -> {
                        Surface(
                            color = Color(0xFFF8F6F2),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Color(0xFFE5E7EB)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Default.EmojiEvents, contentDescription = null, tint = Color(0xFFC9533B), modifier = Modifier.size(30.dp))
                                Text("LOYALTY POINTS AVAILABLE", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                                Text("${customer.loyaltyPoints} Points", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color(0xFF12352D))
                                Text(
                                    "Points can be redeemed for promotional discounts and complimentary menu items.",
                                    fontSize = 11.sp,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF12352D))
            ) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun ProfileStatBox(
    modifier: Modifier = Modifier,
    label: String,
    value: String,
    valueColor: Color
) {
    Surface(
        modifier = modifier,
        color = Color(0xFFF8F6F2),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, Color(0xFFE5E7EB))
    ) {
        Column(modifier = Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, fontSize = 8.5.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
            Spacer(modifier = Modifier.height(2.dp))
            Text(value, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = valueColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
