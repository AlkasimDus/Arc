package com.arc.app.feature.tournaments.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TournamentTabsTest {
    @Test
    fun `league knockout shows table fixtures bracket in order and defaults to table`() {
        assertEquals(
            listOf(Tab.TABLE, Tab.FIXTURES, Tab.BRACKET),
            tabsFor(TournamentFormat.LEAGUE_KNOCKOUT),
        )
        assertEquals(Tab.TABLE, defaultTab(TournamentFormat.LEAGUE_KNOCKOUT))
    }

    @Test
    fun `single elimination shows bracket and fixtures but never a table`() {
        val tabs = tabsFor(TournamentFormat.SINGLE_ELIM)
        assertEquals(listOf(Tab.BRACKET, Tab.FIXTURES), tabs)
        assertTrue(Tab.FIXTURES in tabs)
        assertFalse(Tab.TABLE in tabs)
        assertEquals(Tab.BRACKET, defaultTab(TournamentFormat.SINGLE_ELIM))
    }

    @Test
    fun `double elimination retains its bracket only tab`() {
        assertEquals(listOf(Tab.BRACKET), tabsFor(TournamentFormat.DOUBLE_ELIM))
        assertEquals(Tab.BRACKET, defaultTab(TournamentFormat.DOUBLE_ELIM))
    }

    @Test
    fun `round robin exposes table and fixtures without a bracket tab`() {
        assertEquals(listOf(Tab.TABLE, Tab.FIXTURES), tabsFor(TournamentFormat.ROUND_ROBIN))
        assertEquals(Tab.TABLE, defaultTab(TournamentFormat.ROUND_ROBIN))
    }

    @Test
    fun `visual spec enum names and league alias match exactly`() {
        assertEquals(listOf("TABLE", "FIXTURES", "BRACKET"), Tab.entries.map { it.name })
        assertEquals("LEAGUE_KNOCKOUT", TournamentFormat.LEAGUE_KNOCKOUT.name)
        assertEquals("SINGLE_ELIM", TournamentFormat.SINGLE_ELIM.name)
        assertEquals(Tab.TABLE, LeagueTab.TABLE)
        assertEquals(Tab.FIXTURES, LeagueTab.FIXTURES)
        assertEquals(Tab.BRACKET, LeagueTab.BRACKET)
    }

    @Test
    fun `each format has a unique nonempty ordered set and a default in it`() {
        TournamentFormat.entries.forEach { format ->
            val tabs = tabsFor(format)
            assertFalse(tabs.isEmpty())
            assertEquals(tabs.size, tabs.distinct().size)
            assertTrue(defaultTab(format) in tabs)
            assertEquals(tabs, tabsFor(format))
        }
    }

    @Test
    fun `wire names retain explicit values and accept the legacy single elimination spelling`() {
        assertEquals("league_knockout", TournamentFormat.LEAGUE_KNOCKOUT.wireValue)
        assertEquals("single_elim", TournamentFormat.SINGLE_ELIM.wireValue)
        assertEquals(TournamentFormat.LEAGUE_KNOCKOUT, TournamentFormat.fromWire("league_knockout"))
        assertEquals(TournamentFormat.SINGLE_ELIM, TournamentFormat.fromWire("single_elim"))
        assertEquals(TournamentFormat.SINGLE_ELIM, TournamentFormat.fromWire("single_elimination"))
        assertNull(TournamentFormat.fromWire("unknown"))
    }

    @Test
    fun `frozen bracket states and standings zones stay explicit`() {
        assertEquals(
            listOf(MatchState.PENDING, MatchState.READY, MatchState.DECIDED, MatchState.BYE, MatchState.TBD),
            MatchState.entries,
        )
        assertEquals(listOf(Zone.TOP_8, Zone.MID_9_24, Zone.BOTTOM_25_36), Zone.entries)
        assertEquals(Zone.TOP_8, LeagueZone.TOP_8)
    }

    @Test
    fun `offline cached and errors remain distinct from successful data`() {
        val success: TournamentResult<String> = TournamentResult.Success("live")
        val cached: TournamentResult<String> = TournamentResult.OfflineCached("cached")
        val error: TournamentResult<String> = TournamentResult.Error(TournamentErrorCode.NETWORK, "offline")
        val failure = error as TournamentResult.Error
        assertEquals("live", (success as TournamentResult.Success).data)
        assertEquals("cached", (cached as TournamentResult.OfflineCached).data)
        assertEquals(TournamentErrorCode.NETWORK, failure.code)
        assertEquals("offline", failure.message)
    }
}
