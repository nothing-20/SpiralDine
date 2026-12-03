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
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.spiraldine.owner.data.model.CategoryRecord
import com.spiraldine.owner.data.model.PromotionRecord
import com.spiraldine.owner.data.model.PromotionsHelper
import com.spiraldine.owner.theme.*
import com.spiraldine.owner.ui.components.OwnerCard
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

private val PromoInk = Color(0xFF202820)
private val PromoMuted = Color(0xFF5F675F)
private val PromoBorder = Color(0xFFD8DDD6)
private val PromoWarmBg = Color(0xFFFAF8F4)
private val PromoOrange = Color(0xFFD94F2B)
private val PromoActiveGreen = Color(0xFF167647)
private val PromoActiveBg = Color(0xFFEAF7EE)
private val PromoActiveBorder = Color(0xFFA6E1C4)
private val PromoBlue = Color(0xFF175CD3)
private val PromoBlueBg = Color(0xFFEFF8FF)
private val PromoBlueBorder = Color(0xFFB2DDFF)
private val PromoAmber = Color(0xFF8A5700)
private val PromoAmberBg = Color(0xFFFEF3D6)
private val PromoAmberBorder = Color(0xFFFDE68A)
private val PromoDanger = Color(0xFFB42318)
private val PromoDangerBg = Color(0xFFFEE4E2)
private val PromoDangerBorder = Color(0xFFFECDCA)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OwnerPromotionsScreen(
    promotions: List<PromotionRecord>,
    categories: List<CategoryRecord> = emptyList(),
    onBack: () -> Unit,
    onSavePromotion: (PromotionRecord) -> Unit,
    onTogglePromotionStatus: (PromotionRecord) -> Unit,
    onDuplicatePromotion: (PromotionRecord) -> Unit = {},
    onDeletePromotion: (PromotionRecord) -> Unit = {},
    onCodeCopied: (String) -> Unit = {}
) {
    val clipboard = LocalClipboardManager.current

    var searchQuery by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("all") }
    var typeFilter by remember { mutableStateOf("all") }
    var statusMenuExpanded by remember { mutableStateOf(false) }
    var typeMenuExpanded by remember { mutableStateOf(false) }

    var editingPromo by remember { mutableStateOf<PromotionRecord?>(null) }
    var showFormDialog by remember { mutableStateOf(false) }
    var previewPromo by remember { mutableStateOf<PromotionRecord?>(null) }
    var deleteTarget by remember { mutableStateOf<PromotionRecord?>(null) }

    val summary = remember(promotions) { PromotionsHelper.computeSummary(promotions) }
    val filteredPromotions = remember(promotions, searchQuery, statusFilter, typeFilter) {
        PromotionsHelper.filter(promotions, searchQuery, statusFilter, typeFilter)
    }

    val statusLabel = PromotionsHelper.STATUS_FILTER_OPTIONS.firstOrNull { it.first == statusFilter }?.second ?: "All Statuses"
    val typeLabel = PromotionsHelper.TYPE_FILTER_OPTIONS.firstOrNull { it.first == typeFilter }?.second ?: "All Types"

    val openCreateDialog = {
        editingPromo = null
        showFormDialog = true
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Offers & Promotions", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = PromoInk)
                        Text("${summary.totalOffers} total campaigns", fontSize = 11.sp, color = PromoMuted)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = PromoInk)
                    }
                },
                actions = {
                    Button(
                        onClick = openCreateDialog,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = PromoOrange),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.padding(end = 10.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(3.dp))
                        Text("Create Offer", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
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
            // 1. Header Card
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = SurfaceWhite,
                    border = BorderStroke(1.dp, PromoBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(PromoWarmBg)
                                    .border(1.dp, PromoBorder, RoundedCornerShape(14.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Outlined.CardGiftcard, contentDescription = null, tint = PromoOrange, modifier = Modifier.size(22.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Offers & Promotions", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = PromoInk)
                                Text(
                                    "Create, monitor, and manage automated discounts, coupons, BOGO deals, and homepage banners.",
                                    fontSize = 11.sp,
                                    color = PromoMuted
                                )
                            }
                        }
                    }
                }
            }

            // 2. 6 KPI Metrics Summary Cards (2x3 mobile grid matching Web 6 cards)
            item {
                val intFmt = remember { NumberFormat.getIntegerInstance(Locale("en", "IN")) }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PromoKpiCard(
                            label = "TOTAL OFFERS",
                            value = "${summary.totalOffers}",
                            subtitle = "All campaigns",
                            containerColor = SurfaceWhite,
                            borderColor = PromoBorder,
                            labelColor = PromoMuted,
                            valueColor = PromoInk,
                            subtitleColor = PromoMuted,
                            modifier = Modifier.weight(1f)
                        )
                        PromoKpiCard(
                            label = "ACTIVE NOW",
                            value = "${summary.activeNow}",
                            subtitle = "Live on customer app",
                            containerColor = PromoActiveBg.copy(alpha = 0.55f),
                            borderColor = PromoActiveBorder,
                            labelColor = PromoActiveGreen,
                            valueColor = PromoActiveGreen,
                            subtitleColor = PromoActiveGreen,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PromoKpiCard(
                            label = "SCHEDULED",
                            value = "${summary.scheduledCount}",
                            subtitle = "Upcoming validity",
                            containerColor = PromoBlueBg.copy(alpha = 0.65f),
                            borderColor = PromoBlueBorder,
                            labelColor = PromoBlue,
                            valueColor = PromoBlue,
                            subtitleColor = PromoBlue,
                            modifier = Modifier.weight(1f)
                        )
                        PromoKpiCard(
                            label = "DRAFTS",
                            value = "${summary.draftsCount}",
                            subtitle = "Unpublished",
                            containerColor = SurfaceWhite,
                            borderColor = PromoBorder,
                            labelColor = PromoMuted,
                            valueColor = PromoInk,
                            subtitleColor = PromoMuted,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PromoKpiCard(
                            label = "REDEMPTIONS",
                            value = "${summary.totalRedemptions}",
                            subtitle = "Orders converted",
                            containerColor = SurfaceWhite,
                            borderColor = PromoBorder,
                            labelColor = PromoMuted,
                            valueColor = PromoOrange,
                            subtitleColor = PromoMuted,
                            modifier = Modifier.weight(1f)
                        )
                        PromoKpiCard(
                            label = "ATTRIBUTED SALES",
                            value = "₹${intFmt.format(summary.attributedSales.roundToInt())}",
                            subtitle = "Promoted GMV",
                            containerColor = SurfaceWhite,
                            borderColor = PromoBorder,
                            labelColor = PromoMuted,
                            valueColor = PromoInk,
                            subtitleColor = PromoActiveGreen,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // 3. Search & Filter Card
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = SurfaceWhite,
                    border = BorderStroke(1.dp, PromoBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search promotions by name, description, or coupon code...", fontSize = 12.sp) },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = PromoMuted, modifier = Modifier.size(18.dp)) },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Default.Close, contentDescription = "Clear", tint = PromoMuted, modifier = Modifier.size(16.dp))
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = SurfaceWhite,
                                unfocusedContainerColor = SurfaceWhite,
                                unfocusedBorderColor = PromoBorder,
                                focusedBorderColor = PromoOrange
                            )
                        )

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            // Status Filter Dropdown
                            Box(modifier = Modifier.weight(1f)) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = SurfaceWhite,
                                    border = BorderStroke(1.dp, PromoBorder),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { statusMenuExpanded = true }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(statusLabel, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PromoInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = PromoMuted, modifier = Modifier.size(16.dp))
                                    }
                                }
                                DropdownMenu(expanded = statusMenuExpanded, onDismissRequest = { statusMenuExpanded = false }) {
                                    PromotionsHelper.STATUS_FILTER_OPTIONS.forEach { (key, label) ->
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

                            // Type Filter Dropdown
                            Box(modifier = Modifier.weight(1f)) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = SurfaceWhite,
                                    border = BorderStroke(1.dp, PromoBorder),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { typeMenuExpanded = true }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(typeLabel, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PromoInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = PromoMuted, modifier = Modifier.size(16.dp))
                                    }
                                }
                                DropdownMenu(expanded = typeMenuExpanded, onDismissRequest = { typeMenuExpanded = false }) {
                                    PromotionsHelper.TYPE_FILTER_OPTIONS.forEach { (key, label) ->
                                        DropdownMenuItem(
                                            text = { Text(label, fontSize = 12.sp, fontWeight = if (typeFilter == key) FontWeight.Bold else FontWeight.Normal) },
                                            onClick = {
                                                typeFilter = key
                                                typeMenuExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4. Promotions List / Empty State
            if (filteredPromotions.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = SurfaceWhite,
                        border = BorderStroke(1.dp, PromoBorder),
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
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(PromoWarmBg)
                                    .border(1.dp, PromoBorder, RoundedCornerShape(14.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Outlined.LocalOffer, contentDescription = null, tint = PromoOrange, modifier = Modifier.size(24.dp))
                            }
                            Text("No promotions found", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = PromoInk)
                            Text(
                                text = if (promotions.isEmpty()) {
                                    "Get started by creating your first restaurant promotion or coupon discount to drive customer orders."
                                } else {
                                    "No promotions match your current search query or filter."
                                },
                                fontSize = 12.sp,
                                color = PromoMuted,
                                textAlign = TextAlign.Center
                            )
                            if (promotions.isEmpty()) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Button(
                                    onClick = openCreateDialog,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = PromoOrange),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                                ) {
                                    Text("Create First Offer", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                                }
                            } else {
                                TextButton(onClick = {
                                    searchQuery = ""
                                    statusFilter = "all"
                                    typeFilter = "all"
                                }) {
                                    Text("Reset Filters", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PromoOrange)
                                }
                            }
                        }
                    }
                }
            } else {
                items(filteredPromotions, key = { it.id }) { promo ->
                    PromotionOfferCard(
                        promo = promo,
                        onCopyCode = { code ->
                            clipboard.setText(AnnotatedString(code))
                            onCodeCopied(code)
                        },
                        onPreview = { previewPromo = promo },
                        onToggleStatus = { onTogglePromotionStatus(promo) },
                        onEdit = {
                            editingPromo = promo
                            showFormDialog = true
                        },
                        onDuplicate = { onDuplicatePromotion(promo) },
                        onDelete = { deleteTarget = promo }
                    )
                }
            }
        }
    }

    if (showFormDialog) {
        PromotionEditorDialog(
            initial = editingPromo,
            categories = categories,
            onDismiss = { showFormDialog = false },
            onSave = { updated ->
                onSavePromotion(updated)
                showFormDialog = false
            }
        )
    }

    previewPromo?.let { target ->
        PromotionPreviewDialog(
            promo = target,
            onCopyCode = { code ->
                clipboard.setText(AnnotatedString(code))
                onCodeCopied(code)
            },
            onDismiss = { previewPromo = null }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete Promotion?", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = PromoInk) },
            text = {
                Text(
                    "Are you sure you want to delete \"${target.title}\"? This will remove the offer immediately from customer menus, home banners, and cart suggestions. Historical order records will remain preserved.",
                    fontSize = 12.5.sp,
                    color = PromoMuted
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeletePromotion(target)
                        deleteTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PromoDanger)
                ) {
                    Text("Delete Offer", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("Cancel", color = PromoMuted)
                }
            }
        )
    }
}

