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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.kitchen.theme.*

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
    val scrollState = rememberScrollState()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(scrollState),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CANONICAL_STATIONS.forEach { station ->
            val isSelected = selectedStation.equals(station, ignoreCase = true)
            val stationColor = getStationColor(station)
            val count = stationItemCounts[station] ?: 0

            val displayName = when (station) {
                "ALL" -> "All Stations"
                "MAIN_KITCHEN" -> "Main Kitchen"
                "TANDOOR" -> "Tandoor"
                "CHINESE" -> "Chinese / Wok"
                "STARTERS" -> "Starters"
                "BEVERAGES" -> "Beverages"
                "DESSERTS" -> "Desserts"
                else -> station
            }

            Surface(
                onClick = { onSelectStation(station) },
                shape = RoundedCornerShape(10.dp),
                color = if (isSelected) stationColor else KitchenDarkSurface,
                border = BorderStroke(
                    1.dp,
                    if (isSelected) stationColor else KitchenBorder
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = displayName,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) SurfaceWhite else TextLight
                    )

                    if (count > 0) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isSelected) SurfaceWhite.copy(alpha = 0.25f) else KitchenDarkCard
                        ) {
                            Text(
                                text = "$count",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isSelected) SurfaceWhite else KitchenOrange,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
