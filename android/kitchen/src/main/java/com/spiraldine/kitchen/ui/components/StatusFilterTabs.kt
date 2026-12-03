package com.spiraldine.kitchen.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.kitchen.theme.*

data class StatusTabItem(
    val id: String,
    val title: String,
    val count: Int
)

val CANONICAL_STATUS_TABS = listOf(
    "ALL" to "All Orders",
    "NEW" to "New",
    "PREPARING" to "Preparing",
    "PARTIALLY_READY" to "Partially Ready",
    "READY" to "Ready"
)

@Composable
fun StatusFilterTabs(
    selectedStatus: String,
    statusCounts: Map<String, Int> = emptyMap(),
    onSelectStatus: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(scrollState),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CANONICAL_STATUS_TABS.forEach { (statusId, label) ->
            val isSelected = selectedStatus.equals(statusId, ignoreCase = true)
            val count = statusCounts[statusId] ?: 0

            val activeColor = when (statusId) {
                "NEW" -> InfoBlue
                "PREPARING" -> WarningAmber
                "PARTIALLY_READY" -> KitchenOrange
                "READY" -> SuccessGreen
                else -> KitchenOrange
            }

            Surface(
                onClick = { onSelectStatus(statusId) },
                shape = RoundedCornerShape(8.dp),
                color = if (isSelected) activeColor.copy(alpha = 0.2f) else KitchenDarkSurface,
                border = BorderStroke(
                    1.dp,
                    if (isSelected) activeColor else KitchenBorder
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = label,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) activeColor else TextLight
                    )

                    Spacer(modifier = Modifier.width(6.dp))

                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = if (isSelected) activeColor else KitchenDarkCard
                    ) {
                        Text(
                            text = "$count",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isSelected) SurfaceWhite else TextMuted,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                }
            }
        }
    }
}
