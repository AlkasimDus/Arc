package com.arc.app.core.designsystem

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.arc.app.R

/**
 * Frozen v1 typography (docs/contracts/design-system.md §2 `ArcType`).
 *
 * Sora titles/scores; Inter body/labels. Sans-serif fallback BANNED.
 * Bundled variable fonts mirror `ui.theme.ArcType`; top-bar Title = Sora 24 bold.
 */
val ArcSoraFamily: FontFamily = FontFamily(
    Font(R.font.sora_variable, weight = FontWeight.Normal),
    Font(R.font.sora_variable, weight = FontWeight.SemiBold),
    Font(R.font.sora_variable, weight = FontWeight.Bold),
    Font(R.font.sora_variable, weight = FontWeight.ExtraBold),
)

val ArcInterFamily: FontFamily = FontFamily(
    Font(R.font.inter_variable, weight = FontWeight.Normal),
    Font(R.font.inter_variable, weight = FontWeight.Medium),
    Font(R.font.inter_variable, weight = FontWeight.SemiBold),
    Font(R.font.inter_variable, weight = FontWeight.Bold),
)

object ArcType {
    val DisplayXl = TextStyle(
        fontFamily = ArcSoraFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 40.sp,
        lineHeight = 44.sp,
    )
    val DisplayLg = TextStyle(
        fontFamily = ArcSoraFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 32.sp,
        lineHeight = 36.sp,
        fontFeatureSettings = "tnum",
    )
    val DisplayMd = TextStyle(
        fontFamily = ArcSoraFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
    )

    /** Top-bar title: Sora 24 bold (frozen shell metric). */
    val Title = TextStyle(
        fontFamily = ArcSoraFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
    )
    val TitleSm = TextStyle(
        fontFamily = ArcSoraFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 17.sp,
        lineHeight = 24.sp,
    )

    val Body = TextStyle(
        fontFamily = ArcInterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    )
    val BodySm = TextStyle(
        fontFamily = ArcInterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    )
    val Label = TextStyle(
        fontFamily = ArcInterFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    )
    val Button = TextStyle(
        fontFamily = ArcInterFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    )
    val TabLabel = TextStyle(
        fontFamily = ArcInterFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.66.sp,
    )

    /** Score numerals: Sora with tabular figures. */
    val Score = TextStyle(
        fontFamily = ArcSoraFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 32.sp,
        lineHeight = 36.sp,
        fontFeatureSettings = "tnum",
    )
}
