package com.arc.app.feature.tournaments.domain

/** Shared S1/S2 tournament projection. Times are epoch milliseconds, as in the existing domain. */
data class Tournament(
    val id: String,
    val name: String,
    val description: String = "",
    val format: TournamentFormat,
    val rules: String = "",
    val status: TournamentStatus = TournamentStatus.OPEN,
    val maxParticipants: Int = 0,
    val participantCount: Int = 0,
    val startsAt: Long? = null,
    val isOrganizer: Boolean = false,
    val isParticipant: Boolean = false,
    val championId: String? = null,
)

/** Identity only: safe to share across standings, fixtures, and bracket slots. */
data class TeamRef(
    val id: String,
    val name: String,
    val initials: String? = null,
    val seed: Int? = null,
    val avatarUrl: String? = null,
)

/** A tournament participant; seed is the 1-based join order. */
data class Participant(
    val id: String,
    val username: String,
    val initials: String,
    val seed: Int,
    val joinedAt: Long,
)

/** One S4 standings row. Goal difference is supplied by the projection, not derived by a UI. */
data class StandingsRow(
    val seed: Int,
    val club: TeamRef,
    val played: Int,
    val won: Int,
    val drawn: Int,
    val lost: Int,
    val gf: Int,
    val ga: Int,
    val gd: Int,
    val points: Int,
    val zone: Zone,
) {
    val team: TeamRef get() = club
}

typealias LeagueStanding = StandingsRow

/** An S4 fixture; optional home/away references also support generic tournament fixtures. */
data class Fixture(
    val id: String,
    val matchday: Int,
    val opponent: TeamRef? = null,
    val homeAway: HomeAway? = null,
    val venue: String? = null,
    val kickoffAt: Long? = null,
    val score: String? = null,
    val resultChip: String? = null,
    val status: FixtureStatus = FixtureStatus.SCHEDULED,
    val homeTeam: TeamRef? = null,
    val awayTeam: TeamRef? = null,
)

typealias LeagueFixture = Fixture

/** One S3 match. A missing player is distinct from a bye or an undecided feeder slot. */
data class BracketMatch(
    val id: String,
    val roundIndex: Int,
    val slot: Int,
    val seedA: Int? = null,
    val playerA: TeamRef? = null,
    val seedB: Int? = null,
    val playerB: TeamRef? = null,
    val winnerId: String? = null,
    val state: MatchState = MatchState.PENDING,
    val isYourMatch: Boolean = false,
    val round: Round? = null,
)

/** S3 column. The title is supplied by the data projection for the bracket size. */
data class BracketRound(
    val title: String,
    val matches: List<BracketMatch>,
)

/** S4 placeholder tie; the round and label are explicit for the knockout ladder. */
data class KnockoutTie(
    val id: String,
    val round: Round,
    val label: String,
    val placeholder: Boolean = false,
)

/** The season snapshot for S4. Collections stay empty when a section has no data. */
data class LeagueSeason(
    val id: String,
    val label: String,
    val standings: List<StandingsRow> = emptyList(),
    val fixtures: List<Fixture> = emptyList(),
    val knockout: List<KnockoutTie> = emptyList(),
    val nextMatchdayAt: Long? = null,
)

/** SheetA match projection; winner-only reporting does not require a score. */
data class MatchDetail(
    val id: String,
    val tournamentId: String? = null,
    val homeTeam: TeamRef? = null,
    val awayTeam: TeamRef? = null,
    val status: FixtureStatus = FixtureStatus.SCHEDULED,
    val kickoffAt: Long? = null,
    val venue: String? = null,
    val matchday: Int? = null,
    val round: Round? = null,
    val homeScore: Int? = null,
    val awayScore: Int? = null,
    val winnerId: String? = null,
    val canReportResult: Boolean = false,
)

/** The shared repository result; offline data is explicitly distinguishable from live data. */
sealed interface TournamentResult<out T> {
    data class Success<T>(val data: T) : TournamentResult<T>
    data class Error(val code: TournamentErrorCode, val message: String) : TournamentResult<Nothing>
    data class OfflineCached<T>(val data: T) : TournamentResult<T>
}
