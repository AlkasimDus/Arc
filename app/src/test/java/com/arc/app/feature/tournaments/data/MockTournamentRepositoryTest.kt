package com.arc.app.feature.tournaments.data

import com.arc.app.core.domain.AppResult
import com.arc.app.feature.tournaments.domain.TournamentFilter
import com.arc.app.feature.tournaments.domain.TournamentStatus
import com.arc.app.feature.tournaments.domain.bracket.BracketSlotView
import com.arc.app.feature.tournaments.domain.bracket.BracketStatus
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SCR-10 mock repository contract (mock_flip decision2026-12-17):
 * seeded list filters, detail shape, join/leave/start/cancel guards (FR-TO-02/06)
 * and list↔detail count consistency. Pure JVM.
 */
class MockTournamentRepositoryTest {

    private val repo = MockTournamentRepository()

    private suspend fun ids(filter: TournamentFilter): List<String> =
        (repo.getTournaments(filter) as AppResult.Success).data.map { it.id }

    private suspend fun detail(id: String) =
        (repo.getTournament(id) as AppResult.Success).data

    @Test
    fun `open tab lists only open tournaments soonest first`() = runTest {
        val open = repo.getTournaments(TournamentFilter.OPEN) as AppResult.Success
        assertEquals(
            listOf("t-rookie-rumble", "t-kano-weekend", "t-kano-masters"),
            open.data.sortedBy { it.startsAtMillis }.map { it.id },
        )
        assertTrue(open.data.all { it.status == TournamentStatus.OPEN })
    }

    @Test
    fun `mine tab lists tournaments you created or joined`() = runTest {
        assertEquals(
            setOf("t-rookie-rumble", "t-friday-knockout", "t-harmattan-league", "t-rainy-season"),
            ids(TournamentFilter.MINE).toSet(),
        )
    }

    @Test
    fun `detail exposes header meta participants and identity flags`() = runTest {
        val d = detail("t-kano-weekend")
        assertEquals("Kano Weekend Cup", d.name)
        assertEquals(TournamentStatus.OPEN, d.status)
        assertEquals(12, d.participantCount)
        assertEquals(16, d.maxParticipants)
        assertFalse(d.isCreator)
        assertFalse(d.youJoined)
        assertFalse(d.isFull)
        assertTrue(d.description.isNotBlank())
        assertTrue(d.rulesText.isNotBlank())
        // Join order (seeding) is sorted ascending.
        assertEquals(
            d.participants.sortedBy { it.joinedAtMillis },
            d.participants,
        )
        assertTrue(d.participants.none { it.isYou })
    }

    @Test
    fun `you are the organizer of the rookie rumble`() = runTest {
        val d = detail("t-rookie-rumble")
        assertTrue(d.isCreator)
        assertFalse(d.youJoined)
    }

    @Test
    fun `joining an open tournament adds you and updates the list count`() = runTest {
        val before = (repo.getTournaments(TournamentFilter.OPEN) as AppResult.Success)
            .data.first { it.id == "t-kano-weekend" }.participantCount

        val joined = repo.joinTournament("t-kano-weekend") as AppResult.Success

        assertTrue(joined.data.youJoined)
        assertEquals(before +1, joined.data.participantCount)
        val after = (repo.getTournaments(TournamentFilter.OPEN) as AppResult.Success)
            .data.first { it.id == "t-kano-weekend" }.participantCount
        assertEquals(before +1, after)
    }

    @Test
    fun `join is blocked when full started finished or your own`() = runTest {
        // Full open tournament (FR-TO-02).
        assertTrue(repo.joinTournament("t-kano-masters") is AppResult.Failure)
        // Started.
        assertTrue(repo.joinTournament("t-friday-knockout") is AppResult.Failure)
        // Finished.
        assertTrue(repo.joinTournament("t-harmattan-league") is AppResult.Failure)
        // Your own creation.
        assertTrue(repo.joinTournament("t-rookie-rumble") is AppResult.Failure)
        // Unknown id.
        assertTrue(repo.joinTournament("nope") is AppResult.Failure)
        // Counts unchanged after all blocked attempts.
        val d = detail("t-kano-masters")
        assertEquals(4, d.participantCount)
        assertFalse(d.youJoined)
    }

