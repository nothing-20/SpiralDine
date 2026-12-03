package com.spiraldine.owner.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.owner.data.model.ReviewRecord
import com.spiraldine.owner.data.model.ReviewSummaryCalculator
import com.spiraldine.owner.theme.*
import com.spiraldine.owner.ui.components.OwnerCard
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

private val WebDarkForest = Color(0xFF12352D)
private val WebVerifiedBg = Color(0xFFEAF7EE)
private val WebVerifiedBorder = Color(0xFFC6ECD2)
private val WebVerifiedText = Color(0xFF16845B)
private val WebCoralAccent = Color(0xFFC9533B)
private val WebCoralSoftBg = Color(0xFFFDF0EC)
private val WebCoralBorder = Color(0xFFF9D6CD)
private val WebWarmCream = Color(0xFFFFF8F2)
private val WebWarmBorder = Color(0xFFEEE7E1)
private val WebGoldStar = Color(0xFFF4B942)
private val WebDarkGold = Color(0xFFD98B00)
private val WebSoftBlueBg = Color(0xFFEAF2FB)
private val WebSoftBlueBorder = Color(0xFFCBE0F7)
private val WebBlueText = Color(0xFF1D5D9B)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OwnerReviewsScreen(
    reviews: List<ReviewRecord>,
    onBack: () -> Unit,
    onDeleteReview: (String) -> Unit = {},
    onPurgeTestReviews: () -> Unit = {}
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedStarFilter by remember { mutableIntStateOf(0) } // 0 = All Stars
    var sortBy by remember { mutableStateOf("newest") } // newest, oldest, highest, lowest
    var sortMenuExpanded by remember { mutableStateOf(false) }

    var deleteTarget by remember { mutableStateOf<ReviewRecord?>(null) }
    var showPurgeDialog by remember { mutableStateOf(false) }

    val summary = remember(reviews) { ReviewSummaryCalculator.calculate(reviews) }

    val filteredReviews = remember(reviews, searchQuery, selectedStarFilter, sortBy) {
        ReviewSummaryCalculator.filterAndSort(reviews, searchQuery, selectedStarFilter, sortBy)
    }

    val sortLabel = when (sortBy) {
        "oldest" -> "Oldest First"
        "highest" -> "Highest Rating"
        "lowest" -> "Lowest Rating"
        else -> "Newest First"
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Customer Reviews", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = TextPrimary)
                        Text("${summary.totalReviews} verified submissions", fontSize = 11.sp, color = TextSecondary)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                    }
                },
                actions = {
                    Surface(
                        color = WebVerifiedBg,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, WebVerifiedBorder),
                        modifier = Modifier.padding(end = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = WebVerifiedText, modifier = Modifier.size(12.dp))
                            Text("Live Reviews Stream", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = WebVerifiedText)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SurfaceWhite)
            )
        },
        containerColor = BackgroundLight
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Header Banner + Purge Test Reviews Action
            item {
                OwnerCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = WebDarkForest,
                                modifier = Modifier.size(42.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Star, contentDescription = null, tint = WebDarkGold, modifier = Modifier.size(22.dp))
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Customer Reviews", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
                                Text(
                                    "See what your customers think about their dining experience.",
                                    fontSize = 11.sp,
                                    color = TextSecondary
                                )
                            }
                        }

                        if (reviews.isNotEmpty()) {
                            OutlinedButton(
                                onClick = { showPurgeDialog = true },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, DangerRed.copy(alpha = 0.35f)),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = DangerRed, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(5.dp))
                                Text("Purge Test Reviews", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = DangerRed)
                            }
                        }
                    }
                }
            }

            // 2. Top 4 KPI Cards (2x2 mobile grid) + Rating Breakdown Card (matches Web 5 cards)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        // KPI 1: Average Rating
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = SurfaceWhite,
                            border = BorderStroke(1.dp, DividerStroke),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("AVERAGE RATING", fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = TextSecondary, modifier = Modifier.weight(1f))
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color(0xFFFFF4DC))
                                            .border(1.dp, Color(0xFFFDE6B0), RoundedCornerShape(8.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.Star, contentDescription = null, tint = WebDarkGold, modifier = Modifier.size(15.dp))
                                    }
                                }
                                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        if (summary.totalReviews > 0) String.format(Locale.US, "%.1f", summary.averageRating) else "—",
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.Black,
                                        color = TextPrimary
                                    )
                                    Text(
                                        if (summary.totalReviews > 0) "/ 5.0" else "No ratings",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextSecondary,
                                        modifier = Modifier.padding(bottom = 3.dp)
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    val filled = Math.round(summary.averageRating).toInt()
                                    (1..5).forEach { idx ->
                                        Icon(
                                            imageVector = if (idx <= filled) Icons.Default.Star else Icons.Outlined.StarOutline,
                                            contentDescription = null,
                                            tint = if (idx <= filled) WebGoldStar else DividerStroke,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                                HorizontalDivider(color = DividerStroke)
                                val reviewWord = if (summary.totalReviews == 1) "review" else "reviews"
                                Text(
                                    "Based on ${summary.totalReviews} verified $reviewWord",
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        // KPI 2: Total Reviews
                        ReviewKpiCard(
                            title = "TOTAL REVIEWS",
                            value = "${summary.totalReviews}",
                            valueColor = TextPrimary,
                            subtitle = "Customer submissions",
                            footerText = "100% verified dining orders",
                            footerColor = WebBlueText,
                            icon = Icons.Outlined.ChatBubbleOutline,
                            iconBg = WebSoftBlueBg,
                            iconBorder = WebSoftBlueBorder,
                            iconTint = WebBlueText,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        // KPI 3: Repeat Rate
                        ReviewKpiCard(
                            title = "REPEAT RATE",
                            value = if (summary.totalReviews > 0) "${summary.repeatRatePct}%" else "—",
                            valueColor = WebVerifiedText,
                            subtitle = "Would dine again",
                            footerText = "Positive revisit intention",
                            footerColor = WebVerifiedText,
                            icon = Icons.Outlined.ThumbUp,
                            iconBg = WebVerifiedBg,
                            iconBorder = WebVerifiedBorder,
                            iconTint = WebVerifiedText,
                            modifier = Modifier.weight(1f)
                        )

                        // KPI 4: Pending Reviews
                        ReviewKpiCard(
                            title = "PENDING REVIEWS",
                            value = "${summary.pendingReviewsCount}",
                            valueColor = WebCoralAccent,
                            subtitle = "Awaiting follow-up",
                            footerText = if (summary.pendingReviewsCount == 0) "All reviews resolved" else "Requires management review",
                            footerColor = WebCoralAccent,
                            icon = Icons.Outlined.Schedule,
                            iconBg = WebCoralSoftBg,
                            iconBorder = WebCoralBorder,
                            iconTint = WebCoralAccent,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // KPI 5: Rating Breakdown Distribution Card
                    OwnerCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("RATING BREAKDOWN", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                                Text("Distribution", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                            }
                            HorizontalDivider(color = DividerStroke)
                            listOf(5, 4, 3, 2, 1).forEach { star ->
                                val count = summary.starCounts[star] ?: 0
                                val pct = summary.starPercentages[star] ?: 0
                                val fraction = (pct / 100f).coerceIn(0f, 1f)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        "${star}★",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary,
                                        modifier = Modifier.width(24.dp)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(7.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(WebWarmCream)
                                            .border(0.75.dp, WebWarmBorder, RoundedCornerShape(4.dp))
                                    ) {
                                        if (fraction > 0f) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxHeight()
                                                    .fillMaxWidth(fraction)
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(
                                                        Brush.horizontalGradient(
                                                            listOf(Color(0xFFFBBF24), Color(0xFFE85D3F))
                                                        )
                                                    )
                                            )
                                        }
                                    }
                                    Text(
                                        "$count",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextSecondary,
                                        textAlign = TextAlign.End,
                                        modifier = Modifier.width(26.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. Experience Categories Bar (Food | Service | Cleanliness | Ambience)
            if (reviews.isNotEmpty()) {
                item {
                    OwnerCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("EXPERIENCE CATEGORIES:", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                CategoryAvgBadge("Food", summary.avgFood, Icons.Outlined.Restaurant, Color(0xFFE85D3F))
                                CategoryAvgBadge("Service", summary.avgService, Icons.Outlined.AutoAwesome, Color(0xFFF59E0B))
                                CategoryAvgBadge("Cleanliness", summary.avgCleanliness, Icons.Outlined.VerifiedUser, Color(0xFF16A34A))
                                CategoryAvgBadge("Ambience", summary.avgAmbience, Icons.Outlined.VolunteerActivism, Color(0xFF6366F1))
                            }
                        }
                    }
                }
            }

            // 4. Search, Compact Rating Filter Pills, Sort Dropdown & Results Summary
            item {
                OwnerCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search reviews, diner name, order ID...", fontSize = 12.sp) },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp)) },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Default.Close, contentDescription = "Clear search", tint = TextSecondary, modifier = Modifier.size(16.dp))
                                    }
                                }
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = BackgroundLight,
                                unfocusedContainerColor = BackgroundLight,
                                unfocusedBorderColor = DividerStroke
                            )
                        )

                        // Compact Star Filter Pills Container (matches Web rounded pill bar)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = BackgroundLight,
                            border = BorderStroke(1.dp, DividerStroke),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            FlowRow(
                                modifier = Modifier.padding(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                listOf(0 to "All Stars", 5 to "5★", 4 to "4★", 3 to "3★", 2 to "2★", 1 to "1★").forEach { (stars, label) ->
                                    val isSelected = selectedStarFilter == stars
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (isSelected) WebDarkForest else Color.Transparent,
                                        modifier = Modifier.clickable { selectedStarFilter = stars }
                                    ) {
                                        Text(
                                            text = label,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isSelected) Color.White else TextSecondary,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Compact Sort Dropdown Row
                        Box {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = BackgroundLight,
                                border = BorderStroke(1.dp, DividerStroke),
                                modifier = Modifier.clickable { sortMenuExpanded = true }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Default.SwapVert, contentDescription = null, tint = WebCoralAccent, modifier = Modifier.size(15.dp))
                                    Text("Sort:", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                                    Text(sortLabel, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(16.dp))
                                }
                            }
                            DropdownMenu(
                                expanded = sortMenuExpanded,
                                onDismissRequest = { sortMenuExpanded = false }
                            ) {
                                listOf(
                                    "newest" to "Newest First",
                                    "oldest" to "Oldest First",
                                    "highest" to "Highest Rating",
                                    "lowest" to "Lowest Rating"
                                ).forEach { (key, label) ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                label,
                                                fontSize = 12.sp,
                                                fontWeight = if (sortBy == key) FontWeight.Bold else FontWeight.Normal,
                                                color = if (sortBy == key) WebDarkForest else TextPrimary
                                            )
                                        },
                                        onClick = {
                                            sortBy = key
                                            sortMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = DividerStroke)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val suffix = buildString {
                                if (selectedStarFilter != 0) append(" (${selectedStarFilter}★ only)")
                                if (searchQuery.isNotBlank()) append(" matching \"${searchQuery.trim()}\"")
                            }
                            Text(
                                "Showing ${filteredReviews.size} of ${reviews.size} reviews$suffix",
                                fontSize = 11.sp,
                                color = TextSecondary,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                            if (selectedStarFilter != 0 || searchQuery.isNotBlank()) {
                                Text(
                                    "Reset filters",
                                    fontSize = 11.sp,
                                    color = WebCoralAccent,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable {
                                        selectedStarFilter = 0
                                        searchQuery = ""
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // 5. Reviews List / Empty States
            if (reviews.isEmpty()) {
                item {
                    OwnerCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(WebWarmCream)
                                    .border(1.dp, WebWarmBorder, RoundedCornerShape(16.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Star, contentDescription = null, tint = WebGoldStar, modifier = Modifier.size(28.dp))
                            }
                            Text("No customer reviews yet.", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                            Text(
                                "When customers submit reviews, they will appear here. Guest ratings from digital receipts and dining feedback will be automatically synced in real time.",
                                fontSize = 11.5.sp,
                                color = TextSecondary,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else if (filteredReviews.isEmpty()) {
                item {
                    OwnerCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(BackgroundLight)
                                    .border(1.dp, DividerStroke, RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(22.dp))
                            }
                            Text("No reviews match your filters", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                            Text(
                                "Try adjusting your search keywords or select \"All Stars\" to see all customer feedback.",
                                fontSize = 11.5.sp,
                                color = TextSecondary,
                                textAlign = TextAlign.Center
                            )
                            Button(
                                onClick = {
                                    selectedStarFilter = 0
                                    searchQuery = ""
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = WebDarkForest),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("Clear Filters", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            } else {
                items(filteredReviews, key = { it.id }) { review ->
                    ReviewCard(
                        review = review,
                        onDeleteClick = { deleteTarget = review }
                    )
                }
            }
        }
    }

    if (deleteTarget != null) {
        val targetOrder = ReviewSummaryCalculator.formatOrderId(deleteTarget?.orderId.orEmpty()).ifBlank { "Direct" }
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete Customer Review?", fontWeight = FontWeight.Bold, fontSize = 15.sp) },
            text = {
                Text(
                    "Are you sure you want to permanently delete this review for Order #$targetOrder from Firestore?",
                    fontSize = 12.5.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        deleteTarget?.id?.let(onDeleteReview)
                        deleteTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
                ) {
                    Text("Delete Review", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel", color = TextSecondary) }
            }
        )
    }

    if (showPurgeDialog) {
        val testCount = remember(reviews) { reviews.count { ReviewSummaryCalculator.isTestReview(it) } }
        AlertDialog(
            onDismissRequest = { showPurgeDialog = false },
            title = { Text("Purge All Test Reviews?", fontWeight = FontWeight.Bold, fontSize = 15.sp) },
            text = {
                Text(
                    if (testCount > 0) "Remove $testCount test/sample review(s) from Firestore? Only genuine diner reviews will remain."
                    else "No sample or test reviews detected right now.",
                    fontSize = 12.5.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onPurgeTestReviews()
                        showPurgeDialog = false
                    },
                    enabled = testCount > 0,
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
                ) {
                    Text("Purge Test Reviews", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPurgeDialog = false }) { Text("Cancel", color = TextSecondary) }
            }
        )
    }
}

@Composable
private fun ReviewKpiCard(
    title: String,
    value: String,
    valueColor: Color,
    subtitle: String,
    footerText: String,
    footerColor: Color,
    icon: ImageVector,
    iconBg: Color,
    iconBorder: Color,
    iconTint: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = SurfaceWhite,
        border = BorderStroke(1.dp, DividerStroke),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = TextSecondary, modifier = Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(iconBg)
                        .border(1.dp, iconBorder, RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(15.dp))
                }
            }
            Text(value, fontSize = 24.sp, fontWeight = FontWeight.Black, color = valueColor)
            Text(subtitle, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            HorizontalDivider(color = DividerStroke)
            Text(footerText, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = footerColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun CategoryAvgBadge(label: String, avg: Double, icon: ImageVector, iconTint: Color) {
    Surface(
        color = WebWarmCream,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, WebWarmBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(13.dp))
            Text(
                "$label: ${String.format(Locale.US, "%.1f", avg)} / 5",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReviewCard(
    review: ReviewRecord,
    onDeleteClick: () -> Unit
) {
    val displayName = remember(review.isAnonymous, review.customerName) {
        ReviewSummaryCalculator.effectiveDisplayName(review)
    }
    val initialChar = displayName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "G"
    val formattedDate = remember(review.createdAt) { formatReviewTimestamp(review.createdAt) }
    val cleanOrderId = remember(review.orderId) { ReviewSummaryCalculator.formatOrderId(review.orderId) }
    val cleanTable = remember(review.tableNumber) { ReviewSummaryCalculator.formatTableLabel(review.tableNumber) }

    val subtitleParts = buildList {
        if (cleanOrderId.isNotBlank()) add("Order #$cleanOrderId")
        if (formattedDate.isNotBlank()) add(formattedDate)
        if (cleanTable.isNotBlank()) add("Table $cleanTable")
    }.joinToString(" • ")

    val validComment = remember(review.comments) { ReviewSummaryCalculator.validCommentOrNull(review.comments) }

    OwnerCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (review.isAnonymous) Color(0xFFF1F5F9) else WebWarmCream)
                            .border(
                                1.dp,
                                if (review.isAnonymous) Color(0xFFE2E8F0) else WebWarmBorder,
                                RoundedCornerShape(10.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (review.isAnonymous) {
                            Icon(Icons.Outlined.Shield, contentDescription = null, tint = Color(0xFF475569), modifier = Modifier.size(16.dp))
                        } else {
                            Text(initialChar, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = Color(0xFFE85D3F))
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(displayName, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = TextPrimary)
                            if (review.isAnonymous) {
                                Surface(
                                    color = Color(0xFFF1F5F9),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, Color(0xFFE2E8F0))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(Icons.Outlined.Shield, contentDescription = null, tint = Color(0xFF475569), modifier = Modifier.size(10.dp))
                                        Text("Anonymous", fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFF475569))
                                    }
                                }
                            } else {
                                Surface(
                                    color = WebVerifiedBg,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, WebVerifiedBorder)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(Icons.Outlined.HowToReg, contentDescription = null, tint = WebVerifiedText, modifier = Modifier.size(10.dp))
                                        Text("Verified", fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = WebVerifiedText)
                                    }
                                }
                            }
                        }
                        if (subtitleParts.isNotBlank()) {
                            Text(subtitleParts, fontSize = 10.5.sp, color = TextSecondary)
                        }
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(
                        color = WebWarmCream,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, WebWarmBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(1.5.dp)
                        ) {
                            (1..5).forEach { s ->
                                val filled = s <= review.rating
                                Icon(
                                    imageVector = if (filled) Icons.Default.Star else Icons.Outlined.StarOutline,
                                    contentDescription = null,
                                    tint = if (filled) WebDarkGold else Color(0xFFDAD2CA),
                                    modifier = Modifier.size(11.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(3.dp))
                            Text("${review.rating}.0", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                        }
                    }
                    IconButton(onClick = onDeleteClick, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "Delete Review", tint = TextSecondary, modifier = Modifier.size(16.dp))
                    }
                }
            }

            // Subcategory Scores Chips + "Would visit again" pill
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (review.foodQuality in 1..5) {
                    MiniScoreChip("Food", review.foodQuality, Icons.Outlined.Restaurant, Color(0xFFB33E26))
                }
                if (review.serviceSpeed in 1..5) {
                    MiniScoreChip("Service", review.serviceSpeed, Icons.Outlined.AutoAwesome, Color(0xFFD97706))
                }
                if (review.cleanliness in 1..5) {
                    MiniScoreChip("Clean", review.cleanliness, Icons.Outlined.VerifiedUser, Color(0xFF047857))
                }
                if (review.ambience in 1..5) {
                    MiniScoreChip("Ambience", review.ambience, Icons.Outlined.VolunteerActivism, Color(0xFF4338CA))
                }

                if (review.revisitIntention.equals("Yes", true) || review.wouldRecommend) {
                    Surface(
                        color = WebVerifiedBg,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, WebVerifiedBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = WebVerifiedText, modifier = Modifier.size(11.dp))
                            Text(
                                "Would visit again",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = WebVerifiedText
                            )
                        }
                    }
                }
            }

            // Written Comment / Fallback
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (validComment != null) Color(0xFFF8F6F2) else Color(0xFFF9F9F8),
                border = BorderStroke(
                    1.dp,
                    if (validComment != null) DividerStroke else DividerStroke.copy(alpha = 0.5f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (validComment != null) "\"$validComment\"" else "No written comment",
                    fontSize = 12.sp,
                    color = if (validComment != null) TextPrimary else TextSecondary,
                    fontStyle = FontStyle.Italic,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun MiniScoreChip(label: String, score: Int, icon: ImageVector, iconTint: Color) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = Color(0xFFF8F6F2),
        border = BorderStroke(1.dp, DividerStroke)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(11.dp))
            Text(
                "$label: ${score}★",
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
        }
    }
}

private fun formatReviewTimestamp(rawIso: String): String {
    if (rawIso.isBlank()) return ""
    return try {
        val parsed = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.parse(rawIso.take(19)) ?: return rawIso.take(10)
        val out = SimpleDateFormat("MMM d, yyyy, h:mm a", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("Asia/Kolkata")
        }
        out.format(parsed)
    } catch (_: Exception) {
        rawIso.take(10)
    }
}
