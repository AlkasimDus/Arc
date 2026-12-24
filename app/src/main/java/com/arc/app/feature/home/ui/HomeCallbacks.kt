package com.arc.app.feature.home.ui

import com.arc.app.feature.home.domain.HomeUiState
import com.arc.app.feature.home.domain.defaultQuickActions
import com.arc.app.feature.home.domain.model.FeaturedTournament
import com.arc.app.feature.home.domain.model.HeroItem
import com.arc.app.feature.home.domain.model.HomePlayer
import com.arc.app.feature.home.domain.model.HomeRecentActivity
import com.arc.app.feature.home.domain.model.HomeRoute
import com.arc.app.feature.home.domain.model.LiveMatch

/**
 * Navigation and interaction callbacks for the stateless Home screen (ARC-57).
 * [onRoute] emits domain [HomeRoute] targets; [onNavigate] preserves the
 * `ArcAppShell` string-route seam without importing shell internals.
 */
data class HomeCallbacks(
    val onNavigate: (String) -> Unit = {},
    val onRoute: (HomeRoute) -> Unit = { route -> onNavigate(route.shellRoute()) },
    val onNotifications: () -> Unit = {},
    val onSearchQueryChange: (String) -> Unit = {},
    val onSearchSubmit: (String) -> Unit = {},
    val onFilter: () -> Unit = {},
    val onHeroAction: () -> Unit = {},
    val onCategory: (String) -> Unit = {},
    val onRetry: () -> Unit = {},
)

/** Maps domain navigation targets onto the app shell's top-level route strings. */
internal fun HomeRoute.shellRoute(): String = when (this) {
    HomeRoute.Tournaments -> "tournaments"
    HomeRoute.Friendlies -> "friendlies"
    HomeRoute.Chat -> "chat"
    HomeRoute.Me -> "profile"
    is HomeRoute.Featured -> "tournaments"
    is HomeRoute.Live -> "friendlies"
    is HomeRoute.QuickAction -> id
}

/**
 * Static domain-contract fallback mirroring the ARC-49 seed, so previews and
 * standalone composition work without a repository or network.
 */
internal object HomePreviewSeed {
    fun populated(
        isStale: Boolean = false,
        recentActivity: HomeRecentActivity = HomeRecentActivity(),
    ): HomeUiState.Populated = HomeUiState.Populated(
        handle = "Alex",
        unreadChat = 3,
        hero = HeroItem(
            script = "Arc",
            title = "Summer Cup 2026",
            tagline = "Play . Compete . Enjoy",
            prizeLabel = "$5,000",
            ctaLabel = "Register Now",
            pageCount = 3,
            activePage = 0,
        ),
        featured = FeaturedTournament(
            id = "sef-championship-2026",
            name = "SEF eFootball Championship 2026",
            description = "Play . Compete . Enjoy",
            organizer = "Sade Esport Federation",
            format = "1v1",
            maxParticipants = 128,
            startsAt = "Dec 20 - 31, 2026",
            prizePool = 5000,
            status = "open",
            registrationOpen = true,
            participantCount = 128,
        ),
        live = listOf(
            LiveMatch(
                id = "rangers-united",
                playerA = player("Rangers", "rangers"),
                playerB = player("United", "united"),
                scoreA = 1,
                scoreB = 0,
                minute = 32,
                status = "ready",
            ),
            LiveMatch(
                id = "ninja-shroud",
                playerA = player("Ninja", "ninja"),
                playerB = player("Shroud", "shroud"),
                scoreA = 2,
                scoreB = 1,
                minute = 68,
                status = "ready",
            ),
            LiveMatch(
                id = "tenz-s1mple",
                playerA = player("TenZ", "tenz"),
                playerB = player("s1mple", "s1mple"),
                scoreA = 0,
                scoreB = 0,
                minute = 12,
                status = "ready",
            ),
        ),
        quickActions = defaultQuickActions(),
        resume = null,
        isStale = isStale,
        recentActivity = recentActivity,
    )

    private fun player(name: String, id: String) = HomePlayer(userId = id, displayName = name)

    /** Label used by [HomeRecentActivitySection] previews and tests. */
    const val RECENT_ACTIVITY_TITLE = "Recent Activity"
}
