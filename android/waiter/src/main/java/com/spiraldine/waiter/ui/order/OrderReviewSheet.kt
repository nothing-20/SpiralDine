package com.spiraldine.waiter.ui.order

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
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
import com.spiraldine.waiter.data.model.CartItem
import com.spiraldine.waiter.data.model.TableCart
import com.spiraldine.waiter.ui.menu.formatPriceCents
import com.spiraldine.waiter.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrderReviewSheet(
    cart: TableCart,
    submissionState: OrderSubmissionUiState,
    currencySymbol: String = "₹",
    onDismiss: () -> Unit,
    onQuantityChange: (cartItemId: String, newQty: Int) -> Unit,
    onRemoveItem: (cartItemId: String) -> Unit,
    onSeatChange: ((cartItemId: String, seatNumber: Int?) -> Unit)? = null,
    onClearCart: () -> Unit,
    onSubmitOrder: (specialInstructions: String) -> Unit
) {
    var specialInstructions by remember { mutableStateOf(cart.specialInstructions) }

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
                Column {
                    Text(
                        text = "Table ${cart.tableNumber} Order",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = "${cart.totalCount} items in cart",
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(imageVector = Icons.Default.Close, contentDescription = "Close")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Error Banner if Submission Failed / Pending
            if (submissionState is OrderSubmissionUiState.Error) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ErrorRedLight,
                    border = androidx.compose.foundation.BorderStroke(1.dp, ErrorRed),
                    modifier = Modifier.padding(bottom = 12.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = "Error",
                                tint = ErrorRed,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Submission Failed",
                                fontWeight = FontWeight.Bold,
                                color = ErrorRed,
                                fontSize = 13.sp
                            )
                        }
                        Text(
                            text = submissionState.message,
                            color = Color(0xFF7F1D1D),
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        if (submissionState.canRetry) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Button(
                                onClick = { onSubmitOrder(specialInstructions) },
                                colors = ButtonDefaults.buttonColors(containerColor = ErrorRed),
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier.height(34.dp)
                            ) {
                                Text("Retry with Same Idempotency Key", fontSize = 12.sp, color = Color.White)
                            }
                        }
                    }
                }
            }

            // Items List
            if (cart.items.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Your cart is empty. Add items from the menu.", color = TextMuted, fontSize = 14.sp)
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(cart.items, key = { it.cartItemId }) { item ->
                        CartItemRow(
                            cartItem = item,
                            currencySymbol = currencySymbol,
                            onQuantityChange = { newQty -> onQuantityChange(item.cartItemId, newQty) },
                            onRemove = { onRemoveItem(item.cartItemId) },
                            onSeatChange = onSeatChange?.let { cb -> { seat -> cb(item.cartItemId, seat) } }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Special preparation notes
                OutlinedTextField(
                    value = specialInstructions,
                    onValueChange = { specialInstructions = it },
                    label = { Text("Special instructions for kitchen") },
                    placeholder = { Text("e.g. Less spicy, serve all items together") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 2,
                    shape = RoundedCornerShape(10.dp)
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Financial Estimates Breakdown
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    colors = CardDefaults.cardColors(containerColor = BackgroundLight)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FinancialRow("Estimated Subtotal", formatPriceCents(cart.estimatedSubtotalCents, currencySymbol))
                        val estTax = Math.round(cart.estimatedSubtotalCents * 0.05)
                        val estService = Math.round(cart.estimatedSubtotalCents * 0.05)
                        val estTotal = cart.estimatedSubtotalCents + estTax + estService

                        FinancialRow("Est. Tax (5%)", formatPriceCents(estTax, currencySymbol), isMuted = true)
                        FinancialRow("Est. Service Charge (5%)", formatPriceCents(estService, currencySymbol), isMuted = true)
                        HorizontalDivider(color = BorderLight, modifier = Modifier.padding(vertical = 4.dp))
                        FinancialRow(
                            label = "Estimated Total",
                            value = formatPriceCents(estTotal, currencySymbol),
                            isBold = true,
                            valueColor = WaiterNavy
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Submit Button
                val isSubmitting = submissionState is OrderSubmissionUiState.Submitting
                Button(
                    onClick = { onSubmitOrder(specialInstructions) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = WaiterNavy),
                    enabled = !isSubmitting && cart.items.isNotEmpty()
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Submitting Order to Kitchen...", color = Color.White, fontSize = 14.sp)
                    } else {
                        Icon(imageVector = Icons.Default.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Send Order to Kitchen (${formatPriceCents(cart.estimatedSubtotalCents, currencySymbol)})",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                TextButton(
                    onClick = onClearCart,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isSubmitting
                ) {
                    Text("Clear Cart", color = ErrorRed, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun CartItemRow(
    cartItem: CartItem,
    currencySymbol: String,
    onQuantityChange: (Int) -> Unit,
    onRemove: () -> Unit,
    onSeatChange: ((Int?) -> Unit)? = null
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFF8FAFC))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = cartItem.item.name,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = TextPrimary
                    )
                    cartItem.selectedVariant?.let { v ->
                        Text(text = "Portion: ${v.name}", fontSize = 12.sp, color = TextSecondary)
                    }
                    if (cartItem.selectedAddons.isNotEmpty()) {
                        Text(
                            text = "Add-ons: " + cartItem.selectedAddons.joinToString { it.name },
                            fontSize = 11.sp,
                            color = WaiterTeal
                        )
                    }
                    if (cartItem.notes.isNotBlank()) {
                        Text(text = "Note: ${cartItem.notes}", fontSize = 11.sp, color = TextMuted)
                    }
                    Text(
                        text = formatPriceCents(cartItem.lineTotalCents, currencySymbol),
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = WaiterNavy,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                // Quantity stepper
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = {
                            if (cartItem.quantity > 1) {
                                onQuantityChange(cartItem.quantity - 1)
                            } else {
                                onRemove()
                            }
                        },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = if (cartItem.quantity > 1) Icons.Default.Remove else Icons.Default.Delete,
                            contentDescription = "Decrease",
                            tint = if (cartItem.quantity > 1) TextSecondary else ErrorRed,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    Text(
                        text = "${cartItem.quantity}",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = TextPrimary
                    )

                    IconButton(
                        onClick = { onQuantityChange(cartItem.quantity + 1) },
                        modifier = Modifier.size(30.dp),
                        enabled = cartItem.quantity < 100
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Increase",
                            tint = WaiterNavy,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            if (onSeatChange != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text("Seat:", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = TextSecondary)
                    listOf(null to "Any", 1 to "S1", 2 to "S2", 3 to "S3", 4 to "S4").forEach { (seatVal, label) ->
                        val selected = cartItem.seatNumber == seatVal
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { onSeatChange(seatVal) },
                            shape = RoundedCornerShape(6.dp),
                            color = if (selected) WaiterNavy else Color.White,
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (selected) WaiterNavy else BorderLight
                            )
                        ) {
                            Text(
                                text = label,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) Color.White else TextSecondary,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FinancialRow(
    label: String,
    value: String,
    isBold: Boolean = false,
    isMuted: Boolean = false,
    valueColor: Color = TextPrimary
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            color = if (isMuted) TextMuted else TextSecondary
        )
        Text(
            text = value,
            fontSize = if (isBold) 15.sp else 13.sp,
            fontWeight = if (isBold) FontWeight.Bold else FontWeight.SemiBold,
            color = valueColor
        )
    }
}
