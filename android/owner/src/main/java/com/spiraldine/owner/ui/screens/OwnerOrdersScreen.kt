package com.spiraldine.owner.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.spiraldine.owner.data.model.MenuItemRecord
import com.spiraldine.owner.data.model.OrderRecord
import com.spiraldine.owner.data.model.TableRecord
import com.spiraldine.owner.data.model.WalkInOrderCalculator
import com.spiraldine.owner.data.util.RevenueCalculator
import com.spiraldine.owner.theme.*
import com.spiraldine.owner.ui.components.OwnerCard
import com.spiraldine.owner.ui.components.OwnerStatusBadge

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OwnerOrdersScreen(
    orders: List<OrderRecord>,
    onOrderClick: (String) -> Unit,
    onAdvanceStatus: (String, String) -> Unit,
    tables: List<TableRecord> = emptyList(),
    menuItems: List<MenuItemRecord> = emptyList(),
    onCreateWalkInOrder: (TableRecord?, String, String, List<Pair<MenuItemRecord, Int>>, String) -> Unit = { _, _, _, _, _ -> }
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("ALL") }
    var showWalkInDialog by remember { mutableStateOf(false) }

    val filterOptions = listOf("ALL", "NEW", "PREPARING", "READY", "COMPLETED", "CANCELLED")
    val newCount = orders.count { val s = it.status.uppercase(); s == "PENDING" || s == "NEW" || s == "PLACED" }
    val cookingCount = orders.count { it.status.equals("PREPARING", true) }
    val readyCount = orders.count { it.status.equals("READY", true) }

    val filteredOrders = remember(orders, searchQuery, selectedFilter) {
        orders.filter { order ->
            val status = order.status.uppercase()
            val matchesFilter = when (selectedFilter) {
                "NEW" -> status == "PENDING" || status == "NEW" || status == "PLACED"
                "PREPARING" -> status == "PREPARING"
                "READY" -> status == "READY"
                "COMPLETED" -> status == "COMPLETED" || status == "SERVED"
                "CANCELLED" -> status == "CANCELLED" || status == "REJECTED"
                else -> true
            }

            val q = searchQuery.trim().lowercase()
            val matchesSearch = q.isEmpty() ||
                order.orderNumber.lowercase().contains(q) ||
                order.tableNumber.lowercase().contains(q) ||
                order.customerName.lowercase().contains(q)

            matchesFilter && matchesSearch
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Orders & Kitchen KDS", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = TextPrimary)
                        Text("${newCount + cookingCount + readyCount} active tickets in pipeline", fontSize = 11.sp, color = TextSecondary)
                    }
                },
                actions = {
                    Button(
                        onClick = { showWalkInDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = TerracottaOrange),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Walk-In", fontSize = 11.sp, fontWeight = FontWeight.Bold)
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
        ) {
            // Live Kitchen Station Summary Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceWhite)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                KdsCounterPill("New Queue", newCount, TerracottaOrange, Modifier.weight(1f)) { selectedFilter = "NEW" }
                KdsCounterPill("Cooking", cookingCount, InfoBlue, Modifier.weight(1f)) { selectedFilter = "PREPARING" }
                KdsCounterPill("Ready", readyCount, SuccessGreen, Modifier.weight(1f)) { selectedFilter = "READY" }
            }
            HorizontalDivider(color = DividerStroke)

            // Search Input
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search order #, table #, or guest...", fontSize = 12.sp, color = TextMuted) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextMuted) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                shape = RoundedCornerShape(14.dp),
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = TerracottaOrange,
                    unfocusedContainerColor = SurfaceWhite,
                    focusedContainerColor = SurfaceWhite
                )
            )

            // Wrapping Status Filter Chips
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                filterOptions.forEach { filter ->
                    val isSelected = selectedFilter == filter
                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedFilter = filter },
                        label = { Text(filter, fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = TerracottaOrange,
                            selectedLabelColor = SurfaceWhite,
                            containerColor = SurfaceWhite,
                            labelColor = TextSecondary
                        ),
                        shape = RoundedCornerShape(16.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Orders list
            if (filteredOrders.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.ReceiptLong, contentDescription = null, tint = TextMuted, modifier = Modifier.size(48.dp))
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("No orders in this category", fontSize = 14.sp, color = TextSecondary, fontWeight = FontWeight.Medium)
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filteredOrders) { order ->
                        OrderItemCard(
                            order = order,
                            onClick = { onOrderClick(order.id) },
                            onAdvanceStatus = { nextStatus -> onAdvanceStatus(order.id, nextStatus) }
                        )
                    }
                    item {
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }
            }
        }
    }

    if (showWalkInDialog) {
        WalkInOrderDialog(
            tables = tables,
            menuItems = menuItems,
            onDismiss = { showWalkInDialog = false },
            onSubmit = { table, guest, type, items, notes ->
                onCreateWalkInOrder(table, guest, type, items, notes)
                showWalkInDialog = false
            }
        )
    }
}

