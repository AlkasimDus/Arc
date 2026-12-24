package com.arc.app.feature.home.domain

import com.arc.app.core.domain.AppError
import com.arc.app.core.domain.AppResult
import com.arc.app.feature.auth.data.AuthRepository
import com.arc.app.feature.auth.domain.AuthResult
import com.arc.app.feature.home.data.HomeRepository
import com.arc.app.feature.home.data.cache.HomeFeedCache
import com.arc.app.feature.home.domain.model.FeaturedTournament
import com.arc.app.feature.home.domain.model.HomeFeed
import com.arc.app.feature.home.domain.model.HomeProfile
import com.arc.app.feature.home.domain.model.HomeUserSummary
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.auth.user.UserSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** ViewModel state transitions: Loading → Populated / Error / cached-stale. */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeAuth : AuthRepository {
        val status = MutableStateFlow<SessionStatus>(SessionStatus.Initializing)
        override val sessionStatus: StateFlow<SessionStatus> = status
        fun authenticate(uid: String) {
            status.value = SessionStatus.Authenticated(
                Json {
                    ignoreUnknownKeys = true
                    coerceInputValues = true
                }.decodeFromString(
                    UserSession.serializer(),
                    """{"access_token":"at","token_type":"bearer","expires_in":3600,"refresh_token":"rt","user":{"id":"$uid","aud":"authenticated","role":"authenticated","email":"a@b.c","phone":"","email_confirmed_at":"2026-01-01T00:00:00Z","phone_confirmed_at":null,"factors":[],"created_at":"2026-01-01T00:00:00Z","updated_at":"2026-01-01T00:00:00Z","app_metadata":{},"user_metadata":{},"identities":[]}}""",
                ),
            )
        }

        fun simulateSignOut() {
            status.value = SessionStatus.NotAuthenticated()
        }

        override suspend fun signUp(email: String, password: String): AuthResult<Unit> =
            AuthResult.Failure(com.arc.app.feature.auth.domain.AuthError.Network)
        override suspend fun signIn(email: String, password: String): AuthResult<Unit> =
            AuthResult.Failure(com.arc.app.feature.auth.domain.AuthError.Network)
        override suspend fun resendConfirmation(email: String): AuthResult<Unit> =
            AuthResult.Failure(com.arc.app.feature.auth.domain.AuthError.Network)
        override suspend fun signOut(): AuthResult<Unit> = AuthResult.Success(Unit)
    }

    private class FakeRepository(var result: AppResult<HomeFeed>) : HomeRepository {
        override suspend fun loadFeed(forceRefresh: Boolean): AppResult<HomeFeed> = result
    }

    private class FakeCache : HomeFeedCache {
        val store = mutableMapOf<String, HomeFeed>()
        var evictAllCount = 0
        override suspend fun read(userId: String): HomeFeed? = store[userId]
        override suspend fun write(userId: String, feed: HomeFeed) {
            store[userId] = feed
        }
        override suspend fun evict(userId: String) {
            store.remove(userId)
        }
        override suspend fun evictAll() {
            evictAllCount++
            store.clear()
        }
    }

    private fun sampleFeed(): HomeFeed = HomeFeed(
        summary = HomeUserSummary(
            profile = HomeProfile(userId = "u1", displayName = "Alex", username = "alex"),
            unreadChat = 3,
        ),
        featured = listOf(
            FeaturedTournament(
                id = "t1",
                name = "SEF eFootball Championship 2026",
                prizePool = 5000,
                status = "open",
                registrationOpen = true,
            ),
        ),
    )

    @Test
    fun `cold start loads feed into Populated and caches it`() = runTest(testDispatcher) {
        val auth = FakeAuth()
        val repository = FakeRepository(AppResult.Success(sampleFeed()))
        val cache = FakeCache()
        val viewModel = HomeViewModel(repository, cache, auth)

        assertTrue(viewModel.uiState.value is HomeUiState.Loading)

        auth.authenticate("u1")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state is HomeUiState.Populated)
        state as HomeUiState.Populated
        assertEquals("Alex", state.handle)
        assertEquals(3, state.unreadChat)
        assertEquals("t1", state.featured?.id)
        assertFalse(state.isStale)
        assertTrue(cache.store.containsKey("u1"))
    }

    @Test
    fun `failure without cache surfaces Error and retry recovers`() = runTest(testDispatcher) {
        val auth = FakeAuth()
        val repository = FakeRepository(AppResult.Failure(AppError.Network))
        val viewModel = HomeViewModel(repository, FakeCache(), auth)

        auth.authenticate("u1")
        advanceUntilIdle()
        val errorState = viewModel.uiState.value
        assertTrue(errorState is HomeUiState.Error)

        repository.result = AppResult.Success(sampleFeed())
        (errorState as HomeUiState.Error).retry()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value is HomeUiState.Populated)
    }

    @Test
    fun `offline failure serves cached snapshot flagged stale`() = runTest(testDispatcher) {
        val auth = FakeAuth()
        val cache = FakeCache()
        val repository = FakeRepository(AppResult.Failure(AppError.Network))
        val viewModel = HomeViewModel(repository, cache, auth)

        cache.write("u1", sampleFeed())
        auth.authenticate("u1")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state is HomeUiState.Populated)
        state as HomeUiState.Populated
        assertTrue(state.isStale)
        assertEquals("Alex", state.handle)
    }

    @Test
    fun `sign-out evicts the cache and resets to Loading`() = runTest(testDispatcher) {
        val auth = FakeAuth()
        val cache = FakeCache()
        val repository = FakeRepository(AppResult.Success(sampleFeed()))
        val viewModel = HomeViewModel(repository, cache, auth)

        auth.authenticate("u1")
        advanceUntilIdle()
        assertTrue(cache.store.containsKey("u1"))

        auth.simulateSignOut()
        advanceUntilIdle()

        assertEquals(1, cache.evictAllCount)
        assertTrue(cache.store.isEmpty())
        assertTrue(viewModel.uiState.value is HomeUiState.Loading)
    }
}
