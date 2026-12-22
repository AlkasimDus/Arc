package com.arc.app.feature.tournaments

/** Navigation contracts for the tournaments increment (SCR-08..11). */
object TournamentRoutes {
    /** SCR-09 — Arc Champion League screen (users join, never create). */
    const val CHAMPION_LEAGUE = "tournaments/champion-league"
    const val DETAIL_PATTERN = "tournaments/{id}"
    /** SCR-11 bracket view — UEFA-style ladder (UefaBracketUi). */
    const val BRACKET_PATTERN = "tournaments/{id}/bracket"

    fun detail(id: String): String = "tournaments/$id"
    fun bracket(id: String): String = "tournaments/$id/bracket"
}
