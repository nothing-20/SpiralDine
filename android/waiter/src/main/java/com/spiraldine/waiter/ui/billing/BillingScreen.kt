package com.spiraldine.waiter.ui.billing

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Hotel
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.waiter.data.model.PaymentMethod
import com.spiraldine.waiter.data.model.WaiterTable
import com.spiraldine.waiter.data.model.WaiterUserProfile
import com.spiraldine.waiter.ui.theme.BackgroundLight
import com.spiraldine.waiter.ui.theme.BorderLight
import com.spiraldine.waiter.ui.theme.ErrorRed
import com.spiraldine.waiter.ui.theme.TextMuted
import com.spiraldine.waiter.ui.theme.TextPrimary
import com.spiraldine.waiter.ui.theme.TextSecondary
import com.spiraldine.waiter.ui.theme.WaiterNavy
import com.spiraldine.waiter.ui.theme.WaiterTeal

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

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Billing & Settlement — Table ${table.tableNumber}",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = "${profile.restaurantName ?: "SpiralDine"} • ${profile.displayName ?: "Waiter"}",
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.8f)
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBackToFloorPlan) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onLockNow) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Lock",
                            tint = Color.White
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = WaiterNavy)
            )
        },
        containerColor = BackgroundLight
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

                        // Split Controls Card
                        if (!bill.alreadySettled) {
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = "Split Bill Options",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Spacer(modifier = Modifier.height(8.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { viewModel.selectCover(null) },
                                    modifier = Modifier.weight(1f),
                                    colors = if (state.selectedCoverId == null) ButtonDefaults.outlinedButtonColors(containerColor = Color(0xFFEFF6FF)) else ButtonDefaults.outlinedButtonColors()
                                ) {
                                    Text("Single Bill", fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    onClick = { viewModel.splitBillEqual(2) },
                                    modifier = Modifier.weight(1f),
                                    colors = if (bill.isSplit && bill.splits.size == 2) ButtonDefaults.outlinedButtonColors(containerColor = Color(0xFFEFF6FF)) else ButtonDefaults.outlinedButtonColors()
                                ) {
                                    Text("Split 2", fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    onClick = { viewModel.splitBillEqual(3) },
                                    modifier = Modifier.weight(1f),
                                    colors = if (bill.isSplit && bill.splits.size == 3) ButtonDefaults.outlinedButtonColors(containerColor = Color(0xFFEFF6FF)) else ButtonDefaults.outlinedButtonColors()
                                ) {
                                    Text("Split 3", fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    onClick = { viewModel.splitBillEqual(4) },
                                    modifier = Modifier.weight(1f),
                                    colors = if (bill.isSplit && bill.splits.size == 4) ButtonDefaults.outlinedButtonColors(containerColor = Color(0xFFEFF6FF)) else ButtonDefaults.outlinedButtonColors()
                                ) {
                                    Text("Split 4", fontSize = 12.sp)
                                }
                            }

                            // Show Cover selector if split is active
                            if (bill.splits.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "Select Cover to Pay:",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = TextSecondary
                                )
                                Spacer(modifier = Modifier.height(6.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    bill.splits.forEach { cov ->
                                        val isSelected = cov.coverId == state.selectedCoverId
                                        Card(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable { viewModel.selectCover(cov.coverId) },
                                            colors = CardDefaults.cardColors(
                                                containerColor = if (isSelected) Color(0xFFEFF6FF) else Color.White
                                            ),
                                            shape = RoundedCornerShape(8.dp),
                                            border = if (isSelected) androidx.compose.foundation.BorderStroke(1.5.dp, WaiterNavy) else androidx.compose.foundation.BorderStroke(1.dp, BorderLight)
                                        ) {
                                            Column(modifier = Modifier.padding(8.dp)) {
                                                Text(cov.coverName, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = TextPrimary)
                                                Text(
                                                    formatMoney(symbol, cov.allocatedAmountCents),
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = WaiterNavy
                                                )
                                                Text(
                                                    text = if (cov.isPaid) "PAID" else "UNPAID",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (cov.isPaid) Color(0xFF059669) else ErrorRed
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Payment Methods Card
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
                                PaymentMethodCard(
                                    icon = Icons.Default.Hotel,
                                    label = "Room",
                                    isSelected = state.activePaymentMethod == PaymentMethod.ROOM_CHARGE,
                                    onClick = { viewModel.selectPaymentMethod(PaymentMethod.ROOM_CHARGE) },
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            // Method-specific Inputs Card
                            Spacer(modifier = Modifier.height(12.dp))
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = Color.White),
                                shape = RoundedCornerShape(12.dp),
                                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Text(
                                        text = "Payable Amount: ${formatMoney(symbol, state.payableAmountCents)}",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = TextPrimary
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))

                                    when (state.activePaymentMethod) {
                                        PaymentMethod.CASH -> {
                                            OutlinedTextField(
                                                value = state.cashTenderedInput,
                                                onValueChange = { viewModel.setCashTendered(it) },
                                                label = { Text("Cash Tendered ($symbol)") },
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                modifier = Modifier.fillMaxWidth(),
                                                singleLine = true
                                            )
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text("Change Due:", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                                                Text(
                                                    text = formatMoney(symbol, state.changeDueCents),
                                                    fontSize = 16.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (state.isCashTenderSufficient) Color(0xFF059669) else ErrorRed
                                                )
                                            }
                                        }

                                        PaymentMethod.UPI -> {
                                            OutlinedTextField(
                                                value = state.upiRefInput,
                                                onValueChange = { viewModel.setUpiRef(it) },
                                                label = { Text("UPI Reference / UTR Number") },
                                                modifier = Modifier.fillMaxWidth(),
                                                singleLine = true
                                            )
                                        }

                                        PaymentMethod.CARD -> {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                OutlinedTextField(
                                                    value = state.cardRefInput,
                                                    onValueChange = { viewModel.setCardDetails(it, state.cardLast4Input) },
                                                    label = { Text("Terminal Auth Ref") },
                                                    modifier = Modifier.weight(1f),
                                                    singleLine = true
                                                )
                                                OutlinedTextField(
                                                    value = state.cardLast4Input,
                                                    onValueChange = { viewModel.setCardDetails(state.cardRefInput, it.take(4)) },
                                                    label = { Text("Last 4 Digits") },
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                    modifier = Modifier.weight(0.6f),
                                                    singleLine = true
                                                )
                                            }
                                        }

                                        PaymentMethod.ROOM_CHARGE -> {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                OutlinedTextField(
                                                    value = state.roomNumberInput,
                                                    onValueChange = { viewModel.setRoomDetails(it, state.guestNameInput) },
                                                    label = { Text("Room Number *") },
                                                    modifier = Modifier.weight(0.7f),
                                                    singleLine = true
                                                )
                                                OutlinedTextField(
                                                    value = state.guestNameInput,
                                                    onValueChange = { viewModel.setRoomDetails(state.roomNumberInput, it) },
                                                    label = { Text("Guest Name") },
                                                    modifier = Modifier.weight(1f),
                                                    singleLine = true
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Settle Button
                            Spacer(modifier = Modifier.height(20.dp))
                            Button(
                                onClick = { showConfirmDialog = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp),
                                enabled = !state.isSubmitting && state.payableAmountCents > 0 && state.isCashTenderSufficient,
                                colors = ButtonDefaults.buttonColors(containerColor = WaiterNavy),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                if (state.isSubmitting) {
                                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Processing Settlement...")
                                } else {
                                    Text(
                                        text = "Settle ${formatMoney(symbol, state.payableAmountCents)} via ${state.activePaymentMethod.label}",
                                        fontSize = 15.sp,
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
                                        colors = ButtonDefaults.buttonColors(containerColor = WaiterNavy)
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
                                        colors = ButtonDefaults.buttonColors(containerColor = WaiterNavy)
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
                                        colors = ButtonDefaults.buttonColors(containerColor = WaiterNavy)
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
            containerColor = if (isSelected) Color(0xFFEFF6FF) else Color.White
        ),
        shape = RoundedCornerShape(8.dp),
        border = if (isSelected) androidx.compose.foundation.BorderStroke(1.5.dp, WaiterNavy) else androidx.compose.foundation.BorderStroke(1.dp, BorderLight)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isSelected) WaiterNavy else TextMuted,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = if (isSelected) WaiterNavy else TextPrimary,
                textAlign = TextAlign.Center
            )
        }
    }
}

private fun formatMoney(symbol: String, cents: Long): String {
    val amount = cents / 100.0
    return "$symbol${String.format("%.2f", amount)}"
}
