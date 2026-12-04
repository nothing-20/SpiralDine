package com.spiralworld.spiraldine.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val LightColorScheme = lightColorScheme(
    primary = PrimaryGreen,
    onPrimary = LightCardBackground,
    primaryContainer = LightSurfaceTint,
    onPrimaryContainer = DeepGreen,
    secondary = TerracottaAccent,
    onSecondary = LightCardBackground,
    background = LightMainBackground,
    onBackground = LightPrimaryText,
    surface = LightCardBackground,
    onSurface = LightPrimaryText,
    surfaceVariant = LightSurfaceTint,
    onSurfaceVariant = LightSecondaryText,
    outline = LightBorderColor
)

@Composable
fun SpiralDineTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = LightColorScheme,
        typography = SpiralDineTypography,
        content = content
    )
}
