package com.arc.app.core.designsystem

/**
 * Stage 5 design system color tokens — sampled from brand/earena-logo.png.
 * Source of truth: docs/05-design-system.md §2. NEVER hardcode colors in screens.
 */
object ArcColors {
    // Brand — Orange (primary action / energy)
    const val ORANGE_300 = 0xFFFFB067
    const val ORANGE_500 = 0xFFF97A0E
    const val ORANGE_600 = 0xFFE06A05
    const val ORANGE_700 = 0xFFC25A04

    // Brand — Navy (structure / trust)
    const val NAVY_950 = 0xFF070726
    const val NAVY_900 = 0xFF0A0A38
    const val NAVY_800 = 0xFF0C1B4C
    const val NAVY_700 = 0xFF102460
    const val NAVY_600 = 0xFF1A3380

    // Neutrals — white/grey
    const val WHITE = 0xFFFFFFFF
    const val GREY_50 = 0xFFF5F6F8
    const val GREY_100 = 0xFFEAECF0
    const val GREY_200 = 0xFFE4E7EC
    const val GREY_400 = 0xFF98A2B3
    const val GREY_600 = 0xFF475467
    const val GREY_900 = 0xFF101828
    const val TEXT_ON_DARK = 0xFFF2F4F7

    // Semantic (status — never brand-confused)
    const val SUCCESS = 0xFF12B76A
    const val ERROR = 0xFFF04438
    const val WARNING = 0xFFF79009
    const val INFO = 0xFF2E90FA
}
