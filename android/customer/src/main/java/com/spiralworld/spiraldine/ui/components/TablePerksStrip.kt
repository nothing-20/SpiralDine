package com.spiralworld.spiraldine.ui.components

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiralworld.spiraldine.data.model.DinerPerksConfig
import com.spiralworld.spiraldine.theme.DeepGreen
import com.spiralworld.spiraldine.theme.LightGreen
import com.spiralworld.spiraldine.theme.PrimaryGreen

@Composable
fun TablePerksStrip(
    restaurantName: String,
    perks: DinerPerksConfig,
    onOpenPlayZone: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val showWifi = perks.showWifi
    val showInstagram = perks.showInstagram
    val showPlayZone = perks.playZoneEnabled && onOpenPlayZone != null

    if (!showWifi && !showInstagram && !showPlayZone) return

    val context = LocalContext.current
    var showWifiModal by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showWifi) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFFF0F9FF))
                    .border(1.dp, Color(0xFFBAE6FD), RoundedCornerShape(10.dp))
                    .clickable { showWifiModal = true }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Wifi,
                    contentDescription = "Free Wi-Fi",
                    tint = Color(0xFF0284C7),
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "Free Wi-Fi",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color(0xFF075985)
                )
            }
        }

        if (showInstagram) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFFFDF2F8))
                    .border(1.dp, Color(0xFFFBCFE8), RoundedCornerShape(10.dp))
                    .clickable {
                        try {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(perks.instagramUrl))
                            context.startActivity(intent)
                        } catch (_: Exception) {
                            Toast.makeText(context, "Could not open Instagram link.", Toast.LENGTH_SHORT).show()
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CameraAlt,
                    contentDescription = "Instagram",
                    tint = Color(0xFFDB2777),
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = perks.instagramHandle.ifBlank { "Instagram" },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color(0xFF9D174D)
                )
            }
        }

        if (showPlayZone && onOpenPlayZone != null) {
            val gamesCount = perks.enabledGames.size.coerceAtLeast(1)
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(LightGreen)
                    .border(1.dp, Color(0xFF86EFAC), RoundedCornerShape(10.dp))
                    .clickable { onOpenPlayZone() }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.SportsEsports,
                    contentDescription = "Play Zone",
                    tint = PrimaryGreen,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "Play Zone",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = DeepGreen
                )
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(PrimaryGreen)
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = "$gamesCount Games",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Black,
                        color = Color.White
                    )
                }
            }
        }
    }

    if (showWifiModal) {
        WifiConnectModal(
            restaurantName = restaurantName,
            perks = perks,
            onDismiss = { showWifiModal = false }
        )
    }
}
