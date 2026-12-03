package com.spiraldine.kitchen.ui.kds

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.kitchen.data.model.KdsOrderWithItems
import com.spiraldine.kitchen.theme.TextMuted
import com.spiraldine.kitchen.ui.components.OrderCard

@Composable
fun KdsGridView(
    orders: List<KdsOrderWithItems>,
    filterStation: String = "ALL",
    currentTimeMs: Long = System.currentTimeMillis(),
    onUpdateItemStatus: ((orderId: String, orderItemId: String, newStatus: String, currentStatus: String) -> Unit)? = null,
    onBulkUpdateStatus: ((orderId: String, itemIds: List<String>, newStatus: String) -> Unit)? = null,
    onSelectOrder: (KdsOrderWithItems) -> Unit,
    modifier: Modifier = Modifier
) {
    if (orders.isEmpty()) {
        Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "No active orders matching current filter.",
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = TextMuted
            )
        }
        return
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 340.dp),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = modifier.fillMaxSize()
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
