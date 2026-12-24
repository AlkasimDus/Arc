package com.arc.app.feature.friendmatch.navigation

/**
 * Contract §7 — internal Navigation Compose routes and external deep links.
 *
 * IDs are UUID path segments. Never put a room code, password, push token,
 * auth token, or private payload in a path or query.
 */
object FriendMatchRoutes {
    const val HOME = "friend-match/home"
    const val ROOMS = "friend-match/rooms"
    const val ROOM_DETAIL = "friend-match/rooms/{listing_id}"
    const val CREATE_ROOM = "friend-match/create-room"
    const val REQUESTS = "friend-match/requests"
    const val REQUEST_DETAIL = "friend-match/requests/{request_id}"
    const val LOBBY_HOME = "friend-match/lobby"
    const val LOBBY = "friend-match/lobby/{session_id}"
    const val HISTORY = "friend-match/history"
    const val STATS = "friend-match/stats"
    const val FRIENDS = "friend-match/friends"
    const val FRIEND_PROFILE = "friend-match/friends/{user_id}"
    const val SETTINGS = "friend-match/settings"

    const val ARG_LISTING_ID = "listing_id"
    const val ARG_REQUEST_ID = "request_id"
    const val ARG_SESSION_ID = "session_id"
    const val ARG_USER_ID = "user_id"

    fun roomDetail(listingId: String) = "friend-match/rooms/$listingId"
    fun requestDetail(requestId: String) = "friend-match/requests/$requestId"
    fun lobby(sessionId: String) = "friend-match/lobby/$sessionId"
    fun friendProfile(userId: String) = "friend-match/friends/$userId"

    fun sessionIdFrom(route: String): String = route.substringAfter("friend-match/lobby/", "")

    /** Strips UUID arguments and query so route dispatch matches route constants. */
    fun baseRoute(route: String): String = when {
        route.startsWith("friend-match/lobby/") -> LOBBY
        route.startsWith("friend-match/rooms/") -> ROOM_DETAIL
        route.startsWith("friend-match/requests/") -> REQUEST_DETAIL
        route.startsWith("friend-match/friends/") -> FRIEND_PROFILE
        else -> route.substringBefore('?')
    }

    val allInternalRoutes: List<String> = listOf(
        HOME, ROOMS, ROOM_DETAIL, CREATE_ROOM, REQUESTS, REQUEST_DETAIL,
        LOBBY_HOME, LOBBY, HISTORY, STATS, FRIENDS, FRIEND_PROFILE, SETTINGS,
    )
}

object FriendMatchDeepLinks {
    const val SCHEME = "arc"
    const val HOST = "friend-match"

    const val ROOMS = "arc://friend-match/rooms"
    const val LISTING = "arc://friend-match/listings/{listing_id}"
    const val REQUEST = "arc://friend-match/requests/{request_id}"
    const val SESSION = "arc://friend-match/sessions/{session_id}"
    const val HISTORY = "arc://friend-match/history"
    const val STATS = "arc://friend-match/stats"
    const val FRIEND = "arc://friend-match/friends/{user_id}"

    val allTemplates: List<String> = listOf(ROOMS, LISTING, REQUEST, SESSION, HISTORY, STATS, FRIEND)

    /** Disallowed secret-bearing keys anywhere in a deep link query or fragment. */
    private val secretKeys = setOf("code", "room_code", "password", "room_password", "token", "auth", "secret")

    private data class ParsedLink(
        val scheme: String,
        val host: String,
        val segments: List<String>,
        val query: String,
        val fragment: String,
    )

    /** Pure-string parser so guards stay testable on the JVM without Android stubs. */
    private fun parse(raw: String): ParsedLink? {
        val schemeEnd = raw.indexOf("://")
        if (schemeEnd <= 0) return null
        val scheme = raw.take(schemeEnd).lowercase()
        val rest = raw.drop(schemeEnd + 3)
        val queryStart = rest.indexOf('?')
        val fragmentStart = rest.indexOf('#')
        val bodyEnd = listOfNotNull(queryStart.takeIf { it >= 0 }, fragmentStart.takeIf { it >= 0 })
            .minOrNull() ?: rest.length
        val authorityAndPath = rest.take(bodyEnd)
        val slash = authorityAndPath.indexOf('/')
        val host = if (slash < 0) authorityAndPath else authorityAndPath.take(slash)
        val path = if (slash < 0) "" else authorityAndPath.drop(slash + 1)
        val queryEnd = fragmentStart.takeIf { it > queryStart } ?: rest.length
        val query = if (queryStart >= 0) rest.substring(queryStart + 1, queryEnd) else ""
        val fragment = if (fragmentStart >= 0) rest.drop(fragmentStart + 1) else ""
        return ParsedLink(scheme, host, path.split('/').filter { it.isNotEmpty() }, query, fragment)
    }

    /**
     * Parses an `arc://friend-match/...` link into an internal route, stripping
     * all query/fragment content. Returns null for malformed or secret-carrying
     * links so callers show the same generic unavailable state.
     */
    fun toInternalRoute(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val parsed = parse(raw) ?: return null
        if (parsed.scheme != SCHEME || parsed.host != HOST) return null
        val rawQueryAndFragment = listOf(parsed.query, parsed.fragment).filter { it.isNotBlank() }.joinToString("&")
        if (rawQueryAndFragment.isNotBlank()) {
            val keys = Regex("([^&=]+)=").findAll(rawQueryAndFragment).map { it.groupValues[1].lowercase() }
            if (keys.any { it in secretKeys }) return null
        }
        val segments = parsed.segments
        return when {
            segments == listOf("rooms") -> FriendMatchRoutes.ROOMS
            segments.size == 2 && segments[0] == "listings" && isUuid(segments[1]) ->
                FriendMatchRoutes.roomDetail(segments[1])
            segments.size == 2 && segments[0] == "requests" && isUuid(segments[1]) ->
                FriendMatchRoutes.requestDetail(segments[1])
            segments.size == 2 && segments[0] == "sessions" && isUuid(segments[1]) ->
                FriendMatchRoutes.lobby(segments[1])
            segments == listOf("history") -> FriendMatchRoutes.HISTORY
            segments == listOf("stats") -> FriendMatchRoutes.STATS
            segments.size == 2 && segments[0] == "friends" && isUuid(segments[1]) ->
                FriendMatchRoutes.friendProfile(segments[1])
            else -> null
        }
    }
}

/** UUID path segment check; rejects non-UUID IDs before any route match. */
fun isUuid(value: String): Boolean = runCatching { java.util.UUID.fromString(value).toString() == value.lowercase() }.getOrDefault(false)
