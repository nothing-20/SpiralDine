package com.spiraldine.waiter.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val LightColorScheme = lightColorScheme(
    primary = WaiterTeal,
    onPrimary = SurfaceWhite,
    primaryContainer = WaiterTealLight,
    onPrimaryContainer = WaiterTealDark,
    secondary = InfoBlue,
    onSecondary = SurfaceWhite,
    background = BackgroundLight,
    onBackground = TextPrimary,
    surface = SurfaceWhite,
    onSurface = TextPrimary,
    error = ErrorRed,
    onError = SurfaceWhite
)

private val DarkColorScheme = darkColorScheme(
    primary = WaiterTeal,
    onPrimary = SurfaceWhite,
    primaryContainer = WaiterDarkSurface,
    onPrimaryContainer = WaiterTealLight,
    secondary = InfoBlue,
    onSecondary = SurfaceWhite,
    background = WaiterDarkBackground,
    onBackground = TextLight,
    surface = WaiterDarkSurface,
    onSurface = TextLight,
    error = ErrorRed,
    onError = SurfaceWhite
)

@Composable
fun SpiralDineWaiterTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
