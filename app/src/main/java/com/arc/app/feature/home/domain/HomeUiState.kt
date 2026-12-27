package com.arc.app.feature.home.domain

import com.arc.app.R
import com.arc.app.core.domain.AppError
import com.arc.app.feature.home.domain.model.FeaturedTournament
import com.arc.app.feature.home.domain.model.HomeFeed
import com.arc.app.feature.home.domain.model.HomePlayer
import com.arc.app.feature.home.domain.model.HomeRecentActivity
import com.arc.app.feature.home.domain.model.HomeRoute
import com.arc.app.feature.home.domain.model.HeroItem
import com.arc.app.feature.home.domain.model.LiveMatch
import com.arc.app.feature.home.domain.model.QuickAction
import com.arc.app.feature.home.domain.model.ResumeCard
import java.text.NumberFormat
import java.util.Locale

/**
 * State consumed by the stateless Home screen (ARC-50). The ViewModel owns
 * every transition; the screen only renders [Populated] fields or shows
 * [Loading]/[Error].
 */
sealed interface HomeUiState {
    data object Loading : HomeUiState

    data class Populated(
        val handle: String,
        val unreadChat: Int,
        val hero: HeroItem,
        val featured: FeaturedTournament?,
        val live: List<LiveMatch>,
        val quickActions: List<QuickAction>,
        val resume: ResumeCard?,
        /** True when this snapshot is a last-known cache served offline. */
        val isStale: Boolean = false,
        val recentActivity: HomeRecentActivity = HomeRecentActivity(),
    ) : HomeUiState

    data class Error(
        val message: String,
        val retry: () -> Unit,
    ) : HomeUiState
}

/** Builds the [HomeUiState.Populated] view from a feed snapshot. */
internal fun HomeFeed.toHomeUiState(isStale: Boolean = false): HomeUiState.Populated =
    HomeUiState.Populated(
        handle = summary.profile.displayName.ifBlank {
            summary.profile.username.orEmpty().ifBlank { "Player" }
        },
        unreadChat = summary.unreadChat,
        hero = buildHero(featured),
        featured = featured.firstOrNull(),
        live = live,
        quickActions = defaultQuickActions(),
        resume = resume,
        isStale = isStale,
        recentActivity = activity,
    )

/**
 * Hero carousel derived from the first featured tournament, falling back to a
 * static "find a match" hero when there is nothing featured. No RPC returns a
 * hero, so the repository layer owns this derivation.
 */
internal fun buildHero(featured: List<FeaturedTournament>): HeroItem {
    val first = featured.firstOrNull() ?: return HeroItem(
        script = "Arc",
        title = "Find your next match",
        tagline = "Friendlies, tournaments and live action.",
        prizeLabel = null,
        ctaLabel = "Browse friendlies",
        pageCount = 1,
        activePage = 0,
    )
    return HeroItem(
        script = first.organizer?.ifBlank { null } ?: "Arc",
        title = first.name,
        tagline = first.description?.ifBlank { null }
            ?: first.format?.let { "Format: $it" }.orEmpty(),
        prizeLabel = first.prizePool?.let { formatPrize(it) },
        ctaLabel = "View tournament",
        pageCount = featured.size.coerceAtLeast(1),
        activePage = 0,
    )
}

private fun formatPrize(prizePool: Int): String =
    "$" + NumberFormat.getNumberInstance(Locale.US).format(prizePool)

/** Static quick actions for the home feed (no server data required). */
internal fun defaultQuickActions(): List<QuickAction> = listOf(
    QuickAction(
        id = "friendlies",
        labelRes = R.string.nav_friendlies,
        tintKey = "primary",
        route = HomeRoute.Friendlies,
    ),
    QuickAction(
        id = "tournaments",
        labelRes = R.string.nav_tournaments,
        tintKey = "accent",
        route = HomeRoute.Tournaments,
    ),
    QuickAction(
        id = "chat",
        labelRes = R.string.nav_chat,
        tintKey = "success",
        route = HomeRoute.Chat,
    ),
    QuickAction(
        id = "me",
        labelRes = R.string.nav_profile,
        tintKey = "warning",
        route = HomeRoute.Me,
    ),
)

/** Display name fallback for a player with an empty display name. */
internal fun HomePlayer.displayLabel(): String =
    displayName.ifBlank { username.orEmpty().ifBlank { "Opponent" } }

/** User-facing copy for a repository failure, mapped at the UI boundary. */
fun AppError.userMessage(): String = when (this) {
    AppError.Network -> "You're offline. Showing your last saved feed."
    is AppError.Http ->
        if (statusCode == 401) "Your session expired. Please sign in again."
        else "The server returned an error ($statusCode). Please try again."
    AppError.Serialization -> "We couldn't read the latest feed. Please try again."
    AppError.Unknown -> "Something went wrong. Please try again."
}
