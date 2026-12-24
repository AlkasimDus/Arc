package com.arc.app.feature.home.data

import com.arc.app.core.domain.AppResult
import com.arc.app.feature.auth.data.AuthRepository
import com.arc.app.feature.auth.domain.AuthResult
import com.arc.app.feature.home.domain.model.HomeFeed
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Repository assembly tests (ARC-51). */
class HomeRepositoryTest {

    private class FakeRpcClient : HomeRpcClient {
        override suspend fun rpc(function: String): HomeRpcResult = HomeRpcResult.Success(
            when (function) {
                DefaultHomeRepository.HOME_USER_SUMMARY ->
                    """{"ok":true,"data":{"profile":{"user_id":"u1","display_name":"Alex","username":"alex","avatar_url":null,"platform":"ps5","region":"eu"},"unread_notifications":0,"unread_chat":3,"active_session_count":0,"series_played":0,"series_won":0}}"""
                DefaultHomeRepository.HOME_RESUME_CARD -> """{"ok":true,"data":null}"""
                DefaultHomeRepository.HOME_RECENT_ACTIVITY ->
                    """{"ok":true,"data":{"notifications":[],"friendlies":[],"sessions":[]}}"""
                else -> """{"ok":true,"data":[]}"""
            },
        )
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

    @Test
    fun `envelope decodes summary body as data`() {
        val decoded = decodeHomeEnvelope(
            """{"ok":true,"data":{"profile":{"user_id":"u1","display_name":"Alex","username":"alex","avatar_url":null,"platform":"ps5","region":"eu"},"unread_notifications":0,"unread_chat":3,"active_session_count":0,"series_played":0,"series_won":0}}""",
        )
        assertTrue(decoded is HomeRpcDecoded.Data)
        val summary = decodeHomeUserSummary(
            """{"ok":true,"data":{"profile":{"user_id":"u1","display_name":"Alex","username":"alex","avatar_url":null,"platform":"ps5","region":"eu"},"unread_notifications":0,"unread_chat":3,"active_session_count":0,"series_played":0,"series_won":0}}""",
        )
        assertEquals("Alex", summary.profile.displayName)
        assertEquals(3, summary.unreadChat)
    }

    @Test
    fun `loadFeed assembles a HomeFeed from all six RPCs`() = runTest {
        val repo = DefaultHomeRepository(FakeRpcClient(), FakeAuth())
        val result = repo.loadFeed()
        assertTrue(result is AppResult.Success)
        val feed = (result as AppResult.Success<HomeFeed>).data
        assertEquals("Alex", feed.summary.profile.displayName)
        assertEquals(3, feed.summary.unreadChat)
        assertTrue(feed.highlights.isEmpty())
        assertTrue(feed.live.isEmpty())
        assertTrue(feed.featured.isEmpty())
    }
}
