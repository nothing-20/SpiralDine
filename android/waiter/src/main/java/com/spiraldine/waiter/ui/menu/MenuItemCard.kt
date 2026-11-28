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
import androidx.compose.material.icons.filled.LocalFireDepartment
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

@Composable
fun MenuItemCard(
    item: WaiterMenuItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    currencySymbol: String = "₹"
) {
    val isSoldOut = item.isSoldOut

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSoldOut) Color(0xFFF9F9F9) else Color.White
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isSoldOut) 0.dp else 2.dp),
        border = BorderStroke(
            1.dp,
            if (isSoldOut) Color(0xFFE0E0E0) else Color(0xFFEEEEEE)
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Header Image & Availability Overlay
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(130.dp)
                    .background(Color(0xFFF0EFEB))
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
                }

                // Veg / Non-Veg Indicator
                DietaryBadge(
                    isVeg = item.isVeg,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                )

                // Badges (Bestseller / Chef Special)
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (item.isBestSeller) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xFFFFF3CD),
                            border = BorderStroke(1.dp, Color(0xFFFFEEBA))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Star,
                                    contentDescription = "Bestseller",
                                    tint = Color(0xFF856404),
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(2.dp))
                                Text(
                                    text = "Bestseller",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF856404)
                                )
                            }
                        }
                    }

                    if (item.isRecommended) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = WaiterTealLight,
                            border = BorderStroke(1.dp, WaiterTeal.copy(alpha = 0.3f))
                        ) {
                            Text(
                                text = "Chef Special",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = WaiterTeal,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                // Sold Out Overlay Banner
                if (isSoldOut) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.45f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = ErrorRed
                        ) {
                            Text(
                                text = "SOLD OUT",
                                color = Color.White,
                                fontWeight = FontWeight.Black,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            // Dish Details
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp)
            ) {
                Text(
                    text = item.name,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = if (isSoldOut) TextMuted else TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (item.description.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = item.description,
                        fontSize = 12.sp,
                        color = TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 16.sp
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Price and Batch Counter Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Price
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = formatPriceCents(item.effectivePriceCents, currencySymbol),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isSoldOut) TextMuted else WaiterNavy
                        )

                        if (item.discountPriceCents != null) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = formatPriceCents(item.priceCents, currencySymbol),
                                fontSize = 12.sp,
                                color = TextMuted,
                                textDecoration = TextDecoration.LineThrough
                            )
                        }
                    }

                    // Prep Time
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.AccessTime,
                            contentDescription = "Prep time",
                            tint = TextMuted,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "${item.preparationTimeMinutes}m",
                            fontSize = 11.sp,
                            color = TextMuted
                        )
                    }
                }

                // Batch Inventory Remaining Servings Badge (Estimated snapshot, not guaranteed real-time)
                if (item.preparationMethod == "batch" && item.showServingsToStaff && item.availableServings != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    val isLowStock = item.isLowStock
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (isSoldOut) Color(0xFFFDE8E8) else if (isLowStock) Color(0xFFFFF3CD) else Color(0xFFE8F5E9)
                    ) {
                        Text(
                            text = if (isSoldOut) "0 left (out of stock)" else "Approx. ${item.availableServings} left",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isSoldOut) ErrorRed else if (isLowStock) Color(0xFF856404) else Color(0xFF2E7D32),
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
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
            .size(18.dp)
            .background(Color.White.copy(alpha = 0.9f), RoundedCornerShape(4.dp))
            .border(
                1.5.dp,
                if (isVeg) Color(0xFF2E7D32) else Color(0xFFC62828),
                RoundedCornerShape(4.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(
                    if (isVeg) Color(0xFF2E7D32) else Color(0xFFC62828),
                    CircleShape
                )
        )
    }
}
