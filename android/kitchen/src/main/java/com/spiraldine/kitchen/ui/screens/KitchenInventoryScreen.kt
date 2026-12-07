package com.spiraldine.kitchen.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.NorthEast
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SouthEast
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.spiraldine.kitchen.data.model.StockIngredient
import com.spiraldine.kitchen.data.model.StockMovement
import com.spiraldine.kitchen.theme.BorderLight
import com.spiraldine.kitchen.theme.CreamBeige
import com.spiraldine.kitchen.theme.CreamSoftPill
import com.spiraldine.kitchen.theme.ErrorRed
import com.spiraldine.kitchen.theme.ErrorRedLight
import com.spiraldine.kitchen.theme.ForestGreen
import com.spiraldine.kitchen.theme.ForestGreenLight
import com.spiraldine.kitchen.theme.SuccessGreen
import com.spiraldine.kitchen.theme.SuccessGreenLight
import com.spiraldine.kitchen.theme.SurfaceWhite
import com.spiraldine.kitchen.theme.TerracottaOrange
import com.spiraldine.kitchen.theme.TerracottaOrangeLight
import com.spiraldine.kitchen.theme.TextMuted
import com.spiraldine.kitchen.theme.TextPrimary
import com.spiraldine.kitchen.theme.TextSecondary
import com.spiraldine.kitchen.theme.WarmCreamBackground
import com.spiraldine.kitchen.theme.WarningAmber
import com.spiraldine.kitchen.theme.WarningAmberLight
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun KitchenInventoryScreen(
    ingredients: List<StockIngredient>,
    movements: List<StockMovement>,
    onAddIngredient: (
        name: String,
        category: String,
        unit: String,
        currentStock: Double,
        minStock: Double,
        reorderLevel: Double,
        storageLocation: String,
        purchaseCost: Double
    ) -> Unit,
    onRecordStockAction: (ingredient: StockIngredient, quantity: Double, actionType: String, reason: String) -> Unit,
    onSeedPantryEssentials: () -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("ALL") } // ALL | IN_STOCK | LOW_STOCK | OUT_OF_STOCK
    var showAddDialog by remember { mutableStateOf(false) }
    var showLedgerDialog by remember { mutableStateOf(false) }
    var actionTarget by remember { mutableStateOf<Pair<StockIngredient, String>?>(null) }

    val healthyCount = ingredients.count { it.status == "healthy" }
    val lowCount = ingredients.count { it.status == "low" || it.status == "critical" }
    val outCount = ingredients.count { it.status == "out_of_stock" }

    val filteredIngredients = remember(ingredients, searchQuery, statusFilter) {
        ingredients.filter { item ->
            val matchesStatus = when (statusFilter) {
                "IN_STOCK" -> item.status == "healthy"
                "LOW_STOCK" -> item.status == "low" || item.status == "critical"
                "OUT_OF_STOCK" -> item.status == "out_of_stock"
                else -> true
            }
            val matchesSearch = searchQuery.isBlank() ||
                item.name.contains(searchQuery, ignoreCase = true) ||
                item.category.contains(searchQuery, ignoreCase = true) ||
                item.storageLocation.contains(searchQuery, ignoreCase = true)
            matchesStatus && matchesSearch
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(WarmCreamBackground),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Hero Header Card (Web Screenshot 6 Parity)
        item {
            Surface(
                color = SurfaceWhite,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, BorderLight),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Surface(
                        color = TerracottaOrangeLight,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "KITCHEN OPERATIONAL STOCK MASTER",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = TerracottaOrange,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Inventory & Ingredients",
                        fontSize = 24.sp,
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Real-time ingredient tracking, usage deductions, delivery check-ins, and spoilage logging.",
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showLedgerDialog = true },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, BorderLight),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.History, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Ledger (${movements.size})",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                        }
                        Button(
                            onClick = { showAddDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, tint = SurfaceWhite, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Add Ingredient",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = SurfaceWhite
                            )
                        }
                    }

                    if (ingredients.isEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = onSeedPantryEssentials,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, ForestGreen),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = ForestGreen, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Seed 12 Pantry Essentials",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = ForestGreen
                            )
                        }
                    }
                }
            }
        }

        // 2x2 KPI Filter Cards
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    InventoryKpiCard(
                        title = "TOTAL INGREDIENTS",
                        count = ingredients.size,
                        subtitle = "Across all categories",
                        icon = Icons.Default.Inventory2,
                        accent = TextPrimary,
                        iconBg = CreamSoftPill,
                        selected = statusFilter == "ALL",
                        onClick = { statusFilter = "ALL" },
                        modifier = Modifier.weight(1f)
                    )
                    InventoryKpiCard(
                        title = "IN STOCK (HEALTHY)",
                        count = healthyCount,
                        subtitle = "Above reorder buffer",
                        icon = Icons.Default.CheckCircle,
                        accent = SuccessGreen,
                        iconBg = SuccessGreenLight,
                        selected = statusFilter == "IN_STOCK",
                        onClick = { statusFilter = "IN_STOCK" },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    InventoryKpiCard(
                        title = "LOW STOCK ALERTS",
                        count = lowCount,
                        subtitle = "Below minimum buffer",
                        icon = Icons.Default.WarningAmber,
                        accent = WarningAmber,
                        iconBg = WarningAmberLight,
                        selected = statusFilter == "LOW_STOCK",
                        onClick = { statusFilter = "LOW_STOCK" },
                        modifier = Modifier.weight(1f)
                    )
                    InventoryKpiCard(
                        title = "OUT OF STOCK",
                        count = outCount,
                        subtitle = "Reorder required",
                        icon = Icons.Default.Close,
                        accent = ErrorRed,
                        iconBg = ErrorRedLight,
                        selected = statusFilter == "OUT_OF_STOCK",
                        onClick = { statusFilter = "OUT_OF_STOCK" },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Search + Quick Filter Strip
        item {
            Surface(
                color = SurfaceWhite,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, BorderLight),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search ingredient, category, or storage...", fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ForestGreen,
                            unfocusedBorderColor = BorderLight
                        )
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            Triple("ALL", "All (${ingredients.size})", ForestGreen),
                            Triple("IN_STOCK", "In Stock ($healthyCount)", SuccessGreen),
                            Triple("LOW_STOCK", "Low Stock ($lowCount)", WarningAmber),
                            Triple("OUT_OF_STOCK", "Out of Stock ($outCount)", ErrorRed)
                        ).forEach { (key, label, color) ->
                            val selected = statusFilter == key
                            Surface(
                                onClick = { statusFilter = key },
                                color = if (selected) color else SurfaceWhite,
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, if (selected) color else BorderLight)
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected) SurfaceWhite else TextPrimary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (filteredIngredients.isEmpty()) {
            item {
                Surface(
                    color = SurfaceWhite,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, BorderLight),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Default.Inventory2, contentDescription = null, tint = TextMuted, modifier = Modifier.size(34.dp))
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("No matching ingredients", fontWeight = FontWeight.Bold, color = TextPrimary)
                        Text("Try clearing filters or add a new kitchen ingredient.", fontSize = 12.sp, color = TextSecondary)
                    }
                }
            }
        } else {
            items(filteredIngredients, key = { it.id }) { ingredient ->
                IngredientCard(
                    ingredient = ingredient,
                    onAction = { act -> actionTarget = ingredient to act }
                )
            }
        }
    }

    actionTarget?.let { (ingredient, actionType) ->
        StockActionDialog(
            ingredient = ingredient,
            actionType = actionType,
            onDismiss = { actionTarget = null },
            onConfirm = { qty, reason ->
                onRecordStockAction(ingredient, qty, actionType, reason)
                actionTarget = null
            }
        )
    }

    if (showAddDialog) {
        AddIngredientDialog(
            onDismiss = { showAddDialog = false },
            onAdd = { name, cat, unit, curr, min, reorder, loc, cost ->
                onAddIngredient(name, cat, unit, curr, min, reorder, loc, cost)
                showAddDialog = false
            }
        )
    }

    if (showLedgerDialog) {
        StockMovementLedgerDialog(
            movements = movements,
            onDismiss = { showLedgerDialog = false }
        )
    }
}

