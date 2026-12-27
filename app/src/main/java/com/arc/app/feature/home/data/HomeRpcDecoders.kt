package com.arc.app.feature.home.data

import com.arc.app.feature.home.domain.model.FeaturedTournament
import com.arc.app.feature.home.domain.model.HomeCompletedSession
import com.arc.app.feature.home.domain.model.HomeFeed
import com.arc.app.feature.home.domain.model.HomeFriendly
import com.arc.app.feature.home.domain.model.HomeNotification
import com.arc.app.feature.home.domain.model.HomePlayer
import com.arc.app.feature.home.domain.model.HomeProfile
import com.arc.app.feature.home.domain.model.HomeRecentActivity
import com.arc.app.feature.home.domain.model.HomeUserSummary
import com.arc.app.feature.home.domain.model.LiveMatch
import com.arc.app.feature.home.domain.model.ResumeCard
import com.arc.app.feature.home.domain.model.RoomHighlight
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/**
 * Pure decoders for the six `home_*` RPC responses (ARC-49).
 *
 * The envelope is `{"ok": true, "data": ...}` or
 * `{"ok": false, "error": {"code", "message", "retryable"}}`. All mappings
 * use `ignoreUnknownKeys`, so secret or private fields (room codes,
 * passwords, other users' stats) can never leak into domain models even if
 * a server build ever sent them.
 */

internal val homeRpcJson = Json { ignoreUnknownKeys = true }

/** Decoded envelope: either the `data` payload or a typed error. */
sealed interface HomeRpcDecoded {
    data class Data(val data: JsonElement) : HomeRpcDecoded
    data class Error(val error: HomeRpcError) : HomeRpcDecoded
}

internal fun decodeHomeEnvelope(body: String): HomeRpcDecoded = try {
    val envelope = homeRpcJson.decodeFromString<HomeEnvelopeWire>(body)
    if (envelope.ok) {
        // `home_resume_card` legitimately returns `data: null`; surface it as
        // JsonNull so decoders can distinguish "nothing to resume" from errors.
        HomeRpcDecoded.Data(envelope.data ?: JsonNull)
    } else {
        val error = envelope.error ?: throw SerializationException("home RPC error without details")
        HomeRpcDecoded.Error(
            HomeRpcError.Server(
                code = error.code,
                message = error.message,
                retryable = error.retryable,
            ),
        )
    }
} catch (_: Exception) {
    HomeRpcDecoded.Error(HomeRpcError.Serialization)
}

private fun HomeRpcDecoded.requireData(): JsonElement =
    when (this) {
        is HomeRpcDecoded.Data -> data
        is HomeRpcDecoded.Error -> throw SerializationException("home RPC failed: ${error}")
    }

/** `home_user_summary` → [HomeUserSummary]. */
internal fun decodeHomeUserSummary(body: String): HomeUserSummary {
    val data = decodeHomeEnvelope(body).requireData() as? JsonObject
        ?: throw SerializationException("home_user_summary data is not an object")
    val profile = data.childObject("profile")
    return HomeUserSummary(
        profile = HomeProfile(
            userId = profile.string("user_id"),
            displayName = profile.stringOrNull("display_name").orEmpty(),
            username = profile.stringOrNull("username"),
            avatarUrl = profile.stringOrNull("avatar_url"),
            platform = profile.stringOrNull("platform"),
            region = profile.stringOrNull("region"),
        ),
        unreadNotifications = data.intOrNull("unread_notifications") ?: 0,
        unreadChat = data.intOrNull("unread_chat") ?: 0,
        activeSessionCount = data.intOrNull("active_session_count") ?: 0,
        seriesPlayed = data.intOrNull("series_played") ?: 0,
        seriesWon = data.intOrNull("series_won") ?: 0,
    )
}

/**
 * `home_resume_card` → [ResumeCard]?; the RPC returns `data: null` when there
 * is nothing to resume.
 */