@Composable
private fun KdsCounterPill(
    label: String,
    count: Int,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = accent.copy(alpha = 0.09f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.28f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            Text("$count", fontSize = 13.sp, fontWeight = FontWeight.Black, color = accent)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WalkInOrderDialog(
    tables: List<TableRecord>,
    menuItems: List<MenuItemRecord>,
    onDismiss: () -> Unit,
    onSubmit: (TableRecord?, String, String, List<Pair<MenuItemRecord, Int>>, String) -> Unit
) {
    var orderType by remember { mutableStateOf("dine-in") }
    var selectedTable by remember { mutableStateOf(tables.firstOrNull { it.status.equals("AVAILABLE", true) } ?: tables.firstOrNull()) }
    var guestName by remember { mutableStateOf("Walk-in Guest") }
    var notes by remember { mutableStateOf("") }
    var itemQuery by remember { mutableStateOf("") }
    var qtyById by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }

    val availableMenu = remember(menuItems, itemQuery) {
        menuItems.filter { item ->
            item.available && (itemQuery.isBlank() || item.name.contains(itemQuery, true) || item.category.contains(itemQuery, true))
        }
    }
    val chosenItems = remember(menuItems, qtyById) {
        qtyById.mapNotNull { (id, qty) ->
            val m = menuItems.find { it.id == id }
            if (m != null && qty > 0) m to qty else null
        }
    }
    val totals = remember(chosenItems) {
        WalkInOrderCalculator.calculateTotals(
            chosenItems.map { (m, qty) ->
                (m.discountPrice?.takeIf { it > 0.0 } ?: m.price) to qty
            }
        )
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = SurfaceWhite,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .padding(4.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("New Walk-In / Counter Order", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
                    IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondary)
                    }
                }

                // Order Type Selector
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("dine-in" to "Dine-In Table", "takeaway" to "Takeaway").forEach { (typeKey, label) ->
                        FilterChip(
                            selected = orderType == typeKey,
                            onClick = { orderType = typeKey },
                            label = { Text(label, fontSize = 11.5.sp, fontWeight = FontWeight.Bold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = TerracottaOrange,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }

                if (orderType == "dine-in" && tables.isNotEmpty()) {
                    Text("Assign Table", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        tables.take(18).forEach { tbl ->
                            val isSel = selectedTable?.id == tbl.id
                            FilterChip(
                                selected = isSel,
                                onClick = { selectedTable = tbl },
                                label = { Text("T${tbl.tableNumber}", fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ForestGreen,
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = guestName,
                    onValueChange = { guestName = it },
                    label = { Text("Guest Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                OutlinedTextField(
                    value = itemQuery,
                    onValueChange = { itemQuery = it },
                    placeholder = { Text("Filter dishes...", fontSize = 12.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 200.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (availableMenu.isEmpty()) {
                        Text("No available dishes match your search.", fontSize = 12.sp, color = TextSecondary)
                    } else {
                        availableMenu.take(25).forEach { item ->
                            val qty = qtyById[item.id] ?: 0
                            val unitPrice = item.discountPrice?.takeIf { it > 0.0 } ?: item.price
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (qty > 0) TerracottaOrangeLight.copy(alpha = 0.4f) else CreamBeige,
                                border = BorderStroke(1.dp, if (qty > 0) TerracottaOrange else DividerStroke)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.name, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${item.category} • ${RevenueCalculator.formatPaise(unitPrice)}", fontSize = 11.sp, color = TextSecondary)
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        IconButton(
                                            onClick = {
                                                val next = (qty - 1).coerceAtLeast(0)
                                                qtyById = if (next == 0) qtyById - item.id else qtyById + (item.id to next)
                                            },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(Icons.Default.RemoveCircleOutline, contentDescription = "Decrease", tint = TerracottaOrange, modifier = Modifier.size(18.dp))
                                        }
                                        Text("$qty", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = TextPrimary)
                                        IconButton(
                                            onClick = { qtyById = qtyById + (item.id to (qty + 1)) },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(Icons.Default.AddCircle, contentDescription = "Increase", tint = TerracottaOrange, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Kitchen Instructions (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = CreamBeige,
                    border = BorderStroke(1.dp, DividerStroke),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Subtotal (${chosenItems.sumOf { it.second }} items)", fontSize = 11.sp, color = TextSecondary)
                            Text(RevenueCalculator.formatPaise(totals.subtotalPaise), fontSize = 11.sp, color = TextPrimary)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("GST (5%)", fontSize = 11.sp, color = TextSecondary)
                            Text(RevenueCalculator.formatPaise(totals.taxPaise), fontSize = 11.sp, color = TextPrimary)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Order Total", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                            Text(RevenueCalculator.formatPaise(totals.totalPaise), fontSize = 13.sp, fontWeight = FontWeight.Black, color = TerracottaOrange)
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (chosenItems.isNotEmpty()) {
                                onSubmit(
                                    if (orderType == "dine-in") selectedTable else null,
                                    guestName,
                                    orderType,
                                    chosenItems,
                                    notes
                                )
                            }
                        },
                        enabled = chosenItems.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = TerracottaOrange)
                    ) {
                        Text("Send to Kitchen", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun OrderItemCard(
    order: OrderRecord,
    onClick: () -> Unit,
    onAdvanceStatus: (String) -> Unit
) {
    val tableText = if (order.tableNumber.isNotEmpty()) "Table ${order.tableNumber}" else order.diningOption
    val statusUpper = order.status.uppercase()

    OwnerCard(modifier = Modifier.fillMaxWidth(), onClick = onClick) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val cleanOrderNo = if (order.orderNumber.length > 22) {
                    "ORD-…${order.orderNumber.takeLast(8).uppercase()}"
                } else {
                    order.orderNumber
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                ) {
                    Text(
                        text = cleanOrderNo,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("• $tableText", fontSize = 12.sp, color = TextSecondary, maxLines = 1, softWrap = false)
                }
                OwnerStatusBadge(status = order.status)
            }

            if (order.items.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = order.items.joinToString(", ") { "${it.quantity}x ${it.name}" },
                    fontSize = 11.sp,
                    color = TextSecondary,
                    maxLines = 1
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = BackgroundLight)
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(RevenueCalculator.formatPaise(order.total), fontSize = 15.sp, fontWeight = FontWeight.Black, color = TextPrimary)

                when (statusUpper) {
                    "PENDING", "NEW", "PLACED" -> {
                        Button(
                            onClick = { onAdvanceStatus("PREPARING") },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = TerracottaOrange),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.OutdoorGrill, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Start Cooking", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    "PREPARING" -> {
                        Button(
                            onClick = { onAdvanceStatus("READY") },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = InfoBlue),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Mark Ready", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    "READY" -> {
                        Button(
                            onClick = { onAdvanceStatus("COMPLETED") },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Complete", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    else -> {
                        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = TextMuted)
                    }
                }
            }
        }
    }
}
