package com.arc.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Typography scale from docs/design/ui.md §2.4. Uses the platform sans fallback
 * until Sora + Inter are bundled in res/font; sizes, weights and leading match
 * the spec so large-font reflow is consistent.
 */
object ArcType {
    val DisplayXl = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 40.sp,
        lineHeight = 44.sp,
        color = ArcColors.Text,
    )
    val DisplayLg = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 32.sp,
        lineHeight = 36.sp,
        color = ArcColors.Text,
    )
    val DisplayMd = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        color = ArcColors.Text,
    )
    val Title = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        color = ArcColors.Text,
    )
    val TitleSm = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 17.sp,
        lineHeight = 24.sp,
        color = ArcColors.Text,
    )
    val Body = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        color = ArcColors.Text,
    )
    val BodySm = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = ArcColors.Text2,
    )
    val Label = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = ArcColors.Text,
    )
    val Overline = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        color = ArcColors.Text3,
    )
    val Micro = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 10.5.sp,
        lineHeight = 14.sp,
        color = ArcColors.Text3,
    )
    val Code = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 32.sp,
        lineHeight = 36.sp,
        color = ArcColors.Orange,
    )
    val Score = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 44.sp,
        lineHeight = 44.sp,
        color = ArcColors.Text,
    )
}

/** Material 3 typography mapped onto Arc tokens (dynamic color disabled). */
val ArcBrandTypography = Typography(
    displayLarge = ArcType.DisplayLg,
    displayMedium = ArcType.DisplayMd,
    headlineLarge = ArcType.DisplayMd,
    headlineMedium = ArcType.Title,
    headlineSmall = ArcType.TitleSm,
    titleLarge = ArcType.Title,
    titleMedium = ArcType.TitleSm,
    titleSmall = ArcType.Label,
    bodyLarge = ArcType.Body,
    bodyMedium = ArcType.Body,
    bodySmall = ArcType.BodySm,
    labelLarge = ArcType.Label,
    labelMedium = ArcType.Label,
    labelSmall = ArcType.Overline,
)
