package com.arc.app.feature.tournaments.domain

/** Format-driven tab order from the visual spec; single elimination includes fixtures, not a table. */
fun tabsFor(format: TournamentFormat): List<Tab> = when (format) {
    TournamentFormat.LEAGUE_KNOCKOUT -> listOf(Tab.TABLE, Tab.FIXTURES, Tab.BRACKET)
    TournamentFormat.SINGLE_ELIM -> listOf(Tab.BRACKET, Tab.FIXTURES)
    TournamentFormat.DOUBLE_ELIM -> listOf(Tab.BRACKET)
    TournamentFormat.ROUND_ROBIN -> listOf(Tab.TABLE, Tab.FIXTURES)
}

/** The first tab is the format's deterministic default. */
fun defaultTab(format: TournamentFormat): Tab = tabsFor(format).first()
