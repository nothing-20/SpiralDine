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
import com.spiraldine.kitchen.theme.ForestGreen
import com.spiraldine.kitchen.theme.ForestGreenLight
import com.spiraldine.kitchen.theme.SurfaceWhite
import com.spiraldine.kitchen.theme.TextPrimary
import com.spiraldine.kitchen.theme.TextSecondary

val CANONICAL_STATIONS = listOf(
    "ALL",
    "MAIN_KITCHEN",
    "TANDOOR",
    "CHINESE",
    "STARTERS",
    "BEVERAGES",
    "DESSERTS"
)

@Composable
fun StationFilterBar(
    selectedStation: String,
    stationItemCounts: Map<String, Int> = emptyMap(),
    onSelectStation: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CANONICAL_STATIONS.forEach { station ->
            val isSelected = selectedStation == station
            val count = stationItemCounts[station] ?: 0
            val stationLabel = formatStationDisplayName(station)

            Surface(
                onClick = { onSelectStation(station) },
                shape = RoundedCornerShape(20.dp),
                color = if (isSelected) ForestGreen else SurfaceWhite,
                border = BorderStroke(1.dp, if (isSelected) ForestGreen else BorderLight)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stationLabel,
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) SurfaceWhite else TextPrimary
                    )
                    if (count > 0 || station == "ALL") {
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            color = if (isSelected) SurfaceWhite.copy(alpha = 0.2f) else ForestGreenLight,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = count.toString(),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isSelected) SurfaceWhite else ForestGreen,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

fun formatStationDisplayName(station: String): String {
    return when (station.uppercase()) {
        "ALL" -> "All Stations"
        "MAIN_KITCHEN" -> "Main Course"
        "TANDOOR" -> "Tandoor"
        "CHINESE" -> "Chinese"
        "STARTERS" -> "Starters"
        "BEVERAGES" -> "Beverages"
        "DESSERTS" -> "Desserts"
        else -> station.replace("_", " ").lowercase()
            .replaceFirstChar { it.uppercase() }
    }
}
