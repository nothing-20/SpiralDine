package com.spiraldine.owner.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.owner.data.model.ReviewRecord
import com.spiraldine.owner.data.model.ReviewSummaryCalculator
import com.spiraldine.owner.theme.*
import com.spiraldine.owner.ui.components.OwnerCard
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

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

    var deleteTarget by remember { mutableStateOf<ReviewRecord?>(null) }
    var showPurgeDialog by remember { mutableStateOf(false) }

    val summary = remember(reviews) { ReviewSummaryCalculator.calculate(reviews) }

    val filteredReviews = remember(reviews, searchQuery, selectedStarFilter, sortBy) {
        val base = reviews.filter { rev ->
            val q = searchQuery.trim().lowercase()
            val matchesSearch = q.isBlank() ||
                rev.customerName.lowercase().contains(q) ||
                rev.comments.lowercase().contains(q) ||
                rev.orderId.lowercase().contains(q) ||
                rev.tableNumber.lowercase().contains(q)

            val matchesStar = selectedStarFilter == 0 || rev.rating == selectedStarFilter
            matchesSearch && matchesStar
        }
        when (sortBy) {
            "oldest" -> base.sortedBy { it.createdAt }
            "highest" -> base.sortedWith(compareByDescending<ReviewRecord> { it.rating }.thenByDescending { it.createdAt })
            "lowest" -> base.sortedWith(compareBy<ReviewRecord> { it.rating }.thenByDescending { it.createdAt })
            else -> base.sortedByDescending { it.createdAt }
        }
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
                        color = SuccessGreenLight,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, ForestGreen.copy(alpha = 0.25f)),
                        modifier = Modifier.padding(end = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = ForestGreen, modifier = Modifier.size(12.dp))
                            Text("Live Stream", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = ForestGreen)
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
            // 1. Header Banner + Purge Test Reviews
            item {
                OwnerCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color(0xFF12352D),
                                modifier = Modifier.size(42.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Star, contentDescription = null, tint = WarningAmber, modifier = Modifier.size(22.dp))
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Customer Reviews", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
                                Text("See what your customers think about their dining experience.", fontSize = 11.sp, color = TextSecondary)
                            }
                        }

                        if (reviews.isNotEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = { showPurgeDialog = true },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, DangerRed.copy(alpha = 0.35f)),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = DangerRed, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Purge Test Reviews", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = DangerRed)
                                }

                                Surface(
                                    color = SuccessGreenLight,
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(1.dp, ForestGreen.copy(alpha = 0.25f))
                                ) {
                                    Text(
                                        "Live Reviews Stream",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = ForestGreen,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 2. Top 4 KPI Cards (2x2 mobile grid) + Rating Breakdown Card (matches Web 5 cards)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReviewKpiCard(
                            title = "AVERAGE RATING",
                            value = if (summary.totalReviews > 0) "${String.format(Locale.US, "%.1f", summary.averageRating)} / 5.0" else "—",
                            subtitle = "Based on ${summary.totalReviews} verified reviews",
                            icon = Icons.Default.Star,
                            accent = WarningAmber,
                            modifier = Modifier.weight(1f)
                        )
                        ReviewKpiCard(
                            title = "TOTAL REVIEWS",
                            value = "${summary.totalReviews}",
                            subtitle = "Customer submissions",
                            icon = Icons.Outlined.ChatBubbleOutline,
                            accent = InfoBlue,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReviewKpiCard(
                            title = "REPEAT RATE",
                            value = if (summary.totalReviews > 0) "${summary.repeatRatePct}%" else "—",
                            subtitle = "Would dine again",
                            icon = Icons.Outlined.ThumbUp,
                            accent = ForestGreen,
                            modifier = Modifier.weight(1f)
                        )
                        ReviewKpiCard(
                            title = "PENDING REVIEWS",
                            value = "${summary.pendingReviewsCount}",
                            subtitle = if (summary.pendingReviewsCount == 0) "All reviews resolved" else "Awaiting follow-up",
                            icon = Icons.Outlined.Schedule,
                            accent = DangerRed,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Rating Breakdown Distribution Card
                    OwnerCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("RATING BREAKDOWN", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                                Text("Distribution", fontSize = 10.sp, color = TextSecondary)
                            }
                            listOf(5, 4, 3, 2, 1).forEach { star ->
                                val count = summary.starCounts[star] ?: 0
                                val pct = summary.starPercentages[star] ?: 0
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("${star}★", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextPrimary, modifier = Modifier.width(24.dp))
                                    LinearProgressIndicator(
                                        progress = { (pct / 100f).coerceIn(0f, 1f) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(7.dp)
                                            .clip(RoundedCornerShape(4.dp)),
                                        color = if (star >= 4) WarningAmber else if (star == 3) InfoBlue else DangerRed,
                                        trackColor = CreamBeige
                                    )
                                    Text("$count", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextSecondary, modifier = Modifier.width(24.dp))
                                }
                            }
                        }
                    }
                }
            }

            // 3. Experience Categories Bar (Food | Service | Cleanliness | Ambience)
            item {
                OwnerCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("EXPERIENCE CATEGORIES:", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CategoryAvgBadge("Food", summary.avgFood, TerracottaOrange)
                            CategoryAvgBadge("Service", summary.avgService, WarningAmber)
                            CategoryAvgBadge("Cleanliness", summary.avgCleanliness, ForestGreen)
                            CategoryAvgBadge("Ambience", summary.avgAmbience, Color(0xFF7C3AED))
                        }
                    }
                }
            }

            // 4. Search, Wrapping Star Filters, Sort Options & Count Summary
            item {
                OwnerCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search reviews, diner name, order ID...", fontSize = 12.sp) },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = BackgroundLight,
                                unfocusedContainerColor = BackgroundLight,
                                unfocusedBorderColor = DividerStroke
                            )
                        )

                        // Wrapping Star Filters (All Stars, 5★ .. 1★)
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(0 to "All Stars", 5 to "5★", 4 to "4★", 3 to "3★", 2 to "2★", 1 to "1★").forEach { (stars, label) ->
                                val isSelected = selectedStarFilter == stars
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { selectedStarFilter = stars },
                                    label = { Text(label, fontSize = 11.5.sp, fontWeight = FontWeight.Bold) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = Color(0xFF12352D),
                                        selectedLabelColor = Color.White
                                    )
                                )
                            }
                        }

                        // Sort Pills
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Sort:", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                listOf(
                                    "newest" to "Newest First",
                                    "oldest" to "Oldest",
                                    "highest" to "Highest ★",
                                    "lowest" to "Lowest ★"
                                ).forEach { (key, label) ->
                                    val sel = sortBy == key
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (sel) TerracottaOrangeLight else CreamBeige,
                                        border = BorderStroke(1.dp, if (sel) TerracottaOrange else DividerStroke),
                                        modifier = Modifier.clickable { sortBy = key }
                                    ) {
                                        Text(
                                            label,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (sel) TerracottaOrange else TextPrimary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = DividerStroke)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Showing ${filteredReviews.size} of ${reviews.size} reviews",
                                fontSize = 11.sp,
                                color = TextSecondary,
                                fontWeight = FontWeight.Medium
                            )
                            if (selectedStarFilter != 0 || searchQuery.isNotBlank()) {
                                Text(
                                    "Reset filters",
                                    fontSize = 11.sp,
                                    color = TerracottaOrange,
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

            // 5. Reviews List
            if (filteredReviews.isEmpty()) {
                item {
                    OwnerCard(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("No reviews match your filter", color = TextSecondary, fontSize = 13.sp)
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
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete Review?", fontWeight = FontWeight.Bold, fontSize = 15.sp) },
            text = { Text("Delete review from ${deleteTarget?.customerName}? This removes it from Firestore.", fontSize = 12.5.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        deleteTarget?.id?.let(onDeleteReview)
                        deleteTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
                ) {
                    Text("Delete", fontWeight = FontWeight.Bold)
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
            title = { Text("Purge Test Reviews?", fontWeight = FontWeight.Bold, fontSize = 15.sp) },
            text = {
                Text(
                    if (testCount > 0) "Remove $testCount test/sample review(s) from Firestore?"
                    else "No sample/test reviews detected right now.",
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
                    Text("Purge Now", fontWeight = FontWeight.Bold)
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
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = SurfaceWhite,
        border = BorderStroke(1.dp, DividerStroke),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = TextSecondary, modifier = Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(accent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
                }
            }
            Text(value, fontSize = 18.sp, fontWeight = FontWeight.Black, color = TextPrimary)
            Text(subtitle, fontSize = 10.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun CategoryAvgBadge(label: String, avg: Double, accent: Color) {
    Surface(
        color = accent.copy(alpha = 0.10f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.25f))
    ) {
        Text(
            "$label: ${String.format(Locale.US, "%.1f", avg)} / 5",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = TextPrimary,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReviewCard(
    review: ReviewRecord,
    onDeleteClick: () -> Unit
) {
    val initialChar = review.customerName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "G"
    val formattedDate = remember(review.createdAt) { formatReviewTimestamp(review.createdAt) }
    val subtitleParts = buildList {
        if (review.orderId.isNotBlank()) add("Order #${review.orderId}")
        if (formattedDate.isNotBlank()) add(formattedDate)
        if (review.tableNumber.isNotBlank()) add("Table ${review.tableNumber}")
        else if (review.diningOption.isNotBlank()) add(review.diningOption)
    }.joinToString(" • ")

    OwnerCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(TerracottaOrangeLight),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(initialChar, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = TerracottaOrange)
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(review.customerName, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = TextPrimary)
                            if (review.orderId.isNotBlank()) {
                                Surface(color = SuccessGreenLight, shape = RoundedCornerShape(6.dp)) {
                                    Text(
                                        "Verified",
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = ForestGreen,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        if (subtitleParts.isNotBlank()) {
                            Text(subtitleParts, fontSize = 10.5.sp, color = TextSecondary)
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(
                        color = WarningAmberLight,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, WarningYellow.copy(alpha = 0.35f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(Icons.Default.Star, contentDescription = null, tint = WarningAmber, modifier = Modifier.size(12.dp))
                            Text("${review.rating}.0", fontSize = 11.sp, fontWeight = FontWeight.Black, color = TextPrimary)
                        }
                    }
                    IconButton(onClick = onDeleteClick, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "Delete Review", tint = TextSecondary, modifier = Modifier.size(16.dp))
                    }
                }
            }

            // Category Pills + Revisit Badge (Food | Service | Clean | Ambience | Would visit again)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MiniScoreChip("Food", review.foodQuality)
                MiniScoreChip("Service", review.serviceSpeed)
                MiniScoreChip("Clean", review.cleanliness)
                MiniScoreChip("Ambience", review.ambience)

                if (review.revisitIntention.equals("Yes", true) || review.wouldRecommend) {
                    Surface(color = SuccessGreenLight, shape = RoundedCornerShape(6.dp)) {
                        Text(
                            "Would visit again",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = ForestGreen,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = CreamBeige,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = review.comments.ifBlank { "No written comment" },
                    fontSize = 12.sp,
                    color = if (review.comments.isBlank()) TextSecondary else TextPrimary,
                    fontStyle = if (review.comments.isBlank()) FontStyle.Italic else FontStyle.Normal,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun MiniScoreChip(label: String, score: Int) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = CreamBeige,
        border = BorderStroke(1.dp, DividerStroke)
    ) {
        Text(
            "$label: ${score}★",
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = TextPrimary,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
        )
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
