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
 * measured what the card's own copy block needs, so the card inflated to its `320.dp` cap and
 * painted a wide empty navy band under the player's waist. The owner red-boxed it: the card must
 * END ~16dp below the lower of the "Register Now" CTA bottom and the figure's waist.
 *
 * CI layout data pins that block exactly: with the card constrained to `229dp` the copy Column's
 * last child (the `48dp` CTA) was starved to `14dp`, i.e. the frozen script -> title -> dash ->
 * tagline -> prize stack is `181dp` and the whole copy block is `181 + 48 = ` [HERO_COPY_STACK]
 * `= 229dp`, invariant with size (DEC-004v2 §3.1 scales no typography and the inner spacers are
 * fixed). The card therefore hugs `20 * s + 229 + 16 * s` = [HERO_COPY_BOUND] `= 265dp` at
 * s = 1 — a [HERO_CROP] `= 55dp` crop of the retired band — and [HERO_PAD_BOTTOM] * s is the
 * red-box tail. The crop is subtracted from BOTH the scale-driven target and the band, so the
 * hero stays responsive instead of becoming a hardcoded height (DEC-008 §1 in
 * `docs/contracts/home-ui.md`).
 *
 * Every value here is a layout constant or an `availableHeight`/`s` derivation: no device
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
     * DEC-008 hero copy-block padding. `HERO_PAD_BOTTOM` IS the red box: the card ends
     * `16.dp * s` below the CTA (the owner's ~16dp), and because [HERO_MAX] leaves
     * [HERO_CAP_GUARD] of slack above the copy bound, the frozen copy — CTA included — can
     * never be squeezed below its `48.dp` target or clipped (DEC-004v2 §4.5 / DEC-006 D2).
     */
    val HERO_PAD_TOP: Dp = 20.dp
    val HERO_PAD_BOTTOM: Dp = 16.dp

    /**
     * The frozen hero copy block: `181dp` of script -> title -> orange dash -> tagline ->
     * prize, plus the `48dp` "Register Now" CTA = `229dp`. Never scales, which is exactly what
     * makes the cropped card copy-bound.
     */
    val HERO_COPY_STACK: Dp = 229.dp

    /**
     * DEC-008 owner red box: the copy bound the card hugs — [HERO_PAD_TOP] + [HERO_COPY_STACK]
     * + [HERO_PAD_BOTTOM] = `265.dp` at s = 1. This replaces the retired `320.dp` band.
     */
    val HERO_COPY_BOUND: Dp = HERO_COPY_STACK + HERO_PAD_TOP + HERO_PAD_BOTTOM

    /**
     * DEC-008 crop: `320.dp - HERO_COPY_BOUND` = the dead navy tail that the crop removes.
     * Subtracted from the scale-driven target and from both band edges, so target and ceiling
     * move down by the same delta.
     */
    val HERO_CROP: Dp = 320.dp - HERO_COPY_BOUND

    /**
     * D4 growth cap (`heightIn(max = ...)`), deliberately [HERO_CAP_GUARD] above
     * [HERO_COPY_BOUND]: it still bounds hero growth (the ARC-70 defect was a `473dp` hero on
     * the 600dp tablet column) but it can never fall below the copy block, so the card wraps its
     * copy (`265dp` at s = 1) instead of starving the CTA or clipping it. The guard is 8dp rather
     * than the theoretical minimum so line-box rounding in the copy Column can never reach the
     * cap: CI measured a 4dp deficit (a `48dp` CTA clipped to `44dp` by the card) when the band
     * had only 4dp of slack.
     */
    val HERO_CAP_GUARD: Dp = 8.dp
    val HERO_MAX: Dp = HERO_COPY_BOUND + HERO_CAP_GUARD

    /** Compact-width hero band: `[160, 320 - 55]`. The floor stays copy/touch driven. */
    val HERO_MIN: Dp = 160.dp

    /** §5 medium/expanded-width hero band floor: `280 - 55`; ceiling shared with [HERO_COPY_BOUND]. */
    val TABLET_HERO_MIN: Dp = 280.dp - HERO_CROP

    /** §5 centered content column cap for width classes `>= 600.dp`. */
    val TABLET_CONTENT_MAX_WIDTH: Dp = 600.dp

    /** §3 clamped vertical scale. Medium/expanded width pins `s = 1.0` (no tablet stretch). */
    fun scaleFor(availableHeight: Dp, isTablet: Boolean): Float =
        if (isTablet) {
            SCALE_MAX
        } else {
            (availableHeight / DESIGN_BASELINE_HEIGHT).coerceIn(SCALE_MIN, SCALE_MAX)
        }

    /**
     * DEC-008 hero target: the DEC-004v2 §2 target lowered by [HERO_CROP] `* s`, clamped into the
     * cropped band `[160 | 225, HERO_COPY_BOUND]`. The rendered card is this target or its own
     * copy block, whichever is taller, and never exceeds [HERO_MAX].
     */
    fun heroFor(availableHeight: Dp, scale: Float, isTablet: Boolean): Dp {
        val min = if (isTablet) TABLET_HERO_MIN else HERO_MIN
        return (availableHeight * HERO_FACTOR - HERO_CROP * scale).coerceIn(min, HERO_COPY_BOUND)
    }
}

/**
 * Vertical responsive metrics supplied by [LocalHomeMetrics].
 * Default is the frozen v1.2.3 look, so existing compositions remain reversible by construction.
 *
 * [heroHeight] is the DEC-008 target (also consumed by the skeleton hero block, so the loading
 * state follows the crop automatically) and [heroHeightMax] is the ceiling the populated card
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
     * collapse the hero onto its ceiling and starve the copy block.
     */
    val heroHeightMax: Dp = if (heroHeight > heroCeiling) heroHeight else heroCeiling

    /** Applies the vertical-only clamped scale to a baseline vertical metric. */
    fun vs(dp: Dp): Dp = dp * scale

    /** Scale-driven hero copy-block paddings (DEC-008); the bottom one is the red-box tail. */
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

val LocalHomeMetrics = compositionLocalOf {
    HomeMetrics(1f, HomeResponsive.HERO_COPY_BOUND, HomeSizeClass.Compact, null)
}