internal fun decodeHomeResumeCard(body: String): ResumeCard? {
    val data = decodeHomeEnvelope(body).requireData()
    if (data is JsonNull) return null
    val obj = data as? JsonObject ?: throw SerializationException("home_resume_card data is not an object")
    val opponentElement = obj["opponent"]
    val opponent = if (opponentElement == null || opponentElement is JsonNull) null
        else decodeHomePlayer(opponentElement as JsonObject)
    return ResumeCard(
        sessionId = obj.string("session_id"),
        status = obj.string("status"),
        role = obj.string("role"),
        platform = obj.string("platform"),
        seriesFormat = obj.string("series_format"),
        teamType = obj.string("team_type"),
        currentGameNo = obj.intOrNull("current_game_no") ?: 1,
        maxGames = obj.intOrNull("max_games") ?: 1,
        hostSeriesWins = obj.intOrNull("host_series_wins") ?: 0,
        joinerSeriesWins = obj.intOrNull("joiner_series_wins") ?: 0,
        expiresAt = obj.stringOrNull("expires_at"),
        opponent = opponent,
    )
}

/**
 * `home_room_highlights` → open rooms, newest first. The RPC excludes blocked
 * hosts and the caller; the mapping additionally drops the caller's own
 * listings as defense in depth. Secret fields are never read.
 */
internal fun decodeHomeRoomHighlights(body: String, callerId: String?): List<RoomHighlight> {
    val data = decodeHomeEnvelope(body).requireData() as? JsonArray
        ?: throw SerializationException("home_room_highlights data is not an array")
    return data.mapNotNull { element ->
        val obj = element as? JsonObject ?: return@mapNotNull null
        val highlight = RoomHighlight(
            listingId = obj.stringOrNull("listing_id") ?: return@mapNotNull null,
            host = decodeHomePlayer(obj.childObject("host")),
            platform = obj.stringOrNull("platform").orEmpty(),
            seriesFormat = obj.stringOrNull("series_format").orEmpty(),
            teamType = obj.stringOrNull("team_type").orEmpty(),
            region = obj.stringOrNull("region"),
            language = obj.stringOrNull("language"),
            matchLengthMinutes = obj.intOrNull("match_length_minutes"),
            expiresAt = obj.stringOrNull("expires_at"),
            createdAt = obj.stringOrNull("created_at"),
        )
        if (callerId != null && highlight.host.userId == callerId) null else highlight
    }
}

/** `home_featured_tournaments` → upcoming open tournaments. */
internal fun decodeHomeFeaturedTournaments(body: String): List<FeaturedTournament> {
    val data = decodeHomeEnvelope(body).requireData() as? JsonArray
        ?: throw SerializationException("home_featured_tournaments data is not an array")
    return data.mapNotNull { element ->
        val obj = element as? JsonObject ?: return@mapNotNull null
        FeaturedTournament(
            id = obj.stringOrNull("tournament_id") ?: return@mapNotNull null,
            name = obj.stringOrNull("name").orEmpty(),
            description = obj.stringOrNull("description"),
            organizer = obj.stringOrNull("organizer"),
            format = obj.stringOrNull("format"),
            maxParticipants = obj.intOrNull("max_participants"),
            startsAt = obj.stringOrNull("starts_at"),
            prizePool = obj.intOrNull("prize_pool"),
            status = obj.stringOrNull("status").orEmpty(),
            registrationOpen = obj.booleanOrNull("registration_open") ?: false,
            participantCount = obj.intOrNull("participant_count") ?: 0,
            createdAt = obj.stringOrNull("created_at"),
        )
    }
}

