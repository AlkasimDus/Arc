package com.arc.app.feature.home.ui.theme

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Window size class for DEC-004v2 responsive Home layout (v1.2.4). */
enum class HomeSizeClass { Compact, Medium, Expanded }

/**
 * DEC-008 (ARC-85) Home vertical layout constants — the single source of truth for the
 * scale-driven vertical budget in `feature/home/ui/`.
 *
 * DEC-004v2 §2 made the hero elastic (`clamp(availableHeight * 0.35f, 160, 320)`) but never
 * measured what the card's own copy block needs. On the approved `412 x 915` render the hero
 * filled its `320dp` cap while the copy block ended `107dp` higher, which painted a large
 * empty navy band under the player's waist. The owner red-boxed it: the card must END ~16dp
 * below the lower of the "Register Now" CTA bottom and the figure's waist. That crop is
 * [HERO_CROP] and it is subtracted from BOTH the scale-driven target and the max cap, so the
 * band moves down by the same delta and the hero stays responsive instead of becoming a
 * hardcoded height (DEC-008 §2 in `docs/contracts/home-ui.md`).
 *
 * Every value here is a layout constant or a `availableHeight`/`s` derivation: no device
 * dimensions, no per-model table, no hardcoded rendered dp at a call site.
 */
object HomeResponsive {

    /** §2 hero factor — unchanged; DEC-008 subtracts the crop from the product. */
    const val HERO_FACTOR: Float = 0.35f

    /** §3 vertical scale clamp band, driven by `availableHeight / DESIGN_BASELINE_HEIGHT`. */
    const val SCALE_MIN: Float = 0.85f
    const val SCALE_MAX: Float = 1.0f

    /** §1 design baseline: `safeDrawing`-adjusted height of the canonical `412 x 915` viewport. */
    val DESIGN_BASELINE_HEIGHT: Dp = 840.dp

    /**
     * DEC-008 owner red box: the dead navy tail removed from the hero card, measured on the
     * approved `412 x 915` render (hero `320dp` -> `229dp`; the CTA bottom sits `16dp` above
     * the new bottom edge). Applied to the target scaled by `s` and to both band edges.
     */
    val HERO_CROP: Dp = 91.dp

    /** Compact-width hero band: `[160, 320 - 91]`. The floor is copy/touch driven. */
    val HERO_MIN: Dp = 160.dp
    val HERO_MAX: Dp = 229.dp

    /** §5 medium/expanded-width hero band floor: `280 - 91`, ceiling shared with [HERO_MAX]. */
    val TABLET_HERO_MIN: Dp = 189.dp

    /** §5 centered content column cap for width classes `>= 600.dp`. */
    val TABLET_CONTENT_MAX_WIDTH: Dp = 600.dp

    /**
     * DEC-008 hero copy block padding. `HERO_PAD_BOTTOM` is the "end ~16dp below the CTA"
     * rule of the red box, kept 2dp inside the cropped card so the frozen copy — CTA included
     * — can never clip (DEC-004v2 §4.5 / D2).
     */
    val HERO_PAD_TOP: Dp = 20.dp
    val HERO_PAD_BOTTOM: Dp = 14.dp

    /** §3 clamped vertical scale. Medium/expanded width pins `s = 1.0` (no tablet stretch). */
    fun scaleFor(availableHeight: Dp, isTablet: Boolean): Float =
        if (isTablet) {
            SCALE_MAX
        } else {
            (availableHeight / DESIGN_BASELINE_HEIGHT).coerceIn(SCALE_MIN, SCALE_MAX)
        }

    /**
     * DEC-008 hero target: the DEC-004v2 §2 target lowered by [HERO_CROP] `* s`, then clamped
     * into the cropped band. The card itself hugs this target or its own copy block, whichever
     * is taller, and never exceeds [HERO_MAX].
     */
    fun heroFor(availableHeight: Dp, scale: Float, isTablet: Boolean): Dp {
        val min = if (isTablet) TABLET_HERO_MIN else HERO_MIN
        return (availableHeight * HERO_FACTOR - HERO_CROP * scale).coerceIn(min, HERO_MAX)
    }
}

/**
 * Vertical responsive metrics supplied by [LocalHomeMetrics].
 * Default is the frozen v1.2.3 look, so existing compositions remain reversible by construction.
 *
 * [heroHeight] is the DEC-008 target (also used by the skeleton hero block so the loading
 * state follows the crop) and [heroHeightMax] is the cropped ceiling the populated card
 * grows inside.
 */
data class HomeMetrics(
    val scale: Float,
    val heroHeight: Dp,
    val sizeClass: HomeSizeClass,
    val contentMaxWidth: Dp?,
    val heroCeiling: Dp = HomeResponsive.HERO_MAX,
) {
    /**
     * The populated hero card's growth ceiling, derived from [heroCeiling]. Defensive by
     * construction: it can never sit below [heroHeight], because
     * `heightIn(min = heroHeight, max = heroHeightMax)` with an inverted band would silently
     * collapse the hero to its ceiling.
     */
    val heroHeightMax: Dp = if (heroHeight > heroCeiling) heroHeight else heroCeiling

    /** Applies the vertical-only clamped scale to a baseline vertical metric. */
    fun vs(dp: Dp): Dp = dp * scale

    /** Scale-driven hero copy-block paddings (DEC-008). */
    fun heroPadTop(): Dp = vs(HomeResponsive.HERO_PAD_TOP)

    fun heroPadBottom(): Dp = vs(HomeResponsive.HERO_PAD_BOTTOM)

    companion object {
        /**
         * Computes the whole DEC-008 vertical budget once at the `HomeScreen` measurement
         * boundary from the `safeDrawing`-adjusted [availableHeight] (DEC-004v2 §1.2).
         */
        fun forViewport(availableHeight: Dp, sizeClass: HomeSizeClass): HomeMetrics {
            val isTablet = sizeClass != HomeSizeClass.Compact
            val scale = HomeResponsive.scaleFor(availableHeight, isTablet)
            return HomeMetrics(
                scale = scale,
                heroHeight = HomeResponsive.heroFor(availableHeight, scale, isTablet),
                sizeClass = sizeClass,
                contentMaxWidth = if (isTablet) HomeResponsive.TABLET_CONTENT_MAX_WIDTH else null,
                heroCeiling = HomeResponsive.HERO_MAX,
            )
        }
    }
}

val LocalHomeMetrics = compositionLocalOf { HomeMetrics(1f, 229.dp, HomeSizeClass.Compact, null) }
