package com.spiraldine.owner.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.owner.data.model.FeedbackIntelligenceHelper
import com.spiraldine.owner.data.model.FeedbackRecord
import com.spiraldine.owner.data.model.StaffRecord
import com.spiraldine.owner.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OwnerFeedbackScreen(
    feedbacks: List<FeedbackRecord>,
    staff: List<StaffRecord> = emptyList(),
    onBack: () -> Unit,
    onUpdateStatus: (String, String, String, String, String) -> Unit,
    onDeleteFeedback: ((String) -> Unit)? = null,
    onPurgeTestFeedback: (() -> Unit)? = null
) {
    var searchQuery by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("all") }
    var categoryFilter by remember { mutableStateOf("all") }
    var ratingFilter by remember { mutableStateOf("all") }

    var statusMenuOpen by remember { mutableStateOf(false) }
    var categoryMenuOpen by remember { mutableStateOf(false) }
    var ratingMenuOpen by remember { mutableStateOf(false) }

    var selectedFeedbackForAction by remember { mutableStateOf<FeedbackRecord?>(null) }
    var deleteTargetFeedback by remember { mutableStateOf<FeedbackRecord?>(null) }
    var showPurgeConfirm by remember { mutableStateOf(false) }

    val kpis = remember(feedbacks) {
        FeedbackIntelligenceHelper.computeKpis(feedbacks)
    }
    val filteredList = remember(feedbacks, searchQuery, statusFilter, categoryFilter, ratingFilter) {
        FeedbackIntelligenceHelper.filter(
            feedbacks = feedbacks,
            searchQuery = searchQuery,
            statusFilter = statusFilter,
            categoryFilter = categoryFilter,
            ratingFilter = ratingFilter
        )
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
                                imageVector = Icons.Default.Forum,
                                contentDescription = null,
                                tint = Color(0xFFB33E26),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "Customer Feedback & Complaints",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.5.sp,
                                color = Color(0xFF17202A),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Reviews, complaint resolution & CSAT.",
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
                actions = {
                    if (feedbacks.isNotEmpty() && onPurgeTestFeedback != null) {
                        OutlinedButton(
                            onClick = { showPurgeConfirm = true },
                            border = BorderStroke(1.dp, Color(0xFFFECACA)),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.padding(end = 8.dp)
                        ) {
                            Icon(Icons.Default.DeleteSweep, contentDescription = null, tint = Color(0xFFDC2626), modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(3.dp))
                            Text("Purge Test", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFFB91C1C))
                        }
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
            // 2x2 KPI Snapshot Cards (Matches Web)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FeedbackKpiCard(
                            modifier = Modifier.weight(1f),
                            title = "Total Reviews",
                            value = kpis.totalReviews.toString(),
                            icon = Icons.Default.Forum,
                            iconTint = Color(0xFF12352D),
                            iconBg = Color(0x1A12352D),
                            valueColor = Color(0xFF17202A)
                        )
                        FeedbackKpiCard(
                            modifier = Modifier.weight(1f),
                            title = "CSAT Score",
                            value = "${kpis.csatPercent}%",
                            icon = Icons.Default.ThumbUp,
                            iconTint = Color(0xFF16845B),
                            iconBg = Color(0x1A16845B),
                            valueColor = Color(0xFF16845B)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FeedbackKpiCard(
                            modifier = Modifier.weight(1f),
                            title = "Complaints",
                            value = kpis.complaintsCount.toString(),
                            icon = Icons.Default.WarningAmber,
                            iconTint = Color(0xFFDC2626),
                            iconBg = Color(0x1AEF4444),
                            valueColor = Color(0xFFDC2626)
                        )
                        FeedbackKpiCard(
                            modifier = Modifier.weight(1f),
                            title = "Resolved Issues",
                            value = kpis.resolvedCount.toString(),
                            icon = Icons.Default.CheckCircle,
                            iconTint = Color(0xFF16845B),
                            iconBg = Color(0x1A12352D),
                            valueColor = Color(0xFF17202A)
                        )
                    }
                }
            }

            // Search & 3 Dropdown Filters Card (Matches Web)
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
                            placeholder = { Text("Search by diner, order #, table, notes...", fontSize = 12.sp, color = TextMuted) },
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
                                        Icon(Icons.Default.Clear, contentDescription = "Clear", tint = TextSecondary, modifier = Modifier.size(16.dp))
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

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            // Status Dropdown
                            Box(modifier = Modifier.weight(1f)) {
                                val label = if (statusFilter == "all") "All Statuses" else statusFilter
                                FilterPillDropdownButton(label = label, onClick = { statusMenuOpen = true })
                                DropdownMenu(expanded = statusMenuOpen, onDismissRequest = { statusMenuOpen = false }) {
                                    listOf(
                                        "all" to "All Statuses",
                                        "New" to "New",
                                        "Assigned" to "Assigned",
                                        "In Progress" to "In Progress",
                                        "Resolved" to "Resolved",
                                        "Published" to "Published"
                                    ).forEach { (id, txt) ->
                                        DropdownMenuItem(
                                            text = { Text(txt, fontSize = 12.5.sp) },
                                            onClick = { statusFilter = id; statusMenuOpen = false }
                                        )
                                    }
                                }
                            }

                            // Category Dropdown
                            Box(modifier = Modifier.weight(1f)) {
                                val label = if (categoryFilter == "all") "All Categories" else categoryFilter
                                FilterPillDropdownButton(label = label, onClick = { categoryMenuOpen = true })
                                DropdownMenu(expanded = categoryMenuOpen, onDismissRequest = { categoryMenuOpen = false }) {
                                    listOf(
                                        "all" to "All Categories",
                                        "Food" to "Food Quality",
                                        "Service" to "Service",
                                        "Cleanliness" to "Cleanliness",
                                        "Ambience" to "Ambience",
                                        "Waiting Time" to "Waiting Time",
                                        "Other" to "Other"
                                    ).forEach { (id, txt) ->
                                        DropdownMenuItem(
                                            text = { Text(txt, fontSize = 12.5.sp) },
                                            onClick = { categoryFilter = id; categoryMenuOpen = false }
                                        )
                                    }
                                }
                            }

                            // Rating Dropdown
                            Box(modifier = Modifier.weight(1f)) {
                                val label = when (ratingFilter) {
                                    "positive" -> "Positive"
                                    "complaint" -> "Complaints"
                                    else -> "All Ratings"
                                }
                                FilterPillDropdownButton(label = label, onClick = { ratingMenuOpen = true })
                                DropdownMenu(expanded = ratingMenuOpen, onDismissRequest = { ratingMenuOpen = false }) {
                                    listOf(
                                        "all" to "All Ratings",
                                        "positive" to "Positive / Commendations",
                                        "complaint" to "Complaints / Issues"
                                    ).forEach { (id, txt) ->
                                        DropdownMenuItem(
                                            text = { Text(txt, fontSize = 12.5.sp) },
                                            onClick = { ratingFilter = id; ratingMenuOpen = false }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Feedback List
            if (filteredList.isEmpty()) {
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
                            Icon(Icons.Default.Forum, contentDescription = null, tint = TextMuted, modifier = Modifier.size(36.dp))
                            Text("No customer feedback found", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary)
                            Text(
                                text = "Customer satisfaction ratings, feedback, and complaints will appear here in real-time.",
                                fontSize = 12.sp,
                                color = TextSecondary
                            )
                        }
                    }
                }
            } else {
                items(filteredList, key = { it.id }) { item ->
                    FeedbackWebStyleCard(
                        feedback = item,
                        onResolveClick = { selectedFeedbackForAction = item },
                        onDeleteClick = if (onDeleteFeedback != null) { { deleteTargetFeedback = item } } else null
                    )
                }
            }
        }
    }

    // ── MODAL 1: Feedback & Complaint Resolution Modal ──
    if (selectedFeedbackForAction != null) {
        val fb = selectedFeedbackForAction!!
        var actionStatus by remember(fb.id) { mutableStateOf(fb.status.ifBlank { "New" }) }
        var assignedStaffId by remember(fb.id) { mutableStateOf(fb.assignedTo) }
        var assignedStaffName by remember(fb.id) { mutableStateOf(fb.assignedToName) }
        var internalNote by remember(fb.id) { mutableStateOf("") }
        var staffDropdownOpen by remember { mutableStateOf(false) }

        val isComplaint = fb.isComplaint || fb.rating.equals("Poor", true) || fb.rating.equals("Complaint", true)

        AlertDialog(
            onDismissRequest = { selectedFeedbackForAction = null },
            containerColor = SurfaceWhite,
            title = {
                Text(
                    text = "Feedback & Complaint Resolution",
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = Color(0xFF17202A)
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Summary Banner
                    Surface(
                        color = if (isComplaint) Color(0xFFFEF2F2) else Color(0xFFF8F6F2),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, if (isComplaint) Color(0xFFFECACA) else Color(0xFFE5E0D9)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Surface(
                                        color = if (isComplaint) Color(0xFFFEE2E2) else Color(0xFFE5E0D9),
                                        shape = RoundedCornerShape(999.dp)
                                    ) {
                                        Text(
                                            text = "CATEGORY: ${fb.category.uppercase()}",
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isComplaint) Color(0xFF991B1B) else Color(0xFF334155),
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(fb.customerName, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color(0xFF17202A))
                                    Text(
                                        text = "Order #${fb.orderId.ifBlank { "Direct" }} • Table ${fb.tableNumber.ifBlank { "Walk-in" }} • ${FeedbackIntelligenceHelper.formatShortDate(fb.submittedAt)}",
                                        fontSize = 10.5.sp,
                                        color = TextSecondary
                                    )
                                }
                                Surface(
                                    color = if (isComplaint) Color(0xFFFEE2E2) else Color(0xFFE6F6EE),
                                    shape = RoundedCornerShape(999.dp)
                                ) {
                                    Text(
                                        text = fb.rating,
                                        color = if (isComplaint) Color(0xFFDC2626) else Color(0xFF16845B),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }

                            Surface(
                                color = SurfaceWhite,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, Color(0xFFE5E0D9)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "\"${fb.notes.ifBlank { "No additional comments provided." }}\"",
                                    fontSize = 12.sp,
                                    fontStyle = FontStyle.Italic,
                                    color = Color(0xFF17202A),
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }

                    // Status Chips
                    Text("Update Status", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFF17202A))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("New", "Assigned", "In Progress", "Resolved").forEach { st ->
                            val selected = actionStatus.equals(st, ignoreCase = true)
                            Surface(
                                onClick = { actionStatus = st },
                                shape = RoundedCornerShape(8.dp),
                                color = if (selected) Color(0xFF12352D) else Color(0xFFF8F6F2),
                                border = if (selected) null else BorderStroke(1.dp, Color(0xFFE5E7EB))
                            ) {
                                Text(
                                    text = st,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected) Color.White else TextSecondary
                                )
                            }
                        }
                    }

                    // Staff Assignee Dropdown
                    Text("Assign to Staff / Manager", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFF17202A))
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Surface(
                            onClick = { staffDropdownOpen = true },
                            shape = RoundedCornerShape(10.dp),
                            color = SurfaceWhite,
                            border = BorderStroke(1.dp, Color(0xFFE5E7EB)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = assignedStaffName.ifBlank { "-- Unassigned --" },
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = TextPrimary
                                )
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(16.dp))
                            }
                        }
                        DropdownMenu(expanded = staffDropdownOpen, onDismissRequest = { staffDropdownOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("-- Unassigned --", fontSize = 12.5.sp) },
                                onClick = {
                                    assignedStaffId = ""
                                    assignedStaffName = ""
                                    staffDropdownOpen = false
                                }
                            )
                            staff.filter { it.active }.forEach { emp ->
                                DropdownMenuItem(
                                    text = { Text("${emp.name} (${emp.role})", fontSize = 12.5.sp) },
                                    onClick = {
                                        assignedStaffId = emp.id
                                        assignedStaffName = emp.name
                                        staffDropdownOpen = false
                                    }
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = internalNote,
                        onValueChange = { internalNote = it },
                        label = { Text("Add Internal Resolution Note") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    )

                    // Resolution History Trail
                    Text("RESOLUTION & AUDIT HISTORY", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    Surface(
                        color = Color(0xFFF8F6F2),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, Color(0xFFE5E7EB)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (fb.resolutionHistory.isEmpty()) {
                                Text("No resolution updates logged yet.", fontSize = 11.sp, color = TextSecondary)
                            } else {
                                fb.resolutionHistory.forEach { entry ->
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(entry.action, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF17202A))
                                        Text(
                                            "By: ${entry.by} • ${FeedbackIntelligenceHelper.formatShortDate(entry.timestamp)}",
                                            fontSize = 10.sp,
                                            color = TextSecondary
                                        )
                                        if (entry.notes.isNotBlank()) {
                                            Text("\"${entry.notes}\"", fontSize = 10.5.sp, fontStyle = FontStyle.Italic, color = Color(0xFF17202A))
                                        }
                                    }
                                    HorizontalDivider(color = Color(0xFFE5E7EB))
                                }
                            }
                        }
                    }

                    if (onDeleteFeedback != null) {
                        TextButton(
                            onClick = {
                                deleteTargetFeedback = fb
                                selectedFeedbackForAction = null
                            },
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                        ) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = Color(0xFFDC2626), modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Delete Feedback", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFFB91C1C))
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateStatus(fb.id, actionStatus, assignedStaffName.trim(), internalNote.trim(), assignedStaffId.trim())
                        selectedFeedbackForAction = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB33E26))
                ) {
                    Text("Save Resolution")
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedFeedbackForAction = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // ── MODAL 2: Delete Single Feedback Confirmation ──
    if (deleteTargetFeedback != null) {
        val target = deleteTargetFeedback!!
        AlertDialog(
            onDismissRequest = { deleteTargetFeedback = null },
            containerColor = SurfaceWhite,
            title = { Text("Delete Feedback Record?", fontWeight = FontWeight.Bold, fontSize = 15.sp) },
            text = {
                Text(
                    "Permanently delete this feedback entry for Order #${target.orderId.ifBlank { "Direct" }} from Firestore? This cannot be undone.",
                    fontSize = 12.5.sp,
                    color = TextPrimary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteFeedback?.invoke(target.id)
                        deleteTargetFeedback = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed)
                ) {
                    Text("Delete Feedback")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTargetFeedback = null }) { Text("Cancel") }
            }
        )
    }

    // ── MODAL 3: Purge All Test Feedback Confirmation ──
    if (showPurgeConfirm) {
        AlertDialog(
            onDismissRequest = { showPurgeConfirm = false },
            containerColor = SurfaceWhite,
            title = { Text("Purge All Test Feedback?", fontWeight = FontWeight.Bold, fontSize = 15.sp) },
            text = {
                Text(
                    "This removes testing and duplicate feedback records from Firestore while keeping genuine diner reviews intact.",
                    fontSize = 12.5.sp,
                    color = TextPrimary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onPurgeTestFeedback?.invoke()
                        showPurgeConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed)
                ) {
                    Text("Purge Test Feedback")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPurgeConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun FeedbackKpiCard(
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
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = valueColor
                )
            }
        }
    }
}

