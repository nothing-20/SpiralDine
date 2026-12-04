package com.spiralworld.spiraldine.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * SpiralDine Typography System
 *
 * Implements a clean typographic hierarchy across headings, cards, body copy, and navigation labels
 * using the platform's crisp system SansSerif family coupled with user-adjustable text scaling.
 */
val SpiralDineFontFamily = FontFamily.SansSerif

// Centralized Reusable Typography Tokens
object SpiralDineTypographyTokens {
    val BrandName = TextStyle(
        fontFamily = SpiralDineFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.5).sp
    )

    val MainHeading = TextStyle(
        fontFamily = SpiralDineFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.3).sp
    )

    val SectionHeading = TextStyle(
        fontFamily = SpiralDineFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.2).sp
    )

    val PromotionalHeading = TextStyle(
        fontFamily = SpiralDineFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.5).sp,
        color = DeepGreen
    )

    val RestaurantName = TextStyle(
        fontFamily = SpiralDineFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 22.sp
    )

    val CardTitle = TextStyle(
        fontFamily = SpiralDineFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    )

    val BodyText = TextStyle(
        fontFamily = SpiralDineFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    )

    val SupportingText = TextStyle(
        fontFamily = SpiralDineFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp
    )

    val NavigationLabel = TextStyle(
        fontFamily = SpiralDineFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )

    val Caption = TextStyle(
        fontFamily = SpiralDineFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp
    )
}

// Material 3 Typography mapping
val SpiralDineTypography = Typography(
    displayLarge = SpiralDineTypographyTokens.PromotionalHeading,
    headlineLarge = SpiralDineTypographyTokens.MainHeading,
    headlineMedium = SpiralDineTypographyTokens.SectionHeading,
    titleLarge = SpiralDineTypographyTokens.RestaurantName,
    titleMedium = SpiralDineTypographyTokens.CardTitle,
    bodyLarge = SpiralDineTypographyTokens.BodyText,
    bodyMedium = SpiralDineTypographyTokens.SupportingText,
    labelLarge = SpiralDineTypographyTokens.NavigationLabel,
    labelSmall = SpiralDineTypographyTokens.Caption
)
