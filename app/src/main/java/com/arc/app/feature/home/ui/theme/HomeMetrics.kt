package com.arc.app.feature.home.ui.theme

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * DEC-004v2 (ARC-59, `docs/contracts/home-ui.md`) responsive metrics for the
 * Home tab. Computed once at the `HomeScreen` boundary from the measured
 * `WindowInsets.safeDrawing` size class + available height, then provided
 * through [LocalHomeMetrics] so populated cards scale their vertical metrics
 * with [vs] while every horizontal metric stays frozen (DEC-004v2 §3.2).
 *
 * The default instance is the frozen v1.2.3 single-scale geometry
 * (`scale = 1.0`, hero `300.dp`, compact, full width), so any section
 * composed standalone (previews, component tests) renders exactly as before.
 */
enum class HomeSizeClass { Compact, Medium, Expanded }

data class HomeMetrics(
    val scale: Float,
    val heroHeight: Dp,
    val sizeClass: HomeSizeClass,
    val contentMaxWidth: Dp?
) {
    fun vs(dp: Dp) = dp * scale
}

val LocalHomeMetrics = compositionLocalOf { HomeMetrics(1f, 300.dp, HomeSizeClass.Compact, null) }
