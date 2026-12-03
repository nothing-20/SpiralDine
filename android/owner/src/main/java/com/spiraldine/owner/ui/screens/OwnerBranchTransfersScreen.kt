package com.spiraldine.owner.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.spiraldine.owner.data.model.BranchRecord
import com.spiraldine.owner.data.model.BranchTransferRecord
import com.spiraldine.owner.data.model.BranchTransfersHelper
import com.spiraldine.owner.data.model.InventoryIngredientRecord
import com.spiraldine.owner.data.model.RestaurantDetailRecord
import com.spiraldine.owner.theme.*
import com.spiraldine.owner.ui.components.OwnerCard
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

private val TrfForest = Color(0xFF12352D)
private val TrfCoral = Color(0xFFC9533B)
private val TrfGreen = Color(0xFF16845B)
private val TrfGreenBg = Color(0xFFEAF7EE)
private val TrfInk = Color(0xFF17202A)
private val TrfMuted = Color(0xFF6B7280)
private val TrfBorder = Color(0xFFE5E7EB)
private val TrfSand = Color(0xFFF8F6F2)
private val TrfAmber = Color(0xFFD97706)
private val TrfBlue = Color(0xFF2563EB)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OwnerBranchTransfersScreen(
    transfers: List<BranchTransferRecord>,
    branches: List<BranchRecord>,
    restaurants: List<RestaurantDetailRecord> = emptyList(),
    ingredients: List<InventoryIngredientRecord> = emptyList(),
    onBack: () -> Unit,
    onCreateTransfer: (BranchTransferRecord) -> Unit,
    onUpdateStatus: (String, String) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("all") }
    var branchFilter by remember { mutableStateOf("all") }

    var statusMenuExpanded by remember { mutableStateOf(false) }
    var branchMenuExpanded by remember { mutableStateOf(false) }
    var showCreateDialog by remember { mutableStateOf(false) }

    // Unified list of restaurants + sub-branches for Source/Dest selection
    val locations = remember(restaurants, branches) {
        val map = LinkedHashMap<String, String>()
        restaurants.forEach { r ->
            if (r.id.isNotBlank()) map[r.id] = r.name.ifBlank { r.id }
        }
        branches.forEach { b ->
            if (b.id.isNotBlank()) map.putIfAbsent(b.id, b.name.ifBlank { b.id })
        }
        map.entries.map { it.key to it.value }
    }

    val metrics = remember(transfers) { BranchTransfersHelper.computeSummary(transfers) }
    val filteredTransfers = remember(transfers, searchQuery, statusFilter, branchFilter) {
        BranchTransfersHelper.filter(transfers, searchQuery, statusFilter, branchFilter)
    }

    val statusLabel = BranchTransfersHelper.STATUS_FILTER_OPTIONS.firstOrNull {
        it.first.equals(statusFilter, true)
    }?.second ?: "All Statuses"

    val branchLabel = if (branchFilter == "all") {
        "All Branches"
    } else {
        locations.firstOrNull { it.first == branchFilter }?.second ?: branchFilter
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Branch Inventory Transfers", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = TrfInk)
                        Text("${metrics.totalTransfers} transfer records", fontSize = 11.sp, color = TrfMuted)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TrfInk)
                    }
                },
                actions = {
                    Button(
                        onClick = { showCreateDialog = true },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = TrfCoral),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.padding(end = 10.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(3.dp))
                        Text("New Transfer", fontSize = 11.sp, fontWeight = FontWeight.Bold)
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
                                .background(TrfForest),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.SwapHoriz, contentDescription = null, tint = TrfCoral, modifier = Modifier.size(22.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Branch Inventory Transfers", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = TrfInk)
                            Text(
                                "Controlled inter-restaurant inventory transfer lifecycle: request, approve, dispatch, and receive stock.",
                                fontSize = 11.sp,
                                color = TrfMuted
                            )
                        }
                    }
                }
            }

            // 2. 4 KPI Cards (2x2 mobile grid matching Web)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TransferKpiCard(
                            label = "TOTAL TRANSFERS",
                            value = "${metrics.totalTransfers}",
                            valueColor = TrfInk,
                            icon = Icons.Default.SwapHoriz,
                            iconTint = TrfForest,
                            iconBg = TrfForest.copy(alpha = 0.10f),
                            modifier = Modifier.weight(1f)
                        )
                        TransferKpiCard(
                            label = "PENDING APPROVAL",
                            value = "${metrics.pendingApproval}",
                            valueColor = TrfAmber,
                            icon = Icons.Outlined.Schedule,
                            iconTint = TrfAmber,
                            iconBg = TrfAmber.copy(alpha = 0.12f),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TransferKpiCard(
                            label = "IN TRANSIT",
                            value = "${metrics.inTransit}",
                            valueColor = TrfBlue,
                            icon = Icons.Outlined.LocalShipping,
                            iconTint = TrfBlue,
                            iconBg = TrfBlue.copy(alpha = 0.10f),
                            modifier = Modifier.weight(1f)
                        )
                        TransferKpiCard(
                            label = "COMPLETED",
                            value = "${metrics.completed}",
                            valueColor = TrfGreen,
                            icon = Icons.Outlined.CheckCircle,
                            iconTint = TrfGreen,
                            iconBg = TrfGreen.copy(alpha = 0.10f),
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
                    border = BorderStroke(1.dp, TrfBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search items, branches, transfer ID...", fontSize = 12.sp) },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TrfMuted, modifier = Modifier.size(18.dp)) },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Default.Close, contentDescription = "Clear", tint = TrfMuted, modifier = Modifier.size(16.dp))
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = TrfSand,
                                unfocusedContainerColor = TrfSand,
                                unfocusedBorderColor = TrfBorder
                            )
                        )

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(modifier = Modifier.weight(1f)) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = TrfSand,
                                    border = BorderStroke(1.dp, TrfBorder),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { statusMenuExpanded = true }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(statusLabel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TrfInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = TrfMuted, modifier = Modifier.size(16.dp))
                                    }
                                }
                                DropdownMenu(expanded = statusMenuExpanded, onDismissRequest = { statusMenuExpanded = false }) {
                                    BranchTransfersHelper.STATUS_FILTER_OPTIONS.forEach { (key, label) ->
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

                            if (locations.size > 1) {
                                Box(modifier = Modifier.weight(1f)) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = TrfSand,
                                        border = BorderStroke(1.dp, TrfBorder),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { branchMenuExpanded = true }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(branchLabel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TrfInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = TrfMuted, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                    DropdownMenu(expanded = branchMenuExpanded, onDismissRequest = { branchMenuExpanded = false }) {
                                        DropdownMenuItem(
                                            text = { Text("All Branches", fontSize = 12.sp) },
                                            onClick = { branchFilter = "all"; branchMenuExpanded = false }
                                        )
                                        locations.forEach { (id, name) ->
                                            DropdownMenuItem(
                                                text = { Text(name, fontSize = 12.sp) },
                                                onClick = { branchFilter = id; branchMenuExpanded = false }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4. Empty State / Transfers List
            if (filteredTransfers.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = SurfaceWhite,
                        border = BorderStroke(1.dp, TrfBorder),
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
                                Icon(Icons.Outlined.Inventory2, contentDescription = null, tint = TrfMuted, modifier = Modifier.size(22.dp))
                            }
                            Text("No branch transfers found", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TrfInk)
                            Text(
                                text = if (searchQuery.isNotBlank()) "No transfer records match your active search."
                                else "No inter-restaurant inventory transfers requested yet.",
                                fontSize = 12.sp,
                                color = TrfMuted,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Button(
                                onClick = { showCreateDialog = true },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = TrfCoral),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                            ) {
                                Text("Create Branch Transfer", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            } else {
                items(filteredTransfers, key = { it.id }) { transfer ->
                    TransferCard(
                        transfer = transfer,
                        onUpdateStatus = onUpdateStatus
                    )
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateBranchTransferDialog(
            locations = locations,
            ingredients = ingredients,
            onDismiss = { showCreateDialog = false },
            onSubmit = { transfer ->
                onCreateTransfer(transfer)
                showCreateDialog = false
            }
        )
    }
}

@Composable
private fun TransferKpiCard(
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
        border = BorderStroke(1.dp, TrfBorder),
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
                Text(label, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, color = TrfMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(value, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = valueColor)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TransferCard(
    transfer: BranchTransferRecord,
    onUpdateStatus: (String, String) -> Unit
) {
    val qtyDisplay = if (transfer.quantity == transfer.quantity.toInt().toDouble()) {
        transfer.quantity.toInt().toString()
    } else {
        transfer.quantity.toString()
    }

    val statusLower = transfer.status.lowercase()
    val (statusLabel, badgeBg, badgeFg) = when (statusLower) {
        "requested" -> Triple("Requested", WarningAmberLight, TrfAmber)
        "approved" -> Triple("Approved", InfoBlueLight, TrfBlue)
        "dispatched" -> Triple("In Transit / Dispatched", WarningAmberLight, TrfAmber)
        "received", "completed" -> Triple("Completed", TrfGreenBg, TrfGreen)
        "rejected" -> Triple("Rejected", ErrorRedLight, ErrorRed)
        else -> Triple(transfer.status, TrfSand, TrfMuted)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = SurfaceWhite,
        border = BorderStroke(1.dp, TrfBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(TrfForest),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Inventory2, contentDescription = null, tint = TrfCoral, modifier = Modifier.size(20.dp))
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            "$qtyDisplay ${transfer.unit} · ${transfer.itemName}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = TrfInk
                        )
                        Surface(color = badgeBg, shape = RoundedCornerShape(10.dp)) {
                            Text(
                                statusLabel,
                                color = badgeFg,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(transfer.sourceRestaurantName, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = TrfForest)
                        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = TrfCoral, modifier = Modifier.size(14.dp))
                        Text(transfer.destRestaurantName, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = TrfInk)
                    }

                    if (transfer.notes.isNotBlank()) {
                        Text(
                            "\"${transfer.notes}\"",
                            fontSize = 11.sp,
                            color = TrfMuted,
                            fontStyle = FontStyle.Italic
                        )
                    }
                }
            }

            // Metadata strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(TrfSand)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("REQUESTED BY", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = TrfMuted)
                    Text(transfer.requesterName, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = TrfInk)
                }
                if (transfer.approverName.isNotBlank()) {
                    Column {
                        Text("APPROVED BY", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = TrfMuted)
                        Text(transfer.approverName, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = TrfGreen)
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("DATE", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = TrfMuted)
                    Text(formatTransferDate(transfer.createdAt), fontSize = 11.5.sp, color = TrfMuted)
                }
            }

            // Lifecycle Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                when (statusLower) {
                    "requested" -> {
                        TextButton(onClick = { onUpdateStatus(transfer.id, "Rejected") }) {
                            Text("Reject", color = ErrorRed, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Button(
                            onClick = { onUpdateStatus(transfer.id, "Approved") },
                            colors = ButtonDefaults.buttonColors(containerColor = TrfGreen),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Approve", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    "approved" -> {
                        Button(
                            onClick = { onUpdateStatus(transfer.id, "Dispatched") },
                            colors = ButtonDefaults.buttonColors(containerColor = TrfBlue),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Outlined.LocalShipping, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Dispatch Stock", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    "dispatched" -> {
                        Button(
                            onClick = { onUpdateStatus(transfer.id, "Completed") },
                            colors = ButtonDefaults.buttonColors(containerColor = TrfForest),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Mark Received", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    "completed", "received" -> {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = TrfGreen, modifier = Modifier.size(15.dp))
                            Text("Completed", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TrfGreen)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CreateBranchTransferDialog(
    locations: List<Pair<String, String>>,
    ingredients: List<InventoryIngredientRecord>,
    onDismiss: () -> Unit,
    onSubmit: (BranchTransferRecord) -> Unit
) {
    var sourceId by remember { mutableStateOf(locations.firstOrNull()?.first ?: "") }
    var sourceCustomName by remember { mutableStateOf(locations.firstOrNull()?.second ?: "Main Branch") }
    var destId by remember { mutableStateOf(locations.getOrNull(1)?.first ?: "") }
    var destCustomName by remember { mutableStateOf(locations.getOrNull(1)?.second ?: "") }

    val firstIng = ingredients.firstOrNull()
    var selectedItemId by remember { mutableStateOf(firstIng?.id ?: "") }
    var itemName by remember { mutableStateOf(firstIng?.name ?: "") }
    var unit by remember { mutableStateOf(firstIng?.unit ?: "kg") }
    var qtyText by remember { mutableStateOf("10") }
    var notes by remember { mutableStateOf("") }

    var sourceMenuOpen by remember { mutableStateOf(false) }
    var destMenuOpen by remember { mutableStateOf(false) }
    var itemMenuOpen by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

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
                .heightIn(max = 640.dp)
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Create Branch Inventory Transfer", fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = TrfInk)
                    IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = TrfMuted)
                    }
                }
                HorizontalDivider(color = TrfBorder)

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
                            border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.35f))
                        ) {
                            Text(errorMsg.orEmpty(), fontSize = 11.5.sp, color = ErrorRed, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(10.dp))
                        }
                    }

                    // Source & Destination Selectors
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(modifier = Modifier.weight(1f)) {
                            if (locations.isNotEmpty()) {
                                Box {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = SurfaceWhite,
                                        border = BorderStroke(1.dp, TrfBorder),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { sourceMenuOpen = true }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("Source *", fontSize = 9.5.sp, color = TrfMuted)
                                                Text(
                                                    locations.firstOrNull { it.first == sourceId }?.second ?: "-- Select Source --",
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = TrfInk,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = TrfMuted, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                    DropdownMenu(expanded = sourceMenuOpen, onDismissRequest = { sourceMenuOpen = false }) {
                                        locations.forEach { (id, name) ->
                                            DropdownMenuItem(
                                                text = { Text(name, fontSize = 12.sp) },
                                                onClick = {
                                                    sourceId = id
                                                    sourceCustomName = name
                                                    sourceMenuOpen = false
                                                }
                                            )
                                        }
                                    }
                                }
                            } else {
                                OutlinedTextField(
                                    value = sourceCustomName,
                                    onValueChange = { sourceCustomName = it },
                                    label = { Text("Source Branch *", fontSize = 11.sp) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(10.dp)
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            if (locations.size > 1) {
                                Box {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = SurfaceWhite,
                                        border = BorderStroke(1.dp, TrfBorder),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { destMenuOpen = true }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("Destination *", fontSize = 9.5.sp, color = TrfMuted)
                                                Text(
                                                    locations.firstOrNull { it.first == destId }?.second ?: "-- Select Dest --",
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = TrfInk,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = TrfMuted, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                    DropdownMenu(expanded = destMenuOpen, onDismissRequest = { destMenuOpen = false }) {
                                        locations.forEach { (id, name) ->
                                            DropdownMenuItem(
                                                text = { Text(name, fontSize = 12.sp) },
                                                onClick = {
                                                    destId = id
                                                    destCustomName = name
                                                    destMenuOpen = false
                                                }
                                            )
                                        }
                                    }
                                }
                            } else {
                                OutlinedTextField(
                                    value = destCustomName,
                                    onValueChange = { destCustomName = it },
                                    label = { Text("Destination Branch *", fontSize = 11.sp) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(10.dp)
                                )
                            }
                        }
                    }

                    // Inventory Item selector (dropdown + manual input)
                    if (ingredients.isNotEmpty()) {
                        Box {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = SurfaceWhite,
                                border = BorderStroke(1.dp, TrfBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { itemMenuOpen = true }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Inventory Item *", fontSize = 9.5.sp, color = TrfMuted)
                                        Text(
                                            itemName.ifBlank { "-- Select Inventory Item --" },
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = TrfInk,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = TrfMuted)
                                }
                            }
                            DropdownMenu(expanded = itemMenuOpen, onDismissRequest = { itemMenuOpen = false }) {
                                ingredients.forEach { ing ->
                                    DropdownMenuItem(
                                        text = { Text("${ing.name} (${ing.currentStock.toInt()} ${ing.unit} available)", fontSize = 12.sp) },
                                        onClick = {
                                            selectedItemId = ing.id
                                            itemName = ing.name
                                            unit = ing.unit.ifBlank { "kg" }
                                            itemMenuOpen = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = itemName,
                        onValueChange = {
                            itemName = it
                            if (ingredients.none { ing -> ing.name == it }) selectedItemId = ""
                        },
                        label = { Text("Item Name *", fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = qtyText,
                            onValueChange = { qtyText = it },
                            label = { Text("Quantity (${unit}) *", fontSize = 11.5.sp) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        )
                        OutlinedTextField(
                            value = unit,
                            onValueChange = { unit = it },
                            label = { Text("Unit", fontSize = 11.5.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(0.8f),
                            shape = RoundedCornerShape(10.dp)
                        )
                    }

                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Transfer Notes / Reason", fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    )
                }

                HorizontalDivider(color = TrfBorder)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    OutlinedButton(onClick = onDismiss, shape = RoundedCornerShape(10.dp)) {
                        Text("Cancel", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TrfInk)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val qty = qtyText.toDoubleOrNull() ?: 0.0
                            val resolvedSrcName = locations.firstOrNull { it.first == sourceId }?.second ?: sourceCustomName.trim()
                            val resolvedDestId = if (locations.size > 1) destId else destCustomName.trim().lowercase().replace(" ", "-")
                            val resolvedDestName = if (locations.size > 1) {
                                locations.firstOrNull { it.first == destId }?.second.orEmpty()
                            } else {
                                destCustomName.trim()
                            }

                            when {
                                resolvedSrcName.isBlank() || resolvedDestName.isBlank() ->
                                    errorMsg = "Please specify both Source and Destination branches"
                                (locations.size > 1 && sourceId == destId) || resolvedSrcName.equals(resolvedDestName, true) ->
                                    errorMsg = "Source and Destination restaurants must be different"
                                itemName.isBlank() ->
                                    errorMsg = "Please select or enter an inventory item"
                                qty <= 0.0 ->
                                    errorMsg = "Transfer quantity must be greater than 0"
                                else -> onSubmit(
                                    BranchTransferRecord(
                                        sourceRestaurantId = sourceId.ifBlank { "main" },
                                        sourceRestaurantName = resolvedSrcName,
                                        destRestaurantId = resolvedDestId.ifBlank { "branch-2" },
                                        destRestaurantName = resolvedDestName,
                                        itemId = selectedItemId,
                                        itemName = itemName.trim(),
                                        quantity = qty,
                                        unit = unit.trim().ifBlank { "kg" },
                                        status = "Requested",
                                        notes = notes.trim()
                                    )
                                )
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = TrfCoral)
                    ) {
                        Text("Submit Request", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

private fun formatTransferDate(rawIso: String): String {
    if (rawIso.isBlank()) return "-"
    return try {
        val parsed = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.parse(rawIso.take(19)) ?: return rawIso.take(10)
        SimpleDateFormat("M/d/yyyy", Locale.US).format(parsed)
    } catch (_: Exception) {
        rawIso.take(10)
    }
}
