package com.arc.app.feature.home.data

import com.arc.app.core.domain.AppError
import com.arc.app.core.domain.AppResult
import com.arc.app.feature.auth.data.AuthRepository
import com.arc.app.feature.home.domain.model.FeaturedTournament
import com.arc.app.feature.home.domain.model.HomeFeed
import com.arc.app.feature.home.domain.model.HomeRecentActivity
import com.arc.app.feature.home.domain.model.LiveMatch
import com.arc.app.feature.home.domain.model.RoomHighlight
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

/**
 * Home feed contract (ARC-51). Loads the six `home_*` RPCs, maps them to
 * caller-safe domain models, and dedupes concurrent refreshes single-flight.
 * Failures surface as [AppError]; caching is the ViewModel's job.
 */
interface HomeRepository {
    suspend fun loadFeed(forceRefresh: Boolean = false): AppResult<HomeFeed>
}

class DefaultHomeRepository @Inject constructor(
    private val rpc: HomeRpcClient,
    private val auth: AuthRepository,
) : HomeRepository {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val flightMutex = Mutex()
    private var inFlight: Deferred<AppResult<HomeFeed>>? = null

    override suspend fun loadFeed(forceRefresh: Boolean): AppResult<HomeFeed> {
        val deferred = flightMutex.withLock {
            inFlight?.takeIf { !it.isCompleted }
                ?: scope.async { fetchAll() }.also { inFlight = it }
        }
        deferred.invokeOnCompletion {
            if (inFlight === deferred) inFlight = null
        }
        return deferred.await()
    }

    private suspend fun fetchAll(): AppResult<HomeFeed> {
        val callerId = currentUserId()

        // Summary is required: without a profile the feed cannot render.
        val summaryResult = rpc.rpc(HOME_USER_SUMMARY)
        val summaryBody = (summaryResult as? HomeRpcResult.Success)?.body
            ?: return AppResult.Failure(summaryResult.failureError())
        val summary = try {
            decodeHomeUserSummary(summaryBody)
        } catch (_: Exception) {
            return AppResult.Failure(AppError.Serialization)
        }

        // The remaining sections are best-effort: one failing RPC degrades
        // only its own section, never the whole feed.
        val (resumeResult, highlightsResult, featuredResult, liveResult, activityResult) =
            coroutineScope {
                listOf(
                    async { rpc.rpc(HOME_RESUME_CARD) },
                    async { rpc.rpc(HOME_ROOM_HIGHLIGHTS) },
                    async { rpc.rpc(HOME_FEATURED_TOURNAMENTS) },
                    async { rpc.rpc(HOME_LIVE_NOW) },
                    async { rpc.rpc(HOME_RECENT_ACTIVITY) },
                ).awaitAll()
            }

        val resume = decodeOrNull { resumeResult.successBodyOrNull()?.let { decodeHomeResumeCard(it) } }
        val highlights = decodeOrDefault<List<RoomHighlight>>(emptyList()) {
            highlightsResult.successBodyOrNull()?.let { decodeHomeRoomHighlights(it, callerId) }
        }
        val featured = decodeOrDefault<List<FeaturedTournament>>(emptyList()) {
            featuredResult.successBodyOrNull()?.let { decodeHomeFeaturedTournaments(it) }
        }
        val live = decodeOrDefault<List<LiveMatch>>(emptyList()) {
            liveResult.successBodyOrNull()?.let { decodeHomeLiveNow(it) }
        }
        val activity = decodeOrDefault<HomeRecentActivity>(HomeRecentActivity()) {
            activityResult.successBodyOrNull()?.let { decodeHomeRecentActivity(it) }
        }

        return AppResult.Success(
            buildHomeFeed(
                summary = summary,
                resume = resume,
                highlights = highlights,
                featured = featured,
                live = live,
                activity = activity,
            ),
        )
    }

    private fun currentUserId(): String? =
        (auth.sessionStatus.value as? SessionStatus.Authenticated)
            ?.session?.user?.id

    private fun HomeRpcResult.failureError(): AppError = when (this) {
        is HomeRpcResult.Failure -> when (val cause = error) {
            is HomeRpcError.Auth -> AppError.Http(cause.statusCode)
            is HomeRpcError.Http -> AppError.Http(cause.statusCode)
            HomeRpcError.Offline -> AppError.Network
            HomeRpcError.Serialization -> AppError.Serialization
            is HomeRpcError.Server ->
                if (cause.code == NOT_AUTHENTICATED) AppError.Http(401) else AppError.Unknown
        }
        is HomeRpcResult.Success -> AppError.Unknown
    }

    companion object {
        const val HOME_USER_SUMMARY = "home_user_summary"
        const val HOME_RESUME_CARD = "home_resume_card"
        const val HOME_ROOM_HIGHLIGHTS = "home_room_highlights"
        const val HOME_FEATURED_TOURNAMENTS = "home_featured_tournaments"
        const val HOME_LIVE_NOW = "home_live_now"
        const val HOME_RECENT_ACTIVITY = "home_recent_activity"
        private const val NOT_AUTHENTICATED = "NOT_AUTHENTICATED"
    }
}

private inline fun <T> decodeOrNull(block: () -> T?): T? = runCatching(block).getOrNull()

private inline fun <T> decodeOrDefault(default: T, block: () -> T?): T =
    runCatching { block() }.getOrNull() ?: default

private fun HomeRpcResult.successBodyOrNull(): String? =
    (this as? HomeRpcResult.Success)?.body
