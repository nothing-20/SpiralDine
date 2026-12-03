package com.spiraldine.owner.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Launch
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.spiraldine.owner.data.model.AlertCenterHelper
import com.spiraldine.owner.data.model.AlertRecord
import com.spiraldine.owner.data.model.StaffRecord
import com.spiraldine.owner.theme.*
import com.spiraldine.owner.ui.components.OwnerCard
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

private val AlertForest = Color(0xFF12352D)
private val AlertCoral = Color(0xFFC9533B)
private val AlertGreen = Color(0xFF16845B)
private val AlertGreenBg = Color(0xFFEAF7EE)
private val AlertGreenBorder = Color(0xFFC6ECD2)
private val AlertInk = Color(0xFF17202A)
private val AlertMuted = Color(0xFF6B7280)
private val AlertBorder = Color(0xFFE5E7EB)
private val AlertSoftSand = Color(0xFFF8F6F2)
private val AlertWarmBg = Color(0xFFFFF8F2)
private val AlertRed = Color(0xFFDC2626)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OwnerAlertsScreen(
    alerts: List<AlertRecord>,
    staffList: List<StaffRecord> = emptyList(),
    onBack: () -> Unit,
    onMarkAllRead: (List<String>) -> Unit = {},
    onToggleResolved: (AlertRecord, Boolean) -> Unit,
    onResolveBatch: (List<String>) -> Unit = {},
    onAssignAlertStaff: (AlertRecord, String?, String?) -> Unit,
    onDeleteAlert: (String) -> Unit = {},
    onDeleteAlertsBatch: (List<String>) -> Unit = {},
    onPurgeAlerts: (String) -> Unit = {},
    onNavigateEntity: (String) -> Unit = {}
) {
    var searchQuery by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("unresolved") } // Matches Web default Pending / Unresolved
    var categoryFilter by remember { mutableStateOf("all") }
    var severityFilter by remember { mutableStateOf("all") }

    var statusMenuExpanded by remember { mutableStateOf(false) }
    var categoryMenuExpanded by remember { mutableStateOf(false) }
    var severityMenuExpanded by remember { mutableStateOf(false) }

    var selectedAlertIds by remember { mutableStateOf(setOf<String>()) }

    var assignDialogAlert by remember { mutableStateOf<AlertRecord?>(null) }
    var deleteTargetAlert by remember { mutableStateOf<AlertRecord?>(null) }
    var showBulkDeleteDialog by remember { mutableStateOf(false) }
    var showPurgeDialog by remember { mutableStateOf(false) }
    var showConfirmResetAllDialog by remember { mutableStateOf(false) }

    val metrics = remember(alerts) { AlertCenterHelper.computeSummary(alerts) }
    val filteredAlerts = remember(alerts, searchQuery, statusFilter, categoryFilter, severityFilter) {
        AlertCenterHelper.filter(alerts, searchQuery, statusFilter, categoryFilter, severityFilter)
    }

    val allFilteredSelected = remember(filteredAlerts, selectedAlertIds) {
        filteredAlerts.isNotEmpty() && filteredAlerts.all { selectedAlertIds.contains(it.id) }
    }

    val statusLabel = AlertCenterHelper.STATUS_FILTER_OPTIONS.firstOrNull { it.first == statusFilter }?.second ?: "Pending / Unresolved"
    val categoryLabel = if (categoryFilter == "all") "All Categories" else categoryFilter
    val severityLabel = AlertCenterHelper.SEVERITY_FILTER_OPTIONS.firstOrNull { it.first == severityFilter }?.second ?: "All Severities"

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Owner Alert Center", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = AlertInk)
                        Text("${metrics.unreadAlerts} unread • ${metrics.totalLogged} logged", fontSize = 11.sp, color = AlertMuted)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = AlertInk)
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
            // 1. Header Banner + Optional Purge / Mark All Read Actions
            item {
                OwnerCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(AlertForest),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Outlined.Notifications, contentDescription = null, tint = AlertCoral, modifier = Modifier.size(22.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Owner Alert Center", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = AlertInk)
                                Text(
                                    "Real-time operational alerts, low stock threshold warnings, unresolved customer escalations, and system events.",
                                    fontSize = 11.sp,
                                    color = AlertMuted
                                )
                            }
                        }

                        if (metrics.totalLogged > 0 || metrics.unreadAlerts > 0) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (metrics.totalLogged > 0) {
                                    OutlinedButton(
                                        onClick = { showPurgeDialog = true },
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, AlertRed.copy(alpha = 0.35f)),
                                        colors = ButtonDefaults.outlinedButtonColors(containerColor = AlertRed.copy(alpha = 0.06f)),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = AlertRed, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Purge & Clean Alerts", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AlertRed)
                                    }
                                }
                                if (metrics.unreadAlerts > 0) {
                                    OutlinedButton(
                                        onClick = {
                                            val unreadIds = alerts.filter { !it.read }.map { it.id }
                                            onMarkAllRead(unreadIds)
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, AlertForest.copy(alpha = 0.25f)),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.Default.Check, contentDescription = null, tint = AlertForest, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Mark All as Read", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AlertForest)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. 4 KPI Cards (2x2 mobile grid matching Web 4 cards)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AlertKpiCard(
                            label = "CRITICAL PENDING",
                            value = "${metrics.criticalPending}",
                            valueColor = AlertRed,
                            icon = Icons.Outlined.WarningAmber,
                            iconTint = AlertRed,
                            iconBg = AlertRed.copy(alpha = 0.10f),
                            modifier = Modifier.weight(1f)
                        )
                        AlertKpiCard(
                            label = "UNREAD ALERTS",
                            value = "${metrics.unreadAlerts}",
                            valueColor = AlertCoral,
                            icon = Icons.Outlined.Notifications,
                            iconTint = AlertCoral,
                            iconBg = AlertCoral.copy(alpha = 0.10f),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AlertKpiCard(
                            label = "TOTAL LOGGED",
                            value = "${metrics.totalLogged}",
                            valueColor = AlertInk,
                            icon = Icons.Outlined.MonitorHeart,
                            iconTint = AlertForest,
                            iconBg = AlertForest.copy(alpha = 0.10f),
                            modifier = Modifier.weight(1f)
                        )
                        AlertKpiCard(
                            label = "RESOLVED",
                            value = "${metrics.resolvedCount}",
                            valueColor = AlertGreen,
                            icon = Icons.Outlined.CheckCircle,
                            iconTint = AlertGreen,
                            iconBg = AlertGreen.copy(alpha = 0.10f),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // 3. Multi-Select Action Banner
            if (selectedAlertIds.isNotEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = AlertForest,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "${selectedAlertIds.size} alert${if (selectedAlertIds.size == 1) "" else "s"} selected",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                IconButton(onClick = { selectedAlertIds = emptySet() }, modifier = Modifier.size(26.dp)) {
                                    Icon(Icons.Default.Close, contentDescription = "Deselect all", tint = Color.White, modifier = Modifier.size(16.dp))
                                }
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        onMarkAllRead(selectedAlertIds.toList())
                                        selectedAlertIds = emptySet()
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.3f)),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Text("Mark Read", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                }
                                Button(
                                    onClick = {
                                        onResolveBatch(selectedAlertIds.toList())
                                        selectedAlertIds = emptySet()
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = AlertGreen),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Text("Resolve Selected", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                                Button(
                                    onClick = { showBulkDeleteDialog = true },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = AlertRed),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Text("Delete Selected (${selectedAlertIds.size})", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            // 4. Search & 3 Filter Dropdowns
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = SurfaceWhite,
                    border = BorderStroke(1.dp, AlertBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (filteredAlerts.isNotEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = SurfaceWhite,
                                    border = BorderStroke(1.dp, AlertBorder),
                                    modifier = Modifier.clickable {
                                        selectedAlertIds = if (allFilteredSelected) {
                                            selectedAlertIds - filteredAlerts.map { it.id }.toSet()
                                        } else {
                                            selectedAlertIds + filteredAlerts.map { it.id }
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (allFilteredSelected) Icons.Default.CheckBox
                                        else if (selectedAlertIds.isNotEmpty()) Icons.Default.IndeterminateCheckBox
                                        else Icons.Default.CheckBoxOutlineBlank,
                                        contentDescription = "Select all in view",
                                        tint = if (allFilteredSelected || selectedAlertIds.isNotEmpty()) AlertCoral else AlertMuted,
                                        modifier = Modifier.padding(10.dp).size(18.dp)
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text("Search alerts, messages, source...", fontSize = 12.sp) },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = AlertMuted, modifier = Modifier.size(18.dp)) },
                                trailingIcon = {
                                    if (searchQuery.isNotEmpty()) {
                                        IconButton(onClick = { searchQuery = "" }) {
                                            Icon(Icons.Default.Close, contentDescription = "Clear", tint = AlertMuted, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = AlertSoftSand,
                                    unfocusedContainerColor = AlertSoftSand,
                                    unfocusedBorderColor = AlertBorder
                                )
                            )
                        }

                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // Status Filter
                            Box {
                                FilterDropdownPill(
                                    label = statusLabel,
                                    onClick = { statusMenuExpanded = true }
                                )
                                DropdownMenu(expanded = statusMenuExpanded, onDismissRequest = { statusMenuExpanded = false }) {
                                    AlertCenterHelper.STATUS_FILTER_OPTIONS.forEach { (key, label) ->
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

                            // Category Filter
                            Box {
                                FilterDropdownPill(
                                    label = categoryLabel,
                                    onClick = { categoryMenuExpanded = true }
                                )
                                DropdownMenu(expanded = categoryMenuExpanded, onDismissRequest = { categoryMenuExpanded = false }) {
                                    AlertCenterHelper.CATEGORY_FILTER_OPTIONS.forEach { cat ->
                                        val label = if (cat == "all") "All Categories" else cat
                                        DropdownMenuItem(
                                            text = { Text(label, fontSize = 12.sp, fontWeight = if (categoryFilter == cat) FontWeight.Bold else FontWeight.Normal) },
                                            onClick = {
                                                categoryFilter = cat
                                                categoryMenuExpanded = false
                                            }
                                        )
                                    }
                                }
                            }

                            // Severity Filter
                            Box {
                                FilterDropdownPill(
                                    label = severityLabel,
                                    onClick = { severityMenuExpanded = true }
                                )
                                DropdownMenu(expanded = severityMenuExpanded, onDismissRequest = { severityMenuExpanded = false }) {
                                    AlertCenterHelper.SEVERITY_FILTER_OPTIONS.forEach { (key, label) ->
                                        DropdownMenuItem(
                                            text = { Text(label, fontSize = 12.sp, fontWeight = if (severityFilter == key) FontWeight.Bold else FontWeight.Normal) },
                                            onClick = {
                                                severityFilter = key
                                                severityMenuExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 5. Empty State / Alerts List
            if (filteredAlerts.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = SurfaceWhite,
                        border = BorderStroke(1.dp, AlertBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 34.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFFF3F4F6)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Outlined.Inventory2, contentDescription = null, tint = AlertMuted, modifier = Modifier.size(22.dp))
                            }
                            Text("No alerts matching criteria", fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = AlertInk)
                            Text(
                                text = if (statusFilter == "unresolved" && searchQuery.isBlank() && categoryFilter == "all" && severityFilter == "all") {
                                    "All systems operational! There are no unresolved issues or critical warnings at this time."
                                } else {
                                    "No alert documents recorded matching your active filters."
                                },
                                fontSize = 12.sp,
                                color = AlertMuted,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                items(filteredAlerts, key = { it.id }) { alert ->
                    val isSelected = selectedAlertIds.contains(alert.id)
                    AlertCenterCard(
                        alert = alert,
                        isSelected = isSelected,
                        onToggleSelect = {
                            selectedAlertIds = if (isSelected) selectedAlertIds - alert.id else selectedAlertIds + alert.id
                        },
                        onViewEntity = {
                            if (alert.relatedEntityPath.isNotBlank()) onNavigateEntity(alert.relatedEntityPath)
                        },
                        onAssign = { assignDialogAlert = alert },
                        onToggleResolved = { onToggleResolved(alert, !alert.resolved) },
                        onDelete = { deleteTargetAlert = alert }
                    )
                }
            }
        }
    }

    // Assign Alert Dialog
    assignDialogAlert?.let { target ->
        AlertAssignDialog(
            alert = target,
            staffList = staffList,
            onDismiss = { assignDialogAlert = null },
            onSave = { staffId, staffName ->
                onAssignAlertStaff(target, staffId, staffName)
                assignDialogAlert = null
            }
        )
    }

    // Single Delete Dialog
    deleteTargetAlert?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTargetAlert = null },
            title = { Text("Delete Alert", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = AlertInk) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Are you sure you want to permanently delete this operational alert from Firestore? This action cannot be undone.",
                        fontSize = 12.sp,
                        color = AlertMuted
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFFFAF8F4),
                        border = BorderStroke(1.dp, Color(0xFFE5E0D9))
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(target.title, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = AlertInk)
                            Text(target.message, fontSize = 11.5.sp, color = AlertInk)
                            Text("Source: ${target.source}", fontSize = 10.5.sp, color = AlertMuted)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteAlert(target.id)
                        selectedAlertIds = selectedAlertIds - target.id
                        deleteTargetAlert = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AlertRed)
                ) {
                    Text("Delete Alert", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTargetAlert = null }) {
                    Text("Cancel", color = AlertMuted)
                }
            }
        )
    }

    // Bulk Delete Dialog
    if (showBulkDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showBulkDeleteDialog = false },
            title = { Text("Delete ${selectedAlertIds.size} Selected Alerts", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = AlertInk) },
            text = {
                Text(
                    "You are about to permanently delete ${selectedAlertIds.size} selected alerts from your restaurant database in atomic batches.",
                    fontSize = 12.5.sp,
                    color = AlertMuted
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteAlertsBatch(selectedAlertIds.toList())
                        selectedAlertIds = emptySet()
                        showBulkDeleteDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AlertRed)
                ) {
                    Text("Delete ${selectedAlertIds.size} Alerts", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBulkDeleteDialog = false }) {
                    Text("Cancel", color = AlertMuted)
                }
            }
        )
    }

    // Purge & Clean Modal
    if (showPurgeDialog) {
        Dialog(
            onDismissRequest = { showPurgeDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = SurfaceWhite,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Alerts Maintenance & Cleanup", fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = AlertInk)
                        IconButton(onClick = { showPurgeDialog = false }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = AlertMuted)
                        }
                    }

                    Text(
                        "Quickly clean up bulk or obsolete alerts to keep your restaurant's notification feed relevant and fast.",
                        fontSize = 11.5.sp,
                        color = AlertMuted
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFFFAF8F4))
                            .border(1.dp, Color(0xFFE5E0D9), RoundedCornerShape(14.dp))
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        MiniPurgeStat("TOTAL", "${metrics.totalLogged}", AlertInk)
                        MiniPurgeStat("UNREAD", "${metrics.unreadAlerts}", AlertCoral)
                        MiniPurgeStat("RESOLVED", "${metrics.resolvedCount}", AlertGreen)
                        MiniPurgeStat("EXPIRY", "${metrics.expiryCount}", Color(0xFFB45309))
                    }

                    PurgeActionRow(
                        title = "Purge Automated Expiry Warnings",
                        desc = "Deletes all background expiry alerts.",
                        btnLabel = "Purge (${metrics.expiryCount})",
                        btnBg = Color(0xFFFEF3C7),
                        btnFg = Color(0xFF92400E),
                        enabled = metrics.expiryCount > 0,
                        onClick = {
                            onPurgeAlerts("expiry")
                            showPurgeDialog = false
                        }
                    )
                    PurgeActionRow(
                        title = "Clear Resolved Alerts",
                        desc = "Deletes alerts already marked as resolved.",
                        btnLabel = "Clear (${metrics.resolvedCount})",
                        btnBg = AlertGreenBg,
                        btnFg = AlertGreen,
                        enabled = metrics.resolvedCount > 0,
                        onClick = {
                            onPurgeAlerts("resolved")
                            showPurgeDialog = false
                        }
                    )
                    val readCount = (metrics.totalLogged - metrics.unreadAlerts).coerceAtLeast(0)
                    PurgeActionRow(
                        title = "Clear All Read Alerts",
                        desc = "Deletes alerts already opened or marked as read.",
                        btnLabel = "Clear ($readCount)",
                        btnBg = Color(0xFFEFF6FF),
                        btnFg = Color(0xFF1D4ED8),
                        enabled = readCount > 0,
                        onClick = {
                            onPurgeAlerts("read")
                            showPurgeDialog = false
                        }
                    )
                    PurgeActionRow(
                        title = "Delete ALL Alerts (Reset Log)",
                        desc = "Permanently deletes every single alert document.",
                        btnLabel = "Delete All (${metrics.totalLogged})",
                        btnBg = AlertRed,
                        btnFg = Color.White,
                        enabled = metrics.totalLogged > 0,
                        onClick = {
                            showPurgeDialog = false
                            showConfirmResetAllDialog = true
                        }
                    )
                }
            }
        }
    }

    if (showConfirmResetAllDialog) {
        AlertDialog(
            onDismissRequest = { showConfirmResetAllDialog = false },
            title = { Text("Delete ALL Alerts?", fontWeight = FontWeight.Bold, color = AlertInk) },
            text = { Text("Are you absolutely sure you want to delete ALL ${metrics.totalLogged} alerts? This cannot be undone.", fontSize = 12.5.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        onPurgeAlerts("all")
                        selectedAlertIds = emptySet()
                        showConfirmResetAllDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AlertRed)
                ) {
                    Text("Delete All", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmResetAllDialog = false }) { Text("Cancel", color = AlertMuted) }
            }
        )
    }
}

