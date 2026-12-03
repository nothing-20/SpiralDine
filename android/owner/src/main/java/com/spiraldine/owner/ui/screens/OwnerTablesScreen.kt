package com.spiraldine.owner.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.spiraldine.owner.data.model.FloorPlanElementRecord
import com.spiraldine.owner.data.model.FloorPlanLayoutRecord
import com.spiraldine.owner.data.model.FloorRecord
import com.spiraldine.owner.data.model.OrderRecord
import com.spiraldine.owner.data.model.SectionRecord
import com.spiraldine.owner.data.model.TableRecord
import com.spiraldine.owner.data.util.RevenueCalculator
import com.spiraldine.owner.theme.*
import com.spiraldine.owner.ui.components.OwnerCard
import com.spiraldine.owner.ui.components.OwnerStatusBadge
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OwnerTablesScreen(
    tables: List<TableRecord>,
    floors: List<FloorRecord> = emptyList(),
    sections: List<SectionRecord> = emptyList(),
    floorPlans: Map<String, FloorPlanLayoutRecord> = emptyMap(),
    orders: List<OrderRecord> = emptyList(),
    onBack: () -> Unit,
    onSaveTable: (TableRecord) -> Unit = {},
    onDeleteTable: (String) -> Unit = {},
    onToggleStatus: (String, String) -> Unit = { _, _ -> },
    onReleaseTable: (String, String) -> Unit = { _, _ -> },
    onSettleOrder: (String, String) -> Unit = { _, _ -> },
    onUpdatePosition: (String, Double, Double) -> Unit = { _, _, _ -> },
    onSaveFloor: (String, Int) -> Unit = { _, _ -> },
    onDeleteFloor: (String) -> Unit = {},
    onSaveSection: (String, String) -> Unit = { _, _ -> },
    onDeleteSection: (String) -> Unit = {},
    onAddTable: (String, Int) -> Unit = { _, _ -> }
) {
    var viewMode by remember { mutableStateOf("visual") } // "visual" (Interactive Floor Plan) or "list" (Table Grid View)
    var isRearranging by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedFloor by remember { mutableStateOf("All") }
    var selectedSection by remember { mutableStateOf("All") }
    var selectedStatus by remember { mutableStateOf("All") }
    var minCapacityFilter by remember { mutableIntStateOf(0) }

    // Dialog states
    var showAddEditDialog by remember { mutableStateOf(false) }
    var editingTable by remember { mutableStateOf<TableRecord?>(null) }
    var operatingTable by remember { mutableStateOf<TableRecord?>(null) }
    var tableToDelete by remember { mutableStateOf<TableRecord?>(null) }
    var selectedQrTable by remember { mutableStateOf<TableRecord?>(null) }
    var showFloorManagerDialog by remember { mutableStateOf(false) }

    // Status metrics
    val totalCount = tables.size
    val availableCount = tables.count { it.status.equals("AVAILABLE", ignoreCase = true) }
    val occupiedCount = tables.count { it.status.equals("OCCUPIED", ignoreCase = true) }
    val reservedCount = tables.count { it.status.equals("RESERVED", ignoreCase = true) }
    val cleaningCount = tables.count { it.status.equals("CLEANING", ignoreCase = true) }

    // Active orders keyed by lowercase table number
    val activeOrdersByTable = remember(orders) {
        orders.filter { ord ->
            val st = ord.status.uppercase()
            val pay = ord.paymentStatus.lowercase()
            st != "CANCELLED" && st != "REFUNDED" && st != "COMPLETED" && pay != "paid" && ord.tableNumber.isNotBlank()
        }.associateBy { it.tableNumber.trim().lowercase() }
    }

    // All distinct floors (merge Firestore layout floors + any floor assigned directly on tables)
    val allFloorNames = remember(floors, tables) {
        val merged = linkedMapOf<String, String>()
        floors.forEach { fl -> merged[fl.name.trim().lowercase()] = fl.name.trim() }
        tables.forEach { tbl ->
            val fl = tbl.floor.trim()
            if (fl.isNotBlank() && !merged.containsKey(fl.lowercase())) {
                merged[fl.lowercase()] = fl
            }
        }
        merged.values.toList()
    }

    val allSectionNames = remember(sections, tables) {
        val merged = linkedSetOf<String>()
        sections.forEach { s -> if (s.name.isNotBlank()) merged.add(s.name.trim()) }
        tables.forEach { t -> if (t.section.isNotBlank()) merged.add(t.section.trim()) }
        merged.toList()
    }

    // Resolve floor plan matching selectedFloor (or first available floor)
    val activeFloorKey = remember(selectedFloor, allFloorNames) {
        val raw = if (selectedFloor != "All") selectedFloor else allFloorNames.firstOrNull() ?: "first floor"
        raw.trim().lowercase().replace(Regex("[^a-z0-9_-]"), "_")
    }
    val activeFloorPlan = floorPlans[activeFloorKey]

    val filteredTables = remember(tables, searchQuery, selectedFloor, selectedSection, selectedStatus, minCapacityFilter) {
        tables.filter { table ->
            val matchesSearch = searchQuery.isBlank() ||
                table.tableNumber.contains(searchQuery, ignoreCase = true) ||
                table.tableName.contains(searchQuery, ignoreCase = true) ||
                table.section.contains(searchQuery, ignoreCase = true)
            val matchesFloor = selectedFloor == "All" || table.floor.equals(selectedFloor, ignoreCase = true)
            val matchesSection = selectedSection == "All" || table.section.equals(selectedSection, ignoreCase = true)
            val matchesStatus = selectedStatus == "All" || table.status.equals(selectedStatus, ignoreCase = true)
            val matchesCap = minCapacityFilter <= 0 || table.capacity >= minCapacityFilter
            matchesSearch && matchesFloor && matchesSection && matchesStatus && matchesCap
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Restaurant Seating", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
                            Surface(color = SuccessGreenLight, shape = RoundedCornerShape(10.dp)) {
                                Text(
                                    "● LIVE",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = ForestGreen,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text("$availableCount free of $totalCount tables", fontSize = 11.sp, color = TextSecondary)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                    }
                },
                actions = {
                    IconButton(onClick = { showFloorManagerDialog = true }) {
                        Icon(Icons.Default.Layers, contentDescription = "Manage Floors", tint = TextPrimary)
                    }
                    IconButton(onClick = {
                        editingTable = null
                        showAddEditDialog = true
                    }) {
                        Icon(Icons.Default.Add, contentDescription = "Add Seating Table", tint = TerracottaOrange)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SurfaceWhite)
            )
        },
        containerColor = BackgroundLight
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .then(if (viewMode == "visual") Modifier.verticalScroll(rememberScrollState()) else Modifier)
        ) {
            // 1. Web-Parity Header Buttons Strip (Manage Floors + Add Seating Table)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { showFloorManagerDialog = true },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Default.Layers, contentDescription = null, modifier = Modifier.size(14.dp), tint = TextPrimary)
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("Manage Floors", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                }
                Button(
                    onClick = {
                        editingTable = null
                        showAddEditDialog = true
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = TerracottaOrange),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add Seating Table", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }

            // 2. 5 Status KPI Cards (matching Web screenshot 2-column mobile grid)
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusKpiChip("Total Tables", totalCount, TextPrimary, selectedStatus == "All") { selectedStatus = "All" }
                StatusKpiChip("Available", availableCount, ForestGreen, selectedStatus == "AVAILABLE") {
                    selectedStatus = if (selectedStatus == "AVAILABLE") "All" else "AVAILABLE"
                }
                StatusKpiChip("Occupied", occupiedCount, TerracottaOrange, selectedStatus == "OCCUPIED") {
                    selectedStatus = if (selectedStatus == "OCCUPIED") "All" else "OCCUPIED"
                }
                StatusKpiChip("Reserved", reservedCount, WarningYellow, selectedStatus == "RESERVED") {
                    selectedStatus = if (selectedStatus == "RESERVED") "All" else "RESERVED"
                }
                StatusKpiChip("Cleaning", cleaningCount, InfoBlue, selectedStatus == "CLEANING") {
                    selectedStatus = if (selectedStatus == "CLEANING") "All" else "CLEANING"
                }
            }

            // 3. View Switcher Segmented Bar (Interactive Floor Plan vs Table Grid View)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = SurfaceWhite,
                border = BorderStroke(1.dp, DividerStroke),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Row(modifier = Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    val visualActive = viewMode == "visual"
                    Surface(
                        onClick = { viewMode = "visual" },
                        shape = RoundedCornerShape(8.dp),
                        color = if (visualActive) Color(0xFF12352D) else Color.Transparent,
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.Dashboard,
                                contentDescription = null,
                                tint = if (visualActive) Color.White else TextSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                "Interactive Floor Plan",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (visualActive) Color.White else TextPrimary
                            )
                        }
                    }
                    Surface(
                        onClick = { viewMode = "list" },
                        shape = RoundedCornerShape(8.dp),
                        color = if (!visualActive) Color(0xFF12352D) else Color.Transparent,
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.GridView,
                                contentDescription = null,
                                tint = if (!visualActive) Color.White else TextSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                "Table Grid View",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (!visualActive) Color.White else TextPrimary
                            )
                        }
                    }
                }
            }

            // 4. Search & Capacity/Section Filter Row
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search table, section...", fontSize = 12.sp) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear", modifier = Modifier.size(16.dp))
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = SurfaceWhite,
                    unfocusedContainerColor = SurfaceWhite,
                    focusedBorderColor = TerracottaOrange,
                    unfocusedBorderColor = DividerStroke
                ),
                singleLine = true
            )

            // Capacity & Section Filter Chips
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf(0 to "Any Capacity", 2 to "2+ Seats", 4 to "4+ Seats", 6 to "6+ Seats").forEach { (cap, label) ->
                    FilterChip(
                        selected = minCapacityFilter == cap,
                        onClick = { minCapacityFilter = cap },
                        label = { Text(label, fontSize = 10.5.sp) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = CreamBeige, selectedLabelColor = TextPrimary)
                    )
                }
                if (allSectionNames.size > 1) {
                    FilterChip(
                        selected = selectedSection == "All",
                        onClick = { selectedSection = "All" },
                        label = { Text("All Sections", fontSize = 10.5.sp) }
                    )
                    allSectionNames.forEach { secName ->
                        FilterChip(
                            selected = selectedSection.equals(secName, true),
                            onClick = { selectedSection = secName },
                            label = { Text(secName, fontSize = 10.5.sp) }
                        )
                    }
                }
            }

            // 5. Floor Tabs with Table Counts (matching `first floor (4)`, `second floor (0)`)
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val allSelected = selectedFloor == "All"
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (allSelected) Color(0xFF12352D) else SurfaceWhite,
                    border = BorderStroke(1.dp, if (allSelected) Color(0xFF12352D) else DividerStroke),
                    modifier = Modifier.clickable { selectedFloor = "All" }
                ) {
                    Text(
                        "All Floors (${tables.size})",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (allSelected) Color.White else TextPrimary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
                allFloorNames.forEach { flName ->
                    val flCount = tables.count { it.floor.equals(flName, ignoreCase = true) }
                    val isSel = selectedFloor.equals(flName, ignoreCase = true)
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSel) Color(0xFF12352D) else SurfaceWhite,
                        border = BorderStroke(1.dp, if (isSel) Color(0xFF12352D) else DividerStroke),
                        modifier = Modifier.clickable { selectedFloor = flName }
                    ) {
                        Text(
                            "$flName ($flCount)",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isSel) Color.White else TextPrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // 6. Main View Area
            if (viewMode == "visual") {
                VisualFloorMapView(
                    tables = filteredTables,
                    floorPlan = activeFloorPlan,
                    activeOrdersByTable = activeOrdersByTable,
                    isRearranging = isRearranging,
                    onToggleRearrange = { isRearranging = !isRearranging },
                    onTableClick = { table ->
                        operatingTable = table
                    },
                    onTablePositionChanged = { id, x, y ->
                        onUpdatePosition(id, x, y)
                    }
                )
                Spacer(modifier = Modifier.height(20.dp))
            } else {
                ListCatalogView(
                    tables = filteredTables,
                    orders = orders,
                    onEdit = { table ->
                        editingTable = table
                        showAddEditDialog = true
                    },
                    onDelete = { table ->
                        tableToDelete = table
                    },
                    onViewQr = { table ->
                        selectedQrTable = table
                    },
                    onToggleStatus = onToggleStatus,
                    onReleaseTable = onReleaseTable
                )
            }
        }
    }

    // Table Operations Modal (when clicking any table in Operational Floor Plan mode)
    if (operatingTable != null) {
        val tbl = operatingTable!!
        val matchedOrder = activeOrdersByTable[tbl.tableNumber.trim().lowercase()]
        TableOperationsModal(
            table = tbl,
            activeOrder = matchedOrder,
            onDismiss = { operatingTable = null },
            onSetStatus = { newStatus ->
                onReleaseTable(tbl.id, newStatus)
                operatingTable = null
            },
            onSettleOrder = { ordId, method ->
                onSettleOrder(ordId, method)
                onReleaseTable(tbl.id, "AVAILABLE")
                operatingTable = null
            },
            onViewQr = {
                selectedQrTable = tbl
                operatingTable = null
            },
            onEditTable = {
                editingTable = tbl
                showAddEditDialog = true
                operatingTable = null
            }
        )
    }

    // Add / Edit Table Dialog
    if (showAddEditDialog) {
        AddEditTableDialog(
            table = editingTable,
            floors = floors,
            sections = sections,
            onDismiss = { showAddEditDialog = false },
            onSave = { updated ->
                onSaveTable(updated)
                onAddTable(updated.tableNumber, updated.capacity)
                showAddEditDialog = false
            }
        )
    }

    // Delete Table Confirmation Dialog
    if (tableToDelete != null) {
        AlertDialog(
            onDismissRequest = { tableToDelete = null },
            title = { Text("Delete Table ${tableToDelete?.tableNumber}?", fontWeight = FontWeight.Bold, fontSize = 15.sp) },
            text = { Text("Are you sure you want to remove this table? Any active orders or seating references will be unassigned.", fontSize = 13.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        tableToDelete?.id?.let { onDeleteTable(it) }
                        tableToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
                ) {
                    Text("Delete", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { tableToDelete = null }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    // QR Code Modal
    if (selectedQrTable != null) {
        TableQrDialog(
            table = selectedQrTable!!,
            onDismiss = { selectedQrTable = null }
        )
    }

    // Floor & Section Management Dialog
    if (showFloorManagerDialog) {
        FloorSectionManagerDialog(
            tables = tables,
            floors = floors,
            sections = sections,
            onDismiss = { showFloorManagerDialog = false },
            onSaveFloor = onSaveFloor,
            onDeleteFloor = onDeleteFloor,
            onSaveSection = onSaveSection,
            onDeleteSection = onDeleteSection
        )
    }
}

@Composable
fun StatusKpiChip(label: String, count: Int, color: Color, isSelected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (isSelected) color.copy(alpha = 0.15f) else SurfaceWhite,
        border = androidx.compose.foundation.BorderStroke(1.dp, if (isSelected) color else DividerStroke)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Text(label, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
            Text(
                count.toString(),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = if (isSelected) color else TextSecondary
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VisualFloorMapView(
    tables: List<TableRecord>,
    floorPlan: FloorPlanLayoutRecord? = null,
    activeOrdersByTable: Map<String, OrderRecord> = emptyMap(),
    isRearranging: Boolean = false,
    onToggleRearrange: () -> Unit = {},
    onTableClick: (TableRecord) -> Unit,
    onTablePositionChanged: (String, Double, Double) -> Unit
) {
    var zoomScale by remember { mutableFloatStateOf(0.85f) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Operational Floor Plan Header Card (matches Web banner above canvas)
        OwnerCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF12352D),
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Place, contentDescription = null, tint = TerracottaOrange, modifier = Modifier.size(18.dp))
                        }
                    }
                    Column {
                        Text("Operational Floor Plan", fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
                        Text(
                            if (isRearranging) "Drag any table to reposition its floor layout."
                            else "Interactive realtime view. Click any dining table for orders & bills.",
                            fontSize = 10.5.sp,
                            color = TextSecondary
                        )
                    }
                }
                Spacer(modifier = Modifier.width(6.dp))
                OutlinedButton(
                    onClick = onToggleRearrange,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (isRearranging) TerracottaOrange else DividerStroke),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (isRearranging) TerracottaOrangeLight else SurfaceWhite
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(
                        if (isRearranging) Icons.Default.Check else Icons.Default.OpenWith,
                        contentDescription = null,
                        tint = if (isRearranging) TerracottaOrange else TextPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        if (isRearranging) "Done" else "Rearrange",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isRearranging) TerracottaOrange else TextPrimary
                    )
                }
            }
        }

        // Framed Graph-Paper Floor Canvas + Zoom Controls & Legend
        OwnerCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(380.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White)
                        .border(2.dp, Color(0xFF1F2937), RoundedCornerShape(14.dp))
                ) {
                    // Graph Paper Gridlines
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val step = 22.dp.toPx()
                        var x = 0f
                        while (x < size.width) {
                            drawLine(
                                color = Color(0xFFF1F5F9),
                                start = Offset(x, 0f),
                                end = Offset(x, size.height),
                                strokeWidth = 1f
                            )
                            x += step
                        }
                        var y = 0f
                        while (y < size.height) {
                            drawLine(
                                color = Color(0xFFF1F5F9),
                                start = Offset(0f, y),
                                end = Offset(size.width, y),
                                strokeWidth = 1f
                            )
                            y += step
                        }
                    }

                    if (tables.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("No tables on this floor yet", fontSize = 12.sp, color = TextSecondary)
                        }
                    } else {
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(
                                    scaleX = zoomScale,
                                    scaleY = zoomScale
                                )
                        ) {
                            val density = LocalDensity.current
                            val widthPx = constraints.maxWidth.toFloat()
                            val heightPx = constraints.maxHeight.toFloat()

                            // Render Entrance / Architectural elements from Web floorPlan (or default right-edge entrance)
                            val elementsToDraw = floorPlan?.elements?.ifEmpty {
                                listOf(
                                    FloorPlanElementRecord(
                                        id = "default-entrance",
                                        type = "entrance",
                                        label = "ENTRANCE",
                                        subLabel = "MAIN DOOR",
                                        xPct = 86.0,
                                        yPct = 24.0
                                    )
                                )
                            } ?: listOf(
                                FloorPlanElementRecord(
                                    id = "default-entrance",
                                    type = "entrance",
                                    label = "ENTRANCE",
                                    subLabel = "MAIN DOOR",
                                    xPct = 86.0,
                                    yPct = 24.0
                                )
                            )

                            elementsToDraw.forEach { el ->
                                val ex = ((el.xPct / 100.0) * widthPx).toFloat().coerceIn(0f, (widthPx - 48f).coerceAtLeast(0f))
                                val ey = ((el.yPct / 100.0) * heightPx).toFloat().coerceIn(0f, (heightPx - 64f).coerceAtLeast(0f))
                                Surface(
                                    modifier = Modifier
                                        .offset { IntOffset(ex.roundToInt(), ey.roundToInt()) },
                                    color = Color(0xFF1E293B),
                                    shape = RoundedCornerShape(8.dp),
                                    shadowElevation = 2.dp
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 10.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            el.label.uppercase(),
                                            fontSize = 8.sp,
                                            fontWeight = FontWeight.Black,
                                            color = Color.White,
                                            letterSpacing = 0.5.sp
                                        )
                                        if (el.subLabel.isNotBlank()) {
                                            Text(
                                                el.subLabel.uppercase(),
                                                fontSize = 6.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFFCBD5E1)
                                            )
                                        }
                                    }
                                }
                            }

                            tables.forEachIndexed { index, table ->
                                val isCircle = table.shape.equals("circle", true)
                                val isRect = table.shape.equals("rectangle", true)

                                // Outer bounding box accommodates chairs around the table
                                val outerW = if (isRect) 118.dp else 94.dp
                                val outerH = 94.dp
                                val outerWPx = with(density) { outerW.toPx() }
                                val outerHPx = with(density) { outerH.toPx() }

                                val maxPixelX = (widthPx - outerWPx).coerceAtLeast(0f)
                                val maxPixelY = (heightPx - outerHPx).coerceAtLeast(0f)

                                val fpPos = floorPlan?.tablePctPositions?.get(table.id)
                                val hasCustomPos = fpPos != null || table.positionX > 0.0 || table.positionY > 0.0
                                val targetPctX = fpPos?.first
                                    ?: if (hasCustomPos) table.positionX.coerceIn(0.0, 90.0)
                                    else ((index % 3) * 28.0 + 6.0).coerceIn(0.0, 82.0)
                                val targetPctY = fpPos?.second
                                    ?: if (hasCustomPos) table.positionY.coerceIn(0.0, 90.0)
                                    else ((index / 3) * 26.0 + 8.0).coerceIn(0.0, 82.0)

                                val initPixelX = if (widthPx > 0f) ((targetPctX / 100.0) * widthPx).toFloat().coerceIn(0f, maxPixelX) else 0f
                                val initPixelY = if (heightPx > 0f) ((targetPctY / 100.0) * heightPx).toFloat().coerceIn(0f, maxPixelY) else 0f

                                var offsetX by remember(table.id, targetPctX, targetPctY, widthPx, heightPx) {
                                    mutableFloatStateOf(initPixelX)
                                }
                                var offsetY by remember(table.id, targetPctX, targetPctY, widthPx, heightPx) {
                                    mutableFloatStateOf(initPixelY)
                                }

                                val (fillColor, borderColor, chairColor, labelColor, statusLabel) = when (table.status.uppercase()) {
                                    "OCCUPIED" -> FloorColorSet(Color(0xFFFFF5F2), Color(0xFFC9533B), Color(0xFF8C311E), Color(0xFF9B331D), "Occupied")
                                    "RESERVED" -> FloorColorSet(Color(0xFFFFFDF0), Color(0xFFD97706), Color(0xFFB45309), Color(0xFF92400E), "Reserved")
                                    "CLEANING" -> FloorColorSet(Color(0xFFF0F9FF), Color(0xFF0284C7), Color(0xFF0369A1), Color(0xFF075985), "Cleaning")
                                    else -> FloorColorSet(Color(0xFFF0FDF4), Color(0xFF16A34A), Color(0xFF15803D), Color(0xFF166534), "Available")
                                }
                                val liveOrder = activeOrdersByTable[table.tableNumber.trim().lowercase()]

                                Box(
                                    modifier = Modifier
                                        .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
                                        .size(width = outerW, height = outerH)
                                        .then(
                                            if (isRearranging) {
                                                Modifier.pointerInput(table.id, widthPx, heightPx) {
                                                    detectDragGestures(
                                                        onDragEnd = {
                                                            val finalPctX = if (widthPx > 0f) ((offsetX / widthPx) * 100.0).coerceIn(0.0, 90.0) else 0.0
                                                            val finalPctY = if (heightPx > 0f) ((offsetY / heightPx) * 100.0).coerceIn(0.0, 90.0) else 0.0
                                                            onTablePositionChanged(
                                                                table.id,
                                                                Math.round(finalPctX * 10.0) / 10.0,
                                                                Math.round(finalPctY * 10.0) / 10.0
                                                            )
                                                        }
                                                    ) { change, dragAmount ->
                                                        change.consume()
                                                        offsetX = (offsetX + dragAmount.x).coerceIn(0f, maxPixelX)
                                                        offsetY = (offsetY + dragAmount.y).coerceIn(0f, maxPixelY)
                                                    }
                                                }
                                            } else {
                                                Modifier.clickable { onTableClick(table) }
                                            }
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    // Realistic Perimeter Dining Chairs Canvas
                                    Canvas(modifier = Modifier.fillMaxSize()) {
                                        val cx = size.width / 2f
                                        val cy = size.height / 2f
                                        val tblW = if (isRect) 86.dp.toPx() else 62.dp.toPx()
                                        val tblH = 62.dp.toPx()
                                        val chW = 15.dp.toPx()
                                        val chH = 7.dp.toPx()
                                        val chGap = 4.dp.toPx()

                                        if (isCircle) {
                                            val count = table.capacity.coerceIn(2, 8)
                                            val radius = tblW / 2f + chGap + chH / 2f
                                            for (i in 0 until count) {
                                                val deg = i * (360f / count)
                                                val rad = Math.toRadians(deg.toDouble())
                                                val x = cx + (radius * cos(rad)).toFloat()
                                                val y = cy + (radius * sin(rad)).toFloat()
                                                rotate(degrees = deg + 90f, pivot = Offset(x, y)) {
                                                    drawRoundRect(
                                                        color = chairColor,
                                                        topLeft = Offset(x - chW / 2f, y - chH / 2f),
                                                        size = Size(chW, chH),
                                                        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                                                    )
                                                }
                                            }
                                        } else if (isRect) {
                                            // 2 Top + 2 Bottom + Left/Right end chairs when capacity >= 5/6
                                            listOf(-18.dp.toPx(), 18.dp.toPx()).forEach { dx ->
                                                drawRoundRect(
                                                    color = chairColor,
                                                    topLeft = Offset(cx + dx - chW / 2f, cy - tblH / 2f - chGap - chH),
                                                    size = Size(chW, chH),
                                                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                                                )
                                                drawRoundRect(
                                                    color = chairColor,
                                                    topLeft = Offset(cx + dx - chW / 2f, cy + tblH / 2f + chGap),
                                                    size = Size(chW, chH),
                                                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                                                )
                                            }
                                            if (table.capacity >= 5) {
                                                drawRoundRect(
                                                    color = chairColor,
                                                    topLeft = Offset(cx - tblW / 2f - chGap - chH, cy - chW / 2f),
                                                    size = Size(chH, chW),
                                                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                                                )
                                            }
                                            if (table.capacity >= 6) {
                                                drawRoundRect(
                                                    color = chairColor,
                                                    topLeft = Offset(cx + tblW / 2f + chGap, cy - chW / 2f),
                                                    size = Size(chH, chW),
                                                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                                                )
                                            }
                                        } else {
                                            // Square 4-side chairs
                                            drawRoundRect(
                                                color = chairColor,
                                                topLeft = Offset(cx - chW / 2f, cy - tblH / 2f - chGap - chH),
                                                size = Size(chW, chH),
                                                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                                            )
                                            drawRoundRect(
                                                color = chairColor,
                                                topLeft = Offset(cx - chW / 2f, cy + tblH / 2f + chGap),
                                                size = Size(chW, chH),
                                                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                                            )
                                            drawRoundRect(
                                                color = chairColor,
                                                topLeft = Offset(cx - tblW / 2f - chGap - chH, cy - chW / 2f),
                                                size = Size(chH, chW),
                                                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                                            )
                                            drawRoundRect(
                                                color = chairColor,
                                                topLeft = Offset(cx + tblW / 2f + chGap, cy - chW / 2f),
                                                size = Size(chH, chW),
                                                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                                            )
                                        }
                                    }

                                    // Table Surface Shape
                                    val tblShape = when {
                                        isCircle -> CircleShape
                                        isRect -> RoundedCornerShape(10.dp)
                                        else -> RoundedCornerShape(10.dp)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(width = if (isRect) 86.dp else 62.dp, height = 62.dp)
                                            .clip(tblShape)
                                            .background(fillColor)
                                            .border(2.dp, borderColor, tblShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center
                                        ) {
                                            Text("#${table.tableNumber}", fontWeight = FontWeight.Black, fontSize = 11.sp, color = TextPrimary)
                                            Text("${table.capacity} SEATS", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                                            Text(
                                                if (liveOrder != null) RevenueCalculator.formatPaise(liveOrder.total) else statusLabel,
                                                fontSize = 8.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = labelColor
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Canvas Legend & Zoom / Fit Controls Bar (matches Web bottom bar)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("LEGEND:", fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold, color = TextSecondary)
                        FloorLegendDot("Available", Color(0xFF16A34A))
                        FloorLegendDot("Occupied", Color(0xFFC9533B))
                        FloorLegendDot("Reserved", Color(0xFFD97706))
                        FloorLegendDot("Cleaning", Color(0xFF0284C7))
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = CreamBeige,
                            border = BorderStroke(1.dp, DividerStroke),
                            modifier = Modifier.clickable { zoomScale = (zoomScale - 0.1f).coerceAtLeast(0.55f) }
                        ) {
                            Icon(Icons.Default.ZoomOut, contentDescription = "Zoom Out", tint = TextPrimary, modifier = Modifier.padding(5.dp).size(14.dp))
                        }
                        Text("${(zoomScale * 100).roundToInt()}%", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = CreamBeige,
                            border = BorderStroke(1.dp, DividerStroke),
                            modifier = Modifier.clickable { zoomScale = (zoomScale + 0.1f).coerceAtMost(1.5f) }
                        ) {
                            Icon(Icons.Default.ZoomIn, contentDescription = "Zoom In", tint = TextPrimary, modifier = Modifier.padding(5.dp).size(14.dp))
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = CreamBeige,
                            border = BorderStroke(1.dp, DividerStroke),
                            modifier = Modifier.clickable { zoomScale = 0.85f }
                        ) {
                            Text("Fit", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = CreamBeige,
                            border = BorderStroke(1.dp, DividerStroke),
                            modifier = Modifier.clickable { zoomScale = 1.0f }
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = "Reset Zoom", tint = TextPrimary, modifier = Modifier.padding(5.dp).size(14.dp))
                        }
                    }
                }
            }
        }
    }
}

