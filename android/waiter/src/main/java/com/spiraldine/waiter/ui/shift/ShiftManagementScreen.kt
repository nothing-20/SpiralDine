package com.spiraldine.waiter.ui.shift

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.waiter.data.model.ClosingRequestStatus
import com.spiraldine.waiter.data.model.ShiftColleague
import com.spiraldine.waiter.data.model.ShiftStatus
import com.spiraldine.waiter.data.model.TableHandoverItem
import com.spiraldine.waiter.data.model.WaiterTable
import com.spiraldine.waiter.data.model.WaiterUserProfile
import com.spiraldine.waiter.ui.theme.*
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShiftManagementScreen(
    profile: WaiterUserProfile,
    viewModel: ShiftViewModel,
    onBackToFloorPlan: () -> Unit,
    onLockNow: () -> Unit,
    onOpenDrawer: (() -> Unit)? = null,
    liveOrdersSnapshot: com.spiraldine.waiter.data.model.LiveOrdersSnapshot? = null,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    var showHandoverDialog by remember { mutableStateOf(false) }
    var showCloseRequestDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Shift Management",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = WaiterNavy
                        )
                        Text(
                            text = "${profile.displayName} • ${profile.role.replaceFirstChar { it.uppercase() }}",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                },
                navigationIcon = {
                    if (onOpenDrawer != null) {
                        IconButton(onClick = onOpenDrawer) {
                            Icon(
                                imageVector = Icons.Default.Menu,
                                contentDescription = "Open Menu",
                                tint = TextPrimary
                            )
                        }
                    } else {
                        IconButton(onClick = onBackToFloorPlan) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back to Floor Plan",
                                tint = WaiterNavy
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = { viewModel.syncShift(showLoading = true) },
                        enabled = !uiState.isLoading
                    ) {
                        if (uiState.isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = WaiterTeal
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Refresh Shift Status",
                                tint = WaiterNavy
                            )
                        }
                    }
                    IconButton(onClick = onLockNow) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Lock Terminal",
                            tint = TextSecondary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = CardWhite
                )
            )
        },
        containerColor = WarmCanvas,
        modifier = modifier
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Error Banner
            if (uiState.errorMessage != null) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = ErrorRedLight),
                        border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = ErrorRed,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = uiState.errorMessage ?: "",
                                color = ErrorRed,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { viewModel.clearMessages() },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Dismiss",
                                    tint = ErrorRed,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 2. Success Banner
            if (uiState.successMessage != null) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SuccessGreenLight),
                        border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = SuccessGreen,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = uiState.successMessage ?: "",
                                color = SuccessGreen,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { viewModel.clearMessages() },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Dismiss",
                                    tint = SuccessGreen,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 2.5 Daily Shift Report Summary Strip (Mobile Web Parity)
            item {
                val snap = liveOrdersSnapshot
                val revenueStr = if (snap != null) {
                    String.format(java.util.Locale.US, "₹%.0f", snap.settledTodayTotalRupees)
                } else {
                    "—"
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = CardWhite,
                    border = BorderStroke(1.dp, WarmBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "DAILY SHIFT REPORT • REVENUE & ALLOCATIONS",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp,
                            color = TextSecondary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = CardBeige,
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text("TABLES", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                                    Text("${uiState.assignedTables.size}", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = SuccessGreenLight,
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text("DELIVERED", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = SuccessGreenDark)
                                    Text("${snap?.deliveredTodayCount ?: 0}", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = ForestGreen)
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = InfoBlueLight,
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text("SETTLED", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = InfoBlue)
                                    Text(revenueStr, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
                                }
                            }
                        }
                    }
                }
            }

            // 3. Shift Clocker Hero Card
            item {
                ShiftClockerCard(
                    uiState = uiState,
                    onClockIn = { viewModel.clockIn() },
                    onStartBreak = { viewModel.startBreak() },
                    onEndBreak = { viewModel.endBreak() },
                    onClockOut = { viewModel.clockOut() }
                )
            }

            // 4. Performance & Financial Metrics Card (from Closing Request report if available)
            val closingReport = uiState.closingRequest?.report
            if (closingReport != null) {
                item {
                    ShiftPerformanceCard(closingReport = closingReport)
                }
            }

            // 5. Table Handover Coordinator Card
            item {
                HandoverCoordinatorCard(
                    uiState = uiState,
                    onRequestHandover = { showHandoverDialog = true },
                    onAcceptHandover = { viewModel.acceptHandover(it) },
                    onRejectHandover = { viewModel.rejectHandover(it) }
                )
            }

            // 6. Shift Closing Sign-Off Card
            item {
                ShiftClosingSignOffCard(
                    uiState = uiState,
                    onRequestSignOff = { showCloseRequestDialog = true },
                    onClockOut = { viewModel.clockOut() }
                )
            }
        }
    }

    // Modal Dialog: Table Handover Request
    if (showHandoverDialog) {
        HandoverRequestDialog(
            assignedTables = uiState.assignedTables,
            colleagues = uiState.colleagues,
            onDismiss = { showHandoverDialog = false },
            onSubmit = { toColleague, selectedTables, reason ->
                viewModel.requestHandover(
                    toColleagueId = toColleague.id,
                    toColleagueName = toColleague.name,
                    tableIds = selectedTables.map { it.id },
                    reason = reason
                )
                showHandoverDialog = false
            }
        )
    }

    // Modal Dialog: Shift Closing Sign-Off Request
    if (showCloseRequestDialog) {
        ShiftClosingRequestDialog(
            onDismiss = { showCloseRequestDialog = false },
            onSubmit = { notes ->
                viewModel.submitShiftClosing(notes)
                showCloseRequestDialog = false
            }
        )
    }
}

