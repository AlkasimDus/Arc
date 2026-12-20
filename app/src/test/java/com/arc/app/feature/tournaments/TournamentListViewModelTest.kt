package com.arc.app.feature.tournaments

import com.arc.app.core.domain.AppError
import com.arc.app.core.domain.AppResult
import com.arc.app.core.domain.ScreenEvent
import com.arc.app.feature.tournaments.data.TournamentRepository
import com.arc.app.feature.tournaments.domain.TournamentCard
import com.arc.app.feature.tournaments.domain.TournamentFilter
import com.arc.app.feature.tournaments.domain.TournamentStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * SCR-08 ViewModel contract (docs/06 §4): UiState transitions, single onIntent
 * entry, error surfaced as AppError, navigation as one-off events. Pure JVM.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TournamentListViewModelTest {

    private class FakeRepository(
        var result: AppResult<List<TournamentCard>>,
    ) : TournamentRepository {
        val filters = mutableListOf<TournamentFilter>()
        override suspend fun getTournaments(filter: TournamentFilter): AppResult<List<TournamentCard>> {
            filters += filter
            return result
        }
    }

    private fun card(id: String = "t1", name: String = "Kano Cup") = TournamentCard(
        id = id,
        name = name,
        format = "single_elimination",
        participantCount = 3,
        maxParticipants = 16,
        startsAtMillis = 1_767_000_000_000L,
        status = TournamentStatus.OPEN,
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `initial state is loading with no data and no error`() = runTest {
        val state = TournamentListViewModel(FakeRepository(AppResult.Success(emptyList()))).uiState.value
        assertTrue(state.isLoading)
        assertTrue(state.tournaments.isEmpty())
        assertNull(state.error)
        assertEquals(TournamentFilter.OPEN, state.activeFilter)
    }

    @Test
    fun `refresh loads cards for the open tab`() = runTest {
        val fake = FakeRepository(AppResult.Success(listOf(card())))
        val vm = TournamentListViewModel(fake)

        vm.onIntent(TournamentListIntent.Refresh)

        val state = vm.uiState.value
        assertFalse(state.isLoading)
        assertEquals(listOf(card()), state.tournaments)
        assertNull(state.error)
        assertEquals(listOf(TournamentFilter.OPEN), fake.filters)
    }

    @Test
    fun `switching to mine tab loads mine`() = runTest {
        val fake = FakeRepository(AppResult.Success(listOf(card("m1", "My Cup"))))
        val vm = TournamentListViewModel(fake)

        vm.onIntent(TournamentListIntent.SwitchTab(TournamentFilter.MINE))

        val state = vm.uiState.value
        assertEquals(TournamentFilter.MINE, state.activeFilter)
        assertEquals(listOf(TournamentFilter.MINE), fake.filters)
        assertEquals(1, state.tournaments.size)
    }

    @Test
    fun `re-selecting the active tab does not reload`() = runTest {
        val fake = FakeRepository(AppResult.Success(emptyList()))
        val vm = TournamentListViewModel(fake)

        vm.onIntent(TournamentListIntent.SwitchTab(TournamentFilter.OPEN))

        assertTrue(fake.filters.isEmpty())
    }

    @Test
    fun `failure surfaces error and retry recovers`() = runTest {
        val fake = FakeRepository(AppResult.Failure(AppError.Network))
        val vm = TournamentListViewModel(fake)

        vm.onIntent(TournamentListIntent.Refresh)
        assertEquals(AppError.Network, vm.uiState.value.error)
        assertFalse(vm.uiState.value.isLoading)

        fake.result = AppResult.Success(listOf(card()))
        vm.onIntent(TournamentListIntent.Retry)

        val state = vm.uiState.value
        assertNull(state.error)
        assertEquals(listOf(card()), state.tournaments)
        assertEquals(2, fake.filters.size)
    }

    @Test
    fun `champion league intent emits navigate to its route`() = runTest {
        val vm = TournamentListViewModel(FakeRepository(AppResult.Success(emptyList())))
        val received = mutableListOf<ScreenEvent>()
        // Subscribe before emitting: events is a replay-less SharedFlow.
        backgroundScope.launch(Dispatchers.Unconfined) { vm.events.collect { received += it } }

        vm.onIntent(TournamentListIntent.OpenChampionLeague)

        assertEquals(listOf(ScreenEvent.Navigate(TournamentRoutes.CHAMPION_LEAGUE)), received)
    }

    @Test
    fun `opening a tournament emits navigate to its detail route`() = runTest {
        val vm = TournamentListViewModel(FakeRepository(AppResult.Success(emptyList())))
        val received = mutableListOf<ScreenEvent>()
        backgroundScope.launch(Dispatchers.Unconfined) { vm.events.collect { received += it } }

        vm.onIntent(TournamentListIntent.OpenTournament("abc-123"))

        assertEquals(listOf(ScreenEvent.Navigate(TournamentRoutes.detail("abc-123"))), received)
    }
}
