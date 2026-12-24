package com.arc.app.feature.home.ui.components

/**
 * Stable `testTag` values for the Home feed state components.
 * Shared by previews, unit tests and the HomeScreen wiring.
 */
internal object HomeComponentTags {
    const val Skeleton = "home_skeleton"

    /** Lives inside [SkeletonHome]'s cleared semantics subtree — must stay invisible to tests and TalkBack. */
    const val SkeletonHero = "home_skeleton_hero"

    const val EmptyPitch = "home_empty_pitch"
    const val EmptyRetry = "home_empty_retry"
    const val Error = "home_error"
    const val ErrorRetry = "home_error_retry"
    const val OfflineBanner = "home_offline_banner"
    const val OfflineRetry = "home_offline_retry"
    const val MinuteTicker = "home_minute_ticker"
}
