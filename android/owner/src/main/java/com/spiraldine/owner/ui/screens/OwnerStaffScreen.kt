package com.spiraldine.owner.ui.screens

import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.spiraldine.owner.data.model.ShiftClosingRequestRecord
import com.spiraldine.owner.data.model.StaffInviteHelper
import com.spiraldine.owner.data.model.StaffInviteResult
import com.spiraldine.owner.data.model.StaffRecord
import com.spiraldine.owner.data.util.RevenueCalculator
import com.spiraldine.owner.theme.*
import com.spiraldine.owner.ui.components.OwnerCard
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OwnerStaffScreen(
    staffList: List<StaffRecord>,
    onBack: () -> Unit,
    onInviteStaff: suspend (String, String, String, String, String) -> Result<StaffInviteResult> = { name, email, _, role, _ ->
        Result.success(
            StaffInviteResult(
                success = true,
                fullName = name,
                email = email,
                role = role
            )
        )
    },
    onRequestActivationLink: suspend (StaffRecord) -> Result<String> = { Result.failure(UnsupportedOperationException("Unavailable")) },
    onUpdateStaff: (String, String, String, String, String) -> Unit = { _, _, _, _, _ -> },
    onToggleStatus: (String, Boolean) -> Unit = { _, _ -> },
    onArchiveStaff: (String) -> Unit = {} ,
    shiftClosingRequests: List<ShiftClosingRequestRecord> = emptyList(),
    onApproveShiftClosing: (String, String) -> Unit = { _, _ -> },
    onRejectShiftClosing: (String, String) -> Unit = { _, _ -> },
    // Legacy compatibility signature
    onAddStaff: (String, String, String, String) -> Unit = { _, _, _, _ -> }
) {
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    var activeSection by remember { mutableStateOf("roster") } // "roster" or "shift_approvals"
    var searchQuery by remember { mutableStateOf("") }
    var selectedRole by remember { mutableStateOf("All") }
    var selectedStatus by remember { mutableStateOf("All") }

    val pendingShiftCount = shiftClosingRequests.count { it.status.equals("pending", true) }

    // Dialog states
    var showInviteDialog by remember { mutableStateOf(false) }
    var isInviteSubmitting by remember { mutableStateOf(false) }
    var inviteError by remember { mutableStateOf<String?>(null) }
    var inviteSuccessResult by remember { mutableStateOf<StaffInviteResult?>(null) }
    var editingStaff by remember { mutableStateOf<StaffRecord?>(null) }
    var staffToArchive by remember { mutableStateOf<StaffRecord?>(null) }

    val roleOptions = listOf(
        "All" to "All Staff",
        "waiter" to "Waiters",
        "kitchen" to "Kitchen/Chefs",
        "manager" to "Managers",
        "cashier" to "Cashiers",
        "reception" to "Reception",
        "admin" to "Admins"
    )

    val statusOptions = listOf("All", "active", "invited", "suspended", "archived")

    // Filter staff
    val filteredStaff = staffList.filter { s ->
        val matchesSearch = searchQuery.isBlank() ||
                s.name.contains(searchQuery, ignoreCase = true) ||
                s.email.contains(searchQuery, ignoreCase = true) ||
                s.phone.contains(searchQuery, ignoreCase = true) ||
                s.department.contains(searchQuery, ignoreCase = true)
        val matchesRole = selectedRole == "All" || s.role.equals(selectedRole, ignoreCase = true)
        val matchesStatus = selectedStatus == "All" || s.status.equals(selectedStatus, ignoreCase = true)
        matchesSearch && matchesRole && matchesStatus
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Staff Management", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
                        Text("${staffList.count { it.active }} active team members", fontSize = 11.sp, color = TextSecondary)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                    }
                },
                actions = {
                    IconButton(onClick = {
                        inviteError = null
                        showInviteDialog = true
                    }) {
                        Icon(Icons.Default.PersonAdd, contentDescription = "Invite Staff", tint = TerracottaOrange)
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
            // Section Switcher: Team Roster vs Shift Closing Approvals
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceWhite)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val rosterSelected = activeSection == "roster"
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (rosterSelected) TerracottaOrange else CreamBeige,
                    border = BorderStroke(1.dp, if (rosterSelected) TerracottaOrange else DividerStroke),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { activeSection = "roster" }
                ) {
                    Text(
                        "Team Roster (${staffList.size})",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (rosterSelected) Color.White else TextPrimary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
                val approvalsSelected = activeSection == "shift_approvals"
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (approvalsSelected) TerracottaOrange else if (pendingShiftCount > 0) WarningYellowLight else CreamBeige,
                    border = BorderStroke(
                        1.dp,
                        if (approvalsSelected) TerracottaOrange else if (pendingShiftCount > 0) WarningYellow else DividerStroke
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { activeSection = "shift_approvals" }
                ) {
                    Text(
                        if (pendingShiftCount > 0) "Shift Approvals ($pendingShiftCount Pending)" else "Shift Approvals (${shiftClosingRequests.size})",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (approvalsSelected) Color.White else TextPrimary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
            HorizontalDivider(color = DividerStroke)

            if (activeSection == "shift_approvals") {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        ShiftClosingApprovalsSection(
                            requests = shiftClosingRequests,
                            onApprove = onApproveShiftClosing,
                            onReject = onRejectShiftClosing
                        )
                    }
                }
            } else {
            // Search Input
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search by name, email, role...", fontSize = 12.sp) },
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

            // Role Filter Chips (wrapping grid)
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                roleOptions.forEach { (key, label) ->
                    FilterChip(
                        selected = selectedRole == key,
                        onClick = { selectedRole = key },
                        label = { Text(label, fontSize = 11.sp, fontWeight = if (selectedRole == key) FontWeight.Bold else FontWeight.Normal) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = TerracottaOrange,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }

            // Status Filter Chips (wrapping grid)
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                statusOptions.forEach { st ->
                    val label = when (st) {
                        "All" -> "All Status"
                        "active" -> "Active"
                        "invited" -> "Invited"
                        "suspended" -> "Suspended"
                        "archived" -> "Archived"
                        else -> st
                    }
                    FilterChip(
                        selected = selectedStatus == st,
                        onClick = { selectedStatus = st },
                        label = { Text(label, fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = TextPrimary,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Staff Roster List
            if (filteredStaff.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Group, contentDescription = null, modifier = Modifier.size(48.dp), tint = TextSecondary.copy(alpha = 0.5f))
                        Text("No staff members found", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary)
                        Text("Try adjusting your role or status filter", fontSize = 12.sp, color = TextSecondary)
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filteredStaff, key = { it.id }) { staff ->
                        OwnerCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    when (staff.role.lowercase()) {
                                                        "kitchen" -> WarningYellowLight
                                                        "manager" -> InfoBlueLight
                                                        else -> TerracottaOrangeLight
                                                    }
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                staff.name.take(1).uppercase(),
                                                fontWeight = FontWeight.Bold,
                                                color = when (staff.role.lowercase()) {
                                                    "kitchen" -> WarningYellow
                                                    "manager" -> InfoBlue
                                                    else -> TerracottaOrange
                                                },
                                                fontSize = 15.sp
                                            )
                                        }

                                        Column {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text(staff.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                                Surface(
                                                    color = when (staff.role.lowercase()) {
                                                        "manager" -> InfoBlue.copy(alpha = 0.15f)
                                                        "kitchen" -> WarningYellow.copy(alpha = 0.15f)
                                                        else -> TerracottaOrange.copy(alpha = 0.15f)
                                                    },
                                                    shape = RoundedCornerShape(6.dp)
                                                ) {
                                                    Text(
                                                        staff.role.replaceFirstChar { it.uppercaseChar() },
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = when (staff.role.lowercase()) {
                                                            "manager" -> InfoBlue
                                                            "kitchen" -> WarningYellow
                                                            else -> TerracottaOrange
                                                        },
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }

                                            Text(
                                                if (staff.email.isNotBlank()) staff.email else (if (staff.phone.isNotBlank()) staff.phone else "No contact email"),
                                                fontSize = 11.sp,
                                                color = TextSecondary
                                            )
                                        }
                                    }

                                    // Status Badge & Toggle
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = when (staff.status.lowercase()) {
                                            "active" -> SuccessGreen.copy(alpha = 0.15f)
                                            "suspended" -> DangerRed.copy(alpha = 0.15f)
                                            "invited" -> WarningYellow.copy(alpha = 0.15f)
                                            else -> TextSecondary.copy(alpha = 0.15f)
                                        }
                                    ) {
                                        Text(
                                            staff.status.replaceFirstChar { it.uppercaseChar() },
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = when (staff.status.lowercase()) {
                                                "active" -> SuccessGreen
                                                "suspended" -> DangerRed
                                                "invited" -> WarningYellow
                                                else -> TextSecondary
                                            },
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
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
                                    FlowRow(
                                        modifier = Modifier.weight(1f),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        if (staff.status.equals("invited", ignoreCase = true)) {
                                            OutlinedButton(
                                                onClick = {
                                                    coroutineScope.launch {
                                                        val res = onRequestActivationLink(staff)
                                                        res.onSuccess { link ->
                                                            inviteSuccessResult = StaffInviteResult(
                                                                success = true,
                                                                employeeId = staff.id,
                                                                fullName = staff.name,
                                                                email = staff.email,
                                                                role = staff.role,
                                                                activationLink = link,
                                                                token = staff.activationToken,
                                                                emailSent = false
                                                            )
                                                        }.onFailure { err ->
                                                            Toast.makeText(
                                                                context,
                                                                err.message ?: "Unable to build activation link",
                                                                Toast.LENGTH_SHORT
                                                            ).show()
                                                        }
                                                    }
                                                },
                                                shape = RoundedCornerShape(8.dp),
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                                border = BorderStroke(1.dp, InfoBlue.copy(alpha = 0.4f))
                                            ) {
                                                Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(13.dp), tint = InfoBlue)
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("Link", fontSize = 11.sp, color = InfoBlue, fontWeight = FontWeight.SemiBold)
                                            }
                                        }

                                        OutlinedButton(
                                            onClick = { editingStaff = staff },
                                            shape = RoundedCornerShape(8.dp),
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                        ) {
                                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(13.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Edit", fontSize = 11.sp)
                                        }

                                        OutlinedButton(
                                            onClick = { onToggleStatus(staff.id, staff.active) },
                                            shape = RoundedCornerShape(8.dp),
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                        ) {
                                            Icon(
                                                if (staff.active) Icons.Default.Block else Icons.Default.CheckCircle,
                                                contentDescription = null,
                                                modifier = Modifier.size(13.dp),
                                                tint = if (staff.active) WarningYellow else SuccessGreen
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(if (staff.active) "Suspend" else "Activate", fontSize = 11.sp)
                                        }
                                    }

                                    IconButton(onClick = { staffToArchive = staff }) {
                                        Icon(Icons.Default.Archive, contentDescription = "Archive", tint = TextSecondary, modifier = Modifier.size(18.dp))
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

    // Invite Employee Dialog
    if (showInviteDialog) {
        InviteEmployeeDialog(
            isSubmitting = isInviteSubmitting,
            submitError = inviteError,
            onDismiss = {
                if (!isInviteSubmitting) {
                    showInviteDialog = false
                    inviteError = null
                }
            },
            onInvite = { name, email, phone, role, dept ->
                if (!isInviteSubmitting) {
                    inviteError = null
                    isInviteSubmitting = true
                    coroutineScope.launch {
                        val result = onInviteStaff(name, email, phone, role, dept)
                        isInviteSubmitting = false
                        result.onSuccess { created ->
                            showInviteDialog = false
                            inviteSuccessResult = created
                        }.onFailure { err ->
                            inviteError = err.message ?: "Failed to create staff invitation."
                        }
                    }
                }
            }
        )
    }

    // Invitation Success Dialog with Copy & Share Activation Link
    if (inviteSuccessResult != null) {
        InviteSuccessDialog(
            result = inviteSuccessResult!!,
            onDismiss = { inviteSuccessResult = null }
        )
    }

    // Edit Employee Dialog
    if (editingStaff != null) {
        EditEmployeeDialog(
            staff = editingStaff!!,
            onDismiss = { editingStaff = null },
            onSave = { id, name, role, dept, phone ->
                onUpdateStaff(id, name, role, dept, phone)
                editingStaff = null
            }
        )
    }

    // Archive Employee Confirmation Dialog
    if (staffToArchive != null) {
        AlertDialog(
            onDismissRequest = { staffToArchive = null },
            title = { Text("Archive ${staffToArchive?.name}?", fontWeight = FontWeight.Bold, fontSize = 15.sp) },
            text = { Text("This will revoke system access for this team member and move their record to the archive roster.", fontSize = 13.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        staffToArchive?.id?.let { onArchiveStaff(it) }
                        staffToArchive = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
                ) {
                    Text("Archive", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { staffToArchive = null }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InviteEmployeeDialog(
    isSubmitting: Boolean = false,
    submitError: String? = null,
    onDismiss: () -> Unit,
    onInvite: (String, String, String, String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var role by remember { mutableStateOf("waiter") }
    var department by remember { mutableStateOf("") }
    var roleMenuExpanded by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }

    val roleOptions = StaffInviteHelper.ROLE_OPTIONS
    val activeError = localError ?: submitError

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = SurfaceWhite,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header row: "Invite New Employee" + Close (X)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Invite New Employee",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = TextPrimary
                    )
                    IconButton(
                        onClick = onDismiss,
                        enabled = !isSubmitting,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Close",
                            tint = TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Emerald Info Callout matching Web UI
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFFECFDF5),
                    border = BorderStroke(1.dp, Color(0xFFA7F3D0)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            Icons.Outlined.MailOutline,
                            contentDescription = null,
                            tint = Color(0xFF059669),
                            modifier = Modifier
                                .size(16.dp)
                                .padding(top = 1.dp)
                        )
                        Text(
                            "An invitation record will be created. A secure direct activation link will be generated for the employee to set their password.",
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFF047857)
                        )
                    }
                }

                if (!activeError.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = DangerRed.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, DangerRed.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            activeError,
                            fontSize = 11.5.sp,
                            color = DangerRed,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Full Name *", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it; localError = null },
                        placeholder = { Text("Enter full name", fontSize = 13.sp, color = TextSecondary) },
                        enabled = !isSubmitting,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Email Address *", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it; localError = null },
                        placeholder = { Text("employee@example.com", fontSize = 13.sp, color = TextSecondary) },
                        enabled = !isSubmitting,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Phone Number *", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it; localError = null },
                        placeholder = { Text("Enter mobile number", fontSize = 13.sp, color = TextSecondary) },
                        enabled = !isSubmitting,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Assigned Role *", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    ExposedDropdownMenuBox(
                        expanded = roleMenuExpanded,
                        onExpandedChange = { if (!isSubmitting) roleMenuExpanded = !roleMenuExpanded }
                    ) {
                        OutlinedTextField(
                            value = StaffInviteHelper.roleLabel(role),
                            onValueChange = {},
                            readOnly = true,
                            enabled = !isSubmitting,
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = roleMenuExpanded)
                            },
                            modifier = Modifier
                                .menuAnchor()
                                .fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp)
                        )
                        ExposedDropdownMenu(
                            expanded = roleMenuExpanded,
                            onDismissRequest = { roleMenuExpanded = false }
                        ) {
                            roleOptions.forEach { (value, label) ->
                                DropdownMenuItem(
                                    text = { Text(label, fontSize = 13.sp) },
                                    onClick = {
                                        role = value
                                        roleMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Department (optional)", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    OutlinedTextField(
                        value = department,
                        onValueChange = { department = it },
                        placeholder = { Text("e.g. Service, Kitchen", fontSize = 13.sp, color = TextSecondary) },
                        enabled = !isSubmitting,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    )
                }

                HorizontalDivider(color = DividerStroke, modifier = Modifier.padding(top = 4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        enabled = !isSubmitting,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, DividerStroke),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                    ) {
                        Text("Cancel", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                    Button(
                        onClick = {
                            val validation = StaffInviteHelper.validateInviteInput(name, email, phone, role)
                            if (validation != null) {
                                localError = validation
                            } else {
                                localError = null
                                onInvite(name.trim(), email.trim(), phone.trim(), role, department.trim())
                            }
                        },
                        enabled = !isSubmitting,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = TerracottaOrange),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                    ) {
                        if (isSubmitting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = Color.White,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Sending...", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                        } else {
                            Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Send Invitation", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun InviteSuccessDialog(
    result: StaffInviteResult,
    onDismiss: () -> Unit
) {
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current
    var copied by remember(result.activationLink) { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = SurfaceWhite,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Staff Invitation Created", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = TextPrimary)
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondary, modifier = Modifier.size(18.dp))
                    }
                }

                // Summary card
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFFECFDF5),
                    border = BorderStroke(1.dp, Color(0xFFA7F3D0)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFD1FAE5)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = Color(0xFF059669), modifier = Modifier.size(20.dp))
                        }
                        Column {
                            Text(result.fullName, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary)
                            Text(
                                "${StaffInviteHelper.roleLabel(result.role)} • Pending Activation",
                                fontSize = 11.5.sp,
                                color = Color(0xFF047857),
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                if (result.emailSent) "Email dispatched to ${result.email}" else "Share the direct link below so they can set their password",
                                fontSize = 10.5.sp,
                                color = TextSecondary
                            )
                        }
                    }
                }

                Text(
                    "DIRECT ACTIVATION LINK",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextSecondary,
                    letterSpacing = 0.6.sp
                )
                Text(
                    "Share this link with ${result.fullName} (${result.email}) so they can set their password and log in:",
                    fontSize = 11.5.sp,
                    color = TextSecondary,
                    lineHeight = 16.sp
                )

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = BackgroundLight,
                    border = BorderStroke(1.dp, DividerStroke),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        result.activationLink,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = TextPrimary,
                        modifier = Modifier.padding(12.dp)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            clipboardManager.setText(AnnotatedString(result.activationLink))
                            copied = true
                            Toast.makeText(context, "Activation link copied!", Toast.LENGTH_SHORT).show()
                        },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, DividerStroke),
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                    ) {
                        Icon(
                            if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                            tint = if (copied) SuccessGreen else TextPrimary
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            if (copied) "Copied!" else "Copy Link",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (copied) SuccessGreen else TextPrimary
                        )
                    }

                    Button(
                        onClick = {
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "SpiralDine Staff Invitation")
                                putExtra(
                                    Intent.EXTRA_TEXT,
                                    "Hi ${result.fullName}, join the team on SpiralDine as ${StaffInviteHelper.roleLabel(result.role)}. Activate your account here: ${result.activationLink}"
                                )
                            }
                            context.startActivity(Intent.createChooser(sendIntent, "Share Activation Link"))
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = TerracottaOrange),
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }

                HorizontalDivider(color = DividerStroke)

                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text("Done", fontWeight = FontWeight.Bold, color = TextPrimary)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditEmployeeDialog(
    staff: StaffRecord,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String) -> Unit
) {
    var name by remember { mutableStateOf(staff.name) }
    var phone by remember { mutableStateOf(staff.phone) }
    var role by remember { mutableStateOf(staff.role) }
    var department by remember { mutableStateOf(staff.department) }

    val roles = listOf("waiter", "kitchen", "manager", "cashier", "reception", "admin")

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = SurfaceWhite,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Edit Team Member", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Full Name") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Phone Number") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                Text("Role", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    roles.forEach { r ->
                        FilterChip(
                            selected = role == r,
                            onClick = { role = r },
                            label = { Text(r.replaceFirstChar { it.uppercase() }) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = TerracottaOrange,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }

                OutlinedTextField(
                    value = department,
                    onValueChange = { department = it },
                    label = { Text("Department") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = TextSecondary)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (name.isNotBlank()) {
                                onSave(staff.id, name.trim(), role, department, phone.trim())
                            }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShiftClosingApprovalsSection(
    requests: List<ShiftClosingRequestRecord>,
    onApprove: (String, String) -> Unit,
    onReject: (String, String) -> Unit
) {
    var filterTab by remember { mutableStateOf("pending") } // pending, approved, all
    var revisionTarget by remember { mutableStateOf<ShiftClosingRequestRecord?>(null) }
    var revisionNotes by remember { mutableStateOf("") }

    val pendingCount = requests.count { it.status.equals("pending", true) }
    val approvedCount = requests.count { it.status.equals("approved", true) || it.status.equals("closed", true) }

    val visibleRequests = remember(requests, filterTab) {
        when (filterTab) {
            "pending" -> requests.filter { it.status.equals("pending", true) }
            "approved" -> requests.filter { it.status.equals("approved", true) || it.status.equals("closed", true) }
            else -> requests
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OwnerCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = WarningYellowLight,
                        border = BorderStroke(1.dp, WarningYellow.copy(alpha = 0.35f)),
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Outlined.AssignmentTurnedIn,
                                contentDescription = null,
                                tint = Color(0xFFB45309),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                "Staff Shift Closing & Cash Handover Approvals",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = TextPrimary
                            )
                            if (pendingCount > 0) {
                                Surface(
                                    color = WarningYellowLight,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, WarningYellow)
                                ) {
                                    Text(
                                        "$pendingCount Pending Approval",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF92400E),
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            } else {
                                Surface(
                                    color = SuccessGreenLight,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, ForestGreen.copy(alpha = 0.3f))
                                ) {
                                    Text(
                                        "All Shifts Balanced",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = ForestGreen,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            "Review waiter shift sign-off summaries, collect physical cash drawer handovers, and approve end-of-shift checkouts.",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    }
                }

                // Segmented Filter Pill Strip: Pending (N) | Approved (M) | All (T)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = CreamBeige,
                    border = BorderStroke(1.dp, DividerStroke),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    FlowRow(
                        modifier = Modifier.padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(
                            "pending" to "Pending ($pendingCount)",
                            "approved" to "Approved ($approvedCount)",
                            "all" to "All (${requests.size})"
                        ).forEach { (key, label) ->
                            val selected = filterTab == key
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (selected) SurfaceWhite else Color.Transparent,
                                border = if (selected) BorderStroke(1.dp, DividerStroke) else null,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { filterTab = key }
                            ) {
                                Text(
                                    label,
                                    fontSize = 11.sp,
                                    fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    color = if (selected) TextPrimary else TextSecondary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = DividerStroke)

                if (visibleRequests.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = CreamBeige.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, DividerStroke),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                tint = ForestGreen,
                                modifier = Modifier.size(28.dp)
                            )
                            Text(
                                "No shift closing requests in this view",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Text(
                                "No staff members are currently waiting for shift sign-off. When a waiter submits their daily report, it will appear here in real time.",
                                fontSize = 11.sp,
                                color = TextSecondary,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                }
            }
        }

        if (visibleRequests.isNotEmpty()) {
            visibleRequests.forEach { req ->
                val statusLower = req.status.lowercase()
                val statusColor = when (statusLower) {
                    "pending" -> WarningYellow
                    "approved", "closed" -> SuccessGreen
                    else -> DangerRed
                }
                OwnerCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(req.staffName, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                Text(
                                    "${req.role.replaceFirstChar { it.uppercase() }} • ${req.createdAt.take(16).replace("T", " ")}",
                                    fontSize = 11.sp,
                                    color = TextSecondary
                                )
                            }
                            Surface(
                                color = statusColor.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.4f))
                            ) {
                                Text(
                                    statusLower.uppercase(),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = statusColor,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = CreamBeige,
                            border = BorderStroke(1.dp, DividerStroke),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Cash Handover", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                    Text(RevenueCalculator.formatPaise(req.report.cashTotal), fontSize = 13.sp, fontWeight = FontWeight.Black, color = ForestGreen)
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("UPI: ${RevenueCalculator.formatPaise(req.report.upiTotal)}", fontSize = 11.sp, color = TextSecondary)
                                    Text("Card: ${RevenueCalculator.formatPaise(req.report.cardTotal)}", fontSize = 11.sp, color = TextSecondary)
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Total Sales: ${RevenueCalculator.formatPaise(req.report.revenue)}", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                                    Text("Orders: ${req.report.ordersDelivered} • Tips: ${RevenueCalculator.formatPaise(req.report.tips)}", fontSize = 11.sp, color = TextSecondary)
                                }
                            }
                        }

                        if (req.notes.isNotBlank()) {
                            Text("Staff Notes: ${req.notes}", fontSize = 11.sp, color = TextSecondary)
                        }
                        if (!req.reviewedBy.isNullOrBlank()) {
                            Text(
                                "Reviewed by ${req.reviewedBy}${if (req.reviewNotes.isNotBlank()) ": ${req.reviewNotes}" else ""}",
                                fontSize = 11.sp,
                                color = TextSecondary,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        if (statusLower == "pending") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        revisionTarget = req
                                        revisionNotes = ""
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, DangerRed)
                                ) {
                                    Text("Request Revision", fontSize = 11.sp, color = DangerRed, fontWeight = FontWeight.Bold)
                                }
                                Button(
                                    onClick = { onApprove(req.id, "Cash handover approved") },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)
                                ) {
                                    Text("Approve Shift", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (revisionTarget != null) {
        Dialog(onDismissRequest = { revisionTarget = null }) {
            Surface(shape = RoundedCornerShape(16.dp), color = SurfaceWhite, modifier = Modifier.padding(12.dp)) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Request Shift Revision", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
                    Text("Specify what ${revisionTarget?.staffName} should recount or clarify.", fontSize = 12.sp, color = TextSecondary)
                    OutlinedTextField(
                        value = revisionNotes,
                        onValueChange = { revisionNotes = it },
                        label = { Text("Revision Reason *") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { revisionTarget = null }) { Text("Cancel", color = TextSecondary) }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = {
                                val target = revisionTarget
                                if (target != null && revisionNotes.isNotBlank()) {
                                    onReject(target.id, revisionNotes.trim())
                                    revisionTarget = null
                                }
                            },
                            enabled = revisionNotes.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
                        ) {
                            Text("Send Revision", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