@Composable
private fun PromoKpiCard(
    label: String,
    value: String,
    subtitle: String,
    containerColor: Color,
    borderColor: Color,
    labelColor: Color,
    valueColor: Color,
    subtitleColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = labelColor)
            Text(value, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = valueColor)
            Text(subtitle, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = subtitleColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PromotionOfferCard(
    promo: PromotionRecord,
    onCopyCode: (String) -> Unit,
    onPreview: () -> Unit,
    onToggleStatus: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
    val statusText = remember(promo) { PromotionsHelper.effectiveStatusLabel(promo) }
    val (statusBg, statusBorder, statusFg) = when (statusText) {
        "Active" -> Triple(PromoActiveBg, PromoActiveBorder, PromoActiveGreen)
        "Paused" -> Triple(PromoAmberBg, PromoAmberBorder, PromoAmber)
        "Scheduled" -> Triple(PromoBlueBg, PromoBlueBorder, PromoBlue)
        "Draft" -> Triple(Color(0xFFF0F2F0), PromoBorder, PromoMuted)
        else -> Triple(PromoDangerBg, PromoDangerBorder, PromoDanger)
    }
    val typeValueText = remember(promo) { PromotionsHelper.formatTypeValueLabel(promo) }
    val scheduleStart = remember(promo.startDate, promo.startTime) { formatScheduleShort(promo.startDate, promo.startTime) }
    val scheduleEnd = remember(promo.endDate, promo.endTime) { formatScheduleShort(promo.endDate, promo.endTime) }

    OwnerCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Top Title + Status Pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(promo.title.ifBlank { "Untitled Offer" }, fontSize = 14.5.sp, fontWeight = FontWeight.ExtraBold, color = PromoInk)
                        if (promo.badgeText.isNotBlank()) {
                            Surface(
                                color = PromoOrange.copy(alpha = 0.10f),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, PromoOrange.copy(alpha = 0.25f))
                            ) {
                                Text(
                                    promo.badgeText,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = PromoOrange,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    if (promo.description.isNotBlank()) {
                        Text(promo.description, fontSize = 11.5.sp, color = PromoMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Surface(
                    color = statusBg,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, statusBorder)
                ) {
                    Text(
                        statusText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = statusFg,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            // Code chip + Discount Value Summary
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (promo.code.isNotBlank()) {
                    Surface(
                        color = PromoWarmBg,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, PromoBorder),
                        modifier = Modifier.clickable { onCopyCode(promo.code) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text("CODE: ${promo.code}", fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = PromoInk)
                            Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy code", tint = PromoMuted, modifier = Modifier.size(12.dp))
                        }
                    }
                }

                Surface(
                    color = BackgroundLight,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, DividerStroke)
                ) {
                    Text(
                        typeValueText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = PromoInk,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // Constraints & Validity / Usage grid
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(PromoWarmBg)
                    .border(1.dp, PromoBorder.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                    .padding(10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Outlined.Schedule, contentDescription = null, tint = PromoOrange, modifier = Modifier.size(12.dp))
                        Text(
                            text = if (scheduleStart.isNotBlank()) "$scheduleStart -> $scheduleEnd" else "Always valid",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PromoInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val constraints = buildList {
                        if (promo.minOrder > 0) add("Min Order: ₹${promo.minOrder.roundToInt()}")
                        promo.maxDiscountAmount?.let { if (it > 0) add("Max Cap: ₹${it.roundToInt()}") }
                    }.joinToString(" • ")
                    if (constraints.isNotBlank()) {
                        Text(constraints, fontSize = 10.sp, color = PromoMuted)
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("${promo.redemptionCount} used", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PromoInk)
                    Text(
                        promo.globalUsageLimit?.let { "Limit: $it" } ?: "Unlimited",
                        fontSize = 10.sp,
                        color = PromoMuted
                    )
                }
            }

            HorizontalDivider(color = DividerStroke)

            // Action Buttons (Preview, Pause/Play, Edit, Duplicate, Delete)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val isCurrentlyActiveStatus = promo.status.equals("active", ignoreCase = true)
                TextButton(
                    onClick = onPreview,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Outlined.Visibility, contentDescription = null, tint = PromoMuted, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Preview", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PromoInk)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onToggleStatus, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = if (isCurrentlyActiveStatus) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isCurrentlyActiveStatus) "Pause Offer" else "Resume Offer",
                            tint = if (isCurrentlyActiveStatus) PromoAmber else PromoActiveGreen,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Outlined.Edit, contentDescription = "Edit Offer", tint = PromoInk, modifier = Modifier.size(17.dp))
                    }
                    IconButton(onClick = onDuplicate, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = "Duplicate Offer", tint = PromoMuted, modifier = Modifier.size(16.dp))
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete Offer", tint = PromoDanger, modifier = Modifier.size(17.dp))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PromotionEditorDialog(
    initial: PromotionRecord?,
    categories: List<CategoryRecord>,
    onDismiss: () -> Unit,
    onSave: (PromotionRecord) -> Unit
) {
    val isEditing = initial != null
    val today = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
    val defaultEnd = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(System.currentTimeMillis() + 30L * 86_400_000L)) }

    var name by remember { mutableStateOf(initial?.title ?: "") }
    var description by remember { mutableStateOf(initial?.description ?: "") }
    var offerType by remember { mutableStateOf(initial?.discountType ?: "percentage") }
    var valueText by remember { mutableStateOf((initial?.discountValue ?: 20.0).let { if (it == it.toInt().toDouble()) it.toInt().toString() else it.toString() }) }
    var codeText by remember { mutableStateOf(initial?.code ?: "") }
    var badgeText by remember { mutableStateOf(initial?.badgeText ?: "20% OFF") }
    var minOrderText by remember { mutableStateOf(initial?.minOrder?.let { if (it > 0) it.toInt().toString() else "" } ?: "") }
    var maxCapText by remember { mutableStateOf(initial?.maxDiscountAmount?.let { if (it > 0) it.toInt().toString() else "" } ?: "") }
    var startDate by remember { mutableStateOf(initial?.startDate?.take(10)?.ifBlank { today } ?: today) }
    var startTime by remember { mutableStateOf(initial?.startTime?.ifBlank { "00:00" } ?: "00:00") }
    var endDate by remember { mutableStateOf(initial?.endDate?.take(10)?.ifBlank { defaultEnd } ?: defaultEnd) }
    var endTime by remember { mutableStateOf(initial?.endTime?.ifBlank { "23:59" } ?: "23:59") }
    var globalLimitText by remember { mutableStateOf(initial?.globalUsageLimit?.toString() ?: "") }
    var selectedCategories by remember { mutableStateOf(initial?.applicableCategoryIds ?: emptyList()) }
    var selectedPlacements by remember {
        mutableStateOf(
            initial?.placements?.takeIf { it.isNotEmpty() }
                ?: listOf("restaurant_menu", "cart_suggestion", "home_carousel")
        )
    }
    var allowStacking by remember { mutableStateOf(initial?.allowStacking ?: false) }
    var status by remember { mutableStateOf(initial?.status ?: "active") }

    var typeMenuOpen by remember { mutableStateOf(false) }
    var statusMenuOpen by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val selectedTypeLabel = PromotionsHelper.OFFER_TYPES.firstOrNull { it.first == offerType }?.second ?: "Percentage Discount (%)"
    val statusOptions = listOf(
        "active" to "Active (Live immediately)",
        "draft" to "Draft (Private)",
        "scheduled" to "Scheduled",
        "paused" to "Paused"
    )
    val selectedStatusLabel = statusOptions.firstOrNull { it.first == status }?.second ?: "Active (Live immediately)"

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = SurfaceWhite,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .heightIn(max = 680.dp)
        ) {
            Column {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (isEditing) "Edit Promotion" else "Create New Promotion",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = PromoInk
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = PromoMuted)
                    }
                }
                HorizontalDivider(color = DividerStroke)

                // Scrollable Form Body
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (validationError != null) {
                        Surface(
                            color = PromoDangerBg,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, PromoDangerBorder)
                        ) {
                            Text(
                                validationError.orEmpty(),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PromoDanger,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Offer Title *", fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text("Description & Terms", fontSize = 12.sp) },
                        placeholder = { Text("Explain the offer conditions to diners...", fontSize = 12.sp) },
                        minLines = 2,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    // Type Dropdown
                    Box {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = SurfaceWhite,
                            border = BorderStroke(1.dp, PromoBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { typeMenuOpen = true }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text("Offer Type *", fontSize = 10.sp, color = PromoMuted)
                                    Text(selectedTypeLabel, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = PromoInk)
                                }
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = PromoMuted)
                            }
                        }
                        DropdownMenu(expanded = typeMenuOpen, onDismissRequest = { typeMenuOpen = false }) {
                            PromotionsHelper.OFFER_TYPES.forEach { (key, label) ->
                                DropdownMenuItem(
                                    text = { Text(label, fontSize = 12.sp) },
                                    onClick = {
                                        offerType = key
                                        if (key == "percentage") badgeText = "20% OFF"
                                        else if (key == "bogo") badgeText = "BUY 1 GET 1"
                                        else if (key == "fixed_amount") badgeText = "FLAT ₹100 OFF"
                                        typeMenuOpen = false
                                    }
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = valueText,
                            onValueChange = { valueText = it },
                            label = {
                                Text(
                                    if (offerType == "percentage" || offerType == "coupon_code") "Discount (%) *" else "Discount (₹) *",
                                    fontSize = 11.5.sp
                                )
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        )
                        OutlinedTextField(
                            value = codeText,
                            onValueChange = { codeText = it.uppercase() },
                            label = { Text("Coupon Code", fontSize = 11.5.sp) },
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = badgeText,
                            onValueChange = { badgeText = it },
                            label = { Text("Badge Text", fontSize = 11.5.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        )
                        OutlinedTextField(
                            value = globalLimitText,
                            onValueChange = { globalLimitText = it },
                            label = { Text("Usage Limit", fontSize = 11.5.sp) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = minOrderText,
                            onValueChange = { minOrderText = it },
                            label = { Text("Min Order (₹)", fontSize = 11.5.sp) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        )
                        OutlinedTextField(
                            value = maxCapText,
                            onValueChange = { maxCapText = it },
                            label = { Text("Max Cap (₹)", fontSize = 11.5.sp) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        )
                    }

                    // Start Schedule
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = PromoWarmBg,
                        border = BorderStroke(1.dp, PromoBorder)
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Start Schedule *", fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, color = PromoInk)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = startDate,
                                    onValueChange = { startDate = it },
                                    label = { Text("Date (YYYY-MM-DD)", fontSize = 10.5.sp) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1.2f),
                                    shape = RoundedCornerShape(10.dp)
                                )
                                OutlinedTextField(
                                    value = startTime,
                                    onValueChange = { startTime = it },
                                    label = { Text("Time (HH:mm)", fontSize = 10.5.sp) },
                                    singleLine = true,
                                    modifier = Modifier.weight(0.8f),
                                    shape = RoundedCornerShape(10.dp)
                                )
                            }
                        }
                    }

                    // End Schedule
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = PromoWarmBg,
                        border = BorderStroke(1.dp, PromoBorder)
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("End Schedule *", fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, color = PromoInk)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = endDate,
                                    onValueChange = { endDate = it },
                                    label = { Text("Date (YYYY-MM-DD)", fontSize = 10.5.sp) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1.2f),
                                    shape = RoundedCornerShape(10.dp)
                                )
                                OutlinedTextField(
                                    value = endTime,
                                    onValueChange = { endTime = it },
                                    label = { Text("Time (HH:mm)", fontSize = 10.5.sp) },
                                    singleLine = true,
                                    modifier = Modifier.weight(0.8f),
                                    shape = RoundedCornerShape(10.dp)
                                )
                            }
                        }
                    }

                    // Eligible Categories if applicable
                    if (categories.isNotEmpty() && (offerType == "category_specific" || offerType == "restaurant_wide")) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Eligible Categories", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = PromoInk)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                categories.forEach { cat ->
                                    val sel = selectedCategories.contains(cat.name)
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (sel) PromoOrange else SurfaceWhite,
                                        border = BorderStroke(1.dp, if (sel) PromoOrange else PromoBorder),
                                        modifier = Modifier.clickable {
                                            selectedCategories = if (sel) selectedCategories - cat.name else selectedCategories + cat.name
                                        }
                                    ) {
                                        Text(
                                            cat.name,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (sel) Color.White else PromoInk,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Display Placements
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Display Placements", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = PromoInk)
                        PromotionsHelper.PLACEMENT_OPTIONS.forEach { (pid, pLabel) ->
                            val checked = selectedPlacements.contains(pid)
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = SurfaceWhite,
                                border = BorderStroke(1.dp, if (checked) PromoOrange.copy(alpha = 0.5f) else PromoBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedPlacements = if (checked) selectedPlacements - pid else selectedPlacements + pid
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = {
                                            selectedPlacements = if (checked) selectedPlacements - pid else selectedPlacements + pid
                                        },
                                        colors = CheckboxDefaults.colors(checkedColor = PromoOrange)
                                    )
                                    Text(pLabel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PromoInk)
                                }
                            }
                        }
                    }

                    // Allow Coupon Stacking
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = SurfaceWhite,
                        border = BorderStroke(1.dp, PromoBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { allowStacking = !allowStacking }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = allowStacking,
                                onCheckedChange = { allowStacking = it },
                                colors = CheckboxDefaults.colors(checkedColor = PromoOrange)
                            )
                            Column {
                                Text("Allow Coupon Stacking", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PromoInk)
                                Text("Can be combined with other offers", fontSize = 10.sp, color = PromoMuted)
                            }
                        }
                    }

                    // Initial Status Dropdown
                    Box {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = SurfaceWhite,
                            border = BorderStroke(1.dp, PromoBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { statusMenuOpen = true }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text("Initial Status", fontSize = 10.sp, color = PromoMuted)
                                    Text(selectedStatusLabel, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = PromoInk)
                                }
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = PromoMuted)
                            }
                        }
                        DropdownMenu(expanded = statusMenuOpen, onDismissRequest = { statusMenuOpen = false }) {
                            statusOptions.forEach { (key, label) ->
                                DropdownMenuItem(
                                    text = { Text(label, fontSize = 12.sp) },
                                    onClick = {
                                        status = key
                                        statusMenuOpen = false
                                    }
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = DividerStroke)

                // Footer Buttons
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, PromoBorder)
                    ) {
                        Text("Cancel", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PromoInk)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val parsedVal = valueText.toDoubleOrNull() ?: 0.0
                            val startMs = PromotionsHelper.resolveTimestampMs(startDate, startTime, "00:00")
                            val endMs = PromotionsHelper.resolveTimestampMs(endDate, endTime, "23:59")
                            when {
                                name.isBlank() -> validationError = "Please enter a promotion title."
                                parsedVal <= 0.0 -> validationError = "Discount value must be greater than 0."
                                offerType == "percentage" && parsedVal > 100.0 -> validationError = "Percentage discount cannot exceed 100%."
                                offerType == "coupon_code" && codeText.isBlank() -> validationError = "Coupon code promotions require an active promo code."
                                startMs == null || endMs == null -> validationError = "Please enter valid YYYY-MM-DD dates and HH:mm times."
                                endMs <= startMs -> validationError = "Expiry date and time must be after start schedule."
                                else -> {
                                    val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
                                        timeZone = TimeZone.getTimeZone("UTC")
                                    }
                                    onSave(
                                        PromotionRecord(
                                            id = initial?.id ?: "",
                                            title = name.trim(),
                                            description = description.trim(),
                                            discountType = offerType,
                                            discountValue = parsedVal,
                                            code = codeText.trim().uppercase(),
                                            badgeText = badgeText.trim(),
                                            minOrder = minOrderText.toDoubleOrNull() ?: 0.0,
                                            maxDiscountAmount = maxCapText.toDoubleOrNull(),
                                            startDate = isoFmt.format(Date(startMs)),
                                            endDate = isoFmt.format(Date(endMs)),
                                            startTime = startTime.ifBlank { "00:00" },
                                            endTime = endTime.ifBlank { "23:59" },
                                            globalUsageLimit = globalLimitText.toIntOrNull(),
                                            applicableCategoryIds = selectedCategories,
                                            applicableItemIds = initial?.applicableItemIds ?: emptyList(),
                                            placements = selectedPlacements.ifEmpty { listOf("restaurant_menu") },
                                            allowStacking = allowStacking,
                                            status = status,
                                            active = status == "active",
                                            redemptionCount = initial?.redemptionCount ?: 0,
                                            attributedRevenue = initial?.attributedRevenue ?: 0.0,
                                            tenantId = initial?.tenantId ?: "",
                                            createdAt = initial?.createdAt ?: ""
                                        )
                                    )
                                }
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = PromoOrange)
                    ) {
                        Text(
                            if (isEditing) "Save Changes" else "Publish Offer",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PromotionPreviewDialog(
    promo: PromotionRecord,
    onCopyCode: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sampleDiscounted = remember(promo.discountType, promo.discountValue) {
        if (promo.discountType == "fixed_amount") {
            (300.0 - promo.discountValue).coerceAtLeast(0.0).roundToInt()
        } else {
            (300.0 * (1.0 - (promo.discountValue.coerceIn(0.0, 100.0) / 100.0))).roundToInt()
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Customer View Preview", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = PromoInk) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "Here is how diners will see and experience this promotion across the customer portal.",
                    fontSize = 11.5.sp,
                    color = PromoMuted
                )

                Text("1. CUSTOMER HOME CAROUSEL PREVIEW", fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold, color = PromoMuted)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Brush.horizontalGradient(listOf(PromoInk, Color(0xFF3A221D))))
                        .padding(14.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Surface(color = PromoOrange, shape = RoundedCornerShape(12.dp)) {
                            Text(
                                promo.badgeText.ifBlank { "SPECIAL OFFER" },
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                        Text(promo.title, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                        Text(
                            promo.description.ifBlank { "Get ${promo.discountValue.roundToInt()}% off your meal order!" },
                            fontSize = 11.5.sp,
                            color = Color.White.copy(alpha = 0.88f)
                        )
                        if (promo.code.isNotBlank()) {
                            Surface(
                                color = Color.White.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))
                            ) {
                                Text(
                                    "USE CODE: ${promo.code}",
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

                Text("2. RESTAURANT MENU BANNER PREVIEW", fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold, color = PromoMuted)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = PromoWarmBg,
                    border = BorderStroke(1.dp, PromoOrange.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(promo.title, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = PromoInk)
                            Text(
                                promo.description.ifBlank { "Applicable on verified dining orders" },
                                fontSize = 10.5.sp,
                                color = PromoMuted
                            )
                        }
                        if (promo.code.isNotBlank()) {
                            Button(
                                onClick = { onCopyCode(promo.code) },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = PromoOrange),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("Copy Code", fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                Text("3. FOOD CARD DISCOUNT PREVIEW", fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold, color = PromoMuted)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = SurfaceWhite,
                    border = BorderStroke(1.dp, PromoBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Special Chicken Biryani", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = PromoInk)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("₹$sampleDiscounted", fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold, color = PromoInk)
                                Text("₹300", fontSize = 11.sp, color = PromoMuted, textDecoration = TextDecoration.LineThrough)
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = PromoWarmBg,
                            border = BorderStroke(1.dp, PromoBorder)
                        ) {
                            Text("ADD +", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = PromoOrange, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                        }
                    }
                }
            }
        },
        confirmButton = {
            OutlinedButton(onClick = onDismiss, shape = RoundedCornerShape(10.dp)) {
                Text("Close Preview", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PromoInk)
            }
        }
    )
}

private fun formatScheduleShort(isoDate: String, timeStr: String): String {
    if (isoDate.isBlank()) return ""
    return try {
        val ms = PromotionsHelper.resolveTimestampMs(isoDate, timeStr) ?: return isoDate.take(10)
        val out = SimpleDateFormat("d MMM, h:mm a", Locale("en", "IN"))
        out.format(Date(ms))
    } catch (_: Exception) {
        isoDate.take(10)
    }
}
