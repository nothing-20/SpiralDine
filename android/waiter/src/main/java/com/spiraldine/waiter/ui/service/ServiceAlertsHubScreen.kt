package com.spiraldine.waiter.ui.service

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.RoomService
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.waiter.audio.WaiterHapticManager
import com.spiraldine.waiter.audio.WaiterSoundManager
import com.spiraldine.waiter.data.model.AlertCategory
import com.spiraldine.waiter.data.model.AlertStatus
import com.spiraldine.waiter.data.model.UrgencyTier
import com.spiraldine.waiter.data.model.WaiterServiceAlert
import com.spiraldine.waiter.data.model.WaiterUserProfile
import com.spiraldine.waiter.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServiceAlertsHubScreen(
    profile: WaiterUserProfile,
    viewModel: ServiceAlertsViewModel,
    onBackToFloorPlan: () -> Unit,
    onLockNow: () -> Unit,
    modifier: Modifier = Modifier,
    soundManager: WaiterSoundManager? = null,
    hapticManager: WaiterHapticManager? = null,
    onOpenDrawer: (() -> Unit)? = null,
    activeTablesCount: Int = 0,
    pendingBillsCount: Int = 0
) {
    val uiState by viewModel.uiState.collectAsState()

    // Trigger audio chime and haptic buzz on fresh alert updates
    LaunchedEffect(uiState.allAlerts) {
        val pickups = uiState.pickupAlerts.sortedByDescending { it.readyAt ?: it.createdAt }
        val pendingAssist = uiState.assistanceAlerts
            .filter { it.status == AlertStatus.PENDING }
            .sortedByDescending { it.createdAt }
        for (alert in pickups) {
            val orderId = alert.orderId ?: alert.alertId
            val readyAt = alert.readyAt ?: alert.createdAt
            if (soundManager?.notifyKitchenPickup(orderId, alert.tableNumber, readyAt) == true) {
                hapticManager?.vibrateKitchenPickup()
            }
        }
        for (alert in pendingAssist) {
            if (soundManager?.notifyAssistanceRequest(alert.alertId, alert.tableNumber, alert.category.name, alert.createdAt) == true) {
                hapticManager?.vibrateAssistanceRequest()
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Customer & Kitchen Alerts",
                            fontWeight = FontWeight.ExtraBold,
                            color = TextPrimary,
                            fontSize = 18.sp
                        )
                        if (uiState.totalPendingCount > 0) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(ErrorRed)
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "${uiState.totalPendingCount}",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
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
                                tint = TextPrimary
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.syncAlerts() }) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh",
                            tint = TextPrimary
                        )
                    }
                    IconButton(onClick = onLockNow) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Lock Screen",
                            tint = TextPrimary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = CardWhite
                )
            )
        },
        containerColor = WarmCanvas,
        modifier = modifier.fillMaxSize()
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // Mobile Service Desk 4-KPI Summary Strip (Screenshot 1 parity)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CardWhite)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ServiceDeskMiniKpi(
                    label = "FOOD ORDERS",
                    value = uiState.pickupAlerts.size.toString(),
                    accent = Terracotta,
                    modifier = Modifier.weight(1f)
                )
                ServiceDeskMiniKpi(
                    label = "ASSISTANCE",
                    value = uiState.assistanceAlerts.size.toString(),
                    accent = SuccessGreenDark,
                    modifier = Modifier.weight(1f)
                )
                ServiceDeskMiniKpi(
                    label = "BILLS",
                    value = pendingBillsCount.toString(),
                    accent = WarningAmber,
                    modifier = Modifier.weight(1f)
                )
                ServiceDeskMiniKpi(
                    label = "TABLES",
                    value = activeTablesCount.toString(),
                    accent = InfoBlue,
                    modifier = Modifier.weight(1f)
                )
            }

            // Category Tabs: Kitchen Pickups vs Tableside Calls
            TabRow(
                selectedTabIndex = if (uiState.selectedCategory == AlertCategory.PICKUP) 0 else 1,
                containerColor = CardWhite,
                contentColor = ForestGreen,
                indicator = { tabPositions ->
                    TabRowDefaults.SecondaryIndicator(
                        Modifier.tabIndicatorOffset(
                            tabPositions[if (uiState.selectedCategory == AlertCategory.PICKUP) 0 else 1]
                        ),
                        color = ForestGreen
                    )
                }
            ) {
                Tab(
                    selected = uiState.selectedCategory == AlertCategory.PICKUP,
                    onClick = { viewModel.selectCategory(AlertCategory.PICKUP) },
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Restaurant,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Kitchen Pickups (${uiState.pickupAlerts.size})",
                                fontWeight = if (uiState.selectedCategory == AlertCategory.PICKUP) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                )
                Tab(
                    selected = uiState.selectedCategory == AlertCategory.ASSISTANCE,
                    onClick = { viewModel.selectCategory(AlertCategory.ASSISTANCE) },
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.RoomService,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Tableside Calls (${uiState.assistanceAlerts.size})",
                                fontWeight = if (uiState.selectedCategory == AlertCategory.ASSISTANCE) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                )
            }

            // Error Message Banner if present
            AnimatedVisibility(visible = uiState.errorMessage != null) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    colors = CardDefaults.cardColors(containerColor = ErrorRedLight),
                    border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = ErrorRed,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = uiState.errorMessage ?: "",
                            color = ErrorRed,
                            fontSize = 13.sp,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { viewModel.clearError() }) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Dismiss",
                                tint = ErrorRed,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // Content Area
            if (uiState.isLoading && uiState.displayedAlerts.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = WaiterTeal)
                }
            } else if (uiState.displayedAlerts.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = SuccessGreen,
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = if (uiState.selectedCategory == AlertCategory.PICKUP) {
                                "All Dishes Delivered!"
                            } else {
                                "All Tables Attended!"
                            },
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = TextPrimary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (uiState.selectedCategory == AlertCategory.PICKUP) {
                                "No pending orders waiting for pickup at kitchen stations."
                            } else {
                                "No active tableside calls from diners."
                            },
                            fontSize = 13.sp,
                            color = TextSecondary
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(
                        items = uiState.displayedAlerts,
                        key = { it.alertId }
                    ) { alert ->
                        ServiceAlertCard(
                            alert = alert,
                            currentTimeMillis = uiState.currentTimeMillis,
                            isActionInProgress = uiState.actionInProgressId == alert.alertId,
                            onClaim = { viewModel.claimAlert(alert) },
                            onResolve = { viewModel.resolveAlert(alert) },
                            onDeliver = { viewModel.markOrderDelivered(alert) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ServiceAlertCard(
    alert: WaiterServiceAlert,
    currentTimeMillis: Long,
    isActionInProgress: Boolean,
    onClaim: () -> Unit,
    onResolve: () -> Unit,
    onDeliver: () -> Unit,
    modifier: Modifier = Modifier
) {
    val urgencyTier = alert.getUrgencyTier(currentTimeMillis)
    val elapsedFormatted = alert.getFormattedElapsed(currentTimeMillis)

    // Urgency styling tokens
    val (badgeBg, badgeText, borderColor) = when (urgencyTier) {
        UrgencyTier.URGENT -> Triple(ErrorRedLight, ErrorRed, ErrorRed.copy(alpha = 0.6f))
        UrgencyTier.WARNING -> Triple(WarningAmberLight, WarningAmber, WarningAmber.copy(alpha = 0.5f))
        UrgencyTier.NORMAL -> Triple(SuccessGreenLight, SuccessGreen, BorderLight)
    }

    // Flash animation for escalated urgent alerts (> 2 mins)
    val alphaAnim = if (urgencyTier == UrgencyTier.URGENT) {
        val transition = rememberInfiniteTransition(label = "urgent_pulse")
        val alpha by transition.animateFloat(
            initialValue = 0.85f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(600),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulse_alpha"
        )
        alpha
    } else {
        1.0f
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .alpha(alphaAnim),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(if (urgencyTier == UrgencyTier.URGENT) 1.5.dp else 1.dp, borderColor)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Header Row: Table badge + Urgency timer chip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Table identification badge
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(WaiterNavy)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "TABLE ${alert.tableNumber}",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }

                // Urgency timer chip
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(badgeBg)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = when (urgencyTier) {
                                UrgencyTier.URGENT -> "URGENT • $elapsedFormatted"
                                UrgencyTier.WARNING -> "WAITING • $elapsedFormatted"
                                UrgencyTier.NORMAL -> elapsedFormatted
                            },
                            color = badgeText,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Body: Pickup Details or Assistance Details
            if (alert.category == AlertCategory.PICKUP) {
                if (alert.items.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(BackgroundLight)
                            .padding(10.dp)
                    ) {
                        alert.items.forEach { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${item.quantity}x ${item.name}",
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 13.sp,
                                    color = TextPrimary
                                )
                                if (!item.station.isNullOrBlank()) {
                                    Text(
                                        text = item.station,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 11.sp,
                                        color = WaiterTeal
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                Text(
                    text = alert.description,
                    fontSize = 14.sp,
                    color = TextPrimary,
                    fontWeight = FontWeight.Medium
                )
            }

            // Claimed status line
            if (alert.isClaimed && !alert.claimedBy.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(InfoBlue)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Claimed by ${alert.claimedBy}",
                        fontSize = 12.sp,
                        color = InfoBlue,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Actions Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isActionInProgress) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        color = WaiterTeal,
                        strokeWidth = 2.5.dp
                    )
                } else {
                    if (alert.category == AlertCategory.PICKUP) {
                        Button(
                            onClick = onDeliver,
                            colors = ButtonDefaults.buttonColors(containerColor = WaiterTeal),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = "Mark Delivered", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        }
                    } else {
                        if (alert.status == AlertStatus.IN_PROGRESS) {
                            Button(
                                onClick = onResolve,
                                colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(text = "Complete Call", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            }
                        } else {
                            Button(
                                onClick = onClaim,
                                colors = ButtonDefaults.buttonColors(containerColor = WaiterNavy),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(text = "Claim Call", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ServiceDeskMiniKpi(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = CardBeige,
        border = BorderStroke(1.dp, WarmBorder),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.4.sp,
                color = TextSecondary,
                maxLines = 1
            )
            Text(
                text = value,
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                color = accent,
                maxLines = 1
            )
        }
    }
}
