package com.arc.app.feature.home.domain

import com.arc.app.core.domain.AppError
import com.arc.app.core.domain.AppResult
import com.arc.app.feature.home.FakeAuthRepository
import com.arc.app.feature.home.FakeHomeFeedCache
import com.arc.app.feature.home.FakeHomeRpcClient
import com.arc.app.feature.home.HomeWire
import com.arc.app.feature.home.data.DefaultHomeRepository
import com.arc.app.feature.home.data.HomeRepository
import com.arc.app.feature.home.data.HomeRpcError
import com.arc.app.feature.home.data.buildHomeFeed
import com.arc.app.feature.home.data.decodeHomeFeaturedTournaments
import com.arc.app.feature.home.data.decodeHomeLiveNow
import com.arc.app.feature.home.data.decodeHomeRecentActivity
import com.arc.app.feature.home.data.decodeHomeRoomHighlights
import com.arc.app.feature.home.data.decodeHomeUserSummary
import com.arc.app.feature.home.domain.model.HomeFeed
import com.arc.app.feature.home.domain.model.HomeRecentActivity
import com.arc.app.feature.home.domain.model.HomeRoute
import com.arc.app.feature.home.domain.model.HomeUserSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * ARC-53 ViewModel + repository integration against the fake `home_*` client:
 * the summary RPC is required (best-effort sections degrade individually),
 * concurrent refreshes are single-flight, sign-out evicts the cache, and the
 * hero is derived from the first featured tournament with a static fallback.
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

    // ── fixtures ────────────────────────────────────────────────────────────

    private fun seedFeed(callerId: String? = null): HomeFeed = buildHomeFeed(
        summary = decodeHomeUserSummary(HomeWire.summary()),
        resume = null,
        highlights = decodeHomeRoomHighlights(HomeWire.HIGHLIGHTS, callerId),
        featured = decodeHomeFeaturedTournaments(HomeWire.FEATURED),
        live = decodeHomeLiveNow(HomeWire.LIVE),
        activity = decodeHomeRecentActivity(HomeWire.ACTIVITY_ONE),
    )

    private fun repository(client: FakeHomeRpcClient, auth: FakeAuthRepository) =
        DefaultHomeRepository(client, auth)

    private fun authenticatedRepository(): Pair<FakeHomeRpcClient, FakeAuthRepository> {
        val auth = FakeAuthRepository().also { it.authenticate("u1") }
        return FakeHomeRpcClient() to auth
    }

    private class FixedRepository(var result: AppResult<HomeFeed>) : HomeRepository {
        var calls = 0
        override suspend fun loadFeed(forceRefresh: Boolean): AppResult<HomeFeed> {
            calls++
            return result
        }
    }

    // ── summary required vs best-effort sections ─────────────────────────────

    @Test
    fun `summary failure fails the whole load with the mapped error`() = runTest {
        val (client, auth) = authenticatedRepository()
        client.failWith("home_user_summary", HomeRpcError.Offline)

        val result = repository(client, auth).loadFeed()

        assertTrue(result is AppResult.Failure)
        assertEquals(AppError.Network, (result as AppResult.Failure).error)
    }

    @Test
    fun `summary not-authenticated transport error maps to an http 401`() = runTest {
        val (client, auth) = authenticatedRepository()
        client.failWith(
            "home_user_summary",
            HomeRpcError.Server("NOT_AUTHENTICATED", "session expired", retryable = false),
        )

        val result = repository(client, auth).loadFeed()

        assertTrue(result is AppResult.Failure)
        assertEquals(AppError.Http(401), (result as AppResult.Failure).error)
    }

    /**
     * Delta pinned for the report: an `{"ok": false}` envelope on the required
     * summary RPC currently surfaces as [AppError.Serialization] rather than the
     * typed HTTP error, because the repository maps transport failures only.
     */
    @Test
    fun `summary error envelope still fails the load`() = runTest {
        val (client, auth) = authenticatedRepository()
        client.bodyFor("home_user_summary", HomeWire.serverError("NOT_AUTHENTICATED", retryable = false))

        val result = repository(client, auth).loadFeed()

        assertTrue("an error envelope must never render as a populated feed", result is AppResult.Failure)
        assertEquals(AppError.Serialization, (result as AppResult.Failure).error)
    }

    @Test
    fun `summary serialization failure maps to a serialization error`() = runTest {
        val (client, auth) = authenticatedRepository()
        client.bodyFor("home_user_summary", """{"ok":true,"data":[]}""")

        val result = repository(client, auth).loadFeed()

        assertTrue(result is AppResult.Failure)
        assertEquals(AppError.Serialization, (result as AppResult.Failure).error)
    }

    @Test
    fun `featured failure degrades only the featured section`() = runTest {
        val (client, auth) = authenticatedRepository()
        client.failWith("home_featured_tournaments", HomeRpcError.Http(500))

        val feed = (repository(client, auth).loadFeed() as AppResult.Success<HomeFeed>).data

        assertTrue("featured must degrade to empty", feed.featured.isEmpty())
        assertEquals(3, feed.live.size)
        assertEquals("Alex", feed.summary.profile.displayName)
        assertEquals(1, feed.activity.friendlies.size)
    }

    @Test
    fun `live failure degrades only the live section`() = runTest {
        val (client, auth) = authenticatedRepository()
        client.failWith("home_live_now", HomeRpcError.Offline)

        val feed = (repository(client, auth).loadFeed() as AppResult.Success<HomeFeed>).data

        assertTrue(feed.live.isEmpty())
        assertEquals("sef-championship-2026", feed.featured.single().id)
    }

    @Test
    fun `every optional section failing still yields the summary`() = runTest {
        val (client, auth) = authenticatedRepository()
        listOf(
            "home_resume_card",
            "home_room_highlights",
            "home_featured_tournaments",
            "home_live_now",
            "home_recent_activity",
        ).forEach { client.failWith(it, HomeRpcError.Http(503)) }

        val feed = (repository(client, auth).loadFeed() as AppResult.Success<HomeFeed>).data

        assertEquals("Alex", feed.summary.profile.displayName)
        assertEquals(3, feed.summary.unreadChat)
        assertNull(feed.resume)
        assertTrue(feed.highlights.isEmpty())
        assertTrue(feed.featured.isEmpty())
        assertTrue(feed.live.isEmpty())
        assertTrue(feed.activity.notifications.isEmpty())
    }

    @Test
    fun `resume card decodes the active session`() = runTest {
        val (client, auth) = authenticatedRepository()
        client.bodyFor("home_resume_card", HomeWire.RESUME_ACTIVE)

        val feed = (repository(client, auth).loadFeed() as AppResult.Success<HomeFeed>).data

        val resume = feed.resume
        assertNotNull(resume)
        assertEquals("s1", resume!!.sessionId)
        assertEquals(2, resume.currentGameNo)
        assertEquals("Ninja", resume.opponent?.displayName)
    }

    @Test
    fun `the caller's own room highlight is dropped`() = runTest {
        val auth = FakeAuthRepository().also { it.authenticate("u2") } // u2 hosts the seeded room
        val client = FakeHomeRpcClient()

        val feed = (DefaultHomeRepository(client, auth).loadFeed() as AppResult.Success<HomeFeed>).data

        assertTrue("own listing must not be shown to the host", feed.highlights.isEmpty())
    }

    // ── single-flight ───────────────────────────────────────────────────────

    @Test
    fun `concurrent refreshes share one flight`() = runTest {
        val (client, auth) = authenticatedRepository()
        client.delayMs = 40
        val repository = repository(client, auth)

        val first = async { repository.loadFeed() }
        val second = async { repository.loadFeed() }

        assertTrue(first.await() is AppResult.Success)
        assertTrue(second.await() is AppResult.Success)
        assertEquals(1, client.calls("home_user_summary"))
        assertEquals(1, client.calls("home_live_now"))
        assertEquals(1, client.calls("home_featured_tournaments"))
    }

    @Test
    fun `a completed flight allows the next refresh to fetch again`() = runTest {
        val (client, auth) = authenticatedRepository()
        val repository = repository(client, auth)

        repository.loadFeed()
        repository.loadFeed()

        assertEquals(2, client.calls("home_user_summary"))
        assertEquals(2, client.calls("home_live_now"))
    }

    // ── hero derivation ─────────────────────────────────────────────────────

    @Test
    fun `hero derives from the first featured tournament`() {
        val featured = decodeHomeFeaturedTournaments(HomeWire.FEATURED)

        val hero = buildHero(featured)

        assertEquals("Sade Esport Federation", hero.script)
        assertEquals("SEF eFootball Championship 2026", hero.title)
        assertEquals("Play . Compete . Enjoy", hero.tagline)
        assertEquals("$5,000", hero.prizeLabel)
        assertEquals("View tournament", hero.ctaLabel)
        assertEquals(1, hero.pageCount)
        assertEquals(0, hero.activePage)
    }

    @Test
    fun `hero falls back to the static Arc hero when nothing is featured`() {
        val hero = buildHero(emptyList())

        assertEquals("Arc", hero.script)
        assertEquals("Find your next match", hero.title)
        assertTrue(hero.tagline.isNotBlank())
        assertNull(hero.prizeLabel)
        assertEquals("Browse friendlies", hero.ctaLabel)
        assertEquals(1, hero.pageCount)
    }

    @Test
    fun `feed maps onto the populated state with derived hero and badge counts`() {
        val state = seedFeed().toHomeUiState()

        assertEquals("Alex", state.handle)
        assertEquals(3, state.unreadChat)
        assertEquals("sef-championship-2026", state.featured?.id)
        assertEquals(3, state.live.size)
        assertEquals("SEF eFootball Championship 2026", state.hero.title)
        assertFalse(state.isStale)
        assertEquals(1, state.recentActivity.friendlies.size)
    }

    @Test
    fun `handle falls back through username and then a neutral label`() {
        val blankName = decodeHomeUserSummary(HomeWire.summary(displayName = "", username = "alex"))
        val noIdentity = decodeHomeUserSummary(HomeWire.summary(displayName = "", username = ""))

        assertEquals("alex", summaryOnlyFeed(blankName).toHomeUiState().handle)
        assertEquals("Player", summaryOnlyFeed(noIdentity).toHomeUiState().handle)
    }

    @Test
    fun `quick actions are the four approved destinations in order`() {
        val actions = defaultQuickActions()

        assertEquals(listOf("friendlies", "tournaments", "chat", "me"), actions.map { it.id })
        assertEquals(
            listOf(HomeRoute.Friendlies, HomeRoute.Tournaments, HomeRoute.Chat, HomeRoute.Me),
            actions.map { it.route },
        )
    }

    /** Minimal feed carrying only the summary (used by the handle-fallback cases). */
    private fun summaryOnlyFeed(summary: HomeUserSummary): HomeFeed = buildHomeFeed(
        summary = summary,
        resume = null,
        highlights = emptyList(),
        featured = emptyList(),
        live = emptyList(),
        activity = HomeRecentActivity(),
    )

    // ── ViewModel integration ───────────────────────────────────────────────

    @Test
    fun `cold start loads populates and caches the feed`() = runTest(testDispatcher) {
        val auth = FakeAuthRepository()
        val cache = FakeHomeFeedCache()
        val repository = FixedRepository(AppResult.Success(seedFeed()))
        val viewModel = HomeViewModel(repository, cache, auth)

        assertTrue(viewModel.uiState.value is HomeUiState.Loading)

        auth.authenticate("u1")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state is HomeUiState.Populated)
        state as HomeUiState.Populated
        assertEquals("Alex", state.handle)
        assertEquals(3, state.unreadChat)
        assertFalse(state.isStale)
        assertEquals("SEF eFootball Championship 2026", state.hero.title)
        assertTrue("feed must be cached for offline use", cache.store.containsKey("u1"))
    }

    @Test
    fun `failure without cache surfaces error and retry recovers`() = runTest(testDispatcher) {
        val auth = FakeAuthRepository()
        val repository = FixedRepository(AppResult.Failure(AppError.Network))
        val viewModel = HomeViewModel(repository, FakeHomeFeedCache(), auth)

        auth.authenticate("u1")
        advanceUntilIdle()

        val error = viewModel.uiState.value
        assertTrue(error is HomeUiState.Error)
        assertEquals("You're offline. Showing your last saved feed.", (error as HomeUiState.Error).message)

        repository.result = AppResult.Success(seedFeed())
        error.retry()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value is HomeUiState.Populated)
    }

    @Test
    fun `offline failure serves the cached snapshot flagged stale`() = runTest(testDispatcher) {
        val auth = FakeAuthRepository()
        val cache = FakeHomeFeedCache()
        cache.store["u1"] = seedFeed()
        val viewModel = HomeViewModel(FixedRepository(AppResult.Failure(AppError.Network)), cache, auth)

        auth.authenticate("u1")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state is HomeUiState.Populated)
        assertTrue((state as HomeUiState.Populated).isStale)
        assertEquals("Alex", state.handle)
    }

    @Test
    fun `sign out evicts the cache and a new user never sees the previous feed`() = runTest(testDispatcher) {
        val auth = FakeAuthRepository()
        val cache = FakeHomeFeedCache()
        val repository = FixedRepository(AppResult.Success(seedFeed()))
        val viewModel = HomeViewModel(repository, cache, auth)

        auth.authenticate("u1")
        advanceUntilIdle()
        assertTrue(cache.store.containsKey("u1"))

        auth.signOut()
        advanceUntilIdle()

        assertEquals(1, cache.evictAllCount)
        assertTrue(cache.store.isEmpty())
        assertTrue(viewModel.uiState.value is HomeUiState.Loading)

        // A second account loading after sign-out must not inherit u1's snapshot.
        repository.result = AppResult.Success(
            seedFeed().copy(
                summary = decodeHomeUserSummary(HomeWire.summary(userId = "u2", displayName = "Bea", username = "bea")),
            ),
        )
        auth.authenticate("u2")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state is HomeUiState.Populated)
        assertEquals("Bea", (state as HomeUiState.Populated).handle)
        assertFalse(cache.store.containsKey("u1"))
        assertTrue(cache.store.containsKey("u2"))
    }
}