@Composable
private fun ShiftClockerCard(
    uiState: ShiftUiState,
    onClockIn: () -> Unit,
    onStartBreak: () -> Unit,
    onEndBreak: () -> Unit,
    onClockOut: () -> Unit
) {
    val isClockedIn = uiState.isClockedIn
    val isOnBreak = uiState.isOnBreak

    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, BorderLight),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            // Header Row: Status badge & Clock time
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Status pill
                val (badgeBg, badgeText, badgeColor) = when {
                    isOnBreak -> Triple(WarningAmberLight, "ON BREAK", WarningAmber)
                    isClockedIn -> Triple(SuccessGreenLight, "ACTIVE ON DUTY", SuccessGreen)
                    else -> Triple(BackgroundLight, "NOT CLOCKED IN", TextMuted)
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(badgeBg)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = badgeText,
                        color = badgeColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Active shift duration ticker
                if (isClockedIn) {
                    val durationMillis = uiState.getShiftDurationMillis()
                    val totalSec = (durationMillis / 1000).coerceAtLeast(0)
                    val hrs = totalSec / 3600
                    val mins = (totalSec % 3600) / 60
                    val secs = totalSec % 60
                    val formatted = String.format(Locale.US, "%02dh %02dm %02ds", hrs, mins, secs)

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Schedule,
                            contentDescription = null,
                            tint = TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = formatted,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = WaiterNavy
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Subtitle info
            if (!isClockedIn) {
                Text(
                    text = "You are currently off duty. Clock in to begin taking orders and receiving table notifications.",
                    fontSize = 13.sp,
                    color = TextSecondary,
                    lineHeight = 18.sp
                )
            } else if (isOnBreak) {
                val breakMillis = uiState.getCurrentBreakDurationMillis()
                val totalSec = (breakMillis / 1000).coerceAtLeast(0)
                val mins = totalSec / 60
                val secs = totalSec % 60
                Text(
                    text = "Break in progress: ${String.format(Locale.US, "%02dm %02ds", mins, secs)}. Tables remain covered.",
                    fontSize = 13.sp,
                    color = WarningAmber,
                    fontWeight = FontWeight.Medium
                )
            } else {
                Text(
                    text = "Shift in progress. ${uiState.assignedTables.size} tables currently assigned to you.",
                    fontSize = 13.sp,
                    color = TextSecondary
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Action Buttons
            if (!isClockedIn) {
                Button(
                    onClick = onClockIn,
                    enabled = !uiState.isActionInProgress,
                    colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Icon(imageVector = Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = "Clock In (Start Shift)", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (isOnBreak) {
                        Button(
                            onClick = onEndBreak,
                            enabled = !uiState.isActionInProgress,
                            colors = ButtonDefaults.buttonColors(containerColor = WaiterTeal),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Icon(imageVector = Icons.Default.PlayArrow, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = "End Break", fontWeight = FontWeight.Bold)
                        }
                    } else {
                        OutlinedButton(
                            onClick = onStartBreak,
                            enabled = !uiState.isActionInProgress,
                            border = BorderStroke(1.dp, WarningAmber),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = WarningAmber),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Text(text = "Take Break", fontWeight = FontWeight.SemiBold)
                        }
                    }

                    // Clock out button
                    val hasOpen = uiState.hasOpenTables
                    Button(
                        onClick = onClockOut,
                        enabled = !uiState.isActionInProgress && !hasOpen,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (hasOpen) TextMuted else ErrorRed,
                            disabledContainerColor = BackgroundLight
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Icon(imageVector = Icons.Default.Stop, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = "Clock Out", fontWeight = FontWeight.Bold)
                    }
                }

                if (uiState.hasOpenTables) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Notice: Cannot clock out while ${uiState.assignedOccupiedTables.size} active occupied tables remain assigned to you. Hand over tables below.",
                        fontSize = 11.sp,
                        color = ErrorRed
                    )
                }
            }
        }
    }
}