@Composable
private fun InventoryKpiCard(
    title: String,
    count: Int,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    iconBg: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = SurfaceWhite,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) accent else BorderLight),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = TextMuted)
                Spacer(modifier = Modifier.height(4.dp))
                Text(count.toString(), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = accent)
                Text(subtitle, fontSize = 10.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Surface(
                color = iconBg,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.size(34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun IngredientCard(
    ingredient: StockIngredient,
    onAction: (String) -> Unit
) {
    val (statusLabel, statusColor, statusBg) = when (ingredient.status) {
        "out_of_stock" -> Triple("OUT OF STOCK", ErrorRed, ErrorRedLight)
        "critical" -> Triple("CRITICAL", ErrorRed, ErrorRedLight)
        "low" -> Triple("LOW STOCK", WarningAmber, WarningAmberLight)
        else -> Triple("IN STOCK", SuccessGreen, SuccessGreenLight)
    }

    val denom = if (ingredient.reorderLevel > 0.0) ingredient.reorderLevel else (ingredient.minimumStock * 2.0).coerceAtLeast(10.0)
    val progress = (ingredient.currentStock / denom).toFloat().coerceIn(0f, 1f)

    Surface(
        color = SurfaceWhite,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, BorderLight),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = ingredient.name,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                Surface(color = statusBg, shape = RoundedCornerShape(6.dp)) {
                    Text(
                        text = statusLabel,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(color = CreamSoftPill, shape = RoundedCornerShape(6.dp)) {
                    Text(
                        text = ingredient.category,
                        fontSize = 11.sp,
                        color = TextSecondary,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.LocationOn, contentDescription = null, tint = TerracottaOrange, modifier = Modifier.size(12.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(ingredient.storageLocation, fontSize = 11.sp, color = TextSecondary)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Inset Box matching Web Screenshot 6
            Surface(
                color = WarmCreamBackground,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, BorderLight),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Column {
                            Text("CURRENT AVAILABLE", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = TextMuted)
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    text = formatStockNum(ingredient.currentStock),
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (ingredient.status == "healthy") TextPrimary else statusColor
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = ingredient.unit.uppercase(),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextSecondary,
                                    modifier = Modifier.padding(bottom = 2.dp)
                                )
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Min: ${formatStockNum(ingredient.minimumStock)} ${ingredient.unit}", fontSize = 11.sp, color = TextSecondary)
                            Text("Reorder: ${formatStockNum(ingredient.reorderLevel)} ${ingredient.unit}", fontSize = 11.sp, color = TextSecondary)
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = statusColor,
                        trackColor = CreamSoftPill
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 4 Quick Stock Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StockBtn("Receive", Icons.Default.SouthEast, SuccessGreen, Modifier.weight(1f)) { onAction("receive") }
                StockBtn("Deduct", Icons.Default.NorthEast, ForestGreen, Modifier.weight(1f)) { onAction("deduct") }
                StockBtn("Waste", Icons.Default.DeleteOutline, ErrorRed, Modifier.weight(1f)) { onAction("waste") }
                StockBtn("Adjust", Icons.Default.Tune, TextPrimary, Modifier.weight(1f)) { onAction("adjust") }
            }
        }
    }
}

@Composable
private fun StockBtn(
    label: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = WarmCreamBackground,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, BorderLight),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(14.dp))
            Spacer(modifier = Modifier.height(2.dp))
            Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = tint)
        }
    }
}

