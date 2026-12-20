package com.arc.app.feature.tournaments.domain.bracket

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Stage 9c — reducer contract (docs/06 §6, FR-TO-04): the single authority.
 * Success advances winners; every illegal report is rejected with the exact
 * [BracketError] mirroring the SQL `report_match_result` guards (docs/07 §RPCs).
 * Pure JVM.
 */
class BracketReducerTest {

    private fun fourPlayers(): BracketState =
        BracketGenerator.generate(listOf("a", "b", "c", "d"))

    private fun report(state: BracketState, matchId: String, winnerId: String): ReduceOutcome =
        BracketReducer.reduce(state, matchId, winnerId)

    @Test
    fun `reporting a winner advances it into the next round without mutating the input`() {
        val before = fourPlayers()
        val outcome = report(before, "r0m0", "a")
        val ok = outcome as ReduceOutcome.Ok
        assertEquals("a", ok.state.rounds[0].matches[0].winnerId)
        assertEquals(Slot.Player("a", 1), ok.state.rounds[1].matches[0].slotA)
        assertEquals(BracketStatus.IN_PROGRESS, ok.state.status)
        // input untouched (immutability contract)
        assertNull(before.rounds[0].matches[0].winnerId)
        assertEquals(Slot.Tbd, before.rounds[1].matches[0].slotA)
    }

    @Test
    fun `reporting the final match finishes the tournament`() {
        val two = BracketGenerator.generate(listOf("a", "b"))
        val ok = report(two, "r0m0", "b") as ReduceOutcome.Ok
        assertEquals("b", ok.state.rounds[0].matches[0].winnerId)
        assertEquals(BracketStatus.FINISHED, ok.state.status)
    }

    @Test
    fun `rejects unknown match ids`() {
        val err = report(fourPlayers(), "r9m9", "a") as ReduceOutcome.Err
        assertEquals(BracketError.UnknownMatch, err.error)
    }

    @Test
    fun `rejects double reporting of the same match`() {
        val first = report(fourPlayers(), "r0m0", "a") as ReduceOutcome.Ok
        val second = report(first.state, "r0m0", "a") as ReduceOutcome.Err
        assertEquals(BracketError.MatchAlreadyReported, second.error)
    }

    @Test
    fun `rejects any report once the tournament is finished`() {
        val done = report(BracketGenerator.generate(listOf("a", "b")), "r0m0", "a")
            as ReduceOutcome.Ok
        assertEquals(BracketStatus.FINISHED, done.state.status)
        // finished-check wins over every other reason (post-tournament edits, docs/06 §6)
        val err = report(done.state, "r0m0", "b") as ReduceOutcome.Err
        assertEquals(BracketError.TournamentFinished, err.error)
    }

    @Test
    fun `rejects reports on bye matches`() {
        val three = BracketGenerator.generate(listOf("a", "b", "c")) // r0m0 is the bye
        val err = report(three, "r0m0", "a") as ReduceOutcome.Err
        assertEquals(BracketError.ByeMatch, err.error)
    }

    @Test
    fun `rejects unpaired matches — later round before its feeder is decided`() {
        val s = fourPlayers()
        report(s, "r0m0", "a") as ReduceOutcome.Ok // r1m0.slotA seated, slotB still Tbd
        val err = report(s, "r1m0", "a") as ReduceOutcome.Err
        assertEquals(BracketError.UnpairedMatch, err.error)
    }

    @Test
    fun `rejects a winner who is not seated in the match`() {
        val err = report(fourPlayers(), "r0m0", "stranger") as ReduceOutcome.Err
        assertEquals(BracketError.WinnerNotInMatch, err.error)
    }

    @Test
    fun `rejected attempts leave the state structurally unchanged`() {
        val before = fourPlayers()
        report(before, "r0m0", "stranger")
        report(before, "r9m9", "a")
        report(before, "r1m0", "a") // unpaired
        assertEquals(before, fourPlayers())
        assertEquals(BracketStatus.IN_PROGRESS, before.status)
    }

    @Test
    fun `advancing one winner leaves the other matches intact`() {
        val ok = report(fourPlayers(), "r0m0", "a") as ReduceOutcome.Ok
        val untouched = ok.state.rounds[0].matches[1]
        assertNull(untouched.winnerId)
        assertEquals(Slot.Player("b", 2), untouched.slotA)
        assertEquals(Slot.Player("c", 3), untouched.slotB)
    }

    @Test
    fun `full simulation — five players, four reports, champion crowned`() {
        var state = BracketGenerator.generate((1..5).map { "p$it" })
        var reports = 0
        while (state.status != BracketStatus.FINISHED) {
            val ready = state.rounds.flatMap { r -> r.matches }
                .first { it.isPaired && it.winnerId == null }
            val winner = (ready.slotA as Slot.Player).participantId
            state = (report(state, ready.id, winner) as ReduceOutcome.Ok).state
            reports++
            assertTrue("simulation must terminate", reports <= 20)
        }
        assertEquals("5 players = 4 real matches (byes need no reports)", 4, reports)
        state.rounds.forEach { r -> r.matches.forEach { m ->
            assertEquals("every match decided", true, m.winnerId != null)
        } }
    }

    @Test
    fun `full simulation — sixty four players, sixty three reports, six rounds`() {
        var state = BracketGenerator.generate((1..64).map { "p$it" })
        var reports = 0
        while (state.status != BracketStatus.FINISHED) {
            val ready = state.rounds.flatMap { r -> r.matches }
                .first { it.isPaired && it.winnerId == null }
            val winner = (ready.slotA as Slot.Player).participantId
            state = (report(state, ready.id, winner) as ReduceOutcome.Ok).state
            reports++
            assertTrue("simulation must terminate", reports <= 100)
        }
        assertEquals(63, reports)
        assertEquals(6, state.rounds.size)
        assertEquals(BracketStatus.FINISHED, state.status)
    }
}
