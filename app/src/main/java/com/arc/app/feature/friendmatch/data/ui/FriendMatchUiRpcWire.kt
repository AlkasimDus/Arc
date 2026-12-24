package com.arc.app.feature.friendmatch.data.ui

import com.arc.app.feature.friendmatch.ui.common.ConfirmedGameScoreUi
import com.arc.app.feature.friendmatch.ui.common.FriendCardUi
import com.arc.app.feature.friendmatch.ui.common.FriendRequestCardUi
import com.arc.app.feature.friendmatch.ui.common.FriendRequestStatusUi
import com.arc.app.feature.friendmatch.ui.common.GameAttemptStatusUi
import com.arc.app.feature.friendmatch.ui.common.GameAttemptUi
import com.arc.app.feature.friendmatch.ui.common.GameStatsUi
import com.arc.app.feature.friendmatch.ui.common.HeadToHeadUi
import com.arc.app.feature.friendmatch.ui.common.JoinMethodUi
import com.arc.app.feature.friendmatch.ui.common.MatchHistoryItemUi
import com.arc.app.feature.friendmatch.ui.common.MatchRequestCardUi
import com.arc.app.feature.friendmatch.ui.common.MatchRulesUi
import com.arc.app.feature.friendmatch.ui.common.MatchSessionUi
import com.arc.app.feature.friendmatch.ui.common.PageUi
import com.arc.app.feature.friendmatch.ui.common.ParticipantRoleUi
import com.arc.app.feature.friendmatch.ui.common.PlayerStatsBucketUi
import com.arc.app.feature.friendmatch.ui.common.PlayerStatsUi
import com.arc.app.feature.friendmatch.ui.common.PrivateGameCodeUi
import com.arc.app.feature.friendmatch.ui.common.PublicPlayerUi
import com.arc.app.feature.friendmatch.ui.common.RoomListingCardUi
import com.arc.app.feature.friendmatch.ui.common.SeriesResultUi
import com.arc.app.feature.friendmatch.ui.common.SeriesStatsUi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject

/** Wire DTOs for the Friend Match RPC envelope and the frozen §3 response shapes. */
internal val friendMatchUiJson = Json { ignoreUnknownKeys = true }

@Serializable
internal data class FriendMatchRpcEnvelopeWire(
    val ok: Boolean,
    val data: JsonObject? = null,
    val error: FriendMatchRpcErrorWire? = null,
)

@Serializable
internal data class FriendMatchRpcErrorWire(
    val code: String,
    val message: String = "",
    @SerialName("retry_after_seconds") val retryAfterSeconds: Int? = null,
)

@Serializable
internal data class FriendMatchPageWire<T>(
    val items: List<T> = emptyList(),
    @SerialName("next_cursor") val nextCursor: String? = null,
)

@Serializable
internal data class FriendMatchPublicPlayerWire(
    @SerialName("user_id") val userId: String,
    @SerialName("display_name") val displayName: String,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val region: String? = null,
    val language: String? = null,
)

@Serializable
internal data class FriendMatchRulesWire(
    @SerialName("match_length_minutes") val matchLengthMinutes: Int,
    @SerialName("extra_time") val extraTime: Boolean,
    val penalties: Boolean,
    @SerialName("max_substitutions") val maxSubstitutions: Int,
)

@Serializable
internal data class FriendMatchRoomListingWire(
    @SerialName("listing_id") val listingId: String,
    val host: FriendMatchPublicPlayerWire,
    val platform: String,
    @SerialName("series_format") val seriesFormat: String,
    @SerialName("team_type") val teamType: String,
    val rules: FriendMatchRulesWire,
    val region: String? = null,
    val language: String? = null,
    val status: String,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
    @SerialName("ttl_seconds") val ttlSeconds: Int? = null,
)

@Serializable
internal data class FriendMatchRequestWire(
    @SerialName("request_id") val requestId: String,
    val requester: FriendMatchPublicPlayerWire,
    val platform: String,
    @SerialName("series_format") val seriesFormat: String,
    @SerialName("team_type") val teamType: String,
    val rules: FriendMatchRulesWire,
    val region: String? = null,
    val language: String? = null,
    val status: String,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
)