@Composable
private fun StockActionDialog(
    ingredient: StockIngredient,
    actionType: String,
    onDismiss: () -> Unit,
    onConfirm: (quantity: Double, reason: String) -> Unit
) {
    var qtyText by remember { mutableStateOf(if (actionType == "adjust") formatStockNum(ingredient.currentStock) else "") }
    var reason by remember {
        mutableStateOf(
            when (actionType) {
                "receive" -> "Purchase Delivery"
                "deduct" -> "Daily Kitchen Prep"
                "waste" -> "Spoilage"
                else -> "Physical Stock Count"
            }
        )
    }

    val title = when (actionType) {
        "receive" -> "Receive Stock • ${ingredient.name}"
        "deduct" -> "Deduct Usage • ${ingredient.name}"
        "waste" -> "Log Waste • ${ingredient.name}"
        else -> "Adjust Count • ${ingredient.name}"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceWhite,
        title = { Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Current stock: ${formatStockNum(ingredient.currentStock)} ${ingredient.unit}",
                    fontSize = 12.sp,
                    color = TextSecondary
                )
                OutlinedTextField(
                    value = qtyText,
                    onValueChange = { qtyText = it },
                    label = { Text(if (actionType == "adjust") "New Total (${ingredient.unit})" else "Quantity (${ingredient.unit})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Reason / Note") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            val parsed = qtyText.toDoubleOrNull()
            Button(
                onClick = { if (parsed != null) onConfirm(parsed, reason) },
                enabled = parsed != null && (actionType == "adjust" || parsed > 0),
                colors = ButtonDefaults.buttonColors(containerColor = if (actionType == "waste") ErrorRed else ForestGreen)
            ) {
                Text("Confirm", color = SurfaceWhite)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun AddIngredientDialog(
    onDismiss: () -> Unit,
    onAdd: (String, String, String, Double, Double, Double, String, Double) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Vegetables") }
    var unit by remember { mutableStateOf("kg") }
    var currentStock by remember { mutableStateOf("10") }
    var minStock by remember { mutableStateOf("3") }
    var reorderLevel by remember { mutableStateOf("6") }
    var storage by remember { mutableStateOf("Fridge") }
    var cost by remember { mutableStateOf("0") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceWhite,
        title = { Text("Add Kitchen Ingredient", fontWeight = FontWeight.Bold, color = TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Ingredient Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Category") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = unit, onValueChange = { unit = it }, label = { Text("Unit") }, singleLine = true, modifier = Modifier.weight(0.7f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = currentStock, onValueChange = { currentStock = it }, label = { Text("Stock") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = minStock, onValueChange = { minStock = it }, label = { Text("Min") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = reorderLevel, onValueChange = { reorderLevel = it }, label = { Text("Reorder") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = storage, onValueChange = { storage = it }, label = { Text("Storage") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = cost, onValueChange = { cost = it }, label = { Text("Cost/unit") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onAdd(
                        name.trim(),
                        category.trim(),
                        unit.trim(),
                        currentStock.toDoubleOrNull() ?: 0.0,
                        minStock.toDoubleOrNull() ?: 0.0,
                        reorderLevel.toDoubleOrNull() ?: 0.0,
                        storage.trim(),
                        cost.toDoubleOrNull() ?: 0.0
                    )
                },
                enabled = name.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)
            ) {
                Text("Save Ingredient", color = SurfaceWhite)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun StockMovementLedgerDialog(
    movements: List<StockMovement>,
    onDismiss: () -> Unit
) {
    val dateFmt = SimpleDateFormat("MMM d, hh:mm a", Locale.getDefault())
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.85f),
            shape = RoundedCornerShape(20.dp),
            color = WarmCreamBackground,
            border = BorderStroke(1.dp, BorderLight)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Stock Movement Ledger", fontSize = 18.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, color = TextPrimary)
                        Text("${movements.size} recorded inventory changes", fontSize = 12.sp, color = TextSecondary)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = TextPrimary)
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(movements, key = { it.id }) { m ->
                        val isPositive = m.type == "purchase"
                        val accent = when (m.type) {
                            "purchase" -> SuccessGreen
                            "waste" -> ErrorRed
                            "usage" -> WarningAmber
                            else -> ForestGreen
                        }
                        Surface(
                            color = SurfaceWhite,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, BorderLight),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(m.ingredientName, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary)
                                    Text(
                                        text = "${if (isPositive) "+" else ""}${formatStockNum(m.quantity)} ${m.unit} (${m.type.uppercase()})",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = accent
                                    )
                                }
                                Text(
                                    text = "${formatStockNum(m.previousStock)} -> ${formatStockNum(m.newStock)} ${m.unit} • ${m.reason}",
                                    fontSize = 12.sp,
                                    color = TextSecondary
                                )
                                Text(
                                    text = "${m.submittedByName} • ${dateFmt.format(Date(m.timestampMillis))}",
                                    fontSize = 10.sp,
                                    color = TextMuted
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatStockNum(value: Double): String {
    return if (value % 1.0 == 0.0) value.toInt().toString() else String.format("%.1f", value)
}
