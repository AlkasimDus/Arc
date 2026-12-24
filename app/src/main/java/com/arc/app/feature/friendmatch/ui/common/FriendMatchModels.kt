package com.arc.app.feature.friendmatch.ui.common

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * UI-layer mirrors of the frozen Friend Match v0.2 DTOs and enums
 * (docs/contracts/friend-match.md §2, §3).
 *
 * Wire literals are exact and case-sensitive uppercase ASCII. These types are
 * intentionally secret-free: `room_code` and `room_password` exist ONLY on
 * [PrivateGameCodeUi], which is populated exclusively by an explicit
 * `fm_get_game_code` reveal call and is never stored or derived on-device.
 *
 * Server ownership: scores, series results, stats, TTL expiry, and state
 * transitions come from the server. Format helpers here are display hints only.
 */

enum class PlatformUi(val wire: String) {
    EFOOTBALL_ANDROID("EFOOTBALL_ANDROID"),
}

enum class SeriesFormatUi(val wire: String, val maxGames: Int, val winsNeeded: Int) {
    SINGLE("SINGLE", 1, 1),
    BO3("BO3", 3, 2),
    BO5("BO5", 5, 3),
}

enum class TeamTypeUi(val wire: String) {
    DREAM_TEAM("DREAM_TEAM"),
    AUTHENTIC_TEAM("AUTHENTIC_TEAM"),
}

enum class ListingStatusUi(val wire: String) {
    OPEN("OPEN"),
    CLAIMED("CLAIMED"),
    CLOSED("CLOSED"),
    EXPIRED("EXPIRED"),
}

enum class RequestStatusUi(val wire: String) {
    OPEN("OPEN"),
    ACCEPTED("ACCEPTED"),
    CANCELED("CANCELED"),
    EXPIRED("EXPIRED"),
}

enum class SessionStatusUi(val wire: String) {
    READY_CHECK("READY_CHECK"),
    CODE_EXCHANGE("CODE_EXCHANGE"),
    IN_GAME("IN_GAME"),
    RESULT_PENDING("RESULT_PENDING"),
    DISPUTED("DISPUTED"),
    NEXT_GAME_READY("NEXT_GAME_READY"),
    COMPLETED("COMPLETED"),
    CANCELED("CANCELED"),
    EXPIRED("EXPIRED"),
}

enum class GameAttemptStatusUi(val wire: String) {
    READY("READY"),
    IN_PROGRESS("IN_PROGRESS"),
    RESULT_PENDING("RESULT_PENDING"),
    DISPUTED("DISPUTED"),
    CONFIRMED("CONFIRMED"),
    VOID("VOID"),
}

enum class GameResultUi(val wire: String) {
    WIN("WIN"),
    LOSS("LOSS"),
    DRAW("DRAW"),
}

enum class SeriesResultUi(val wire: String) {
    WIN("WIN"),
    LOSS("LOSS"),
    DRAW("DRAW"),
}

enum class ParticipantRoleUi(val wire: String) {
    HOST("HOST"),
    JOINER("JOINER"),
}

enum class JoinMethodUi(val wire: String) {
    OVERLAY("OVERLAY"),
    MANUAL("MANUAL"),
}

enum class FriendRequestStatusUi(val wire: String) {
    PENDING("PENDING"),
    ACCEPTED("ACCEPTED"),
    DECLINED("DECLINED"),
    CANCELED("CANCELED"),
}

enum class ReportCategoryUi(val wire: String, val display: String) {
    FAKE_CODE("FAKE_CODE", "Fake or invalid game code"),
    FAKE_RESULT("FAKE_RESULT", "Fake or disputed result"),
    HARASSMENT("HARASSMENT", "Harassment"),
    SPAM("SPAM", "Spam"),
    OTHER("OTHER", "Other"),
}

enum class OverlaySurfaceUi(val wire: String) {
    HIDDEN("HIDDEN"),
    BUBBLE("BUBBLE"),
    PANEL("PANEL"),
}