@Composable
private fun ShiftPerformanceCard(closingReport: com.spiraldine.waiter.data.model.ShiftClosingReport) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, BorderLight),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Shift Financial & Service Performance",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = WaiterNavy
            )
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricBox(label = "Tables Served", value = "${closingReport.tablesServed}", modifier = Modifier.weight(1f))
                MetricBox(label = "Orders Delivered", value = "${closingReport.ordersDelivered}", modifier = Modifier.weight(1f))
                val rev = closingReport.revenueCents / 100.0
                MetricBox(label = "Revenue", value = "₹${String.format(Locale.US, "%.2f", rev)}", modifier = Modifier.weight(1f))
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val cash = closingReport.cashTotalCents / 100.0
                val digital = (closingReport.cardTotalCents + closingReport.upiTotalCents) / 100.0
                val tips = closingReport.tipsCents / 100.0
                MetricBox(label = "Cash In Hand", value = "₹${String.format(Locale.US, "%.2f", cash)}", modifier = Modifier.weight(1f))
                MetricBox(label = "Card / UPI", value = "₹${String.format(Locale.US, "%.2f", digital)}", modifier = Modifier.weight(1f))
                MetricBox(label = "Tips Logged", value = "₹${String.format(Locale.US, "%.2f", tips)}", modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MetricBox(label: String, value: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(BackgroundLight)
            .padding(10.dp)
    ) {
        Column {
            Text(text = label, fontSize = 11.sp, color = TextSecondary)
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = value, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = WaiterNavy)
        }
    }
}

