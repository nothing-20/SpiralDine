package com.spiraldine.waiter.ui.menu

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.waiter.data.model.MenuOrderSummary
import com.spiraldine.waiter.ui.theme.*

/**
 * Temporary Selection Summary Preview BottomSheet.
 *
 * CRITICAL ARCHITECTURAL GUARANTEE:
 * 1. This sheet is for LOCAL PREVIEW ONLY.
 * 2. Does NOT create an order, does NOT generate KOTs, does NOT charge diner.
 * 3. Clearly informs the waiter that order submission belongs to Phase 2.5.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrderSummaryPreviewSheet(
    summary: MenuOrderSummary,
    onDismiss: () -> Unit,
    onRemoveItem: (index: Int) -> Unit,
    onClearAll: () -> Unit,
    currencySymbol: String = "₹"
) {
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
                Text(
                    text = "Selection Preview (${summary.totalCount} items)",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                IconButton(onClick = onDismiss) {
                    Icon(imageVector = Icons.Default.Close, contentDescription = "Close")
                }
            }

            // Prominent Non-Submission Disclaimer Banner
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = WarningAmberLight,
                border = androidx.compose.foundation.BorderStroke(1.dp, WarningAmber)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = "Notice",
                        tint = WarningAmber,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "PREVIEW ONLY — This summary has NOT been submitted. Real order creation and KOT dispatch will be enabled in Phase 2.5.",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF856404),
                        lineHeight = 16.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (summary.items.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No items selected yet.",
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

                Spacer(modifier = Modifier.height(14.dp))

                // Estimated Subtotal
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Estimated Subtotal",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = formatPriceCents(summary.estimatedSubtotalCents, currencySymbol),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = WaiterNavy
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Clear button
                TextButton(
                    onClick = onClearAll,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Clear Selection", color = ErrorRed, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
