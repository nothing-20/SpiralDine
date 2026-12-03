package com.spiraldine.waiter.ui.billing

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.waiter.data.config.FirebaseConfig
import com.spiraldine.waiter.data.model.PaymentMethod
import com.spiraldine.waiter.data.model.SplitType
import com.spiraldine.waiter.data.model.WaiterBill
import com.spiraldine.waiter.data.model.WaiterTable
import com.spiraldine.waiter.data.model.WaiterUserProfile
import com.spiraldine.waiter.ui.theme.*
import kotlinx.coroutines.tasks.await
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BillingScreen(
    profile: WaiterUserProfile,
    table: WaiterTable,
    viewModel: BillingViewModel,
    onBackToFloorPlan: () -> Unit,
    onLockNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    var showConfirmDialog by remember { mutableStateOf(false) }
    var merchantUpiVpa by remember { mutableStateOf("spiraldine@upi") }
    var merchantPayeeName by remember { mutableStateOf(profile.restaurantName ?: "Spiral Dine") }
    var copiedUpi by remember { mutableStateOf(false) }
    val clipboardManager = LocalClipboardManager.current

    LaunchedEffect(viewModel.tenantId) {
        try {
            val restDoc = FirebaseConfig.firestore.collection("restaurants")
                .document(viewModel.tenantId).get().await()
            if (restDoc.exists()) {
                val data = restDoc.data
                val paymentSettings = data?.get("paymentSettings") as? Map<*, *>
                val resolvedVpa = (data?.get("upiId")
                    ?: data?.get("upiVpa")
                    ?: paymentSettings?.get("upiId")
                    ?: paymentSettings?.get("upiVpa"))
                    ?.toString()?.trim()?.takeIf { it.isNotBlank() }
                if (resolvedVpa != null) merchantUpiVpa = resolvedVpa

                val resolvedName = (data?.get("restaurantName") ?: data?.get("name"))
                    ?.toString()?.trim()?.takeIf { it.isNotBlank() }
                if (resolvedName != null) merchantPayeeName = resolvedName
            }
        } catch (_: Exception) {}
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Billing & Settlement — Table ${table.tableNumber}",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            maxLines = 1
                        )
                        Text(
                            text = "${profile.restaurantName ?: "SpiralDine"} • ${profile.displayName ?: "Waiter"}",
                            fontSize = 12.sp,
                            color = TextSecondary,
                            maxLines = 1
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBackToFloorPlan) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = TextPrimary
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
                colors = TopAppBarDefaults.topAppBarColors(containerColor = CardWhite)
            )
        },
        containerColor = WarmCanvas
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            when (val state = uiState) {
                is BillingUiState.Loading -> {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(color = WaiterNavy)
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(state.message, color = TextSecondary, fontSize = 14.sp)
                    }
                }

                is BillingUiState.Error -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = ErrorRed, modifier = Modifier.size(48.dp))
                        Spacer(modifier = Modifier.height(16.dp))
                        Text("Billing Error", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(state.message, fontSize = 14.sp, color = TextSecondary, textAlign = TextAlign.Center)
                        Spacer(modifier = Modifier.height(24.dp))
                        Button(
                            onClick = { viewModel.loadBill() },
                            colors = ButtonDefaults.buttonColors(containerColor = WaiterNavy)
                        ) {
                            Text("Retry Bill Retrieval")
                        }
                    }
                }

                is BillingUiState.Content -> {
                    val bill = state.bill
                    val symbol = bill.currencySymbol

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp)
                    ) {
                        // Error banner if any
                        if (state.errorMessage != null) {
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 12.dp),
                                colors = CardDefaults.cardColors(containerColor = Color(0xFFFEE2E2)),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.Warning, contentDescription = null, tint = ErrorRed, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = state.errorMessage,
                                        color = ErrorRed,
                                        fontSize = 13.sp,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "Dismiss",
                                        color = ErrorRed,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.clickable { viewModel.clearError() }
                                    )
                                }
                            }
                        }

                        // Bill Overview Card
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            shape = RoundedCornerShape(12.dp),
                            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.ReceiptLong, contentDescription = null, tint = WaiterNavy)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Invoice ${bill.invoiceNumber}",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 16.sp,
                                            color = TextPrimary
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .background(
                                                if (bill.alreadySettled) Color(0xFFDEF7EC) else Color(0xFFFEF08A),
                                                RoundedCornerShape(6.dp)
                                            )
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = bill.paymentStatus.uppercase(),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (bill.alreadySettled) Color(0xFF03543F) else Color(0xFF713F12)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(12.dp))
                                HorizontalDivider(color = BorderLight)
                                Spacer(modifier = Modifier.height(12.dp))

                                // Itemized lines
                                bill.items.forEach { itm ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "${itm.count}x ${itm.name}${if (itm.variantName != null) " (${itm.variantName})" else ""}",
                                            fontSize = 13.sp,
                                            color = TextPrimary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = formatMoney(symbol, itm.totalPriceCents),
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = TextPrimary
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(12.dp))
                                HorizontalDivider(color = BorderLight)
                                Spacer(modifier = Modifier.height(12.dp))

                                FinancialRow("Subtotal", formatMoney(symbol, bill.subtotalCents))
                                if (bill.discountCents > 0) {
                                    FinancialRow("Discount", "-${formatMoney(symbol, bill.discountCents)}", isGreen = true)
                                }
                                FinancialRow("Taxes (5%)", formatMoney(symbol, bill.taxCents))
                                FinancialRow("Service Charge (5%)", formatMoney(symbol, bill.serviceChargeCents))

                                Spacer(modifier = Modifier.height(8.dp))
                                HorizontalDivider(color = BorderLight)
                                Spacer(modifier = Modifier.height(8.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Total Bill", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
                                    Text(formatMoney(symbol, bill.totalCents), fontWeight = FontWeight.Bold, fontSize = 16.sp, color = WaiterNavy)
                                }

                                if (bill.paidAmountCents > 0) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Paid So Far", fontSize = 13.sp, color = TextSecondary)
                                        Text(formatMoney(symbol, bill.paidAmountCents), fontSize = 13.sp, color = Color(0xFF059669))
                                    }
                                }

                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Outstanding Balance", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = TextPrimary)
                                    Text(
                                        text = formatMoney(symbol, bill.remainingAmountCents),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = if (bill.remainingAmountCents > 0) ErrorRed else Color(0xFF059669)
                                    )
                                }
                            }
                        }

                        // 4-Mode Split Bill Section (Single, Equal, By Item, Custom, By Seat)
                        if (!bill.alreadySettled) {
                            Spacer(modifier = Modifier.height(16.dp))
                            WaiterSplitBillSection(
                                bill = bill,
                                state = state,
                                symbol = symbol,
                                onClearSplit = { viewModel.clearSplit() },
                                onSelectCover = { viewModel.selectCover(it) },
                                onApplyEqual = { viewModel.splitBillEqual(it) },
                                onApplyByItem = { viewModel.splitBillByItem(it) },
                                onApplyCustom = { viewModel.splitBillCustom(it) },
                                onApplyBySeat = { viewModel.splitBillBySeat(it) }
                            )

                            // Payment Methods Card (3 Restaurant Payment Options: Cash, UPI/QR, Card)
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = "Select Payment Method",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Spacer(modifier = Modifier.height(8.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                PaymentMethodCard(
                                    icon = Icons.Default.Payments,
                                    label = "Cash",
                                    isSelected = state.activePaymentMethod == PaymentMethod.CASH,
                                    onClick = { viewModel.selectPaymentMethod(PaymentMethod.CASH) },
                                    modifier = Modifier.weight(1f)
                                )
                                PaymentMethodCard(
                                    icon = Icons.Default.QrCode,
                                    label = "UPI / QR",
                                    isSelected = state.activePaymentMethod == PaymentMethod.UPI,
                                    onClick = { viewModel.selectPaymentMethod(PaymentMethod.UPI) },
                                    modifier = Modifier.weight(1f)
                                )
                                PaymentMethodCard(
                                    icon = Icons.Default.CreditCard,
                                    label = "Card",
                                    isSelected = state.activePaymentMethod == PaymentMethod.CARD,
                                    onClick = { viewModel.selectPaymentMethod(PaymentMethod.CARD) },
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            // Method-specific Inputs Card
                            Spacer(modifier = Modifier.height(12.dp))
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = CardWhite),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, WarmBorder)
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Payable Amount",
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp,
                                            color = TextSecondary
                                        )
                                        Text(
                                            text = formatMoney(symbol, state.payableAmountCents),
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 18.sp,
                                            color = ForestGreen
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(12.dp))

                                    when (state.activePaymentMethod) {
                                        PaymentMethod.CASH -> {
                                            // Quick Cash Denomination Chips (Exact + common round-ups)
                                            val payableRupees = state.payableAmountCents / 100.0
                                            val quickAmountsCents = remember(state.payableAmountCents) {
                                                buildList {
                                                    add(state.payableAmountCents)
                                                    val next100 = (((payableRupees / 100.0).toInt() + 1) * 100) * 100L
                                                    if (next100 > state.payableAmountCents) add(next100)
                                                    listOf(50000L, 100000L, 200000L).forEach { cand ->
                                                        if (cand > state.payableAmountCents && cand !in this) add(cand)
                                                    }
                                                }.take(4)
                                            }

                                            Text(
                                                text = "Quick Cash Received Presets",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = TextSecondary
                                            )
                                            Spacer(modifier = Modifier.height(6.dp))
                                            @OptIn(ExperimentalLayoutApi::class)
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                quickAmountsCents.forEachIndexed { idx, amtCents ->
                                                    val label = if (idx == 0) {
                                                        "Exact (${formatMoney(symbol, amtCents)})"
                                                    } else {
                                                        "$symbol${amtCents / 100}"
                                                    }
                                                    Surface(
                                                        shape = RoundedCornerShape(10.dp),
                                                        color = CardBeige,
                                                        border = BorderStroke(1.dp, WarmBorder),
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(10.dp))
                                                            .clickable { viewModel.setQuickCashAmount(amtCents) }
                                                    ) {
                                                        Text(
                                                            text = label,
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = ForestGreen,
                                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                                        )
                                                    }
                                                }
                                            }

                                            Spacer(modifier = Modifier.height(10.dp))
                                            OutlinedTextField(
                                                value = state.cashTenderedInput,
                                                onValueChange = { viewModel.setCashTendered(it) },
                                                label = { Text("Cash Received from Diner ($symbol)") },
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                shape = RoundedCornerShape(12.dp),
                                                colors = OutlinedTextFieldDefaults.colors(
                                                    focusedContainerColor = CardBeige,
                                                    unfocusedContainerColor = CardBeige,
                                                    focusedBorderColor = ForestGreen,
                                                    unfocusedBorderColor = WarmBorder
                                                ),
                                                modifier = Modifier.fillMaxWidth(),
                                                singleLine = true
                                            )
                                            Spacer(modifier = Modifier.height(10.dp))
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = if (state.isCashTenderSufficient) SuccessGreenLight else ErrorRedLight,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = if (state.isCashTenderSufficient) "Change to Return" else "Cash Shortfall",
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (state.isCashTenderSufficient) SuccessGreenDark else ErrorRed
                                                    )
                                                    Text(
                                                        text = formatMoney(symbol, state.changeDueCents),
                                                        fontSize = 16.sp,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        color = if (state.isCashTenderSufficient) SuccessGreenDark else ErrorRed
                                                    )
                                                }
                                            }
                                        }

                                        PaymentMethod.UPI -> {
                                            val rawAmt = String.format(Locale.US, "%.2f", state.payableAmountCents / 100.0)
                                            val upiUri = remember(merchantUpiVpa, merchantPayeeName, rawAmt, bill.tableNumber) {
                                                "upi://pay?pa=${Uri.encode(merchantUpiVpa)}" +
                                                    "&pn=${Uri.encode(merchantPayeeName.take(24))}" +
                                                    "&am=${Uri.encode(rawAmt)}" +
                                                    "&cu=INR" +
                                                    "&tn=${Uri.encode("T${bill.tableNumber}")}"
                                            }

                                            // Scannable UPI QR Card
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = CardBeige,
                                                border = BorderStroke(1.dp, WarmBorder),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(14.dp),
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Text(
                                                        text = "CUSTOMER SCAN TO PAY VIA UPI",
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        letterSpacing = 0.6.sp,
                                                        color = ForestGreen
                                                    )
                                                    Surface(
                                                        shape = RoundedCornerShape(14.dp),
                                                        color = Color.White,
                                                        border = BorderStroke(1.dp, WarmBorder),
                                                        shadowElevation = 2.dp,
                                                        modifier = Modifier.size(188.dp)
                                                    ) {
                                                        UpiQrCodeView(
                                                            upiUri = upiUri,
                                                            modifier = Modifier.fillMaxSize()
                                                        )
                                                    }
                                                    Text(
                                                        text = "GPay • PhonePe • Paytm • BHIM • Any UPI App",
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = TextSecondary
                                                    )

                                                    // Merchant UPI VPA + Copy button
                                                    Surface(
                                                        shape = RoundedCornerShape(10.dp),
                                                        color = CardWhite,
                                                        border = BorderStroke(1.dp, WarmBorder),
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                                            horizontalArrangement = Arrangement.SpaceBetween,
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Column(modifier = Modifier.weight(1f)) {
                                                                Text("MERCHANT UPI ID", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = TextMuted)
                                                                Text(merchantUpiVpa, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                                            }
                                                            Surface(
                                                                shape = RoundedCornerShape(8.dp),
                                                                color = if (copiedUpi) SuccessGreenLight else CardBeige,
                                                                border = BorderStroke(1.dp, WarmBorder),
                                                                modifier = Modifier
                                                                    .clip(RoundedCornerShape(8.dp))
                                                                    .clickable {
                                                                        clipboardManager.setText(AnnotatedString(merchantUpiVpa))
                                                                        copiedUpi = true
                                                                    }
                                                            ) {
                                                                Row(
                                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                                                    verticalAlignment = Alignment.CenterVertically,
                                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                                ) {
                                                                    Icon(
                                                                        imageVector = Icons.Default.ContentCopy,
                                                                        contentDescription = "Copy UPI ID",
                                                                        tint = ForestGreen,
                                                                        modifier = Modifier.size(13.dp)
                                                                    )
                                                                    Text(
                                                                        text = if (copiedUpi) "Copied" else "Copy",
                                                                        fontSize = 11.sp,
                                                                        fontWeight = FontWeight.Bold,
                                                                        color = ForestGreen
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }

                                            Spacer(modifier = Modifier.height(10.dp))
                                            OutlinedTextField(
                                                value = state.upiRefInput,
                                                onValueChange = { viewModel.setUpiRef(it) },
                                                label = { Text("UPI Transaction / UTR Ref (Optional)") },
                                                placeholder = { Text("e.g. 432198765432") },
                                                shape = RoundedCornerShape(12.dp),
                                                colors = OutlinedTextFieldDefaults.colors(
                                                    focusedContainerColor = CardBeige,
                                                    unfocusedContainerColor = CardBeige,
                                                    focusedBorderColor = ForestGreen,
                                                    unfocusedBorderColor = WarmBorder
                                                ),
                                                modifier = Modifier.fillMaxWidth(),
                                                singleLine = true
                                            )
                                        }

                                        PaymentMethod.CARD, PaymentMethod.ROOM_CHARGE -> {
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = CardBeige,
                                                border = BorderStroke(1.dp, WarmBorder),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(12.dp),
                                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Text(
                                                        text = "POS EDC TERMINAL PAYMENT",
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        letterSpacing = 0.6.sp,
                                                        color = ForestGreen
                                                    )
                                                    Text(
                                                        text = "Tap, dip, or swipe card on POS machine for ${formatMoney(symbol, state.payableAmountCents)}, then confirm approval below.",
                                                        fontSize = 12.sp,
                                                        color = TextSecondary
                                                    )
                                                }
                                            }

                                            Spacer(modifier = Modifier.height(10.dp))
                                            Text(
                                                text = "Card Network / Type",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = TextSecondary
                                            )
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                listOf("Credit Card", "Debit Card", "Tap / NFC").forEach { cardKind ->
                                                    val selected = state.cardTypeInput == cardKind
                                                    Surface(
                                                        shape = RoundedCornerShape(10.dp),
                                                        color = if (selected) ForestGreen else CardBeige,
                                                        border = BorderStroke(1.dp, if (selected) ForestGreen else WarmBorder),
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .clip(RoundedCornerShape(10.dp))
                                                            .clickable { viewModel.setCardType(cardKind) }
                                                    ) {
                                                        Text(
                                                            text = cardKind,
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = if (selected) Color.White else TextPrimary,
                                                            textAlign = TextAlign.Center,
                                                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)
                                                        )
                                                    }
                                                }
                                            }

                                            Spacer(modifier = Modifier.height(10.dp))
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                OutlinedTextField(
                                                    value = state.cardRefInput,
                                                    onValueChange = { viewModel.setCardDetails(it, state.cardLast4Input) },
                                                    label = { Text("Auth / RRN (Optional)") },
                                                    shape = RoundedCornerShape(12.dp),
                                                    colors = OutlinedTextFieldDefaults.colors(
                                                        focusedContainerColor = CardBeige,
                                                        unfocusedContainerColor = CardBeige,
                                                        focusedBorderColor = ForestGreen,
                                                        unfocusedBorderColor = WarmBorder
                                                    ),
                                                    modifier = Modifier.weight(1f),
                                                    singleLine = true
                                                )
                                                OutlinedTextField(
                                                    value = state.cardLast4Input,
                                                    onValueChange = { viewModel.setCardDetails(state.cardRefInput, it.filter { ch -> ch.isDigit() }.take(4)) },
                                                    label = { Text("Last 4") },
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                    shape = RoundedCornerShape(12.dp),
                                                    colors = OutlinedTextFieldDefaults.colors(
                                                        focusedContainerColor = CardBeige,
                                                        unfocusedContainerColor = CardBeige,
                                                        focusedBorderColor = ForestGreen,
                                                        unfocusedBorderColor = WarmBorder
                                                    ),
                                                    modifier = Modifier.weight(0.55f),
                                                    singleLine = true
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Settle / Confirm Payment Received Button
                            Spacer(modifier = Modifier.height(18.dp))
                            val settleButtonText = when (state.activePaymentMethod) {
                                PaymentMethod.CASH -> "Cash Received — Settle ${formatMoney(symbol, state.payableAmountCents)}"
                                PaymentMethod.UPI -> "UPI Payment Received — Settle ${formatMoney(symbol, state.payableAmountCents)}"
                                PaymentMethod.CARD, PaymentMethod.ROOM_CHARGE -> "Card Payment Received — Settle ${formatMoney(symbol, state.payableAmountCents)}"
                            }
                            Button(
                                onClick = { showConfirmDialog = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp),
                                enabled = !state.isSubmitting && state.payableAmountCents > 0 && state.isCashTenderSufficient,
                                colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                if (state.isSubmitting) {
                                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Processing Settlement...", color = Color.White)
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = settleButtonText,
                                        color = Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        } else {
                            // Already Fully Settled Card
                            Spacer(modifier = Modifier.height(24.dp))
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = Color(0xFFDEF7EC)),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF059669), modifier = Modifier.size(48.dp))
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text("Bill is Fully Settled!", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Color(0xFF03543F))
                                    Text("Table status transitioned to Cleaning (Dirty).", fontSize = 13.sp, color = Color(0xFF046C4E))
                                    Spacer(modifier = Modifier.height(16.dp))
                                    Button(
                                        onClick = onBackToFloorPlan,
                                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)
                                    ) {
                                        Text("Return to Floor Plan")
                                    }
                                }
                            }
                        }

                        // Confirmation Dialog
                        if (showConfirmDialog) {
                            AlertDialog(
                                onDismissRequest = { showConfirmDialog = false },
                                containerColor = CardWhite,
                                title = { Text("Confirm Payment Settlement", fontWeight = FontWeight.Bold) },
                                text = {
                                    Column {
                                        Text("Are you sure you want to settle ${formatMoney(symbol, state.payableAmountCents)} via ${state.activePaymentMethod.label}?")
                                        if (state.activePaymentMethod == PaymentMethod.CASH && state.changeDueCents > 0) {
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Text(
                                                "Change Due to Diner: ${formatMoney(symbol, state.changeDueCents)}",
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFF059669)
                                            )
                                        }
                                    }
                                },
                                confirmButton = {
                                    Button(
                                        onClick = {
                                            showConfirmDialog = false
                                            viewModel.settlePayment()
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)
                                    ) {
                                        Text("Confirm & Settle")
                                    }
                                },
                                dismissButton = {
                                    OutlinedButton(onClick = { showConfirmDialog = false }) {
                                        Text("Cancel")
                                    }
                                }
                            )
                        }

                        // Settlement Success Dialog
                        if (state.settlementSuccess != null) {
                            val res = state.settlementSuccess
                            AlertDialog(
                                onDismissRequest = {},
                                containerColor = CardWhite,
                                icon = {
                                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF059669), modifier = Modifier.size(48.dp))
                                },
                                title = {
                                    Text(
                                        if (res.isFullySettled) "Bill Fully Settled!" else "Cover Payment Successful!",
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center
                                    )
                                },
                                text = {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text("Receipt: ${res.receiptNumber}", fontWeight = FontWeight.Medium, fontSize = 13.sp)
                                        Text("Txn Ref: ${res.transactionRef}", fontSize = 12.sp, color = TextSecondary)
                                        if (res.changeDueCents > 0) {
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Text("Change Given: ${formatMoney(symbol, res.changeDueCents)}", fontWeight = FontWeight.Bold, color = Color(0xFF059669))
                                        }
                                        if (!res.isFullySettled) {
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Text("Remaining Balance: ${formatMoney(symbol, res.remainingBalanceCents)}", fontWeight = FontWeight.SemiBold, color = ErrorRed)
                                        }
                                    }
                                },
                                confirmButton = {
                                    Button(
                                        onClick = {
                                            if (res.isFullySettled) {
                                                onBackToFloorPlan()
                                            } else {
                                                viewModel.loadBill()
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)
                                    ) {
                                        Text(if (res.isFullySettled) "Return to Floor Plan" else "Next Payment")
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FinancialRow(label: String, value: String, isGreen: Boolean = false) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontSize = 13.sp, color = TextSecondary)
        Text(value, fontSize = 13.sp, color = if (isGreen) Color(0xFF059669) else TextPrimary, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun PaymentMethodCard(
    icon: ImageVector,
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) SuccessGreenLight else CardWhite
        ),
        shape = RoundedCornerShape(12.dp),
        border = if (isSelected) BorderStroke(1.5.dp, ForestGreen) else BorderStroke(1.dp, WarmBorder)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isSelected) ForestGreen else TextMuted,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = if (isSelected) ForestGreen else TextPrimary,
                textAlign = TextAlign.Center
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WaiterSplitBillSection(
    bill: WaiterBill,
    state: BillingUiState.Content,
    symbol: String,
    onClearSplit: () -> Unit,
    onSelectCover: (String?) -> Unit,
    onApplyEqual: (Int) -> Unit,
    onApplyByItem: (Map<String, List<String>>) -> Unit,
    onApplyCustom: (List<Long>) -> Unit,
    onApplyBySeat: (Map<String, Int>) -> Unit
) {
    val hasPaidCover = bill.splits.any { it.isPaid }
    val canEditSplit = !hasPaidCover && !bill.alreadySettled
    var activeEditor by remember(bill.billId) { mutableStateOf<SplitType?>(null) }

    // Equal split state
    var equalCount by remember(bill.billId) { mutableStateOf(state.equalCoversCount.coerceIn(2, 6)) }

    // By-Item split state
    var itemGuestCount by remember(bill.billId) { mutableStateOf(2) }
    var itemGuestAssignments by remember(bill.billId, bill.items) {
        mutableStateOf(
            bill.items.mapIndexed { idx, item -> item.orderItemId to (idx % 2) }.toMap()
        )
    }

    // Custom split state (string rupees per share)
    val totalCents = bill.totalCents
    var customInputs by remember(bill.billId, totalCents) {
        val half = totalCents / 2L
        val other = totalCents - half
        mutableStateOf(
            listOf(
                String.format(Locale.US, "%.2f", half / 100.0),
                String.format(Locale.US, "%.2f", other / 100.0)
            )
        )
    }
    val customCentsList = customInputs.map { ((it.toDoubleOrNull() ?: 0.0) * 100.0).toLong().coerceAtLeast(0L) }
    val customRemaining = totalCents - customCentsList.sum()

    // Seat-wise split state
    var seatAssignments by remember(bill.billId, bill.items) {
        mutableStateOf(
            bill.items.mapIndexed { idx, item ->
                item.orderItemId to (item.seatNumber ?: ((idx % 2) + 1))
            }.toMap()
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = CardWhite),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, WarmBorder)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Split Bill Options",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                if (bill.isSplit) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = CardBeige,
                        border = BorderStroke(1.dp, WarmBorder)
                    ) {
                        Text(
                            text = when (bill.splitType) {
                                "BY_ITEM" -> "Item-wise"
                                "CUSTOM_AMOUNT" -> "Custom"
                                "BY_SEAT" -> "Seat-wise"
                                else -> "Equal"
                            },
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = ForestGreen,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            if (canEditSplit) {
                Spacer(modifier = Modifier.height(10.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val chipColors: (Boolean) -> Color = { active -> if (active) ForestGreen else CardBeige }
                    val chipText: (Boolean) -> Color = { active -> if (active) Color.White else TextPrimary }

                    @Composable
                    fun SplitModeChip(label: String, active: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = chipColors(active),
                            border = BorderStroke(1.dp, if (active) ForestGreen else WarmBorder),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(enabled = enabled && !state.isSplitting, onClick = onClick)
                        ) {
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (enabled) chipText(active) else TextMuted,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }

                    SplitModeChip(
                        label = "Single",
                        active = !bill.isSplit && activeEditor == null,
                        onClick = {
                            activeEditor = null
                            onClearSplit()
                        }
                    )
                    SplitModeChip(
                        label = "Equal",
                        active = activeEditor == SplitType.EQUAL || (bill.isSplit && bill.splitType == "EQUAL" && activeEditor == null),
                        onClick = { activeEditor = if (activeEditor == SplitType.EQUAL) null else SplitType.EQUAL }
                    )
                    SplitModeChip(
                        label = "By Item",
                        active = activeEditor == SplitType.BY_ITEM || (bill.isSplit && bill.splitType == "BY_ITEM" && activeEditor == null),
                        enabled = bill.items.size >= 2,
                        onClick = { activeEditor = if (activeEditor == SplitType.BY_ITEM) null else SplitType.BY_ITEM }
                    )
                    SplitModeChip(
                        label = "Custom",
                        active = activeEditor == SplitType.CUSTOM_AMOUNT || (bill.isSplit && bill.splitType == "CUSTOM_AMOUNT" && activeEditor == null),
                        onClick = { activeEditor = if (activeEditor == SplitType.CUSTOM_AMOUNT) null else SplitType.CUSTOM_AMOUNT }
                    )
                    SplitModeChip(
                        label = "By Seat",
                        active = activeEditor == SplitType.BY_SEAT || (bill.isSplit && bill.splitType == "BY_SEAT" && activeEditor == null),
                        enabled = bill.items.size >= 2,
                        onClick = { activeEditor = if (activeEditor == SplitType.BY_SEAT) null else SplitType.BY_SEAT }
                    )
                }
            }

            // Equal Split Setup
            if (activeEditor == SplitType.EQUAL && canEditSplit) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = CardBeige,
                    border = BorderStroke(1.dp, WarmBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Divide Equally Among Guests", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(2, 3, 4, 5, 6).forEach { n ->
                                val selected = equalCount == n
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (selected) ForestGreen else CardWhite,
                                    border = BorderStroke(1.dp, if (selected) ForestGreen else WarmBorder),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { equalCount = n }
                                ) {
                                    Text(
                                        text = "$n Guests",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected) Color.White else TextPrimary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = "Share: ${formatMoney(symbol, totalCents / equalCount)} × $equalCount",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = ForestGreen
                        )
                        Button(
                            onClick = {
                                onApplyEqual(equalCount)
                                activeEditor = null
                            },
                            enabled = !state.isSplitting,
                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Apply Equal Split ($equalCount Guests)", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }

            // Item-wise Split Setup
            if (activeEditor == SplitType.BY_ITEM && canEditSplit) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = CardBeige,
                    border = BorderStroke(1.dp, WarmBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Assign Dishes to Guests", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                listOf(2, 3, 4).forEach { n ->
                                    val selected = itemGuestCount == n
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (selected) ForestGreen else CardWhite,
                                        border = BorderStroke(1.dp, if (selected) ForestGreen else WarmBorder),
                                        modifier = Modifier.clickable { itemGuestCount = n }
                                    ) {
                                        Text(
                                            text = "${n}G",
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (selected) Color.White else TextPrimary,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                        }

                        bill.items.forEach { item ->
                            val assigned = (itemGuestAssignments[item.orderItemId] ?: 0).coerceAtMost(itemGuestCount - 1)
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = CardWhite,
                                border = BorderStroke(1.dp, WarmBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${item.name} ×${item.count}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                        Text(formatMoney(symbol, item.totalPriceCents), fontSize = 11.sp, color = TextSecondary)
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        for (g in 0 until itemGuestCount) {
                                            val sel = assigned == g
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = if (sel) ForestGreen else CardBeige,
                                                border = BorderStroke(1.dp, if (sel) ForestGreen else WarmBorder),
                                                modifier = Modifier.clickable {
                                                    itemGuestAssignments = itemGuestAssignments + (item.orderItemId to g)
                                                }
                                            ) {
                                                Text(
                                                    text = "G${g + 1}",
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (sel) Color.White else TextPrimary,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        val groupedAssignments = remember(itemGuestAssignments, itemGuestCount, bill.items) {
                            val map = linkedMapOf<String, MutableList<String>>()
                            bill.items.forEach { itm ->
                                val g = (itemGuestAssignments[itm.orderItemId] ?: 0).coerceAtMost(itemGuestCount - 1)
                                map.getOrPut("COVER-${bill.billId}-${g + 1}") { mutableListOf() }.add(itm.orderItemId)
                            }
                            map
                        }

                        Button(
                            onClick = {
                                onApplyByItem(groupedAssignments)
                                activeEditor = null
                            },
                            enabled = !state.isSplitting && groupedAssignments.size >= 2,
                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (groupedAssignments.size < 2) "Assign to at least 2 guests" else "Apply Item-wise Split",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            // Custom Amount Split Setup
            if (activeEditor == SplitType.CUSTOM_AMOUNT && canEditSplit) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = CardBeige,
                    border = BorderStroke(1.dp, WarmBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Custom Guest Amounts", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (customInputs.size > 2) {
                                    Text(
                                        text = "− Remove",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = ErrorRed,
                                        modifier = Modifier.clickable { customInputs = customInputs.dropLast(1) }
                                    )
                                }
                                if (customInputs.size < 6) {
                                    Text(
                                        text = "+ Add",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = ForestGreen,
                                        modifier = Modifier.clickable { customInputs = customInputs + "0.00" }
                                    )
                                }
                            }
                        }

                        customInputs.forEachIndexed { idx, value ->
                            OutlinedTextField(
                                value = value,
                                onValueChange = { newVal ->
                                    customInputs = customInputs.toMutableList().apply { this[idx] = newVal }
                                },
                                label = { Text("Guest ${idx + 1} ($symbol)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                shape = RoundedCornerShape(10.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = CardWhite,
                                    unfocusedContainerColor = CardWhite,
                                    focusedBorderColor = ForestGreen,
                                    unfocusedBorderColor = WarmBorder
                                ),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = when {
                                    customRemaining == 0L -> "✓ Balanced cleanly"
                                    customRemaining > 0L -> "Remaining: ${formatMoney(symbol, customRemaining)}"
                                    else -> "Over by: ${formatMoney(symbol, -customRemaining)}"
                                },
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (customRemaining == 0L) SuccessGreenDark else ErrorRed
                            )
                            if (customRemaining != 0L) {
                                Text(
                                    text = "Auto-balance last",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ForestGreen,
                                    modifier = Modifier.clickable {
                                        val lastIdx = customInputs.lastIndex
                                        val adjusted = (customCentsList[lastIdx] + customRemaining).coerceAtLeast(0L)
                                        customInputs = customInputs.toMutableList().apply {
                                            this[lastIdx] = String.format(Locale.US, "%.2f", adjusted / 100.0)
                                        }
                                    }
                                )
                            }
                        }

                        Button(
                            onClick = {
                                onApplyCustom(customCentsList)
                                activeEditor = null
                            },
                            enabled = !state.isSplitting && customRemaining == 0L && customCentsList.all { it > 0L },
                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Apply Custom Amount Split", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }

            // Seat-wise Split Setup
            if (activeEditor == SplitType.BY_SEAT && canEditSplit) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = CardBeige,
                    border = BorderStroke(1.dp, WarmBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Map Ordered Dishes to Diner Seats", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                        bill.items.forEach { item ->
                            val currentSeat = seatAssignments[item.orderItemId] ?: 1
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = CardWhite,
                                border = BorderStroke(1.dp, WarmBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${item.name} ×${item.count}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                        Text(formatMoney(symbol, item.totalPriceCents), fontSize = 11.sp, color = TextSecondary)
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        listOf(1, 2, 3, 4).forEach { seatNum ->
                                            val sel = currentSeat == seatNum
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = if (sel) ForestGreen else CardBeige,
                                                border = BorderStroke(1.dp, if (sel) ForestGreen else WarmBorder),
                                                modifier = Modifier.clickable {
                                                    seatAssignments = seatAssignments + (item.orderItemId to seatNum)
                                                }
                                            ) {
                                                Text(
                                                    text = "S$seatNum",
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (sel) Color.White else TextPrimary,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        val distinctSeats = seatAssignments.values.toSet().size
                        Button(
                            onClick = {
                                onApplyBySeat(seatAssignments)
                                activeEditor = null
                            },
                            enabled = !state.isSplitting && distinctSeats >= 2,
                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (distinctSeats < 2) "Select at least 2 distinct seats" else "Apply Seat-wise Split ($distinctSeats Seats)",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            // Cover / Seat Shares Selector when Split is active
            if (bill.splits.isNotEmpty()) {
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "Select Share / Seat to Settle:",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(8.dp))

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    maxItemsInEachRow = 2
                ) {
                    bill.splits.forEach { cov ->
                        val isSelected = cov.coverId == state.selectedCoverId
                        Card(
                            modifier = Modifier
                                .weight(1f)
                                .clickable(enabled = !cov.isPaid) { onSelectCover(cov.coverId) },
                            colors = CardDefaults.cardColors(
                                containerColor = when {
                                    cov.isPaid -> SuccessGreenLight.copy(alpha = 0.65f)
                                    isSelected -> SuccessGreenLight
                                    else -> CardBeige
                                }
                            ),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected || cov.isPaid) ForestGreen else WarmBorder
                            )
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(cov.coverName, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = TextPrimary)
                                    Text(
                                        text = if (cov.isPaid) "PAID" else "UNPAID",
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (cov.isPaid) SuccessGreenDark else ErrorRed
                                    )
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = formatMoney(symbol, cov.allocatedAmountCents),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = ForestGreen
                                )
                                if (cov.items.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = cov.items.joinToString(", ") { "${it.name}×${it.count}" },
                                        fontSize = 10.sp,
                                        color = TextSecondary,
                                        maxLines = 2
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

private fun formatMoney(symbol: String, cents: Long): String {
    val amount = cents / 100.0
    return "$symbol${String.format("%.2f", amount)}"
}