@Composable
private fun HandoverCoordinatorCard(
    uiState: ShiftUiState,
    onRequestHandover: () -> Unit,
    onAcceptHandover: (String) -> Unit,
    onRejectHandover: (String) -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, BorderLight),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.SwapHoriz,
                        contentDescription = null,
                        tint = WaiterTeal,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Table Handover Coordinator",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = WaiterNavy
                    )
                }

                if (uiState.incomingHandovers.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(WarningAmber)
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "${uiState.incomingHandovers.size} pending",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Seamlessly transfer assigned tables to oncoming servers during shift transitions.",
                fontSize = 12.sp,
                color = TextSecondary
            )

            // Incoming Handover items
            if (uiState.incomingHandovers.isNotEmpty()) {
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "INCOMING HANDOVERS (ACTION REQUIRED)",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = WarningAmber
                )
                Spacer(modifier = Modifier.height(8.dp))

                uiState.incomingHandovers.forEach { handover ->
                    IncomingHandoverRow(
                        handover = handover,
                        isProcessing = uiState.actionInProgressId == handover.handoverId,
                        onAccept = { onAcceptHandover(handover.handoverId) },
                        onReject = { onRejectHandover(handover.handoverId) }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }

            // Outgoing pending items
            if (uiState.outgoingHandovers.isNotEmpty()) {
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "OUTGOING REQUESTS (PENDING ACCEPTANCE)",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = InfoBlue
                )
                Spacer(modifier = Modifier.height(8.dp))

                uiState.outgoingHandovers.forEach { handover ->
                    OutgoingHandoverRow(handover = handover)
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Action: Request Handover
            OutlinedButton(
                onClick = onRequestHandover,
                enabled = uiState.isClockedIn && uiState.assignedTables.isNotEmpty() && !uiState.isActionInProgress,
                border = BorderStroke(1.dp, WaiterTeal),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = WaiterTeal),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
            ) {
                Icon(imageVector = Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Transfer Tables to Colleague (${uiState.assignedTables.size} Assigned)",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
            }
        }
    }
}

