package com.arc.app.feature.home.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arc.app.R

/**
 * HOMEPAGE-SPEC v1 (frozen Arc Light-default palette). Home-scoped tokens only —
 * no hex literals in feature UI code, and no edits to core/designsystem.
 */
object HomeColors {
    val Canvas = Color(0xFFF3F5F9)
    val Card = Color(0xFFFFFFFF)
    val Track = Color(0xFFE9EDF5)
    val Line = Color(0xFFCBD5E1)
    val Ink = Color(0xFF091326)
    val Secondary = Color(0xFF475569)
    val Muted = Color(0xFF7A8BA8)
    val Orange = Color(0xFFFF6B00)
    /** Orange used as text/icon on white surfaces (AA-safe). */
    val OrangeText = Color(0xFFD95800)
    val Navy = Color(0xFF091326)
    val White = Color(0xFFFFFFFF)

    val Green = Color(0xFF22C55E)
    val Red = Color(0xFFEF4444)
    val Amber = Color(0xFFF59E0B)
    val Cyan = Color(0xFF38BDF8)
    val Violet = Color(0xFF8B5CF6)

    // Quick-action tile tint/solid pairs
    val PeachBg = Color(0xFFFBE8D8)
    val PeachSolid = Color(0xFFFF6B00)
    val BlueBg = Color(0xFFDBEAFB)
    val BlueSolid = Color(0xFF2F80ED)
    val LavenderBg = Color(0xFFE6E1F7)
    val LavenderSolid = Color(0xFF7C5CF0)
    val MintBg = Color(0xFFD7F2E9)
    val MintSolid = Color(0xFF14B8A6)

    // Registration-open mint badge
    val BadgeBg = Color(0xFFDCFCE7)
    val BadgeText = Color(0xFF15803D)
    val BadgeDot = Color(0xFF22C55E)

    // Inactive bottom-bar items
    val BarInactive = Color(0xFFC9D3E0)
}

private val Sora = FontFamily(Font(R.font.sora_variable))
private val Inter = FontFamily(Font(R.font.inter_variable))
private const val Tabular = "\"tnum\""

object HomeType {
    val Brand = TextStyle(
        fontFamily = Sora,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 22.sp,
        color = HomeColors.Ink,
    )
    val Greeting = TextStyle(
        fontFamily = Sora,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        color = HomeColors.Ink,
    )
    val Subtitle = TextStyle(
        fontFamily = Inter,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        color = HomeColors.Secondary,
    )
    val HeroScript = TextStyle(
        fontFamily = Sora,
        fontStyle = FontStyle.Italic,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        color = HomeColors.Orange,
    )
    val HeroTitle = TextStyle(
        fontFamily = Sora,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        color = HomeColors.White,
    )
    val HeroBody = TextStyle(
        fontFamily = Inter,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = HomeColors.White,
    )
    val HeroPrize = TextStyle(
        fontFamily = Sora,
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        color = HomeColors.Orange,
        fontFeatureSettings = Tabular,
    )
    val Cta = TextStyle(
        fontFamily = Inter,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        color = HomeColors.White,
    )
    val SectionTitle = TextStyle(
        fontFamily = Sora,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        color = HomeColors.Ink,
    )
    val SeeAll = TextStyle(
        fontFamily = Inter,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        color = HomeColors.Orange,
    )
    val TileLabel = TextStyle(
        fontFamily = Sora,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        color = HomeColors.Ink,
    )
    val TileWhite = TextStyle(
        fontFamily = Sora,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        color = HomeColors.White,
    )
    val Body = TextStyle(
        fontFamily = Inter,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = HomeColors.Secondary,
    )
    val Meta = TextStyle(
        fontFamily = Inter,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 18.sp,
        color = HomeColors.Secondary,
    )
    val Badge = TextStyle(
        fontFamily = Inter,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp,
        color = HomeColors.BadgeText,
    )
    val Prize = TextStyle(
        fontFamily = Sora,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        color = HomeColors.OrangeText,
        fontFeatureSettings = Tabular,
    )
    val Score = TextStyle(
        fontFamily = Sora,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 34.sp,
        lineHeight = 38.sp,
        color = HomeColors.White,
        fontFeatureSettings = Tabular,
    )
    val ScoreSmall = TextStyle(
        fontFamily = Sora,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        color = HomeColors.Ink,
        fontFeatureSettings = Tabular,
    )
    val LiveTag = TextStyle(
        fontFamily = Inter,
        fontWeight = FontWeight.Bold,
        fontSize = 10.sp,
        color = HomeColors.White,
    )
    val BottomNav = TextStyle(
        fontFamily = Inter,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
    )
}

object HomeShape {
    val Hero = RoundedCornerShape(24.dp)
    val Card = RoundedCornerShape(20.dp)
    val Tile = RoundedCornerShape(16.dp)
    val IconTile = RoundedCornerShape(12.dp)
    val AllTile = RoundedCornerShape(20.dp)
    val BarTop = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    val Pill = RoundedCornerShape(50)
}

object HomeSpacing {
    val Horizontal = 16.dp

    /**
     * DEC-008 (ARC-85) section gap: `24.dp` -> `16.dp`. Owner directive for the tightened
     * Home rhythm ("item 12dp / section 16dp") — the 24dp token left dead space between the
     * cropped hero, the pager dots, the chips rail and "Featured Tournaments". Still scaled by
     * the DEC-004v2 `s` (never below the floors), so this is a vertical-rhythm token only;
     * every §3.2 horizontal metric stays frozen.
     */
    val SectionGap = 16.dp

    val ItemGap = 12.dp
    val TouchTarget = 48.dp
    val BottomBarHeight = 80.dp
}
