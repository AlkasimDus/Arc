package com.arc.app.feature.tournaments.data

import com.arc.app.feature.tournaments.domain.*
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Locale

internal val tournamentJson = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }

@Serializable internal data class TournamentDto(
    val id: String, val name: String, val description: String? = null, val format: String = "single_elimination",
    @SerialName("rules_text") val rules: String? = null, val status: String = "open",
    @SerialName("max_participants") val max: Int = 0, @SerialName("starts_at") val starts: String? = null,
    @SerialName("creator_id") val creator: String? = null, @SerialName("participant_count") val count: Int = 0,
    @SerialName("is_organizer") val organizer: Boolean = false, @SerialName("is_participant") val participant: Boolean = false,
    @SerialName("champion_id") val champion: String? = null,
) {
    fun domain() = Tournament(id, name, description.orEmpty(), TournamentFormat.fromWire(format) ?: TournamentFormat.SINGLE_ELIM,
        rules.orEmpty(), TournamentStatus.fromDb(status) ?: TournamentStatus.OPEN, max, count, timestamp(starts), organizer, participant, champion)
    companion object {
        fun from(t: Tournament) = TournamentDto(t.id, t.name, t.description, t.format.wireValue, t.rules, t.status.db, t.maxParticipants,
            t.startsAt?.toString(), null, t.participantCount, t.isOrganizer, t.isParticipant, t.championId)
    }
}