@Serializable
internal data class FriendMatchSessionWire(
    @SerialName("session_id") val sessionId: String,
    @SerialName("listing_id") val listingId: String? = null,
    @SerialName("request_id") val requestId: String? = null,
    val host: FriendMatchPublicPlayerWire,
    val joiner: FriendMatchPublicPlayerWire,
    val platform: String,
    @SerialName("series_format") val seriesFormat: String,
    @SerialName("team_type") val teamType: String,
    val rules: FriendMatchRulesWire,
    val status: String,
    @SerialName("host_ready") val hostReady: Boolean,
    @SerialName("joiner_ready") val joinerReady: Boolean,
    @SerialName("host_next_ready") val hostNextReady: Boolean,
    @SerialName("joiner_next_ready") val joinerNextReady: Boolean,
    @SerialName("join_method") val joinMethod: String? = null,
    @SerialName("current_game_no") val currentGameNo: Int,
    @SerialName("max_games") val maxGames: Int,
    @SerialName("wins_needed") val winsNeeded: Int,
    @SerialName("host_series_wins") val hostSeriesWins: Int,
    @SerialName("joiner_series_wins") val joinerSeriesWins: Int,
    @SerialName("series_result") val seriesResult: String? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
)

@Serializable
internal data class FriendMatchConfirmedGameWire(
    @SerialName("game_no") val gameNo: Int,
    @SerialName("host_score") val hostScore: Int,
    @SerialName("joiner_score") val joinerScore: Int,
)

@Serializable
internal data class FriendMatchHistoryItemWire(
    @SerialName("session_id") val sessionId: String,
    val opponent: FriendMatchPublicPlayerWire,
    @SerialName("my_role") val myRole: String,
    val platform: String,
    @SerialName("series_format") val seriesFormat: String,
    @SerialName("team_type") val teamType: String,
    val status: String,
    @SerialName("series_result") val seriesResult: String? = null,
    @SerialName("host_series_wins") val hostSeriesWins: Int,
    @SerialName("joiner_series_wins") val joinerSeriesWins: Int,
    val games: List<FriendMatchConfirmedGameWire> = emptyList(),
    @SerialName("completed_at") val completedAt: String? = null,
)

@Serializable
internal data class FriendMatchSeriesStatsWire(
    val wins: Int,
    val losses: Int,
    val draws: Int,
    @SerialName("win_rate") val winRate: Double? = null,
)

@Serializable
internal data class FriendMatchGameStatsWire(
    val wins: Int,
    val losses: Int,
    val draws: Int,
    @SerialName("goals_for") val goalsFor: Int,
    @SerialName("goals_against") val goalsAgainst: Int,
    @SerialName("win_rate") val winRate: Double? = null,
)

@Serializable
internal data class FriendMatchStatsBucketWire(
    val series: FriendMatchSeriesStatsWire,
    val games: FriendMatchGameStatsWire,
)

@Serializable
internal data class FriendMatchPlayerStatsWire(
    val series: FriendMatchSeriesStatsWire,
    val games: FriendMatchGameStatsWire,
    @SerialName("current_streak") val currentStreak: Int,
    @SerialName("best_win_streak") val bestWinStreak: Int,
    @SerialName("by_format") val byFormat: Map<String, FriendMatchStatsBucketWire> = emptyMap(),
    @SerialName("by_team_type") val byTeamType: Map<String, FriendMatchStatsBucketWire> = emptyMap(),
)

internal fun FriendMatchPublicPlayerWire.toUi() = PublicPlayerUi(
    userId = userId,
    displayName = displayName,
    avatarUrl = avatarUrl,
    region = region,
    language = language,
)

internal fun FriendMatchRulesWire.toUi() = MatchRulesUi(
    matchLengthMinutes = matchLengthMinutes,
    extraTime = extraTime,
    penalties = penalties,
    maxSubstitutions = maxSubstitutions,
)

