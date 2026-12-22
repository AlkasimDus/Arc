package com.arc.app.feature.tournaments

import com.arc.app.core.domain.AppError
import com.arc.app.core.domain.AppResult
import com.arc.app.feature.tournaments.data.TournamentBracketRepository
import com.arc.app.feature.tournaments.domain.TournamentStatus
import com.arc.app.feature.tournaments.domain.bracket.BracketMatchView
import com.arc.app.feature.tournaments.domain.bracket.BracketPlayer
import com.arc.app.feature.tournaments.domain.bracket.BracketRoundView
import com.arc.app.feature.tournaments.domain.bracket.BracketSlotView
import com.arc.app.feature.tournaments.domain.bracket.BracketStatus
import com.arc.app.feature.tournaments.domain.bracket.TournamentBracketView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
 * SCR-11 ViewModel contract: load/success/error/retry with load-once
 * guard, report dialog gating on [TournamentBracketView.canReport]
 * (FR-TO-04), winner pick applying + closing, failure closing the dialog.
 * Pure JVM — the VM resolves no strings.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TournamentBracketViewModelTest {

    private class FakeBracketRepository(
        var viewResult: AppResult<TournamentBracketView>,
    ) : TournamentBracketRepository {
        val calls = mutableListOf<String>()
        var reportOutcome: AppResult<TournamentBracketView>? = null

        override suspend fun getBracket(tournamentId: String): AppResult<TournamentBracketView> {
            calls += "get:$tournamentId"
            return viewResult
        }

        override suspend fun reportResult(
            tournamentId: String,
            matchId: String,
            winnerId: String,
        ): AppResult<TournamentBracketView> {
            calls += "report:$tournamentId/$matchId/$winnerId"
            return reportOutcome ?: viewResult
        }
    }

    private fun view(
        canReport: Boolean = true,
        winnerId: String? = null,
    ): TournamentBracketView {
        val match = BracketMatchView(
            id = "r0m0",
            roundIndex =0,
            slotA = BracketSlotView.Seated(BracketPlayer("u-1", "Alpha",1, false)),
            slotB = BracketSlotView.Seated(BracketPlayer("u-2", "Beta",2, false)),
            winnerId = winnerId,
        )
        return TournamentBracketView(
            tournamentId = "t1",
            tournamentName = "Test Cup",
            tournamentStatus = if (winnerId != null) {
                TournamentStatus.FINISHED
            } else {
                TournamentStatus.STARTED
            },
            bracketStatus = if (winnerId != null) {
                BracketStatus.FINISHED
            } else {
                BracketStatus.IN_PROGRESS
            },
            rounds = listOf(BracketRoundView(0, listOf(match))),
            canReport = canReport && winnerId == null,
            yourNextMatchId = if (winnerId == null) "r0m0" else null,
        )
    }

    private fun viewModel(fake: FakeBracketRepository) = TournamentBracketViewModel(fake)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `load success fills state and loads once`() = runTest {
        val fake = FakeBracketRepository(AppResult.Success(view()))
        val vm = viewModel(fake)

        vm.load("t1")
        vm.load("t1") // guard: same id with a loaded view → no second fetch

        val state = vm.state.value
        assertFalse(state.isLoading)
        assertFalse(state.error)
        assertEquals("t1", state.view?.tournamentId)
        assertTrue(state.view?.hasBracket == true)
        assertEquals(listOf("get:t1"), fake.calls)
    }

    @Test
    fun `load failure sets error and retry refetches`() = runTest {
        val fake = FakeBracketRepository(AppResult.Failure(AppError.Unknown))
        val vm = viewModel(fake)

        vm.load("t1")
        assertTrue(vm.state.value.error)
        assertTrue(vm.state.value.view == null)

        fake.viewResult = AppResult.Success(view())
        vm.onAction(TournamentBracketAction.Retry)

        assertFalse(vm.state.value.error)
        assertEquals(listOf("get:t1", "get:t1"), fake.calls)
    }

    @Test
    fun `open report is gated on canReport`() = runTest {
        val allowed = viewModel(FakeBracketRepository(AppResult.Success(view(canReport = true))))
        allowed.load("t1")
        allowed.openReport("r0m0")
        assertEquals("r0m0", allowed.state.value.dialogMatchId)

        val blocked = viewModel(FakeBracketRepository(AppResult.Success(view(canReport = false))))
        blocked.load("t1")
        blocked.openReport("r0m0")
        assertNull(blocked.state.value.dialogMatchId)
    }

    @Test
    fun `report pick applies the winner and closes the dialog`() = runTest {
        val fake = FakeBracketRepository(AppResult.Success(view()))
        val vm = viewModel(fake)
        vm.load("t1")
        vm.openReport("r0m0")

        fake.reportOutcome = AppResult.Success(view(winnerId = "u-1"))
        vm.reportPick("r0m0", "u-1")

        val state = vm.state.value
        assertNull(state.dialogMatchId)
        assertEquals("u-1", state.view?.rounds?.get(0)?.matches?.get(0)?.winnerId)
        assertEquals(
            listOf("get:t1", "report:t1/r0m0/u-1"),
            fake.calls,
        )
    }

    @Test
    fun `report failure closes the dialog and keeps the view`() = runTest {
        val fake = FakeBracketRepository(AppResult.Success(view()))
        val vm = viewModel(fake)
        vm.load("t1")
        vm.openReport("r0m0")

        fake.reportOutcome = AppResult.Failure(AppError.Unknown)
        vm.reportPick("r0m0", "u-1")

        assertNull(vm.state.value.dialogMatchId)
        assertNull(vm.state.value.view?.rounds?.get(0)?.matches?.get(0)?.winnerId)
    }

    @Test
    fun `dialog dismiss closes without reporting`() = runTest {
        val fake = FakeBracketRepository(AppResult.Success(view()))
        val vm = viewModel(fake)
        vm.load("t1")
        vm.openReport("r0m0")
        vm.onAction(TournamentBracketAction.DialogDismiss)

        assertNull(vm.state.value.dialogMatchId)
        assertEquals(listOf("get:t1"), fake.calls)
    }
}
