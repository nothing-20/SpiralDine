package com.spiraldine.owner.ui.screens

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.spiraldine.owner.data.model.OrderRecord
import com.spiraldine.owner.data.model.OwnerCoverSplit
import com.spiraldine.owner.data.model.OwnerCoverSplitItem
import com.spiraldine.owner.data.model.RefundRecord
import com.spiraldine.owner.data.model.ShiftRecord
import com.spiraldine.owner.data.model.TransactionRecord
import com.spiraldine.owner.data.util.RevenueCalculator
import com.spiraldine.owner.theme.*
import com.spiraldine.owner.ui.components.OwnerCard
import java.util.Locale
import kotlin.math.roundToLong

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OwnerBillingScreen(
    orders: List<OrderRecord>,
    transactions: List<TransactionRecord>,
    shifts: List<ShiftRecord>,
    refunds: List<RefundRecord>,
    onBack: () -> Unit,
    onOpenShift: (Double, String) -> Unit,
    onCloseShift: (Double, String) -> Unit,
    onSettleBill: (String, String) -> Unit,
    onSaveBillSplit: (String, String?, List<OwnerCoverSplit>, Long) -> Unit = { _, _, _, _ -> },
    onProcessRefund: (String, Double, String, String) -> Unit
) {
    var activeTab by remember { mutableStateOf("queue") } // queue, open_bills, paid_bills, refunds, transactions, shifts, summary
    var searchQuery by remember { mutableStateOf("") }

    // Dialog states
    var showOpenShiftDialog by remember { mutableStateOf(false) }
    var showCloseShiftDialog by remember { mutableStateOf(false) }
    var selectedOrderForCheckout by remember { mutableStateOf<OrderRecord?>(null) }
    var selectedOrderForRefund by remember { mutableStateOf<OrderRecord?>(null) }
    var selectedBillDetails by remember { mutableStateOf<OrderRecord?>(null) }

    val activeShift = shifts.firstOrNull { it.status == "OPEN" }

    // Computed financial metrics (strictly aligned with Web OwnerBilling.tsx & Asia/Kolkata today)
    val paidOrders = remember(orders) {
        orders.filter {
            !it.status.equals("CANCELLED", true) &&
                !it.status.equals("REFUNDED", true) &&
                !it.status.equals("ARCHIVED", true) &&
                RevenueCalculator.isPaidOrCompletedOrder(it.status, it.paymentStatus)
        }.sortedByDescending { RevenueCalculator.parseDate(it.createdAt)?.time ?: 0L }
    }
    val openOrders = remember(orders) {
        orders.filter {
            !it.paymentStatus.equals("paid", true) &&
                !it.status.equals("COMPLETED", true) &&
                !it.status.equals("CANCELLED", true) &&
                !it.status.equals("REFUNDED", true) &&
                !it.status.equals("ARCHIVED", true) &&
                !it.paymentStatus.equals("refunded", true)
        }
    }
    val todayPaidOrders = remember(paidOrders) {
        paidOrders.filter { RevenueCalculator.isTodayInTimezone(it.createdAt) }
    }

    val todayGrossRevenue = todayPaidOrders.sumOf { it.total }
    val todayTax = todayPaidOrders.sumOf { it.tax }
    val todayDiscounts = todayPaidOrders.sumOf { it.discount }
    val avgBillValue = if (todayPaidOrders.isNotEmpty()) todayGrossRevenue / todayPaidOrders.size else 0.0

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Billing & POS Hub", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
                        Text(
                            if (activeShift != null) "Shift ${activeShift.shiftNumber} Active" else "No Active Shift Drawer",
                            fontSize = 11.sp,
                            color = if (activeShift != null) SuccessGreen else WarningYellow
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                    }
                },
                actions = {
                    if (activeShift == null) {
                        Button(
                            onClick = { showOpenShiftDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.padding(end = 8.dp)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Open Shift", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Button(
                            onClick = { showCloseShiftDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.padding(end = 8.dp)
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Close Shift", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SurfaceWhite)
            )
        },
        containerColor = BackgroundLight
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // 1. Web-Parity 2x2 Financial KPI Grid (no horizontal scrolling)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BillingKpiCard(
                        title = "Today's Revenue",
                        value = RevenueCalculator.formatPaise(todayGrossRevenue),
                        icon = Icons.Default.CurrencyRupee,
                        color = TerracottaOrange,
                        modifier = Modifier.weight(1f)
                    )
                    BillingKpiCard(
                        title = "Tax Collected",
                        value = RevenueCalculator.formatPaise(todayTax),
                        icon = Icons.Default.ReceiptLong,
                        color = InfoBlue,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BillingKpiCard(
                        title = "Discounts",
                        value = RevenueCalculator.formatPaise(todayDiscounts),
                        icon = Icons.Default.Loyalty,
                        color = WarningYellow,
                        modifier = Modifier.weight(1f)
                    )
                    BillingKpiCard(
                        title = "Avg Bill Value",
                        value = RevenueCalculator.formatPaise(avgBillValue),
                        icon = Icons.Default.BarChart,
                        color = SuccessGreen,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // 2. Mobile-Friendly Wrapping Tab Pills (matching Web Billing Desk)
            val tabs = listOf(
                "queue" to "Queue (${openOrders.size})",
                "open_bills" to "Open (${openOrders.size})",
                "paid_bills" to "Paid (${paidOrders.size})",
                "refunds" to "Refunds (${refunds.size})",
                "transactions" to "Txns (${transactions.size})",
                "shifts" to "Shifts",
                "summary" to "Summary"
            )

            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceWhite)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                tabs.forEach { (key, label) ->
                    val selected = activeTab == key
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) TerracottaOrange else CreamBeige,
                        border = BorderStroke(1.dp, if (selected) TerracottaOrange else BorderLight),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { activeTab = key }
                    ) {
                        Text(
                            text = label,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (selected) Color.White else TextPrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
            HorizontalDivider(color = DividerStroke)

            // Search filter for lists
            if (activeTab != "shifts" && activeTab != "summary") {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search by table, order #, or customer...", fontSize = 12.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear", modifier = Modifier.size(16.dp))
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = SurfaceWhite,
                        unfocusedContainerColor = SurfaceWhite,
                        focusedBorderColor = TerracottaOrange,
                        unfocusedBorderColor = DividerStroke
                    ),
                    singleLine = true
                )
            }

            // 3. Tab Content Switcher
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 4.dp)
            ) {
                when (activeTab) {
                    "queue" -> {
                        val queueOrders = openOrders.filter {
                            searchQuery.isBlank() || it.tableNumber.contains(searchQuery, true) || it.orderNumber.contains(searchQuery, true)
                        }
                        OrdersBillingList(
                            orders = queueOrders,
                            emptyMessage = "No active dine-in orders in queue",
                            onSettle = { selectedOrderForCheckout = it },
                            onRefund = { selectedOrderForRefund = it },
                            onViewDetails = { selectedBillDetails = it }
                        )
                    }
                    "open_bills" -> {
                        val filteredOpen = openOrders.filter {
                            searchQuery.isBlank() || it.tableNumber.contains(searchQuery, true) || it.orderNumber.contains(searchQuery, true)
                        }
                        OrdersBillingList(
                            orders = filteredOpen,
                            emptyMessage = "All bills are currently settled",
                            onSettle = { selectedOrderForCheckout = it },
                            onRefund = { selectedOrderForRefund = it },
                            onViewDetails = { selectedBillDetails = it }
                        )
                    }
                    "paid_bills" -> {
                        val filteredPaid = paidOrders.filter {
                            searchQuery.isBlank() || it.tableNumber.contains(searchQuery, true) || it.orderNumber.contains(searchQuery, true)
                        }
                        OrdersBillingList(
                            orders = filteredPaid,
                            emptyMessage = "No paid bills recorded yet today",
                            onSettle = null,
                            onRefund = { selectedOrderForRefund = it },
                            onViewDetails = { selectedBillDetails = it }
                        )
                    }
                    "refunds" -> {
                        RefundsListView(refunds = refunds)
                    }
                    "transactions" -> {
                        val filteredTx = transactions.filter {
                            searchQuery.isBlank() || it.orderId.contains(searchQuery, true) || it.invoiceNumber.contains(searchQuery, true)
                        }
                        TransactionsListView(transactions = filteredTx)
                    }
                    "shifts" -> {
                        ShiftReportsListView(
                            shifts = shifts,
                            activeShift = activeShift,
                            onOpenShift = { showOpenShiftDialog = true },
                            onCloseShift = { showCloseShiftDialog = true }
                        )
                    }
                    "summary" -> {
                        BillingSalesSummaryView(
                            todayPaidOrders = todayPaidOrders,
                            allPaidOrders = paidOrders,
                            totalRevenue = todayGrossRevenue,
                            tax = todayTax,
                            discounts = todayDiscounts
                        )
                    }
                }
            }
        }
    }

    // Open Shift Dialog
    if (showOpenShiftDialog) {
        OpenShiftDialog(
            onDismiss = { showOpenShiftDialog = false },
            onConfirm = { cash, notes ->
                onOpenShift(cash, notes)
                showOpenShiftDialog = false
            }
        )
    }

    // Close Shift Dialog
    if (showCloseShiftDialog && activeShift != null) {
        CloseShiftDialog(
            activeShift = activeShift,
            currentSales = todayGrossRevenue / 100.0,
            onDismiss = { showCloseShiftDialog = false },
            onConfirm = { actualCash, notes ->
                onCloseShift(actualCash, notes)
                showCloseShiftDialog = false
            }
        )
    }

    // Checkout / Settle Bill + 4-Mode Split Bill Dialog
    if (selectedOrderForCheckout != null) {
        CheckoutBillDialog(
            order = selectedOrderForCheckout!!,
            onDismiss = { selectedOrderForCheckout = null },
            onSettle = { mode ->
                onSettleBill(selectedOrderForCheckout!!.id, mode)
                selectedOrderForCheckout = null
            },
            onSaveSplit = { splitType, splits, totalCents ->
                onSaveBillSplit(selectedOrderForCheckout!!.id, splitType, splits, totalCents)
                if (splits.isNotEmpty() && splits.all { it.isPaid }) {
                    selectedOrderForCheckout = null
                }
            }
        )
    }

    // Refund Dialog
    if (selectedOrderForRefund != null) {
        ProcessRefundDialog(
            order = selectedOrderForRefund!!,
            onDismiss = { selectedOrderForRefund = null },
            onRefund = { amt, reason, type ->
                onProcessRefund(selectedOrderForRefund!!.id, amt, reason, type)
                selectedOrderForRefund = null
            }
        )
    }

    // Bill Details Modal
    if (selectedBillDetails != null) {
        BillDetailsDialog(
            order = selectedBillDetails!!,
            onDismiss = { selectedBillDetails = null }
        )
    }
}