enum class OverlayPanelUi(val wire: String) {
    WAITING("WAITING"),
    CODE_ENTRY("CODE_ENTRY"),
    CODE_CARD("CODE_CARD"),
    IN_ROOM("IN_ROOM"),
    PLAYING("PLAYING"),
    RESULT_ENTRY("RESULT_ENTRY"),
    RESULT_PENDING("RESULT_PENDING"),
    DISPUTED("DISPUTED"),
    NEXT_GAME("NEXT_GAME"),
    COMPLETE("COMPLETE"),
    ERROR("ERROR"),
}

/** Complete frozen application error-code set (§5); never invent client variants. */
enum class FriendMatchErrorCode(val wire: String) {
    ROOM_FULL("ROOM_FULL"),
    ROOM_EXPIRED("ROOM_EXPIRED"),
    PLATFORM_MISMATCH("PLATFORM_MISMATCH"),
    BLOCKED("BLOCKED"),
    ALREADY_IN_SESSION("ALREADY_IN_SESSION"),
    REQUEST_TAKEN("REQUEST_TAKEN"),
    INVALID_CODE("INVALID_CODE"),
    NOT_PARTICIPANT("NOT_PARTICIPANT"),
    CODE_NOT_SHARED("CODE_NOT_SHARED"),
    INVALID_STATE("INVALID_STATE"),
    INVALID_GAME("INVALID_GAME"),
    RATE_LIMITED("RATE_LIMITED"),
}

/** Server-envelope error from `{"ok":false,"error":{...}}` (§1). */
data class FriendMatchRpcError(
    val code: FriendMatchErrorCode,
    val message: String,
    val retryable: Boolean,
    val retryAfterSeconds: Long? = null,
)

/** Transport/auth failure; never re-mapped to a Friend Match application code (§1). */
sealed interface FriendMatchTransportError {
    data object Offline : FriendMatchTransportError
    data class Auth(val statusCode: Int) : FriendMatchTransportError
    data class Http(val statusCode: Int) : FriendMatchTransportError
    data object Serialization : FriendMatchTransportError
}

/** Caller-facing failure model: either a stable server code or a transport failure. */
sealed interface FriendMatchFailure {
    data class Rpc(val error: FriendMatchRpcError) : FriendMatchFailure
    data class Transport(val error: FriendMatchTransportError) : FriendMatchFailure
}

/** `PublicPlayer` (§3) — no email, phone, push token, or block/report details. */
data class PublicPlayerUi(
    val userId: String = "",
    val displayName: String = "",
    val avatarUrl: String? = null,
    val region: String? = null,
    val language: String? = null,
)

/** `MatchRules` (§3). */
data class MatchRulesUi(
    val matchLengthMinutes: Int = 10,
    val extraTime: Boolean = false,
    val penalties: Boolean = false,
    val maxSubstitutions: Int = 5,
) {
    init {
        require(matchLengthMinutes in setOf(5, 10, 15)) { "match_length_minutes must be 5, 10 or 15" }
        require(maxSubstitutions in 0..5) { "max_substitutions must be 0..5" }
    }
}

/** `RoomListingCard` (§3) — secret-free. */
data class RoomListingCardUi(
    val listingId: String = "",
    val host: PublicPlayerUi = PublicPlayerUi(),
    val platform: PlatformUi = PlatformUi.EFOOTBALL_ANDROID,
    val seriesFormat: SeriesFormatUi = SeriesFormatUi.SINGLE,
    val teamType: TeamTypeUi = TeamTypeUi.DREAM_TEAM,
    val rules: MatchRulesUi = MatchRulesUi(),
    val region: String? = null,
    val language: String? = null,
    val status: ListingStatusUi = ListingStatusUi.OPEN,
    val createdAt: String? = null,
    val expiresAt: String? = null,
    val ttlSeconds: Int? = null,
)

