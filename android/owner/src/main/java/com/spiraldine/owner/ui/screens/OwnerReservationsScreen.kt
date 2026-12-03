package com.spiraldine.owner.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.spiraldine.owner.data.model.ReservationRecord
import com.spiraldine.owner.data.model.StaffRecord
import com.spiraldine.owner.data.model.TableRecord
import com.spiraldine.owner.theme.*
import com.spiraldine.owner.ui.components.OwnerCard
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OwnerReservationsScreen(
    reservations: List<ReservationRecord>,
    tables: List<TableRecord>,
    staffList: List<StaffRecord> = emptyList(),
    onBack: () -> Unit,
    onUpdateStatus: (reservationId: String, newStatus: String, tableId: String?) -> Unit,
    onAddReservation: (name: String, phone: String, date: String, time: String, guests: Int, tableNum: String) -> Unit,
    onAssignTable: (reservationId: String, table: TableRecord) -> Unit = { _, _ -> },
    onAssignWaiter: (reservationId: String, staff: StaffRecord) -> Unit = { _, _ -> },
    onModifyReservation: (reservationId: String, date: String, time: String, guests: Int, seatingZone: String, notes: String) -> Unit = { _, _, _, _, _, _ -> }
) {
    var selectedFilter by remember { mutableStateOf("All") }
    var showAddDialog by remember { mutableStateOf(false) }

    var tablePickerTarget by remember { mutableStateOf<ReservationRecord?>(null) }
    var seatPickerTarget by remember { mutableStateOf<ReservationRecord?>(null) }
    var waiterPickerTarget by remember { mutableStateOf<ReservationRecord?>(null) }
    var modifyTarget by remember { mutableStateOf<ReservationRecord?>(null) }

    val filterOptions = listOf("All", "Pending", "Modified", "Confirmed", "Arrived", "Seated", "Completed")

    val pendingCount = reservations.count { it.status.equals("Pending", true) || it.status.equals("Modified", true) }
    val seatedCount = reservations.count { it.status.equals("Seated", true) }
    val upcomingCount = reservations.count { it.status.equals("Confirmed", true) || it.status.equals("Arrived", true) }
    val completedCount = reservations.count { it.status.equals("Completed", true) }

    val filteredReservations = remember(reservations, selectedFilter) {
        if (selectedFilter == "All") reservations
        else reservations.filter { it.status.equals(selectedFilter, ignoreCase = true) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Reservation Management", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = TextPrimary)
                        Text("${reservations.size} ${if (reservations.size == 1) "Booking" else "Bookings"} registered", fontSize = 11.sp, color = TextSecondary)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SurfaceWhite)
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddDialog = true },
                containerColor = TerracottaOrange,
                contentColor = SurfaceWhite,
                shape = CircleShape,
                modifier = Modifier.size(56.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add Reservation")
            }
        },
        containerColor = BackgroundLight
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Header Banner Card (matches Web Reservation Management Banner)
            item {
                OwnerCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = TerracottaOrangeLight,
                            modifier = Modifier.size(42.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.EventAvailable, contentDescription = null, tint = TerracottaOrange, modifier = Modifier.size(22.dp))
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Reservation Management", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
                                Surface(
                                    color = TerracottaOrangeLight,
                                    shape = RoundedCornerShape(20.dp),
                                    border = BorderStroke(1.dp, TerracottaOrange.copy(alpha = 0.25f))
                                ) {
                                    Text(
                                        "${reservations.size} ${if (reservations.size == 1) "Booking" else "Bookings"}",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TerracottaOrange,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                "Review table booking requests, seat arrived parties, and manage floor staff allocations.",
                                fontSize = 11.sp,
                                color = TextSecondary
                            )
                        }
                    }
                }
            }

            // 2. 5 Stats KPI Cards (2x2 + 1 full-width mobile layout)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReservationKpiCard(
                            title = "TOTAL BOOKINGS",
                            value = "${reservations.size}",
                            subtitle = "All registered table bookings",
                            icon = Icons.Outlined.CalendarToday,
                            accent = TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        ReservationKpiCard(
                            title = "PENDING REQUESTS",
                            value = "$pendingCount",
                            subtitle = "Awaiting host confirmation",
                            icon = Icons.Outlined.Schedule,
                            accent = WarningYellow,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReservationKpiCard(
                            title = "CONFIRMED & SEATED",
                            value = "$seatedCount",
                            subtitle = "Currently dining in restaurant",
                            icon = Icons.Outlined.CheckCircle,
                            accent = ForestGreen,
                            modifier = Modifier.weight(1f)
                        )
                        ReservationKpiCard(
                            title = "UPCOMING TODAY",
                            value = "$upcomingCount",
                            subtitle = "Expected guest arrivals",
                            icon = Icons.Outlined.DateRange,
                            accent = TerracottaOrange,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    ReservationKpiCard(
                        title = "COMPLETED",
                        value = "$completedCount",
                        subtitle = "Dining completed",
                        icon = Icons.Outlined.Verified,
                        accent = InfoBlue,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // 3. Wrapping Status Filter Chips (no horizontal scroll truncation)
            item {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    filterOptions.forEach { filter ->
                        val isSelected = filter == selectedFilter
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { selectedFilter = filter },
                            color = if (isSelected) TerracottaOrange else SurfaceWhite,
                            shape = RoundedCornerShape(16.dp),
                            border = if (isSelected) null else BorderStroke(1.dp, BorderLight)
                        ) {
                            Text(
                                text = filter,
                                color = if (isSelected) SurfaceWhite else TextSecondary,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 11.5.sp,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }

            // 4. Bookings Arrivals Feed Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "BOOKINGS ARRIVALS FEED (${filteredReservations.size})",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = TextPrimary
                    )
                }
            }

            if (filteredReservations.isEmpty()) {
                item {
                    OwnerCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Outlined.EventAvailable, contentDescription = null, tint = TerracottaOrange, modifier = Modifier.size(34.dp))
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = if (selectedFilter == "All") "No reservations booked" else "No $selectedFilter reservations",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Diner bookings from web and mobile appear here in real time.",
                                fontSize = 12.sp,
                                color = TextSecondary
                            )
                        }
                    }
                }
            } else {
                items(filteredReservations, key = { it.id }) { res ->
                    ReservationItemCard(
                        reservation = res,
                        onUpdateStatus = onUpdateStatus,
                        onSeatClick = { seatPickerTarget = res },
                        onSetTableClick = { tablePickerTarget = res },
                        onSetWaiterClick = { waiterPickerTarget = res },
                        onModifyClick = { modifyTarget = res }
                    )
                }
            }

            // 5. Table Calendar Status / Physical Floor Layout Panel (matches Web bottom-right panel)
            item {
                OwnerCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("TABLE CALENDAR STATUS", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
                            Text("${tables.size} Total Tables", fontSize = 11.sp, color = TextSecondary, fontWeight = FontWeight.SemiBold)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("PHYSICAL FLOOR LAYOUT", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("• Available", fontSize = 10.sp, color = ForestGreen, fontWeight = FontWeight.Bold)
                                Text("• Booked", fontSize = 10.sp, color = WarningYellow, fontWeight = FontWeight.Bold)
                            }
                        }
                        HorizontalDivider(color = DividerStroke)

                        if (tables.isEmpty()) {
                            Text("No floor tables configured yet.", fontSize = 12.sp, color = TextSecondary)
                        } else {
                            val bookedTableNumbers = reservations
                                .filter { it.status.equals("Confirmed", true) || it.status.equals("Arrived", true) }
                                .mapNotNull { it.assignedTableNumber.ifBlank { it.tableNumber }.takeIf { s -> s.isNotBlank() } }
                                .toSet()

                            tables.forEach { table ->
                                val isOccupied = table.status.equals("OCCUPIED", true)
                                val isBooked = !isOccupied && bookedTableNumbers.contains(table.tableNumber)
                                val (statusText, statusColor) = when {
                                    isOccupied -> "Occupied" to InfoBlue
                                    isBooked -> "Booked" to WarningYellow
                                    table.status.equals("CLEANING", true) -> "Cleaning" to TerracottaOrange
                                    else -> "• Available" to ForestGreen
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = CreamBeige,
                                    border = BorderStroke(1.dp, DividerStroke),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text(
                                                "${table.tableName.ifBlank { "Table ${table.tableNumber}" }} (${table.capacity} seats)",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = TextPrimary
                                            )
                                            Text("Floor: ${table.floor}", fontSize = 10.5.sp, color = TextSecondary)
                                        }
                                        Surface(
                                            color = statusColor.copy(alpha = 0.14f),
                                            shape = RoundedCornerShape(8.dp),
                                            border = BorderStroke(1.dp, statusColor.copy(alpha = 0.3f))
                                        ) {
                                            Text(
                                                statusText,
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = statusColor,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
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

    if (showAddDialog) {
        AddReservationDialog(
            tables = tables,
            onDismiss = { showAddDialog = false },
            onConfirm = { name, phone, date, time, guests, tableNum ->
                showAddDialog = false
                onAddReservation(name, phone, date, time, guests, tableNum)
            }
        )
    }

    if (seatPickerTarget != null) {
        val target = seatPickerTarget!!
        SelectTableForReservationDialog(
            title = "Seat Party: ${target.customerName}",
            confirmLabel = "Seat Party Now",
            tables = tables,
            initialTableId = target.assignedTableId.ifBlank { target.tableId },
            onDismiss = { seatPickerTarget = null },
            onConfirm = { chosenTable ->
                onUpdateStatus(target.id, "Seated", chosenTable.id)
                seatPickerTarget = null
            }
        )
    }

    if (tablePickerTarget != null) {
        val target = tablePickerTarget!!
        SelectTableForReservationDialog(
            title = "Assign Table: ${target.customerName}",
            confirmLabel = "Assign Table",
            tables = tables,
            initialTableId = target.assignedTableId.ifBlank { target.tableId },
            onDismiss = { tablePickerTarget = null },
            onConfirm = { chosenTable ->
                onAssignTable(target.id, chosenTable)
                tablePickerTarget = null
            }
        )
    }

    if (waiterPickerTarget != null) {
        val target = waiterPickerTarget!!
        SelectWaiterForReservationDialog(
            reservation = target,
            staffList = staffList,
            onDismiss = { waiterPickerTarget = null },
            onConfirm = { chosenStaff ->
                onAssignWaiter(target.id, chosenStaff)
                waiterPickerTarget = null
            }
        )
    }

    if (modifyTarget != null) {
        ModifyReservationDialog(
            reservation = modifyTarget!!,
            onDismiss = { modifyTarget = null },
            onSave = { date, time, guests, zone, notes ->
                onModifyReservation(modifyTarget!!.id, date, time, guests, zone, notes)
                modifyTarget = null
            }
        )
    }
}

@Composable
private fun ReservationKpiCard(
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
                Text(title, fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold, color = TextSecondary, modifier = Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(accent.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
                }
            }
            Text(value, fontSize = 20.sp, fontWeight = FontWeight.Black, color = accent)
            Text(subtitle, fontSize = 10.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReservationItemCard(
    reservation: ReservationRecord,
    onUpdateStatus: (String, String, String?) -> Unit,
    onSeatClick: () -> Unit,
    onSetTableClick: () -> Unit,
    onSetWaiterClick: () -> Unit,
    onModifyClick: () -> Unit
) {
    val stLower = reservation.status.lowercase()
    val statusColor = when (stLower) {
        "confirmed" -> InfoBlue
        "seated" -> ForestGreen
        "arrived" -> Color(0xFF7C3AED)
        "completed" -> SuccessGreen
        "cancelled", "rejected" -> ErrorRed
        else -> WarningAmber
    }
    val statusBg = when (stLower) {
        "confirmed" -> InfoBlueLight
        "seated" -> SuccessGreenLight
        "arrived" -> Color(0xFFFAF5FF)
        "completed" -> SuccessGreenLight
        "cancelled", "rejected" -> ErrorRedLight
        else -> WarningAmberLight
    }

    val effectiveTableLabel = reservation.assignedTableNumber.ifBlank { reservation.tableNumber }
        .takeIf { it.isNotBlank() }?.let { "Table $it" } ?: "Unassigned"
    val effectiveWaiterLabel = reservation.assignedWaiterName.ifBlank { "Unassigned" }
    val initialChar = reservation.customerName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "G"

    OwnerCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Header: Avatar, Guest Name + Status Badge, Ref ID + Diners, Zone Pill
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
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(TerracottaOrangeLight),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(initialChar, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = TerracottaOrange)
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(reservation.customerName, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                            Surface(
                                color = statusBg,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.3f))
                            ) {
                                Text(
                                    reservation.status.uppercase(),
                                    color = statusColor,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            "Ref: ${reservation.id} • Party of ${reservation.guests} ${if (reservation.guests == 1) "Diner" else "Diners"}",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    }
                }

                if (reservation.seatingPreference.isNotBlank()) {
                    Surface(
                        color = TerracottaOrangeLight,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, TerracottaOrange.copy(alpha = 0.25f))
                    ) {
                        Text(
                            "Zone: ${reservation.seatingPreference}",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = TerracottaOrange,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // 3-Column Metadata Grid (DATE & TIME | ASSIGNED TABLE | STAFF WAITER)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = CreamBeige,
                border = BorderStroke(1.dp, DividerStroke),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Outlined.CalendarToday, contentDescription = null, tint = TerracottaOrange, modifier = Modifier.size(14.dp))
                        Text(
                            "DATE & TIME: ${reservation.date.ifBlank { "Today" }} @ ${reservation.time.ifBlank { "7:00 PM" }}",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("ASSIGNED TABLE", fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                            Text(effectiveTableLabel, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("STAFF WAITER", fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                            Text(effectiveWaiterLabel, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
                        }
                    }
                }
            }

            if (reservation.specialNotes.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = WarningAmberLight.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, WarningYellow.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Note: \"${reservation.specialNotes}\"",
                        fontSize = 11.sp,
                        color = TextPrimary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            // Actions Bar (wraps cleanly via FlowRow — works for Pending, Modified, Confirmed, Arrived, Seated)
            val isTerminal = stLower == "completed" || stLower == "cancelled" || stLower == "rejected"
            if (!isTerminal) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (stLower == "pending" || stLower == "modified") {
                        OutlinedButton(
                            onClick = { onUpdateStatus(reservation.id, "Confirmed", reservation.assignedTableId.ifBlank { reservation.tableId }.ifBlank { null }) },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, ForestGreen),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(13.dp), tint = ForestGreen)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Accept", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = ForestGreen)
                        }
                        OutlinedButton(
                            onClick = { onUpdateStatus(reservation.id, "Rejected", null) },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, DangerRed),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(13.dp), tint = DangerRed)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Reject", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = DangerRed)
                        }
                    }

                    if (stLower == "confirmed") {
                        OutlinedButton(
                            onClick = { onUpdateStatus(reservation.id, "Arrived", null) },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, InfoBlue),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text("Mark Arrived", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = InfoBlue)
                        }
                    }

                    if (stLower != "seated") {
                        Button(
                            onClick = onSeatClick,
                            colors = ButtonDefaults.buttonColors(containerColor = TerracottaOrange),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.Restaurant, contentDescription = null, modifier = Modifier.size(13.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Seat Party", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = onSetTableClick,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text("Set Table", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                        }
                        OutlinedButton(
                            onClick = onSetWaiterClick,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text("Set Waiter", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                        }
                        OutlinedButton(
                            onClick = onModifyClick,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text("Modify", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                        }
                    } else {
                        Button(
                            onClick = { onUpdateStatus(reservation.id, "Completed", reservation.assignedTableId.ifBlank { reservation.tableId }.ifBlank { null }) },
                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Complete Dining", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectTableForReservationDialog(
    title: String,
    confirmLabel: String,
    tables: List<TableRecord>,
    initialTableId: String,
    onDismiss: () -> Unit,
    onConfirm: (TableRecord) -> Unit
) {
    var selectedTable by remember {
        mutableStateOf(
            tables.find { it.id == initialTableId }
                ?: tables.firstOrNull { it.status.equals("AVAILABLE", true) }
                ?: tables.firstOrNull()
        )
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(16.dp), color = SurfaceWhite, modifier = Modifier.padding(10.dp)) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
                if (tables.isEmpty()) {
                    Text("No tables configured yet. Add tables in Tables Manager first.", fontSize = 12.sp, color = DangerRed)
                } else {
                    tables.forEach { tbl ->
                        val isSel = selectedTable?.id == tbl.id
                        Surface(
                            onClick = { selectedTable = tbl },
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSel) TerracottaOrangeLight else CreamBeige,
                            border = BorderStroke(1.dp, if (isSel) TerracottaOrange else DividerStroke),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        "${tbl.tableName.ifBlank { "Table ${tbl.tableNumber}" }} (${tbl.capacity} seats)",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = TextPrimary
                                    )
                                    Text("${tbl.floor} • ${tbl.section}", fontSize = 11.sp, color = TextSecondary)
                                }
                                Text(tbl.status, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = if (tbl.status.equals("AVAILABLE", true)) ForestGreen else InfoBlue)
                            }
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { selectedTable?.let(onConfirm) },
                        enabled = selectedTable != null,
                        colors = ButtonDefaults.buttonColors(containerColor = TerracottaOrange)
                    ) {
                        Text(confirmLabel, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectWaiterForReservationDialog(
    reservation: ReservationRecord,
    staffList: List<StaffRecord>,
    onDismiss: () -> Unit,
    onConfirm: (StaffRecord) -> Unit
) {
    val activeStaff = remember(staffList) {
        staffList.filter { it.active }.ifEmpty { staffList }
    }
    var selectedStaff by remember {
        mutableStateOf(activeStaff.find { it.id == reservation.assignedWaiterId } ?: activeStaff.firstOrNull())
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(16.dp), color = SurfaceWhite, modifier = Modifier.padding(10.dp)) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Assign Waiter: ${reservation.customerName}", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
                if (activeStaff.isEmpty()) {
                    Text("No active staff members found. Invite staff in Staff Management first.", fontSize = 12.sp, color = TextSecondary)
                } else {
                    activeStaff.forEach { st ->
                        val isSel = selectedStaff?.id == st.id
                        Surface(
                            onClick = { selectedStaff = st },
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSel) TerracottaOrangeLight else CreamBeige,
                            border = BorderStroke(1.dp, if (isSel) TerracottaOrange else DividerStroke),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(st.name, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = TextPrimary)
                                    Text("${st.role.replaceFirstChar { it.uppercase() }} • ${st.department}", fontSize = 11.sp, color = TextSecondary)
                                }
                                if (isSel) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = TerracottaOrange, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { selectedStaff?.let(onConfirm) },
                        enabled = selectedStaff != null,
                        colors = ButtonDefaults.buttonColors(containerColor = TerracottaOrange)
                    ) {
                        Text("Assign Waiter", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun ModifyReservationDialog(
    reservation: ReservationRecord,
    onDismiss: () -> Unit,
    onSave: (String, String, Int, String, String) -> Unit
) {
    var date by remember { mutableStateOf(reservation.date) }
    var time by remember { mutableStateOf(reservation.time) }
    var guestsText by remember { mutableStateOf(reservation.guests.toString()) }
    var seatingZone by remember { mutableStateOf(reservation.seatingPreference) }
    var notes by remember { mutableStateOf(reservation.specialNotes) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(16.dp), color = SurfaceWhite, modifier = Modifier.padding(10.dp)) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Modify Booking: ${reservation.customerName}", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
                OutlinedTextField(value = date, onValueChange = { date = it }, label = { Text("Date (YYYY-MM-DD)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = time, onValueChange = { time = it }, label = { Text("Time (e.g. 6:00 PM)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    value = guestsText,
                    onValueChange = { guestsText = it.filter { c -> c.isDigit() } },
                    label = { Text("Party Size") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(value = seatingZone, onValueChange = { seatingZone = it }, label = { Text("Seating Zone / Preference") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Special Notes") }, modifier = Modifier.fillMaxWidth())
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            onSave(date, time, guestsText.toIntOrNull() ?: reservation.guests, seatingZone, notes)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = TerracottaOrange)
                    ) {
                        Text("Save Changes", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun AddReservationDialog(
    tables: List<TableRecord>,
    onDismiss: () -> Unit,
    onConfirm: (String, String, String, String, Int, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var date by remember {
        val now = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        mutableStateOf(now)
    }
    var time by remember { mutableStateOf("19:00") }
    var guests by remember { mutableStateOf("2") }
    var selectedTable by remember { mutableStateOf(tables.firstOrNull()?.tableNumber ?: "1") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Reservation", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Customer Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Phone Number") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = date,
                        onValueChange = { date = it },
                        label = { Text("Date (YYYY-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )

                    OutlinedTextField(
                        value = time,
                        onValueChange = { time = it },
                        label = { Text("Time (HH:MM)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = guests,
                        onValueChange = { guests = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Party Size") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )

                    OutlinedTextField(
                        value = selectedTable,
                        onValueChange = { selectedTable = it },
                        label = { Text("Table #") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        val g = guests.toIntOrNull() ?: 2
                        onConfirm(name.trim(), phone.trim(), date.trim(), time.trim(), g, selectedTable.trim())
                    }
                },
                enabled = name.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = TerracottaOrange)
            ) {
                Text("Save Reservation")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextSecondary)
            }
        }
    )
}
