package com.spiraldine.kitchen.ui.kds

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.spiraldine.kitchen.data.model.MenuBatchItem
import com.spiraldine.kitchen.data.repository.WalkInOrderItemInput
import com.spiraldine.kitchen.theme.BorderLight
import com.spiraldine.kitchen.theme.CreamBeige
import com.spiraldine.kitchen.theme.CreamSoftPill
import com.spiraldine.kitchen.theme.ForestGreen
import com.spiraldine.kitchen.theme.ForestGreenLight
import com.spiraldine.kitchen.theme.SurfaceWhite
import com.spiraldine.kitchen.theme.TextMuted
import com.spiraldine.kitchen.theme.TextPrimary
import com.spiraldine.kitchen.theme.TextSecondary
import com.spiraldine.kitchen.theme.WarmCreamBackground
import com.spiraldine.kitchen.ui.components.VegNonVegIndicator

data class QuickMenuPreset(
    val itemId: String,
    val name: String,
    val category: String,
    val station: String,
    val price: Double,
    val isVeg: Boolean
)

val DEFAULT_QUICK_MENU = listOf(
    QuickMenuPreset("item_naan_01", "Butter Naan", "Tandoori Breads", "TANDOOR", 45.0, true),
    QuickMenuPreset("item_paneer_02", "Paneer Butter Masala", "Curries", "MAIN_KITCHEN", 260.0, true),
    QuickMenuPreset("item_noodles_03", "Veg Hakka Noodles", "Chinese", "CHINESE", 180.0, true),
    QuickMenuPreset("item_corn_04", "Crispy Corn Starters", "Starters", "STARTERS", 190.0, true),
    QuickMenuPreset("item_biryani_05", "Hyderabadi Veg Biryani", "Rice", "MAIN_KITCHEN", 240.0, true),
    QuickMenuPreset("item_chicken_06", "Butter Chicken Curry", "Curries", "MAIN_KITCHEN", 320.0, false),
    QuickMenuPreset("item_tandoori_07", "Tandoori Roti", "Tandoori Breads", "TANDOOR", 25.0, true),
    QuickMenuPreset("item_lime_08", "Fresh Lime Soda", "Beverages", "BEVERAGES", 60.0, true),
    QuickMenuPreset("item_jamun_09", "Gulab Jamun (2 pcs)", "Desserts", "DESSERTS", 80.0, true)
)

