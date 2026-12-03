package com.spiraldine.kitchen.ui.kds

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.spiraldine.kitchen.data.repository.WalkInOrderItemInput
import com.spiraldine.kitchen.theme.*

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
    onSubmitOrder: (tableNumber: String, diningOption: String, customerName: String?, notes: String?, items: List<WalkInOrderItemInput>) -> Unit
) {
    var tableNumber by remember { mutableStateOf("T-01") }
    var diningOption by remember { mutableStateOf("dine_in") }
    var customerName by remember { mutableStateOf("") }
    var kitchenNotes by remember { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }

    // Selected items map: itemId -> count
    val itemQuantities = remember { mutableStateMapOf<String, Int>() }

    val selectedItemsList = remember(itemQuantities.toMap()) {
        itemQuantities.filter { it.value > 0 }.mapNotNull { (itemId, count) ->
            val preset = DEFAULT_QUICK_MENU.firstOrNull { it.itemId == itemId }
            preset?.let {
                WalkInOrderItemInput(
                    itemId = it.itemId,
                    name = it.name,
                    count = count,
                    price = it.price,
                    isVeg = it.isVeg,
                    station = it.station
                )
            }
        }
    }

    val totalItemsCount = selectedItemsList.sumOf { it.count }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.92f),
            shape = RoundedCornerShape(20.dp),
            color = KitchenDarkSurface,
            border = BorderStroke(1.dp, KitchenBorder)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            color = KitchenOrange,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AddShoppingCart,
                                contentDescription = null,
                                tint = SurfaceWhite,
                                modifier = Modifier.padding(8.dp).size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "New Walk-in Order",
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextLight
                            )
                            Text(
                                text = "Create order and fire canonical KOT tickets instantly",
                                fontSize = 12.sp,
                                color = TextMuted
                            )
                        }
                    }

                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = TextLight)
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = KitchenBorder)
                Spacer(modifier = Modifier.height(16.dp))

                // Table, Type & Customer Info Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Table Number
                    OutlinedTextField(
                        value = tableNumber,
                        onValueChange = { tableNumber = it },
                        label = { Text("Table Number") },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = KitchenOrange,
                            unfocusedBorderColor = KitchenBorder,
                            focusedTextColor = TextLight,
                            unfocusedTextColor = TextLight,
                            focusedLabelColor = KitchenOrange,
                            unfocusedLabelColor = TextMuted
                        )
                    )

                    // Dining Type Toggle
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Dining Option",
                            fontSize = 12.sp,
                            color = TextMuted,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Surface(
                                onClick = { diningOption = "dine_in" },
                                shape = RoundedCornerShape(8.dp),
                                color = if (diningOption == "dine_in") KitchenOrange else KitchenDarkCard,
                                border = BorderStroke(1.dp, if (diningOption == "dine_in") KitchenOrange else KitchenBorder),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(vertical = 12.dp)
                                ) {
                                    Text(
                                        text = "Dine-In",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = if (diningOption == "dine_in") SurfaceWhite else TextLight
                                    )
                                }
                            }

                            Surface(
                                onClick = { diningOption = "takeaway" },
                                shape = RoundedCornerShape(8.dp),
                                color = if (diningOption == "takeaway") KitchenOrange else KitchenDarkCard,
                                border = BorderStroke(1.dp, if (diningOption == "takeaway") KitchenOrange else KitchenBorder),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(vertical = 12.dp)
                                ) {
                                    Text(
                                        text = "Takeaway",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = if (diningOption == "takeaway") SurfaceWhite else TextLight
                                    )
                                }
                            }
                        }
                    }

                    // Customer Name (Optional)
                    OutlinedTextField(
                        value = customerName,
                        onValueChange = { customerName = it },
                        label = { Text("Customer Name (Optional)") },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = KitchenOrange,
                            unfocusedBorderColor = KitchenBorder,
                            focusedTextColor = TextLight,
                            unfocusedTextColor = TextLight,
                            focusedLabelColor = KitchenOrange,
                            unfocusedLabelColor = TextMuted
                        )
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Kitchen Notes Input
                OutlinedTextField(
                    value = kitchenNotes,
                    onValueChange = { kitchenNotes = it },
                    label = { Text("Kitchen Notes / Allergies (e.g. Less spicy, Jain prep)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = KitchenOrange,
                        unfocusedBorderColor = KitchenBorder,
                        focusedTextColor = TextLight,
                        unfocusedTextColor = TextLight,
                        focusedLabelColor = KitchenOrange,
                        unfocusedLabelColor = TextMuted
                    )
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Menu Dishes Selector Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Select Dishes (${totalItemsCount} total items)",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextLight
                    )

                    if (totalItemsCount > 0) {
                        TextButton(onClick = { itemQuantities.clear() }) {
                            Text("Clear All", color = ErrorRed, fontSize = 12.sp)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Dishes List
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(DEFAULT_QUICK_MENU) { dish ->
                        val currentCount = itemQuantities[dish.itemId] ?: 0

                        Surface(
                            color = KitchenDarkCard,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (currentCount > 0) KitchenOrange else KitchenBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Surface(
                                        color = if (dish.isVeg) SuccessGreen.copy(alpha = 0.2f) else ErrorRed.copy(alpha = 0.2f),
                                        shape = RoundedCornerShape(4.dp)
                                    ) {
                                        Text(
                                            text = if (dish.isVeg) "VEG" else "NON-VEG",
                                            color = if (dish.isVeg) SuccessGreen else ErrorRed,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(10.dp))

                                    Column {
                                        Text(
                                            text = dish.name,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = TextLight
                                        )
                                        Text(
                                            text = "${dish.category} • ${dish.station} • ₹${dish.price.toInt()}",
                                            fontSize = 11.sp,
                                            color = TextMuted
                                        )
                                    }
                                }

                                // Quantity Controls
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (currentCount > 0) {
                                        IconButton(
                                            onClick = { itemQuantities[dish.itemId] = currentCount - 1 },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(Icons.Default.Remove, contentDescription = "Decrease", tint = TextLight, modifier = Modifier.size(16.dp))
                                        }

                                        Surface(
                                            color = KitchenOrange,
                                            shape = RoundedCornerShape(6.dp)
                                        ) {
                                            Text(
                                                text = "$currentCount",
                                                color = SurfaceWhite,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                            )
                                        }
                                    }

                                    IconButton(
                                        onClick = { itemQuantities[dish.itemId] = currentCount + 1 },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = "Increase", tint = KitchenOrange, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = KitchenBorder)
                Spacer(modifier = Modifier.height(16.dp))

                // Bottom Action Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        enabled = !isSubmitting
                    ) {
                        Text("Cancel", color = TextMuted, fontSize = 14.sp)
                    }

                    Button(
                        onClick = {
                            if (tableNumber.isNotBlank() && selectedItemsList.isNotEmpty()) {
                                isSubmitting = true
                                onSubmitOrder(
                                    tableNumber.trim(),
                                    diningOption,
                                    customerName.trim().ifEmpty { null },
                                    kitchenNotes.trim().ifEmpty { null },
                                    selectedItemsList
                                )
                            }
                        },
                        enabled = !isSubmitting && tableNumber.isNotBlank() && selectedItemsList.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = KitchenOrange,
                            disabledContainerColor = KitchenDarkCard
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(48.dp)
                    ) {
                        if (isSubmitting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = SurfaceWhite,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("Firing Order...", color = SurfaceWhite, fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Default.LocalFireDepartment, contentDescription = null, tint = SurfaceWhite)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Fire Order to Kitchen (${totalItemsCount} items)", color = SurfaceWhite, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
