package com.arc.app.feature.home.ui.theme

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Window size class for DEC-004v2 responsive Home layout (v1.2.4). */
enum class HomeSizeClass { Compact, Medium, Expanded }

/**
 * Vertical responsive metrics supplied by [LocalHomeMetrics].
 * Default is the frozen v1.2.3 look, so existing compositions remain reversible by construction.
 */
data class HomeMetrics(
    val scale: Float,
    val heroHeight: Dp,
    val sizeClass: HomeSizeClass,
    val contentMaxWidth: Dp?,
) {
    /** Applies the vertical-only clamped scale to a baseline vertical metric. */
    fun vs(dp: Dp): Dp = dp * scale
}

val LocalHomeMetrics = compositionLocalOf { HomeMetrics(1f, 300.dp, HomeSizeClass.Compact, null) }
