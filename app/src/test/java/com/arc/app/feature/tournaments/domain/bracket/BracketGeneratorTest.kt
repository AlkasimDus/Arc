package com.arc.app.feature.tournaments.domain.bracket

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Stage 9c — generator contract (docs/06 §6, FR-TO-01/03): 2..64 players,
 * join-order seeding, standard bracket shape, byes for non-power-of-2 counts
 * with top seeds receiving them. Pure JVM.
 */
class BracketGeneratorTest {

    @Test
    fun `two participants produce a single final match in join order`() {
        val s = BracketGenerator.generate(listOf("alice", "bob"))
        assertEquals(1, s.rounds.size)
        assertEquals(1, s.rounds[0].matches.size)
        val m = s.rounds[0].matches[0]
        assertEquals(Slot.Player("alice", 1), m.slotA)
        assertEquals(Slot.Player("bob", 2), m.slotB)
        assertNull(m.winnerId)
        assertEquals(BracketStatus.IN_PROGRESS, s.status)
    }

    @Test
    fun `rejects participant counts outside 2 to 64`() {
        assertThrows(IllegalArgumentException::class.java) {
            BracketGenerator.generate(listOf("only-one"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            BracketGenerator.generate((1..65).map { "p$it" })
        }
    }

    @Test
    fun `power-of-two bracket has no byes and log2 rounds`() {
        val s = BracketGenerator.generate((1..16).map { "p$it" })
        assertEquals(4, s.rounds.size)
        assertEquals(8, s.rounds[0].matches.size)
        val allSlots = s.rounds.flatMap { r -> r.matches.flatMap { listOf(it.slotA, it.slotB) } }
        assertFalse("pow-2 bracket must contain no Bye slots", allSlots.any { it is Slot.Bye })
        s.rounds[0].matches.forEach { m ->
            assertTrue("round 0 fully paired", m.isPaired)
            assertNull("round 0 starts unreported", m.winnerId)
        }
        s.rounds.drop(1).forEach { r -> r.matches.forEach { m ->
            assertEquals(Slot.Tbd, m.slotA)
            assertEquals(Slot.Tbd, m.slotB)
            assertNull(m.winnerId)
        } }
    }

    @Test
    fun `three participants — seed one receives the bye and auto-advances`() {
        val s = BracketGenerator.generate(listOf("a", "b", "c"))
        assertEquals(2, s.rounds.size)
        val byeMatch = s.rounds[0].matches[0]
        assertEquals(Slot.Bye, byeMatch.slotB)
        assertEquals("a", byeMatch.winnerId)
        val real = s.rounds[0].matches[1]
        assertEquals(Slot.Player("b", 2), real.slotA)
        assertEquals(Slot.Player("c", 3), real.slotB)
        assertNull(real.winnerId)
        // bye winner seated into the final
        val final0 = s.rounds[1].matches[0]
        assertEquals(Slot.Player("a", 1), final0.slotA)
        assertEquals(Slot.Tbd, final0.slotB)
    }

    @Test
    fun `five participants — byes go to the top three seeds`() {
        val s = BracketGenerator.generate(listOf("p1", "p2", "p3", "p4", "p5"))
        assertEquals(3, s.rounds.size)
        val r0 = s.rounds[0].matches
        assertEquals(4, r0.size)
        val byeWinners = r0.filter { it.hasBye }.map { it.winnerId }
        assertEquals(listOf("p1", "p2", "p3"), byeWinners)
        val real = r0.single { !it.hasBye }
        assertEquals(Slot.Player("p4", 4), real.slotA)
        assertEquals(Slot.Player("p5", 5), real.slotB)
        assertNull(real.winnerId)
        // round 1: bye winners seated; p2 and p3 meet there
        assertEquals(Slot.Player("p1", 1), s.rounds[1].matches[0].slotA)
        assertEquals(Slot.Tbd, s.rounds[1].matches[0].slotB)
        assertEquals(Slot.Player("p2", 2), s.rounds[1].matches[1].slotA)
        assertEquals(Slot.Player("p3", 3), s.rounds[1].matches[1].slotB)
    }

    @Test
    fun `sixty three participants — exactly one bye, to seed one`() {
        val s = BracketGenerator.generate((1..63).map { "p$it" })
        assertEquals(6, s.rounds.size)
        val byes = s.rounds[0].matches.filter { it.hasBye }
        assertEquals(1, byes.size)
        assertEquals("p1", byes.single().winnerId)
        assertEquals(32, s.rounds[0].matches.size)
    }

    @Test
    fun `sixty four participants — six rounds, no byes`() {
        val s = BracketGenerator.generate((1..64).map { "p$it" })
        assertEquals(6, s.rounds.size)
        assertEquals(32, s.rounds[0].matches.size)
        val allSlots = s.rounds.flatMap { r -> r.matches.flatMap { listOf(it.slotA, it.slotB) } }
        assertFalse(allSlots.any { it is Slot.Bye })
        assertEquals(64, allSlots.filterIsInstance<Slot.Player>().size)
    }

    @Test
    fun `seeds follow join order using standard bracket positions`() {
        val s = BracketGenerator.generate(listOf("first", "second", "third", "fourth"))
        // size-4 order [1,4,2,3] → m0 = 1v4, m1 = 2v3
        assertEquals(Slot.Player("first", 1), s.rounds[0].matches[0].slotA)
        assertEquals(Slot.Player("fourth", 4), s.rounds[0].matches[0].slotB)
        assertEquals(Slot.Player("second", 2), s.rounds[0].matches[1].slotA)
        assertEquals(Slot.Player("third", 3), s.rounds[0].matches[1].slotB)
    }

    @Test
    fun `round count is ceil log2 for awkward sizes`() {
        assertEquals(1, BracketGenerator.generate(listOf("a", "b")).rounds.size)
        assertEquals(2, BracketGenerator.generate(listOf("a", "b", "c")).rounds.size)
        assertEquals(3, BracketGenerator.generate((1..5).map { "p$it" }).rounds.size)
        assertEquals(4, BracketGenerator.generate((1..9).map { "p$it" }).rounds.size)
        assertEquals(6, BracketGenerator.generate((1..33).map { "p$it" }).rounds.size) // 33 → 64-bracket
    }
}