/** `MatchRequestCard` (§3) — secret-free. */
data class MatchRequestCardUi(
    val requestId: String = "",
    val requester: PublicPlayerUi = PublicPlayerUi(),
    val platform: PlatformUi = PlatformUi.EFOOTBALL_ANDROID,
    val seriesFormat: SeriesFormatUi = SeriesFormatUi.SINGLE,
    val teamType: TeamTypeUi = TeamTypeUi.DREAM_TEAM,
    val rules: MatchRulesUi = MatchRulesUi(),
    val region: String? = null,
    val language: String? = null,
    val status: RequestStatusUi = RequestStatusUi.OPEN,
    val createdAt: String? = null,
    val expiresAt: String? = null,
)

/** `MatchSession` (§3) — server-owned status and scores. */
data class MatchSessionUi(
    val sessionId: String = "",
    val listingId: String? = null,
    val requestId: String? = null,
    val host: PublicPlayerUi = PublicPlayerUi(),
    val joiner: PublicPlayerUi = PublicPlayerUi(),
    val platform: PlatformUi = PlatformUi.EFOOTBALL_ANDROID,
    val seriesFormat: SeriesFormatUi = SeriesFormatUi.SINGLE,
    val teamType: TeamTypeUi = TeamTypeUi.DREAM_TEAM,
    val rules: MatchRulesUi = MatchRulesUi(),
    val status: SessionStatusUi = SessionStatusUi.READY_CHECK,
    val hostReady: Boolean = false,
    val joinerReady: Boolean = false,
    val hostNextReady: Boolean = false,
    val joinerNextReady: Boolean = false,
    val joinMethod: JoinMethodUi? = null,
    val currentGameNo: Int = 1,
    val maxGames: Int = 1,
    val winsNeeded: Int = 1,
    val hostSeriesWins: Int = 0,
    val joinerSeriesWins: Int = 0,
    val expiresAt: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
) {
    fun roleFor(userId: String?): ParticipantRoleUi? = when (userId) {
        null -> null
        host.userId -> ParticipantRoleUi.HOST
        joiner.userId -> ParticipantRoleUi.JOINER
        else -> null
    }
}

/** `GameAttempt` (§3) — unconfirmed/disputed/void scores are never authoritative. */
data class GameAttemptUi(
    val sessionId: String = "",
    val gameNo: Int = 1,
    val attemptNo: Int = 1,
    val status: GameAttemptStatusUi = GameAttemptStatusUi.READY,
    val hostScore: Int? = null,
    val joinerScore: Int? = null,
    val submittedBy: String? = null,
    val confirmedAt: String? = null,
    val voidedAt: String? = null,
) {
    val isCounted: Boolean
        get() = status == GameAttemptStatusUi.CONFIRMED
}

/** `PrivateGameCode` (§3) — only `fm_get_game_code` response, memory-only. */
data class PrivateGameCodeUi(
    val sessionId: String = "",
    val gameNo: Int = 1,
    val code: String = "",
    val password: String? = null,
    val revealedAt: String? = null,
    val expiresAt: String? = null,
)

data class SeriesStatsUi(
    val wins: Int = 0,
    val losses: Int = 0,
    val draws: Int = 0,
    val winRate: Double? = null,
)

data class GameStatsUi(
    val wins: Int = 0,
    val losses: Int = 0,
    val draws: Int = 0,
    val goalsFor: Int = 0,
    val goalsAgainst: Int = 0,
    val winRate: Double? = null,
)

/** `PlayerStats` (§3) — display only; never recompute on-device. */
data class PlayerStatsUi(
    val series: SeriesStatsUi = SeriesStatsUi(),
    val games: GameStatsUi = GameStatsUi(),
    val currentStreak: Int = 0,
    val bestWinStreak: Int = 0,
    val byFormat: Map<String, PlayerStatsBucketUi> = emptyMap(),
    val byTeamType: Map<String, PlayerStatsBucketUi> = emptyMap(),
)

data class PlayerStatsBucketUi(
    val series: SeriesStatsUi = SeriesStatsUi(),
    val games: GameStatsUi = GameStatsUi(),
)

data class ConfirmedGameScoreUi(
    val gameNo: Int,
    val hostScore: Int,
    val joinerScore: Int,
)