@Composable
fun WalkInOrderDialog(
    onDismiss: () -> Unit,
    onSubmitOrder: (tableNumber: String, diningOption: String, customerName: String?, notes: String?, items: List<WalkInOrderItemInput>) -> Unit,
    liveMenuItems: List<MenuBatchItem> = emptyList()
) {
    var tableNumber by remember { mutableStateOf("T-01") }
    var diningOption by remember { mutableStateOf("dine_in") }
    var customerName by remember { mutableStateOf("") }
    var kitchenNotes by remember { mutableStateOf("") }
    var menuSearch by remember { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }

    val catalog = remember(liveMenuItems) {
        val activeLive = liveMenuItems.filter { it.isAvailable }.map {
            QuickMenuPreset(
                itemId = it.id,
                name = it.name,
                category = it.category,
                station = it.station,
                price = it.price,
                isVeg = it.isVeg
            )
        }
        activeLive.ifEmpty { DEFAULT_QUICK_MENU }
    }

    val filteredCatalog = remember(catalog, menuSearch) {
        if (menuSearch.isBlank()) catalog
        else catalog.filter {
            it.name.contains(menuSearch, ignoreCase = true) ||
                it.category.contains(menuSearch, ignoreCase = true)
        }
    }

    val itemQuantities = remember { mutableStateMapOf<String, Int>() }

    val selectedItems = remember(itemQuantities.toMap(), catalog) {
        itemQuantities.entries.mapNotNull { (itemId, count) ->
            if (count <= 0) return@mapNotNull null
            val preset = catalog.firstOrNull { it.itemId == itemId } ?: return@mapNotNull null
            WalkInOrderItemInput(
                itemId = preset.itemId,
                name = preset.name,
                count = count,
                price = preset.price,
                isVeg = preset.isVeg,
                station = preset.station
            )
        }
    }

    val totalAmount = selectedItems.sumOf { it.price * it.count }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.9f),
            shape = RoundedCornerShape(20.dp),
            color = WarmCreamBackground,
            border = BorderStroke(1.dp, BorderLight)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "New Kitchen Order (Walk-in)",
                            fontSize = 20.sp,
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        Text(
                            text = "Dispatch ticket directly to KDS stations",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = TextPrimary)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Table + Dining Option Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = tableNumber,
                        onValueChange = { tableNumber = it },
                        label = { Text("Table / Tag") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ForestGreen,
                            unfocusedBorderColor = BorderLight
                        )
                    )
                    listOf("dine_in" to "Dine-in", "takeout" to "Takeaway").forEach { (key, label) ->
                        val active = diningOption == key
                        Surface(
                            onClick = { diningOption = key },
                            color = if (active) ForestGreen else SurfaceWhite,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (active) ForestGreen else BorderLight)
                        ) {
                            Text(
                                text = label,
                                color = if (active) SurfaceWhite else TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = customerName,
                        onValueChange = { customerName = it },
                        label = { Text("Customer (Optional)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ForestGreen,
                            unfocusedBorderColor = BorderLight
                        )
                    )
                    OutlinedTextField(
                        value = kitchenNotes,
                        onValueChange = { kitchenNotes = it },
                        label = { Text("Notes (Optional)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ForestGreen,
                            unfocusedBorderColor = BorderLight
                        )
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = menuSearch,
                    onValueChange = { menuSearch = it },
                    placeholder = { Text("Search menu dishes...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = SurfaceWhite,
                        unfocusedContainerColor = SurfaceWhite,
                        focusedBorderColor = ForestGreen,
                        unfocusedBorderColor = BorderLight
                    )
                )

                Spacer(modifier = Modifier.height(10.dp))

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredCatalog, key = { it.itemId }) { dish ->
                        val count = itemQuantities[dish.itemId] ?: 0
                        Surface(
                            color = SurfaceWhite,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, if (count > 0) ForestGreen else BorderLight),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    VegNonVegIndicator(isVeg = dish.isVeg)
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            text = dish.name,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${dish.category} • ₹${dish.price.toInt()}",
                                            fontSize = 12.sp,
                                            color = TextSecondary
                                        )
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (count > 0) {
                                        Surface(
                                            onClick = { itemQuantities[dish.itemId] = count - 1 },
                                            color = CreamSoftPill,
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(Icons.Default.Remove, contentDescription = "Remove", tint = TextPrimary, modifier = Modifier.padding(6.dp))
                                        }
                                        Text(
                                            text = count.toString(),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            color = ForestGreen,
                                            modifier = Modifier.padding(horizontal = 4.dp)
                                        )
                                    }
                                    Surface(
                                        onClick = { itemQuantities[dish.itemId] = count + 1 },
                                        color = ForestGreenLight,
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = "Add", tint = ForestGreen, modifier = Modifier.padding(6.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "${selectedItems.sumOf { it.count }} items selected",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                        Text(
                            text = "₹${totalAmount.toInt()}",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onDismiss, shape = RoundedCornerShape(10.dp)) {
                            Text("Cancel", color = TextSecondary)
                        }
                        Button(
                            onClick = {
                                if (selectedItems.isNotEmpty() && !isSubmitting) {
                                    isSubmitting = true
                                    onSubmitOrder(
                                        tableNumber.ifBlank { "T-01" },
                                        diningOption,
                                        customerName.takeIf { it.isNotBlank() },
                                        kitchenNotes.takeIf { it.isNotBlank() },
                                        selectedItems
                                    )
                                }
                            },
                            enabled = selectedItems.isNotEmpty() && !isSubmitting,
                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Send to Kitchen", color = SurfaceWhite, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