@Serializable internal data class ParticipantDto(
    @SerialName("tournament_id") val tournamentId: String, @SerialName("user_id") val userId: String,
    @SerialName("joined_at") val joinedAt: String? = null,
)
@Serializable internal data class ProfileDto(
    val id: String, @SerialName("display_name") val name: String? = null, val username: String? = null,
    @SerialName("avatar_url") val avatar: String? = null,
)
@Serializable internal data class TeamDto(val id: String, val name: String, val initials: String? = null, val seed: Int? = null, @SerialName("avatar_url") val avatar: String? = null) {
    fun domain() = TeamRef(id, name, initials, seed, avatar)
    companion object { fun from(t: TeamRef) = TeamDto(t.id, t.name, t.initials, t.seed, t.avatarUrl) }
}
@Serializable internal data class MatchDto(
    val id: String, @SerialName("tournament_id") val tournamentId: String? = null,
    val round: Int? = null, val position: Int? = null, @SerialName("slot_a") val slotA: String? = null,
    @SerialName("slot_b") val slotB: String? = null, @SerialName("winner_id") val winner: String? = null,
    @SerialName("score_a") val homeScore: Int? = null, @SerialName("score_b") val awayScore: Int? = null,
    val status: String? = null, @SerialName("home_team") val home: TeamDto? = null, @SerialName("away_team") val away: TeamDto? = null,
    @SerialName("seed_a") val seedA: Int? = null, @SerialName("seed_b") val seedB: Int? = null,
    @SerialName("round_name") val roundName: String? = null, val state: String? = null,
    @SerialName("is_your_match") val yours: Boolean? = null, @SerialName("kickoff_at") val kickoff: String? = null,
    val venue: String? = null, val matchday: Int? = null, @SerialName("can_report_result") val canReport: Boolean? = null,
) {
    fun bracket(total: Int): BracketMatch {
        val index = round ?: 0
        val a = home?.domain() ?: slotA?.let { TeamRef(it, it, seed = seedA) }
        val b = away?.domain() ?: slotB?.let { TeamRef(it, it, seed = seedB) }
        val derived = when {
            winner != null && (a == null || b == null) && index == 0 -> MatchState.BYE
            winner != null -> MatchState.DECIDED
            a != null && b != null -> MatchState.READY
            index == 0 && (a == null || b == null) -> MatchState.BYE
            else -> MatchState.TBD
        }
        return BracketMatch(id, index, position ?: 0, seedA ?: a?.seed, a, seedB ?: b?.seed, b, winner,
            state?.let { runCatching { MatchState.valueOf(it.uppercase()) }.getOrNull() } ?: derived, yours ?: false, roundName?.let { roundOf(it) } ?: roundAt(index, total))
    }
    fun detail() = MatchDetail(id, tournamentId, home?.domain() ?: slotA?.let { TeamRef(it, it, seed = seedA) },
        away?.domain() ?: slotB?.let { TeamRef(it, it, seed = seedB) }, fixtureStatus(status), timestamp(kickoff), venue,
        matchday, roundName?.let { roundOf(it) }, homeScore, awayScore, winner, canReport ?: false)
    companion object {
        fun from(m: BracketMatch) = MatchDto(m.id, round = m.roundIndex, position = m.slot, slotA = m.playerA?.id, slotB = m.playerB?.id,
            winner = m.winnerId, home = m.playerA?.let(TeamDto::from), away = m.playerB?.let(TeamDto::from), seedA = m.seedA,
            seedB = m.seedB, roundName = m.round?.name, state = m.state.name, yours = m.isYourMatch)
        fun from(m: MatchDetail) = MatchDto(m.id, m.tournamentId, winner = m.winnerId, homeScore = m.homeScore, awayScore = m.awayScore,
            status = m.status.name.lowercase(), home = m.homeTeam?.let(TeamDto::from), away = m.awayTeam?.let(TeamDto::from),
            roundName = m.round?.name, kickoff = m.kickoffAt?.toString(), venue = m.venue, matchday = m.matchday, canReport = m.canReportResult)
    }
}
@Serializable internal data class BracketRoundDto(val title: String, val matches: List<MatchDto>)
@Serializable internal data class StandingDto(val seed: Int, val club: TeamDto, val played: Int, val won: Int, val drawn: Int, val lost: Int, val gf: Int, val ga: Int, val gd: Int, val points: Int, val zone: String) {
    fun domain() = StandingsRow(seed, club.domain(), played, won, drawn, lost, gf, ga, gd, points, Zone.valueOf(zone))
    companion object { fun from(s: StandingsRow) = StandingDto(s.seed, TeamDto.from(s.club), s.played, s.won, s.drawn, s.lost, s.gf, s.ga, s.gd, s.points, s.zone.name) }
}
@Serializable internal data class FixtureDto(val id: String, val matchday: Int, val opponent: TeamDto? = null, @SerialName("home_away") val homeAway: String? = null, val venue: String? = null, @SerialName("kickoff_at") val kickoff: String? = null, val score: String? = null, @SerialName("result_chip") val result: String? = null, val status: String? = null, @SerialName("home_team") val home: TeamDto? = null, @SerialName("away_team") val away: TeamDto? = null) {
    fun domain() = Fixture(id, matchday, opponent?.domain(), homeAway?.let { HomeAway.valueOf(it) }, venue, timestamp(kickoff), score, result, fixtureStatus(status), home?.domain(), away?.domain())
    companion object { fun from(f: Fixture) = FixtureDto(f.id, f.matchday, f.opponent?.let(TeamDto::from), f.homeAway?.name, f.venue, f.kickoffAt?.toString(), f.score, f.resultChip, f.status.name.lowercase(), f.homeTeam?.let(TeamDto::from), f.awayTeam?.let(TeamDto::from)) }
}
@Serializable internal data class TieDto(val id: String, val round: String, val label: String, val placeholder: Boolean = false) {
    fun domain() = KnockoutTie(id, roundOf(round) ?: Round.PLAYOFF, label, placeholder)
    companion object { fun from(t: KnockoutTie) = TieDto(t.id, t.round.name, t.label, t.placeholder) }
}
@Serializable internal data class SeasonDto(val id: String, val label: String, val standings: List<StandingDto> = emptyList(), val fixtures: List<FixtureDto> = emptyList(), val knockout: List<TieDto> = emptyList(), @SerialName("next_matchday_at") val next: String? = null) {
    fun domain() = LeagueSeason(id, label, standings.map { it.domain() }, fixtures.map { it.domain() }, knockout.map { it.domain() }, timestamp(next))
    companion object { fun from(s: LeagueSeason) = SeasonDto(s.id, s.label, s.standings.map(StandingDto::from), s.fixtures.map(FixtureDto::from), s.knockout.map(TieDto::from), s.nextMatchdayAt?.toString()) }
}