@Composable
private fun AlertKpiCard(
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
        border = BorderStroke(1.dp, AlertBorder),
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
                Text(label, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, color = AlertMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(value, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = valueColor)
            }
        }
    }
}

@Composable
private fun FilterDropdownPill(label: String, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = AlertSoftSand,
        border = BorderStroke(1.dp, AlertBorder),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(label, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = AlertInk)
            Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = AlertMuted, modifier = Modifier.size(15.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AlertCenterCard(
    alert: AlertRecord,
    isSelected: Boolean,
    onToggleSelect: () -> Unit,
    onViewEntity: () -> Unit,
    onAssign: () -> Unit,
    onToggleResolved: () -> Unit,
    onDelete: () -> Unit
) {
    val sevLower = alert.severity.lowercase()
    val (catIcon, iconTint) = when (alert.category) {
        "Inventory" -> Icons.Outlined.Inventory2 to Color(0xFFD97706)
        "Finance" -> Icons.Default.CurrencyRupee to AlertGreen
        "Customers" -> Icons.Outlined.PeopleOutline to AlertCoral
        "Staff" -> Icons.Outlined.HowToReg to Color(0xFF2563EB)
        "Critical" -> Icons.Outlined.GppMaybe to AlertRed
        else -> Icons.Outlined.MonitorHeart to AlertForest
    }
    val (sevBg, sevBorder) = when (sevLower) {
        "critical" -> AlertRed.copy(alpha = 0.14f) to AlertRed.copy(alpha = 0.30f)
        "warning" -> Color(0xFFF59E0B).copy(alpha = 0.14f) to Color(0xFFF59E0B).copy(alpha = 0.30f)
        else -> AlertForest.copy(alpha = 0.10f) to AlertForest.copy(alpha = 0.22f)
    }

    val cardBg = when {
        isSelected -> AlertWarmBg
        else -> SurfaceWhite
    }
    val cardBorder = when {
        isSelected -> AlertCoral
        !alert.read -> AlertCoral.copy(alpha = 0.45f)
        else -> AlertBorder
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cardBg,
        border = BorderStroke(1.dp, cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onToggleSelect() },
                    colors = CheckboxDefaults.colors(checkedColor = AlertCoral),
                    modifier = Modifier.size(22.dp).padding(top = 4.dp)
                )

                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(sevBg)
                        .border(1.dp, sevBorder, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(catIcon, contentDescription = null, tint = iconTint, modifier = Modifier.size(18.dp))
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(alert.title, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = AlertInk)
                        Surface(color = sevBg, shape = RoundedCornerShape(10.dp)) {
                            Text(
                                alert.category,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = when (sevLower) {
                                    "critical" -> AlertRed
                                    "warning" -> Color(0xFFB45309)
                                    else -> AlertMuted
                                },
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                        if (!alert.read) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .align(Alignment.CenterVertically)
                                    .clip(CircleShape)
                                    .background(AlertCoral)
                            )
                        }
                    }

                    Text(alert.message, fontSize = 12.sp, color = AlertInk)
                    val dateLabel = remember(alert.createdAt) { formatAlertTimestamp(alert.createdAt) }
                    Text(
                        text = buildString {
                            append("Source: ${alert.source}")
                            if (dateLabel.isNotBlank()) append(" · $dateLabel")
                        },
                        fontSize = 10.5.sp,
                        color = AlertMuted
                    )
                }
            }

            // Middle Info Strip: Assigned To + Status
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(AlertSoftSand)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("ASSIGNED TO", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = AlertMuted)
                    Text(alert.assignedToName.ifBlank { "Unassigned" }, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AlertInk)
                }
                Surface(
                    color = if (alert.resolved) AlertGreenBg else Color(0xFFFEF3C7),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (alert.resolved) AlertGreenBorder else Color(0xFFFDE68A))
                ) {
                    Text(
                        if (alert.resolved) "Resolved" else "Pending",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (alert.resolved) AlertGreen else Color(0xFF92400E),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            // Actions Row
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (alert.relatedEntityPath.isNotBlank()) {
                        OutlinedButton(
                            onClick = onViewEntity,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, AlertBorder),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text("View Entity", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AlertForest)
                            Spacer(modifier = Modifier.width(3.dp))
                            Icon(Icons.AutoMirrored.Outlined.Launch, contentDescription = null, tint = AlertForest, modifier = Modifier.size(13.dp))
                        }
                    }

                    TextButton(onClick = onAssign, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)) {
                        Text("Assign", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AlertMuted)
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = onToggleResolved,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (alert.resolved) AlertBorder else AlertGreen,
                            contentColor = if (alert.resolved) AlertMuted else Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (alert.resolved) "Reopen" else "Resolve", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }

                    IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete alert", tint = AlertMuted, modifier = Modifier.size(17.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun AlertAssignDialog(
    alert: AlertRecord,
    staffList: List<StaffRecord>,
    onDismiss: () -> Unit,
    onSave: (String?, String?) -> Unit
) {
    var selectedId by remember(alert.id) { mutableStateOf(alert.assignedTo) }
    var selectedName by remember(alert.id) { mutableStateOf(alert.assignedToName) }
    var dropdownOpen by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Assign Alert Responsibility", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = AlertInk) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Delegate this alert to a manager or staff member for resolution and operational follow-up.",
                    fontSize = 11.5.sp,
                    color = AlertMuted
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = AlertSoftSand,
                    border = BorderStroke(1.dp, AlertBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(alert.title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AlertInk)
                        Text(alert.message, fontSize = 11.sp, color = AlertMuted)
                    }
                }

                if (staffList.isNotEmpty()) {
                    Box {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = SurfaceWhite,
                            border = BorderStroke(1.dp, AlertBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { dropdownOpen = true }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    selectedName.ifBlank { "-- Unassigned --" },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AlertInk
                                )
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = AlertMuted)
                            }
                        }
                        DropdownMenu(expanded = dropdownOpen, onDismissRequest = { dropdownOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("-- Unassigned --", fontSize = 12.sp) },
                                onClick = {
                                    selectedId = ""
                                    selectedName = ""
                                    dropdownOpen = false
                                }
                            )
                            staffList.forEach { st ->
                                DropdownMenuItem(
                                    text = { Text("${st.name} (${st.role})", fontSize = 12.sp) },
                                    onClick = {
                                        selectedId = st.id
                                        selectedName = st.name
                                        dropdownOpen = false
                                    }
                                )
                            }
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = selectedName,
                        onValueChange = { selectedName = it },
                        label = { Text("Assignee Name", fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(selectedId.ifBlank { null }, selectedName.trim().ifBlank { null })
                },
                colors = ButtonDefaults.buttonColors(containerColor = AlertForest)
            ) {
                Text("Confirm Assignment", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = AlertMuted) }
        }
    )
}

@Composable
private fun MiniPurgeStat(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = AlertMuted)
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.Black, color = color)
    }
}

@Composable
private fun PurgeActionRow(
    title: String,
    desc: String,
    btnLabel: String,
    btnBg: Color,
    btnFg: Color,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SurfaceWhite,
        border = BorderStroke(1.dp, Color(0xFFE5E0D9)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AlertInk)
                Text(desc, fontSize = 10.5.sp, color = AlertMuted)
            }
            Button(
                onClick = onClick,
                enabled = enabled,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = btnBg, contentColor = btnFg),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(btnLabel, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

private fun formatAlertTimestamp(rawIso: String): String {
    if (rawIso.isBlank()) return ""
    return try {
        val parsed = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.parse(rawIso.take(19)) ?: return rawIso.take(16)
        SimpleDateFormat("MMM d, h:mm a", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("Asia/Kolkata")
        }.format(parsed)
    } catch (_: Exception) {
        rawIso.take(16)
    }
}
