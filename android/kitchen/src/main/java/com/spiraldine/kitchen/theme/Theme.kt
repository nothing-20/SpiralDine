package com.spiraldine.kitchen.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val LightColorScheme = lightColorScheme(
    primary = KitchenOrange,
    onPrimary = SurfaceWhite,
    primaryContainer = KitchenOrangeLight,
    onPrimaryContainer = KitchenOrange,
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
    primary = KitchenOrange,
    onPrimary = SurfaceWhite,
    primaryContainer = KitchenDarkCard,
    onPrimaryContainer = KitchenOrange,
    secondary = InfoBlue,
    onSecondary = SurfaceWhite,
    background = KitchenDarkBackground,
    onBackground = TextLight,
    surface = KitchenDarkSurface,
    onSurface = TextLight,
    error = ErrorRed,
    onError = SurfaceWhite
)

@Composable
fun SpiralDineKitchenTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
