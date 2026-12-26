package com.arc.app.feature.tournaments.domain

/**
 * Format-driven tab order. S4 explicitly names Standings, Fixtures, Knockout in that order;
 * S3 is the bracket surface for single/double elimination.
 */
fun tabsFor(format: TournamentFormat): List<Tab> = when (format) {
    TournamentFormat.LEAGUE_KNOCKOUT -> listOf(Tab.STANDINGS, Tab.FIXTURES, Tab.KNOCKOUT)
    TournamentFormat.SINGLE_ELIM, TournamentFormat.DOUBLE_ELIM -> listOf(Tab.BRACKET)
    TournamentFormat.ROUND_ROBIN -> listOf(Tab.STANDINGS, Tab.FIXTURES)
}

/** The first tab is the format's deterministic default. */
fun defaultTab(format: TournamentFormat): Tab = tabsFor(format).first()
