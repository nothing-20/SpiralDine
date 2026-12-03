package com.spiraldine.waiter.ui.menu

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.RestaurantMenu
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.spiraldine.waiter.data.model.WaiterMenuItem
import com.spiraldine.waiter.ui.theme.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MenuItemCard(
    item: WaiterMenuItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    currencySymbol: String = "₹",
    quantity: Int = 0,
    onAddClick: (() -> Unit)? = null,
    onIncrementClick: (() -> Unit)? = null,
    onDecrementClick: (() -> Unit)? = null
) {
    val isSoldOut = item.isSoldOut

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSoldOut) Color(0xFFF9F9F9) else CardWhite
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isSoldOut) 0.dp else 1.5.dp),
        border = BorderStroke(
            1.dp,
            if (isSoldOut) WarmBorder else if (quantity > 0) ForestGreen.copy(alpha = 0.45f) else WarmBorder
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: Square Dish Thumbnail + Veg/Non-Veg Badge
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(CardBeige),
                contentAlignment = Alignment.Center
            ) {
                if (!item.imageUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(item.imageUrl)
                            .crossfade(true)
                            .build(),
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.RestaurantMenu,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier.size(28.dp)
                    )
                }

                // Veg / Non-Veg Badge in top-left of thumbnail
                DietaryBadge(
                    isVeg = item.isVeg,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(5.dp)
                )

                // Sold Out Overlay
                if (isSoldOut) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.52f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(5.dp),
                            color = ErrorRed
                        ) {
                            Text(
                                text = "SOLD OUT",
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 9.sp,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            // Right Content: Name, Description, Price + Tags, and Add / Qty Stepper
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Title + Prep Time
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = item.name,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.5.sp,
                        color = if (isSoldOut) TextMuted else TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (item.preparationTimeMinutes > 0) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.AccessTime,
                                contentDescription = "Prep time",
                                tint = TextMuted,
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = "${item.preparationTimeMinutes}m",
                                fontSize = 10.5.sp,
                                color = TextMuted
                            )
                        }
                    }
                }

                // Small Description
                if (item.description.isNotBlank()) {
                    Text(
                        text = item.description,
                        fontSize = 11.5.sp,
                        color = TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 15.sp
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                // Bottom Row: Price + Tags on Left | Add / +/- Stepper on Right
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        // Price Row
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = formatPriceCents(item.effectivePriceCents, currencySymbol),
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (isSoldOut) TextMuted else ForestGreen
                            )
                            if (item.discountPriceCents != null) {
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = formatPriceCents(item.priceCents, currencySymbol),
                                    fontSize = 11.sp,
                                    color = TextMuted,
                                    textDecoration = TextDecoration.LineThrough
                                )
                            }
                        }

                        // Tags if any (Bestseller, Chef Special, Batch Stock)
                        val hasBatchTag = item.preparationMethod == "batch" &&
                            item.showServingsToStaff &&
                            item.availableServings != null
                        if (item.isBestSeller || item.isRecommended || hasBatchTag) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (item.isBestSeller) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = Color(0xFFFFF3CD),
                                        border = BorderStroke(1.dp, Color(0xFFFFEEBA))
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Star,
                                                contentDescription = null,
                                                tint = Color(0xFF856404),
                                                modifier = Modifier.size(10.dp)
                                            )
                                            Spacer(modifier = Modifier.width(2.dp))
                                            Text(
                                                text = "Bestseller",
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFF856404)
                                            )
                                        }
                                    }
                                }

                                if (item.isRecommended) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = WaiterTealLight,
                                        border = BorderStroke(1.dp, WaiterTeal.copy(alpha = 0.28f))
                                    ) {
                                        Text(
                                            text = "Chef Special",
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = WaiterTeal,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                        )
                                    }
                                }

                                if (hasBatchTag) {
                                    val isLowStock = item.isLowStock
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (isSoldOut) ErrorRedLight else if (isLowStock) WarningAmberLight else SuccessGreenLight
                                    ) {
                                        Text(
                                            text = if (isSoldOut) "0 left" else "${item.availableServings} left",
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isSoldOut) ErrorRed else if (isLowStock) Color(0xFF856404) else SuccessGreenDark,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Right: Add button or Quantity +/- Stepper
                    if (onAddClick != null || quantity > 0) {
                        if (isSoldOut) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = CardBeige,
                                border = BorderStroke(1.dp, WarmBorder)
                            ) {
                                Text(
                                    text = "Unavailable",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextMuted,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                )
                            }
                        } else if (quantity > 0) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = ForestGreen
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { onDecrementClick?.invoke() },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "−",
                                            color = Color.White,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 16.sp
                                        )
                                    }
                                    Text(
                                        text = "$quantity",
                                        color = Color.White,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 13.sp,
                                        modifier = Modifier.padding(horizontal = 6.dp)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { onIncrementClick?.invoke() },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "+",
                                            color = Color.White,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 16.sp
                                        )
                                    }
                                }
                            }
                        } else {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = CardBeige,
                                border = BorderStroke(1.2.dp, ForestGreen),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onAddClick?.invoke() }
                            ) {
                                Text(
                                    text = "+ Add",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = ForestGreen,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DietaryBadge(isVeg: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(16.dp)
            .background(Color.White.copy(alpha = 0.92f), RoundedCornerShape(4.dp))
            .border(
                1.5.dp,
                if (isVeg) Color(0xFF2E7D32) else Color(0xFFC62828),
                RoundedCornerShape(4.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .background(
                    if (isVeg) Color(0xFF2E7D32) else Color(0xFFC62828),
                    CircleShape
                )
        )
    }
}