/** `home_live_now` → matches currently in play. */
internal fun decodeHomeLiveNow(body: String): List<LiveMatch> {
    val data = decodeHomeEnvelope(body).requireData() as? JsonArray
        ?: throw SerializationException("home_live_now data is not an array")
    return data.mapNotNull { element ->
        val obj = element as? JsonObject ?: return@mapNotNull null
        LiveMatch(
            id = obj.stringOrNull("match_id") ?: return@mapNotNull null,
            tournamentId = obj.stringOrNull("tournament_id"),
            round = obj.intOrNull("round"),
            position = obj.intOrNull("position"),
            playerA = decodeHomePlayer(obj.childObject("player_a")),
            playerB = decodeHomePlayer(obj.childObject("player_b")),
            scoreA = obj.intOrNull("score_a") ?: 0,
            scoreB = obj.intOrNull("score_b") ?: 0,
            minute = obj.intOrNull("minute"),
            status = obj.stringOrNull("status").orEmpty(),
            createdAt = obj.stringOrNull("created_at"),
        )
    }
}

/** `home_recent_activity` → caller-only activity buckets. */
internal fun decodeHomeRecentActivity(body: String): HomeRecentActivity {
    val data = decodeHomeEnvelope(body).requireData() as? JsonObject
        ?: throw SerializationException("home_recent_activity data is not an object")
    return HomeRecentActivity(
        notifications = data.arrayOrNull("notifications").orEmpty().mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            HomeNotification(
                id = obj.stringOrNull("notification_id") ?: return@mapNotNull null,
                type = obj.stringOrNull("type").orEmpty(),
                title = obj.stringOrNull("title"),
                body = obj.stringOrNull("body"),
                readAt = obj.stringOrNull("read_at"),
                createdAt = obj.stringOrNull("created_at"),
            )
        },
        friendlies = data.arrayOrNull("friendlies").orEmpty().mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            HomeFriendly(
                matchId = obj.stringOrNull("match_id") ?: return@mapNotNull null,
                opponent = decodeHomePlayer(obj.childObject("opponent")),
                status = obj.stringOrNull("status").orEmpty(),
                result = obj.stringOrNull("result"),
                createdAt = obj.stringOrNull("created_at"),
            )
        },
        sessions = data.arrayOrNull("sessions").orEmpty().mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            HomeCompletedSession(
                sessionId = obj.stringOrNull("session_id") ?: return@mapNotNull null,
                opponent = decodeHomePlayer(obj.childObject("opponent")),
                seriesFormat = obj.stringOrNull("series_format").orEmpty(),
                status = obj.stringOrNull("status").orEmpty(),
                hostSeriesWins = obj.intOrNull("host_series_wins") ?: 0,
                joinerSeriesWins = obj.intOrNull("joiner_series_wins") ?: 0,
                completedAt = obj.stringOrNull("completed_at"),
            )
        },
    )
}

/** Assembles a [HomeFeed] from the six decoded RPC results. */
internal fun buildHomeFeed(
    summary: HomeUserSummary,
    resume: ResumeCard?,
    highlights: List<RoomHighlight>,
    featured: List<FeaturedTournament>,
    live: List<LiveMatch>,
    activity: HomeRecentActivity,
): HomeFeed = HomeFeed(
    summary = summary,
    resume = resume,
    highlights = highlights,
    featured = featured,
    live = live,
    activity = activity,
)

internal fun decodeHomePlayer(obj: JsonObject): HomePlayer = HomePlayer(
    userId = obj.string("user_id"),
    displayName = obj.stringOrNull("display_name").orEmpty(),
    username = obj.stringOrNull("username"),
    avatarUrl = obj.stringOrNull("avatar_url"),
)

// ── Small JsonObject accessors (kept local to the home data layer) ──────────

private fun JsonObject.string(key: String): String =
    (this[key] as? JsonPrimitive)?.contentOrNull
        ?: throw SerializationException("missing string field: $key")

private fun JsonObject.stringOrNull(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull

private fun JsonObject.intOrNull(key: String): Int? =
    (this[key] as? JsonPrimitive)?.intOrNull

private fun JsonObject.booleanOrNull(key: String): Boolean? =
    (this[key] as? JsonPrimitive)?.booleanOrNull

private fun JsonObject.childObject(key: String): JsonObject =
    this[key] as? JsonObject ?: throw SerializationException("missing object field: $key")

private fun JsonObject.arrayOrNull(key: String): List<JsonElement>? =
    (this[key] as? JsonArray)?.map { it as JsonElement }
