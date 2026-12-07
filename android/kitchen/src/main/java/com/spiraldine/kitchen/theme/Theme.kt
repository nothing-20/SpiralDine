package com.spiraldine.kitchen.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val LightColorScheme = lightColorScheme(
    primary = ForestGreen,
    onPrimary = SurfaceWhite,
    primaryContainer = ForestGreenLight,
    onPrimaryContainer = ForestGreen,
    secondary = TerracottaOrange,
    onSecondary = SurfaceWhite,
    secondaryContainer = TerracottaOrangeLight,
    onSecondaryContainer = TerracottaOrange,
    background = WarmCreamBackground,
    onBackground = TextPrimary,
    surface = SurfaceWhite,
    onSurface = TextPrimary,
    surfaceVariant = CreamBeige,
    onSurfaceVariant = TextSecondary,
    outline = BorderLight,
    error = ErrorRed,
    onError = SurfaceWhite
)

@Composable
fun SpiralDineKitchenTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = LightColorScheme,
        content = content
    )
}

