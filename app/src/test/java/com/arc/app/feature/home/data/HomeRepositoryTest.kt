package com.arc.app.feature.home.data

import com.arc.app.core.domain.AppResult
import com.arc.app.feature.auth.data.AuthRepository
import com.arc.app.feature.auth.domain.AuthResult
import com.arc.app.feature.home.domain.model.HomeFeed
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** Repository assembly, degradation, and single-flight tests (ARC-51). */
class HomeRepositoryTest {

    private val summaryBody = """{"ok":true,"data":{"profile":{"user_id":"u1","display_name":"Alex","username":"alex","avatar_url":null,"platform":"ps5","region":"eu"},"unread_notifications":0,"unread_chat":3,"active_session_count":0,"series_played":0,"series_won":0}}"""
    private val resumeBody = """{"ok":true,"data":null}"""
    private val emptyArrayBody = """{"ok":true,"data":[]}"""
    private val activityBody = """{"ok":true,"data":{"notifications":[],"friendlies":[],"sessions":[]}}"""

    private class FakeRpcClient : HomeRpcClient {
        val callCounts = ConcurrentHashMap<String, AtomicInteger>()
        var delayMs: Long = 0
        var overrides: Map<String, HomeRpcResult> = emptyMap()

        override suspend fun rpc(function: String): HomeRpcResult {
            callCounts.computeIfAbsent(function) { AtomicInteger(0) }.incrementAndGet()
            if (delayMs > 0) delay(delayMs)
            return overrides[function] ?: HomeRpcResult.Success(
                when (function) {
                    DefaultHomeRepository.HOME_USER_SUMMARY -> summaryBody
                    DefaultHomeRepository.HOME_RESUME_CARD -> resumeBody
                    DefaultHomeRepository.HOME_RECENT_ACTIVITY -> activityBody
                    else -> emptyArrayBody
                },
            )
        }
    }

    private class FakeAuth : AuthRepository {
        private val status = MutableStateFlow<SessionStatus>(SessionStatus.NotAuthenticated())
        override val sessionStatus: StateFlow<SessionStatus> = status
        override suspend fun signUp(email: String, password: String): AuthResult<Unit> =
            AuthResult.Failure(com.arc.app.feature.auth.domain.AuthError.Network)
        override suspend fun signIn(email: String, password: String): AuthResult<Unit> =
            AuthResult.Failure(com.arc.app.feature.auth.domain.AuthError.Network)
        override suspend fun resendConfirmation(email: String): AuthResult<Unit> =
            AuthResult.Failure(com.arc.app.feature.auth.domain.AuthError.Network)
        override suspend fun signOut(): AuthResult<Unit> = AuthResult.Success(Unit)
    }

    private fun repository(rpc: FakeRpcClient) = DefaultHomeRepository(rpc, FakeAuth())

    @Test
    fun `loadFeed assembles a HomeFeed from all six RPCs`() = runTest {
        val result = repository(FakeRpcClient()).loadFeed()
        assertTrue(result is AppResult.Success)
        val feed = (result as AppResult.Success<HomeFeed>).data
        assertEquals("Alex", feed.summary.profile.displayName)
        assertEquals(3, feed.summary.unreadChat)
        assertTrue(feed.highlights.isEmpty())
        assertTrue(feed.live.isEmpty())
        assertTrue(feed.featured.isEmpty())
    }

    @Test
    fun `summary failure fails the whole load`() = runTest {
        val rpc = FakeRpcClient().apply {
            overrides = mapOf(
                DefaultHomeRepository.HOME_USER_SUMMARY to HomeRpcResult.Failure(HomeRpcError.Offline),
            )
        }
        val result = repository(rpc).loadFeed()
        assertTrue(result is AppResult.Failure)
        assertEquals(com.arc.app.core.domain.AppError.Network, (result as AppResult.Failure).error)
    }

    @Test
    fun `one non-essential RPC failing degrades only its section`() = runTest {
        val rpc = FakeRpcClient().apply {
            overrides = mapOf(
                DefaultHomeRepository.HOME_LIVE_NOW to HomeRpcResult.Failure(HomeRpcError.Http(500)),
                DefaultHomeRepository.HOME_RESUME_CARD to HomeRpcResult.Failure(HomeRpcError.Offline),
            )
        }
        val result = repository(rpc).loadFeed()
        assertTrue(result is AppResult.Success)
        val feed = (result as AppResult.Success<HomeFeed>).data
        assertTrue(feed.live.isEmpty())
        assertEquals(null, feed.resume)
        assertEquals("Alex", feed.summary.profile.displayName)
    }

    @Test
    fun `concurrent loadFeed calls share one flight`() = runTest {
        val rpc = FakeRpcClient().apply { delayMs = 50 }
        val repo = repository(rpc)
        val first = async { repo.loadFeed() }
        val second = async { repo.loadFeed() }
        assertTrue(first.await() is AppResult.Success)
        assertTrue(second.await() is AppResult.Success)
        // Each RPC hit exactly once despite two concurrent callers.
        assertEquals(1, rpc.callCounts[DefaultHomeRepository.HOME_USER_SUMMARY]?.get())
        assertEquals(1, rpc.callCounts[DefaultHomeRepository.HOME_LIVE_NOW]?.get())
        assertEquals(1, rpc.callCounts[DefaultHomeRepository.HOME_FEATURED_TOURNAMENTS]?.get())
    }
}
