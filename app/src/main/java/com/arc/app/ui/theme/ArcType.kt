package com.arc.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.arc.app.R

/** Bundled variable fonts; their OFL notices are retained in res/raw. */
private val ArcSora = FontFamily(
    Font(R.font.sora_variable, weight = FontWeight.Normal),
    Font(R.font.sora_variable, weight = FontWeight.Bold),
    Font(R.font.sora_variable, weight = FontWeight.ExtraBold),
)
private val ArcInter = FontFamily(
    Font(R.font.inter_variable, weight = FontWeight.Normal),
    Font(R.font.inter_variable, weight = FontWeight.Medium),
    Font(R.font.inter_variable, weight = FontWeight.SemiBold),
    Font(R.font.inter_variable, weight = FontWeight.Bold),
)

/** Typography scale from docs/design/ui.md §2.4, backed by bundled Sora and Inter. */
object ArcType {
    val DisplayXl = TextStyle(
        fontFamily = ArcSora,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 40.sp,
        lineHeight = 44.sp,
        color = ArcColors.Text,
    )
    val DisplayLg = TextStyle(
        fontFamily = ArcSora,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 32.sp,
        lineHeight = 36.sp,
        color = ArcColors.Text,
        fontFeatureSettings = "tnum",
    )
    val DisplayMd = TextStyle(
        fontFamily = ArcSora,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        color = ArcColors.Text,
    )
    val Title = TextStyle(
        fontFamily = ArcSora,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        color = ArcColors.Text,
    )
    val TitleSm = TextStyle(
        fontFamily = ArcSora,
        fontWeight = FontWeight.Bold,
        fontSize = 17.sp,
        lineHeight = 24.sp,
        color = ArcColors.Text,
    )
    val Body = TextStyle(
        fontFamily = ArcInter,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        color = ArcColors.Text,
    )
    val BodySm = TextStyle(
        fontFamily = ArcInter,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = ArcColors.Text2,
    )
    val Label = TextStyle(
        fontFamily = ArcInter,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = ArcColors.Text,
    )
    val Overline = TextStyle(
        fontFamily = ArcSora,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 1.32.sp,
        color = ArcColors.Text3,
    )
    val Micro = TextStyle(
        fontFamily = ArcInter,
        fontWeight = FontWeight.SemiBold,
        fontSize = 10.5.sp,
        lineHeight = 14.sp,
        color = ArcColors.Text3,
    )
    val Code = TextStyle(
        fontFamily = ArcSora,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 32.sp,
        lineHeight = 36.sp,
        letterSpacing = 2.56.sp,
        color = ArcColors.Orange,
        fontFeatureSettings = "tnum",
    )
    val Score = TextStyle(
        fontFamily = ArcSora,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 44.sp,
        lineHeight = 44.sp,
        color = ArcColors.Text,
        fontFeatureSettings = "tnum",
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
