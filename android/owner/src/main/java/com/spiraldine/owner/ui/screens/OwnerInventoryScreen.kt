package com.spiraldine.owner.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.spiraldine.owner.data.model.*
import com.spiraldine.owner.data.util.RevenueCalculator
import com.spiraldine.owner.theme.*
import com.spiraldine.owner.ui.components.OwnerCard
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToLong

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OwnerInventoryScreen(
    ingredients: List<InventoryIngredientRecord>,
    recipes: List<InventoryRecipeRecord>,
    movements: List<StockMovementRecord>,
    suppliers: List<SupplierRecord>,
    wasteLogs: List<WasteLogRecord>,
    onBack: () -> Unit,
    onSaveIngredient: (InventoryIngredientRecord) -> Unit,
    onDeleteIngredient: (String) -> Unit,
    onRecordMovement: (String, String, Double, String, String) -> Unit,
    onSaveSupplier: (SupplierRecord) -> Unit,
    onDeleteSupplier: (String) -> Unit,
    onRecordWaste: (String, String, Double, String, String, String, Double) -> Unit,
    onSaveRecipe: (InventoryRecipeRecord) -> Unit,
    purchaseOrders: List<PurchaseOrderRecord> = emptyList(),
    goodsReceipts: List<GoodsReceiptRecord> = emptyList(),
    onOpenBranchTransfers: () -> Unit = {},
    onCreatePurchaseOrder: (SupplierRecord, List<PurchaseOrderItemRecord>, String, String, Boolean, Long, String, String) -> Unit = { _, _, _, _, _, _, _, _ -> },
    onUpdatePurchaseOrderStatus: (String, String) -> Unit = { _, _ -> },
    onReceivePurchaseOrder: (PurchaseOrderRecord, String, String, Map<String, Double>, String, String) -> Unit = { _, _, _, _, _, _ -> }
) {
    var activeTab by remember { mutableStateOf("overview") }
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var selectedFyStartYear by remember { mutableIntStateOf(2026) }

    // Dialog & Pre-fill states
    var showAddEditIngredientDialog by remember { mutableStateOf(false) }
    var editingIngredient by remember { mutableStateOf<InventoryIngredientRecord?>(null) }
    var ingredientToDelete by remember { mutableStateOf<InventoryIngredientRecord?>(null) }

    var showAddEditSupplierDialog by remember { mutableStateOf(false) }
    var editingSupplier by remember { mutableStateOf<SupplierRecord?>(null) }

    var showRecordWasteDialog by remember { mutableStateOf(false) }
    var showCreatePoDialog by remember { mutableStateOf(false) }
    var poPreselectedSupplier by remember { mutableStateOf<SupplierRecord?>(null) }
    var poPrefillItems by remember { mutableStateOf<Map<String, Double>>(emptyMap()) }
    var receivingPo by remember { mutableStateOf<PurchaseOrderRecord?>(null) }

    val analytics = remember(ingredients, movements, wasteLogs, goodsReceipts, selectedFyStartYear) {
        InventoryAnalyticsCalculator.calculateSummary(
            ingredients = ingredients,
            movements = movements,
            wasteLogs = wasteLogs,
            goodsReceipts = goodsReceipts,
            selectedFyStartYear = selectedFyStartYear
        )
    }
    val lowAndCriticalCount = analytics.criticalCount + analytics.lowCount
    val categories = listOf("All", "Vegetables", "Meat", "Dairy", "Dry Goods", "Beverages", "Spices", "Bakery", "Other")

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Inventory Automation", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
                        Text("${ingredients.size} items • POs, vendors & branch transfers", fontSize = 11.sp, color = TextSecondary)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                    }
                },
                actions = {
                    IconButton(onClick = onOpenBranchTransfers) {
                        Icon(Icons.Default.SwapHoriz, contentDescription = "Inter-Branch Transfers", tint = ForestGreen)
                    }
                    IconButton(onClick = { showRecordWasteDialog = true }) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = "Record Waste", tint = DangerRed)
                    }
                    IconButton(onClick = {
                        editingIngredient = null
                        showAddEditIngredientDialog = true
                    }) {
                        Icon(Icons.Default.Add, contentDescription = "Add Stock Ingredient", tint = TerracottaOrange)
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
            // Navigation Tab Pills (1:1 parity with Website tabs, wrapped in FlowRow for mobile)
            val tabs = listOf(
                "overview" to "Overview",
                "ingredients" to "Ingredients list (${ingredients.size})",
                "recipes" to "Recipes map (${recipes.size})",
                "movements" to "Movements Log",
                "suppliers" to "Vendor Directory (${suppliers.size})",
                "purchase_orders" to "Purchase Orders (${purchaseOrders.size})",
                "low_stock" to "Low Stock warnings ($lowAndCriticalCount)",
                "expiry" to "Expiry monitor",
                "waste" to "Waste Logs (${wasteLogs.size})",
                "suggestions" to "Suggestions list",
                "branch_transfers" to "Branch Transfers"
            )

            Surface(color = SurfaceWhite, modifier = Modifier.fillMaxWidth()) {
                Column {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        tabs.forEach { (key, label) ->
                            val isSelected = activeTab == key
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        if (key == "branch_transfers") {
                                            onOpenBranchTransfers()
                                        } else {
                                            activeTab = key
                                        }
                                    },
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSelected) TerracottaOrange else CreamBeige,
                                border = if (isSelected) null else BorderStroke(1.dp, DividerStroke)
                            ) {
                                Text(
                                    label,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) Color.White else TextPrimary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = DividerStroke)
                }
            }

            if (activeTab == "ingredients" || activeTab == "low_stock" || activeTab == "expiry") {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search ingredient name...", fontSize = 12.sp) },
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
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = SurfaceWhite,
                        unfocusedContainerColor = SurfaceWhite,
                        focusedBorderColor = TerracottaOrange,
                        unfocusedBorderColor = DividerStroke
                    ),
                    singleLine = true
                )

                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    categories.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = TerracottaOrange,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 4.dp)
            ) {
                when (activeTab) {
                    "overview" -> {
                        InventoryOverviewView(
                            ingredients = ingredients,
                            movements = movements,
                            wasteLogs = wasteLogs,
                            analytics = analytics,
                            selectedFyStartYear = selectedFyStartYear,
                            onSelectFyStartYear = { selectedFyStartYear = it },
                            onOpenBranchTransfers = onOpenBranchTransfers,
                            onOpenRecordWaste = { showRecordWasteDialog = true },
                            onOpenAddIngredient = {
                                editingIngredient = null
                                showAddEditIngredientDialog = true
                            },
                            onGoToIngredients = { activeTab = "ingredients" },
                            onGoToLowStock = { activeTab = "low_stock" },
                            onGoToMovements = { activeTab = "movements" },
                            onGoToPurchaseOrders = { activeTab = "purchase_orders" }
                        )
                    }
                    "ingredients" -> {
                        val filtered = ingredients.filter {
                            val matchesQ = searchQuery.isBlank() || it.name.contains(searchQuery, true)
                            val matchesCat = selectedCategory == "All" || it.category.equals(selectedCategory, true)
                            matchesQ && matchesCat
                        }
                        IngredientsListView(
                            ingredients = filtered,
                            onEdit = {
                                editingIngredient = it
                                showAddEditIngredientDialog = true
                            },
                            onDelete = { ingredientToDelete = it }
                        )
                    }
                    "recipes" -> RecipesMapView(recipes = recipes)
                    "movements" -> MovementsLogView(movements = movements)
                    "suppliers" -> {
                        VendorDirectoryView(
                            suppliers = suppliers,
                            purchaseOrders = purchaseOrders,
                            onAddSupplier = {
                                editingSupplier = null
                                showAddEditSupplierDialog = true
                            },
                            onEditSupplier = { sup ->
                                editingSupplier = sup
                                showAddEditSupplierDialog = true
                            },
                            onDeleteSupplier = onDeleteSupplier,
                            onCreatePoForSupplier = { sup ->
                                poPreselectedSupplier = sup
                                poPrefillItems = emptyMap()
                                showCreatePoDialog = true
                            }
                        )
                    }
                    "purchase_orders" -> {
                        PurchaseOrdersListView(
                            purchaseOrders = purchaseOrders,
                            suppliers = suppliers,
                            onNewPoClick = {
                                poPreselectedSupplier = suppliers.firstOrNull()
                                poPrefillItems = emptyMap()
                                showCreatePoDialog = true
                            },
                            onSendPo = { poId -> onUpdatePurchaseOrderStatus(poId, "SENT") },
                            onConfirmPo = { poId -> onUpdatePurchaseOrderStatus(poId, "CONFIRMED") },
                            onCancelPo = { poId -> onUpdatePurchaseOrderStatus(poId, "CANCELLED") },
                            onReceivePo = { po -> receivingPo = po }
                        )
                    }
                    "low_stock" -> {
                        val lowItems = ingredients.filter { it.currentStock <= it.reorderLevel }
                        IngredientsListView(
                            ingredients = lowItems,
                            onEdit = {
                                editingIngredient = it
                                showAddEditIngredientDialog = true
                            },
                            onDelete = { ingredientToDelete = it }
                        )
                    }
                    "expiry" -> ExpiryMonitorView(ingredients = ingredients)
                    "waste" -> WasteLogsListView(wasteLogs = wasteLogs)
                    "suggestions" -> {
                        ReplenishmentSuggestionsView(
                            ingredients = ingredients,
                            onQuickCreatePo = { ing, suggestedQty ->
                                poPreselectedSupplier = suppliers.find { it.id == ing.supplierId } ?: suppliers.firstOrNull()
                                poPrefillItems = mapOf(ing.id to suggestedQty.coerceAtLeast(1.0))
                                showCreatePoDialog = true
                            }
                        )
                    }
                }
            }
        }
    }

    if (showAddEditIngredientDialog) {
        AddEditIngredientDialog(
            ingredient = editingIngredient,
            suppliers = suppliers,
            onDismiss = { showAddEditIngredientDialog = false },
            onSave = {
                onSaveIngredient(it)
                showAddEditIngredientDialog = false
            }
        )
    }

    if (ingredientToDelete != null) {
        AlertDialog(
            onDismissRequest = { ingredientToDelete = null },
            title = { Text("Delete ${ingredientToDelete?.name}?", fontWeight = FontWeight.Bold, fontSize = 15.sp) },
            text = { Text("Remove this ingredient from inventory? Linked recipe mappings may need updates.", fontSize = 13.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        ingredientToDelete?.id?.let { onDeleteIngredient(it) }
                        ingredientToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
                ) {
                    Text("Delete", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { ingredientToDelete = null }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    if (showAddEditSupplierDialog) {
        AddEditSupplierDialog(
            existing = editingSupplier,
            onDismiss = { showAddEditSupplierDialog = false },
            onSave = {
                onSaveSupplier(it)
                showAddEditSupplierDialog = false
            }
        )
    }

    if (showRecordWasteDialog) {
        RecordWasteDialog(
            ingredients = ingredients,
            onDismiss = { showRecordWasteDialog = false },
            onRecord = { id, name, qty, unit, reason, notes, cost ->
                onRecordWaste(id, name, qty, unit, reason, notes, cost)
                showRecordWasteDialog = false
            }
        )
    }

    if (showCreatePoDialog) {
        CreatePurchaseOrderDialog(
            suppliers = suppliers,
            ingredients = ingredients,
            initialSupplier = poPreselectedSupplier,
            initialQuantities = poPrefillItems,
            onDismiss = { showCreatePoDialog = false },
            onSubmit = { supplier, poItems, expectedDate, notes, sendNow, deliveryPaise, addr, instructions ->
                onCreatePurchaseOrder(supplier, poItems, expectedDate, notes, sendNow, deliveryPaise, addr, instructions)
                showCreatePoDialog = false
                activeTab = "purchase_orders"
            }
        )
    }

    if (receivingPo != null) {
        ReceivePurchaseOrderDialog(
            po = receivingPo!!,
            onDismiss = { receivingPo = null },
            onConfirm = { invoiceNo, notes, qtyMap, batchNo, expiryDate ->
                val target = receivingPo!!
                onReceivePurchaseOrder(target, invoiceNo, notes, qtyMap, batchNo, expiryDate)
                receivingPo = null
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InventoryOverviewView(
    ingredients: List<InventoryIngredientRecord>,
    movements: List<StockMovementRecord>,
    wasteLogs: List<WasteLogRecord>,
    analytics: InventoryAnalyticsSummary,
    selectedFyStartYear: Int,
    onSelectFyStartYear: (Int) -> Unit,
    onOpenBranchTransfers: () -> Unit,
    onOpenRecordWaste: () -> Unit,
    onOpenAddIngredient: () -> Unit,
    onGoToIngredients: () -> Unit,
    onGoToLowStock: () -> Unit,
    onGoToMovements: () -> Unit,
    onGoToPurchaseOrders: () -> Unit
) {
    val currentMonthShort = remember {
        SimpleDateFormat("MMM", Locale.US).format(Date()).uppercase(Locale.US)
    }
    val lowOrCritical = remember(ingredients) {
        ingredients.filter { it.currentStock <= it.reorderLevel }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header Quick Actions Strip (matches Web top-right action bar)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedButton(
                onClick = onOpenBranchTransfers,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, DividerStroke),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(14.dp), tint = TerracottaOrange)
                Spacer(modifier = Modifier.width(4.dp))
                Text("Inter-Branch Transfers", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            }
            OutlinedButton(
                onClick = onOpenRecordWaste,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, DividerStroke),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(14.dp), tint = DangerRed)
                Spacer(modifier = Modifier.width(4.dp))
                Text("Record Waste", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            }
            Button(
                onClick = onOpenAddIngredient,
                colors = ButtonDefaults.buttonColors(containerColor = TerracottaOrange),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Add Stock Ingredient", fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Row 1 KPI Grid (2x2 mobile layout matching Web 4 primary KPI cards)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InventoryKpiDetailCard(
                title = "KITCHEN STOCK VALUE",
                value = RevenueCalculator.formatPaise(analytics.kitchenStockValuePaise.toDouble()),
                subtitle = "${analytics.valuedItemsCount} of ${ingredients.size} items valued",
                icon = Icons.Default.TrendingUp,
                accent = ForestGreen,
                modifier = Modifier.weight(1f)
            )
            InventoryKpiDetailCard(
                title = "LOW STOCK WARNINGS",
                value = "${analytics.criticalCount + analytics.lowCount}",
                subtitle = "${analytics.criticalCount} critical • ${analytics.lowCount} low",
                icon = Icons.Default.Warning,
                accent = WarningYellow,
                modifier = Modifier.weight(1f)
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InventoryKpiDetailCard(
                title = "OUT OF STOCK",
                value = "${analytics.outOfStockCount}",
                subtitle = "Immediate reorder",
                icon = Icons.Default.ErrorOutline,
                accent = DangerRed,
                modifier = Modifier.weight(1f)
            )
            InventoryKpiDetailCard(
                title = "SPOILAGE & WASTE LOST",
                value = RevenueCalculator.formatPaise(analytics.wasteCostPaise),
                subtitle = "${wasteLogs.size} logged incident${if (wasteLogs.size == 1) "" else "s"}",
                icon = Icons.Default.Delete,
                accent = TextSecondary,
                modifier = Modifier.weight(1f)
            )
        }

        // Row 2 Operational & Purchase Analytics Cards (5 cards matching Web Screenshot Row 2)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InventoryMiniMetricCard(
                title = "MONTHLY PURCHASES ($currentMonthShort)",
                value = RevenueCalculator.formatPaise(analytics.monthlyPurchasesPaise.toDouble()),
                subtitle = "${analytics.monthlyReceiptsCount} goods receipt${if (analytics.monthlyReceiptsCount == 1) "" else "s"} checked in",
                modifier = Modifier.weight(1f)
            )
            InventoryMiniMetricCard(
                title = "TODAY'S CONSUMPTION",
                value = "${analytics.todayConsumptionUnits.toInt()} units",
                subtitle = "Cost value: ${RevenueCalculator.formatPaise(analytics.todayConsumptionValuePaise)}",
                modifier = Modifier.weight(1f)
            )
        }

        // Annual Purchases with FY selector card
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = SurfaceWhite,
            border = BorderStroke(1.dp, DividerStroke),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("ANNUAL PURCHASES", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(2026 to "FY 2026–27", 2025 to "FY 2025–26", 2024 to "FY 2024–25").forEach { (yr, label) ->
                            val sel = selectedFyStartYear == yr
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (sel) ForestGreen else CreamBeige,
                                border = BorderStroke(1.dp, if (sel) ForestGreen else DividerStroke),
                                modifier = Modifier.clickable { onSelectFyStartYear(yr) }
                            ) {
                                Text(
                                    label,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (sel) Color.White else TextPrimary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Text(
                        RevenueCalculator.formatPaise(analytics.annualPurchasesPaise.toDouble()),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Black,
                        color = TextPrimary
                    )
                    val yoyText = analytics.annualYoyChangePct?.let { pct ->
                        if (pct > 0) "+$pct% vs prev FY" else "$pct% vs prev FY"
                    } ?: "Baseline FY"
                    Text(
                        "${analytics.annualReceiptsCount} receipts • $yoyText",
                        fontSize = 10.5.sp,
                        color = TextSecondary
                    )
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InventoryMiniMetricCard(
                title = "INVENTORY ACCURACY",
                value = analytics.accuracyStatus,
                subtitle = "${analytics.adjustmentsCount} adjustments recorded",
                valueColor = ForestGreen,
                modifier = Modifier.weight(1f)
            )
            InventoryMiniMetricCard(
                title = "TURNOVER INDEX",
                value = "${String.format(Locale.US, "%.2f", analytics.turnoverRatio)}x",
                subtitle = "Annualized consumption / stock",
                modifier = Modifier.weight(1f)
            )
        }

        // Inter-Restaurant Branch Stock Transfers [Multi-Branch] Banner Card
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = CreamBeige,
            border = BorderStroke(1.dp, DividerStroke),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = SurfaceWhite,
                        border = BorderStroke(1.dp, DividerStroke)
                    ) {
                        Icon(
                            Icons.Default.SwapHoriz,
                            contentDescription = null,
                            tint = TerracottaOrange,
                            modifier = Modifier.padding(8.dp).size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "Inter-Restaurant Branch Stock Transfers",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = TextPrimary
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = SurfaceWhite,
                                border = BorderStroke(1.dp, DividerStroke)
                            ) {
                                Text(
                                    "Multi-Branch",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TerracottaOrange,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            "Transfer raw materials, ingredients, and kitchen stock seamlessly between your restaurant branches with full dispatch verification.",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    }
                }
                Button(
                    onClick = onOpenBranchTransfers,
                    colors = ButtonDefaults.buttonColors(containerColor = TerracottaOrange),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Open Branch Transfers", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Bottom Panel 1: Low Stock Warnings (matches Web Overview bottom-left)
        OwnerCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("LOW STOCK WARNINGS", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    TextButton(onClick = onGoToLowStock, contentPadding = PaddingValues(0.dp)) {
                        Text("View All", fontSize = 11.sp, color = TerracottaOrange, fontWeight = FontWeight.Bold)
                    }
                }
                HorizontalDivider(color = DividerStroke)
                if (lowOrCritical.isEmpty()) {
                    Text("All ingredients above reorder threshold", fontSize = 12.sp, color = SuccessGreen)
                } else {
                    lowOrCritical.take(5).forEach { ing ->
                        val isOut = ing.currentStock <= 0.0
                        val badgeLabel = if (isOut) "OUT" else if (ing.currentStock <= ing.minStock) "CRITICAL" else "LOW"
                        val badgeColor = if (isOut) DangerRed else WarningYellow
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = CreamBeige,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(ing.name, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                    Text("INGREDIENT • ${ing.category.uppercase()}", fontSize = 9.5.sp, color = TextSecondary)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("${ing.currentStock} ${ing.unit}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                    Surface(color = badgeColor.copy(alpha = 0.16f), shape = RoundedCornerShape(5.dp)) {
                                        Text(badgeLabel, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = badgeColor, modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom Panel 2: Recent Stock Movements (matches Web Overview bottom-right)
        OwnerCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("RECENT STOCK MOVEMENTS", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    TextButton(onClick = onGoToMovements, contentPadding = PaddingValues(0.dp)) {
                        Text("Full Audit", fontSize = 11.sp, color = TerracottaOrange, fontWeight = FontWeight.Bold)
                    }
                }
                HorizontalDivider(color = DividerStroke)
                if (movements.isEmpty()) {
                    Text("No recent stock movements logged", fontSize = 12.sp, color = TextSecondary)
                } else {
                    movements.take(5).forEach { mv ->
                        val isNeg = mv.change < 0.0 || mv.type.equals("waste", true) || mv.type.equals("consumption", true)
                        val displayChange = if (mv.change > 0 && !isNeg) "+${mv.change.toInt()}" else if (mv.change < 0) "${mv.change.toInt()}" else "-${mv.change.toInt()}"
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = CreamBeige,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(mv.ingredientName, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                    Text(mv.reason.ifBlank { mv.type }, fontSize = 10.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        displayChange,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Black,
                                        color = if (!isNeg) ForestGreen else DangerRed
                                    )
                                    Text(mv.type.uppercase(), fontSize = 9.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Quick Catalog & PO Jump Buttons
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onGoToIngredients, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) {
                Icon(Icons.AutoMirrored.Filled.List, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Ingredients", fontSize = 11.sp)
            }
            OutlinedButton(onClick = onGoToPurchaseOrders, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) {
                Icon(Icons.Outlined.ShoppingBag, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Purchase Orders", fontSize = 11.sp)
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun InventoryKpiDetailCard(
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SurfaceWhite,
        border = BorderStroke(1.dp, DividerStroke),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, fontSize = 9.5.sp, color = TextSecondary, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(13.dp))
                }
            }
            Text(value, fontSize = 15.sp, fontWeight = FontWeight.Black, color = TextPrimary)
            Text(subtitle, fontSize = 10.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun InventoryMiniMetricCard(
    title: String,
    value: String,
    subtitle: String,
    valueColor: Color = TextPrimary,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SurfaceWhite,
        border = BorderStroke(1.dp, DividerStroke),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
            Text(value, fontSize = 15.sp, fontWeight = FontWeight.Black, color = valueColor)
            Text(subtitle, fontSize = 10.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun IngredientsListView(
    ingredients: List<InventoryIngredientRecord>,
    onEdit: (InventoryIngredientRecord) -> Unit,
    onDelete: (InventoryIngredientRecord) -> Unit
) {
    if (ingredients.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No ingredients found matching filter", fontSize = 12.sp, color = TextSecondary)
        }
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(ingredients, key = { it.id }) { ing ->
                val isOut = ing.currentStock <= 0
                val isLow = ing.currentStock <= ing.reorderLevel

                OwnerCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(ing.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                Text("${ing.category} • Storage: ${ing.storageLocation}", fontSize = 11.sp, color = TextSecondary)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    "${ing.currentStock} ${ing.unit}",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Black,
                                    color = if (isOut) DangerRed else (if (isLow) WarningYellow else TextPrimary)
                                )
                                Surface(
                                    color = if (isOut) DangerRed.copy(alpha = 0.15f) else (if (isLow) WarningYellow.copy(alpha = 0.15f) else SuccessGreen.copy(alpha = 0.15f)),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        if (isOut) "Out of Stock" else (if (isLow) "Low Stock" else "In Stock"),
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isOut) DangerRed else (if (isLow) WarningYellow else SuccessGreen),
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Reorder: ${ing.reorderLevel} ${ing.unit}", fontSize = 10.sp, color = TextSecondary)
                            Text("Cost: ${RevenueCalculator.formatPaise(ing.purchaseCost)}/${ing.unit}", fontSize = 10.sp, color = TextSecondary)
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        HorizontalDivider(color = DividerStroke)
                        Spacer(modifier = Modifier.height(6.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { onEdit(ing) },
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(12.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Edit", fontSize = 11.sp)
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            IconButton(onClick = { onDelete(ing) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = DangerRed, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RecipesMapView(recipes: List<InventoryRecipeRecord>) {
    if (recipes.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No recipe mappings defined yet", fontSize = 12.sp, color = TextSecondary)
        }
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(recipes, key = { it.id }) { rec ->
                OwnerCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(rec.menuItemName, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                            Text(RevenueCalculator.formatPaise(rec.costPerServing), fontSize = 13.sp, fontWeight = FontWeight.Black, color = TerracottaOrange)
                        }
                        Text("${rec.ingredients.size} constituent ingredients • Yield: ${rec.yield} serving", fontSize = 11.sp, color = TextSecondary)
                        Spacer(modifier = Modifier.height(8.dp))
                        rec.ingredients.forEach { ing ->
                            Text("• ${ing.ingredientName}: ${ing.quantity} ${ing.unit}", fontSize = 11.sp, color = TextPrimary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MovementsLogView(movements: List<StockMovementRecord>) {
    val context = LocalContext.current
    if (movements.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No stock movement audit records found", fontSize = 12.sp, color = TextSecondary)
        }
    } else {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.End
            ) {
                OutlinedButton(
                    onClick = {
                        val csv = buildString {
                            appendLine("Timestamp,Ingredient,Change,Type,Reason,PerformedBy")
                            movements.forEach { m ->
                                appendLine("${m.timestamp},${m.ingredientName},${m.change},${m.type},${m.reason},${m.performedBy}")
                            }
                        }
                        val shareIntent = Intent().apply {
                            action = Intent.ACTION_SEND
                            putExtra(Intent.EXTRA_TEXT, csv)
                            type = "text/csv"
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Export Movements CSV"))
                    },
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Export CSV", fontSize = 11.sp)
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(movements, key = { it.id }) { mv ->
                    OwnerCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(mv.ingredientName, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                Text("${mv.type.uppercase()} • ${mv.reason.ifBlank { "Audit adjustment" }}", fontSize = 11.sp, color = TextSecondary)
                                Text("${mv.timestamp.take(16).replace("T", " ")} • By ${mv.performedBy}", fontSize = 10.sp, color = TextSecondary)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    "${if (mv.change > 0) "+" else ""}${mv.change} ${mv.unit}",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Black,
                                    color = if (mv.change >= 0) SuccessGreen else DangerRed
                                )
                                if (mv.totalValuePaise > 0L) {
                                    Text(
                                        RevenueCalculator.formatPaise(mv.totalValuePaise.toDouble()),
                                        fontSize = 10.sp,
                                        color = TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VendorDirectoryView(
    suppliers: List<SupplierRecord>,
    purchaseOrders: List<PurchaseOrderRecord>,
    onAddSupplier: () -> Unit,
    onEditSupplier: (SupplierRecord) -> Unit,
    onDeleteSupplier: (String) -> Unit,
    onCreatePoForSupplier: (SupplierRecord) -> Unit
) {
    var search by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("all") }

    val filtered = remember(suppliers, search, statusFilter) {
        suppliers.filter { sup ->
            val q = search.trim()
            val matchQ = q.isBlank() || sup.name.contains(q, true) || sup.contactPerson.contains(q, true) || sup.phone.contains(q, true) || sup.gstNumber.contains(q, true)
            val matchS = when (statusFilter) {
                "active" -> sup.active
                "inactive" -> !sup.active
                else -> true
            }
            matchQ && matchS
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Vendor Directory (${suppliers.size})", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Button(
                    onClick = onAddSupplier,
                    colors = ButtonDefaults.buttonColors(containerColor = TerracottaOrange),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add Vendor", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Search vendor name, contact, phone, GST...", fontSize = 12.sp) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp)
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("all" to "All (${suppliers.size})", "active" to "Active", "inactive" to "Inactive").forEach { (key, label) ->
                    FilterChip(
                        selected = statusFilter == key,
                        onClick = { statusFilter = key },
                        label = { Text(label, fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = TerracottaOrange, selectedLabelColor = Color.White)
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No vendors match your filter", fontSize = 12.sp, color = TextSecondary)
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filtered, key = { it.id }) { sup ->
                    val supPoCount = purchaseOrders.count { it.supplierId == sup.id }
                    OwnerCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(sup.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                    if (sup.companyName.isNotBlank()) {
                                        Text(sup.companyName, fontSize = 11.sp, color = TextSecondary)
                                    }
                                }
                                Surface(
                                    color = if (sup.active) SuccessGreenLight else ErrorRedLight,
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        if (sup.active) "ACTIVE" else "INACTIVE",
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (sup.active) SuccessGreen else ErrorRed,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                "Contact: ${sup.contactPerson.ifBlank { "N/A" }} • Phone: ${sup.phone.ifBlank { "N/A" }}",
                                fontSize = 11.sp,
                                color = TextSecondary
                            )
                            Text(
                                "${sup.paymentTerms} • Lead: ${sup.leadTimeDays}d • ${sup.deliverySchedule} • ★ ${sup.rating} • $supPoCount POs",
                                fontSize = 10.5.sp,
                                color = TextSecondary
                            )
                            if (sup.gstNumber.isNotBlank()) {
                                Text("GSTIN: ${sup.gstNumber}", fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                            }
                            HorizontalDivider(color = DividerStroke)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedButton(
                                        onClick = { onEditSupplier(sup) },
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text("Edit", fontSize = 11.sp)
                                    }
                                    Button(
                                        onClick = { onCreatePoForSupplier(sup) },
                                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text("+ Create PO", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                IconButton(onClick = { onDeleteSupplier(sup.id) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = DangerRed, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ExpiryMonitorView(ingredients: List<InventoryIngredientRecord>) {
    val withExpiry = ingredients.filter { it.expiryDate.isNotBlank() }

    if (withExpiry.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No ingredients configured with expiration tracking", fontSize = 12.sp, color = TextSecondary)
        }
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(withExpiry, key = { it.id }) { ing ->
                OwnerCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(ing.name, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                            Text("Current Stock: ${ing.currentStock} ${ing.unit}", fontSize = 11.sp, color = TextSecondary)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Expires: ${ing.expiryDate}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                            Surface(color = InfoBlue.copy(alpha = 0.15f), shape = RoundedCornerShape(6.dp)) {
                                Text("Monitored", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = InfoBlue, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun WasteLogsListView(wasteLogs: List<WasteLogRecord>) {
    if (wasteLogs.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No kitchen waste logs recorded", fontSize = 12.sp, color = TextSecondary)
        }
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(wasteLogs, key = { it.id }) { wl ->
                OwnerCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(wl.ingredientName, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                            Text("Quantity: ${wl.quantity} ${wl.unit} • Reason: ${wl.reason}", fontSize = 11.sp, color = TextSecondary)
                            if (wl.notes.isNotBlank()) {
                                Text("Notes: ${wl.notes}", fontSize = 10.sp, color = TextSecondary)
                            }
                        }
                        if (wl.cost > 0) {
                            Text("- ${RevenueCalculator.formatPaise(wl.cost)}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = DangerRed)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ReplenishmentSuggestionsView(
    ingredients: List<InventoryIngredientRecord>,
    onQuickCreatePo: (InventoryIngredientRecord, Double) -> Unit = { _, _ -> }
) {
    val lowStock = ingredients.filter { it.currentStock <= it.reorderLevel }

    if (lowStock.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("All ingredient stock levels are adequate. No purchase orders suggested.", fontSize = 12.sp, color = SuccessGreen)
        }
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(lowStock, key = { it.id }) { ing ->
                val suggestedOrder = maxOf(1.0, ing.maxStock - ing.currentStock)
                val estCostPaise = suggestedOrder * ing.purchaseCost

                OwnerCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(ing.name, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                            Text("Suggested: +$suggestedOrder ${ing.unit}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TerracottaOrange)
                        }
                        Text("Current: ${ing.currentStock} ${ing.unit} (Threshold: ${ing.reorderLevel} ${ing.unit})", fontSize = 11.sp, color = TextSecondary)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Est. Cost: ${RevenueCalculator.formatPaise(estCostPaise)}", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                            Button(
                                onClick = { onQuickCreatePo(ing, suggestedOrder) },
                                colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("Quick Create PO", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddEditIngredientDialog(
    ingredient: InventoryIngredientRecord?,
    suppliers: List<SupplierRecord>,
    onDismiss: () -> Unit,
    onSave: (InventoryIngredientRecord) -> Unit
) {
    var name by remember { mutableStateOf(ingredient?.name ?: "") }
    var category by remember { mutableStateOf(ingredient?.category ?: "Vegetables") }
    var currentStock by remember { mutableStateOf(ingredient?.currentStock?.toString() ?: "10") }
    var unit by remember { mutableStateOf(ingredient?.unit ?: "kg") }
    var minStock by remember { mutableStateOf(ingredient?.minStock?.toString() ?: "5") }
    var maxStock by remember { mutableStateOf(ingredient?.maxStock?.toString() ?: "50") }
    var reorderLevel by remember { mutableStateOf(ingredient?.reorderLevel?.toString() ?: "10") }
    var purchaseCostRupees by remember {
        mutableStateOf(
            if (ingredient != null && ingredient.purchaseCost > 0) {
                String.format(Locale.US, "%.2f", ingredient.purchaseCost / 100.0)
            } else "50"
        )
    }
    var storageLocation by remember { mutableStateOf(ingredient?.storageLocation ?: "Pantry") }
    var expiryDate by remember { mutableStateOf(ingredient?.expiryDate ?: "") }

    val categories = listOf("Vegetables", "Meat", "Dairy", "Dry Goods", "Beverages", "Spices", "Bakery", "Other")

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(16.dp), color = SurfaceWhite, modifier = Modifier.padding(16.dp)) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    if (ingredient == null) "Register New Ingredient" else "Edit ${ingredient.name}",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = TextPrimary
                )

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Ingredient Name *") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                Text("Category", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    categories.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = TerracottaOrange, selectedLabelColor = Color.White)
                        )
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = currentStock,
                        onValueChange = { currentStock = it.filter { c -> c.isDigit() || c == '.' } },
                        label = { Text("Current Stock") },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    )
                    OutlinedTextField(
                        value = unit,
                        onValueChange = { unit = it },
                        label = { Text("Unit (kg, g, L)") },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = reorderLevel,
                        onValueChange = { reorderLevel = it.filter { c -> c.isDigit() || c == '.' } },
                        label = { Text("Reorder Level") },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    )
                    OutlinedTextField(
                        value = purchaseCostRupees,
                        onValueChange = { purchaseCostRupees = it.filter { c -> c.isDigit() || c == '.' } },
                        label = { Text("Cost (₹/unit)") },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    )
                }

                OutlinedTextField(
                    value = storageLocation,
                    onValueChange = { storageLocation = it },
                    label = { Text("Storage Location (Fridge, Pantry)") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                OutlinedTextField(
                    value = expiryDate,
                    onValueChange = { expiryDate = it },
                    label = { Text("Expiry Date (YYYY-MM-DD)") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (name.isNotBlank()) {
                                val costInPaise = ((purchaseCostRupees.toDoubleOrNull() ?: 0.0) * 100.0).roundToLong().toDouble()
                                onSave(
                                    InventoryIngredientRecord(
                                        id = ingredient?.id ?: "",
                                        name = name.trim(),
                                        category = category,
                                        currentStock = currentStock.toDoubleOrNull() ?: 0.0,
                                        unit = unit.trim(),
                                        minStock = minStock.toDoubleOrNull() ?: 5.0,
                                        maxStock = maxStock.toDoubleOrNull() ?: 50.0,
                                        reorderLevel = reorderLevel.toDoubleOrNull() ?: 10.0,
                                        purchaseCost = costInPaise,
                                        storageLocation = storageLocation.trim(),
                                        expiryDate = expiryDate.trim(),
                                        tenantId = ingredient?.tenantId ?: ""
                                    )
                                )
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = TerracottaOrange)
                    ) {
                        Text("Save Ingredient", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun AddEditSupplierDialog(
    existing: SupplierRecord? = null,
    onDismiss: () -> Unit,
    onSave: (SupplierRecord) -> Unit
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var company by remember { mutableStateOf(existing?.companyName ?: "") }
    var contact by remember { mutableStateOf(existing?.contactPerson ?: "") }
    var phone by remember { mutableStateOf(existing?.phone ?: "") }
    var email by remember { mutableStateOf(existing?.email ?: "") }
    var address by remember { mutableStateOf(existing?.address ?: "") }
    var gstNumber by remember { mutableStateOf(existing?.gstNumber ?: "") }
    var paymentTerms by remember { mutableStateOf(existing?.paymentTerms ?: "Net 15") }
    var leadTimeDays by remember { mutableStateOf((existing?.leadTimeDays ?: 2).toString()) }
    var deliverySchedule by remember { mutableStateOf(existing?.deliverySchedule ?: "Weekly") }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var active by remember { mutableStateOf(existing?.active ?: true) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(16.dp), color = SurfaceWhite, modifier = Modifier.padding(10.dp)) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(if (existing == null) "Register Vendor" else "Edit Vendor: ${existing.name}", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Vendor Name *") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp))
                OutlinedTextField(value = company, onValueChange = { company = it }, label = { Text("Registered Company Name") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = contact, onValueChange = { contact = it }, label = { Text("Contact Person") }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp))
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone") }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp))
                }
                OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = gstNumber, onValueChange = { gstNumber = it.uppercase() }, label = { Text("GST / Tax ID") }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp))
                    OutlinedTextField(value = paymentTerms, onValueChange = { paymentTerms = it }, label = { Text("Terms (Net 15)") }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = leadTimeDays, onValueChange = { leadTimeDays = it.filter { c -> c.isDigit() } }, label = { Text("Lead Time (Days)") }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp))
                    OutlinedTextField(value = deliverySchedule, onValueChange = { deliverySchedule = it }, label = { Text("Schedule") }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp))
                }
                OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Vendor Address") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp))
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Vendor Active", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    Switch(checked = active, onCheckedChange = { active = it })
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (name.isNotBlank()) {
                                onSave(
                                    SupplierRecord(
                                        id = existing?.id ?: "",
                                        name = name.trim(),
                                        companyName = company.trim(),
                                        contactPerson = contact.trim(),
                                        phone = phone.trim(),
                                        email = email.trim(),
                                        address = address.trim(),
                                        gstNumber = gstNumber.trim(),
                                        paymentTerms = paymentTerms.ifBlank { "Net 15" },
                                        deliverySchedule = deliverySchedule.ifBlank { "Weekly" },
                                        leadTimeDays = leadTimeDays.toIntOrNull() ?: 2,
                                        rating = existing?.rating ?: 5,
                                        notes = notes.trim(),
                                        active = active,
                                        category = existing?.category ?: "General",
                                        tenantId = existing?.tenantId ?: ""
                                    )
                                )
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = TerracottaOrange)
                    ) {
                        Text("Save Vendor", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecordWasteDialog(
    ingredients: List<InventoryIngredientRecord>,
    onDismiss: () -> Unit,
    onRecord: (String, String, Double, String, String, String, Double) -> Unit
) {
    var selectedId by remember { mutableStateOf(ingredients.firstOrNull()?.id ?: "") }
    var quantity by remember { mutableStateOf("1") }
    var reason by remember { mutableStateOf("Spoilage") }
    var notes by remember { mutableStateOf("") }

    val reasons = listOf("Spoilage", "Expired", "Damaged", "Spill", "Preparation Loss")
    val sel = ingredients.find { it.id == selectedId }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(16.dp), color = SurfaceWhite, modifier = Modifier.padding(16.dp)) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Record Kitchen Spoilage / Waste", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = DangerRed)

                Text("Select Ingredient", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ingredients.take(12).forEach { ing ->
                        FilterChip(
                            selected = selectedId == ing.id,
                            onClick = { selectedId = ing.id },
                            label = { Text(ing.name) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = TerracottaOrange, selectedLabelColor = Color.White)
                        )
                    }
                }

                if (sel != null) {
                    Text("Available: ${sel.currentStock} ${sel.unit} • Unit Cost: ${RevenueCalculator.formatPaise(sel.purchaseCost)}", fontSize = 11.sp, color = TextSecondary)
                }

                OutlinedTextField(
                    value = quantity,
                    onValueChange = { quantity = it.filter { c -> c.isDigit() || c == '.' } },
                    label = { Text("Waste Quantity (${sel?.unit ?: "units"})") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                Text("Waste Reason", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    reasons.forEach { r ->
                        FilterChip(
                            selected = reason == r,
                            onClick = { reason = r },
                            label = { Text(r) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = DangerRed, selectedLabelColor = Color.White)
                        )
                    }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes / Cause") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val qty = quantity.toDoubleOrNull() ?: 1.0
                            val costPaise = (sel?.purchaseCost ?: 0.0) * qty
                            if (sel != null) {
                                onRecord(sel.id, sel.name, qty, sel.unit, reason, notes, costPaise)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
                    ) {
                        Text("Record Waste", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PurchaseOrdersListView(
    purchaseOrders: List<PurchaseOrderRecord>,
    suppliers: List<SupplierRecord>,
    onNewPoClick: () -> Unit,
    onSendPo: (String) -> Unit,
    onConfirmPo: (String) -> Unit,
    onCancelPo: (String) -> Unit,
    onReceivePo: (PurchaseOrderRecord) -> Unit
) {
    val context = LocalContext.current
    var statusFilter by remember { mutableStateOf("ALL") }

    val filtered = remember(purchaseOrders, statusFilter) {
        if (statusFilter == "ALL") purchaseOrders
        else purchaseOrders.filter { it.status.equals(statusFilter, true) }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            OwnerCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Vendor Purchase Orders", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary)
                            Text(
                                if (suppliers.isEmpty()) "Add a vendor first or pick suppliers"
                                else "${purchaseOrders.size} POs • Draft, Send, Confirm & Receive GRN",
                                fontSize = 11.sp,
                                color = TextSecondary
                            )
                        }
                        Button(
                            onClick = onNewPoClick,
                            colors = ButtonDefaults.buttonColors(containerColor = TerracottaOrange),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("New PO", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("ALL", "DRAFT", "SENT", "CONFIRMED", "PARTIALLY_RECEIVED", "DELIVERED", "CANCELLED").forEach { st ->
                            FilterChip(
                                selected = statusFilter == st,
                                onClick = { statusFilter = st },
                                label = { Text(st.replace("_", " "), fontSize = 10.sp) },
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = TerracottaOrange, selectedLabelColor = Color.White)
                            )
                        }
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                OwnerCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Outlined.ShoppingBag, contentDescription = null, tint = TextMuted, modifier = Modifier.size(34.dp))
                        Text("No purchase orders in this filter", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = TextPrimary)
                        Text("Create a PO to order stock from your vendors and log Goods Receipts.", fontSize = 11.5.sp, color = TextSecondary)
                    }
                }
            }
        } else {
            items(filtered, key = { it.id }) { po ->
                val statusUpper = po.status.uppercase()
                val statusColor = when (statusUpper) {
                    "DELIVERED", "RECEIVED" -> SuccessGreen
                    "PARTIALLY_RECEIVED" -> WarningYellow
                    "SENT", "CONFIRMED" -> InfoBlue
                    "CANCELLED" -> DangerRed
                    else -> WarningYellow
                }
                OwnerCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(po.poNumber, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = TextPrimary)
                                Text("${po.supplierName} • ${po.items.size} items", fontSize = 11.5.sp, color = TextSecondary)
                            }
                            Surface(
                                color = statusColor.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.35f))
                            ) {
                                Text(
                                    statusUpper.replace("_", " "),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = statusColor,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }

                        if (po.items.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                po.items.forEach { itm ->
                                    Text(
                                        "• ${itm.ingredientName}: ${itm.receivedQuantity}/${itm.quantity} ${itm.unit} @ ${RevenueCalculator.formatPaise(itm.unitPricePaise.toDouble())}",
                                        fontSize = 11.sp,
                                        color = TextSecondary
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Total: ${RevenueCalculator.formatPaise(po.grandTotalPaise.toDouble())}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Black,
                                color = ForestGreen
                            )
                            if (po.expectedDeliveryDate.isNotBlank()) {
                                Text("ETA: ${po.expectedDeliveryDate}", fontSize = 11.sp, color = TextSecondary)
                            }
                        }

                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (statusUpper == "DRAFT") {
                                OutlinedButton(onClick = { onSendPo(po.id) }, shape = RoundedCornerShape(8.dp)) {
                                    Text("Mark Sent", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = InfoBlue)
                                }
                            }
                            if (statusUpper == "DRAFT" || statusUpper == "SENT") {
                                OutlinedButton(onClick = { onConfirmPo(po.id) }, shape = RoundedCornerShape(8.dp)) {
                                    Text("Confirm", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                }
                            }
                            if (statusUpper != "DELIVERED" && statusUpper != "RECEIVED" && statusUpper != "CANCELLED") {
                                Button(
                                    onClick = { onReceivePo(po) },
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)
                                ) {
                                    Text("Receive Stock (GRN)", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = { onCancelPo(po.id) },
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, DangerRed)
                                ) {
                                    Text("Cancel", fontSize = 11.sp, color = DangerRed)
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    val shareText = buildString {
                                        appendLine("*PURCHASE ORDER: ${po.poNumber}*")
                                        appendLine("To: ${po.supplierName}")
                                        if (po.expectedDeliveryDate.isNotBlank()) appendLine("Expected Delivery: ${po.expectedDeliveryDate}")
                                        po.items.forEachIndexed { i, itm ->
                                            appendLine("${i + 1}. ${itm.ingredientName}: ${itm.quantity} ${itm.unit} @ ${RevenueCalculator.formatPaise(itm.unitPricePaise.toDouble())}")
                                        }
                                        appendLine("Grand Total: ${RevenueCalculator.formatPaise(po.grandTotalPaise.toDouble())}")
                                    }
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, shareText)
                                    }
                                    context.startActivity(Intent.createChooser(intent, "Share Purchase Order"))
                                },
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(13.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Share", fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreatePurchaseOrderDialog(
    suppliers: List<SupplierRecord>,
    ingredients: List<InventoryIngredientRecord>,
    initialSupplier: SupplierRecord? = null,
    initialQuantities: Map<String, Double> = emptyMap(),
    onDismiss: () -> Unit,
    onSubmit: (SupplierRecord, List<PurchaseOrderItemRecord>, String, String, Boolean, Long, String, String) -> Unit
) {
    var selectedSupplier by remember(initialSupplier) { mutableStateOf(initialSupplier ?: suppliers.firstOrNull()) }
    var expectedDate by remember { mutableStateOf("") }
    var deliveryChargeRupees by remember { mutableStateOf("0") }
    var taxRateText by remember { mutableStateOf("5") }
    var deliveryAddress by remember { mutableStateOf("") }
    var supplierInstructions by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var draftItems by remember(initialQuantities) { mutableStateOf(initialQuantities) }
    var customUnitPricesRupees by remember {
        mutableStateOf(
            ingredients.associate { ing ->
                val rs = if (ing.purchaseCost > 0) ing.purchaseCost / 100.0 else 50.0
                ing.id to String.format(Locale.US, "%.2f", rs)
            }
        )
    }

    val taxRateVal = taxRateText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 5.0
    val selectedPoItems = remember(ingredients, draftItems, customUnitPricesRupees, taxRateVal) {
        draftItems.mapNotNull { (ingId, qty) ->
            val ing = ingredients.find { it.id == ingId }
            if (ing != null && qty > 0.0) {
                val unitRupees = customUnitPricesRupees[ing.id]?.toDoubleOrNull() ?: (ing.purchaseCost / 100.0)
                val unitPaise = (unitRupees * 100.0).roundToLong().coerceAtLeast(100L)
                PurchaseOrderItemRecord(
                    ingredientId = ing.id,
                    ingredientName = ing.name,
                    unit = ing.unit,
                    quantity = qty,
                    unitPricePaise = unitPaise,
                    taxRate = taxRateVal
                )
            } else null
        }
    }
    val deliveryChargePaise = ((deliveryChargeRupees.toDoubleOrNull() ?: 0.0) * 100.0).roundToLong().coerceAtLeast(0L)
    val poTotals = remember(selectedPoItems, deliveryChargePaise) {
        PurchaseOrderCalculator.calculateTotals(selectedPoItems, deliveryChargePaise)
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = SurfaceWhite,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 650.dp)
                .padding(4.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Create Purchase Order", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)

                if (suppliers.isEmpty()) {
                    Text("Please add at least one vendor in Vendor Directory first.", fontSize = 12.sp, color = DangerRed)
                } else {
                    Text("Select Vendor", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        suppliers.take(12).forEach { sup ->
                            FilterChip(
                                selected = selectedSupplier?.id == sup.id,
                                onClick = { selectedSupplier = sup },
                                label = { Text(sup.name, fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = TerracottaOrange, selectedLabelColor = Color.White)
                            )
                        }
                    }
                }

                Text("Select Ingredients, Qty & Price (₹)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 210.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ingredients.take(25).forEach { ing ->
                        val qty = draftItems[ing.id] ?: 0.0
                        val unitPriceText = customUnitPricesRupees[ing.id] ?: "50.00"
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (qty > 0.0) TerracottaOrangeLight.copy(alpha = 0.45f) else CreamBeige,
                            border = BorderStroke(1.dp, if (qty > 0.0) TerracottaOrange else DividerStroke)
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(ing.name, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = TextPrimary)
                                        Text("Stock: ${ing.currentStock} ${ing.unit}", fontSize = 10.5.sp, color = TextSecondary)
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        IconButton(
                                            onClick = {
                                                val next = (qty - 5.0).coerceAtLeast(0.0)
                                                draftItems = if (next <= 0.0) draftItems - ing.id else draftItems + (ing.id to next)
                                            },
                                            modifier = Modifier.size(26.dp)
                                        ) {
                                            Icon(Icons.Default.RemoveCircleOutline, contentDescription = "Decrease", tint = TerracottaOrange, modifier = Modifier.size(18.dp))
                                        }
                                        Text("${qty.toInt()}", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = TextPrimary)
                                        IconButton(
                                            onClick = { draftItems = draftItems + (ing.id to (qty + 5.0)) },
                                            modifier = Modifier.size(26.dp)
                                        ) {
                                            Icon(Icons.Default.AddCircle, contentDescription = "Increase", tint = TerracottaOrange, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                                if (qty > 0.0) {
                                    OutlinedTextField(
                                        value = unitPriceText,
                                        onValueChange = { v ->
                                            customUnitPricesRupees = customUnitPricesRupees + (ing.id to v.filter { c -> c.isDigit() || c == '.' })
                                        },
                                        label = { Text("Unit Price (₹/${ing.unit})", fontSize = 10.sp) },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = taxRateText,
                        onValueChange = { taxRateText = it.filter { c -> c.isDigit() || c == '.' } },
                        label = { Text("GST %") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    )
                    OutlinedTextField(
                        value = deliveryChargeRupees,
                        onValueChange = { deliveryChargeRupees = it.filter { c -> c.isDigit() || c == '.' } },
                        label = { Text("Delivery Fee (₹)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    )
                }

                OutlinedTextField(
                    value = expectedDate,
                    onValueChange = { expectedDate = it },
                    label = { Text("Expected Delivery (YYYY-MM-DD)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )
                OutlinedTextField(
                    value = deliveryAddress,
                    onValueChange = { deliveryAddress = it },
                    label = { Text("Kitchen Delivery Address") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )
                OutlinedTextField(
                    value = supplierInstructions,
                    onValueChange = { supplierInstructions = it },
                    label = { Text("Supplier Instructions") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Internal PO Notes") },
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
                            Text("Subtotal + GST + Delivery", fontSize = 11.sp, color = TextSecondary)
                            Text(
                                "${RevenueCalculator.formatPaise(poTotals.subtotalPaise.toDouble())} + ${RevenueCalculator.formatPaise(poTotals.taxTotalPaise.toDouble())}",
                                fontSize = 11.sp,
                                color = TextPrimary
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Grand Total", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                            Text(RevenueCalculator.formatPaise(poTotals.grandTotalPaise.toDouble()), fontSize = 13.sp, fontWeight = FontWeight.Black, color = ForestGreen)
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
                    Spacer(modifier = Modifier.width(6.dp))
                    OutlinedButton(
                        onClick = {
                            val sup = selectedSupplier
                            if (sup != null && selectedPoItems.isNotEmpty()) {
                                onSubmit(sup, selectedPoItems, expectedDate, notes, false, deliveryChargePaise, deliveryAddress, supplierInstructions)
                            }
                        },
                        enabled = selectedSupplier != null && selectedPoItems.isNotEmpty()
                    ) {
                        Text("Save Draft", fontSize = 11.sp)
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Button(
                        onClick = {
                            val sup = selectedSupplier
                            if (sup != null && selectedPoItems.isNotEmpty()) {
                                onSubmit(sup, selectedPoItems, expectedDate, notes, true, deliveryChargePaise, deliveryAddress, supplierInstructions)
                            }
                        },
                        enabled = selectedSupplier != null && selectedPoItems.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = TerracottaOrange)
                    ) {
                        Text("Send PO", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun ReceivePurchaseOrderDialog(
    po: PurchaseOrderRecord,
    onDismiss: () -> Unit,
    onConfirm: (String, String, Map<String, Double>, String, String) -> Unit
) {
    var invoiceNumber by remember { mutableStateOf("") }
    var batchNumber by remember { mutableStateOf("BATCH-${System.currentTimeMillis().toString(36).uppercase()}") }
    var expiryDate by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var qtyTextByIngId by remember(po.id) {
        mutableStateOf(
            po.items.associate { item ->
                val rem = (item.quantity - item.receivedQuantity).coerceAtLeast(0.0)
                item.ingredientId to rem.toString()
            }
        )
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = SurfaceWhite,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 600.dp)
                .padding(8.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Receive Goods (GRN Check-In)", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
                Text("${po.poNumber} • Vendor: ${po.supplierName}", fontSize = 12.sp, color = TextSecondary)

                Text("Quantities Received Now (supports partial check-in):", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                po.items.forEach { item ->
                    val rem = (item.quantity - item.receivedQuantity).coerceAtLeast(0.0)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.ingredientName, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                            Text("Remaining: $rem ${item.unit} (of ${item.quantity})", fontSize = 10.sp, color = TextSecondary)
                        }
                        OutlinedTextField(
                            value = qtyTextByIngId[item.ingredientId] ?: "",
                            onValueChange = { v ->
                                qtyTextByIngId = qtyTextByIngId + (item.ingredientId to v.filter { c -> c.isDigit() || c == '.' })
                            },
                            label = { Text(item.unit, fontSize = 10.sp) },
                            singleLine = true,
                            modifier = Modifier.width(96.dp),
                            shape = RoundedCornerShape(8.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = invoiceNumber,
                    onValueChange = { invoiceNumber = it },
                    label = { Text("Vendor Invoice #") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = batchNumber,
                        onValueChange = { batchNumber = it },
                        label = { Text("Batch #") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    )
                    OutlinedTextField(
                        value = expiryDate,
                        onValueChange = { expiryDate = it },
                        label = { Text("Expiry (YYYY-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    )
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Receipt Inspection Notes") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val qtyMap = po.items.associate { it.ingredientId to (qtyTextByIngId[it.ingredientId]?.toDoubleOrNull() ?: 0.0) }
                            onConfirm(invoiceNumber, notes, qtyMap, batchNumber, expiryDate)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)
                    ) {
                        Text("Confirm Goods Receipt", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