    @Test
    fun `leave works only while open and you are in`() = runTest {
        assertTrue(repo.joinTournament("t-kano-weekend") is AppResult.Success)
        val left = repo.leaveTournament("t-kano-weekend") as AppResult.Success
        assertFalse(left.data.youJoined)
        assertEquals(12, left.data.participantCount)

        // Started tournament can't be left; not being in blocks leaving.
        assertTrue(repo.leaveTournament("t-friday-knockout") is AppResult.Failure)
        assertTrue(repo.leaveTournament("t-kano-masters") is AppResult.Failure)
    }

    @Test
    fun `organizer can start then cancel their tournament`() = runTest {
        val started = repo.startTournament("t-rookie-rumble") as AppResult.Success
        assertEquals(TournamentStatus.STARTED, started.data.status)

        val cancelled = repo.cancelTournament("t-rookie-rumble") as AppResult.Success
        assertEquals(TournamentStatus.CANCELLED, cancelled.data.status)
    }

    @Test
    fun `start and cancel are organizer-only and respect phase guards`() = runTest {
        // Not your tournament.
        assertTrue(repo.startTournament("t-kano-weekend") is AppResult.Failure)
        // Finished can't be cancelled (and isn't yours).
        assertTrue(repo.cancelTournament("t-harmattan-league") is AppResult.Failure)
        // Cancelled can't be started.
        assertTrue(repo.startTournament("t-rainy-season") is AppResult.Failure)
    }

    @Test
    fun `started tournament marks you as paired for the report action`() = runTest {
        val d = detail("t-friday-knockout")
        assertEquals(TournamentStatus.STARTED, d.status)
        assertTrue(d.youJoined)
        assertTrue(d.youPaired)
        // Finished history row: joined but no pairing flag.
        val done = detail("t-harmattan-league")
        assertTrue(done.youJoined)
        assertFalse(done.youPaired)
    }

    // ------------------------------------------------------- SCR-11 bracket

    private suspend fun bracket(id: String) =
        (repo.getBracket(id) as AppResult.Success).data

    @Test
    fun `friday bracket is live seeded by join order and organizer-reportable`() = runTest {
        val view = bracket("t-friday-knockout")
        assertEquals(TournamentStatus.STARTED, view.tournamentStatus)
        assertEquals(BracketStatus.IN_PROGRESS, view.bracketStatus)
        assertTrue(view.hasBracket)
        //14 players → bracket16:8/4/2/1 matches per round.
        assertEquals(listOf(8,4,2,1), view.rounds.map { it.matches.size })
        // Organized by u-tiki — reporting belongs to them, not to you.
        assertFalse(view.canReport)
        assertTrue(view.yourNextMatchId != null)
        // FR-TO-03: seed1 = first in join order (ShadowKop).
        val seed1 = view.rounds[0].matches[0].slotA as BracketSlotView.Seated
        assertEquals(1, seed1.player.seed)
        assertEquals("ShadowKop", seed1.player.displayName)
        // You joined last → seed16 and your next match is flagged.
        val yourMatch = view.rounds
            .flatMap { it.matches }
            .first { it.id == view.yourNextMatchId }
        assertTrue(
            listOf(yourMatch.slotA, yourMatch.slotB).any {
                it is BracketSlotView.Seated && it.player.isYou
            },
        )
    }

    @Test
    fun `harmattan league played to completion crowns shadowkop`() = runTest {
        val view = bracket("t-harmattan-league")
        assertEquals(BracketStatus.FINISHED, view.bracketStatus)
        assertEquals(TournamentStatus.FINISHED, view.tournamentStatus)
        assertFalse(view.canReport)
        assertTrue(view.yourNextMatchId == null)
        val finalMatch = view.rounds.last().matches.single()
        val winnerId = finalMatch.winnerId
        assertTrue(winnerId != null)
        val champion = listOf(finalMatch.slotA, finalMatch.slotB)
            .filterIsInstance<BracketSlotView.Seated>()
            .first { it.player.participantId == winnerId }
            .player
        assertEquals("ShadowKop", champion.displayName)
        assertFalse(champion.isYou)
    }

