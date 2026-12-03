package com.spiraldine.waiter.ui.menu

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.waiter.data.model.MenuOrderSummary
import com.spiraldine.waiter.data.model.TableStatus
import com.spiraldine.waiter.data.model.WaiterTable
import com.spiraldine.waiter.ui.theme.*

/**
 * Full-featured Order Selection & Dispatch BottomSheet for Menu Catalog.
 *
 * Allows waiters to:
 * 1. Review and adjust selected menu items.
 * 2. Select any dining table (or specify manual table).
 * 3. Provide kitchen special instructions.
 * 4. Directly dispatch order and KOT to kitchen, OR transfer into the table's cart.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrderSummaryPreviewSheet(
    summary: MenuOrderSummary,
    tables: List<WaiterTable> = emptyList(),
    onDismiss: () -> Unit,
    onRemoveItem: (index: Int) -> Unit,
    onClearAll: () -> Unit,
    onSubmitOrder: (table: WaiterTable, instructions: String) -> Unit = { _, _ -> },
    onOpenTableCart: ((table: WaiterTable) -> Unit)? = null,
    isSubmitting: Boolean = false,
    errorMessage: String? = null,
    currencySymbol: String = "₹"
) {
    var selectedTable by remember {
        mutableStateOf<WaiterTable?>(tables.firstOrNull { it.status == TableStatus.OCCUPIED } ?: tables.firstOrNull())
    }
    var manualTableNumber by remember { mutableStateOf("") }
    var specialInstructions by remember { mutableStateOf("") }

    // Synchronize default table if tables load after sheet opened
    LaunchedEffect(tables) {
        if (selectedTable == null && tables.isNotEmpty()) {
            selectedTable = tables.firstOrNull { it.status == TableStatus.OCCUPIED } ?: tables.first()
        }
    }

    val subtotalCents = summary.estimatedSubtotalCents
    val taxCents = Math.round(subtotalCents * 0.05)
    val serviceChargeCents = Math.round(subtotalCents * 0.05)
    val totalCents = subtotalCents + taxCents + serviceChargeCents

    val effectiveTable = selectedTable ?: if (manualTableNumber.isNotBlank()) {
        val num = manualTableNumber.trim()
        WaiterTable(
            id = "table_manual_$num",
            tableNumber = num,
            tenantId = "",
            branchId = "main",
            seatingCapacity = 4,
            status = TableStatus.AVAILABLE
        )
    } else null

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        containerColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.RestaurantMenu,
                        contentDescription = null,
                        tint = WaiterNavy,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Order Selection (${summary.totalCount} items)",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(imageVector = Icons.Default.Close, contentDescription = "Close")
                }
            }

            // Error Banner if present
            if (!errorMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ErrorRedLight,
                    border = androidx.compose.foundation.BorderStroke(1.dp, ErrorRed),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = "Error",
                            tint = ErrorRed,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = errorMessage,
                            color = Color(0xFF7F1D1D),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (summary.items.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No items selected yet. Tap any dish on the menu to add.",
                        color = TextMuted,
                        fontSize = 14.sp
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(summary.items) { index, sel ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFFF9F9F9))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${sel.quantity}x ${sel.item.name}",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = TextPrimary
                                    )
                                    sel.selectedVariant?.let { v ->
                                        Text(
                                            text = "Portion: ${v.name}",
                                            fontSize = 12.sp,
                                            color = TextSecondary
                                        )
                                    }
                                    if (sel.selectedAddons.isNotEmpty()) {
                                        Text(
                                            text = "Add-ons: " + sel.selectedAddons.joinToString { it.name },
                                            fontSize = 11.sp,
                                            color = WaiterTeal
                                        )
                                    }
                                    if (sel.notes.isNotBlank()) {
                                        Text(
                                            text = "Note: ${sel.notes}",
                                            fontSize = 11.sp,
                                            color = TextMuted
                                        )
                                    }
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = formatPriceCents(sel.lineTotalCents, currencySymbol),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = WaiterNavy
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    IconButton(
                                        onClick = { onRemoveItem(index) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = "Remove",
                                            tint = ErrorRed,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Table Assignment Section
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFF8FAFC), RoundedCornerShape(12.dp))
                        .padding(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.TableRestaurant,
                            contentDescription = null,
                            tint = WaiterNavy,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Assign to Table",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = TextPrimary
                        )
                        if (effectiveTable != null) {
                            Spacer(modifier = Modifier.weight(1f))
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (effectiveTable.status == TableStatus.OCCUPIED) InfoBlueLight else WaiterTealLight
                            ) {
                                Text(
                                    text = "Table ${effectiveTable.tableNumber}",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    color = if (effectiveTable.status == TableStatus.OCCUPIED) InfoBlue else WaiterTeal,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    if (tables.isNotEmpty()) {
                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            tables.forEach { table ->
                                val isSelected = selectedTable?.id == table.id
                                FilterChip(
                                    selected = isSelected,
                                    onClick = {
                                        selectedTable = table
                                        manualTableNumber = ""
                                    },
                                    label = {
                                        Text(
                                            text = "T-${table.tableNumber}",
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            fontSize = 12.sp
                                        )
                                    },
                                    leadingIcon = {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .background(
                                                    if (table.status == TableStatus.OCCUPIED) InfoBlue else WaiterTeal,
                                                    CircleShape
                                                )
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = WaiterNavy,
                                        selectedLabelColor = Color.White
                                    )
                                )
                            }
                        }
                    } else {
                        // Fallback manual table input if floor plan tables not loaded yet
                        OutlinedTextField(
                            value = manualTableNumber,
                            onValueChange = {
                                manualTableNumber = it
                                selectedTable = null
                            },
                            label = { Text("Table Number (e.g. 3)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Special Instructions Input
                OutlinedTextField(
                    value = specialInstructions,
                    onValueChange = { specialInstructions = it },
                    label = { Text("Special instructions for kitchen (optional)") },
                    placeholder = { Text("e.g. Less spicy, serve starter first") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = WaiterNavy,
                        unfocusedBorderColor = BorderLight
                    ),
                    maxLines = 2
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Financial Breakdown
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFF8FAFC), RoundedCornerShape(10.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = "Estimated Subtotal", fontSize = 12.sp, color = TextSecondary)
                        Text(
                            text = formatPriceCents(subtotalCents, currencySymbol),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = TextPrimary
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = "Est. Tax (5%)", fontSize = 12.sp, color = TextSecondary)
                        Text(
                            text = formatPriceCents(taxCents, currencySymbol),
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = "Est. Service Charge (5%)", fontSize = 12.sp, color = TextSecondary)
                        Text(
                            text = formatPriceCents(serviceChargeCents, currencySymbol),
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                    Divider(color = BorderLight, modifier = Modifier.padding(vertical = 2.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Estimated Total",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        Text(
                            text = formatPriceCents(totalCents, currencySymbol),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = WaiterNavy
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Action Buttons
                Button(
                    onClick = {
                        effectiveTable?.let { tbl ->
                            onSubmitOrder(tbl, specialInstructions.trim())
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    enabled = !isSubmitting && effectiveTable != null,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = WaiterNavy)
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Sending Order to Kitchen...", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    } else {
                        Icon(imageVector = Icons.Default.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        val tblLabel = effectiveTable?.let { "for Table ${it.tableNumber}" } ?: "(Choose Table)"
                        Text(
                            text = "Send Order to Kitchen $tblLabel",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }
                }

                if (onOpenTableCart != null && effectiveTable != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { onOpenTableCart(effectiveTable) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        enabled = !isSubmitting
                    ) {
                        Icon(imageVector = Icons.Default.ShoppingCart, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Transfer to Table ${effectiveTable.tableNumber} Cart", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Clear button
                TextButton(
                    onClick = onClearAll,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isSubmitting
                ) {
                    Text("Clear Selection", color = ErrorRed, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
