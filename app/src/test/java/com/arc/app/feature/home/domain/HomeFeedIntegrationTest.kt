package com.arc.app.feature.home.domain

import com.arc.app.core.domain.AppError
import com.arc.app.core.domain.AppResult
import com.arc.app.feature.auth.data.AuthRepository
import com.arc.app.feature.auth.domain.AuthResult
import com.arc.app.feature.home.data.DefaultHomeRepository
import com.arc.app.feature.home.data.HomeRepository
import com.arc.app.feature.home.data.HomeRpcClient
import com.arc.app.feature.home.data.HomeRpcError
import com.arc.app.feature.home.data.HomeRpcResult
import com.arc.app.feature.home.data.cache.HomeFeedCache
import com.arc.app.feature.home.domain.model.FeaturedTournament
import com.arc.app.feature.home.domain.model.HomeFeed
import com.arc.app.feature.home.domain.model.HomeProfile
import com.arc.app.feature.home.domain.model.HomeUserSummary
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.auth.user.UserSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * ARC-53 §3 — HomeViewModel + DefaultHomeRepository integration against fake `home_*`
 * RPCs: summary-required vs best-effort degradation (malformed bodies included),
 * single-flight dedupe through the view model, sign-out eviction + user switch,
 * hero derivation from the first featured tournament with static fallback, and the
 * stale-flag lifecycle of the offline cache path.
 *
 * Repository-level assembly, transport degradation and repo single-flight are covered
 * by HomeRepositoryTest; this file extends with the VM-facing and JSON-failure angles.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeFeedIntegrationTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // ---- fakes (patterns mirrored from HomeViewModelTest / HomeRepositoryTest) ----

    private class FakeRpcClient : HomeRpcClient {
        val callCounts = ConcurrentHashMap<String, AtomicInteger>()
        var delayMs: Long = 0
        var overrides: Map<String, HomeRpcResult> = emptyMap()

        override suspend fun rpc(function: String): HomeRpcResult {
            callCounts.computeIfAbsent(function) { AtomicInteger(0) }.incrementAndGet()
            if (delayMs > 0) delay(delayMs)
            return overrides[function] ?: HomeRpcResult.Success(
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

    /** Counts repository flights so VM-level single-flight is observable end to end. */
    private class CountingRepository(
        private val delegate: HomeRepository,
        private val delayMs: Long = 40,
    ) : HomeRepository {
        val calls = AtomicInteger(0)
        override suspend fun loadFeed(forceRefresh: Boolean): AppResult<HomeFeed> {
            calls.incrementAndGet()
            delay(delayMs)
            return delegate.loadFeed(forceRefresh)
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

    // ---- §3 tests ----

    @Test
    fun `malformed summary envelope fails the whole feed with serialization error`() =
        runTest(testDispatcher) {
            val rpc = FakeRpcClient().apply {
                overrides = mapOf(
                    DefaultHomeRepository.HOME_USER_SUMMARY to HomeRpcResult.Success("not-json"),
                )
            }
            val result = DefaultHomeRepository(rpc, FakeAuth()).loadFeed()

            assertTrue("summary is required — malformed body must fail the feed", result is AppResult.Failure)
            assertEquals(AppError.Serialization, (result as AppResult.Failure).error)
        }

    @Test
    fun `malformed featured body degrades to empty featured while summary survives`() =
        runTest(testDispatcher) {
            val rpc = FakeRpcClient().apply {
                overrides = mapOf(
                    DefaultHomeRepository.HOME_FEATURED_TOURNAMENTS to HomeRpcResult.Success("not-json"),
                )
            }
            val result = DefaultHomeRepository(rpc, FakeAuth()).loadFeed()

            assertTrue("featured is best-effort — feed must still load", result is AppResult.Success)
            val feed = (result as AppResult.Success<HomeFeed>).data
            assertTrue(feed.featured.isEmpty())
            assertEquals("Alex", feed.summary.profile.displayName)
            assertEquals(3, feed.summary.unreadChat)
        }

    @Test
    fun `concurrent view model refreshes share a single repository flight`() =
        runTest(testDispatcher) {
            val auth = FakeAuth()
            val repository = CountingRepository(FakeRepository(AppResult.Success(sampleFeed())))
            val viewModel = HomeViewModel(repository, FakeCache(), auth)

            auth.authenticate("u1")
            runCurrent() // collector starts refresh #1; repo suspends on its delay
            val second = launch { viewModel.refresh() }
            advanceUntilIdle()
            second.join()

            assertEquals("refresh() must be single-flight", 1, repository.calls.get())
            assertTrue(viewModel.uiState.value is HomeUiState.Populated)
        }

    @Test
    fun `sign out evicts cache and the next sign in reloads for the new user`() =
        runTest(testDispatcher) {
            val rpc = FakeRpcClient()
            val auth = FakeAuth()
            val cache = FakeCache()
            val viewModel = HomeViewModel(DefaultHomeRepository(rpc, auth), cache, auth)

            auth.authenticate("u1")
            advanceUntilIdle()
            assertEquals("load for u1", 1, rpc.callCounts[DefaultHomeRepository.HOME_USER_SUMMARY]?.get() ?: 0)
            assertTrue(cache.store.containsKey("u1"))
            assertTrue(viewModel.uiState.value is HomeUiState.Populated)

            auth.simulateSignOut()
            advanceUntilIdle()
            assertEquals("evictAll on sign-out", 1, cache.evictAllCount)
            assertTrue(cache.store.isEmpty())
            assertTrue(viewModel.uiState.value is HomeUiState.Loading)

            auth.authenticate("u2")
            advanceUntilIdle()
            assertEquals(
                "new user must trigger a fresh load",
                2,
                rpc.callCounts[DefaultHomeRepository.HOME_USER_SUMMARY]?.get() ?: 0,
            )
            assertTrue(cache.store.containsKey("u2"))
            assertTrue(viewModel.uiState.value is HomeUiState.Populated)
        }

    @Test
    fun `offline fallback serves cached feed as stale then retry clears the flag`() =
        runTest(testDispatcher) {
            val rpc = FakeRpcClient().apply {
                overrides = mapOf(
                    DefaultHomeRepository.HOME_USER_SUMMARY to HomeRpcResult.Failure(HomeRpcError.Offline),
                )
            }
            val auth = FakeAuth()
            val cache = FakeCache().apply { store["u1"] = sampleFeed() }
            val viewModel = HomeViewModel(DefaultHomeRepository(rpc, auth), cache, auth)

            auth.authenticate("u1")
            advanceUntilIdle()
            val stale = viewModel.uiState.value
            assertTrue(stale is HomeUiState.Populated)
            assertTrue("cached fallback must be marked stale", (stale as HomeUiState.Populated).isStale)

            rpc.overrides = emptyMap() // network back
            viewModel.refresh()
            advanceUntilIdle()
            val fresh = viewModel.uiState.value
            assertTrue(fresh is HomeUiState.Populated)
            assertFalse("successful refresh must clear the stale flag", (fresh as HomeUiState.Populated).isStale)
        }

    @Test
    fun `hero derives from the first featured tournament with formatted prize`() {
        val hero = buildHero(
            listOf(
                FeaturedTournament(
                    id = "c1",
                    name = "Copa Finals",
                    organizer = "SEF",
                    format = "1v1",
                    prizePool = 2500,
                    status = "open",
                    registrationOpen = true,
                ),
                FeaturedTournament(
                    id = "c2",
                    name = "Second Cup",
                    prizePool = null,
                    status = "open",
                    registrationOpen = true,
                ),
            ),
        )

        assertEquals("SEF", hero.script)
        assertEquals("Copa Finals", hero.title)
        assertEquals("Format: 1v1", hero.tagline)
        assertEquals("$2,500", hero.prizeLabel)
        assertEquals("View tournament", hero.ctaLabel)
        assertEquals("page count must reflect every featured item", 2, hero.pageCount)
    }

    @Test
    fun `empty featured falls back to the static hero and populated state carries it`() {
        val fallback = buildHero(emptyList())
        assertEquals("Arc", fallback.script)
        assertEquals("Find your next match", fallback.title)
        assertEquals("Friendlies, tournaments and live action.", fallback.tagline)
        assertEquals(null, fallback.prizeLabel)
        assertEquals("Browse friendlies", fallback.ctaLabel)
        assertEquals(1, fallback.pageCount)

        val state = sampleFeed().toHomeUiState(isStale = false)
        assertEquals("SEF eFootball Championship 2026", state.hero.title)
        assertEquals(1, state.hero.pageCount)
        assertEquals("View tournament", state.hero.ctaLabel)
        assertEquals("Alex", state.handle)
        assertEquals(3, state.unreadChat)
        assertFalse(state.isStale)
    }

    @Test
    fun `handle falls back to Player when profile has no names`() {
        val feed = HomeFeed(
            summary = HomeUserSummary(
                profile = HomeProfile(userId = "u9", displayName = "", username = ""),
                unreadChat = 0,
            ),
            featured = emptyList(),
        )
        assertEquals("Player", feed.toHomeUiState().handle)
    }
}
