package com.spiraldine.owner.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.spiraldine.owner.data.model.BranchRecord
import com.spiraldine.owner.data.model.CampaignRecord
import com.spiraldine.owner.data.model.MarketingCampaignHelper
import com.spiraldine.owner.data.util.RevenueCalculator
import com.spiraldine.owner.theme.*
import com.spiraldine.owner.ui.components.OwnerCard
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

private val MktDarkForest = Color(0xFF12352D)
private val MktCoral = Color(0xFFC9533B)
private val MktGreen = Color(0xFF16845B)
private val MktGreenBg = Color(0xFFEAF7EE)
private val MktGreenBorder = Color(0xFFC6ECD2)
private val MktInk = Color(0xFF17202A)
private val MktMuted = Color(0xFF6B7280)
private val MktAmber = Color(0xFFD97706)
private val MktBorder = Color(0xFFE5E7EB)
private val MktSoftSand = Color(0xFFF8F6F2)

private enum class CampaignActionType {
    PAUSE, ACTIVATE, END, DELETE
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OwnerMarketingScreen(
    campaigns: List<CampaignRecord>,
    branches: List<BranchRecord> = emptyList(),
    onBack: () -> Unit,
    onSaveCampaign: (CampaignRecord) -> Unit,
    onUpdateCampaignStatus: (CampaignRecord, String) -> Unit,
    onDeleteCampaign: (String) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("all") }
    var restaurantFilter by remember { mutableStateOf("all") }
    var statusMenuExpanded by remember { mutableStateOf(false) }
    var locationMenuExpanded by remember { mutableStateOf(false) }

    var showEditorDialog by remember { mutableStateOf(false) }
    var editingCampaign by remember { mutableStateOf<CampaignRecord?>(null) }
    var pendingAction by remember { mutableStateOf<Pair<CampaignRecord, CampaignActionType>?>(null) }

    val metrics = remember(campaigns) { MarketingCampaignHelper.computeSummary(campaigns) }
    val filteredCampaigns = remember(campaigns, searchQuery, statusFilter, restaurantFilter) {
        MarketingCampaignHelper.filter(campaigns, searchQuery, statusFilter, restaurantFilter)
    }

    val statusLabel = MarketingCampaignHelper.STATUS_FILTER_OPTIONS.firstOrNull {
        it.first.equals(statusFilter, true)
    }?.second ?: "All Statuses"

    val locationLabel = if (restaurantFilter == "all") {
        "All Locations"
    } else {
        branches.firstOrNull { it.id == restaurantFilter }?.name ?: restaurantFilter
    }

