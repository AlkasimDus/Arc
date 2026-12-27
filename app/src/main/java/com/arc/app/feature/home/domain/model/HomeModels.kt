package com.arc.app.feature.home.domain.model

import kotlinx.serialization.Serializable

/**
 * Caller-safe home feed models (ARC-51).
 *
 * Every field mirrors a projection returned by the `home_*` RPCs
 * (`supabase/migrations/20261223030001_home_schema_and_rpcs.sql`). The RPCs
 * never send room codes, passwords, or other users' private stats, and the
 * repository mapping never reads them if present. Blocked users' rooms and
 * tournaments are excluded server-side; the mapping drops the caller's own
 * listings as defense in depth.
 */

/** Public display identity for another user (no private fields). */
@Serializable
data class HomePlayer(
    val userId: String,
    val displayName: String,
    val username: String? = null,
    val avatarUrl: String? = null,
)

/** The caller's own profile projection. */
@Serializable
data class HomeProfile(
    val userId: String,
    val displayName: String,
    val username: String? = null,
    val avatarUrl: String? = null,
    val platform: String? = null,
    val region: String? = null,
)

/** `home_user_summary` result: profile plus caller-only counts/badges. */
@Serializable
data class HomeUserSummary(
    val profile: HomeProfile,
    val unreadNotifications: Int = 0,
    val unreadChat: Int = 0,
    val activeSessionCount: Int = 0,
    val seriesPlayed: Int = 0,
    val seriesWon: Int = 0,
)

/** Open 1v1 room highlight (`home_room_highlights`). Secrets are never present. */
@Serializable
data class RoomHighlight(
    val listingId: String,
    val host: HomePlayer,
    val platform: String,
    val seriesFormat: String,
    val teamType: String,
    val region: String? = null,
    val language: String? = null,
    val matchLengthMinutes: Int? = null,
    val expiresAt: String? = null,
    val createdAt: String? = null,
)

/** Featured (upcoming, open) tournament (`home_featured_tournaments`). */
@Serializable
data class FeaturedTournament(
    val id: String,
    val name: String,
    val description: String? = null,
    val organizer: String? = null,
    val format: String? = null,
    val maxParticipants: Int? = null,
    val startsAt: String? = null,
    val prizePool: Int? = null,
    val status: String,
    val registrationOpen: Boolean = false,
    val participantCount: Int = 0,
    val createdAt: String? = null,
) {
    /** Display label for the prize pool, or null when no pool is set. */
    val prizeLabel: String?
        get() = prizePool?.let { "$${it}" }
}

/** A match currently in play (`home_live_now`, server status `ready`). */
@Serializable
data class LiveMatch(
    val id: String,
    val tournamentId: String? = null,
    val round: Int? = null,
    val position: Int? = null,
    val playerA: HomePlayer,
    val playerB: HomePlayer,
    val scoreA: Int = 0,
    val scoreB: Int = 0,
    val minute: Int? = null,
    val status: String,
    val createdAt: String? = null,
) {
    val isLive: Boolean
        get() = status.equals("ready", ignoreCase = true)
}

/** Active match/lobby resume card (`home_resume_card`). Null when nothing to resume. */
@Serializable
data class ResumeCard(
    val sessionId: String,
    val status: String,
    val role: String,
    val platform: String,
    val seriesFormat: String,
    val teamType: String,
    val currentGameNo: Int,
    val maxGames: Int,
    val hostSeriesWins: Int,
    val joinerSeriesWins: Int,
    val expiresAt: String? = null,
    val opponent: HomePlayer? = null,
)

/** Hero carousel item for the top of the home feed. */
data class HeroItem(
    val script: String,
    val title: String,
    val tagline: String,
    val prizeLabel: String? = null,
    val ctaLabel: String,
    val pageCount: Int = 1,
    val activePage: Int = 0,
)

/** Quick-action tile on the home feed. [route] is a callback target, not a navigation import. */
data class QuickAction(
    val id: String,
    val labelRes: Int,
    val tintKey: String,
    val route: HomeRoute,
)

/** Navigation targets the home feed can request. No feature imports. */
sealed interface HomeRoute {
    data object Friendlies : HomeRoute
    data object Tournaments : HomeRoute
    data object Chat : HomeRoute
    data object Me : HomeRoute
    data class Featured(val id: String) : HomeRoute
    data class Live(val id: String) : HomeRoute
    data class QuickAction(val id: String) : HomeRoute
}

/** Caller-only notification projection (`home_recent_activity.notifications`). */
@Serializable
data class HomeNotification(
    val id: String,
    val type: String,
    val title: String? = null,
    val body: String? = null,
    val readAt: String? = null,
    val createdAt: String? = null,
)

/** Recent friendly involving the caller (`home_recent_activity.friendlies`). */
@Serializable
data class HomeFriendly(
    val matchId: String,
    val opponent: HomePlayer,
    val status: String,
    val result: String? = null,
    val createdAt: String? = null,
)

/** Recent completed session of the caller (`home_recent_activity.sessions`). */
@Serializable
data class HomeCompletedSession(
    val sessionId: String,
    val opponent: HomePlayer,
    val seriesFormat: String,
    val status: String,
    val hostSeriesWins: Int,
    val joinerSeriesWins: Int,
    val completedAt: String? = null,
)

/** `home_recent_activity` result: caller-only activity buckets. */
@Serializable
data class HomeRecentActivity(
    val notifications: List<HomeNotification> = emptyList(),
    val friendlies: List<HomeFriendly> = emptyList(),
    val sessions: List<HomeCompletedSession> = emptyList(),
)

/**
 * One full home feed snapshot: the six `home_*` RPC results mapped to domain
 * models. Non-essential sections degrade to empty/null on failure; [summary]
 * is required, so a snapshot always carries the caller's profile and badges.
 */
@Serializable
data class HomeFeed(
    val summary: HomeUserSummary,
    val resume: ResumeCard? = null,
    val highlights: List<RoomHighlight> = emptyList(),
    val featured: List<FeaturedTournament> = emptyList(),
    val live: List<LiveMatch> = emptyList(),
    val activity: HomeRecentActivity = HomeRecentActivity(),
)
