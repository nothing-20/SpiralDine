package com.spiraldine.kitchen.ui.kds

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import com.spiraldine.kitchen.data.model.KdsOrderWithItems
import com.spiraldine.kitchen.data.model.KitchenMetricsCalculator
import com.spiraldine.kitchen.data.model.OrderOperationalMeta
import com.spiraldine.kitchen.ui.components.OrderCard
import com.spiraldine.kitchen.ui.components.TicketDensity

@Composable
fun KdsGridView(
    orders: List<KdsOrderWithItems>,
    filterStation: String = "ALL",
    currentTimeMs: Long = System.currentTimeMillis(),
    onUpdateItemStatus: ((orderId: String, orderItemId: String, newStatus: String, currentStatus: String) -> Unit)? = null,
    onBulkUpdateStatus: ((orderId: String, itemIds: List<String>, newStatus: String) -> Unit)? = null,
    onOrderClick: (KdsOrderWithItems) -> Unit,
    modifier: Modifier = Modifier,
    orderMetaMap: Map<String, OrderOperationalMeta> = emptyMap(),
    density: TicketDensity = TicketDensity.ULTRA_COMPACT
) {
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val columns = when {
        screenWidthDp >= 1080 -> 4
        screenWidthDp >= 780 -> 3
        screenWidthDp >= 560 -> 2
        else -> density.phoneColumns
    }

    val spacing = when (density) {
        TicketDensity.MICRO_3COL -> 5.dp
        TicketDensity.ULTRA_COMPACT -> 7.dp
        TicketDensity.COMFORTABLE -> 10.dp
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = spacing, vertical = spacing),
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalArrangement = Arrangement.spacedBy(spacing)
    ) {
        items(
            items = orders,
            key = { it.orderId }
        ) { orderWithItems ->
            val meta = orderMetaMap[orderWithItems.orderId]
            val isPaused = (meta?.rawStatus ?: orderWithItems.status).equals("PAUSED", ignoreCase = true)
            val isDelayed = KitchenMetricsCalculator.isDelayedOrder(
                status = meta?.rawStatus ?: orderWithItems.status,
                createdAtMillis = meta?.createdAtMillis ?: System.currentTimeMillis(),
                estimatedPrepTimeMins = meta?.estimatedPrepTimeMins ?: 15,
                nowMillis = currentTimeMs
            )
            OrderCard(
                orderWithItems = orderWithItems,
                filterStation = filterStation,
                currentTimeMs = currentTimeMs,
                onUpdateItemStatus = onUpdateItemStatus,
                onBulkUpdateStatus = onBulkUpdateStatus,
                onClick = { onOrderClick(orderWithItems) },
                assignedChefName = meta?.assignedChefName,
                isPaused = isPaused,
                isDelayed = isDelayed,
                density = density,
                displayOrderNumber = meta?.orderNumber
            )
        }
    }
}