@Composable
fun BillingKpiCard(
    title: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SurfaceWhite,
        border = androidx.compose.foundation.BorderStroke(1.dp, DividerStroke),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, fontSize = 10.sp, color = TextSecondary, fontWeight = FontWeight.Medium)
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(color.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(12.dp))
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(value, fontSize = 14.sp, fontWeight = FontWeight.Black, color = TextPrimary)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OrdersBillingList(
    orders: List<OrderRecord>,
    emptyMessage: String,
    onSettle: ((OrderRecord) -> Unit)?,
    onRefund: (OrderRecord) -> Unit,
    onViewDetails: (OrderRecord) -> Unit
) {
    if (orders.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(emptyMessage, fontSize = 12.sp, color = TextSecondary)
        }
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(orders, key = { it.id }) { order ->
                val rawOrderNum = order.orderNumber.ifBlank { "#${order.id.takeLast(6).uppercase()}" }
                val cleanOrderNum = if (rawOrderNum.length > 22) {
                    "ORD-…${rawOrderNum.takeLast(8).uppercase()}"
                } else {
                    rawOrderNum
                }
                OwnerCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = cleanOrderNum,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Surface(
                                        color = TerracottaOrangeLight,
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = if (order.tableNumber.isNotBlank()) "Table ${order.tableNumber}" else order.diningOption,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = TerracottaOrange,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    if (order.isSplit || order.splits.isNotEmpty()) {
                                        val paidCnt = order.splits.count { it.isPaid }
                                        val splitLabel = when ((order.splitType ?: "").uppercase()) {
                                            "EQUAL" -> "Equal"
                                            "BY_ITEM" -> "Item"
                                            "CUSTOM_AMOUNT" -> "Custom"
                                            "BY_SEAT" -> "Seat"
                                            else -> "Split"
                                        }
                                        Surface(
                                            color = InfoBlueLight,
                                            shape = RoundedCornerShape(6.dp)
                                        ) {
                                            Text(
                                                text = "Split · $splitLabel ($paidCnt/${order.splits.size})",
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = InfoBlue,
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "${order.items.size} items • ${order.paymentMethod}",
                                    fontSize = 11.sp,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = RevenueCalculator.formatPaise(order.total),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Black,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                Text(
                                    text = order.paymentStatus.uppercase(),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                    color = if (order.paymentStatus.equals("paid", true)) SuccessGreen else WarningYellow
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Divider(color = DividerStroke)
                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = { onViewDetails(order) },
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Icon(Icons.Default.Receipt, contentDescription = null, modifier = Modifier.size(14.dp), tint = TextSecondary)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("View Bill", fontSize = 11.sp, color = TextSecondary)
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (order.paymentStatus.equals("paid", true)) {
                                    OutlinedButton(
                                        onClick = { onRefund(order) },
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text("Refund", fontSize = 10.sp, color = DangerRed)
                                    }
                                }

                                if (onSettle != null && !order.paymentStatus.equals("paid", true)) {
                                    Button(
                                        onClick = { onSettle(order) },
                                        shape = RoundedCornerShape(8.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = TerracottaOrange),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                    ) {
                                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(13.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            if (order.isSplit || order.splits.isNotEmpty()) "Split / Settle" else "Settle & Split",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RefundsListView(refunds: List<RefundRecord>) {
    if (refunds.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No refunds processed for this restaurant", fontSize = 12.sp, color = TextSecondary)
        }
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(refunds, key = { it.id }) { rf ->
                OwnerCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 10.dp)
                        ) {
                            Text("Refund #${rf.id.takeLast(6).uppercase()}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Order: ${rf.orderId} • Reason: ${rf.reason}", fontSize = 11.sp, color = TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("Processed by: ${rf.processedBy}", fontSize = 10.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(
                            "- ${RevenueCalculator.formatPaise(rf.amount)}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Black,
                            color = DangerRed,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TransactionsListView(transactions: List<TransactionRecord>) {
    if (transactions.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No transactions logged in the audit ledger", fontSize = 12.sp, color = TextSecondary)
        }
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(transactions, key = { it.id }) { tx ->
                OwnerCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 10.dp)
                        ) {
                            val rawInv = tx.invoiceNumber.ifBlank { "TX-${tx.id.takeLast(6).uppercase()}" }
                            val displayInv = if (rawInv.length > 22) "INV-…${rawInv.takeLast(8).uppercase()}" else rawInv
                            Text(displayInv, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${tx.tableNumber} • Method: ${tx.paymentMethod.uppercase()}", fontSize = 11.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(RevenueCalculator.formatPaise(tx.total), fontSize = 13.sp, fontWeight = FontWeight.Black, color = TextPrimary, maxLines = 1, softWrap = false)
                            Text(tx.paymentStatus.uppercase(), fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, color = if (tx.paymentStatus == "paid") SuccessGreen else WarningYellow)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ShiftReportsListView(
    shifts: List<ShiftRecord>,
    activeShift: ShiftRecord?,
    onOpenShift: () -> Unit,
    onCloseShift: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OwnerCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Cash Drawer Shift Status", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    Spacer(modifier = Modifier.height(8.dp))
                    if (activeShift != null) {
                        Text("Active Shift: ${activeShift.shiftNumber}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = SuccessGreen)
                        Text("Opened by: ${activeShift.openedBy} at ${activeShift.openedAt.take(16).replace("T", " ")}", fontSize = 11.sp, color = TextSecondary)
                        Text("Opening Cash Float: ${RevenueCalculator.formatInr(activeShift.openingCash)}", fontSize = 12.sp, color = TextPrimary)
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = onCloseShift,
                            colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("Close Shift & Reconcile Cash", fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Text("No shift currently open. Open a new cash drawer shift to track till reconciliation.", fontSize = 11.sp, color = TextSecondary)
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = onOpenShift,
                            colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("Open New Shift", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        item {
            Text("Past Shift History", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
        }

        items(shifts.filter { it.status == "CLOSED" }, key = { it.id }) { sh ->
            OwnerCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(sh.shiftNumber, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = TextPrimary)
                        Surface(color = SuccessGreen.copy(alpha = 0.15f), shape = RoundedCornerShape(6.dp)) {
                            Text("CLOSED", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = SuccessGreen, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Opened: ${sh.openedAt.take(16).replace("T", " ")} • Closed: ${sh.closedAt?.take(16)?.replace("T", " ") ?: ""}", fontSize = 10.sp, color = TextSecondary)
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Opening: ${RevenueCalculator.formatInr(sh.openingCash)}", fontSize = 11.sp, color = TextSecondary)
                        Text("Actual: ${RevenueCalculator.formatInr(sh.actualClosingCash)}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    }
                    if (sh.cashDifference != 0.0) {
                        Text(
                            "Variance: ${if (sh.cashDifference > 0) "+" else ""}${RevenueCalculator.formatInr(sh.cashDifference)}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (sh.cashDifference >= 0) SuccessGreen else DangerRed
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun BillingSalesSummaryView(
    todayPaidOrders: List<OrderRecord>,
    allPaidOrders: List<OrderRecord>,
    totalRevenue: Double,
    tax: Double,
    discounts: Double
) {
    val cashSales = todayPaidOrders.filter { it.paymentMethod.contains("cash", true) }.sumOf { it.total }
    val upiSales = todayPaidOrders.filter { it.paymentMethod.contains("upi", true) }.sumOf { it.total }
    val cardSales = todayPaidOrders.filter { it.paymentMethod.contains("card", true) }.sumOf { it.total }
    val otherSales = (totalRevenue - cashSales - upiSales - cardSales).coerceAtLeast(0.0)

    val allTimeRev = allPaidOrders.sumOf { it.total }
    val allTimeTax = allPaidOrders.sumOf { it.tax }
    val allTimeDisc = allPaidOrders.sumOf { it.discount }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OwnerCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Today's Sales Breakdown (${todayPaidOrders.size} Paid)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Spacer(modifier = Modifier.height(10.dp))
                SummaryLine("Today's Gross Revenue", RevenueCalculator.formatPaise(totalRevenue), isBold = true)
                SummaryLine("GST / Tax Collected", RevenueCalculator.formatPaise(tax))
                SummaryLine("Discounts Deducted", "- ${RevenueCalculator.formatPaise(discounts)}")
                SummaryLine("Today's Net Sales", RevenueCalculator.formatPaise((totalRevenue - tax).coerceAtLeast(0.0)), isBold = true)
            }
        }

        OwnerCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Today's Tender Breakdown", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Spacer(modifier = Modifier.height(10.dp))
                SummaryLine("UPI / Digital", RevenueCalculator.formatPaise(upiSales))
                SummaryLine("Cash", RevenueCalculator.formatPaise(cashSales))
                SummaryLine("Credit / Debit Card", RevenueCalculator.formatPaise(cardSales))
                if (otherSales > 0) {
                    SummaryLine("Other Modes", RevenueCalculator.formatPaise(otherSales))
                }
            }
        }

        OwnerCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("All-Time Paid Ledger (${allPaidOrders.size} Bills)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Spacer(modifier = Modifier.height(10.dp))
                SummaryLine("Historical Gross Revenue", RevenueCalculator.formatPaise(allTimeRev), isBold = true)
                SummaryLine("Historical Tax Collected", RevenueCalculator.formatPaise(allTimeTax))
                SummaryLine("Historical Discounts", "- ${RevenueCalculator.formatPaise(allTimeDisc)}")
            }
        }
    }
}

@Composable
fun SummaryLine(label: String, value: String, isBold: Boolean = false) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontSize = 12.sp, color = if (isBold) TextPrimary else TextSecondary, fontWeight = if (isBold) FontWeight.Bold else FontWeight.Normal)
        Text(value, fontSize = 12.sp, color = TextPrimary, fontWeight = if (isBold) FontWeight.Bold else FontWeight.Medium)
    }
}

@Composable
fun OpenShiftDialog(onDismiss: () -> Unit, onConfirm: (Double, String) -> Unit) {
    var openingCash by remember { mutableStateOf("1000") }
    var notes by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(16.dp), color = SurfaceWhite, modifier = Modifier.padding(16.dp)) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Open Cash Drawer Shift", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
                OutlinedTextField(
                    value = openingCash,
                    onValueChange = { openingCash = it.filter { c -> c.isDigit() || c == '.' } },
                    label = { Text("Opening Cash Float (₹)") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Shift Notes (Optional)") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { onConfirm(openingCash.toDoubleOrNull() ?: 0.0, notes) },
                        colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen)
                    ) {
                        Text("Open Shift", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun CloseShiftDialog(activeShift: ShiftRecord, currentSales: Double, onDismiss: () -> Unit, onConfirm: (Double, String) -> Unit) {
    val expected = activeShift.openingCash + currentSales
    var actualCash by remember { mutableStateOf(expected.toInt().toString()) }
    var notes by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(16.dp), color = SurfaceWhite, modifier = Modifier.padding(16.dp)) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Close Shift & Reconcile Cash", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
                Text("Expected Cash in Till: ${RevenueCalculator.formatInr(expected)}", fontSize = 12.sp, color = TextSecondary)

                OutlinedTextField(
                    value = actualCash,
                    onValueChange = { actualCash = it.filter { c -> c.isDigit() || c == '.' } },
                    label = { Text("Actual Counted Cash (₹)") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                val diff = (actualCash.toDoubleOrNull() ?: 0.0) - expected
                Text(
                    "Cash Difference: ${if (diff > 0) "+" else ""}${RevenueCalculator.formatInr(diff)}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (diff >= 0) SuccessGreen else DangerRed
                )

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Reconciliation Remarks") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { onConfirm(actualCash.toDoubleOrNull() ?: 0.0, notes) },
                        colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
                    ) {
                        Text("Confirm & Close", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CheckoutBillDialog(
    order: OrderRecord,
    onDismiss: () -> Unit,
    onSettle: (String) -> Unit,
    onSaveSplit: (String?, List<OwnerCoverSplit>, Long) -> Unit = { _, _, _ -> }
) {
    var selectedMethod by remember { mutableStateOf("UPI") }
    val totalCents = remember(order.total) {
        val raw = order.total
        if (raw >= 1000.0 && raw % 1.0 == 0.0) raw.roundToLong() else (raw * 100.0).roundToLong()
    }.coerceAtLeast(0L)

    var splitMode by remember(order.id) { mutableStateOf<String?>(order.splitType) }
    var activeEditor by remember(order.id) { mutableStateOf<String?>(null) }
    var activeSplits by remember(order.id) { mutableStateOf(order.splits) }
    var selectedCoverId by remember(order.id) { mutableStateOf(order.splits.firstOrNull { !it.isPaid }?.coverId) }
    var equalCount by remember(order.id) { mutableIntStateOf(2) }
    var customInputs by remember(order.id, totalCents) {
        val half = totalCents / 2L
        val other = totalCents - half
        mutableStateOf(listOf(String.format(Locale.US, "%.2f", half / 100.0), String.format(Locale.US, "%.2f", other / 100.0)))
    }
    val itemKeys = remember(order.items) {
        order.items.mapIndexed { idx, it -> it.orderItemId.ifBlank { "${order.id}_item_$idx" } to it }
    }
    var itemToGuest by remember(order.id) {
        mutableStateOf(itemKeys.mapIndexed { idx, p -> p.first to (idx % 2) }.toMap())
    }
    var seatByItem by remember(order.id) {
        mutableStateOf(itemKeys.mapIndexed { idx, p -> p.first to (p.second.seatNumber ?: ((idx % 2) + 1)) }.toMap())
    }

    val customCents = customInputs.map { ((it.toDoubleOrNull() ?: 0.0) * 100.0).roundToLong().coerceAtLeast(0L) }
    val customRem = totalCents - customCents.sum()
    val selectedCover = activeSplits.firstOrNull { it.coverId == selectedCoverId && !it.isPaid }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = SurfaceWhite,
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Settle & Split Bill", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, color = TextPrimary)
                    Text("Table ${order.tableNumber}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ForestGreen)
                }

                Text(
                    text = if (selectedCover != null) {
                        "${selectedCover.coverName}: ₹${String.format(Locale.US, "%.2f", selectedCover.allocatedAmountCents / 100.0)} (of ${RevenueCalculator.formatPaise(order.total)})"
                    } else {
                        "Total Amount: ${RevenueCalculator.formatPaise(order.total)}"
                    },
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Black,
                    color = TerracottaOrange
                )

                // 4-Mode Split Selector (Single, Equal, By Item, Custom, By Seat)
                Text("Split Bill Mode", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    @Composable
                    fun ModeBtn(label: String, active: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (active) ForestGreen else CreamBeige,
                            border = BorderStroke(1.dp, if (active) ForestGreen else BorderLight),
                            modifier = Modifier.clickable(enabled = enabled, onClick = onClick)
                        ) {
                            Text(
                                text = label,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (!enabled) TextMuted else if (active) SurfaceWhite else TextPrimary,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                            )
                        }
                    }

                    ModeBtn("Single", activeSplits.isEmpty() && activeEditor == null) {
                        activeEditor = null
                        splitMode = null
                        activeSplits = emptyList()
                        selectedCoverId = null
                        onSaveSplit(null, emptyList(), totalCents)
                    }
                    ModeBtn("Equal", activeEditor == "EQUAL" || (splitMode == "EQUAL" && activeEditor == null)) {
                        activeEditor = if (activeEditor == "EQUAL") null else "EQUAL"
                    }
                    ModeBtn("By Item", activeEditor == "BY_ITEM" || (splitMode == "BY_ITEM" && activeEditor == null), enabled = itemKeys.size >= 2) {
                        activeEditor = if (activeEditor == "BY_ITEM") null else "BY_ITEM"
                    }
                    ModeBtn("Custom", activeEditor == "CUSTOM_AMOUNT" || (splitMode == "CUSTOM_AMOUNT" && activeEditor == null)) {
                        activeEditor = if (activeEditor == "CUSTOM_AMOUNT") null else "CUSTOM_AMOUNT"
                    }
                    ModeBtn("By Seat", activeEditor == "BY_SEAT" || (splitMode == "BY_SEAT" && activeEditor == null), enabled = itemKeys.size >= 2) {
                        activeEditor = if (activeEditor == "BY_SEAT") null else "BY_SEAT"
                    }
                }

                when (activeEditor) {
                    "EQUAL" -> {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(2, 3, 4, 5).forEach { n ->
                                FilterChip(selected = equalCount == n, onClick = { equalCount = n }, label = { Text("$n Guests", fontSize = 11.sp) })
                            }
                        }
                        Button(
                            onClick = {
                                val base = totalCents / equalCount
                                val rem = totalCents % equalCount
                                val created = (0 until equalCount).map { i ->
                                    OwnerCoverSplit("COVER-${order.id}-${i + 1}", i + 1, "Guest ${i + 1}", allocatedAmountCents = base + if (i < rem) 1L else 0L)
                                }
                                activeSplits = created
                                splitMode = "EQUAL"
                                selectedCoverId = created.firstOrNull()?.coverId
                                activeEditor = null
                                onSaveSplit("EQUAL", created, totalCents)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Apply Equal Split ($equalCount)", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                    }
                    "BY_ITEM" -> {
                        itemKeys.forEach { (k, itm) ->
                            val gIdx = itemToGuest[k] ?: 0
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("${itm.name} ×${itm.quantity}", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    listOf(0, 1, 2).forEach { g ->
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = if (gIdx == g) TerracottaOrange else CreamBeige,
                                            modifier = Modifier.clickable { itemToGuest = itemToGuest + (k to g) }
                                        ) {
                                            Text("G${g + 1}", fontSize = 10.sp, color = if (gIdx == g) SurfaceWhite else TextPrimary, modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp))
                                        }
                                    }
                                }
                            }
                        }
                        val grouped = itemKeys.groupBy { itemToGuest[it.first] ?: 0 }
                        Button(
                            onClick = {
                                val sorted = grouped.keys.sorted()
                                val itemTotals = itemKeys.sumOf { (_, itm) -> ((if (itm.price > 1000.0) itm.price else itm.price * 100.0) * itm.quantity).roundToLong() }.coerceAtLeast(1L)
                                var run = 0L
                                val created = sorted.mapIndexed { idx, g ->
                                    val lst = grouped[g].orEmpty()
                                    val sub = lst.sumOf { (_, itm) -> ((if (itm.price > 1000.0) itm.price else itm.price * 100.0) * itm.quantity).roundToLong() }
                                    val alloc = if (idx == sorted.lastIndex) (totalCents - run).coerceAtLeast(0L) else ((sub.toDouble() / itemTotals.toDouble()) * totalCents).roundToLong()
                                    run += alloc
                                    OwnerCoverSplit(
                                        coverId = "COVER-${order.id}-${idx + 1}",
                                        coverNumber = idx + 1,
                                        coverName = "Guest ${g + 1}",
                                        allocatedAmountCents = alloc,
                                        itemIds = lst.map { it.first },
                                        items = lst.map { (k, itm) -> OwnerCoverSplitItem(k, itm.name, itm.quantity, 0L, 0L) }
                                    )
                                }
                                activeSplits = created
                                splitMode = "BY_ITEM"
                                selectedCoverId = created.firstOrNull()?.coverId
                                activeEditor = null
                                onSaveSplit("BY_ITEM", created, totalCents)
                            },
                            enabled = grouped.size >= 2,
                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Apply Item-wise Split", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                    }
                    "CUSTOM_AMOUNT" -> {
                        customInputs.forEachIndexed { idx, v ->
                            OutlinedTextField(
                                value = v,
                                onValueChange = { nv -> customInputs = customInputs.toMutableList().apply { this[idx] = nv } },
                                label = { Text("Share ${idx + 1} (₹)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Text(
                            text = if (customRem == 0L) "✓ Total balanced cleanly" else "Difference: ₹${String.format(Locale.US, "%.2f", kotlin.math.abs(customRem) / 100.0)}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (customRem == 0L) SuccessGreen else ErrorRed
                        )
                        Button(
                            onClick = {
                                val created = customCents.mapIndexed { i, amt ->
                                    OwnerCoverSplit("COVER-${order.id}-${i + 1}", i + 1, "Share ${i + 1}", allocatedAmountCents = amt)
                                }
                                activeSplits = created
                                splitMode = "CUSTOM_AMOUNT"
                                selectedCoverId = created.firstOrNull()?.coverId
                                activeEditor = null
                                onSaveSplit("CUSTOM_AMOUNT", created, totalCents)
                            },
                            enabled = customRem == 0L && customCents.all { it > 0L },
                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Apply Custom Split", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                    }
                    "BY_SEAT" -> {
                        itemKeys.forEach { (k, itm) ->
                            val curSeat = seatByItem[k] ?: 1
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("${itm.name} ×${itm.quantity}", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    listOf(1, 2, 3, 4).forEach { sNum ->
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = if (curSeat == sNum) ForestGreen else CreamBeige,
                                            modifier = Modifier.clickable { seatByItem = seatByItem + (k to sNum) }
                                        ) {
                                            Text("S$sNum", fontSize = 10.sp, color = if (curSeat == sNum) SurfaceWhite else TextPrimary, modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp))
                                        }
                                    }
                                }
                            }
                        }
                        val seatGrouped = itemKeys.groupBy { seatByItem[it.first] ?: 1 }
                        Button(
                            onClick = {
                                val sorted = seatGrouped.keys.sorted()
                                val itemTotals = itemKeys.sumOf { (_, itm) -> ((if (itm.price > 1000.0) itm.price else itm.price * 100.0) * itm.quantity).roundToLong() }.coerceAtLeast(1L)
                                var run = 0L
                                val created = sorted.mapIndexed { idx, sNum ->
                                    val lst = seatGrouped[sNum].orEmpty()
                                    val sub = lst.sumOf { (_, itm) -> ((if (itm.price > 1000.0) itm.price else itm.price * 100.0) * itm.quantity).roundToLong() }
                                    val alloc = if (idx == sorted.lastIndex) (totalCents - run).coerceAtLeast(0L) else ((sub.toDouble() / itemTotals.toDouble()) * totalCents).roundToLong()
                                    run += alloc
                                    OwnerCoverSplit(
                                        coverId = "COVER-${order.id}-SEAT-$sNum",
                                        coverNumber = idx + 1,
                                        coverName = "Seat $sNum",
                                        seatNumber = sNum,
                                        allocatedAmountCents = alloc,
                                        itemIds = lst.map { it.first },
                                        items = lst.map { (k, itm) -> OwnerCoverSplitItem(k, itm.name, itm.quantity, 0L, 0L, sNum) }
                                    )
                                }
                                activeSplits = created
                                splitMode = "BY_SEAT"
                                selectedCoverId = created.firstOrNull()?.coverId
                                activeEditor = null
                                onSaveSplit("BY_SEAT", created, totalCents)
                            },
                            enabled = seatGrouped.size >= 2,
                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Apply Seat-wise Split", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                    }
                }

                if (activeSplits.isNotEmpty()) {
                    Text("Select Share / Seat to Settle", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), maxItemsInEachRow = 2) {
                        activeSplits.forEach { cov ->
                            val isSel = cov.coverId == selectedCoverId
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = when {
                                    cov.isPaid -> SuccessGreenLight
                                    isSel -> TerracottaOrangeLight
                                    else -> CreamBeige
                                },
                                border = BorderStroke(1.dp, if (isSel) TerracottaOrange else BorderLight),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable(enabled = !cov.isPaid) { selectedCoverId = cov.coverId }
                            ) {
                                Column(modifier = Modifier.padding(8.dp)) {
                                    Text("${cov.coverName} · ${if (cov.isPaid) "PAID" else "UNPAID"}", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = if (cov.isPaid) SuccessGreen else TextPrimary)
                                    Text("₹${String.format(Locale.US, "%.2f", cov.allocatedAmountCents / 100.0)}", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = TerracottaOrange)
                                }
                            }
                        }
                    }
                }

                Text("Select Payment Tender", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("UPI", "Cash", "Card").forEach { mode ->
                        FilterChip(
                            selected = selectedMethod == mode,
                            onClick = { selectedMethod = mode },
                            label = { Text(mode) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = TerracottaOrange,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (selectedCover != null) {
                                val nextSplits = activeSplits.map {
                                    if (it.coverId == selectedCover.coverId) {
                                        it.copy(isPaid = true, paidAmountCents = it.allocatedAmountCents, paymentMethod = selectedMethod.lowercase())
                                    } else it
                                }
                                activeSplits = nextSplits
                                selectedCoverId = nextSplits.firstOrNull { !it.isPaid }?.coverId
                                onSaveSplit(splitMode, nextSplits, totalCents)
                            } else {
                                onSettle(selectedMethod)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)
                    ) {
                        Text(
                            text = if (selectedCover != null) "Settle ${selectedCover.coverName}" else "Mark as Paid",
                            fontWeight = FontWeight.Bold,
                            color = SurfaceWhite
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ProcessRefundDialog(order: OrderRecord, onDismiss: () -> Unit, onRefund: (Double, String, String) -> Unit) {
    var refundAmount by remember { mutableStateOf(order.total.toString()) }
    var reason by remember { mutableStateOf("Customer Request") }
    var refundType by remember { mutableStateOf("full") }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(16.dp), color = SurfaceWhite, modifier = Modifier.padding(16.dp)) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Process Refund", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = DangerRed)
                Text("Order Total: ${RevenueCalculator.formatPaise(order.total)}", fontSize = 12.sp, color = TextSecondary)

                OutlinedTextField(
                    value = refundAmount,
                    onValueChange = { refundAmount = it.filter { c -> c.isDigit() || c == '.' } },
                    label = { Text("Refund Amount (₹)") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Reason for Refund") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { onRefund(refundAmount.toDoubleOrNull() ?: order.total, reason, refundType) },
                        colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
                    ) {
                        Text("Authorize Refund", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun BillDetailsDialog(order: OrderRecord, onDismiss: () -> Unit) {
    val context = LocalContext.current

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(16.dp), color = SurfaceWhite, modifier = Modifier.padding(16.dp)) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Dining Bill Receipt", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
                Text(
                    "${order.orderNumber} • Table ${order.tableNumber} • ${order.createdAt.take(16).replace("T", " ")}",
                    fontSize = 11.sp,
                    color = TextSecondary
                )

                Divider(color = DividerStroke)

                // Items list
                order.items.forEach { itm ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${itm.quantity}x ${itm.name}", fontSize = 12.sp, color = TextPrimary)
                        Text(RevenueCalculator.formatPaise(itm.price * itm.quantity), fontSize = 12.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
                    }
                }

                Divider(color = DividerStroke)

                SummaryLine("Subtotal", RevenueCalculator.formatPaise(order.subtotal))
                SummaryLine("Tax", RevenueCalculator.formatPaise(order.tax))
                if (order.discount > 0) {
                    SummaryLine("Discount", "- ${RevenueCalculator.formatPaise(order.discount)}")
                }
                SummaryLine("Grand Total", RevenueCalculator.formatPaise(order.total), isBold = true)

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    OutlinedButton(
                        onClick = {
                            val shareIntent = Intent().apply {
                                action = Intent.ACTION_SEND
                                putExtra(Intent.EXTRA_TEXT, "SpiralDine Bill ${order.orderNumber}: Total ${RevenueCalculator.formatPaise(order.total)}")
                                type = "text/plain"
                            }
                            context.startActivity(Intent.createChooser(shareIntent, "Share Receipt"))
                        },
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Share")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(onClick = onDismiss, colors = ButtonDefaults.buttonColors(containerColor = TerracottaOrange), shape = RoundedCornerShape(8.dp)) {
                        Text("Close")
                    }
                }
            }
        }
    }
}
