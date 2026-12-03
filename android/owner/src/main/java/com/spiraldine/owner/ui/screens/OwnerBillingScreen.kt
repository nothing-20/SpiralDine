package com.spiraldine.owner.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.print.PrintAttributes
import android.print.PrintManager
import android.util.Base64
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import kotlinx.coroutines.launch
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.spiraldine.owner.data.model.OrderRecord
import com.spiraldine.owner.data.model.OwnerCoverSplit
import com.spiraldine.owner.data.model.OwnerCoverSplitItem
import com.spiraldine.owner.data.model.RefundRecord
import com.spiraldine.owner.data.model.RestaurantOverview
import com.spiraldine.owner.data.model.SalesSummaryCalculator
import com.spiraldine.owner.data.model.SettlementQrHelper
import com.spiraldine.owner.data.model.ShiftBalancesCalculator
import com.spiraldine.owner.data.model.ShiftClosingRequestRecord
import com.spiraldine.owner.data.model.ShiftLiveBalances
import com.spiraldine.owner.data.model.ShiftRecord
import com.spiraldine.owner.data.model.TransactionRecord
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import com.spiraldine.owner.data.util.RevenueCalculator
import com.spiraldine.owner.theme.*
import com.spiraldine.owner.ui.components.OwnerCard
import java.util.Locale
import kotlin.math.roundToInt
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
    onProcessRefund: (String, Double, String, String) -> Unit,
    shiftClosingRequests: List<ShiftClosingRequestRecord> = emptyList(),
    onApproveShiftClosing: (String, String) -> Unit = { _, _ -> },
    onRejectShiftClosing: (String, String) -> Unit = { _, _ -> },
    restaurantOverview: RestaurantOverview = RestaurantOverview(),
    onReprintInvoice: suspend (String, Int, String) -> Result<Int> = { _, current, _ -> Result.success(current + 1) },
    onEmailInvoice: suspend (String, OrderRecord, String, String, String) -> Result<Boolean> = { _, _, _, _, _ -> Result.success(false) }
) {
    var activeTab by remember { mutableStateOf("queue") } // queue, open_bills, paid_bills, refunds, transactions, shifts, summary
    var searchQuery by remember { mutableStateOf("") }

    // Dialog states
    var showOpenShiftDialog by remember { mutableStateOf(false) }
    var showCloseShiftDialog by remember { mutableStateOf(false) }
    var selectedOrderForCheckout by remember { mutableStateOf<OrderRecord?>(null) }
    var selectedOrderForRefund by remember { mutableStateOf<OrderRecord?>(null) }
    var selectedBillDetails by remember { mutableStateOf<OrderRecord?>(null) }
    var selectedShiftReport by remember { mutableStateOf<ShiftRecord?>(null) }

    val activeShift = shifts.firstOrNull { it.status.equals("OPEN", true) }
    val activeShiftBalances = remember(activeShift, transactions, refunds) {
        ShiftBalancesCalculator.calculate(activeShift, transactions, refunds)
    }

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
            val pendingApprovals = shiftClosingRequests.count { it.status.equals("pending", true) }
            val tabs = listOf(
                "queue" to "Queue (${openOrders.size})",
                "open_bills" to "Open (${openOrders.size})",
                "paid_bills" to "Paid (${paidOrders.size})",
                "refunds" to "Refunds (${refunds.size})",
                "transactions" to "Txns (${transactions.size})",
                "shifts" to if (pendingApprovals > 0) "Shifts ($pendingApprovals)" else "Shifts",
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
                        val refundRegistryOrders = remember(orders, searchQuery) {
                            orders.filter { ord ->
                                val isSettledOrAdjusted =
                                    RevenueCalculator.isPaidOrCompletedOrder(ord.status, ord.paymentStatus) ||
                                        ord.paymentStatus.equals("refunded", true) ||
                                        ord.paymentStatus.equals("cancelled", true) ||
                                        ord.status.equals("REFUNDED", true)
                                val matchesQuery = searchQuery.isBlank() ||
                                    ord.invoiceNumber.contains(searchQuery, true) ||
                                    ord.orderNumber.contains(searchQuery, true) ||
                                    ord.tableNumber.contains(searchQuery, true) ||
                                    ord.customerName.contains(searchQuery, true)
                                isSettledOrAdjusted && matchesQuery
                            }.sortedByDescending {
                                RevenueCalculator.parseDate(it.paidAt.ifBlank { it.createdAt })?.time ?: 0L
                            }
                        }
                        RefundsListView(
                            settledOrders = refundRegistryOrders,
                            refunds = refunds,
                            onProcessRefundClick = { ord -> selectedOrderForRefund = ord }
                        )
                    }
                    "transactions" -> {
                        val filteredTx = remember(transactions, searchQuery) {
                            transactions.filter {
                                searchQuery.isBlank() ||
                                    it.orderId.contains(searchQuery, true) ||
                                    it.invoiceNumber.contains(searchQuery, true) ||
                                    it.tableNumber.contains(searchQuery, true) ||
                                    it.waiterName.contains(searchQuery, true) ||
                                    it.processedByName.contains(searchQuery, true) ||
                                    it.customerName.contains(searchQuery, true)
                            }.sortedByDescending { RevenueCalculator.parseDate(it.orderTime)?.time ?: 0L }
                        }
                        TransactionsListView(
                            transactions = filteredTx,
                            onSelectTransaction = { tx ->
                                val matchedOrder = orders.find { ord ->
                                    ord.id == tx.orderId ||
                                        (tx.invoiceNumber.isNotBlank() && ord.invoiceNumber.equals(tx.invoiceNumber, true))
                                }
                                val fallbackTenant = orders.firstOrNull { it.tenantId.isNotBlank() }?.tenantId.orEmpty()
                                selectedBillDetails = matchedOrder?.copy(
                                    invoiceNumber = matchedOrder.invoiceNumber.ifBlank { tx.invoiceNumber },
                                    waiterName = matchedOrder.waiterName.ifBlank { tx.waiterName },
                                    serviceCharge = if (matchedOrder.serviceCharge > 0.0) matchedOrder.serviceCharge else tx.serviceCharge,
                                    roundOff = if (matchedOrder.roundOff != 0.0) matchedOrder.roundOff else tx.roundOff,
                                    paymentBreakdown = matchedOrder.paymentBreakdown.ifEmpty { tx.paymentBreakdown }
                                ) ?: OrderRecord(
                                    id = tx.orderId.ifBlank { tx.id },
                                    orderNumber = tx.invoiceNumber,
                                    invoiceNumber = tx.invoiceNumber,
                                    tableNumber = tx.tableNumber,
                                    customerName = tx.customerName,
                                    waiterName = tx.waiterName,
                                    status = tx.orderStatus,
                                    items = tx.items,
                                    subtotal = tx.subtotal,
                                    tax = tx.tax,
                                    serviceCharge = tx.serviceCharge,
                                    roundOff = tx.roundOff,
                                    discount = tx.discount,
                                    total = tx.total,
                                    paymentMethod = tx.paymentMethod,
                                    paymentStatus = tx.paymentStatus,
                                    paymentBreakdown = tx.paymentBreakdown,
                                    createdAt = tx.orderTime,
                                    paidAt = tx.orderTime,
                                    tenantId = fallbackTenant,
                                    branchId = tx.branchId
                                )
                            }
                        )
                    }
                    "shifts" -> {
                        ShiftReportsListView(
                            shifts = shifts,
                            activeShift = activeShift,
                            activeBalances = activeShiftBalances,
                            onOpenShift = { showOpenShiftDialog = true },
                            onCloseShift = { showCloseShiftDialog = true },
                            onViewShiftDetails = { selectedShiftReport = it },
                            shiftClosingRequests = shiftClosingRequests,
                            onApproveShiftClosing = onApproveShiftClosing,
                            onRejectShiftClosing = onRejectShiftClosing
                        )
                    }
                    "summary" -> {
                        BillingSalesSummaryView(
                            transactions = transactions,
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

    // Close Shift Dialog (Shift Summary Report)
    if (showCloseShiftDialog && activeShift != null) {
        CloseShiftDialog(
            activeShift = activeShift,
            balances = activeShiftBalances,
            onDismiss = { showCloseShiftDialog = false },
            onConfirm = { actualCashPaise, notes ->
                onCloseShift(actualCashPaise, notes)
                showCloseShiftDialog = false
            }
        )
    }

    // Shift Detailed Report Modal
    if (selectedShiftReport != null) {
        val reportShift = selectedShiftReport!!
        val liveBalances = remember(reportShift, transactions, refunds) {
            if (reportShift.status.equals("OPEN", true)) {
                ShiftBalancesCalculator.calculate(reportShift, transactions, refunds)
            } else {
                ShiftLiveBalances(
                    cashSales = reportShift.cashSales,
                    upiSales = reportShift.upiSales,
                    cardSales = reportShift.cardSales,
                    walletSales = reportShift.walletSales,
                    totalRefunds = reportShift.totalRefunds,
                    totalDiscounts = reportShift.totalDiscounts,
                    totalComplimentaryValue = reportShift.totalComplimentaryValue,
                    expectedClosingCash = reportShift.expectedClosingCash
                )
            }
        }
        ShiftDetailedReportDialog(
            shift = reportShift,
            balances = liveBalances,
            onDismiss = { selectedShiftReport = null }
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

    // Bill Details / Settlement Invoice Sheet Modal
    if (selectedBillDetails != null) {
        BillDetailsDialog(
            order = selectedBillDetails!!,
            restaurantOverview = restaurantOverview,
            onReprintInvoice = { orderId, currentCount, reason ->
                onReprintInvoice(orderId, currentCount, reason).also { res ->
                    res.onSuccess { nextCount ->
                        selectedBillDetails = selectedBillDetails?.copy(reprintCount = nextCount)
                    }
                }
            },
            onEmailInvoice = onEmailInvoice,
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
fun RefundsListView(
    settledOrders: List<OrderRecord> = emptyList(),
    refunds: List<RefundRecord>,
    onProcessRefundClick: (OrderRecord) -> Unit = {}
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 20.dp)
    ) {
        // Header: RETURNS & ADJUSTMENTS REGISTRY + "N Refunds Total" badge
        item {
            OwnerCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            "RETURNS & ADJUSTMENTS REGISTRY",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.6.sp,
                            color = TextPrimary
                        )
                        Text(
                            "Select settled invoice sheets below to void or issue partial or complete refunds.",
                            fontSize = 11.sp,
                            color = TextSecondary,
                            lineHeight = 15.sp
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = DangerRed.copy(alpha = 0.1f),
                        border = BorderStroke(1.dp, DangerRed.copy(alpha = 0.25f))
                    ) {
                        Text(
                            "${refunds.size} Refunds Total",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = DangerRed,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        // Section 1: SELECT TRANSACTION FOR REFUND
        item {
            Text(
                "SELECT TRANSACTION FOR REFUND",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp,
                color = TextSecondary
            )
        }

        if (settledOrders.isEmpty()) {
            item {
                OwnerCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "No settled bills available to refund.",
                        fontSize = 12.sp,
                        color = TextSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp)
                    )
                }
            }
        } else {
            items(settledOrders, key = { "ref-tx-${it.id}" }) { ord ->
                val invDisplay = ord.invoiceNumber.ifBlank {
                    ord.orderNumber.ifBlank { "INV-${ord.id.takeLast(6).uppercase()}" }
                }
                val tableDisplay = if (ord.tableNumber.isNotBlank()) "Table ${ord.tableNumber}" else "Walk-In"
                val rawDate = ord.paidAt.ifBlank { ord.createdAt }
                val datePart = rawDate.take(10).ifBlank { "Recent" }
                val timePart = rawDate.drop(11).take(5)
                val processedLabel = if (timePart.isNotBlank()) "$datePart, $timePart" else datePart
                val waiterDisplay = ord.waiterName.ifBlank { "Server" }
                val isRefunded = ord.paymentStatus.equals("refunded", true) || ord.status.equals("REFUNDED", true)
                val isVoided = ord.paymentStatus.equals("cancelled", true) || ord.status.equals("CANCELLED", true)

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
                                .padding(end = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    invDisplay,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = TerracottaOrange.copy(alpha = 0.1f)
                                ) {
                                    Text(
                                        tableDisplay,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TerracottaOrange,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                "Processed: $processedLabel • Waiter: $waiterDisplay",
                                fontSize = 10.5.sp,
                                color = TextSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                RevenueCalculator.formatPaise(ord.total),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = SuccessGreen,
                                maxLines = 1,
                                softWrap = false
                            )

                            when {
                                isRefunded -> {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = DangerRed.copy(alpha = 0.12f)
                                    ) {
                                        Text(
                                            "Refunded",
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = DangerRed,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                                isVoided -> {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = DangerRed.copy(alpha = 0.12f)
                                    ) {
                                        Text(
                                            "Voided",
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = DangerRed,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                                else -> {
                                    OutlinedButton(
                                        onClick = { onProcessRefundClick(ord) },
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(1.dp, DividerStroke),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            "Process Refund",
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = TextPrimary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Section 2: REFUND HISTORY
        item {
            Text(
                "REFUND HISTORY",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp,
                color = TextSecondary,
                modifier = Modifier.padding(top = 6.dp)
            )
        }

        if (refunds.isEmpty()) {
            item {
                OwnerCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "No return logs recorded today.",
                        fontSize = 12.sp,
                        color = TextSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp)
                    )
                }
            }
        } else {
            items(refunds, key = { it.id }) { rf ->
                val invTitle = rf.invoiceNumber.ifBlank { "Order ${rf.orderId.takeLast(6).uppercase()}" }
                OwnerCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                invTitle,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (rf.type.equals("void", true)) DangerRed.copy(alpha = 0.12f) else WarningYellow.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    rf.type.uppercase(),
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (rf.type.equals("void", true)) DangerRed else Color(0xFFB45309),
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Returned:", fontSize = 11.sp, color = TextSecondary)
                            Text(
                                "- ${RevenueCalculator.formatPaise(rf.amount)}",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = DangerRed
                            )
                        }

                        if (rf.reason.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = BackgroundLight,
                                border = BorderStroke(1.dp, DividerStroke),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    "Reason: ${rf.reason}",
                                    fontSize = 10.5.sp,
                                    color = TextSecondary,
                                    modifier = Modifier.padding(8.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("By: ${rf.processedBy}", fontSize = 10.sp, color = TextSecondary)
                            Text(rf.createdAt.take(10), fontSize = 10.sp, color = TextSecondary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TransactionsListView(
    transactions: List<TransactionRecord>,
    onSelectTransaction: (TransactionRecord) -> Unit = {}
) {
    if (transactions.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No transactions logged in the audit ledger", fontSize = 12.sp, color = TextSecondary)
        }
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 20.dp)
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "OPERATIONAL CASH REGISTER LOGS",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.6.sp,
                        color = TextPrimary
                    )
                    Text(
                        "${transactions.size} entries",
                        fontSize = 11.sp,
                        color = TextSecondary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            items(transactions, key = { it.id }) { tx ->
                val rawInv = tx.invoiceNumber.ifBlank { "INV-${tx.id.takeLast(6).uppercase()}" }
                val tableText = if (tx.tableNumber.startsWith("Table", true)) tx.tableNumber else "Table ${tx.tableNumber}"
                val breakdownText = buildString {
                    val parts = mutableListOf<String>()
                    tx.paymentBreakdown["cash"]?.let { if (it > 0) parts += "Cash: ${RevenueCalculator.formatPaise(it)}" }
                    tx.paymentBreakdown["upi"]?.let { if (it > 0) parts += "UPI: ${RevenueCalculator.formatPaise(it)}" }
                    tx.paymentBreakdown["card"]?.let { if (it > 0) parts += "Card: ${RevenueCalculator.formatPaise(it)}" }
                    tx.paymentBreakdown["wallet"]?.let { if (it > 0) parts += "Wallet: ${RevenueCalculator.formatPaise(it)}" }
                    if (parts.isNotEmpty()) {
                        append(parts.joinToString(" + "))
                    } else if (tx.paymentMethod.isNotBlank()) {
                        append("${tx.paymentMethod.uppercase()}: ${RevenueCalculator.formatPaise(tx.total)}")
                    } else {
                        append("Settled")
                    }
                }
                val dateDisplay = tx.orderTime.take(16).replace("T", " ").ifBlank { "Settled" }
                val metaParts = buildList {
                    if (tx.waiterName.isNotBlank()) add("Waiter: ${tx.waiterName}")
                    if (tx.processedByName.isNotBlank()) add("Cashier: ${tx.processedByName}")
                }.joinToString(" • ")

                OwnerCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectTransaction(tx) }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                rawInv,
                                fontSize = 13.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            Text(
                                RevenueCalculator.formatPaise(tx.total),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = SuccessGreen,
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = TerracottaOrange.copy(alpha = 0.1f)
                                ) {
                                    Text(
                                        tableText,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TerracottaOrange,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                Text(
                                    breakdownText,
                                    fontSize = 11.sp,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (tx.paymentStatus.equals("paid", true)) SuccessGreen.copy(alpha = 0.12f) else WarningYellow.copy(alpha = 0.15f)
                            ) {
                                Text(
                                    tx.paymentStatus.uppercase(),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (tx.paymentStatus.equals("paid", true)) SuccessGreen else Color(0xFFB45309),
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }

                        HorizontalDivider(color = DividerStroke)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    dateDisplay,
                                    fontSize = 10.5.sp,
                                    color = TextSecondary,
                                    fontWeight = FontWeight.Medium
                                )
                                if (metaParts.isNotBlank()) {
                                    Text(
                                        metaParts,
                                        fontSize = 10.5.sp,
                                        color = TextPrimary,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    "View Invoice",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TerracottaOrange
                                )
                                Icon(
                                    Icons.Default.ChevronRight,
                                    contentDescription = "View Invoice Details",
                                    tint = TerracottaOrange,
                                    modifier = Modifier.size(16.dp)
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
fun ShiftReportsListView(
    shifts: List<ShiftRecord>,
    activeShift: ShiftRecord?,
    activeBalances: ShiftLiveBalances = ShiftLiveBalances(),
    onOpenShift: () -> Unit,
    onCloseShift: () -> Unit,
    onViewShiftDetails: (ShiftRecord) -> Unit = {},
    shiftClosingRequests: List<ShiftClosingRequestRecord> = emptyList(),
    onApproveShiftClosing: (String, String) -> Unit = { _, _ -> },
    onRejectShiftClosing: (String, String) -> Unit = { _, _ -> }
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 20.dp)
    ) {
        if (shiftClosingRequests.isNotEmpty()) {
            item {
                ShiftClosingApprovalsSection(
                    requests = shiftClosingRequests,
                    onApprove = onApproveShiftClosing,
                    onReject = onRejectShiftClosing
                )
            }
        }

        // Drawer Status Banner Card
        item {
            OwnerCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(if (activeShift != null) SuccessGreen else DangerRed)
                            )
                            Text(
                                if (activeShift != null) "Drawer Status: Shift Open (${activeShift.openedByName})"
                                else "Drawer Status: Closed",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                        }
                    }

                    if (activeShift != null) {
                        Text(
                            "Opened at: ${activeShift.openedAt.take(16).replace("T", " ").ifBlank { "Now" }} • Expected Cash: ${RevenueCalculator.formatPaise(activeBalances.expectedClosingCash)}",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Button(
                            onClick = onCloseShift,
                            colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Close Drawer Shift", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    } else {
                        Text(
                            "Open a new cash drawer shift to collect POS settlements and track cash reconciliation.",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Button(
                            onClick = onOpenShift,
                            colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Open Drawer Shift", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // Section Header: HISTORICAL SHIFT REPORTS (matches Web)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "HISTORICAL SHIFT REPORTS",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.6.sp,
                    color = TextPrimary
                )
                Text(
                    "${shifts.size} shifts",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextSecondary
                )
            }
        }

        if (shifts.isEmpty()) {
            item {
                OwnerCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "No shifts have been run on this branch yet.",
                        fontSize = 12.sp,
                        color = TextSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp)
                    )
                }
            }
        } else {
            items(shifts, key = { it.id }) { sh ->
                val isClosed = sh.status.equals("CLOSED", true)
                val openedDisplay = sh.openedAt.take(16).replace("T", " ").ifBlank { "—" }
                val closedDisplay = sh.closedAt?.take(16)?.replace("T", " ")?.ifBlank { "—" } ?: "—"
                val diff = sh.cashDifference
                val diffColor = when {
                    !isClosed -> TextSecondary
                    diff == 0.0 -> SuccessGreen
                    diff < 0.0 -> DangerRed
                    else -> Color(0xFFD97706)
                }
                val diffText = if (!isClosed) "—" else "${if (diff > 0.0) "+" else ""}${RevenueCalculator.formatPaise(diff)}"

                OwnerCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onViewShiftDetails(sh) }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    sh.openedByName.ifBlank { sh.openedBy },
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    sh.shiftNumber,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = TextSecondary
                                )
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    color = if (isClosed) Color(0xFF1E293B) else Color(0xFFFEF3C7),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        if (isClosed) "CLOSED" else "OPEN",
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isClosed) Color.White else Color(0xFF92400E),
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }

                                OutlinedButton(
                                    onClick = { onViewShiftDetails(sh) },
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, DividerStroke),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.height(30.dp)
                                ) {
                                    Text("View Detailed", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                }
                            }
                        }

                        HorizontalDivider(color = DividerStroke)

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("SHIFT OPENED", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                                Text(openedDisplay, fontSize = 11.sp, color = TextPrimary, fontWeight = FontWeight.Medium)
                            }
                            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                                Text("SHIFT CLOSED", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                                Text(closedDisplay, fontSize = 11.sp, color = TextPrimary, fontWeight = FontWeight.Medium)
                            }
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("OPENING CASH", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                                Text(RevenueCalculator.formatPaise(sh.openingCash), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("EXPECTED CASH", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                                Text(
                                    if (isClosed) RevenueCalculator.formatPaise(sh.expectedClosingCash) else "—",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("CLOSING CASH", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                                Text(
                                    if (isClosed) RevenueCalculator.formatPaise(sh.actualClosingCash) else "—",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary
                                )
                            }
                            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                                Text("DIFFERENCE", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                                Text(diffText, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = diffColor)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ShiftDetailedReportDialog(
    shift: ShiftRecord,
    balances: ShiftLiveBalances,
    onDismiss: () -> Unit
) {
    val isClosed = shift.status.equals("CLOSED", true)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = SurfaceWhite,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Shift Closing Report Sheet", fontWeight = FontWeight.Bold, fontSize = 16.5.sp, color = TextPrimary)
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondary, modifier = Modifier.size(18.dp))
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text("SHIFT REPORT SUMMARY", fontSize = 13.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
                    Text("Date: ${shift.openedAt.take(10).ifBlank { "Today" }}", fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, color = TextSecondary)
                    Text("Operator: ${shift.openedByName.ifBlank { shift.openedBy }}", fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, color = TextSecondary)
                }

                HorizontalDivider(color = DividerStroke)

                SummaryLine("Shift Status", shift.status.uppercase(), isBold = true)
                SummaryLine("Opening Time", shift.openedAt.take(16).replace("T", " ").ifBlank { "—" })
                if (!shift.closedAt.isNullOrBlank()) {
                    SummaryLine("Closing Time", shift.closedAt.take(16).replace("T", " "))
                }

                HorizontalDivider(color = DividerStroke)

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("PAYMENT METRICS", fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = TextPrimary)
                    Text("TOTALS", fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = TextPrimary)
                }
                SummaryLine("Opening Cash:", RevenueCalculator.formatPaise(shift.openingCash))
                SummaryLine("Cash Sales:", "+${RevenueCalculator.formatPaise(balances.cashSales)}")
                SummaryLine("UPI Sales:", RevenueCalculator.formatPaise(balances.upiSales))
                SummaryLine("Card Sales:", RevenueCalculator.formatPaise(balances.cardSales))
                SummaryLine("Wallet Payments:", RevenueCalculator.formatPaise(balances.walletSales))
                SummaryLine("Refunds Settled:", "-${RevenueCalculator.formatPaise(balances.totalRefunds)}")
                SummaryLine("Discounts Issued:", "-${RevenueCalculator.formatPaise(balances.totalDiscounts)}")
                SummaryLine("Complimentary Value:", RevenueCalculator.formatPaise(balances.totalComplimentaryValue))

                if (isClosed) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFFFAF8F4),
                        border = BorderStroke(1.dp, DividerStroke),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            SummaryLine("Expected Cash Balance:", RevenueCalculator.formatPaise(shift.expectedClosingCash), isBold = true)
                            SummaryLine("Actual Cash Drawer Total:", RevenueCalculator.formatPaise(shift.actualClosingCash), isBold = true)
                            val diff = shift.cashDifference
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Discrepancy:", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                Text(
                                    "${if (diff > 0) "+" else ""}${RevenueCalculator.formatPaise(diff)}",
                                    fontSize = 13.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (diff == 0.0) SuccessGreen else if (diff < 0) DangerRed else Color(0xFFD97706)
                                )
                            }
                        }
                    }
                }

                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = TerracottaOrange),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().height(44.dp)
                ) {
                    Text("Close Shift Summary", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        }
    }
}

private data class PaymentModeUiSpec(
    val label: String,
    val amount: Double,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val startColor: Color,
    val endColor: Color,
    val trackColor: Color,
    val badgeBg: Color,
    val badgeText: Color
)

private data class PeakSlotColorSpec(
    val startColor: Color,
    val endColor: Color,
    val trackColor: Color,
    val pillBg: Color,
    val pillText: Color
)

@Composable
fun BillingSalesSummaryView(
    transactions: List<TransactionRecord>,
    todayPaidOrders: List<OrderRecord>,
    allPaidOrders: List<OrderRecord>,
    totalRevenue: Double,
    tax: Double,
    discounts: Double
) {
    val dist = remember(transactions) {
        SalesSummaryCalculator.calculate(transactions)
    }

    val allTimeRev = allPaidOrders.sumOf { it.total }
    val allTimeTax = allPaidOrders.sumOf { it.tax }
    val allTimeDisc = allPaidOrders.sumOf { it.discount }

    val paymentModes = remember(dist) {
        listOf(
            PaymentModeUiSpec(
                label = "Cash",
                amount = dist.cash,
                icon = Icons.Default.CurrencyRupee,
                startColor = Color(0xFF10B981),
                endColor = Color(0xFF14B8A6),
                trackColor = Color(0xFFECFDF5),
                badgeBg = Color(0xFFD1FAE5),
                badgeText = Color(0xFF047857)
            ),
            PaymentModeUiSpec(
                label = "UPI",
                amount = dist.upi,
                icon = Icons.Default.Smartphone,
                startColor = Color(0xFF0EA5E9),
                endColor = Color(0xFF2563EB),
                trackColor = Color(0xFFF0F9FF),
                badgeBg = Color(0xFFE0F2FE),
                badgeText = Color(0xFF0369A1)
            ),
            PaymentModeUiSpec(
                label = "Credit/Debit Card",
                amount = dist.card,
                icon = Icons.Default.CreditCard,
                startColor = Color(0xFFF59E0B),
                endColor = Color(0xFFEA580C),
                trackColor = Color(0xFFFFFBEB),
                badgeBg = Color(0xFFFEF3C7),
                badgeText = Color(0xFFB45309)
            ),
            PaymentModeUiSpec(
                label = "Digital Wallets",
                amount = dist.wallet,
                icon = Icons.Default.AccountBalanceWallet,
                startColor = Color(0xFF8B5CF6),
                endColor = Color(0xFF7C3AED),
                trackColor = Color(0xFFF5F3FF),
                badgeBg = Color(0xFFEDE9FE),
                badgeText = Color(0xFF6D28D9)
            )
        )
    }

    val peakPalette = remember {
        listOf(
            PeakSlotColorSpec(Color(0xFF10B981), Color(0xFF14B8A6), Color(0xFFECFDF5), Color(0xFFD1FAE5), Color(0xFF047857)),
            PeakSlotColorSpec(Color(0xFF0EA5E9), Color(0xFF2563EB), Color(0xFFF0F9FF), Color(0xFFE0F2FE), Color(0xFF0369A1)),
            PeakSlotColorSpec(Color(0xFF6366F1), Color(0xFF8B5CF6), Color(0xFFEEF2FF), Color(0xFFE0E7FF), Color(0xFF4338CA)),
            PeakSlotColorSpec(Color(0xFFF59E0B), Color(0xFFEA580C), Color(0xFFFFFBEB), Color(0xFFFEF3C7), Color(0xFFB45309)),
            PeakSlotColorSpec(Color(0xFFF43F5E), Color(0xFFEC4899), Color(0xFFFFF1F2), Color(0xFFFFE4E6), Color(0xFFBE123C)),
            PeakSlotColorSpec(Color(0xFFD96240), Color(0xFFDC2626), Color(0xFFFFF7ED), Color(0xFFFFEDD5), Color(0xFFB84D30)),
            PeakSlotColorSpec(Color(0xFFA855F7), Color(0xFFD946EF), Color(0xFFFAF5FF), Color(0xFFF3E8FF), Color(0xFF7E22CE)),
            PeakSlotColorSpec(Color(0xFF06B6D4), Color(0xFF0D9488), Color(0xFFECFEFF), Color(0xFFCFFAFE), Color(0xFF0F766E))
        )
    }

    val maxPeakCount = (dist.peakSlots.maxOfOrNull { it.count } ?: 0).coerceAtLeast(1)
    val peakSlot = dist.peakSlots.firstOrNull { it.isPeak }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Card 1: Payments Distribution (Colourful)
        OwnerCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "PAYMENTS DISTRIBUTION",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp,
                            color = TextSecondary
                        )
                        Text(
                            "Summary of settled payment modes.",
                            fontSize = 11.sp,
                            color = TextMuted
                        )
                    }
                    Surface(
                        color = BackgroundLight,
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, BorderLight)
                    ) {
                        Text(
                            RevenueCalculator.formatPaise(dist.total),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                    }
                }

                // Multi-segment proportional distribution bar
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(12.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xFFF4F1EA))
                        .border(1.dp, BorderLight, RoundedCornerShape(999.dp))
                        .padding(2.dp)
                ) {
                    val activeSegments = paymentModes.filter { it.amount > 0.0 }
                    if (dist.total > 0.0 && activeSegments.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            activeSegments.forEach { mode ->
                                val fraction = (mode.amount / dist.total).toFloat().coerceAtLeast(0.01f)
                                Box(
                                    modifier = Modifier
                                        .weight(fraction)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Brush.horizontalGradient(listOf(mode.startColor, mode.endColor)))
                                )
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color(0xFFE5E0D9))
                        )
                    }
                }

                paymentModes.forEach { mode ->
                    val pctFraction = if (dist.total > 0.0) (mode.amount / dist.total).toFloat().coerceIn(0f, 1f) else 0f
                    val pctRounded = if (dist.total > 0.0) ((mode.amount / dist.total) * 100.0).roundToInt() else 0

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    color = mode.trackColor,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, mode.badgeBg),
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = mode.icon,
                                            contentDescription = mode.label,
                                            tint = mode.badgeText,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                                Text(mode.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    RevenueCalculator.formatPaise(mode.amount),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                )
                                Surface(
                                    color = mode.badgeBg,
                                    shape = RoundedCornerShape(999.dp)
                                ) {
                                    Text(
                                        "$pctRounded%",
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = mode.badgeText
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(mode.trackColor)
                                .border(1.dp, mode.badgeBg, RoundedCornerShape(999.dp))
                        ) {
                            if (pctFraction > 0f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(pctFraction)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Brush.horizontalGradient(listOf(mode.startColor, mode.endColor)))
                                )
                            }
                        }
                    }
                }
            }
        }

        // Card 2: Peak Billing Times (Colourful hourly bars)
        OwnerCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "PEAK BILLING TIMES",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp,
                            color = TextSecondary
                        )
                        Text(
                            "Transactions clustered in 2-hour windows.",
                            fontSize = 11.sp,
                            color = TextMuted
                        )
                    }
                    if (peakSlot != null) {
                        Surface(
                            color = TerracottaOrangeLight,
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, Color(0xFFF5D6C8))
                        ) {
                            Text(
                                "Peak: ${peakSlot.hourLabel}",
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = TerracottaOrangeDark
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    dist.peakSlots.forEachIndexed { idx, slot ->
                        val spec = peakPalette[idx % peakPalette.size]
                        val fillFraction = if (slot.count > 0) (slot.count.toFloat() / maxPeakCount.toFloat()).coerceIn(0.10f, 1f) else 0f
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                slot.hourLabel,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextSecondary,
                                modifier = Modifier.width(86.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(24.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(spec.trackColor)
                                    .border(1.dp, spec.pillBg, RoundedCornerShape(8.dp))
                            ) {
                                if (fillFraction > 0f) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .fillMaxWidth(fillFraction)
                                            .clip(RoundedCornerShape(7.dp))
                                            .background(Brush.horizontalGradient(listOf(spec.startColor, spec.endColor)))
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.CenterEnd)
                                        .padding(end = 6.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (slot.count > 0) spec.pillBg else Color.Transparent)
                                        .padding(horizontal = 6.dp, vertical = 1.dp)
                                ) {
                                    Text(
                                        "${slot.count} ${if (slot.count == 1) "bill" else "bills"}",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (slot.count > 0) spec.pillText else TextMuted
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Card 3: Turnaround Performance
        OwnerCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "TURNAROUND PERFORMANCE",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                    color = TextSecondary
                )
                Text(
                    "Averages across billing requests today.",
                    fontSize = 11.sp,
                    color = TextMuted
                )

                TurnaroundPillRow("Avg Service Waiter Handoff:", "4.2 min avg", InfoBlueLight, InfoBlue)
                TurnaroundPillRow("Checkout Response Time:", "3.5 min avg", WarningAmberLight, WarningAmber)
                TurnaroundPillRow("Today's Total Cashiers:", "1 active", Color(0xFFEDE9FE), Color(0xFF6D28D9))
                TurnaroundPillRow("Invoice Settled count:", "${todayPaidOrders.size} settles", SuccessGreenLight, SuccessGreen)

                Surface(
                    color = TerracottaOrangeLight,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Color(0xFFF5D6C8)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = TerracottaOrange,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            "Real-time analytical summaries prepared for future BI module.",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = TerracottaOrangeDark
                        )
                    }
                }
            }
        }

        // Today's Sales Breakdown + All-Time Ledger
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
private fun TurnaroundPillRow(label: String, pillText: String, pillBg: Color, pillFg: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = TextSecondary)
        Surface(color = pillBg, shape = RoundedCornerShape(999.dp)) {
            Text(
                pillText,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = pillFg
            )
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
    var openingCashRupees by remember { mutableStateOf("500") }
    var notes by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(16.dp), color = SurfaceWhite, modifier = Modifier.padding(16.dp)) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Open Cash Drawer Shift", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
                OutlinedTextField(
                    value = openingCashRupees,
                    onValueChange = { openingCashRupees = it.filter { c -> c.isDigit() || c == '.' } },
                    label = { Text("Opening Cash Float (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Shift Notes (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val paise = ((openingCashRupees.toDoubleOrNull() ?: 0.0) * 100.0).roundToLong().toDouble()
                            onConfirm(paise, notes)
                        },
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
fun CloseShiftDialog(
    activeShift: ShiftRecord,
    balances: ShiftLiveBalances,
    onDismiss: () -> Unit,
    onConfirm: (Double, String) -> Unit
) {
    var countedRupees by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = SurfaceWhite,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Close Cash Drawer (Shift Summary Report)",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.5.sp,
                        color = TextPrimary,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondary, modifier = Modifier.size(18.dp))
                    }
                }

                // Centered SHIFT BALANCES SUMMARY header
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        "SHIFT BALANCES SUMMARY",
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.ExtraBold,
                        color = TextPrimary
                    )
                    Text(
                        "Operator: ${activeShift.openedByName.ifBlank { activeShift.openedBy }}",
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = TextSecondary
                    )
                    Text(
                        "Opened at: ${activeShift.openedAt.take(16).replace("T", " ").ifBlank { "Now" }}",
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = TextSecondary
                    )
                }

                HorizontalDivider(color = DividerStroke)

                // REVENUE STREAMS / ACCUMULATION
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("REVENUE STREAMS", fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = TextPrimary)
                    Text("ACCUMULATION", fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = TextPrimary)
                }
                SummaryLine("Opening Cash Float:", RevenueCalculator.formatPaise(activeShift.openingCash))
                SummaryLine("Cash Sales:", "+${RevenueCalculator.formatPaise(balances.cashSales)}")
                SummaryLine("UPI Sales:", RevenueCalculator.formatPaise(balances.upiSales))
                SummaryLine("Card Sales:", RevenueCalculator.formatPaise(balances.cardSales))
                SummaryLine("Wallet Sales:", RevenueCalculator.formatPaise(balances.walletSales))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Total Refunds:", fontSize = 12.sp, color = DangerRed)
                    Text("-${RevenueCalculator.formatPaise(balances.totalRefunds)}", fontSize = 12.sp, color = DangerRed, fontWeight = FontWeight.Medium)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Discounts Applied:", fontSize = 12.sp, color = DangerRed)
                    Text("-${RevenueCalculator.formatPaise(balances.totalDiscounts)}", fontSize = 12.sp, color = DangerRed, fontWeight = FontWeight.Medium)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Complimentary Value:", fontSize = 12.sp, color = Color(0xFFD97706))
                    Text(RevenueCalculator.formatPaise(balances.totalComplimentaryValue), fontSize = 12.sp, color = Color(0xFFD97706), fontWeight = FontWeight.Medium)
                }

                // Highlighted Expected Closing Cash Float card
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFFFAF8F4),
                    border = BorderStroke(1.dp, DividerStroke),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                "Expected Closing Cash Float:",
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Text(
                                RevenueCalculator.formatPaise(balances.expectedClosingCash),
                                fontSize = 13.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.ExtraBold,
                                color = SuccessGreen
                            )
                        }
                        Text(
                            "(Formula: Opening Cash Float + Cash Sales - Cash Refunds)",
                            fontSize = 9.5.sp,
                            color = TextSecondary
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Counted Closing Cash Drawer (₹) *", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    OutlinedTextField(
                        value = countedRupees,
                        onValueChange = { countedRupees = it.filter { c -> c.isDigit() || c == '.' } },
                        placeholder = { Text("0.00", fontSize = 13.sp, color = TextSecondary) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    )
                }

                val parsedCountedPaise = ((countedRupees.toDoubleOrNull() ?: 0.0) * 100.0).roundToLong().toDouble()
                if (countedRupees.isNotBlank()) {
                    val variance = parsedCountedPaise - balances.expectedClosingCash
                    Text(
                        "Cash Variance: ${if (variance > 0) "+" else ""}${RevenueCalculator.formatPaise(variance)}",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (variance == 0.0) SuccessGreen else if (variance < 0) DangerRed else Color(0xFFD97706)
                    )
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Reconciliation Remarks (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, DividerStroke),
                        modifier = Modifier.weight(1f).height(44.dp)
                    ) {
                        Text("Cancel", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                    Button(
                        onClick = { onConfirm(parsedCountedPaise, notes) },
                        enabled = countedRupees.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(44.dp)
                    ) {
                        Text("Generate & Close", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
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
    val invLabel = order.invoiceNumber.ifBlank {
        order.orderNumber.ifBlank { "INV-${order.id.takeLast(6).uppercase()}" }
    }
    var refundType by remember { mutableStateOf("full") } // full, partial, void
    var partialRupeesInput by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(16.dp), color = SurfaceWhite, modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Process Refund — $invLabel", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = DangerRed)

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = BackgroundLight,
                    border = BorderStroke(1.dp, DividerStroke),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Invoice Total:", fontSize = 11.5.sp, color = TextSecondary)
                            Text(RevenueCalculator.formatPaise(order.total), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = SuccessGreen)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Payment Mode:", fontSize = 11.5.sp, color = TextSecondary)
                            Text(order.paymentMethod.ifBlank { "Original Channel" }, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
                        }
                    }
                }

                Text("REFUND ACTION TYPE", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("full" to "Full Refund", "partial" to "Partial Refund", "void" to "Void Bill").forEach { (key, label) ->
                        val selected = refundType == key
                        OutlinedButton(
                            onClick = { refundType = key; errorMsg = null },
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, if (selected) TerracottaOrange else DividerStroke),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (selected) TerracottaOrange else SurfaceWhite,
                                contentColor = if (selected) Color.White else TextPrimary
                            ),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(label, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }

                if (refundType == "partial") {
                    OutlinedTextField(
                        value = partialRupeesInput,
                        onValueChange = { partialRupeesInput = it.filter { c -> c.isDigit() || c == '.' }; errorMsg = null },
                        label = { Text("Partial Refund Amount (₹) *") },
                        placeholder = { Text("0.00") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    )
                }

                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it; errorMsg = null },
                    label = { Text("Auditable Return Reason *") },
                    placeholder = { Text("e.g. Wrong order prepared, customer request") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                if (!errorMsg.isNullOrBlank()) {
                    Text(errorMsg!!, fontSize = 11.sp, color = DangerRed, fontWeight = FontWeight.Medium)
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Cancel", color = TextSecondary)
                    }
                    Button(
                        onClick = {
                            val trimmedReason = reason.trim()
                            if (trimmedReason.isBlank()) {
                                errorMsg = "Please enter an auditable reason for this refund."
                                return@Button
                            }
                            val amountPaise = if (refundType == "partial") {
                                val rupees = partialRupeesInput.toDoubleOrNull() ?: 0.0
                                val paise = (rupees * 100.0).roundToLong().toDouble()
                                if (paise <= 0.0 || paise > order.total) {
                                    errorMsg = "Partial refund must be > ₹0 and <= ${RevenueCalculator.formatPaise(order.total)}"
                                    return@Button
                                }
                                paise
                            } else {
                                order.total
                            }
                            onRefund(amountPaise, trimmedReason, refundType)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Issue Refund", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun BillDetailsDialog(
    order: OrderRecord,
    onDismiss: () -> Unit,
    restaurantOverview: RestaurantOverview = RestaurantOverview(),
    onReprintInvoice: suspend (String, Int, String) -> Result<Int> = { _, current, _ -> Result.success(current + 1) },
    onEmailInvoice: suspend (String, OrderRecord, String, String, String) -> Result<Boolean> = { _, _, _, _, _ -> Result.success(false) }
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var showReprintDialog by remember { mutableStateOf(false) }
    var reprintReason by remember { mutableStateOf("") }
    var isReprinting by remember { mutableStateOf(false) }

    var showEmailDialog by remember { mutableStateOf(false) }
    var recipientEmail by remember { mutableStateOf("") }
    var isSendingEmail by remember { mutableStateOf(false) }

    val restaurantName = restaurantOverview.name.ifBlank { "SpiralDine Restaurant" }
    val restaurantAddr = restaurantOverview.address.ifBlank { "Main Dining Outlet" }
    val gstNumber = restaurantOverview.gstNumber.ifBlank { "07AAAAA1111A1Z1" }
    val fssaiNumber = restaurantOverview.fssaiNumber.ifBlank { "12345678901234" }

    val invoiceNo = order.invoiceNumber.ifBlank {
        if (order.orderNumber.isNotBlank()) order.orderNumber else "INV-${order.id.takeLast(6).uppercase()}"
    }
    val tableLabel = if (order.tableNumber.isNotBlank()) "T-${order.tableNumber}" else "Walk-In"
    val waiterLabel = order.waiterName.ifBlank { "Server" }
    val rawTimestamp = order.paidAt.ifBlank { order.createdAt }
    val dateLabel = rawTimestamp.take(10).ifBlank { "Today" }
    val timeLabel = rawTimestamp.drop(11).take(8).ifBlank { "Settled" }

    val itemsSubtotal = order.items.sumOf { it.price * it.quantity }
    val displaySubtotal = if (order.subtotal > 0.0) order.subtotal else itemsSubtotal
    val displayTotal = if (order.total > 0.0) {
        order.total
    } else {
        (displaySubtotal - order.discount + order.tax + order.serviceCharge + order.roundOff).coerceAtLeast(0.0)
    }

    val settlementText = buildString {
        val parts = mutableListOf<String>()
        order.paymentBreakdown["cash"]?.let { if (it > 0) parts += "Cash: ${RevenueCalculator.formatPaise(it)}" }
        order.paymentBreakdown["upi"]?.let { if (it > 0) parts += "UPI: ${RevenueCalculator.formatPaise(it)}" }
        order.paymentBreakdown["card"]?.let { if (it > 0) parts += "Card: ${RevenueCalculator.formatPaise(it)}" }
        order.paymentBreakdown["wallet"]?.let { if (it > 0) parts += "Wallet: ${RevenueCalculator.formatPaise(it)}" }
        if (parts.isNotEmpty()) {
            append(parts.joinToString(" + "))
        } else if (order.paymentMethod.isNotBlank()) {
            append(order.paymentMethod)
        } else {
            append(if (order.paymentStatus.equals("paid", true)) "Paid" else "Pending Settlement")
        }
    }

    val verificationUrl = remember(order.tenantId, order.id, invoiceNo) {
        SettlementQrHelper.buildVerificationUrl(
            tenantId = order.tenantId,
            orderId = order.id,
            invoiceNumber = invoiceNo
        )
    }

    val qrBitmap = remember(verificationUrl) {
        SettlementQrHelper.encodeQrPixels(verificationUrl, 240)?.let { (sizePx, pixels) ->
            Bitmap.createBitmap(pixels, sizePx, sizePx, Bitmap.Config.ARGB_8888)
        }
    }

    val shareText = buildString {
        appendLine("🧾 *$restaurantName* — Settlement Invoice")
        appendLine("Invoice: $invoiceNo | Table: $tableLabel")
        appendLine("Guest: ${order.customerName} | Waiter: $waiterLabel")
        appendLine("Date: $dateLabel $timeLabel")
        appendLine("------------------------------")
        order.items.forEach { itm ->
            appendLine("${itm.quantity}x ${itm.name}  —  ${RevenueCalculator.formatPaise(itm.price * itm.quantity)}")
        }
        appendLine("------------------------------")
        appendLine("Subtotal: ${RevenueCalculator.formatPaise(displaySubtotal)}")
        if (order.discount > 0) appendLine("Discount: -${RevenueCalculator.formatPaise(order.discount)}")
        appendLine("Taxes (CGST+SGST): ${RevenueCalculator.formatPaise(order.tax)}")
        if (order.serviceCharge > 0) appendLine("Service Charge: ${RevenueCalculator.formatPaise(order.serviceCharge)}")
        appendLine("*Grand Final Total: ${RevenueCalculator.formatPaise(displayTotal)}*")
        appendLine("Settlement: $settlementText")
        appendLine("Verify Receipt: $verificationUrl")
        append("Thank you for dining with us!")
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = SurfaceWhite,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Settlement Invoice Sheet",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = TextPrimary
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondary, modifier = Modifier.size(18.dp))
                    }
                }

                // Authentic Light Thermal Receipt Sheet
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFFFAF8F4),
                    border = BorderStroke(1.dp, DividerStroke),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (order.reprintCount > 0) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFFFEF3C7),
                                border = BorderStroke(1.dp, Color(0xFFFCD34D)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    "REPRINT COPY #${order.reprintCount}",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    color = Color(0xFF92400E),
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(vertical = 5.dp)
                                )
                            }
                        }

                        // Restaurant Header
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(TerracottaOrange.copy(alpha = 0.12f))
                                    .border(1.dp, TerracottaOrange.copy(alpha = 0.25f), RoundedCornerShape(10.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    restaurantName.trim().take(1).uppercase().ifBlank { "R" },
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 16.sp,
                                    color = TerracottaOrange
                                )
                            }
                            Text(
                                restaurantName.uppercase(),
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 14.sp,
                                color = TextPrimary,
                                textAlign = TextAlign.Center,
                                letterSpacing = 0.8.sp
                            )
                            Text(
                                restaurantAddr,
                                fontSize = 10.5.sp,
                                color = TextSecondary,
                                textAlign = TextAlign.Center,
                                lineHeight = 14.sp
                            )
                            Text(
                                "GSTIN: $gstNumber · FSSAI: $fssaiNumber",
                                fontSize = 9.5.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = TextSecondary,
                                textAlign = TextAlign.Center
                            )
                        }

                        HorizontalDivider(color = DividerStroke)

                        // Metadata Two-Column Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    "INVOICE: $invoiceNo",
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                )
                                Text(
                                    "TABLE: $tableLabel",
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = TerracottaOrange
                                )
                                Text(
                                    "WAITER: $waiterLabel",
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = TextSecondary
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    "DATE: $dateLabel",
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = TextSecondary
                                )
                                Text(
                                    "TIME: $timeLabel",
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = TextSecondary
                                )
                                Text(
                                    "CLIENT: ${order.customerName}",
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        HorizontalDivider(color = DividerStroke)

                        // Itemized Table Header + Rows
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                "Item Description",
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = TextSecondary,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "Qty",
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = TextSecondary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.width(38.dp)
                            )
                            Text(
                                "Price",
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = TextSecondary,
                                textAlign = TextAlign.End,
                                modifier = Modifier.width(74.dp)
                            )
                        }

                        order.items.forEach { itm ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top
                            ) {
                                Text(
                                    itm.name,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary,
                                    modifier = Modifier.weight(1f).padding(end = 6.dp)
                                )
                                Text(
                                    "x${itm.quantity}",
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = TextSecondary,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.width(38.dp)
                                )
                                Text(
                                    RevenueCalculator.formatPaise(itm.price * itm.quantity),
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.width(74.dp)
                                )
                            }
                        }

                        HorizontalDivider(color = DividerStroke)

                        // Financial Summary Lines
                        SummaryLine("Subtotal", RevenueCalculator.formatPaise(displaySubtotal))
                        if (order.discount > 0.0) {
                            val discLabel = if (order.discountLabel.isNotBlank()) "Discount (${order.discountLabel})" else "Discount"
                            SummaryLine(discLabel, "-${RevenueCalculator.formatPaise(order.discount)}")
                        }
                        SummaryLine("Taxes (CGST+SGST)", RevenueCalculator.formatPaise(order.tax))
                        if (order.serviceCharge > 0.0) {
                            SummaryLine("Service Charge", RevenueCalculator.formatPaise(order.serviceCharge))
                        }
                        if (order.roundOff != 0.0) {
                            val prefix = if (order.roundOff > 0.0) "+" else ""
                            SummaryLine("Round Off", "$prefix${RevenueCalculator.formatPaise(order.roundOff)}")
                        }
                        HorizontalDivider(color = DividerStroke)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Grand Final Total",
                                fontSize = 13.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.ExtraBold,
                                color = TextPrimary
                            )
                            Text(
                                RevenueCalculator.formatPaise(displayTotal),
                                fontSize = 15.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.ExtraBold,
                                color = SuccessGreen
                            )
                        }

                        // Settlement Info White Card
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = SurfaceWhite,
                            border = BorderStroke(1.dp, DividerStroke),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    "SETTLEMENT INFO",
                                    fontSize = 9.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = TextSecondary
                                )
                                Text(
                                    settlementText,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                )
                            }
                        }

                        // Verification QR White Card (Real Scannable ZXing QR Code)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = SurfaceWhite,
                            border = BorderStroke(1.dp, DividerStroke),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (qrBitmap != null) {
                                    Image(
                                        bitmap = qrBitmap.asImageBitmap(),
                                        contentDescription = "Scan to verify settled check",
                                        modifier = Modifier
                                            .size(116.dp)
                                            .border(1.dp, DividerStroke, RoundedCornerShape(8.dp))
                                            .padding(4.dp)
                                    )
                                }
                                Text(
                                    "SCAN TO VERIFY SETTLED CHECK",
                                    fontSize = 9.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                )
                                Text(
                                    "Open Verification Page",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TerracottaOrange,
                                    modifier = Modifier.clickable {
                                        try {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(verificationUrl)))
                                        } catch (_: Exception) {
                                            Toast.makeText(context, "Unable to open browser", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                )
                                Text(
                                    "Thank you! Visit again.",
                                    fontSize = 9.5.sp,
                                    color = TextSecondary
                                )
                            }
                        }

                        Text(
                            "Powered by Spiral Dine SaaS Suite. All transactions logged.",
                            fontSize = 9.sp,
                            color = TextSecondary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // Action Row: Reprint / Print / PDF / Email / WhatsApp (matches Web)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { showReprintDialog = true },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B), contentColor = Color.White),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
                    ) {
                        Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Reprint", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = {
                            triggerNativeInvoicePrint(
                                context = context,
                                restaurantName = restaurantName,
                                restaurantAddr = restaurantAddr,
                                gstNumber = gstNumber,
                                fssaiNumber = fssaiNumber,
                                invoiceNo = invoiceNo,
                                tableLabel = tableLabel,
                                waiterLabel = waiterLabel,
                                dateLabel = dateLabel,
                                timeLabel = timeLabel,
                                order = order,
                                displaySubtotal = displaySubtotal,
                                displayTotal = displayTotal,
                                settlementText = settlementText
                            )
                        },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, DividerStroke),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
                    ) {
                        Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(14.dp), tint = TextPrimary)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Print", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    }

                    OutlinedButton(
                        onClick = {
                            Toast.makeText(context, "Choose \"Save as PDF\" in print dialog", Toast.LENGTH_LONG).show()
                            triggerNativeInvoicePrint(
                                context = context,
                                restaurantName = restaurantName,
                                restaurantAddr = restaurantAddr,
                                gstNumber = gstNumber,
                                fssaiNumber = fssaiNumber,
                                invoiceNo = invoiceNo,
                                tableLabel = tableLabel,
                                waiterLabel = waiterLabel,
                                dateLabel = dateLabel,
                                timeLabel = timeLabel,
                                order = order,
                                displaySubtotal = displaySubtotal,
                                displayTotal = displayTotal,
                                settlementText = settlementText
                            )
                        },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, DividerStroke),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
                    ) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(14.dp), tint = TextPrimary)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("PDF", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    }

                    OutlinedButton(
                        onClick = { showEmailDialog = true },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, DividerStroke),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
                    ) {
                        Icon(Icons.Default.Email, contentDescription = null, modifier = Modifier.size(14.dp), tint = TextPrimary)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Email", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    }

                    OutlinedButton(
                        onClick = {
                            val waCaption = "*$restaurantName* — Verified Receipt *$invoiceNo* (${RevenueCalculator.formatPaise(displayTotal)})\nVerify Check: $verificationUrl"
                            shareReceiptImageViaWhatsApp(
                                context = context,
                                restaurantName = restaurantName,
                                restaurantAddr = restaurantAddr,
                                gstNumber = gstNumber,
                                fssaiNumber = fssaiNumber,
                                invoiceNo = invoiceNo,
                                tableLabel = tableLabel,
                                dateLabel = dateLabel,
                                order = order,
                                displaySubtotal = displaySubtotal,
                                displayTotal = displayTotal,
                                settlementText = settlementText,
                                qrBitmap = qrBitmap,
                                fallbackText = waCaption
                            )
                        },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, DividerStroke),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(14.dp), tint = SuccessGreen)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("WhatsApp", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    }
                }

                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = TerracottaOrange),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                ) {
                    Text("Close Invoice", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        }
    }

    if (showReprintDialog) {
        AlertDialog(
            onDismissRequest = { if (!isReprinting) showReprintDialog = false },
            title = { Text("Reprint Invoice Copy", fontWeight = FontWeight.Bold, fontSize = 15.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Increment audit reprint counter and open print preview.",
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                    OutlinedTextField(
                        value = reprintReason,
                        onValueChange = { reprintReason = it },
                        label = { Text("Reprint Reason (optional)") },
                        placeholder = { Text("e.g. Guest copy") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !isReprinting,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B)),
                    onClick = {
                        isReprinting = true
                        coroutineScope.launch {
                            val res = onReprintInvoice(order.id, order.reprintCount, reprintReason)
                            isReprinting = false
                            res.onSuccess { nextCount ->
                                showReprintDialog = false
                                val reasonSnapshot = reprintReason
                                reprintReason = ""
                                Toast.makeText(context, "Reprint Copy #$nextCount logged", Toast.LENGTH_SHORT).show()
                                triggerNativeInvoicePrint(
                                    context = context,
                                    restaurantName = restaurantName,
                                    restaurantAddr = restaurantAddr,
                                    gstNumber = gstNumber,
                                    fssaiNumber = fssaiNumber,
                                    invoiceNo = invoiceNo,
                                    tableLabel = tableLabel,
                                    waiterLabel = waiterLabel,
                                    dateLabel = dateLabel,
                                    timeLabel = timeLabel,
                                    order = order.copy(reprintCount = nextCount),
                                    displaySubtotal = displaySubtotal,
                                    displayTotal = displayTotal,
                                    settlementText = settlementText,
                                    reprintNote = reasonSnapshot
                                )
                            }.onFailure { err ->
                                Toast.makeText(context, err.message ?: "Failed to log reprint", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                ) {
                    Text(if (isReprinting) "Logging..." else "Print Copy", fontWeight = FontWeight.Bold, color = Color.White)
                }
            },
            dismissButton = {
                TextButton(enabled = !isReprinting, onClick = { showReprintDialog = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    if (showEmailDialog) {
        AlertDialog(
            onDismissRequest = { if (!isSendingEmail) showEmailDialog = false },
            title = { Text("Email Invoice Receipt", fontWeight = FontWeight.Bold, fontSize = 15.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Send itemized receipt $invoiceNo to the guest via support@spiralworld.in.",
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                    OutlinedTextField(
                        value = recipientEmail,
                        onValueChange = { recipientEmail = it },
                        label = { Text("Recipient Email *") },
                        placeholder = { Text("guest@example.com") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !isSendingEmail,
                    colors = ButtonDefaults.buttonColors(containerColor = TerracottaOrange),
                    onClick = {
                        val trimmed = recipientEmail.trim()
                        if (!trimmed.contains("@") || !trimmed.contains(".")) {
                            Toast.makeText(context, "Enter a valid email address", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        isSendingEmail = true
                        coroutineScope.launch {
                            val subStr = RevenueCalculator.formatPaise(displaySubtotal)
                            val taxStr = RevenueCalculator.formatPaise(order.tax)
                            val totStr = RevenueCalculator.formatPaise(displayTotal)
                            val res = onEmailInvoice(trimmed, order, subStr, taxStr, totStr)
                            isSendingEmail = false
                            showEmailDialog = false
                            val sentViaApi = res.getOrDefault(false)
                            if (sentViaApi) {
                                Toast.makeText(
                                    context,
                                    "Invoice emailed to $trimmed via support@spiralworld.in",
                                    Toast.LENGTH_SHORT
                                ).show()
                            } else {
                                val errMsg = res.exceptionOrNull()?.message
                                if (!errMsg.isNullOrBlank()) {
                                    Toast.makeText(context, errMsg, Toast.LENGTH_SHORT).show()
                                }
                                val mailIntent = Intent(Intent.ACTION_SENDTO).apply {
                                    data = Uri.parse("mailto:${Uri.encode(trimmed)}")
                                    putExtra(Intent.EXTRA_SUBJECT, "Invoice Receipt $invoiceNo — $restaurantName")
                                    putExtra(Intent.EXTRA_TEXT, shareText.replace("*", ""))
                                }
                                try {
                                    context.startActivity(mailIntent)
                                } catch (_: Exception) {
                                    Toast.makeText(context, "No email app found", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    }
                ) {
                    Text(if (isSendingEmail) "Sending..." else "Send Email", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(enabled = !isSendingEmail, onClick = { showEmailDialog = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}

private fun escapeHtml(raw: String): String =
    raw.replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

private fun triggerNativeInvoicePrint(
    context: Context,
    restaurantName: String,
    restaurantAddr: String,
    gstNumber: String,
    fssaiNumber: String,
    invoiceNo: String,
    tableLabel: String,
    waiterLabel: String,
    dateLabel: String,
    timeLabel: String,
    order: OrderRecord,
    displaySubtotal: Double,
    displayTotal: Double,
    settlementText: String,
    reprintNote: String = ""
) {
    try {
        val reprintBanner = if (order.reprintCount > 0) {
            val notePart = if (reprintNote.isNotBlank()) " (${escapeHtml(reprintNote)})" else ""
            "<div style='background:#fef3c7;color:#92400e;border:1px solid #fcd34d;border-radius:6px;padding:5px 8px;text-align:center;font-weight:bold;font-size:11px;margin-bottom:10px;'>REPRINT COPY #${order.reprintCount}$notePart</div>"
        } else ""
        val rowsHtml = order.items.joinToString("") { itm ->
            "<tr><td>${escapeHtml(itm.name)}</td><td style='text-align:center'>x${itm.quantity}</td><td style='text-align:right'>${escapeHtml(RevenueCalculator.formatPaise(itm.price * itm.quantity))}</td></tr>"
        }
        val discountHtml = if (order.discount > 0.0) {
            "<tr><td>Discount</td><td></td><td style='text-align:right'>-${escapeHtml(RevenueCalculator.formatPaise(order.discount))}</td></tr>"
        } else ""
        val serviceHtml = if (order.serviceCharge > 0.0) {
            "<tr><td>Service Charge</td><td></td><td style='text-align:right'>${escapeHtml(RevenueCalculator.formatPaise(order.serviceCharge))}</td></tr>"
        } else ""
        val qrHtml = run {
            val verifyUrl = SettlementQrHelper.buildVerificationUrl(order.tenantId, order.id, invoiceNo)
            val encoded = SettlementQrHelper.encodeQrPixels(verifyUrl, 180)
            if (encoded != null) {
                val (sz, px) = encoded
                val bmp = Bitmap.createBitmap(px, sz, sz, Bitmap.Config.ARGB_8888)
                val out = ByteArrayOutputStream()
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                "<div style='text-align:center;margin-top:12px;padding:10px;border:1px solid #ddd;border-radius:8px;'><img src='data:image/png;base64,$b64' style='width:105px;height:105px;'/><div style='font-size:9px;font-weight:bold;margin-top:4px;'>SCAN TO VERIFY SETTLED CHECK</div></div>"
            } else ""
        }

        val html = """
            <html><body style='font-family:monospace;padding:18px;color:#18201D'>
              $reprintBanner
              <div style='text-align:center;border-bottom:1px dashed #ccc;padding-bottom:12px'>
                <h2 style='margin:0'>${escapeHtml(restaurantName)}</h2>
                <p style='margin:4px 0;font-size:12px;color:#52606D'>${escapeHtml(restaurantAddr)}</p>
                <p style='margin:2px 0;font-size:11px;color:#52606D'>GSTIN: ${escapeHtml(gstNumber)} | FSSAI: ${escapeHtml(fssaiNumber)}</p>
              </div>
              <div style='display:flex;justify-content:space-between;font-size:12px;padding:10px 0;border-bottom:1px dashed #ccc'>
                <div><b>INVOICE:</b> ${escapeHtml(invoiceNo)}<br/><b>TABLE:</b> ${escapeHtml(tableLabel)}<br/><b>WAITER:</b> ${escapeHtml(waiterLabel)}</div>
                <div style='text-align:right'><b>DATE:</b> ${escapeHtml(dateLabel)}<br/><b>TIME:</b> ${escapeHtml(timeLabel)}<br/><b>CLIENT:</b> ${escapeHtml(order.customerName)}</div>
              </div>
              <table style='width:100%;font-size:12px;border-collapse:collapse;margin:10px 0'>
                <thead><tr style='border-bottom:1px solid #ddd;text-align:left'><th>Item</th><th style='text-align:center'>Qty</th><th style='text-align:right'>Price</th></tr></thead>
                <tbody>$rowsHtml</tbody>
              </table>
              <table style='width:100%;font-size:12px;border-top:1px dashed #ccc;padding-top:8px'>
                <tr><td>Subtotal</td><td></td><td style='text-align:right'>${escapeHtml(RevenueCalculator.formatPaise(displaySubtotal))}</td></tr>
                $discountHtml
                <tr><td>Taxes (CGST+SGST)</td><td></td><td style='text-align:right'>${escapeHtml(RevenueCalculator.formatPaise(order.tax))}</td></tr>
                $serviceHtml
                <tr style='font-size:14px;font-weight:bold'><td>Grand Final Total</td><td></td><td style='text-align:right;color:#059669'>${escapeHtml(RevenueCalculator.formatPaise(displayTotal))}</td></tr>
              </table>
              <p style='font-size:11px;margin-top:10px'><b>Settlement:</b> ${escapeHtml(settlementText)}</p>
              $qrHtml
              <p style='text-align:center;font-size:11px;color:#64748B;margin-top:16px'>Thank you! Visit again. Powered by Spiral Dine.</p>
            </body></html>
        """.trimIndent()

        val webView = WebView(context)
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                if (printManager != null) {
                    val jobName = "SpiralDine_$invoiceNo"
                    val adapter = view?.createPrintDocumentAdapter(jobName)
                    if (adapter != null) {
                        printManager.print(jobName, adapter, PrintAttributes.Builder().build())
                    }
                }
            }
        }
        webView.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
    } catch (e: Exception) {
        Toast.makeText(context, e.message ?: "Unable to launch print preview", Toast.LENGTH_SHORT).show()
    }
}

private fun wrapReceiptLine(paint: android.graphics.Paint, text: String, maxWidth: Float): List<String> {
    val words = text.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    if (words.isEmpty()) return emptyList()
    val lines = mutableListOf<String>()
    var current = words.first()
    for (i in 1 until words.size) {
        val candidate = "$current ${words[i]}"
        if (paint.measureText(candidate) <= maxWidth) {
            current = candidate
        } else {
            lines.add(current)
            current = words[i]
        }
    }
    lines.add(current)
    return lines
}

private fun shareReceiptImageViaWhatsApp(
    context: Context,
    restaurantName: String,
    restaurantAddr: String,
    gstNumber: String,
    fssaiNumber: String,
    invoiceNo: String,
    tableLabel: String,
    dateLabel: String,
    order: OrderRecord,
    displaySubtotal: Double,
    displayTotal: Double,
    settlementText: String,
    qrBitmap: Bitmap?,
    fallbackText: String
) {
    try {
        val width = 900
        val outerPad = 36f
        val cardLeft = outerPad
        val cardRight = width - outerPad
        val contentLeft = cardLeft + 40f
        val contentRight = cardRight - 40f
        val contentW = contentRight - contentLeft

        val monoPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            typeface = android.graphics.Typeface.MONOSPACE
            textSize = 20f
        }
        val sansPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            textSize = 22f
        }

        val addrLines = wrapReceiptLine(monoPaint.apply { textSize = 19f }, restaurantAddr, contentW - 20f)
        val wrappedItems = order.items.map { item ->
            val lines = wrapReceiptLine(sansPaint.apply { textSize = 21f }, "${item.quantity}x ${item.name}", contentW - 190f)
            Triple(lines.ifEmpty { listOf("${item.quantity}x ${item.name}") }, RevenueCalculator.formatPaise(item.price * item.quantity), item)
        }
        val settlementLines = wrapReceiptLine(monoPaint.apply { textSize = 20f; isFakeBoldText = true }, settlementText, contentW - 36f)
        val isSettled = order.paymentStatus.equals("paid", ignoreCase = true) || order.status.equals("COMPLETED", ignoreCase = true)

        var totalsRows = 2 // Subtotal + Taxes
        if (order.discount > 0.0) totalsRows++
        if (order.serviceCharge > 0.0) totalsRows++

        val itemsHeight = wrappedItems.sumOf { (lines, _, _) -> lines.size * 30 + 16 }
        val qrHeight = if (qrBitmap != null) 210 else 0

        val totalHeight = (outerPad * 2 +
            (if (isSettled) 118 else 20) +
            50 + // Digital receipt eyebrow
            42 + // Restaurant name
            addrLines.size * 28 +
            36 + // GSTIN / FSSAI
            34 + // dashed divider
            74 + // INVOICE/DATE + TABLE/GUEST
            34 + // dashed divider
            42 + // ITEM / AMOUNT header
            itemsHeight +
            28 + // dashed divider
            totalsRows * 36 +
            74 + // Grand Final Total
            46 + settlementLines.size * 28 + 34 +
            qrHeight +
            32).toInt()

        val bitmap = Bitmap.createBitmap(width, totalHeight, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)

        // Background
        canvas.drawColor(android.graphics.Color.parseColor("#FAF8F4"))
        val cardFill = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            style = android.graphics.Paint.Style.FILL
        }
        val cardStroke = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#E5E0D9")
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = 2.5f
        }
        val cardRect = android.graphics.RectF(cardLeft, outerPad, cardRight, totalHeight - outerPad)
        canvas.drawRoundRect(cardRect, 26f, 26f, cardFill)
        canvas.drawRoundRect(cardRect, 26f, 26f, cardStroke)

        val dashPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#E2DDD5")
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = 2f
            pathEffect = android.graphics.DashPathEffect(floatArrayOf(6f, 6f), 0f)
        }
        fun drawDashed(yPos: Float) {
            val path = android.graphics.Path().apply {
                moveTo(contentLeft, yPos)
                lineTo(contentRight, yPos)
            }
            canvas.drawPath(path, dashPaint)
        }

        var y = outerPad + 28f

        // Green Verified Banner
        if (isSettled) {
            val bannerH = 92f
            val bannerRect = android.graphics.RectF(contentLeft, y, contentRight, y + bannerH)
            canvas.drawRoundRect(bannerRect, 16f, 16f, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.parseColor("#ECFDF5")
            })
            canvas.drawRoundRect(bannerRect, 16f, 16f, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.parseColor("#A7F3D0")
                style = android.graphics.Paint.Style.STROKE
                strokeWidth = 2f
            })
            val checkPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.parseColor("#059669")
                style = android.graphics.Paint.Style.STROKE
                strokeWidth = 3f
            }
            val cx = contentLeft + 42f
            val cy = y + bannerH / 2f
            canvas.drawCircle(cx, cy, 18f, checkPaint)
            canvas.drawLine(cx - 7f, cy + 1f, cx - 2f, cy + 6f, checkPaint)
            canvas.drawLine(cx - 2f, cy + 6f, cx + 8f, cy - 5f, checkPaint)

            val titleP = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.parseColor("#065F46")
                textSize = 23f
                typeface = android.graphics.Typeface.DEFAULT_BOLD
            }
            canvas.drawText("Verified Settled Check", contentLeft + 76f, y + 40f, titleP)
            val subP = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.parseColor("#047857")
                textSize = 16.5f
            }
            canvas.drawText("Authentic payment settlement confirmed on Spiral Dine servers.", contentLeft + 76f, y + 66f, subP)
            y += bannerH + 28f
        }

        // Digital Verification eyebrow
        val eyebrowP = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#C9533B")
            textSize = 16f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            textAlign = android.graphics.Paint.Align.CENTER
        }
        canvas.drawText("DIGITAL RECEIPT VERIFICATION", width / 2f, y + 14f, eyebrowP)
        y += 42f

        // Restaurant Name
        val nameP = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#18201D")
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
            textSize = 29f
            textAlign = android.graphics.Paint.Align.CENTER
        }
        canvas.drawText(restaurantName.uppercase(Locale.ROOT), width / 2f, y + 12f, nameP)
        y += 38f

        // Address
        val addrP = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#52606D")
            typeface = android.graphics.Typeface.MONOSPACE
            textSize = 18.5f
            textAlign = android.graphics.Paint.Align.CENTER
        }
        addrLines.forEach { ln ->
            canvas.drawText(ln, width / 2f, y + 10f, addrP)
            y += 28f
        }

        // GSTIN / FSSAI
        val regP = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#52606D")
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
            textSize = 16.5f
            textAlign = android.graphics.Paint.Align.CENTER
        }
        canvas.drawText("GSTIN: $gstNumber  •  FSSAI: $fssaiNumber", width / 2f, y + 10f, regP)
        y += 32f

        drawDashed(y)
        y += 28f

        // Metadata
        val metaLabelP = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#6B726E")
            typeface = android.graphics.Typeface.MONOSPACE
            textSize = 18.5f
        }
        val metaValP = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#18201D")
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
            textSize = 18.5f
        }
        val metaRedP = android.graphics.Paint(metaValP).apply {
            color = android.graphics.Color.parseColor("#C9533B")
        }

        canvas.drawText("INVOICE: ", contentLeft, y + 10f, metaLabelP)
        canvas.drawText(invoiceNo, contentLeft + metaLabelP.measureText("INVOICE: "), y + 10f, metaValP)
        val dateValW = metaValP.measureText(dateLabel)
        metaValP.textAlign = android.graphics.Paint.Align.RIGHT
        canvas.drawText(dateLabel, contentRight, y + 10f, metaValP)
        metaLabelP.textAlign = android.graphics.Paint.Align.RIGHT
        canvas.drawText("DATE: ", contentRight - dateValW - 4f, y + 10f, metaLabelP)
        y += 34f

        metaLabelP.textAlign = android.graphics.Paint.Align.LEFT
        metaValP.textAlign = android.graphics.Paint.Align.LEFT
        canvas.drawText("TABLE: ", contentLeft, y + 10f, metaLabelP)
        canvas.drawText(tableLabel, contentLeft + metaLabelP.measureText("TABLE: "), y + 10f, metaRedP)
        val guestName = order.customerName.ifBlank { "Guest" }
        val guestValW = metaValP.measureText(guestName)
        metaValP.textAlign = android.graphics.Paint.Align.RIGHT
        canvas.drawText(guestName, contentRight, y + 10f, metaValP)
        metaLabelP.textAlign = android.graphics.Paint.Align.RIGHT
        canvas.drawText("GUEST: ", contentRight - guestValW - 4f, y + 10f, metaLabelP)
        y += 32f

        drawDashed(y)
        y += 28f

        // ITEM / AMOUNT Header
        val hdrP = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#6B726E")
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
            textSize = 16f
        }
        canvas.drawText("ITEM", contentLeft, y + 10f, hdrP)
        hdrP.textAlign = android.graphics.Paint.Align.RIGHT
        canvas.drawText("AMOUNT", contentRight, y + 10f, hdrP)
        y += 26f
        drawDashed(y)
        y += 24f

        // Item Rows
        val itemP = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#18201D")
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            textSize = 21f
        }
        val amtP = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#18201D")
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
            textSize = 21f
            textAlign = android.graphics.Paint.Align.RIGHT
        }
        wrappedItems.forEach { (lines, amt, _) ->
            lines.forEachIndexed { idx, ln ->
                canvas.drawText(ln, contentLeft, y + 12f + idx * 28f, itemP)
            }
            canvas.drawText(amt, contentRight, y + 12f, amtP)
            y += lines.size * 30 + 16
        }

        drawDashed(y)
        y += 26f

        val sumLblP = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#52606D")
            typeface = android.graphics.Typeface.MONOSPACE
            textSize = 20f
        }
        val sumValP = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#18201D")
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
            textSize = 20f
            textAlign = android.graphics.Paint.Align.RIGHT
        }
        fun drawSumRow(label: String, value: String) {
            canvas.drawText(label, contentLeft, y + 10f, sumLblP)
            canvas.drawText(value, contentRight, y + 10f, sumValP)
            y += 35f
        }
        drawSumRow("Subtotal:", RevenueCalculator.formatPaise(displaySubtotal))
        if (order.discount > 0.0) drawSumRow("Discount:", "-${RevenueCalculator.formatPaise(order.discount)}")
        drawSumRow("Taxes (CGST+SGST):", RevenueCalculator.formatPaise(order.tax))
        if (order.serviceCharge > 0.0) drawSumRow("Service Charge:", RevenueCalculator.formatPaise(order.serviceCharge))

        y += 6f
        canvas.drawLine(contentLeft, y, contentRight, y, android.graphics.Paint().apply {
            color = android.graphics.Color.parseColor("#E5E0D9")
            strokeWidth = 2f
        })
        y += 32f

        // Grand Final Total
        val gLblP = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#18201D")
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
            textSize = 26f
        }
        val gValP = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#16845B")
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
            textSize = 31f
            textAlign = android.graphics.Paint.Align.RIGHT
        }
        canvas.drawText("Grand Final Total:", contentLeft, y + 12f, gLblP)
        canvas.drawText(RevenueCalculator.formatPaise(displayTotal), contentRight, y + 12f, gValP)
        y += 44f

        // Settlement Info Box
        val boxH = 44f + settlementLines.size * 28f
        val sRect = android.graphics.RectF(contentLeft, y, contentRight, y + boxH)
        canvas.drawRoundRect(sRect, 14f, 14f, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#FAF8F4")
        })
        canvas.drawRoundRect(sRect, 14f, 14f, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#E5E0D9")
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = 2f
        })
        canvas.drawText("SETTLEMENT INFO", contentLeft + 18f, y + 26f, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#6B726E")
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
            textSize = 15.5f
        })
        val sValP = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#18201D")
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
            textSize = 20f
        }
        settlementLines.forEachIndexed { idx, ln ->
            canvas.drawText(ln, contentLeft + 18f, y + 54f + idx * 26f, sValP)
        }
        y += boxH + 26f

        if (qrBitmap != null) {
            val qrSize = 136f
            val qrLeft = (width - qrSize) / 2f
            val qrBgRect = android.graphics.RectF(qrLeft - 8f, y - 4f, qrLeft + qrSize + 8f, y + qrSize + 12f)
            canvas.drawRoundRect(qrBgRect, 12f, 12f, cardStroke)
            canvas.drawBitmap(qrBitmap, null, android.graphics.RectF(qrLeft, y + 4f, qrLeft + qrSize, y + qrSize + 4f), null)
            y += qrSize + 32f
            canvas.drawText("SCAN TO VERIFY SETTLED CHECK", width / 2f, y, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.parseColor("#52606D")
                typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
                textSize = 14f
                textAlign = android.graphics.Paint.Align.CENTER
            })
        }

        val receiptsDir = File(context.cacheDir, "receipts").apply { mkdirs() }
        val safeName = invoiceNo.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val outFile = File(receiptsDir, "receipt_$safeName.png")
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }

        val uri = androidx.core.content.FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            outFile
        )

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, fallbackText)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = android.content.ClipData.newRawUri("Receipt", uri)
            setPackage("com.whatsapp")
        }

        try {
            context.startActivity(shareIntent)
        } catch (_: Exception) {
            try {
                shareIntent.setPackage("com.whatsapp.w4b")
                context.startActivity(shareIntent)
            } catch (_: Exception) {
                shareIntent.setPackage(null)
                context.startActivity(Intent.createChooser(shareIntent, "Share Receipt via WhatsApp"))
            }
        }
    } catch (_: Exception) {
        val textIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, fallbackText)
        }
        context.startActivity(Intent.createChooser(textIntent, "Share Receipt"))
    }
}
