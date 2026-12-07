package com.spiraldine.kitchen.ui.kds

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FiberNew
import androidx.compose.material.icons.filled.LocalDining
import androidx.compose.material.icons.filled.PauseCircle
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
import com.spiraldine.kitchen.data.model.KitchenMetricsCalculator
import com.spiraldine.kitchen.data.model.OrderOperationalMeta
import com.spiraldine.kitchen.theme.BorderLight
import com.spiraldine.kitchen.theme.CreamBeige
import com.spiraldine.kitchen.theme.ForestGreen
import com.spiraldine.kitchen.theme.InfoBlue
import com.spiraldine.kitchen.theme.SuccessGreen
import com.spiraldine.kitchen.theme.SurfaceWhite
import com.spiraldine.kitchen.theme.TerracottaOrange
import com.spiraldine.kitchen.theme.TextMuted
import com.spiraldine.kitchen.theme.TextPrimary
import com.spiraldine.kitchen.theme.WarningAmber
import com.spiraldine.kitchen.ui.components.OrderCard

data class ColumnDef(
    val status: String,
    val title: String,
    val icon: ImageVector,
    val color: Color
)

@Composable
fun KdsColumnView(
    orders: List<KdsOrderWithItems>,
    filterStation: String = "ALL",
    currentTimeMs: Long = System.currentTimeMillis(),
    onUpdateItemStatus: ((orderId: String, orderItemId: String, newStatus: String, currentStatus: String) -> Unit)? = null,
    onBulkUpdateStatus: ((orderId: String, itemIds: List<String>, newStatus: String) -> Unit)? = null,
    onOrderClick: (KdsOrderWithItems) -> Unit,
    modifier: Modifier = Modifier,
    orderMetaMap: Map<String, OrderOperationalMeta> = emptyMap()
) {
    val columns = listOf(
        ColumnDef("NEW", "New Orders", Icons.Default.FiberNew, TerracottaOrange),
        ColumnDef("PREPARING", "Preparing", Icons.Default.LocalDining, ForestGreen),
        ColumnDef("PARTIALLY_READY", "Partially Ready", Icons.Default.PauseCircle, InfoBlue),
        ColumnDef("READY", "Ready to Serve", Icons.Default.CheckCircle, SuccessGreen)
    )

    LazyRow(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(columns) { col ->
            val columnOrders = orders.filter { it.status == col.status }
            KdsStatusColumn(
                columnDef = col,
                orders = columnOrders,
                filterStation = filterStation,
                currentTimeMs = currentTimeMs,
                onUpdateItemStatus = onUpdateItemStatus,
                onBulkUpdateStatus = onBulkUpdateStatus,
                onOrderClick = onOrderClick,
                orderMetaMap = orderMetaMap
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
    onUpdateItemStatus: ((orderId: String, orderItemId: String, newStatus: String, currentStatus: String) -> Unit)?,
    onBulkUpdateStatus: ((orderId: String, itemIds: List<String>, newStatus: String) -> Unit)?,
    onOrderClick: (KdsOrderWithItems) -> Unit,
    orderMetaMap: Map<String, OrderOperationalMeta> = emptyMap()
) {
    Surface(
        modifier = Modifier
            .width(305.dp)
            .fillMaxHeight(),
        shape = RoundedCornerShape(16.dp),
        color = CreamBeige,
        border = BorderStroke(1.dp, BorderLight)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Surface(
                color = SurfaceWhite,
                shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .background(columnDef.color.copy(alpha = 0.14f), RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = columnDef.icon,
                                contentDescription = null,
                                tint = columnDef.color,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = columnDef.title,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                    }

                    Surface(
                        color = columnDef.color.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = orders.size.toString(),
                            color = columnDef.color,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            if (orders.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No ${columnDef.title.lowercase()} tickets",
                        color = TextMuted,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(
                        items = orders,
                        key = { it.orderId }
                    ) { order ->
                        val meta = orderMetaMap[order.orderId]
                        OrderCard(
                            orderWithItems = order,
                            filterStation = filterStation,
                            currentTimeMs = currentTimeMs,
                            onUpdateItemStatus = onUpdateItemStatus,
                            onBulkUpdateStatus = onBulkUpdateStatus,
                            onClick = { onOrderClick(order) },
                            assignedChefName = meta?.assignedChefName,
                            isPaused = (meta?.rawStatus ?: order.status).equals("PAUSED", ignoreCase = true),
                            isDelayed = KitchenMetricsCalculator.isDelayedOrder(
                                status = meta?.rawStatus ?: order.status,
                                createdAtMillis = meta?.createdAtMillis ?: System.currentTimeMillis(),
                                estimatedPrepTimeMins = meta?.estimatedPrepTimeMins ?: 15,
                                nowMillis = currentTimeMs
                            )
                        )
                    }
                }
            }
        }
    }
}
