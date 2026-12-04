package com.spiralworld.spiraldine.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

// SpiralDine Light Palette Static Base Tokens
val LogoTeal = Color(0xFF0B4849)             // Official SD logo heritage teal
val LogoGold = Color(0xFFC49045)             // Official SD logo burnished gold
val PrimaryGreen = Color(0xFF16A34A)        // Primary brand green
val DeepGreen = Color(0xFF166534)           // Strong green headings & selected states
val LightSurfaceTint = Color(0xFFF0FDF4)    // Soft green promotional bg & subtle highlights
val LightMainBackground = Color(0xFFFFFFFF) // Clean pure white application background
val LightCardBackground = Color(0xFFFFFFFF) // Pure white cards and surfaces
val LightPrimaryText = Color(0xFF111827)    // High-contrast primary text
val LightSecondaryText = Color(0xFF6B7280)  // Supporting metadata & labels
val TerracottaAccent = Color(0xFFF97316)    // Highlight orange accent
val LightBorderColor = Color(0xFFE5E7EB)    // Subtle neutral card & divider border
val OpenStatusColor = Color(0xFF16A34A)     // Open restaurant indicator
val ClosedStatusColor = Color(0xFFEF4444)   // Closed restaurant indicator

// Dark Theme Tokens
val DarkBackground = Color(0xFF0F172A)
val DarkSurface = Color(0xFF1E293B)
val DarkSurfaceVariant = Color(0xFF142B22)
val DarkBorder = Color(0xFF334155)
val DarkTextPrimary = Color(0xFFF8FAFC)
val DarkTextSecondary = Color(0xFF94A3B8)

// Theme-Reactive Surface & Semantic Tokens (adapt automatically in Light & Dark Mode)
val BrandWordmarkPrimary: Color
    @Composable get() = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color(0xFF5EEAD4) else LogoTeal

val BrandWordmarkAccent: Color
    @Composable get() = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color(0xFFE5B567) else LogoGold
val MainBackground: Color
    @Composable get() = MaterialTheme.colorScheme.background

val WarmBackground: Color
    @Composable get() = MaterialTheme.colorScheme.background

val CardBackground: Color
    @Composable get() = MaterialTheme.colorScheme.surface

val SurfaceWhite: Color
    @Composable get() = MaterialTheme.colorScheme.surface

val LightGreen: Color
    @Composable get() = MaterialTheme.colorScheme.surfaceVariant

val SurfaceMuted: Color
    @Composable get() = MaterialTheme.colorScheme.surfaceVariant

val PrimaryText: Color
    @Composable get() = MaterialTheme.colorScheme.onBackground

val TextPrimary: Color
    @Composable get() = MaterialTheme.colorScheme.onBackground

val SecondaryText: Color
    @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

val TextSecondary: Color
    @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

val BorderColor: Color
    @Composable get() = MaterialTheme.colorScheme.outline

val CardBorder: Color
    @Composable get() = MaterialTheme.colorScheme.outline

val SpiralDineGreen = PrimaryGreen
val SpiralDineOrange = TerracottaAccent
val SpiralOrange = TerracottaAccent
val SpiralDineOrangeDark = Color(0xFFC2410C)   // Deep warm orange for contrast text/borders
val SpiralDineOrangeLight = Color(0xFFFFF7ED)  // Soft warm orange tint for allergy/offer banners
val SpiralDineAccent = TerracottaAccent

val TextTertiary = Color(0xFF9CA3AF)

val VegGreen = Color(0xFF16A34A)
val NonVegRed = ClosedStatusColor
val NonVegRedBg = Color(0xFFFEF2F2)
val StarGold = Color(0xFFF59E0B)
val SuccessGreen = OpenStatusColor
val SuccessGreenBg: Color
    @Composable get() = MaterialTheme.colorScheme.surfaceVariant
val ChipSelected = PrimaryGreen
val ChipUnselected: Color
    @Composable get() = MaterialTheme.colorScheme.surface

