package com.spiralworld.spiraldine.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiralworld.spiraldine.data.model.BillRecord
import com.spiralworld.spiraldine.data.model.CustomerCoverSplit
import com.spiralworld.spiraldine.data.model.CustomerCoverSplitItem
import com.spiralworld.spiraldine.data.model.OrderItemRecord
import com.spiralworld.spiraldine.data.model.OrderRecord
import com.spiralworld.spiraldine.data.model.ServiceRequestRecord
import com.spiralworld.spiraldine.data.repository.CurrencyFormatter
import com.spiralworld.spiraldine.data.repository.OrderRepository
import com.spiralworld.spiraldine.theme.*
import com.spiralworld.spiraldine.ui.util.UserFriendlyError
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToLong

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CanonicalBillModal(
    isOpen: Boolean,
    onClose: () -> Unit,
    order: OrderRecord,
    orderRepository: OrderRepository? = null,
    restaurantName: String = "",
    onPayOnline: (OrderRecord) -> Unit = {},
    onPayCoverOnline: ((String, Long) -> Unit)? = null
) {
    if (!isOpen) return

    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val coroutineScope = rememberCoroutineScope()

    // Real-time bill stream
    val billState by androidx.compose.runtime.remember(orderRepository, order.tenantId, order.orderId) {
        orderRepository?.streamCanonicalBill(order.tenantId, order.orderId) ?: kotlinx.coroutines.flow.flowOf(null)
    }.collectAsState(initial = null)

    // Real-time cash request stream
    val cashRequest by androidx.compose.runtime.remember(orderRepository, order.tenantId, order.orderId) {
        orderRepository?.streamCashRequest(order.tenantId, order.orderId) ?: kotlinx.coroutines.flow.flowOf(null)
    }.collectAsState(initial = null)

    // Tab state: 0 = Bill Breakdown, 1 = UPI Payment, 2 = Cash
    var selectedTab by remember { mutableIntStateOf(0) }
    var isSubmittingCash by remember { mutableStateOf(false) }
    var actionMessage by remember { mutableStateOf<String?>(null) }
    var copiedVpa by remember { mutableStateOf(false) }
    var selectedCoverId by remember(order.orderId) { mutableStateOf<String?>(null) }
    var localSplitsOverride by remember(order.orderId) { mutableStateOf<List<CustomerCoverSplit>?>(null) }
    var localSplitTypeOverride by remember(order.orderId) { mutableStateOf<String?>(null) }

    val effectiveBill = billState
    val isPaid = (effectiveBill?.paymentStatus?.equals("paid", ignoreCase = true) == true) ||
            order.paymentStatus.equals("paid", ignoreCase = true)

    val billTotal = effectiveBill?.total ?: order.total
    val billTotalCents = billTotal.roundToLong().coerceAtLeast(0L)
    val billSubtotal = effectiveBill?.subtotal ?: order.subtotal
    val billDiscount = effectiveBill?.discount ?: order.discount
    val billTax = effectiveBill?.tax ?: order.tax
    val billServiceCharge = effectiveBill?.serviceCharge ?: order.serviceCharge
    val billItems = if (effectiveBill != null && effectiveBill.items.isNotEmpty()) effectiveBill.items else order.items
    val billInvoice = effectiveBill?.invoiceNumber?.ifBlank { null } ?: "INV-${order.orderId.takeLast(8).uppercase()}"
    val billId = effectiveBill?.billId?.ifBlank { null } ?: "BILL-${order.orderId}"

    val activeSplits = effectiveBill?.splits?.takeIf { it.isNotEmpty() } ?: localSplitsOverride.orEmpty()
    val activeSplitType = effectiveBill?.splitType ?: localSplitTypeOverride
    val selectedCover = remember(activeSplits, selectedCoverId) {
        if (activeSplits.isEmpty()) null
        else activeSplits.firstOrNull { it.coverId == selectedCoverId && !it.isPaid }
            ?: activeSplits.firstOrNull { !it.isPaid }
    }
    val effectivePayable = (selectedCover?.allocatedAmountCents?.toDouble()) ?: billTotal

    var dynamicRestaurantName by remember(order.tenantId) { mutableStateOf("") }
    var dynamicMerchantVpa by remember(order.tenantId) { mutableStateOf("") }

    LaunchedEffect(order.tenantId) {
        if (order.tenantId.isNotBlank()) {
            try {
                val db = com.spiralworld.spiraldine.data.repository.FirebaseConfig.firestore
                val restSnap = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val primary = com.google.android.gms.tasks.Tasks.await(
                        db.collection("restaurants").document(order.tenantId).get()
                    )
                    if (primary.exists()) primary else com.google.android.gms.tasks.Tasks.await(
                        db.collection("tenants").document(order.tenantId).get()
                    )
                }
                if (restSnap.exists()) {
                    val settings = restSnap.get("settings") as? Map<*, *>
                    dynamicRestaurantName = restSnap.getString("restaurantName")
                        ?: restSnap.getString("name")
                        ?: ""
                    dynamicMerchantVpa = (restSnap.getString("upiId")
                        ?: restSnap.getString("upiVpa")
                        ?: restSnap.getString("merchantVpa")
                        ?: (settings?.get("upiId") as? String)
                        ?: (settings?.get("upiVpa") as? String)
                        ?: "").trim()
                }
            } catch (_: Exception) {}
        }
    }

    val effectiveRestaurant = restaurantName.ifBlank {
        dynamicRestaurantName.ifBlank {
            effectiveBill?.restaurantName?.ifBlank { null }
                ?: order.restaurantName.ifBlank { null }
                ?: "SpiralDine Restaurant"
        }
    }

    val merchantVpa = dynamicMerchantVpa
    val upiAmountStr = String.format(Locale.US, "%.2f", effectivePayable / 100.0)
    val upiUri = if (merchantVpa.isNotBlank()) {
        "upi://pay?pa=$merchantVpa&pn=${Uri.encode(effectiveRestaurant)}&am=$upiAmountStr&cu=INR&tn=Table%20${order.tableNumber}%20Bill"
    } else ""

    ModalBottomSheet(
        onDismissRequest = onClose,
        containerColor = SurfaceWhite,
        tonalElevation = 6.dp,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp)
                .verticalScroll(rememberScrollState())
        ) {
            // Header Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(SpiralDineOrange.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.ReceiptLong,
                            contentDescription = null,
                            tint = SpiralDineOrange,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = effectiveRestaurant,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = TextPrimary
                        )
                        Text(
                            text = "Table #${order.tableNumber} • $billId",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    }
                }

                // Payment Status Badge
                Box(
                    modifier = Modifier
                        .background(
                            if (isPaid) SuccessGreenBg else SpiralDineOrangeLight,
                            RoundedCornerShape(8.dp)
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (isPaid) "PAID & SETTLED" else "UNPAID",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (isPaid) SuccessGreen else SpiralDineOrange
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 3-Tab Selector
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(WarmBackground, RoundedCornerShape(12.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val tabTitles = listOf("Bill Breakdown", "UPI Payment", "Cash")
                tabTitles.forEachIndexed { idx, title ->
                    val isSelected = selectedTab == idx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSelected) SurfaceWhite else WarmBackground)
                            .clickable { selectedTab = idx }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = title,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                            color = if (isSelected) SpiralDineOrange else TextSecondary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Tab Content
            when (selectedTab) {
                0 -> {
                    // TAB 1: BILL BREAKDOWN
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, CardBorder, RoundedCornerShape(16.dp)),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = SurfaceWhite)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "ORDER ITEMS",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = TextSecondary,
                                letterSpacing = 1.sp
                            )

                            billItems.forEach { item ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${item.count}x ${item.name}",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = TextPrimary
                                        )
                                        Text(
                                            text = "@ ${CurrencyFormatter.formatPrice(item.pricePerUnit)} each",
                                            fontSize = 10.sp,
                                            color = TextSecondary
                                        )
                                    }
                                    Text(
                                        text = CurrencyFormatter.formatPrice(item.pricePerUnit * item.count),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(CardBorder)
                            )

                            // Financial breakdown
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Subtotal", fontSize = 12.sp, color = TextSecondary)
                                Text(CurrencyFormatter.formatPrice(billSubtotal), fontSize = 12.sp, color = TextPrimary)
                            }

                            if (billDiscount > 0) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Discount (${order.couponCode ?: "Offer"})", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = SuccessGreen)
                                    Text("-${CurrencyFormatter.formatPrice(billDiscount)}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = SuccessGreen)
                                }
                            }

                            if (billTax > 0.0) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Taxes & GST (5%)", fontSize = 12.sp, color = TextSecondary)
                                    Text(CurrencyFormatter.formatPrice(billTax), fontSize = 12.sp, color = TextPrimary)
                                }
                            }

                            if (billServiceCharge > 0.0) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Restaurant Service Fee (5%)", fontSize = 12.sp, color = TextSecondary)
                                    Text(CurrencyFormatter.formatPrice(billServiceCharge), fontSize = 12.sp, color = TextPrimary)
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(CardBorder)
                            )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text("Grand Total", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
                                        Text("Invoice: $billInvoice", fontSize = 10.sp, color = TextSecondary)
                                    }
                                    Text(
                                        text = CurrencyFormatter.formatPrice(billTotal),
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Black,
                                        color = SpiralDineOrange
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(1.dp)
                                        .background(CardBorder)
                                )

                                // Verify Invoice & Share Bill Actions
                                val verifyUrl = "https://dine.spiralworld.in/verify-invoice?tenant=${Uri.encode(order.tenantId)}&order=${Uri.encode(order.orderId)}&inv=${Uri.encode(billInvoice)}"
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            try {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(verifyUrl)))
                                            } catch (_: Exception) {
                                                clipboardManager.setText(AnnotatedString(verifyUrl))
                                                actionMessage = "Verification link copied."
                                            }
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Default.Verified, contentDescription = null, modifier = Modifier.size(14.dp), tint = SpiralDineOrange)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Verify Invoice", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            try {
                                                val shareText = "*$effectiveRestaurant — Table Bill*\nOrder: #${order.orderId}\nInvoice: $billInvoice\nTotal: ${CurrencyFormatter.formatPrice(billTotal)}\nStatus: ${if (isPaid) "Paid" else "Pending"}\n\nVerify Digital Invoice: $verifyUrl"
                                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                                    type = "text/plain"
                                                    putExtra(Intent.EXTRA_SUBJECT, "SpiralDine Bill #${order.orderId}")
                                                    putExtra(Intent.EXTRA_TEXT, shareText)
                                                }
                                                context.startActivity(Intent.createChooser(sendIntent, "Share Bill via WhatsApp or Email"))
                                            } catch (_: Exception) {
                                                actionMessage = "Unable to open share sheet."
                                            }
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(14.dp), tint = SpiralDineOrange)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Share Bill", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                    }
                                }
                            }
                    }

                    if (!isPaid && billTotalCents > 0L) {
                        Spacer(modifier = Modifier.height(12.dp))
                        CustomerSplitBillSection(
                            billId = billId,
                            billTotalCents = billTotalCents,
                            billItems = billItems,
                            activeSplits = activeSplits,
                            activeSplitType = activeSplitType,
                            selectedCoverId = selectedCover?.coverId,
                            onSelectCover = { selectedCoverId = it },
                            onApplySplit = { sType, splits ->
                                localSplitsOverride = splits
                                localSplitTypeOverride = sType
                                selectedCoverId = splits.firstOrNull { !it.isPaid }?.coverId
                                coroutineScope.launch {
                                    orderRepository?.applyBillSplit(
                                        tenantId = order.tenantId,
                                        orderId = order.orderId,
                                        splitType = sType,
                                        splits = splits,
                                        totalBillCents = billTotalCents
                                    )
                                }
                            },
                            onClearSplit = {
                                localSplitsOverride = emptyList()
                                localSplitTypeOverride = null
                                selectedCoverId = null
                                coroutineScope.launch {
                                    orderRepository?.clearBillSplit(
                                        tenantId = order.tenantId,
                                        orderId = order.orderId,
                                        totalBillCents = billTotalCents
                                    )
                                }
                            }
                        )
                    }
                }

                1 -> {
                    // TAB 2: UPI PAYMENT
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, CardBorder, RoundedCornerShape(16.dp)),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = SurfaceWhite)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = if (selectedCover != null) "Pay ${selectedCover.coverName} via UPI" else "Pay via Any UPI App",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )

                            // Amount display
                            Text(
                                text = CurrencyFormatter.formatPrice(effectivePayable),
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Black,
                                color = SpiralDineOrange
                            )

                            // UPI ID Card (configured by restaurant) or counter fallback notice
                            if (merchantVpa.isNotBlank()) {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = WarmBackground),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text("Merchant UPI ID", fontSize = 10.sp, color = TextSecondary)
                                            Text(merchantVpa, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                        }
                                        IconButton(
                                            onClick = {
                                                clipboardManager.setText(AnnotatedString(merchantVpa))
                                                copiedVpa = true
                                            },
                                            modifier = Modifier.size(40.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (copiedVpa) Icons.Default.Check else Icons.Default.ContentCopy,
                                                contentDescription = "Copy UPI ID",
                                                tint = if (copiedVpa) SuccessGreen else TextPrimary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }

                                // Launch UPI Apps Intent Button
                                Button(
                                    onClick = {
                                        try {
                                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(upiUri))
                                            context.startActivity(Intent.createChooser(intent, "Pay via UPI"))
                                        } catch (_: Exception) {
                                            clipboardManager.setText(AnnotatedString(merchantVpa))
                                            actionMessage = "UPI link copied to clipboard. Open GPay/PhonePe to pay."
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = SpiralDineOrange),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(44.dp)
                                ) {
                                    Icon(Icons.Default.PhoneAndroid, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Open UPI App (GPay / PhonePe)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Text(
                                    text = "Restaurant UPI ID is not configured for direct app transfer. Please pay online via Checkout or scan your server's table UPI QR.",
                                    fontSize = 11.sp,
                                    color = TextSecondary,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(vertical = 8.dp)
                                )
                            }

                            Text(
                                text = "After completing UPI payment, please inform your server to confirm table settlement.",
                                fontSize = 10.sp,
                                color = TextSecondary,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                2 -> {
                    // TAB 3: CASH PAYMENT
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, CardBorder, RoundedCornerShape(16.dp)),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = SurfaceWhite)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Cash Payment at Table",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )

                            Text(
                                text = if (selectedCover != null) {
                                    "${selectedCover.coverName}: ${CurrencyFormatter.formatPrice(effectivePayable)}"
                                } else {
                                    "Amount to Pay: ${CurrencyFormatter.formatPrice(effectivePayable)}"
                                },
                                fontSize = 16.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = TextPrimary
                            )

                            val isCashPending = cashRequest != null &&
                                    (cashRequest?.status?.equals("pending", ignoreCase = true) == true ||
                                            cashRequest?.status?.equals("accepted", ignoreCase = true) == true)

                            if (isPaid) {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = SuccessGreenBg),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = SuccessGreen)
                                        Column {
                                            Text("Cash Payment Confirmed", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = SuccessGreen)
                                            Text("Thank you! Your bill has been settled.", fontSize = 11.sp, color = TextSecondary)
                                        }
                                    }
                                }
                            } else if (isCashPending) {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = SpiralDineOrangeLight.copy(alpha = 0.5f)),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            color = SpiralDineOrange,
                                            modifier = Modifier.size(20.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Column {
                                            Text("Cash Payment Requested", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = SpiralDineOrange)
                                            Text("Server has been notified to collect cash at Table #${order.tableNumber}.", fontSize = 11.sp, color = TextSecondary)
                                        }
                                    }
                                }
                            } else {
                                Text(
                                    text = "Hand over cash directly to your server. Tap below to notify your server to bring your receipt.",
                                    fontSize = 11.sp,
                                    color = TextSecondary,
                                    textAlign = TextAlign.Center
                                )

                                Button(
                                    onClick = {
                                        coroutineScope.launch {
                                            isSubmittingCash = true
                                            val res = orderRepository?.requestCashPayment(
                                                tenantId = order.tenantId,
                                                orderId = order.orderId,
                                                tableNumber = order.tableNumber,
                                                tableId = order.tableId,
                                                amount = effectivePayable,
                                                customerId = order.customerId,
                                                customerName = order.customerName
                                            ) ?: Result.failure(IllegalStateException("Order repository unavailable"))
                                            isSubmittingCash = false
                                            if (res.isSuccess) {
                                                actionMessage = "Staff notified! Server will collect cash at Table #${order.tableNumber}."
                                            } else {
                                                actionMessage = UserFriendlyError.from(
                                                    res.exceptionOrNull(),
                                                    "Unable to send cash payment request right now. Please notify your server."
                                                )
                                            }
                                        }
                                    },
                                    enabled = !isSubmittingCash,
                                    colors = ButtonDefaults.buttonColors(containerColor = SpiralDineOrange),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(44.dp)
                                ) {
                                    Icon(Icons.Default.Payments, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (isSubmittingCash) "Notifying Staff..." else "Request Cash Collection",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (!actionMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = actionMessage!!,
                    fontSize = 11.sp,
                    color = SpiralDineOrange,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Footer Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onClose,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                ) {
                    Text("Close", fontWeight = FontWeight.Bold, color = TextPrimary)
                }

                if (!isPaid) {
                    Button(
                        onClick = {
                            if (selectedCover != null && onPayCoverOnline != null) {
                                onPayCoverOnline(selectedCover.coverId, selectedCover.allocatedAmountCents)
                            } else {
                                onClose()
                                onPayOnline(order)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = SpiralDineOrange),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1.5f)
                            .height(46.dp)
                    ) {
                        Icon(Icons.Default.CreditCard, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (selectedCover != null) {
                                "Pay ${selectedCover.coverName} • ${CurrencyFormatter.formatPrice(effectivePayable)}"
                            } else {
                                "Pay Online"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomerSplitBillSection(
    billId: String,
    billTotalCents: Long,
    billItems: List<OrderItemRecord>,
    activeSplits: List<CustomerCoverSplit>,
    activeSplitType: String?,
    selectedCoverId: String?,
    onSelectCover: (String) -> Unit,
    onApplySplit: (String, List<CustomerCoverSplit>) -> Unit,
    onClearSplit: () -> Unit
) {
    val hasPaidCover = activeSplits.any { it.isPaid }
    val canEdit = !hasPaidCover
    var editorMode by remember(billId) { mutableStateOf<String?>(null) }
    var equalCount by remember(billId) { mutableIntStateOf(2) }
    var itemGuestCount by remember(billId) { mutableIntStateOf(2) }

    val itemKeys = remember(billItems) {
        billItems.mapIndexed { idx, it ->
            it.orderItemId.ifBlank { "${billId}_item_$idx" } to it
        }
    }

    var itemToGuest by remember(billId, itemKeys) {
        mutableStateOf(itemKeys.mapIndexed { idx, pair -> pair.first to (idx % 2) }.toMap())
    }
    var seatByItem by remember(billId, itemKeys) {
        mutableStateOf(itemKeys.mapIndexed { idx, pair -> pair.first to (pair.second.seatNumber ?: ((idx % 2) + 1)) }.toMap())
    }
    var customInputs by remember(billId, billTotalCents) {
        val half = billTotalCents / 2L
        val other = billTotalCents - half
        mutableStateOf(
            listOf(
                String.format(Locale.US, "%.2f", half / 100.0),
                String.format(Locale.US, "%.2f", other / 100.0)
            )
        )
    }
    val customCents = customInputs.map { ((it.toDoubleOrNull() ?: 0.0) * 100.0).roundToLong().coerceAtLeast(0L) }
    val customRemaining = billTotalCents - customCents.sum()

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, CardBorder, RoundedCornerShape(16.dp)),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = WarmBackground)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("SPLIT BILL OPTIONS", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary, letterSpacing = 0.6.sp)
                if (activeSplits.isNotEmpty()) {
                    Text(
                        text = when (activeSplitType) {
                            "BY_ITEM" -> "Item-wise"
                            "CUSTOM_AMOUNT" -> "Custom"
                            "BY_SEAT" -> "Seat-wise"
                            else -> "Equal"
                        },
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = SpiralDineOrange
                    )
                }
            }

            if (canEdit) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    @Composable
                    fun ModeChip(label: String, active: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (active) SpiralDineOrange else SurfaceWhite,
                            border = BorderStroke(1.dp, if (active) SpiralDineOrange else CardBorder),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(enabled = enabled, onClick = onClick)
                        ) {
                            Text(
                                text = label,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (!enabled) TextSecondary.copy(alpha = 0.4f) else if (active) Color.White else TextPrimary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }

                    ModeChip("Single", activeSplits.isEmpty() && editorMode == null) {
                        editorMode = null
                        onClearSplit()
                    }
                    ModeChip("Equal", editorMode == "EQUAL" || (activeSplits.isNotEmpty() && activeSplitType == "EQUAL" && editorMode == null)) {
                        editorMode = if (editorMode == "EQUAL") null else "EQUAL"
                    }
                    ModeChip("By Item", editorMode == "BY_ITEM" || (activeSplits.isNotEmpty() && activeSplitType == "BY_ITEM" && editorMode == null), enabled = billItems.size >= 2) {
                        editorMode = if (editorMode == "BY_ITEM") null else "BY_ITEM"
                    }
                    ModeChip("Custom", editorMode == "CUSTOM_AMOUNT" || (activeSplits.isNotEmpty() && activeSplitType == "CUSTOM_AMOUNT" && editorMode == null)) {
                        editorMode = if (editorMode == "CUSTOM_AMOUNT") null else "CUSTOM_AMOUNT"
                    }
                    ModeChip("By Seat", editorMode == "BY_SEAT" || (activeSplits.isNotEmpty() && activeSplitType == "BY_SEAT" && editorMode == null), enabled = billItems.size >= 2) {
                        editorMode = if (editorMode == "BY_SEAT") null else "BY_SEAT"
                    }
                }
            }

            when (editorMode) {
                "EQUAL" -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(2, 3, 4, 5, 6).forEach { n ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (equalCount == n) TextPrimary else SurfaceWhite,
                                    border = BorderStroke(1.dp, CardBorder),
                                    modifier = Modifier.clickable { equalCount = n }
                                ) {
                                    Text(
                                        text = "$n Guests",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (equalCount == n) Color.White else TextPrimary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                        Button(
                            onClick = {
                                val base = billTotalCents / equalCount
                                val rem = billTotalCents % equalCount
                                val splits = (0 until equalCount).map { i ->
                                    CustomerCoverSplit(
                                        coverId = "COVER-$billId-${i + 1}",
                                        coverNumber = i + 1,
                                        coverName = "Guest ${i + 1}",
                                        allocatedAmountCents = base + if (i < rem) 1L else 0L
                                    )
                                }
                                onApplySplit("EQUAL", splits)
                                editorMode = null
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = SpiralDineOrange),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Split Equally ($equalCount × ${CurrencyFormatter.formatPrice((billTotalCents / equalCount).toDouble())})", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                "BY_ITEM" -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(2, 3, 4).forEach { n ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (itemGuestCount == n) TextPrimary else SurfaceWhite,
                                    border = BorderStroke(1.dp, CardBorder),
                                    modifier = Modifier.clickable { itemGuestCount = n }
                                ) {
                                    Text(
                                        text = "$n Guests",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (itemGuestCount == n) Color.White else TextPrimary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                        itemKeys.forEach { (key, itm) ->
                            val assigned = (itemToGuest[key] ?: 0).coerceAtMost(itemGuestCount - 1)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(SurfaceWhite, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("${itm.name} ×${itm.count}", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    for (g in 0 until itemGuestCount) {
                                        val sel = assigned == g
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = if (sel) SpiralDineOrange else WarmBackground,
                                            border = BorderStroke(1.dp, if (sel) SpiralDineOrange else CardBorder),
                                            modifier = Modifier.clickable { itemToGuest = itemToGuest + (key to g) }
                                        ) {
                                            Text("G${g + 1}", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = if (sel) Color.White else TextPrimary, modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp))
                                        }
                                    }
                                }
                            }
                        }
                        val buckets = itemKeys.groupBy { (itemToGuest[it.first] ?: 0).coerceAtMost(itemGuestCount - 1) }
                        Button(
                            onClick = {
                                val sorted = buckets.keys.sorted()
                                val itemTotals = itemKeys.sumOf { (_, itm) -> (itm.pricePerUnit * itm.count).roundToLong() }.coerceAtLeast(1L)
                                var running = 0L
                                val splits = sorted.mapIndexed { idx, g ->
                                    val list = buckets[g].orEmpty()
                                    val sumSub = list.sumOf { (_, itm) -> (itm.pricePerUnit * itm.count).roundToLong() }
                                    val alloc = if (idx == sorted.lastIndex) (billTotalCents - running).coerceAtLeast(0L)
                                    else ((sumSub.toDouble() / itemTotals.toDouble()) * billTotalCents).roundToLong()
                                    running += alloc
                                    CustomerCoverSplit(
                                        coverId = "COVER-$billId-${idx + 1}",
                                        coverNumber = idx + 1,
                                        coverName = "Guest ${g + 1}",
                                        allocatedAmountCents = alloc,
                                        itemIds = list.map { it.first },
                                        items = list.map { (k, itm) ->
                                            CustomerCoverSplitItem(k, itm.name, itm.count, itm.pricePerUnit.roundToLong(), (itm.pricePerUnit * itm.count).roundToLong())
                                        }
                                    )
                                }
                                onApplySplit("BY_ITEM", splits)
                                editorMode = null
                            },
                            enabled = buckets.size >= 2,
                            colors = ButtonDefaults.buttonColors(containerColor = SpiralDineOrange),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (buckets.size < 2) "Assign to at least 2 guests" else "Apply Item-wise Split", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                "CUSTOM_AMOUNT" -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        customInputs.forEachIndexed { idx, value ->
                            OutlinedTextField(
                                value = value,
                                onValueChange = { nv -> customInputs = customInputs.toMutableList().apply { this[idx] = nv } },
                                label = { Text("Guest ${idx + 1} (₹)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                text = if (customRemaining == 0L) "✓ Balanced cleanly" else "Diff: ${CurrencyFormatter.formatPrice(kotlin.math.abs(customRemaining).toDouble())}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (customRemaining == 0L) SuccessGreen else SpiralDineOrange
                            )
                            if (customRemaining != 0L) {
                                Text(
                                    text = "Auto-balance last",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = SpiralDineOrange,
                                    modifier = Modifier.clickable {
                                        val lastIdx = customInputs.lastIndex
                                        val adj = (customCents[lastIdx] + customRemaining).coerceAtLeast(0L)
                                        customInputs = customInputs.toMutableList().apply {
                                            this[lastIdx] = String.format(Locale.US, "%.2f", adj / 100.0)
                                        }
                                    }
                                )
                            }
                        }
                        Button(
                            onClick = {
                                val splits = customCents.mapIndexed { i, amt ->
                                    CustomerCoverSplit("COVER-$billId-${i + 1}", i + 1, "Guest ${i + 1}", allocatedAmountCents = amt)
                                }
                                onApplySplit("CUSTOM_AMOUNT", splits)
                                editorMode = null
                            },
                            enabled = customRemaining == 0L && customCents.all { it > 0L },
                            colors = ButtonDefaults.buttonColors(containerColor = SpiralDineOrange),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Apply Custom Amount Split", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                "BY_SEAT" -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemKeys.forEach { (key, itm) ->
                            val curSeat = seatByItem[key] ?: 1
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(SurfaceWhite, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("${itm.name} ×${itm.count}", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    listOf(1, 2, 3, 4).forEach { sNum ->
                                        val sel = curSeat == sNum
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = if (sel) TextPrimary else WarmBackground,
                                            border = BorderStroke(1.dp, CardBorder),
                                            modifier = Modifier.clickable { seatByItem = seatByItem + (key to sNum) }
                                        ) {
                                            Text("S$sNum", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = if (sel) Color.White else TextPrimary, modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp))
                                        }
                                    }
                                }
                            }
                        }
                        val seatBuckets = itemKeys.groupBy { seatByItem[it.first] ?: 1 }
                        Button(
                            onClick = {
                                val sortedSeats = seatBuckets.keys.sorted()
                                val itemTotals = itemKeys.sumOf { (_, itm) -> (itm.pricePerUnit * itm.count).roundToLong() }.coerceAtLeast(1L)
                                var running = 0L
                                val splits = sortedSeats.mapIndexed { idx, seatNum ->
                                    val list = seatBuckets[seatNum].orEmpty()
                                    val sumSub = list.sumOf { (_, itm) -> (itm.pricePerUnit * itm.count).roundToLong() }
                                    val alloc = if (idx == sortedSeats.lastIndex) (billTotalCents - running).coerceAtLeast(0L)
                                    else ((sumSub.toDouble() / itemTotals.toDouble()) * billTotalCents).roundToLong()
                                    running += alloc
                                    CustomerCoverSplit(
                                        coverId = "COVER-$billId-SEAT-$seatNum",
                                        coverNumber = idx + 1,
                                        coverName = "Seat $seatNum",
                                        seatNumber = seatNum,
                                        allocatedAmountCents = alloc,
                                        itemIds = list.map { it.first },
                                        items = list.map { (k, itm) ->
                                            CustomerCoverSplitItem(k, itm.name, itm.count, itm.pricePerUnit.roundToLong(), (itm.pricePerUnit * itm.count).roundToLong(), seatNum)
                                        }
                                    )
                                }
                                onApplySplit("BY_SEAT", splits)
                                editorMode = null
                            },
                            enabled = seatBuckets.size >= 2,
                            colors = ButtonDefaults.buttonColors(containerColor = SpiralDineOrange),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (seatBuckets.size < 2) "Select at least 2 seats" else "Apply Seat-wise Split (${seatBuckets.size} Seats)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            if (activeSplits.isNotEmpty()) {
                Text("SELECT SHARE TO PAY", fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = TextSecondary)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    maxItemsInEachRow = 2
                ) {
                    activeSplits.forEach { cov ->
                        val isSel = cov.coverId == selectedCoverId
                        Card(
                            modifier = Modifier
                                .weight(1f)
                                .clickable(enabled = !cov.isPaid) { onSelectCover(cov.coverId) },
                            colors = CardDefaults.cardColors(
                                containerColor = when {
                                    cov.isPaid -> SuccessGreenBg
                                    isSel -> SpiralDineOrangeLight
                                    else -> SurfaceWhite
                                }
                            ),
                            border = BorderStroke(if (isSel) 1.5.dp else 1.dp, if (isSel) SpiralDineOrange else CardBorder),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(cov.coverName, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                    Text(if (cov.isPaid) "PAID" else "UNPAID", fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, color = if (cov.isPaid) SuccessGreen else SpiralDineOrange)
                                }
                                Text(CurrencyFormatter.formatPrice(cov.allocatedAmountCents.toDouble()), fontSize = 13.5.sp, fontWeight = FontWeight.Black, color = SpiralDineOrange)
                            }
                        }
                    }
                }
            }
        }
    }
}