    @Test
    fun `byes surface as advance slots and are not reportable`() = runTest {
        val view = bracket("t-friday-knockout")
        val byeMatch = view.rounds[0].matches.first { it.isBye }
        assertTrue(
            byeMatch.slotA is BracketSlotView.Advance ||
                byeMatch.slotB is BracketSlotView.Advance,
        )
        assertFalse(byeMatch.isReportable)
        // Every bye has a player seated opposite —14 players,2 byes.
        assertEquals(2, view.rounds[0].matches.count { it.isBye })
    }

    @Test
    fun `organizer reports a result and duplicate reports are rejected`() = runTest {
        // You organize the rookie cup — start it, then report its results.
        assertTrue(repo.startTournament("t-rookie-rumble") is AppResult.Success)
        val before = bracket("t-rookie-rumble")
        assertTrue(before.canReport)
        val match = before.rounds[0].matches.first { it.isReportable }
        val seated = match.slotA as BracketSlotView.Seated

        val result = repo.reportResult(
            "t-rookie-rumble",
            match.id,
            seated.player.participantId,
        )
        assertTrue(result is AppResult.Success)
        val after = (result as AppResult.Success).data
        val reported = after.rounds[0].matches.first { it.id == match.id }
        assertEquals(seated.player.participantId, reported.winnerId)
        assertEquals(BracketStatus.IN_PROGRESS, after.bracketStatus)

        // Same match again → MatchAlreadyReported.
        assertTrue(
            repo.reportResult(
                "t-rookie-rumble",
                match.id,
                seated.player.participantId,
            ) is AppResult.Failure,
        )
    }

    @Test
    fun `bye matches reject reporting with a bye error`() = runTest {
        assertTrue(repo.startTournament("t-rookie-rumble") is AppResult.Success)
        val view = bracket("t-rookie-rumble")
        //5 players in a bracket8 → round0 carries byes.
        val bye = view.rounds[0].matches.first { it.isBye }
        assertTrue(view.canReport)
        assertTrue(
            repo.reportResult("t-rookie-rumble", bye.id, "u-1") is AppResult.Failure,
        )
    }

    @Test
    fun `report guards reject open finished foreign-organizer unknown and foreign-winner targets`() = runTest {
        // OPEN tournament — bracket not generated yet.
        assertTrue(repo.reportResult("t-rookie-rumble", "r0m0", "u-1") is AppResult.Failure)
        // FINISHED tournament — bracket locked.
        assertTrue(repo.reportResult("t-harmattan-league", "r0m0", "u-1") is AppResult.Failure)
        // Someone else's started tournament — not the organizer.
        assertTrue(
            repo.reportResult("t-friday-knockout", "r0m0", "u-1") is AppResult.Failure,
        )
        // Unknown tournament / unknown match.
        assertTrue(repo.reportResult("nope", "r0m0", "u-1") is AppResult.Failure)
        assertTrue(repo.getBracket("nope") is AppResult.Failure)
        // Winner not in the match (friday is live but you don't organize it —
        // use your own started cup for the reducer path).
        assertTrue(repo.startTournament("t-rookie-rumble") is AppResult.Success)
        val view = bracket("t-rookie-rumble")
        val open = view.rounds[0].matches.first { it.isReportable }
        assertTrue(
            repo.reportResult("t-rookie-rumble", open.id, "not-a-player") is AppResult.Failure,
        )
    }

    @Test
    fun `starting the open tournament generates the bracket from join order`() = runTest {
        val open = bracket("t-rookie-rumble")
        assertFalse(open.hasBracket)
        assertTrue(open.bracketStatus == null)

        val started = repo.startTournament("t-rookie-rumble")
        assertTrue(started is AppResult.Success)

        val view = bracket("t-rookie-rumble")
        assertTrue(view.hasBracket)
        assertEquals(BracketStatus.IN_PROGRESS, view.bracketStatus)
        //5 players → bracket8:4/2/1 matches per round.
        assertEquals(listOf(4,2,1), view.rounds.map { it.matches.size })
        // FR-TO-03: seed1 = first in join order (ShadowKop).
        val seed1 = view.rounds[0].matches[0].slotA as BracketSlotView.Seated
        assertEquals(1, seed1.player.seed)
        assertEquals("ShadowKop", seed1.player.displayName)
        assertTrue(view.canReport)
    }
}
