package com.spiraldine.waiter.ui.menu

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.spiraldine.waiter.data.model.WaiterMenuAddon
import com.spiraldine.waiter.data.model.WaiterMenuItem
import com.spiraldine.waiter.data.model.WaiterMenuVariant
import com.spiraldine.waiter.ui.theme.*

/**
 * Dish Details & Customization Modal.
 * Allows waiter to inspect ingredients, choose variants, toggle add-ons, set quantity,
 * and add to the local selection summary preview.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemDetailModal(
    item: WaiterMenuItem,
    variants: List<WaiterMenuVariant>,
    addons: List<WaiterMenuAddon>,
    onDismiss: () -> Unit,
    currencySymbol: String = "₹",
    onAddToSummary: (item: WaiterMenuItem, variant: WaiterMenuVariant?, selectedAddons: List<WaiterMenuAddon>, quantity: Int, notes: String) -> Unit
) {
    var selectedVariant by remember(item.id, variants) {
        mutableStateOf(variants.firstOrNull { it.isAvailable })
    }
    val selectedAddonIds = remember(item.id) { mutableStateListOf<String>() }
    var quantity by remember { mutableStateOf(1) }
    var notes by remember { mutableStateOf("") }

    val activeAddons = addons.filter { selectedAddonIds.contains(it.id) }
    val basePrice = selectedVariant?.priceCents ?: item.effectivePriceCents
    val addonsPrice = activeAddons.sumOf { it.priceCents }
    val unitPrice = basePrice + addonsPrice
    val totalEstimated = unitPrice * quantity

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
                .verticalScroll(rememberScrollState())
        ) {
            // Header Image
            if (!item.imageUrl.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFF5F5F5))
                ) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(item.imageUrl)
                            .crossfade(true)
                            .build(),
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
            }

            // Title & Dietary
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DietaryBadge(isVeg = item.isVeg)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = item.name,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(imageVector = Icons.Default.Close, contentDescription = "Close")
                }
            }

            // Description
            if (item.description.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = item.description,
                    fontSize = 13.sp,
                    color = TextSecondary,
                    lineHeight = 18.sp
                )
            }

            // Category & Tags Row
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color(0xFFF0F0F0)
                ) {
                    Text(
                        text = item.categoryName,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextSecondary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                item.station?.let { st ->
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = WaiterTealLight
                    ) {
                        Text(
                            text = "Station: $st",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = WaiterTeal,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Variants Section
            if (variants.isNotEmpty()) {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Select Portion / Variant",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))
                variants.forEach { v ->
                    val isSelected = selectedVariant?.id == v.id
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clickable(enabled = v.isAvailable) { selectedVariant = v },
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) WaiterTealLight else Color(0xFFFAFAFA)
                        ),
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) WaiterTeal else Color(0xFFE5E5E5)
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = { if (v.isAvailable) selectedVariant = v },
                                enabled = v.isAvailable
                            )
                            Text(
                                text = v.name,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (v.isAvailable) TextPrimary else TextMuted
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            Text(
                                text = if (v.isAvailable) formatPriceCents(v.priceCents, currencySymbol) else "Unavailable",
                                fontWeight = FontWeight.Bold,
                                color = if (v.isAvailable) WaiterNavy else ErrorRed
                            )
                        }
                    }
                }
            }

            // Add-ons Section
            if (addons.isNotEmpty()) {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Add-ons & Modifiers",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))
                addons.forEach { a ->
                    val isChecked = selectedAddonIds.contains(a.id)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = a.isAvailable) {
                                if (isChecked) selectedAddonIds.remove(a.id)
                                else selectedAddonIds.add(a.id)
                            }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = { checked ->
                                    if (checked) selectedAddonIds.add(a.id)
                                    else selectedAddonIds.remove(a.id)
                                },
                                enabled = a.isAvailable
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = a.name,
                                color = if (a.isAvailable) TextPrimary else TextMuted
                            )
                        }
                        Text(
                            text = if (a.isAvailable) "+${formatPriceCents(a.priceCents, currencySymbol)}" else "Unavailable",
                            fontWeight = FontWeight.SemiBold,
                            color = if (a.isAvailable) WaiterNavy else ErrorRed
                        )
                    }
                }
            }

            // Special Instructions
            Spacer(modifier = Modifier.height(14.dp))
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Special instructions / notes") },
                placeholder = { Text("e.g. Extra spicy, no onions") },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                maxLines = 2
            )

            // Quantity & Add to Summary Row
            Spacer(modifier = Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Quantity Selector
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .background(Color(0xFFF5F5F5), RoundedCornerShape(10.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    IconButton(
                        onClick = { if (quantity > 1) quantity-- },
                        enabled = quantity > 1
                    ) {
                        Icon(imageVector = Icons.Default.Remove, contentDescription = "Decrease")
                    }
                    Text(
                        text = "$quantity",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                    IconButton(onClick = { quantity++ }) {
                        Icon(imageVector = Icons.Default.Add, contentDescription = "Increase")
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                // Add to Summary Button
                Button(
                    onClick = {
                        onAddToSummary(item, selectedVariant, activeAddons, quantity, notes)
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = WaiterNavy),
                    enabled = !item.isSoldOut
                ) {
                    Text(
                        text = "Add (${formatPriceCents(totalEstimated, currencySymbol)})",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
