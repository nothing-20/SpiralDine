package com.spiraldine.kitchen.ui.kds

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.kitchen.data.model.KdsOrderWithItems
import com.spiraldine.kitchen.theme.*
import com.spiraldine.kitchen.ui.components.OrderCard

data class ColumnDef(
    val status: String,
    val title: String,
    val icon: ImageVector,
    val color: Color
)

val KDS_COLUMNS = listOf(
    ColumnDef("NEW", "New Orders", Icons.Default.NewReleases, InfoBlue),
    ColumnDef("PREPARING", "Preparing", Icons.Default.OutdoorGrill, WarningAmber),
    ColumnDef("PARTIALLY_READY", "Partially Ready", Icons.Default.HourglassTop, KitchenOrange),
    ColumnDef("READY", "Ready to Serve", Icons.Default.CheckCircle, SuccessGreen)
)

@Composable
fun KdsColumnView(
    orders: List<KdsOrderWithItems>,
    filterStation: String = "ALL",
    currentTimeMs: Long = System.currentTimeMillis(),
    onUpdateItemStatus: ((orderId: String, orderItemId: String, newStatus: String, currentStatus: String) -> Unit)? = null,
    onBulkUpdateStatus: ((orderId: String, itemIds: List<String>, newStatus: String) -> Unit)? = null,
    onSelectOrder: (KdsOrderWithItems) -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()

    Row(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .horizontalScroll(scrollState),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        KDS_COLUMNS.forEach { col ->
            val columnOrders = orders.filter { it.status.equals(col.status, ignoreCase = true) }

            KdsStatusColumn(
                columnDef = col,
                orders = columnOrders,
                filterStation = filterStation,
                currentTimeMs = currentTimeMs,
                onUpdateItemStatus = onUpdateItemStatus,
                onBulkUpdateStatus = onBulkUpdateStatus,
                onSelectOrder = onSelectOrder,
                modifier = Modifier
                    .widthIn(min = 320.dp, max = 360.dp)
                    .fillMaxHeight()
            )
        }
    }
}

@Composable
fun KdsStatusColumn(
    columnDef: ColumnDef,
    orders: List<KdsOrderWithItems>,
    filterStation: String,
    currentTimeMs: Long,
    onUpdateItemStatus: ((orderId: String, orderItemId: String, newStatus: String, currentStatus: String) -> Unit)? = null,
    onBulkUpdateStatus: ((orderId: String, itemIds: List<String>, newStatus: String) -> Unit)? = null,
    onSelectOrder: (KdsOrderWithItems) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = KitchenDarkSurface.copy(alpha = 0.6f),
        border = BorderStroke(1.dp, KitchenBorder),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp)
        ) {
            // Column Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background(columnDef.color, shape = CircleShape)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = columnDef.title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextLight
                    )
                }

                Surface(
                    color = columnDef.color.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = "${orders.size}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = columnDef.color,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }

            if (orders.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No orders in queue",
                        fontSize = 12.sp,
                        color = TextMuted
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    items(
                        items = orders,
                        key = { it.orderId }
                    ) { orderWithItems ->
                        OrderCard(
                            orderWithItems = orderWithItems,
                            filterStation = filterStation,
                            currentTimeMs = currentTimeMs,
                            onUpdateItemStatus = onUpdateItemStatus,
                            onBulkUpdateStatus = onBulkUpdateStatus,
                            onClick = { onSelectOrder(orderWithItems) }
                        )
                    }
                }
            }
        }
    }
}
