package com.arc.app.feature.home.ui

/** Top-level destinations used by the Home tab's own bottom bar (no shell internals). */
object HomeRoutes {
    const val HOME = "home"
    const val TOURNAMENTS = "tournaments"
    const val FRIENDLIES = "friendlies"
    const val CHAT = "chat"
    const val PROFILE = "profile"
}

/**
 * Stateless input for the Home screen. Agent 3 supplies live feed state later;
 * [Populated] renders the frozen HOMEPAGE-SPEC v1 composition with preview data.
 */
sealed interface HomeUiState {
    data class Populated(
        val handle: String = "Alex",
        val searchQuery: String = "",
        val unreadChat: Int = 3,
    ) : HomeUiState

    /** Signed-out users keep the existing welcome placeholder until onboarding returns. */
    data object SignedOut : HomeUiState

    companion object {
        val Default: HomeUiState = Populated()
    }
}

/** Navigation and interaction callbacks; defaults keep [HomeScreen] easy to preview/test. */
data class HomeCallbacks(
    val onNavigate: (String) -> Unit = {},
    val onNotifications: () -> Unit = {},
    val onSearchQueryChange: (String) -> Unit = {},
    val onSearchSubmit: (String) -> Unit = {},
    val onFilter: () -> Unit = {},
    val onHeroAction: () -> Unit = {},
    val onCategory: (String) -> Unit = {},
    val onSeeAllFeatured: () -> Unit = {},
    val onFeaturedTournament: () -> Unit = {},
    val onSeeAllLive: () -> Unit = {},
    val onLiveMatch: (String) -> Unit = {},
    val onJoinTournament: () -> Unit = {},
    val onCreateFriendly: () -> Unit = {},
    val onMyStats: () -> Unit = {},
    val onInviteFriend: () -> Unit = {},
)