private data class FloorColorSet(
    val fill: Color,
    val border: Color,
    val chair: Color,
    val label: Color,
    val statusText: String
)

@Composable
private fun FloorLegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(color))
        Text(label, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TableOperationsModal(
    table: TableRecord,
    activeOrder: OrderRecord?,
    onDismiss: () -> Unit,
    onSetStatus: (String) -> Unit,
    onSettleOrder: (String, String) -> Unit,
    onViewQr: () -> Unit,
    onEditTable: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = SurfaceWhite,
            modifier = Modifier.fillMaxWidth().padding(8.dp)
        ) {
            Column(
                modifier = Modifier.padding(18.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(table.tableName.ifBlank { "Table #${table.tableNumber}" }, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
                        Text("${table.floor} • ${table.section} • ${table.capacity} Seats", fontSize = 11.5.sp, color = TextSecondary)
                    }
                    OwnerStatusBadge(status = table.status)
                }

                if (activeOrder != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = TerracottaOrangeLight.copy(alpha = 0.5f),
                        border = BorderStroke(1.dp, TerracottaOrange.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Active Order #${activeOrder.orderNumber.takeLast(8)}", fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
                                Text(RevenueCalculator.formatPaise(activeOrder.total), fontSize = 13.sp, fontWeight = FontWeight.Black, color = TerracottaOrange)
                            }
                            Text("Guest: ${activeOrder.customerName} • Status: ${activeOrder.status}", fontSize = 11.sp, color = TextSecondary)
                            activeOrder.items.take(4).forEach { itm ->
                                Text("• ${itm.quantity}x ${itm.name}", fontSize = 11.sp, color = TextPrimary)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                                Button(
                                    onClick = { onSettleOrder(activeOrder.id, "upi") },
                                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Settle UPI", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = { onSettleOrder(activeOrder.id, "cash") },
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Settle Cash", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                }
                            }
                        }
                    }
                } else {
                    Text("No active unpaid dine-in ticket on this table.", fontSize = 11.5.sp, color = TextSecondary)
                }

                Text("Quick Status Update", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("AVAILABLE", "OCCUPIED", "RESERVED", "CLEANING").forEach { st ->
                        FilterChip(
                            selected = table.status.equals(st, true),
                            onClick = { onSetStatus(st) },
                            label = { Text(st.lowercase().replaceFirstChar { it.uppercase() }, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = TerracottaOrange, selectedLabelColor = Color.White)
                        )
                    }
                }

                HorizontalDivider(color = DividerStroke)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    OutlinedButton(onClick = onViewQr, shape = RoundedCornerShape(8.dp)) {
                        Icon(Icons.Default.QrCode, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Table QR", fontSize = 11.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = onEditTable, shape = RoundedCornerShape(8.dp)) {
                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Edit Table", fontSize = 11.sp)
                        }
                        TextButton(onClick = onDismiss) { Text("Close", color = TextSecondary) }
                    }
                }
            }
        }
    }
}

