package com.spiraldine.waiter.ui.order

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.spiraldine.waiter.data.model.ConfirmedOrderResult
import com.spiraldine.waiter.ui.menu.formatPriceCents
import com.spiraldine.waiter.ui.theme.*
import java.util.Locale

@Composable
fun OrderSuccessDialog(
    result: ConfirmedOrderResult,
    currencySymbol: String = "₹",
    onDoneClick: () -> Unit,
    onTakeMoreClick: () -> Unit
) {
    Dialog(
        onDismissRequest = onDoneClick,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = CardWhite,
            border = BorderStroke(1.dp, WarmBorder),
            shadowElevation = 10.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Success Badge
                Box(
                    modifier = Modifier
                        .size(62.dp)
                        .background(SuccessGreenLight, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Success",
                        tint = SuccessGreen,
                        modifier = Modifier.size(34.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "Order Sent to Kitchen!",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = TextPrimary,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = "Kitchen ticket has been generated and dispatched.",
                    fontSize = 13.sp,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 4.dp)
                )

                Spacer(modifier = Modifier.height(18.dp))

                // Order metadata card
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = CardBeige,
                    border = BorderStroke(1.dp, InnerBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        DetailItem(
                            label = "Order ID",
                            value = formatShortReferenceId(result.orderId, prefixToStrip = "ORD-")
                        )
                        if (result.kotTicketId.isNotBlank()) {
                            DetailItem(
                                label = "KOT Ticket",
                                value = formatShortReferenceId(result.kotTicketId, prefixToStrip = "KOT-")
                            )
                        }
                        DetailItem(label = "Table", value = "Table ${result.tableNumber}")
                        DetailItem(label = "Items Count", value = "${result.itemCount} items")
                        HorizontalDivider(color = WarmBorder, modifier = Modifier.padding(vertical = 2.dp))
                        DetailItem(
                            label = "Confirmed Total",
                            value = formatPriceCents(result.totalCents, currencySymbol),
                            isBold = true,
                            valueColor = ForestGreen
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Button(
                    onClick = onDoneClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)
                ) {
                    Text(
                        text = "Back to Floor Plan",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedButton(
                    onClick = onTakeMoreClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, WarmBorder)
                ) {
                    Text(
                        text = "Add More Items",
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    )
                }
            }
        }
    }
}

private fun formatShortReferenceId(rawId: String, prefixToStrip: String): String {
    var clean = rawId.trim()
    while (clean.startsWith(prefixToStrip, ignoreCase = true)) {
        clean = clean.removeRange(0, prefixToStrip.length)
    }
    while (clean.startsWith("ORD-", ignoreCase = true)) {
        clean = clean.removeRange(0, 4)
    }
    return if (clean.length > 14) {
        "#${clean.take(6).uppercase(Locale.US)}…${clean.takeLast(6).uppercase(Locale.US)}"
    } else {
        "#${clean.uppercase(Locale.US)}"
    }
}

@Composable
private fun DetailItem(
    label: String,
    value: String,
    isBold: Boolean = false,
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
            color = TextSecondary,
            maxLines = 1
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            fontSize = 13.sp,
            fontWeight = if (isBold) FontWeight.ExtraBold else FontWeight.SemiBold,
            color = valueColor,
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}
