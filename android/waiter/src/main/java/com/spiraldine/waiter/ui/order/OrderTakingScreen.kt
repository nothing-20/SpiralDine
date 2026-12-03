package com.spiraldine.waiter.ui.order

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import com.spiraldine.waiter.data.model.WaiterMenuItem
import com.spiraldine.waiter.data.model.WaiterTable
import com.spiraldine.waiter.data.model.WaiterUserProfile
import com.spiraldine.waiter.ui.menu.ItemDetailModal
import com.spiraldine.waiter.ui.menu.MenuItemCard
import com.spiraldine.waiter.ui.menu.formatPriceCents
import com.spiraldine.waiter.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrderTakingScreen(
    profile: WaiterUserProfile,
    table: WaiterTable,
    viewModel: OrderTakingViewModel,
    onBackToFloorPlan: () -> Unit,
    onLockNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    val categories by viewModel.categories.collectAsState()
    val menuItems by viewModel.menuItems.collectAsState()
    val cart by viewModel.cart.collectAsState()
    val submissionState by viewModel.submissionState.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val selectedCatId by viewModel.selectedCategoryId.collectAsState()
    val currencySymbol by viewModel.currencySymbol.collectAsState()

    var isReviewSheetOpen by remember { mutableStateOf(false) }
    var itemForCustomization by remember { mutableStateOf<WaiterMenuItem?>(null) }

    // Filter items based on search and selected category
    val filteredItems = remember(menuItems, searchQuery, selectedCatId) {
        menuItems.filter { item ->
            val matchesCategory = selectedCatId == null || item.categoryId == selectedCatId
            val matchesSearch = searchQuery.isBlank() ||
                item.name.contains(searchQuery, ignoreCase = true) ||
                item.categoryName.contains(searchQuery, ignoreCase = true)
            matchesCategory && matchesSearch
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Table ${table.tableNumber}",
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
                                    text = "${table.section} • ${table.floor}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = WaiterTeal,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = if (table.hasActiveOrder) "Additional Order (Round 2)" else "Primary Order (Round 1)",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBackToFloorPlan) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to Tables",
                            tint = WaiterNavy
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onLockNow) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Lock",
                            tint = TextSecondary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White)
            )
        },
        bottomBar = {
            // Floating Cart Action Bar
            if (!cart.isEmpty) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = WaiterNavy,
                    shadowElevation = 8.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { isReviewSheetOpen = true }
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .background(Color.White.copy(alpha = 0.2f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${cart.totalCount}",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = "Review Order",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                )
                                Text(
                                    text = "Tap to review items & submit",
                                    color = Color.White.copy(alpha = 0.7f),
                                    fontSize = 11.sp
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = formatPriceCents(cart.estimatedSubtotalCents, currencySymbol),
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 16.sp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(
                                imageVector = Icons.Default.ArrowForward,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        },
        containerColor = BackgroundLight
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // Search Bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { viewModel.onSearchQueryChange(it) },
                placeholder = { Text("Search menu items...") },
                leadingIcon = {
                    Icon(imageVector = Icons.Default.Search, contentDescription = "Search", tint = TextMuted)
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { viewModel.onSearchQueryChange("") }) {
                            Icon(imageVector = Icons.Default.Clear, contentDescription = "Clear")
                        }
                    }
                },
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Color.White,
                    unfocusedContainerColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )

            // Category Filter Chips (Wrapped FlowRow - Zero horizontal scrolling)
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                FilterChip(
                    selected = selectedCatId == null,
                    onClick = { viewModel.selectCategory(null) },
                    label = { Text("All") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = WaiterNavy,
                        selectedLabelColor = Color.White
                    )
                )

                for (cat in categories) {
                    FilterChip(
                        selected = selectedCatId == cat.id,
                        onClick = { viewModel.selectCategory(cat.id) },
                        label = { Text(cat.name) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = WaiterNavy,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Menu Items Grid
            if (filteredItems.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (searchQuery.isNotBlank()) "No items match '$searchQuery'." else "No menu items available.",
                        color = TextMuted,
                        textAlign = TextAlign.Center,
                        fontSize = 14.sp
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 300.dp),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 88.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filteredItems, key = { it.id }) { item ->
                        val matchingCartItems = cart.items.filter { it.item.id == item.id }
                        val itemQty = matchingCartItems.sumOf { it.quantity }
                        MenuItemCard(
                            item = item,
                            onClick = {
                                itemForCustomization = item
                            },
                            currencySymbol = currencySymbol,
                            quantity = itemQty,
                            onAddClick = {
                                viewModel.addItemToCart(item = item, quantity = 1)
                            },
                            onIncrementClick = {
                                val target = matchingCartItems.lastOrNull {
                                    it.selectedVariant == null && it.selectedAddons.isEmpty() && it.notes.isBlank()
                                } ?: matchingCartItems.lastOrNull()
                                if (target != null) {
                                    viewModel.updateQuantity(target.cartItemId, (target.quantity + 1).coerceAtMost(100))
                                } else {
                                    viewModel.addItemToCart(item = item, quantity = 1)
                                }
                            },
                            onDecrementClick = {
                                val target = matchingCartItems.lastOrNull()
                                if (target != null) {
                                    if (target.quantity > 1) {
                                        viewModel.updateQuantity(target.cartItemId, target.quantity - 1)
                                    } else {
                                        viewModel.removeCartItem(target.cartItemId)
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    // Item Detail / Portion / Add-ons Customization Modal
    itemForCustomization?.let { item ->
        val relevantVariants by viewModel.observeVariants(item.id).collectAsState(initial = emptyList())
        val relevantAddons by viewModel.observeAddons(item.id).collectAsState(initial = emptyList())

        ItemDetailModal(
            item = item,
            variants = relevantVariants,
            addons = relevantAddons,
            currencySymbol = currencySymbol,
            onDismiss = { itemForCustomization = null },
            onAddToSummary = { _, variant, addons, qty, notes ->
                viewModel.addItemToCart(
                    item = item,
                    variant = variant,
                    addons = addons,
                    quantity = qty,
                    notes = notes
                )
                itemForCustomization = null
            }
        )
    }

    // Order Review BottomSheet
    if (isReviewSheetOpen) {
        OrderReviewSheet(
            cart = cart,
            submissionState = submissionState,
            currencySymbol = currencySymbol,
            onDismiss = { isReviewSheetOpen = false },
            onQuantityChange = { cartItemId, newQty ->
                viewModel.updateQuantity(cartItemId, newQty)
            },
            onRemoveItem = { cartItemId ->
                viewModel.removeCartItem(cartItemId)
            },
            onSeatChange = { cartItemId, seat ->
                viewModel.updateSeatNumber(cartItemId, seat)
            },
            onClearCart = {
                viewModel.clearCart()
            },
            onSubmitOrder = { specialInstructions ->
                viewModel.submitOrder(specialInstructions)
            }
        )
    }

    // Success Confirmation Dialog
    (submissionState as? OrderSubmissionUiState.Success)?.let { successState ->
        isReviewSheetOpen = false
        OrderSuccessDialog(
            result = successState.result,
            currencySymbol = currencySymbol,
            onDoneClick = {
                viewModel.resetSubmissionState()
                onBackToFloorPlan()
            },
            onTakeMoreClick = {
                viewModel.resetSubmissionState()
            }
        )
    }
}