@Composable
private fun FilterPillDropdownButton(label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = Color(0xFFF8F6F2),
        border = BorderStroke(1.dp, Color(0xFFE5E7EB)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF17202A),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
private fun FeedbackWebStyleCard(
    feedback: FeedbackRecord,
    onResolveClick: () -> Unit,
    onDeleteClick: (() -> Unit)?
) {
    val isComplaint = feedback.isComplaint || feedback.rating.equals("Poor", true) || feedback.rating.equals("Complaint", true)
    val (statusBg, statusFg) = when (feedback.status.lowercase()) {
        "resolved" -> Pair(Color(0xFFE6F6EE), Color(0xFF16845B))
        "in progress" -> Pair(Color(0xFFDBEAFE), Color(0xFF2563EB))
        "assigned" -> Pair(Color(0xFFFEF3C7), Color(0xFFB45309))
        else -> Pair(Color(0xFFFEE2E2), Color(0xFFDC2626))
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = SurfaceWhite,
        border = BorderStroke(1.dp, Color(0xFFE5E7EB))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Top Row: Star / Alert Box + Customer Name + Rating Badge + Notes + Category/Table/Order chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Surface(
                    color = if (isComplaint) Color(0xFFFEF2F2) else Color(0xFFFFF8F2),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (isComplaint) Color(0xFFFECACA) else Color(0xFFF5CBC4)),
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isComplaint) Icons.Default.WarningAmber else Icons.Default.Star,
                            contentDescription = null,
                            tint = if (isComplaint) Color(0xFFDC2626) else Color(0xFFF59E0B),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = feedback.customerName,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            color = Color(0xFF17202A),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Surface(
                            color = if (isComplaint) Color(0xFFFEE2E2) else Color(0xFFE6F6EE),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = feedback.rating,
                                color = if (isComplaint) Color(0xFFDC2626) else Color(0xFF16845B),
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Text(
                        text = "\"${feedback.notes.ifBlank { "No additional comments provided." }}\"",
                        fontSize = 12.sp,
                        color = Color(0xFF17202A),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            color = Color(0xFFF8F6F2),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, Color(0xFFE5E7EB))
                        ) {
                            Text(
                                text = "Category: ${feedback.category.ifBlank { "General" }}",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF17202A),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        if (feedback.tableNumber.isNotBlank()) {
                            Text("Table ${feedback.tableNumber}", fontSize = 10.5.sp, color = TextSecondary)
                        }
                        if (feedback.orderId.isNotBlank()) {
                            Text(
                                text = "Order #${feedback.orderId}",
                                fontSize = 10.sp,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Middle Status & Assignment Strip
            Surface(
                color = Color(0xFFF8F6F2),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, Color(0xFFE5E7EB)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("RESOLUTION STATUS", fontSize = 8.5.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                        Surface(color = statusBg, shape = RoundedCornerShape(999.dp)) {
                            Text(
                                text = feedback.status.ifBlank { "New" },
                                color = statusFg,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("ASSIGNED STAFF", fontSize = 8.5.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = feedback.assignedToName.ifBlank { "Unassigned" },
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF17202A),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Column(horizontalAlignment = Alignment.End) {
                        Text("SUBMITTED", fontSize = 8.5.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = FeedbackIntelligenceHelper.formatShortDate(feedback.submittedAt),
                            fontSize = 11.sp,
                            color = TextSecondary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            // Bottom Action Row: Resolve / Details > + Delete icon
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onResolveClick,
                    border = BorderStroke(1.dp, Color(0xFFE5E7EB)),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text("Resolve / Details", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFF17202A))
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(Icons.Default.ChevronRight, contentDescription = null, tint = Color(0xFF17202A), modifier = Modifier.size(16.dp))
                }

                if (onDeleteClick != null) {
                    Spacer(modifier = Modifier.width(6.dp))
                    IconButton(onClick = onDeleteClick, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "Delete feedback", tint = Color(0xFF94A3B8), modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}