internal fun FriendMatchRoomListingWire.toUi() = RoomListingCardUi(
    listingId = listingId,
    host = host.toUi(),
    platform = friendMatchWireEnum(platform),
    seriesFormat = friendMatchWireEnum(seriesFormat),
    teamType = friendMatchWireEnum(teamType),
    rules = rules.toUi(),
    region = region,
    language = language,
    status = friendMatchWireEnum(status),
    createdAt = createdAt,
    expiresAt = expiresAt,
    ttlSeconds = ttlSeconds,
)

internal fun FriendMatchRequestWire.toUi() = MatchRequestCardUi(
    requestId = requestId,
    requester = requester.toUi(),
    platform = friendMatchWireEnum(platform),
    seriesFormat = friendMatchWireEnum(seriesFormat),
    teamType = friendMatchWireEnum(teamType),
    rules = rules.toUi(),
    region = region,
    language = language,
    status = friendMatchWireEnum(status),
    createdAt = createdAt,
    expiresAt = expiresAt,
)

internal fun FriendMatchSessionWire.toUi() = MatchSessionUi(
    sessionId = sessionId,
    listingId = listingId,
    requestId = requestId,
    host = host.toUi(),
    joiner = joiner.toUi(),
    platform = friendMatchWireEnum(platform),
    seriesFormat = friendMatchWireEnum(seriesFormat),
    teamType = friendMatchWireEnum(teamType),
    rules = rules.toUi(),
    status = friendMatchWireEnum(status),
    hostReady = hostReady,
    joinerReady = joinerReady,
    hostNextReady = hostNextReady,
    joinerNextReady = joinerNextReady,
    joinMethod = joinMethod?.let { friendMatchWireEnum<JoinMethodUi>(it) },
    currentGameNo = currentGameNo,
    maxGames = maxGames,
    winsNeeded = winsNeeded,
    hostSeriesWins = hostSeriesWins,
    joinerSeriesWins = joinerSeriesWins,
    expiresAt = expiresAt,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

internal fun FriendMatchHistoryItemWire.toUi() = MatchHistoryItemUi(
    sessionId = sessionId,
    opponent = opponent.toUi(),
    myRole = friendMatchWireEnum(myRole),
    platform = friendMatchWireEnum(platform),
    seriesFormat = friendMatchWireEnum(seriesFormat),
    teamType = friendMatchWireEnum(teamType),
    status = friendMatchWireEnum(status),
    seriesResult = seriesResult?.let { friendMatchWireEnum<SeriesResultUi>(it) },
    hostSeriesWins = hostSeriesWins,
    joinerSeriesWins = joinerSeriesWins,
    games = games.map(FriendMatchConfirmedGameWire::toUi),
    completedAt = completedAt,
)

private fun FriendMatchConfirmedGameWire.toUi() = ConfirmedGameScoreUi(
    gameNo = gameNo,
    hostScore = hostScore,
    joinerScore = joinerScore,
)

@Serializable
internal data class FriendMatchGameAttemptWire(
    @SerialName("session_id") val sessionId: String,
    @SerialName("game_no") val gameNo: Int,
    @SerialName("attempt_no") val attemptNo: Int = 1,
    val status: String,
    @SerialName("host_score") val hostScore: Int? = null,
    @SerialName("joiner_score") val joinerScore: Int? = null,
    @SerialName("submitted_by") val submittedBy: String? = null,
    @SerialName("confirmed_at") val confirmedAt: String? = null,
    @SerialName("voided_at") val voidedAt: String? = null,
)

@Serializable
internal data class FriendMatchGameCodeWire(
    @SerialName("session_id") val sessionId: String,
    @SerialName("game_no") val gameNo: Int,
    val code: String,
    val password: String? = null,
    @SerialName("revealed_at") val revealedAt: String? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
)

@Serializable
internal data class FriendMatchFriendWire(
    val user: FriendMatchPublicPlayerWire,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
internal data class FriendMatchFriendRequestWire(
    @SerialName("request_id") val requestId: String,
    val sender: FriendMatchPublicPlayerWire,
    val recipient: FriendMatchPublicPlayerWire,
    val status: String,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
internal data class FriendMatchHeadToHeadWire(
    val opponent: FriendMatchPublicPlayerWire,
    val series: FriendMatchSeriesStatsWire,
    val games: FriendMatchGameStatsWire,
    @SerialName("recent_matches") val recentMatches: FriendMatchPageWire<FriendMatchHistoryItemWire>,
)

@Serializable
internal data class FriendMatchChangedWire(
    val changed: Boolean = true,
)

internal fun FriendMatchGameAttemptWire.toUi() = GameAttemptUi(
    sessionId = sessionId,
    gameNo = gameNo,
    attemptNo = attemptNo,
    status = friendMatchWireEnum(status),
    hostScore = hostScore,
    joinerScore = joinerScore,
    submittedBy = submittedBy,
    confirmedAt = confirmedAt,
    voidedAt = voidedAt,
)

internal fun FriendMatchGameCodeWire.toUi() = PrivateGameCodeUi(
    sessionId = sessionId,
    gameNo = gameNo,
    code = code,
    password = password,
    revealedAt = revealedAt,
    expiresAt = expiresAt,
)

internal fun FriendMatchFriendWire.toUi() = FriendCardUi(
    user = user.toUi(),
    createdAt = createdAt,
)

internal fun FriendMatchFriendRequestWire.toUi() = FriendRequestCardUi(
    requestId = requestId,
    sender = sender.toUi(),
    recipient = recipient.toUi(),
    status = friendMatchWireEnum(status),
    createdAt = createdAt,
)

internal fun FriendMatchHeadToHeadWire.toUi() = HeadToHeadUi(
    opponent = opponent.toUi(),
    series = series.toUi(),
    games = games.toUi(),
    recentMatches = recentMatches.toUi(FriendMatchHistoryItemWire::toUi),
)

/** Decodes the `changed` receipt shared by boolean-only RPCs (leave/close/block/report/...). */
internal fun FriendMatchChangedWire.toUi(): Boolean = changed

/** Decodes a `{\"session\":...,\"current_attempt\":...}` or `{\"session\":...,\"attempt\":...}` pair. */
internal fun JsonObject.decodeSessionWithAttempt(attemptField: String): Pair<MatchSessionUi, GameAttemptUi?> {
    val session = friendMatchUiJson.decodeFromJsonElement<FriendMatchSessionWire>(getValue("session")).toUi()
    val attemptElement: JsonElement = getValue(attemptField)
    val attempt = if (attemptElement is JsonNull) null else
        friendMatchUiJson.decodeFromJsonElement<FriendMatchGameAttemptWire>(attemptElement).toUi()
    return session to attempt
}

internal fun FriendMatchPlayerStatsWire.toUi() = PlayerStatsUi(
    series = series.toUi(),
    games = games.toUi(),
    currentStreak = currentStreak,
    bestWinStreak = bestWinStreak,
    byFormat = byFormat.mapValues { (_, value) -> value.toUi() },
    byTeamType = byTeamType.mapValues { (_, value) -> value.toUi() },
)

private fun FriendMatchStatsBucketWire.toUi() = PlayerStatsBucketUi(
    series = series.toUi(),
    games = games.toUi(),
)

private fun FriendMatchSeriesStatsWire.toUi() = SeriesStatsUi(
    wins = wins,
    losses = losses,
    draws = draws,
    winRate = winRate,
)

private fun FriendMatchGameStatsWire.toUi() = GameStatsUi(
    wins = wins,
    losses = losses,
    draws = draws,
    goalsFor = goalsFor,
    goalsAgainst = goalsAgainst,
    winRate = winRate,
)

internal fun <T, R> FriendMatchPageWire<T>.toUi(convert: (T) -> R) = PageUi(
    items = items.map(convert),
    nextCursor = nextCursor,
)

private inline fun <reified T : Enum<T>> friendMatchWireEnum(value: String): T =
    enumValues<T>().firstOrNull { it.name == value }
        ?: throw SerializationException("Unsupported Friend Match enum")