internal fun timestamp(value: String?): Long? = value?.toLongOrNull()?.let { if (it in 1_000_000_000L..9_999_999_999L) it * 1_000 else it } ?: value?.let { raw ->
    val normalized = raw.replace("Z", "+00:00")
    val fraction = Regex("\\.(\\d+)").find(normalized)?.groupValues?.get(1).orEmpty().take(3).padEnd(3, '0').toIntOrNull() ?: 0
    val withoutFraction = normalized.replace(Regex("\\.\\d+"), "")
    val withZone = if (withoutFraction.endsWith("+0000")) withoutFraction.dropLast(5) + "+00:00" else withoutFraction
    val pattern = if (withZone.matches(Regex(".*[+-]\\d{2}:\\d{2}"))) "yyyy-MM-dd'T'HH:mm:ssXXX" else "yyyy-MM-dd'T'HH:mm:ss"
    runCatching { SimpleDateFormat(pattern, Locale.US).apply { isLenient = false; timeZone = java.util.TimeZone.getTimeZone("UTC") }.parse(withZone)?.time?.plus(fraction) }.getOrNull()
}
internal fun fixtureStatus(value: String?): FixtureStatus = when (value?.lowercase()) {
    "live", "in_progress" -> FixtureStatus.LIVE; "finished", "completed", "decided" -> FixtureStatus.FINISHED
    "postponed" -> FixtureStatus.POSTPONED; "cancelled" -> FixtureStatus.CANCELLED; else -> FixtureStatus.SCHEDULED
}
internal fun roundOf(value: String): Round? = when (value.uppercase()) {
    "PLAYOFFS" -> Round.PLAYOFF; "R64" -> Round.ROUND_OF_64; "R32" -> Round.ROUND_OF_32; "R16" -> Round.ROUND_OF_16
    "QF" -> Round.QUARTER_FINAL; "SF" -> Round.SEMI_FINAL; else -> Round.entries.firstOrNull { it.name == value.uppercase() }
}
internal fun roundAt(index: Int, total: Int): Round? = when (total - index) {
    1 -> Round.FINAL; 2 -> Round.SEMI_FINAL; 3 -> Round.QUARTER_FINAL; 4 -> Round.ROUND_OF_16; 5 -> Round.ROUND_OF_32; 6 -> Round.ROUND_OF_64; else -> null
}
internal fun roundTitle(count: Int): String = when (count) { 1 -> "Final"; 2 -> "Semi-finals"; 4 -> "Quarter-finals"; else -> "Round of ${count * 2}" }

internal class TournamentCodec<T>(val encode: (T) -> String, val decode: (String) -> T)
internal object TournamentCodecs {
    val tournament = TournamentCodec<Tournament>({ tournamentJson.encodeToString(TournamentDto.serializer(), TournamentDto.from(it)) }, { tournamentJson.decodeFromString(TournamentDto.serializer(), it).domain() })
    val tournaments = TournamentCodec<List<Tournament>>({ tournamentJson.encodeToString(ListSerializer(TournamentDto.serializer()), it.map(TournamentDto::from)) }, { tournamentJson.decodeFromString(ListSerializer(TournamentDto.serializer()), it).map { row -> row.domain() } })
    val bracket = TournamentCodec<List<BracketRound>>({ tournamentJson.encodeToString(ListSerializer(BracketRoundDto.serializer()), it.map { r -> BracketRoundDto(r.title, r.matches.map(MatchDto::from)) }) }, { tournamentJson.decodeFromString(ListSerializer(BracketRoundDto.serializer()), it).map { r -> BracketRound(r.title, r.matches.map { m -> m.bracket(0) }) } })
    val season = TournamentCodec<LeagueSeason>({ tournamentJson.encodeToString(SeasonDto.serializer(), SeasonDto.from(it)) }, { tournamentJson.decodeFromString(SeasonDto.serializer(), it).domain() })
    val match = TournamentCodec<MatchDetail>({ tournamentJson.encodeToString(MatchDto.serializer(), MatchDto.from(it)) }, { tournamentJson.decodeFromString(MatchDto.serializer(), it).detail() })
}
