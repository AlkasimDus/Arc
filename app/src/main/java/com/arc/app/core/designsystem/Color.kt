package com.arc.app.core.designsystem

/**
 * Legacy constant aliases for the Arc brand palette (docs/design/ui.md §2.1, v0.4).
 * Canonical Compose tokens live in `com.arc.app.ui.theme.ArcColors`; screens and
 * shared components consume those tokens rather than raw colors.
 */
object ArcColors {
    // Brand — Electric Orange (primary action / energy)
    const val ORANGE_300 = 0xFFFF8A3D
    const val ORANGE_500 = 0xFFFF6B00
    const val ORANGE_600 = 0xFFFF6B00
    const val ORANGE_700 = 0xFFB45309

    // Brand — Deep Navy (structure / trust)
    const val NAVY_950 = 0xFF060D1C
    const val NAVY_900 = 0xFF060D1C
    const val NAVY_800 = 0xFF0C1830
    const val NAVY_700 = 0xFF132342
    const val NAVY_600 = 0xFF1B3057

    // Neutrals — white / cool grey
    const val WHITE = 0xFFFFFFFF
    const val GREY_50 = 0xFFF5F7FA
    const val GREY_100 = 0xFFEDF1F7
    const val GREY_200 = 0xFFD9E0EA
    const val GREY_400 = 0xFFB8C4D9
    const val GREY_600 = 0xFF7A8BA8
    const val GREY_900 = 0xFF060D1C
    const val TEXT_ON_DARK = 0xFFFFFFFF

    // Semantic (status — never brand-confused)
    const val SUCCESS = 0xFF39D98A
    const val ERROR = 0xFFFF5D6C
    const val WARNING = 0xFFFFD60A
    const val INFO = 0xFF49D6FF
    const val VIOLET = 0xFFA493FF
}
