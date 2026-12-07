package com.spiraldine.kitchen.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import com.spiraldine.kitchen.theme.BorderLight
import com.spiraldine.kitchen.theme.CreamSoftPill
import com.spiraldine.kitchen.theme.ForestGreen
import com.spiraldine.kitchen.theme.SurfaceWhite
import com.spiraldine.kitchen.theme.TextPrimary
import com.spiraldine.kitchen.theme.TextSecondary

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
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CANONICAL_STATUS_TABS.forEach { (key, label) ->
            val isSelected = selectedStatus == key
            val count = statusCounts[key] ?: 0

            Surface(
                onClick = { onSelectStatus(key) },
                shape = RoundedCornerShape(18.dp),
                color = if (isSelected) ForestGreen else SurfaceWhite,
                border = BorderStroke(1.dp, if (isSelected) ForestGreen else BorderLight)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$label ($count)",
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) SurfaceWhite else TextPrimary
                    )
                }
            }
        }
    }
}
