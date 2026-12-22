package com.arc.app.feature.tournaments

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.arc.app.R
import com.arc.app.core.domain.AppError
import com.arc.app.core.domain.AppResult
import com.arc.app.core.domain.ScreenEvent
import com.arc.app.feature.tournaments.data.TournamentDetailRepository
import com.arc.app.feature.tournaments.domain.TournamentDetail
import com.arc.app.feature.tournaments.domain.TournamentParticipant
import com.arc.app.feature.tournaments.domain.TournamentStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SCR-10 ViewModel contract (docs/06 §4): load/error/retry, mutation
 * intents updating detail state, blocked actions as snackbar events, cancel
 * confirm flow, bracket navigation. Robolectric — the VM resolves strings.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class TournamentDetailViewModelTest {

    private class FakeRepository(
        var detailResult: AppResult<TournamentDetail>,
    ) : TournamentDetailRepository {
        val calls = mutableListOf<String>()
        var mutationResult: AppResult<TournamentDetail>? = null

        override suspend fun getTournament(id: String): AppResult<TournamentDetail> {
            calls += "get:$id"
            return detailResult
        }

        private fun mutate(name: String): AppResult<TournamentDetail> {
            calls += name
            return mutationResult
                ?: (detailResult as? AppResult.Success)
                ?: AppResult.Failure(AppError.Unknown)
        }

        override suspend fun joinTournament(id: String) = mutate("join")
        override suspend fun leaveTournament(id: String) = mutate("leave")
        override suspend fun startTournament(id: String) = mutate("start")
        override suspend fun cancelTournament(id: String) = mutate("cancel")
    }

    private fun detail(
        status: TournamentStatus = TournamentStatus.OPEN,
        youJoined: Boolean = false,
        isCreator: Boolean = false,
        youPaired: Boolean = false,
        maxParticipants: Int =16,
        count: Int =5,
    ): TournamentDetail {
        val participants = buildList {
            repeat(count) { i ->
                add(TournamentParticipant("u$i", "Player $i",1_700_000_000_000L + i))
            }
            if (youJoined) {
                add(TournamentParticipant("you-user", "You",1_700_000_999_000L, isYou = true))
            }
        }
        return TournamentDetail(
            id = "t1",
            name = "Kano Cup",
            description = "Desc",
            rulesText = "Rules text",
            format = "single_elimination",
            startsAtMillis = System.currentTimeMillis() +86_400_000L,
            status = status,
            maxParticipants = maxParticipants,
            participants = participants,
            isCreator = isCreator,
            youPaired = youPaired,
        )
    }

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun viewModel(fake: FakeRepository) = TournamentDetailViewModel(
        repository = fake,
        savedStateHandle = SavedStateHandle(mapOf(TournamentDetailViewModel.ARG_ID to "t1")),
        context = context,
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
    fun `initial load resolves detail for the route id`() = runTest {
        val fake = FakeRepository(AppResult.Success(detail()))
        val state = viewModel(fake).uiState.value

        assertFalse(state.isLoading)
        assertNull(state.error)
        assertEquals("Kano Cup", state.detail?.name)
        assertEquals("t1", state.tournamentId)
        assertEquals(listOf("get:t1"), fake.calls)
    }

    @Test
    fun `load failure surfaces error and retry recovers`() = runTest {
        val fake = FakeRepository(AppResult.Failure(AppError.Network))
        val vm = viewModel(fake)
        assertEquals(AppError.Network, vm.uiState.value.error)
        assertTrue(vm.uiState.value.detail == null)

        fake.detailResult = AppResult.Success(detail())
        vm.onIntent(TournamentDetailIntent.Retry)

        val state = vm.uiState.value
        assertNull(state.error)
        assertEquals("Kano Cup", state.detail?.name)
        assertEquals(2, fake.calls.size)
    }

    @Test
    fun `join intent mutates through the repository and updates state`() = runTest {
        val fake = FakeRepository(AppResult.Success(detail()))
        fake.mutationResult = AppResult.Success(detail(youJoined = true, count =6))
        val vm = viewModel(fake)

        vm.onIntent(TournamentDetailIntent.Join)

        assertTrue(vm.uiState.value.detail!!.youJoined)
        assertTrue(fake.calls.contains("join"))
    }

    @Test
    fun `blocked mutation keeps the screen and emits a failure message`() = runTest {
        val fake = FakeRepository(AppResult.Success(detail()))
        fake.mutationResult = AppResult.Failure(AppError.Unknown)
        val vm = viewModel(fake)
        val received = mutableListOf<ScreenEvent>()
        backgroundScope.launch(Dispatchers.Unconfined) { vm.events.collect { received += it } }

        vm.onIntent(TournamentDetailIntent.Join)

        assertEquals(
            listOf(ScreenEvent.ShowMessage(context.getString(R.string.detail_action_failed))),
            received,
        )
        assertFalse(vm.uiState.value.detail!!.youJoined) // unchanged
    }

    @Test
    fun `cancel flow opens confirms and applies the cancellation`() = runTest {
        val fake = FakeRepository(AppResult.Success(detail(isCreator = true)))
        val vm = viewModel(fake)

        vm.onIntent(TournamentDetailIntent.RequestCancel)
        assertTrue(vm.uiState.value.confirmCancel)

        vm.onIntent(TournamentDetailIntent.DismissCancel)
        assertFalse(vm.uiState.value.confirmCancel)

        fake.mutationResult = AppResult.Success(detail(status = TournamentStatus.CANCELLED, isCreator = true))
        vm.onIntent(TournamentDetailIntent.ConfirmCancel)

        val state = vm.uiState.value
        assertFalse(state.confirmCancel)
        assertEquals(TournamentStatus.CANCELLED, state.detail?.status)
        assertTrue(fake.calls.contains("cancel"))
    }

    @Test
    fun `report result is inert with the pending message`() = runTest {
        val fake = FakeRepository(AppResult.Success(detail(status = TournamentStatus.STARTED, youJoined = true, youPaired = true)))
        val vm = viewModel(fake)
        val received = mutableListOf<ScreenEvent>()
        backgroundScope.launch(Dispatchers.Unconfined) { vm.events.collect { received += it } }

        vm.onIntent(TournamentDetailIntent.ReportResult)

        assertEquals(
            listOf(ScreenEvent.Navigate(TournamentRoutes.bracket("t1"))),
            received,
        )
        assertEquals(listOf("get:t1"), fake.calls) // no repository call
    }

    @Test
    fun `view bracket navigates to the bracket route for this tournament`() = runTest {
        val fake = FakeRepository(AppResult.Success(detail()))
        val vm = viewModel(fake)
        val received = mutableListOf<ScreenEvent>()
        backgroundScope.launch(Dispatchers.Unconfined) { vm.events.collect { received += it } }

        vm.onIntent(TournamentDetailIntent.ViewBracket)

        assertEquals(
            listOf(ScreenEvent.Navigate(TournamentRoutes.bracket("t1"))),
            received,
        )
    }

    @Test
    fun `start intent reaches the repository`() = runTest {
        val fake = FakeRepository(AppResult.Success(detail(isCreator = true)))
        fake.mutationResult = AppResult.Success(detail(status = TournamentStatus.STARTED, isCreator = true))
        val vm = viewModel(fake)

        vm.onIntent(TournamentDetailIntent.Start)

        assertTrue(fake.calls.contains("start"))
        assertEquals(TournamentStatus.STARTED, vm.uiState.value.detail?.status)
    }
}