@Composable
private fun IncomingHandoverRow(
    handover: TableHandoverItem,
    isProcessing: Boolean,
    onAccept: () -> Unit,
    onReject: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = WarningAmberLight),
        border = BorderStroke(1.dp, WarningAmber.copy(alpha = 0.4f)),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${handover.handoverByName} wants to hand over ${handover.tablesCount} table(s)",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = WaiterNavy
                )
            }

            if (handover.tableIds.isNotEmpty()) {
                Text(
                    text = "Tables: ${handover.tableIds.joinToString(", ")}",
                    fontSize = 12.sp,
                    color = TextSecondary
                )
            }

            if (handover.handoverReason.isNotBlank()) {
                Text(
                    text = "Reason: ${handover.handoverReason}",
                    fontSize = 11.sp,
                    color = TextSecondary
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onAccept,
                    enabled = !isProcessing,
                    colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                ) {
                    if (isProcessing) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                    } else {
                        Text(text = "Accept", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }

                OutlinedButton(
                    onClick = onReject,
                    enabled = !isProcessing,
                    border = BorderStroke(1.dp, ErrorRed),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ErrorRed),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                ) {
                    Text(text = "Decline", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun OutgoingHandoverRow(handover: TableHandoverItem) {
    Card(
        colors = CardDefaults.cardColors(containerColor = InfoBlueLight),
        border = BorderStroke(1.dp, InfoBlue.copy(alpha = 0.4f)),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = "Sent to ${handover.handoverToName} (${handover.tablesCount} tables)",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = WaiterNavy
            )
            Text(
                text = "Status: Pending colleague confirmation",
                fontSize = 11.sp,
                color = InfoBlue
            )
        }
    }
}

@Composable
private fun ShiftClosingSignOffCard(
    uiState: ShiftUiState,
    onRequestSignOff: () -> Unit,
    onClockOut: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, BorderLight),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Shift Closing & Manager Sign-Off",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = WaiterNavy
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "At the end of your shift, submit your operational report for manager sign-off.",
                fontSize = 12.sp,
                color = TextSecondary
            )
            Spacer(modifier = Modifier.height(14.dp))

            val closingReq = uiState.closingRequest
            when {
                closingReq == null -> {
                    Button(
                        onClick = onRequestSignOff,
                        enabled = uiState.isClockedIn && !uiState.isActionInProgress,
                        colors = ButtonDefaults.buttonColors(containerColor = WaiterNavy),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                    ) {
                        Text(text = "Request Manager Sign-Off", fontWeight = FontWeight.Bold)
                    }
                }
                closingReq.status == ClosingRequestStatus.PENDING -> {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = WarningAmberLight),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = WarningAmber
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "Manager Sign-Off In Review",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = WarningAmber
                                )
                                Text(
                                    text = "Alert dispatched to manager station. Awaiting approval.",
                                    fontSize = 11.sp,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                }
                closingReq.status == ClosingRequestStatus.APPROVED -> {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SuccessGreenLight),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = SuccessGreen,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Shift Closing Approved!",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = SuccessGreen
                                )
                            }
                            if (!closingReq.reviewedBy.isNullOrBlank()) {
                                Text(
                                    text = "Reviewed by: ${closingReq.reviewedBy}",
                                    fontSize = 11.sp,
                                    color = TextSecondary
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Button(
                                onClick = onClockOut,
                                enabled = !uiState.hasOpenTables && !uiState.isActionInProgress,
                                colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(40.dp)
                            ) {
                                Text(text = "Complete & Clock Out", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                else -> {
                    Button(
                        onClick = onRequestSignOff,
                        enabled = uiState.isClockedIn && !uiState.isActionInProgress,
                        colors = ButtonDefaults.buttonColors(containerColor = WaiterNavy),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                    ) {
                        Text(text = "Re-submit Sign-Off Request", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun HandoverRequestDialog(
    assignedTables: List<WaiterTable>,
    colleagues: List<ShiftColleague>,
    onDismiss: () -> Unit,
    onSubmit: (ShiftColleague, List<WaiterTable>, String?) -> Unit
) {
    var selectedColleague by remember { mutableStateOf<ShiftColleague?>(colleagues.firstOrNull()) }
    val selectedTableIds = remember { mutableStateListOf<String>().apply { addAll(assignedTables.map { it.id }) } }
    var reason by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = "Hand Over Tables", fontWeight = FontWeight.Bold, color = WaiterNavy)
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Select oncoming colleague:",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))

                if (colleagues.isEmpty()) {
                    Text(
                        text = "No colleagues detected on duty. You can still initiate the transfer once a colleague clocks in.",
                        fontSize = 12.sp,
                        color = ErrorRed
                    )
                } else {
                    colleagues.forEach { colleague ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        ) {
                            Checkbox(
                                checked = selectedColleague?.id == colleague.id,
                                onCheckedChange = { if (it) selectedColleague = colleague },
                                colors = CheckboxDefaults.colors(checkedColor = WaiterTeal)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = "${colleague.name} (${colleague.role})", fontSize = 13.sp, color = WaiterNavy)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Select tables to transfer:",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))

                assignedTables.forEach { table ->
                    val isChecked = selectedTableIds.contains(table.id)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                    ) {
                        Checkbox(
                            checked = isChecked,
                            onCheckedChange = { checked ->
                                if (checked) selectedTableIds.add(table.id)
                                else selectedTableIds.remove(table.id)
                            },
                            colors = CheckboxDefaults.colors(checkedColor = WaiterTeal)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Table ${table.tableNumber} (${table.status.name})",
                            fontSize = 13.sp,
                            color = TextPrimary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Reason / Note (optional)") },
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val target = selectedColleague ?: colleagues.firstOrNull()
                    if (target != null && selectedTableIds.isNotEmpty()) {
                        val tables = assignedTables.filter { selectedTableIds.contains(it.id) }
                        onSubmit(target, tables, reason.takeIf { it.isNotBlank() })
                    }
                },
                enabled = selectedColleague != null && selectedTableIds.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = WaiterTeal)
            ) {
                Text("Send Request", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextSecondary)
            }
        }
    )
}

@Composable
private fun ShiftClosingRequestDialog(
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit
) {
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = "Request Shift Sign-Off", fontWeight = FontWeight.Bold, color = WaiterNavy)
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "This will compile your final shift report (tables served, orders delivered, cash/tips) and alert the restaurant manager for approval.",
                    fontSize = 13.sp,
                    color = TextSecondary,
                    lineHeight = 18.sp
                )
                Spacer(modifier = Modifier.height(14.dp))
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Shift Handover / Closing Notes") },
                    placeholder = { Text("e.g. All tables settled. Cash handed to cashier.") },
                    shape = RoundedCornerShape(8.dp),
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(notes) },
                colors = ButtonDefaults.buttonColors(containerColor = WaiterNavy)
            ) {
                Text("Submit Sign-Off", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextSecondary)
            }
        }
    )
}
