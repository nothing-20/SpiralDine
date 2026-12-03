package com.spiraldine.kitchen.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.kitchen.theme.*

@Composable
fun LoadingScreen(
    message: String = "Connecting to Kitchen Service..."
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(KitchenDarkBackground),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            CircularProgressIndicator(
                color = KitchenOrange,
                modifier = Modifier.size(48.dp),
                strokeWidth = 4.dp
            )
            Text(
                text = message,
                color = TextLight,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}
