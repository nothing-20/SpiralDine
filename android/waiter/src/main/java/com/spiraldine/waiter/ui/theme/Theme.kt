package com.spiraldine.waiter.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val SpiralDineLightColorScheme = lightColorScheme(
    primary = ForestGreen,
    onPrimary = SurfaceWhite,
    primaryContainer = SuccessGreenLight,
    onPrimaryContainer = ForestGreenDark,
    secondary = Terracotta,
    onSecondary = SurfaceWhite,
    secondaryContainer = TerracottaSoft,
    onSecondaryContainer = TerracottaDark,
    tertiary = InfoBlue,
    onTertiary = SurfaceWhite,
    background = WarmCanvas,
    onBackground = TextPrimary,
    surface = SurfaceWhite,
    onSurface = TextPrimary,
    surfaceVariant = CardBeige,
    onSurfaceVariant = TextSecondary,
    outline = WarmBorder,
    error = ErrorRed,
    onError = SurfaceWhite
)

@Composable
fun SpiralDineWaiterTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = SpiralDineLightColorScheme,
        content = content
    )
}
