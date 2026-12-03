package com.spiraldine.owner.ui.screens

import android.content.Context
import android.content.Intent
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.spiraldine.owner.data.model.BusinessReportsBuilder
import com.spiraldine.owner.data.model.ReportTablePayload
import com.spiraldine.owner.theme.*
import com.spiraldine.owner.ui.components.OwnerCard
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val RepForest = Color(0xFF12352D)
private val RepCoral = Color(0xFFC9533B)
private val RepGreen = Color(0xFF16845B)
private val RepInk = Color(0xFF17202A)
private val RepMuted = Color(0xFF6B7280)
private val RepBorder = Color(0xFFE5E7EB)
private val RepSand = Color(0xFFF8F6F2)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OwnerReportsScreen(
    initialPayload: ReportTablePayload,
    onBack: () -> Unit,
    onBuildReport: (String, String, String, String) -> ReportTablePayload,
    onExportNotice: (String) -> Unit = {}
) {
    val context = LocalContext.current

    var selectedReport by remember { mutableStateOf("sales") }
    var datePreset by remember { mutableStateOf("month") }
    var customStartDate by remember { mutableStateOf("") }
    var customEndDate by remember { mutableStateOf("") }
    var payload by remember(initialPayload) { mutableStateOf(initialPayload) }

    val refreshReport = { type: String, preset: String, cStart: String, cEnd: String ->
        payload = onBuildReport(type, preset, cStart, cEnd)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Reports & Business Exports", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = RepInk)
                        Text("${payload.rows.size} records generated", fontSize = 11.sp, color = RepMuted)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = RepInk)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SurfaceWhite)
            )
        },
        containerColor = BackgroundLight
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Header Banner + Export Buttons (CSV, Excel, Print / PDF)
            item {
                OwnerCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(RepForest),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Outlined.TableChart, contentDescription = null, tint = RepCoral, modifier = Modifier.size(22.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Reports & Business Exports", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = RepInk)
                                Text(
                                    "Generate, filter, and export comprehensive business, financial, inventory, and compliance reports.",
                                    fontSize = 11.sp,
                                    color = RepMuted
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                                    val filename = "SpiralDine_${selectedReport}_Report_$today.csv"
                                    val csv = BusinessReportsBuilder.toCsvString(payload.headers, payload.rows)
                                    shareReportFile(context, filename, "text/csv", csv)
                                    onExportNotice("CSV Report generated and ready to save/share")
                                },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, RepBorder),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null, tint = RepForest, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Export CSV", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = RepInk, maxLines = 1)
                            }

                            OutlinedButton(
                                onClick = {
                                    val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                                    val filename = "SpiralDine_${selectedReport}_Report_$today.xls"
                                    val xml = BusinessReportsBuilder.toExcelXmlString(payload.title, payload.headers, payload.rows)
                                    shareReportFile(context, filename, "application/vnd.ms-excel", xml)
                                    onExportNotice("Excel Report generated and ready to save/share")
                                },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, RepBorder),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.GridOn, contentDescription = null, tint = RepGreen, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Export Excel", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = RepInk, maxLines = 1)
                            }

                            Button(
                                onClick = {
                                    printHtmlReport(context, payload)
                                    onExportNotice("Opening Print / Save as PDF preview")
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = RepForest),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Print, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Print / PDF", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
                            }
                        }
                    }
                }
            }

            // 2. Select Report Type (12-Tile Grid matching Web 12 cards)
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = SurfaceWhite,
                    border = BorderStroke(1.dp, RepBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "SELECT REPORT TYPE",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = RepMuted
                        )
                        val rowsOf2 = BusinessReportsBuilder.REPORT_OPTIONS.chunked(2)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            rowsOf2.forEach { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    pair.forEach { (id, label) ->
                                        val isSelected = selectedReport == id
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (isSelected) RepForest else RepSand,
                                            border = BorderStroke(1.dp, if (isSelected) RepForest else RepBorder),
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable {
                                                    selectedReport = id
                                                    refreshReport(id, datePreset, customStartDate, customEndDate)
                                                }
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(12.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(
                                                    imageVector = reportTypeIcon(id),
                                                    contentDescription = null,
                                                    tint = if (isSelected) RepCoral else RepMuted,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text(
                                                    label,
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isSelected) Color.White else RepInk,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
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

            // 3. Date Range Filter Bar
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = SurfaceWhite,
                    border = BorderStroke(1.dp, RepBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Date Range:", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = RepMuted)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(BusinessReportsBuilder.DATE_RANGE_PRESETS) { (id, label) ->
                                    val sel = datePreset == id
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (sel) RepCoral else RepSand,
                                        modifier = Modifier.clickable {
                                            datePreset = id
                                            refreshReport(selectedReport, id, customStartDate, customEndDate)
                                        }
                                    ) {
                                        Text(
                                            label,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (sel) Color.White else RepMuted,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if (datePreset == "custom") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = customStartDate,
                                    onValueChange = {
                                        customStartDate = it
                                        refreshReport(selectedReport, datePreset, it, customEndDate)
                                    },
                                    label = { Text("Start (YYYY-MM-DD)", fontSize = 10.sp) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp)
                                )
                                Text("to", fontSize = 11.sp, color = RepMuted)
                                OutlinedTextField(
                                    value = customEndDate,
                                    onValueChange = {
                                        customEndDate = it
                                        refreshReport(selectedReport, datePreset, customStartDate, it)
                                    },
                                    label = { Text("End (YYYY-MM-DD)", fontSize = 10.sp) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 4. Report Data Table Preview Card
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = SurfaceWhite,
                    border = BorderStroke(1.dp, RepBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        // Header bar: Report Title + "X records generated"
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(RepSand)
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.Description, contentDescription = null, tint = RepCoral, modifier = Modifier.size(16.dp))
                                Text(
                                    payload.title,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = RepInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                "${payload.rows.size} records generated",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = RepMuted
                            )
                        }
                        HorizontalDivider(color = RepBorder)

                        if (payload.rows.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(30.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFFF3F4F6)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Outlined.Inbox, contentDescription = null, tint = RepMuted, modifier = Modifier.size(20.dp))
                                }
                                Text("No records found for selected period", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = RepInk)
                                Text(
                                    "Adjust the date range or filters above to generate report rows.",
                                    fontSize = 11.5.sp,
                                    color = RepMuted,
                                    textAlign = TextAlign.Center
                                )
                            }
                        } else {
                            val hScroll = rememberScrollState()
                            val colWidth = 118.dp
                            Column(modifier = Modifier.horizontalScroll(hScroll)) {
                                // Table Header Row (#12352D Dark Green)
                                Row(
                                    modifier = Modifier
                                        .background(RepForest)
                                        .padding(vertical = 10.dp, horizontal = 8.dp)
                                ) {
                                    payload.headers.forEachIndexed { idx, header ->
                                        Text(
                                            text = header,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .width(if (idx == 0) 152.dp else colWidth)
                                                .padding(horizontal = 6.dp)
                                        )
                                    }
                                }

                                // Table Body Rows (up to 150 rendered inline for smooth scrolling, full dataset exported)
                                val displayRows = payload.rows.take(150)
                                displayRows.forEachIndexed { rowIdx, cells ->
                                    Row(
                                        modifier = Modifier
                                            .background(if (rowIdx % 2 == 0) Color.White else Color(0xFFFAF9F7))
                                            .padding(vertical = 9.dp, horizontal = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        cells.forEachIndexed { cellIdx, value ->
                                            Text(
                                                text = value,
                                                fontSize = 11.sp,
                                                color = RepInk,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier
                                                    .width(if (cellIdx == 0) 152.dp else colWidth)
                                                    .padding(horizontal = 6.dp)
                                            )
                                        }
                                    }
                                    HorizontalDivider(color = RepBorder.copy(alpha = 0.6f))
                                }

                                if (payload.rows.size > 150) {
                                    Text(
                                        "Showing first 150 of ${payload.rows.size} rows. Use Export CSV / Excel for full dataset.",
                                        fontSize = 10.5.sp,
                                        color = RepMuted,
                                        modifier = Modifier.padding(12.dp)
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

private fun reportTypeIcon(id: String): ImageVector {
    return when (id) {
        "sales" -> Icons.Default.CurrencyRupee
        "restaurant" -> Icons.Outlined.Apartment
        "orders" -> Icons.Outlined.ShoppingBag
        "inventory" -> Icons.Outlined.Inventory2
        "customers" -> Icons.Outlined.PeopleOutline
        "staff" -> Icons.Outlined.Badge
        "reservations" -> Icons.Outlined.EventAvailable
        "feedback" -> Icons.Outlined.ChatBubbleOutline
        "payments" -> Icons.Outlined.CreditCard
        "discounts" -> Icons.Outlined.Percent
        "cancellations" -> Icons.Outlined.Cancel
        "tax" -> Icons.Outlined.ReceiptLong
        else -> Icons.Outlined.Description
    }
}

private fun shareReportFile(context: Context, filename: String, mimeType: String, content: String) {
    try {
        val reportsDir = File(context.cacheDir, "reports").apply { mkdirs() }
        val file = File(reportsDir, filename)
        file.writeText(content, Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, filename)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Export $filename"))
    } catch (_: Exception) {
    }
}

private fun printHtmlReport(context: Context, payload: ReportTablePayload) {
    try {
        val webView = WebView(context)
        val html = BusinessReportsBuilder.toPrintableHtml(payload)
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                val printMgr = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
                val adapter = view?.createPrintDocumentAdapter(payload.title) ?: return
                printMgr.print(payload.title, adapter, PrintAttributes.Builder().build())
            }
        }
        webView.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
    } catch (_: Exception) {
    }
}