@Composable
fun ListCatalogView(
    tables: List<TableRecord>,
    orders: List<OrderRecord> = emptyList(),
    onEdit: (TableRecord) -> Unit,
    onDelete: (TableRecord) -> Unit,
    onViewQr: (TableRecord) -> Unit,
    onToggleStatus: (String, String) -> Unit,
    onReleaseTable: (String, String) -> Unit = { _, _ -> }
) {
    val activeOrdersByTable = remember(orders) {
        orders.filter { ord ->
            val st = ord.status.uppercase()
            val pay = ord.paymentStatus.lowercase()
            st != "CANCELLED" && st != "REFUNDED" && st != "COMPLETED" && pay != "paid" && ord.tableNumber.isNotBlank()
        }.associateBy { it.tableNumber.trim().lowercase() }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(tables, key = { it.id }) { table ->
            val liveOrder = activeOrdersByTable[table.tableNumber.trim().lowercase()]
            OwnerCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(TerracottaOrangeLight),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "T${table.tableNumber}",
                                    fontWeight = FontWeight.Black,
                                    fontSize = 12.sp,
                                    color = TerracottaOrange
                                )
                            }
                            Column {
                                Text(
                                    table.tableName.ifBlank { "Table ${table.tableNumber}" },
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                )
                                Text(
                                    "${table.floor} • ${table.section} • ${table.capacity} Seats",
                                    fontSize = 11.sp,
                                    color = TextSecondary
                                )
                            }
                        }

                        Box(modifier = Modifier.clickable { onToggleStatus(table.id, table.status) }) {
                            OwnerStatusBadge(status = table.status)
                        }
                    }

                    if (liveOrder != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = TerracottaOrangeLight.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "Live Ticket #${liveOrder.orderNumber.takeLast(8)} • ${liveOrder.customerName}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary
                                    )
                                    Text(
                                        "${liveOrder.items.size} items • ${liveOrder.status}",
                                        fontSize = 10.sp,
                                        color = TextSecondary
                                    )
                                }
                                Text(
                                    RevenueCalculator.formatPaise(liveOrder.total),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Black,
                                    color = TerracottaOrange
                                )
                            }
                        }
                    }

                    if (table.notes.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Note: ${table.notes}", fontSize = 11.sp, color = TextSecondary)
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Divider(color = DividerStroke)
                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = { onViewQr(table) },
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Default.QrCode, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("QR", fontSize = 11.sp)
                            }

                            OutlinedButton(
                                onClick = { onEdit(table) },
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Edit", fontSize = 11.sp)
                            }

                            if (table.status.equals("OCCUPIED", true) || table.status.equals("CLEANING", true)) {
                                OutlinedButton(
                                    onClick = {
                                        val next = if (table.status.equals("OCCUPIED", true)) "CLEANING" else "AVAILABLE"
                                        onReleaseTable(table.id, next)
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        if (table.status.equals("OCCUPIED", true)) "Clean" else "Free",
                                        fontSize = 11.sp,
                                        color = ForestGreen,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        IconButton(onClick = { onDelete(table) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = DangerRed, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditTableDialog(
    table: TableRecord?,
    floors: List<FloorRecord>,
    sections: List<SectionRecord>,
    onDismiss: () -> Unit,
    onSave: (TableRecord) -> Unit
) {
    var tableNumber by remember { mutableStateOf(table?.tableNumber ?: "") }
    var tableName by remember { mutableStateOf(table?.tableName ?: "") }
    var capacity by remember { mutableStateOf(table?.capacity?.toString() ?: "4") }

    val floorOptions = if (floors.isNotEmpty()) floors.map { it.name } else listOf("Ground Floor", "First Floor", "Outdoor")
    var selectedFloor by remember { mutableStateOf(table?.floor ?: floorOptions.first()) }
    var floorExpanded by remember { mutableStateOf(false) }

    // Filter sections dynamically by current selected floor
    val currentFloorRec = floors.firstOrNull { it.name.equals(selectedFloor, ignoreCase = true) }
    val sectionOptions = if (currentFloorRec != null) {
        val filtered = sections.filter { it.floorId == currentFloorRec.id }.map { it.name }
        if (filtered.isNotEmpty()) filtered else listOf("Main Dining", "General")
    } else if (sections.isNotEmpty()) {
        sections.map { it.name }
    } else {
        listOf("Main Dining", "AC Hall", "Family Section", "Balcony")
    }

    var selectedSection by remember { mutableStateOf(table?.section ?: sectionOptions.first()) }
    var sectionExpanded by remember { mutableStateOf(false) }

    var selectedShape by remember { mutableStateOf(table?.shape ?: "square") }
    var notes by remember { mutableStateOf(table?.notes ?: "") }
    var status by remember { mutableStateOf(table?.status ?: "AVAILABLE") }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = SurfaceWhite,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    if (table == null) "Add Dining Table" else "Edit Table ${table.tableNumber}",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = TextPrimary
                )

                OutlinedTextField(
                    value = tableNumber,
                    onValueChange = { tableNumber = it },
                    label = { Text("Table Number / Code") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                OutlinedTextField(
                    value = tableName,
                    onValueChange = { tableName = it },
                    label = { Text("Table Name (e.g. Window 4)") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                OutlinedTextField(
                    value = capacity,
                    onValueChange = { capacity = it.filter { c -> c.isDigit() } },
                    label = { Text("Seating Capacity") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                // Dynamic Floor Dropdown
                ExposedDropdownMenuBox(
                    expanded = floorExpanded,
                    onExpandedChange = { floorExpanded = !floorExpanded },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = selectedFloor,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Floor") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = floorExpanded) },
                        modifier = Modifier
                            .menuAnchor()
                            .fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    )
                    ExposedDropdownMenu(
                        expanded = floorExpanded,
                        onDismissRequest = { floorExpanded = false }
                    ) {
                        floorOptions.forEach { fl ->
                            DropdownMenuItem(
                                text = { Text(fl) },
                                onClick = {
                                    selectedFloor = fl
                                    floorExpanded = false
                                    // Update dependent section when floor changes
                                    val matchedFl = floors.firstOrNull { it.name.equals(fl, ignoreCase = true) }
                                    val newSecs = if (matchedFl != null) {
                                        val filtered = sections.filter { it.floorId == matchedFl.id }.map { it.name }
                                        if (filtered.isNotEmpty()) filtered else listOf("Main Dining", "General")
                                    } else listOf("Main Dining", "General")
                                    if (selectedSection !in newSecs) {
                                        selectedSection = newSecs.first()
                                    }
                                }
                            )
                        }
                    }
                }

                // Dynamic Dependent Section Dropdown (filtered by selected floor)
                ExposedDropdownMenuBox(
                    expanded = sectionExpanded,
                    onExpandedChange = { sectionExpanded = !sectionExpanded },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = selectedSection,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Section ($selectedFloor)") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = sectionExpanded) },
                        modifier = Modifier
                            .menuAnchor()
                            .fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    )
                    ExposedDropdownMenu(
                        expanded = sectionExpanded,
                        onDismissRequest = { sectionExpanded = false }
                    ) {
                        sectionOptions.forEach { sec ->
                            DropdownMenuItem(
                                text = { Text(sec) },
                                onClick = {
                                    selectedSection = sec
                                    sectionExpanded = false
                                }
                            )
                        }
                    }
                }

                // Shape selection
                Text("Table Shape", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("square", "circle", "rectangle").forEach { sh ->
                        FilterChip(
                            selected = selectedShape == sh,
                            onClick = { selectedShape = sh },
                            label = { Text(sh.replaceFirstChar { it.uppercase() }) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = TerracottaOrange,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Internal Notes") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = TextSecondary)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (tableNumber.isNotBlank()) {
                                onSave(
                                    TableRecord(
                                        id = table?.id ?: "T-${tableNumber.trim().uppercase()}",
                                        tableNumber = tableNumber.trim(),
                                        tableName = tableName.ifBlank { "Table ${tableNumber.trim()}" },
                                        floor = selectedFloor,
                                        section = selectedSection,
                                        capacity = capacity.toIntOrNull() ?: 4,
                                        shape = selectedShape,
                                        positionX = table?.positionX ?: 0.0,
                                        positionY = table?.positionY ?: 0.0,
                                        notes = notes,
                                        status = status,
                                        isActive = true,
                                        tenantId = table?.tenantId ?: ""
                                    )
                                )
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = TerracottaOrange)
                    ) {
                        Text("Save Table", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun TableQrDialog(table: TableRecord, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val origin = "https://spiral-dine.vercel.app"
    val tableUrl = "$origin/r/${table.tenantId}/table/${table.tableNumber.ifBlank { table.id }}"
    val qrImageUrl = "https://api.qrserver.com/v1/create-qr-code/?size=400x400&data=${java.net.URLEncoder.encode(tableUrl, "UTF-8")}&color=20-20-20"

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = SurfaceWhite,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Table ${table.tableNumber} Smart QR", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
                Text("Customers scan this scannable code with any camera to order table-side.", fontSize = 11.sp, color = TextSecondary, textAlign = TextAlign.Center)

                // Genuine Scannable QR Code Image
                Box(
                    modifier = Modifier
                        .size(180.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White)
                        .border(1.dp, DividerStroke, RoundedCornerShape(12.dp))
                        .padding(8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = qrImageUrl,
                        contentDescription = "Scannable QR Code for Table ${table.tableNumber}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = BackgroundLight,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        tableUrl,
                        fontSize = 10.sp,
                        color = TextSecondary,
                        modifier = Modifier.padding(8.dp),
                        maxLines = 1
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(tableUrl))
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Copy", fontSize = 11.sp)
                    }

                    Button(
                        onClick = {
                            val sendIntent = Intent().apply {
                                action = Intent.ACTION_SEND
                                putExtra(Intent.EXTRA_SUBJECT, "SpiralDine Table ${table.tableNumber}")
                                putExtra(Intent.EXTRA_TEXT, "Scan or open to view the menu for Table ${table.tableNumber}: $tableUrl")
                                type = "text/plain"
                            }
                            context.startActivity(Intent.createChooser(sendIntent, "Share Table QR"))
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = TerracottaOrange)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Share", fontSize = 11.sp)
                    }

                    IconButton(
                        onClick = {
                            val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(tableUrl))
                            context.startActivity(viewIntent)
                        },
                        modifier = Modifier
                            .size(40.dp)
                            .background(BackgroundLight, RoundedCornerShape(10.dp))
                    ) {
                        Icon(Icons.Default.OpenInBrowser, contentDescription = "Open in browser", tint = TextPrimary, modifier = Modifier.size(18.dp))
                    }
                }

                TextButton(onClick = onDismiss) {
                    Text("Close", color = TextSecondary)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FloorSectionManagerDialog(
    tables: List<TableRecord> = emptyList(),
    floors: List<FloorRecord>,
    sections: List<SectionRecord>,
    onDismiss: () -> Unit,
    onSaveFloor: (String, Int) -> Unit,
    onDeleteFloor: (String) -> Unit,
    onSaveSection: (String, String) -> Unit,
    onDeleteSection: (String) -> Unit
) {
    var newFloorName by remember { mutableStateOf("") }
    var newSectionName by remember { mutableStateOf("") }
    var selectedFloorForSection by remember(floors) { mutableStateOf(floors.firstOrNull()?.id ?: "") }
    var deleteWarningMessage by remember { mutableStateOf<String?>(null) }
    var pendingDeleteAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = SurfaceWhite,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("Manage Floors & Sections", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)

                // Delete Confirmation Warning Sub-Dialog
                if (deleteWarningMessage != null) {
                    Surface(
                        color = DangerRed.copy(alpha = 0.1f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, DangerRed),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(deleteWarningMessage!!, fontSize = 12.sp, color = DangerRed, fontWeight = FontWeight.Medium)
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        pendingDeleteAction?.invoke()
                                        pendingDeleteAction = null
                                        deleteWarningMessage = null
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text("Confirm Delete", fontSize = 11.sp, color = Color.White)
                                }
                                OutlinedButton(
                                    onClick = {
                                        pendingDeleteAction = null
                                        deleteWarningMessage = null
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text("Cancel", fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }

                // Floors Section
                Text("Floors", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = TextPrimary)
                floors.forEach { fl ->
                    val tableCount = tables.count { it.floor.equals(fl.name, ignoreCase = true) }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(fl.name, fontSize = 12.sp, color = TextPrimary, fontWeight = FontWeight.Medium)
                            if (tableCount > 0) {
                                Text("$tableCount table(s) assigned", fontSize = 10.sp, color = TextSecondary)
                            }
                        }
                        IconButton(onClick = {
                            if (tableCount > 0) {
                                deleteWarningMessage = "Floor '${fl.name}' has $tableCount active table(s). Deleting it will leave these tables unassigned. Proceed?"
                                pendingDeleteAction = { onDeleteFloor(fl.id) }
                            } else {
                                onDeleteFloor(fl.id)
                            }
                        }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = DangerRed, modifier = Modifier.size(16.dp))
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newFloorName,
                        onValueChange = { newFloorName = it },
                        placeholder = { Text("New floor name...") },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(8.dp)
                    )
                    Button(
                        onClick = {
                            if (newFloorName.isNotBlank()) {
                                onSaveFloor(newFloorName.trim(), floors.size)
                                newFloorName = ""
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = TerracottaOrange),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("Add")
                    }
                }

                Divider(color = DividerStroke)

                // Sections Section
                Text("Sections", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = TextPrimary)
                sections.forEach { sec ->
                    val assignedFloor = floors.firstOrNull { it.id == sec.floorId }?.name ?: "All Floors"
                    val tableCount = tables.count { it.section.equals(sec.name, ignoreCase = true) }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(sec.name, fontSize = 12.sp, color = TextPrimary, fontWeight = FontWeight.Medium)
                            Text("Floor: $assignedFloor${if (tableCount > 0) " • $tableCount table(s)" else ""}", fontSize = 10.sp, color = TextSecondary)
                        }
                        IconButton(onClick = {
                            if (tableCount > 0) {
                                deleteWarningMessage = "Section '${sec.name}' has $tableCount table(s). Deleting it will leave tables unassigned. Proceed?"
                                pendingDeleteAction = { onDeleteSection(sec.id) }
                            } else {
                                onDeleteSection(sec.id)
                            }
                        }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = DangerRed, modifier = Modifier.size(16.dp))
                        }
                    }
                }

                // Add section with Floor Selector
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (floors.isNotEmpty()) {
                        Text("Assign new section to floor:", fontSize = 11.sp, color = TextSecondary)
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            floors.forEach { fl ->
                                val isSelected = selectedFloorForSection == fl.id || (selectedFloorForSection.isEmpty() && fl == floors.first())
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { selectedFloorForSection = fl.id },
                                    label = { Text(fl.name, fontSize = 10.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = TerracottaOrange,
                                        selectedLabelColor = Color.White
                                    )
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = newSectionName,
                            onValueChange = { newSectionName = it },
                            placeholder = { Text("New section name...") },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(8.dp)
                        )
                        Button(
                            onClick = {
                                if (newSectionName.isNotBlank()) {
                                    val targetFloorId = if (selectedFloorForSection.isNotBlank()) selectedFloorForSection else (floors.firstOrNull()?.id ?: "")
                                    onSaveSection(newSectionName.trim(), targetFloorId)
                                    newSectionName = ""
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = TerracottaOrange),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("Add")
                        }
                    }
                }

                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                    Text("Close", color = TextSecondary)
                }
            }
        }
    }
}
