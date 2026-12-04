package com.spiralworld.spiraldine.theme

import androidx.compose.ui.graphics.Color

// SpiralDine White Theme with Modern Green Palette
val LogoTeal = Color(0xFF0B4849)             // Official SD logo heritage teal
val LogoGold = Color(0xFFC49045)             // Official SD logo burnished gold
val PrimaryGreen = Color(0xFF16A34A)         // Primary brand green
val DeepGreen = Color(0xFF166534)            // Strong green headings & selected states
val LightSurfaceTint = Color(0xFFF0FDF4)     // Soft green promotional bg & subtle highlights
val LightMainBackground = Color(0xFFFFFFFF)  // Clean pure white application background
val LightCardBackground = Color(0xFFFFFFFF)  // Pure white cards and surfaces
val LightPrimaryText = Color(0xFF111827)     // High-contrast primary text
val LightSecondaryText = Color(0xFF6B7280)   // Supporting metadata & labels
val TerracottaAccent = Color(0xFFF97316)     // Highlight orange accent
val LightBorderColor = Color(0xFFE5E7EB)     // Subtle neutral card & divider border
val OpenStatusColor = Color(0xFF16A34A)      // Open restaurant indicator
val ClosedStatusColor = Color(0xFFEF4444)    // Closed restaurant indicator

// Static Light Surface & Semantic Tokens (Light-only Android Customer theme)
val BrandWordmarkPrimary = LogoTeal
val BrandWordmarkAccent = LogoGold
val MainBackground = LightMainBackground
val WarmBackground = LightMainBackground
val CardBackground = LightCardBackground
val SurfaceWhite = LightCardBackground
val LightGreen = LightSurfaceTint
val SurfaceMuted = LightSurfaceTint
val PrimaryText = LightPrimaryText
val TextPrimary = LightPrimaryText
val SecondaryText = LightSecondaryText
val TextSecondary = LightSecondaryText
val BorderColor = LightBorderColor
val CardBorder = LightBorderColor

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
val SuccessGreenBg = LightSurfaceTint
val ChipSelected = PrimaryGreen
val ChipUnselected = LightCardBackground