    val openCreate = {
        editingCampaign = null
        showEditorDialog = true
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Marketing & Promotions", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = MktInk)
                        Text("${campaigns.size} campaign${if (campaigns.size == 1) "" else "s"}", fontSize = 11.sp, color = MktMuted)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = MktInk)
                    }
                },
                actions = {
                    Button(
                        onClick = openCreate,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MktCoral),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.padding(end = 10.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Create Campaign", fontSize = 11.sp, fontWeight = FontWeight.Bold)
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
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Header Banner
            item {
                OwnerCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MktDarkForest),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Outlined.Campaign, contentDescription = null, tint = MktCoral, modifier = Modifier.size(22.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Marketing & Promotions", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = MktInk)
                            Text(
                                "Build promotional offers, target customer segments, manage promo codes, and track redemption revenue.",
                                fontSize = 11.sp,
                                color = MktMuted
                            )
                        }
                    }
                }
            }

            // 2. 4 KPI Cards (2x2 Grid matching Web KPIs)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MarketingKpiCard(
                            label = "ACTIVE CAMPAIGNS",
                            value = "${metrics.activeCampaigns}",
                            valueColor = MktDarkForest,
                            icon = Icons.Outlined.Campaign,
                            iconTint = MktDarkForest,
                            iconBg = MktDarkForest.copy(alpha = 0.10f),
                            modifier = Modifier.weight(1f)
                        )
                        MarketingKpiCard(
                            label = "TOTAL REDEMPTIONS",
                            value = "${metrics.totalRedemptions}",
                            valueColor = MktGreen,
                            icon = Icons.Outlined.ConfirmationNumber,
                            iconTint = MktGreen,
                            iconBg = MktGreen.copy(alpha = 0.10f),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MarketingKpiCard(
                            label = "REVENUE GENERATED",
                            value = RevenueCalculator.formatInr(metrics.revenueGenerated),
                            valueColor = MktInk,
                            icon = Icons.AutoMirrored.Filled.TrendingUp,
                            iconTint = MktCoral,
                            iconBg = MktCoral.copy(alpha = 0.10f),
                            modifier = Modifier.weight(1f)
                        )
                        MarketingKpiCard(
                            label = "DISCOUNT GIVEN",
                            value = RevenueCalculator.formatInr(metrics.discountGiven),
                            valueColor = MktInk,
                            icon = Icons.Default.CurrencyRupee,
                            iconTint = MktAmber,
                            iconBg = MktAmber.copy(alpha = 0.12f),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // 3. Search & Filter Controls
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = SurfaceWhite,
                    border = BorderStroke(1.dp, MktBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search campaigns, promo code...", fontSize = 12.sp) },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = MktMuted, modifier = Modifier.size(18.dp)) },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Default.Close, contentDescription = "Clear", tint = MktMuted, modifier = Modifier.size(16.dp))
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MktSoftSand,
                                unfocusedContainerColor = MktSoftSand,
                                unfocusedBorderColor = MktBorder
                            )
                        )

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(modifier = Modifier.weight(1f)) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MktSoftSand,
                                    border = BorderStroke(1.dp, MktBorder),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { statusMenuExpanded = true }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(statusLabel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MktInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = MktMuted, modifier = Modifier.size(16.dp))
                                    }
                                }
                                DropdownMenu(expanded = statusMenuExpanded, onDismissRequest = { statusMenuExpanded = false }) {
                                    MarketingCampaignHelper.STATUS_FILTER_OPTIONS.forEach { (key, label) ->
                                        DropdownMenuItem(
                                            text = { Text(label, fontSize = 12.sp, fontWeight = if (statusFilter == key) FontWeight.Bold else FontWeight.Normal) },
                                            onClick = {
                                                statusFilter = key
                                                statusMenuExpanded = false
                                            }
                                        )
                                    }
                                }
                            }

                            if (branches.size > 1) {
                                Box(modifier = Modifier.weight(1f)) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MktSoftSand,
                                        border = BorderStroke(1.dp, MktBorder),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { locationMenuExpanded = true }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(locationLabel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MktInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = MktMuted, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                    DropdownMenu(expanded = locationMenuExpanded, onDismissRequest = { locationMenuExpanded = false }) {
                                        DropdownMenuItem(
                                            text = { Text("All Locations", fontSize = 12.sp) },
                                            onClick = {
                                                restaurantFilter = "all"
                                                locationMenuExpanded = false
                                            }
                                        )
                                        branches.forEach { b ->
                                            DropdownMenuItem(
                                                text = { Text(b.name.ifBlank { b.id }, fontSize = 12.sp) },
                                                onClick = {
                                                    restaurantFilter = b.id
                                                    locationMenuExpanded = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4. Empty State / Campaigns List
            if (filteredCampaigns.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = SurfaceWhite,
                        border = BorderStroke(1.dp, MktBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 34.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFFF3F4F6)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Outlined.Inventory2, contentDescription = null, tint = MktMuted, modifier = Modifier.size(22.dp))
                            }
                            Text("No campaigns found", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = MktInk)
                            Text(
                                text = if (searchQuery.isNotBlank()) "No campaign matches your search."
                                else "You haven't launched any promotional campaigns yet.",
                                fontSize = 12.sp,
                                color = MktMuted,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Button(
                                onClick = openCreate,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MktCoral),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                            ) {
                                Text("Create Your First Campaign", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            } else {
                items(filteredCampaigns, key = { it.id }) { campaign ->
                    CampaignCard(
                        campaign = campaign,
                        onPause = { pendingAction = campaign to CampaignActionType.PAUSE },
                        onActivate = { pendingAction = campaign to CampaignActionType.ACTIVATE },
                        onEnd = { pendingAction = campaign to CampaignActionType.END },
                        onEdit = {
                            editingCampaign = campaign
                            showEditorDialog = true
                        },
                        onDelete = { pendingAction = campaign to CampaignActionType.DELETE }
                    )
                }
            }
        }
    }

    if (showEditorDialog) {
        CampaignEditorDialog(
            initial = editingCampaign,
            onDismiss = { showEditorDialog = false },
            onSave = { updated ->
                onSaveCampaign(updated)
                showEditorDialog = false
            }
        )
    }

    pendingAction?.let { (campaign, action) ->
        val (title, msg, confirmLabel, isDanger) = when (action) {
            CampaignActionType.DELETE -> listOf(
                "Delete Campaign?",
                "Permanently delete campaign \"${campaign.name}\"? This cannot be undone.",
                "Delete",
                true
            )
            CampaignActionType.END -> listOf(
                "End Campaign?",
                "Mark campaign \"${campaign.name}\" as Ended?",
                "End Campaign",
                false
            )
            CampaignActionType.PAUSE -> listOf(
                "Pause Campaign?",
                "Temporarily pause \"${campaign.name}\"?",
                "Pause",
                false
            )
            CampaignActionType.ACTIVATE -> listOf(
                "Activate Campaign?",
                "Launch \"${campaign.name}\" so customers can redeem its promo code?",
                "Activate",
                false
            )
        }
        AlertDialog(
            onDismissRequest = { pendingAction = null },
            title = { Text(title as String, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = MktInk) },
            text = { Text(msg as String, fontSize = 12.5.sp, color = MktMuted) },
            confirmButton = {
                Button(
                    onClick = {
                        when (action) {
                            CampaignActionType.DELETE -> onDeleteCampaign(campaign.id)
                            CampaignActionType.PAUSE -> onUpdateCampaignStatus(campaign, "paused")
                            CampaignActionType.ACTIVATE -> onUpdateCampaignStatus(campaign, "active")
                            CampaignActionType.END -> onUpdateCampaignStatus(campaign, "ended")
                        }
                        pendingAction = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isDanger as Boolean) DangerRed else MktDarkForest
                    )
                ) {
                    Text(confirmLabel as String, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingAction = null }) {
                    Text("Cancel", color = MktMuted)
                }
            }
        )
    }
}

@Composable
private fun MarketingKpiCard(
    label: String,
    value: String,
    valueColor: Color,
    icon: ImageVector,
    iconTint: Color,
    iconBg: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = SurfaceWhite,
        border = BorderStroke(1.dp, MktBorder),
        modifier = modifier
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
                Text(label, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, color = MktMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(value, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = valueColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun CampaignCard(
    campaign: CampaignRecord,
    onPause: () -> Unit,
    onActivate: () -> Unit,
    onEnd: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val statusLower = campaign.status.lowercase()
    val (statusLabel, statusBg, statusFg) = when (statusLower) {
        "active" -> Triple("Active", MktGreenBg, MktGreen)
        "paused" -> Triple("Paused", Color(0xFFFEF3C7), Color(0xFFB45309))
        "ended" -> Triple("Ended", Color(0xFFF3F4F6), MktMuted)
        "archived" -> Triple("Archived", Color(0xFFF3F4F6), MktMuted)
        else -> Triple("Draft", Color(0xFFF3F4F6), MktMuted)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = SurfaceWhite,
        border = BorderStroke(1.dp, MktBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(campaign.name, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = MktInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            campaign.description.ifBlank { "Targeted diner promotion" },
                            fontSize = 11.5.sp,
                            color = MktMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(color = statusBg, shape = RoundedCornerShape(12.dp)) {
                        Text(
                            statusLabel,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = statusFg,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                // Promo Code & Discount Banner (matches Web #12352D/5 strip)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MktDarkForest.copy(alpha = 0.05f),
                    border = BorderStroke(1.dp, MktDarkForest.copy(alpha = 0.12f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Outlined.LocalOffer, contentDescription = null, tint = MktCoral, modifier = Modifier.size(16.dp))
                            Text(
                                campaign.promoCode.ifBlank { "NO CODE" },
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = MktDarkForest
                            )
                        }
                        Text(
                            text = if (campaign.discountType.equals("percentage", true)) {
                                "${campaign.discountValue.toInt()}% OFF"
                            } else {
                                "₹${campaign.discountValue.toInt()} OFF"
                            },
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MktGreen
                        )
                    }
                }

                // Metadata details
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Target Audience:", fontSize = 11.5.sp, color = MktMuted)
                        Text(campaign.targetAudience, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = MktInk)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Min Order:", fontSize = 11.5.sp, color = MktMuted)
                        Text(RevenueCalculator.formatInr(campaign.minSpend), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = MktInk)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Active Period:", fontSize = 11.5.sp, color = MktMuted)
                        val period = "${campaign.startDate.take(10).ifBlank { "Now" }} to ${campaign.endDate.take(10).ifBlank { "Ongoing" }}"
                        Text(period, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = MktInk)
                    }
                }

                // Performance Analytics 2-box snapshot
                HorizontalDivider(color = MktBorder)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(shape = RoundedCornerShape(10.dp), color = MktSoftSand, modifier = Modifier.weight(1f)) {
                        Column(modifier = Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("REDEMPTIONS", fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF475569))
                            Text("${campaign.redemptionsCount}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MktInk)
                        }
                    }
                    Surface(shape = RoundedCornerShape(10.dp), color = MktSoftSand, modifier = Modifier.weight(1f)) {
                        Column(modifier = Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("REVENUE", fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF475569))
                            Text(RevenueCalculator.formatInr(campaign.revenueGenerated), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MktGreen)
                        }
                    }
                }
            }

            // Card Actions Footer
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MktSoftSand)
                    .border(BorderStroke(1.dp, MktBorder), RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (statusLower == "active") {
                        TextButton(onClick = onPause, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                            Icon(Icons.Default.Pause, contentDescription = null, tint = Color(0xFFB45309), modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(3.dp))
                            Text("Pause", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFFB45309))
                        }
                    } else if (statusLower == "paused" || statusLower == "draft") {
                        TextButton(onClick = onActivate, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, tint = MktGreen, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(3.dp))
                            Text("Activate", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = MktGreen)
                        }
                    }
                    if (statusLower != "ended") {
                        TextButton(onClick = onEnd, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                            Text("End", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFF475569))
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Outlined.Edit, contentDescription = "Edit Campaign", tint = MktMuted, modifier = Modifier.size(17.dp))
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete Campaign", tint = DangerRed, modifier = Modifier.size(17.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun CampaignEditorDialog(
    initial: CampaignRecord?,
    onDismiss: () -> Unit,
    onSave: (CampaignRecord) -> Unit
) {
    val isEditing = initial != null
    val today = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
    val defaultEnd = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(System.currentTimeMillis() + 30L * 86_400_000L)) }
    val defaultCode = remember { if (initial == null) "SAVE${Random.nextInt(10, 99)}" else initial.promoCode }

    var name by remember { mutableStateOf(initial?.name ?: "") }
    var description by remember { mutableStateOf(initial?.description ?: "") }
    var audience by remember { mutableStateOf(initial?.targetAudience ?: "All Diners") }
    var promoCode by remember { mutableStateOf(defaultCode) }
    var discountType by remember { mutableStateOf(initial?.discountType ?: "percentage") }
    var discountValText by remember { mutableStateOf((initial?.discountValue ?: 15.0).let { if (it == it.toInt().toDouble()) it.toInt().toString() else it.toString() }) }
    var minSpendText by remember { mutableStateOf((initial?.minSpend ?: 25.0).let { if (it == it.toInt().toDouble()) it.toInt().toString() else it.toString() }) }
    var startDate by remember { mutableStateOf(initial?.startDate?.take(10)?.ifBlank { today } ?: today) }
    var endDate by remember { mutableStateOf(initial?.endDate?.take(10)?.ifBlank { defaultEnd } ?: defaultEnd) }

    var audienceMenuOpen by remember { mutableStateOf(false) }
    var typeMenuOpen by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val selectedAudLabel = MarketingCampaignHelper.AUDIENCE_OPTIONS.firstOrNull { it.first == audience }?.second ?: audience

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = SurfaceWhite,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .heightIn(max = 650.dp)
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (isEditing) "Edit Marketing Campaign" else "Create New Promotional Campaign",
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = MktInk
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = MktMuted)
                    }
                }
                HorizontalDivider(color = MktBorder)

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (errorMsg != null) {
                        Surface(
                            color = ErrorRedLight,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, DangerRed.copy(alpha = 0.35f))
                        ) {
                            Text(errorMsg.orEmpty(), fontSize = 11.5.sp, color = DangerRed, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(10.dp))
                        }
                    }

                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Campaign Name *", fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text("Description / Offer Summary", fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    // Target Audience Dropdown + Promo Code
                    Box {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = SurfaceWhite,
                            border = BorderStroke(1.dp, MktBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { audienceMenuOpen = true }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text("Target Audience", fontSize = 10.sp, color = MktMuted)
                                    Text(selectedAudLabel, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = MktInk)
                                }
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = MktMuted)
                            }
                        }
                        DropdownMenu(expanded = audienceMenuOpen, onDismissRequest = { audienceMenuOpen = false }) {
                            MarketingCampaignHelper.AUDIENCE_OPTIONS.forEach { (key, label) ->
                                DropdownMenuItem(
                                    text = { Text(label, fontSize = 12.sp) },
                                    onClick = {
                                        audience = key
                                        audienceMenuOpen = false
                                    }
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = promoCode,
                        onValueChange = { promoCode = it.uppercase() },
                        label = { Text("Promo Code", fontSize = 12.sp) },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(modifier = Modifier.weight(1.1f)) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = SurfaceWhite,
                                border = BorderStroke(1.dp, MktBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { typeMenuOpen = true }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text("Type", fontSize = 9.5.sp, color = MktMuted)
                                        Text(
                                            if (discountType == "percentage") "Percentage (%)" else "Flat (₹)",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MktInk
                                        )
                                    }
                                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = MktMuted, modifier = Modifier.size(16.dp))
                                }
                            }
                            DropdownMenu(expanded = typeMenuOpen, onDismissRequest = { typeMenuOpen = false }) {
                                DropdownMenuItem(text = { Text("Percentage (%)", fontSize = 12.sp) }, onClick = { discountType = "percentage"; typeMenuOpen = false })
                                DropdownMenuItem(text = { Text("Flat Amount (₹)", fontSize = 12.sp) }, onClick = { discountType = "flat"; typeMenuOpen = false })
                            }
                        }

                        OutlinedTextField(
                            value = discountValText,
                            onValueChange = { discountValText = it },
                            label = { Text("Value", fontSize = 11.sp) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(0.9f),
                            shape = RoundedCornerShape(12.dp)
                        )

                        OutlinedTextField(
                            value = minSpendText,
                            onValueChange = { minSpendText = it },
                            label = { Text("Min Spend (₹)", fontSize = 11.sp) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = startDate,
                            onValueChange = { startDate = it },
                            label = { Text("Start Date *", fontSize = 11.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        )
                        OutlinedTextField(
                            value = endDate,
                            onValueChange = { endDate = it },
                            label = { Text("End Date", fontSize = 11.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                }

                HorizontalDivider(color = MktBorder)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    OutlinedButton(onClick = onDismiss, shape = RoundedCornerShape(10.dp)) {
                        Text("Cancel", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MktInk)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (name.isBlank() || startDate.isBlank()) {
                                errorMsg = "Campaign name and start date are required"
                                return@Button
                            }
                            onSave(
                                CampaignRecord(
                                    id = initial?.id ?: "",
                                    name = name.trim(),
                                    description = description.trim(),
                                    targetAudience = audience,
                                    discountType = discountType,
                                    discountValue = (discountValText.toDoubleOrNull() ?: 15.0).coerceAtLeast(1.0),
                                    promoCode = promoCode.trim().uppercase(),
                                    minSpend = minSpendText.toDoubleOrNull() ?: 0.0,
                                    startDate = startDate.trim(),
                                    endDate = endDate.trim(),
                                    status = initial?.status ?: "active",
                                    redemptionsCount = initial?.redemptionsCount ?: 0,
                                    tenantId = initial?.tenantId ?: "",
                                    restaurantId = initial?.restaurantId ?: "",
                                    restaurantName = initial?.restaurantName ?: "",
                                    revenueGenerated = initial?.revenueGenerated ?: 0.0,
                                    totalDiscountGiven = initial?.totalDiscountGiven ?: 0.0
                                )
                            )
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MktCoral)
                    ) {
                        Text(if (isEditing) "Save Changes" else "Launch Campaign", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
