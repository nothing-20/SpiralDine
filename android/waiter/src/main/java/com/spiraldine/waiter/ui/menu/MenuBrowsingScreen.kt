package com.spiraldine.waiter.ui.menu

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.waiter.data.model.WaiterMenuCategory
import com.spiraldine.waiter.data.model.WaiterMenuCombo
import com.spiraldine.waiter.data.model.WaiterMenuItem
import com.spiraldine.waiter.data.model.WaiterTable
import com.spiraldine.waiter.data.model.WaiterUserProfile
import com.spiraldine.waiter.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MenuBrowsingScreen(
    profile: WaiterUserProfile,
    viewModel: MenuBrowsingViewModel,
    onNavigateToFloorPlan: () -> Unit,
    onLockNow: () -> Unit,
    onSignOut: () -> Unit,
    tables: List<WaiterTable> = emptyList(),
    onSubmitOrderForTable: ((table: WaiterTable, instructions: String) -> Unit)? = null,
    onOpenTableCart: ((table: WaiterTable) -> Unit)? = null,
    isSubmittingOrder: Boolean = false,
    orderSubmissionError: String? = null,
    onOpenDrawer: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    var isSummarySheetOpen by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                navigationIcon = {
                    if (onOpenDrawer != null) {
                        IconButton(onClick = onOpenDrawer) {
                            Icon(
                                imageVector = Icons.Default.Menu,
                                contentDescription = "Open Menu",
                                tint = TextPrimary
                            )
                        }
                    }
                },
                title = {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Menu Availability",
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = TextPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = WaiterTealLight
                            ) {
                                Text(
                                    text = profile.branchId ?: viewModel.branchId,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = WaiterTeal,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = profile.restaurantName ?: "SpiralDine",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                },
                actions = {
                    // Switch to Floor Plan Tab
                    IconButton(onClick = onNavigateToFloorPlan) {
                        Icon(
                            imageVector = Icons.Default.TableRestaurant,
                            contentDescription = "Tables Floor Plan",
                            tint = WaiterNavy
                        )
                    }

                    // Refresh
                    IconButton(onClick = { viewModel.refresh() }) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh Menu",
                            tint = WaiterNavy
                        )
                    }

                    // Lock
                    IconButton(onClick = onLockNow) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Lock Terminal",
                            tint = TextSecondary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = CardWhite)
            )
        },
        bottomBar = {
            // Floating Selection Summary Preview Bar
            val currentSummary = (uiState as? MenuUiState.Success)?.orderSummary
            if (currentSummary != null && currentSummary.items.isNotEmpty()) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = WaiterNavy,
                    shadowElevation = 6.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { isSummarySheetOpen = true }
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .background(Color.White.copy(alpha = 0.2f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${currentSummary.totalCount}",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "Selection Preview",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                                Text(
                                    text = "Tap to review • Local only",
                                    color = Color.White.copy(alpha = 0.7f),
                                    fontSize = 11.sp
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val activeCurrency = (uiState as? MenuUiState.Success)?.currencySymbol ?: "₹"
                            Text(
                                text = formatPriceCents(currentSummary.estimatedSubtotalCents, activeCurrency),
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 16.sp
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = "Review",
                                tint = Color.White
                            )
                        }
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(WarmCanvas)
        ) {
            // Offline / Stale Cache Warning Banner
            val isOffline = (uiState as? MenuUiState.Success)?.isOffline == true ||
                            (uiState as? MenuUiState.Empty)?.isOffline == true
            AnimatedVisibility(
                visible = isOffline,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Surface(
                    color = WarningAmberLight,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.CloudOff,
                            contentDescription = "Offline",
                            tint = WarningAmber,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Offline Mode: Showing cached menu. Live dish availability may vary.",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF856404)
                        )
                    }
                }
            }

            // Search Bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { viewModel.setSearchQuery(it) },
                placeholder = { Text("Search dishes, ingredients, allergens...") },
                leadingIcon = {
                    Icon(imageVector = Icons.Default.Search, contentDescription = "Search", tint = TextMuted)
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { viewModel.setSearchQuery("") }) {
                            Icon(imageVector = Icons.Default.Close, contentDescription = "Clear", tint = TextMuted)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Color.White,
                    unfocusedContainerColor = Color.White,
                    focusedBorderColor = WaiterNavy,
                    unfocusedBorderColor = Color(0xFFE0E0E0)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )

            when (val state = uiState) {
                is MenuUiState.Loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = WaiterNavy)
                    }
                }

                is MenuUiState.Error -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Default.ErrorOutline,
                                contentDescription = "Error",
                                tint = ErrorRed,
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = state.message,
                                color = ErrorRed,
                                textAlign = TextAlign.Center,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Button(
                                onClick = { viewModel.refresh() },
                                colors = ButtonDefaults.buttonColors(containerColor = WaiterNavy)
                            ) {
                                Text("Retry")
                            }
                        }
                    }
                }

                is MenuUiState.Empty -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        if (state.categories.isNotEmpty()) {
                            CategoryRow(
                                categories = state.categories,
                                hasCombos = false,
                                selectedCategory = "ALL",
                                onSelect = { viewModel.selectCategory(it) }
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Default.RestaurantMenu,
                                    contentDescription = "Empty",
                                    tint = TextMuted,
                                    modifier = Modifier.size(48.dp)
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = state.message,
                                    color = TextSecondary,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                Button(
                                    onClick = {
                                        viewModel.setSearchQuery("")
                                        viewModel.selectCategory("ALL")
                                        viewModel.setDietaryFilter(DietaryFilter.ALL)
                                        viewModel.setAvailabilityFilter(AvailabilityFilter.ALL)
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = WaiterNavy)
                                ) {
                                    Text("Reset Filters")
                                }
                            }
                        }
                    }
                }

                is MenuUiState.Success -> {
                    // Mobile Menu Availability Badge Summary Row
                    val availCount = state.displayedItems.count { it.isAvailable && !it.isSoldOut }
                    val soldCount = state.displayedItems.count { !it.isAvailable || it.isSoldOut }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = SuccessGreenLight,
                            onClick = { viewModel.setAvailabilityFilter(AvailabilityFilter.AVAILABLE_ONLY) }
                        ) {
                            Text(
                                text = "AVAILABLE ($availCount)",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = SuccessGreenDark,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (soldCount > 0) ErrorRedLight else CardWhite,
                            border = BorderStroke(1.dp, WarmBorder),
                            onClick = { viewModel.setAvailabilityFilter(AvailabilityFilter.ALL) }
                        ) {
                            Text(
                                text = "SOLD OUT ($soldCount)",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (soldCount > 0) ErrorRed else TextSecondary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }

                    // Category Chips Bar
                    CategoryRow(
                        categories = state.categories,
                        hasCombos = state.combos.isNotEmpty(),
                        selectedCategory = state.selectedCategory,
                        onSelect = { viewModel.selectCategory(it) }
                    )

                    // Dietary & Sort Filters Row
                    DietaryFilterRow(
                        dietaryFilter = state.dietaryFilter,
                        availabilityFilter = state.availabilityFilter,
                        sortOption = state.sortOption,
                        onDietaryChange = { viewModel.setDietaryFilter(it) },
                        onAvailabilityChange = { viewModel.setAvailabilityFilter(it) },
                        onSortChange = { viewModel.setSortOption(it) }
                    )

                    // Catalog Content (Responsive Grid: 1 col phone, 2-3 col tablet)
                    if (state.selectedCategory == "COMBOS") {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 280.dp),
                            contentPadding = PaddingValues(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(state.combos, key = { it.id }) { combo ->
                                ComboCard(combo = combo, currencySymbol = state.currencySymbol)
                            }
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 300.dp),
                            contentPadding = PaddingValues(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(state.displayedItems, key = { it.id }) { item ->
                                val itemQty = state.orderSummary.items
                                    .filter { it.item.id == item.id }
                                    .sumOf { it.quantity }
                                MenuItemCard(
                                    item = item,
                                    onClick = { viewModel.selectItemForDetail(item) },
                                    currencySymbol = state.currencySymbol,
                                    quantity = itemQty,
                                    onAddClick = { viewModel.incrementSummaryItem(item) },
                                    onIncrementClick = { viewModel.incrementSummaryItem(item) },
                                    onDecrementClick = { viewModel.decrementSummaryItem(item) }
                                )
                            }
                        }
                    }

                    // Item Detail Modal
                    state.selectedItemForDetail?.let { item ->
                        ItemDetailModal(
                            item = item,
                            variants = state.selectedItemVariants,
                            addons = state.selectedItemAddons,
                            onDismiss = { viewModel.selectItemForDetail(null) },
                            currencySymbol = state.currencySymbol,
                            onAddToSummary = { selectedItem, variant, addons, quantity, notes ->
                                viewModel.addItemToSummary(selectedItem, variant, addons, quantity, notes)
                            }
                        )
                    }

                    // Order Summary Preview Sheet
                    if (isSummarySheetOpen) {
                        OrderSummaryPreviewSheet(
                            summary = state.orderSummary,
                            tables = tables,
                            onDismiss = { isSummarySheetOpen = false },
                            onRemoveItem = { viewModel.removeItemFromSummary(it) },
                            onClearAll = { viewModel.clearSummary() },
                            onSubmitOrder = { table, instructions ->
                                onSubmitOrderForTable?.invoke(table, instructions)
                            },
                            onOpenTableCart = { table ->
                                isSummarySheetOpen = false
                                onOpenTableCart?.invoke(table)
                            },
                            isSubmitting = isSubmittingOrder,
                            errorMessage = orderSubmissionError,
                            currencySymbol = state.currencySymbol
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CategoryRow(
    categories: List<WaiterMenuCategory>,
    hasCombos: Boolean,
    selectedCategory: String,
    onSelect: (String) -> Unit
) {
    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        FilterChip(
            selected = selectedCategory == "ALL",
            onClick = { onSelect("ALL") },
            label = { Text("All Dishes", fontWeight = FontWeight.Bold) },
            colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = WaiterNavy,
                selectedLabelColor = Color.White
            )
        )

        categories.forEach { cat ->
            FilterChip(
                selected = selectedCategory == cat.id,
                onClick = { onSelect(cat.id) },
                label = { Text(cat.name, fontWeight = FontWeight.SemiBold) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = WaiterNavy,
                    selectedLabelColor = Color.White
                )
            )
        }

        if (hasCombos) {
            FilterChip(
                selected = selectedCategory == "COMBOS",
                onClick = { onSelect("COMBOS") },
                label = { Text("Combos", fontWeight = FontWeight.Bold) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = WaiterNavy,
                    selectedLabelColor = Color.White
                )
            )
        }
    }
}

@Composable
fun DietaryFilterRow(
    dietaryFilter: DietaryFilter,
    availabilityFilter: AvailabilityFilter,
    sortOption: MenuSortOption,
    onDietaryChange: (DietaryFilter) -> Unit,
    onAvailabilityChange: (AvailabilityFilter) -> Unit,
    onSortChange: (MenuSortOption) -> Unit
) {
    var isSortExpanded by remember { mutableStateOf(false) }

    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // Veg Only Filter
        FilterChip(
            selected = dietaryFilter == DietaryFilter.VEG_ONLY,
            onClick = {
                onDietaryChange(if (dietaryFilter == DietaryFilter.VEG_ONLY) DietaryFilter.ALL else DietaryFilter.VEG_ONLY)
            },
            label = { Text("Veg Only", fontSize = 12.sp) },
            colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = Color(0xFFE8F5E9),
                selectedLabelColor = Color(0xFF2E7D32)
            )
        )

        // Non-Veg Only Filter
        FilterChip(
            selected = dietaryFilter == DietaryFilter.NON_VEG_ONLY,
            onClick = {
                onDietaryChange(if (dietaryFilter == DietaryFilter.NON_VEG_ONLY) DietaryFilter.ALL else DietaryFilter.NON_VEG_ONLY)
            },
            label = { Text("Non-Veg", fontSize = 12.sp) }
        )

        // Available Only Filter
        FilterChip(
            selected = availabilityFilter == AvailabilityFilter.AVAILABLE_ONLY,
            onClick = {
                onAvailabilityChange(if (availabilityFilter == AvailabilityFilter.AVAILABLE_ONLY) AvailabilityFilter.ALL else AvailabilityFilter.AVAILABLE_ONLY)
            },
            label = { Text("Available", fontSize = 12.sp) }
        )

        // Sort Selector
        Box {
            AssistChip(
                onClick = { isSortExpanded = true },
                label = {
                    Text(
                        text = "Sort: ${sortOption.name.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }}",
                        fontSize = 12.sp
                    )
                },
                trailingIcon = {
                    Icon(imageVector = Icons.Default.ArrowDropDown, contentDescription = "Sort")
                }
            )
            DropdownMenu(
                expanded = isSortExpanded,
                onDismissRequest = { isSortExpanded = false }
            ) {
                DropdownMenuItem(
                    text = { Text("Recommended") },
                    onClick = { onSortChange(MenuSortOption.RECOMMENDED); isSortExpanded = false }
                )
                DropdownMenuItem(
                    text = { Text("Bestseller") },
                    onClick = { onSortChange(MenuSortOption.BEST_SELLER); isSortExpanded = false }
                )
                DropdownMenuItem(
                    text = { Text("Price: Low to High") },
                    onClick = { onSortChange(MenuSortOption.PRICE_LOW_TO_HIGH); isSortExpanded = false }
                )
                DropdownMenuItem(
                    text = { Text("Price: High to Low") },
                    onClick = { onSortChange(MenuSortOption.PRICE_HIGH_TO_LOW); isSortExpanded = false }
                )
                DropdownMenuItem(
                    text = { Text("Name (A to Z)") },
                    onClick = { onSortChange(MenuSortOption.NAME_ASC); isSortExpanded = false }
                )
            }
        }
    }
}

@Composable
fun ComboCard(combo: WaiterMenuCombo, modifier: Modifier = Modifier, currencySymbol: String = "₹") {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = combo.name,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Text(
                    text = formatPriceCents(combo.priceCents, currencySymbol),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = WaiterNavy
                )
            }
            if (combo.description.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = combo.description,
                    fontSize = 12.sp,
                    color = TextSecondary
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Includes:",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = TextMuted
            )
            combo.items.forEach { ci ->
                Text(
                    text = "• ${ci.quantity}x ${ci.itemName ?: ci.itemId}",
                    fontSize = 12.sp,
                    color = TextPrimary
                )
            }
        }
    }
}