/** `MatchHistoryItem` (§3) — confirmed games only in [games]. */
data class MatchHistoryItemUi(
    val sessionId: String = "",
    val opponent: PublicPlayerUi = PublicPlayerUi(),
    val myRole: ParticipantRoleUi = ParticipantRoleUi.HOST,
    val platform: PlatformUi = PlatformUi.EFOOTBALL_ANDROID,
    val seriesFormat: SeriesFormatUi = SeriesFormatUi.SINGLE,
    val teamType: TeamTypeUi = TeamTypeUi.DREAM_TEAM,
    val status: SessionStatusUi = SessionStatusUi.COMPLETED,
    val seriesResult: SeriesResultUi? = null,
    val hostSeriesWins: Int = 0,
    val joinerSeriesWins: Int = 0,
    val games: List<ConfirmedGameScoreUi> = emptyList(),
    val completedAt: String? = null,
)

data class FriendCardUi(
    val user: PublicPlayerUi = PublicPlayerUi(),
    val createdAt: String? = null,
)

data class FriendRequestCardUi(
    val requestId: String = "",
    val sender: PublicPlayerUi = PublicPlayerUi(),
    val recipient: PublicPlayerUi = PublicPlayerUi(),
    val status: FriendRequestStatusUi = FriendRequestStatusUi.PENDING,
    val createdAt: String? = null,
)

/** `Page<T>` (§3) — opaque server cursor, exhausted when `nextCursor` is null. */
data class PageUi<T>(
    val items: List<T> = emptyList(),
    val nextCursor: String? = null,
)

data class HeadToHeadUi(
    val opponent: PublicPlayerUi = PublicPlayerUi(),
    val series: SeriesStatsUi = SeriesStatsUi(),
    val games: GameStatsUi = GameStatsUi(),
    val recentMatches: PageUi<MatchHistoryItemUi> = PageUi(),
)

/** Filters for `fm_list_rooms` / `fm_list_requests` (§4). */
data class FriendMatchFilters(
    val seriesFormat: SeriesFormatUi? = null,
    val teamType: TeamTypeUi? = null,
    val region: String? = null,
    val language: String? = null,
    val platform: PlatformUi = PlatformUi.EFOOTBALL_ANDROID,
) {
    val hasActiveFilter: Boolean
        get() = seriesFormat != null || teamType != null || region != null || language != null
}

/** Validates an 8-digit numeric code preserving leading zeroes (§4). */
fun isValidGameCode(value: String): Boolean = value.length == 8 && value.all { it in '0'..'9' }

/** Visual grouping only — the stored wire value stays 8 unspaced digits. */
fun formatGameCode(value: String): String =
    if (value.length <= 4) value else "${value.take(4)} ${value.drop(4).take(4)}"

/** Printable UTF-8 password validation (1..64 bytes, no control chars; §4). */
fun isValidRoomPassword(value: String?): Boolean {
    if (value == null) return true
    val bytes = value.toByteArray(Charsets.UTF_8)
    if (bytes.size !in 1..64) return false
    return value.none { it.isISOControl() }
}

/**
 * Display-only seconds remaining until a server RFC 3339 UTC timestamp.
 * Returns null when absent/unparseable; clients never decide expiry (§6).
 */
fun secondsUntilServerDeadline(expiresAt: String?, nowMillis: Long = System.currentTimeMillis()): Long? {
    if (expiresAt.isNullOrBlank()) return null
    val millis = parseRfc3339UtcMillis(expiresAt) ?: return null
    return ((millis - nowMillis) / 1000L).coerceAtLeast(0L)
}

/** Formats a display hint as `M:SS`; never used to authorize a transition. */
fun formatCountdown(seconds: Long?): String {
    if (seconds == null) return ""
    val clamped = seconds.coerceAtLeast(0L)
    return "${clamped / 60}:${(clamped % 60).toString().padStart(2, '0')}"
}

internal fun parseRfc3339UtcMillis(value: String): Long? {
    val normalized = value.trim().replace(Regex("Z$"), "+00:00")
    val patterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
    )
    for (pattern in patterns) {
        val format = SimpleDateFormat(pattern, Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
            isLenient = false
        }
        runCatching { format.parse(normalized)?.time }.getOrNull()?.let { return it }
    }
    return null
}
