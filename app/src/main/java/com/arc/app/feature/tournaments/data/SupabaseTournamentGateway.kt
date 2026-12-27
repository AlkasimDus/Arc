package com.arc.app.feature.tournaments.data

import com.arc.app.feature.tournaments.domain.*
import com.arc.app.feature.tournaments.domain.bracket.BracketGenerator
import com.arc.app.feature.tournaments.domain.bracket.Slot
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.exceptions.HttpRequestException
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.postgrest.exception.PostgrestRestException
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.result.PostgrestResult
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.*
import java.io.IOException

/** Uses the deployed V1 tables/RPCs; the league remains engine-backed until the admin phase. */
class SupabaseTournamentGateway(private val supabase: SupabaseClient) : TournamentGateway {
    private val seeds = TournamentSeeds()
    override suspend fun userId(): String? = supabase.auth.currentUserOrNull()?.id

    override val changes: Flow<Unit> = channelFlow {
        val channel = supabase.channel("tournaments-cache")
        try {
            listOf("matches", "tournament_participants").forEach { name ->
                val flow = channel.postgresChangeFlow<PostgresAction>(schema = "public") { table = name }
                launch(start = CoroutineStart.UNDISPATCHED) { flow.collect { send(Unit) } }
            }
            channel.subscribe()
            awaitCancellation()
        } finally {
            withContext(NonCancellable) { runCatching { channel.unsubscribe() }; runCatching { supabase.realtime.removeChannel(channel) } }
        }
    }.retryWhen { cause, _ -> if (cause is CancellationException) false else { delay(30_000); true } }
        .shareIn(CoroutineScope(SupervisorJob() + Dispatchers.IO), SharingStarted.WhileSubscribed(), replay = 0)

    override suspend fun tournaments(tab: TournamentTab): TournamentReply<List<Tournament>> = transport {
        val me = userId(); var latest: PostgrestResult? = null
        val rows = if (tab == TournamentTab.OPEN) {
            val result = supabase.from("tournaments").select { filter { eq("status", "open") }; order("starts_at", Order.ASCENDING) }; latest = result; result.decodeList<TournamentDto>()
        } else if (me == null) emptyList() else {
            val joined = participantsFor(me).map { it.tournamentId }
            val result = supabase.from("tournaments").select { filter { eq("creator_id", me) } }; latest = result
            val created = result.decodeList<TournamentDto>()
            val participating = if (joined.isEmpty()) emptyList() else { val r = supabase.from("tournaments").select { filter { isIn("id", joined) } }; latest = r; r.decodeList<TournamentDto>() }
            (created + participating).distinctBy { it.id }.sortedBy { timestamp(it.starts) ?: Long.MAX_VALUE }
        }
        val ids = rows.map { it.id }
        val participants = if (ids.isEmpty()) emptyList() else { val r = supabase.from("tournament_participants").select { filter { isIn("tournament_id", ids) } }; latest = r; r.decodeList<ParticipantDto>() }
        val champions = champions(rows.filter { it.status == TournamentStatus.FINISHED.db }.map { it.id })
        val data = rows.filter { TournamentStatus.fromDb(it.status) != null }.map { row -> project(row, participants.filter { it.tournamentId == row.id }, me, champions[row.id]) }
        reply(if (data.isEmpty() && (tab == TournamentTab.OPEN || me != null)) seeds.tournaments(tab, me ?: "guest") else data, latest)
    }

    override suspend fun tournament(id: String): TournamentReply<Tournament> = transport {
        if (seeds.isTournament(id)) return@transport TournamentReply(seeds.tournament(id, userId() ?: "guest") ?: failure(TournamentErrorCode.NOT_FOUND, "Tournament not found."))
        val result = supabase.from("tournaments").select { filter { eq("id", id) }; limit(1) }
        val row = result.decodeList<TournamentDto>().firstOrNull() ?: failure(TournamentErrorCode.NOT_FOUND, "Tournament not found.")
        if (TournamentStatus.fromDb(row.status) == null) failure(TournamentErrorCode.NOT_FOUND, "Tournament not found.")
        val participants = participants(id)
        val champion = if (row.status == TournamentStatus.FINISHED.db) champions(listOf(id))[id] else null
        reply(project(row, participants, userId(), champion), result)
    }

    override suspend fun bracket(id: String): TournamentReply<List<BracketRound>> = transport {
        if (seeds.isTournament(id)) return@transport TournamentReply(seeds.bracket(id, userId() ?: "guest") ?: failure(TournamentErrorCode.NOT_FOUND, "Tournament not found."))
        val tournament = tournament(id).data
        val result = supabase.from("matches").select { filter { eq("tournament_id", id) }; order("round", Order.ASCENDING); order("position", Order.ASCENDING) }
        val matches = result.decodeList<MatchDto>()
        val participants = participants(id).sortedWith(compareBy({ timestamp(it.joinedAt) ?: Long.MAX_VALUE }, { it.userId }))
        val refs = profiles(matches.flatMap { listOfNotNull(it.slotA, it.slotB) }, participants)
        val me = userId()
        val rounds = matches.groupBy { it.round ?: 0 }.toSortedMap().values.map { rows ->
            BracketRound(roundTitle(rows.size), rows.map { m -> m.copy(home = m.slotA?.let { refs[it] }, away = m.slotB?.let { refs[it] },
                seedA = m.slotA?.let { refs[it]?.seed }, seedB = m.slotB?.let { refs[it]?.seed }, yours = me != null && (me == m.slotA || me == m.slotB),
                canReport = tournament.isOrganizer && tournament.status == TournamentStatus.STARTED && m.status == "ready").bracket(matches.maxOfOrNull { it.round ?: 0 }?.plus(1) ?: 0) })
        }
        reply(rounds, result)
    }

    override suspend fun season(id: String): TournamentReply<LeagueSeason> = transport {
        val seed = seeds.season(id) ?: failure(TournamentErrorCode.NOT_FOUND, "Season not found.")
        val probe = try { supabase.from("tournaments").select { limit(1) } } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
        reply(seed, probe)
    }

    override suspend fun match(id: String): TournamentReply<MatchDetail> = transport {
        seeds.match(id, userId() ?: "guest")?.let { return@transport TournamentReply(it) }
        if (seeds.isMatch(id)) failure(TournamentErrorCode.NOT_FOUND, "Match not found.")
        val result = supabase.from("matches").select { filter { eq("id", id) }; limit(1) }
        val row = result.decodeList<MatchDto>().firstOrNull() ?: failure(TournamentErrorCode.NOT_FOUND, "Match not found.")
        val tournament = row.tournamentId?.let { tournament(it).data }
        val participants = row.tournamentId?.let { participants(it) }.orEmpty()
        val refs = profiles(listOfNotNull(row.slotA, row.slotB), participants)
        val total = if (participants.size < 2) 0 else (participants.size - 1).toString(2).length
        val detail = row.copy(home = row.slotA?.let { refs[it] }, away = row.slotB?.let { refs[it] }, homeScore = null, awayScore = null,
            roundName = roundAt(row.round ?: 0, total)?.name, canReport = tournament?.isOrganizer == true && tournament.status == TournamentStatus.STARTED && row.status == "ready").detail()
        reply(detail, result)
    }

    override suspend fun join(id: String): TournamentReply<Unit> = transport {
        val me = userId() ?: failure(TournamentErrorCode.AUTH_REQUIRED, "Sign in to register.")
        val t = tournament(id).data
        if (t.status != TournamentStatus.OPEN) failure(TournamentErrorCode.INVALID_PHASE, "Tournament is not open.")
        if (t.isParticipant) return@transport TournamentReply(Unit)
        if (t.isOrganizer) failure(TournamentErrorCode.FORBIDDEN, "The organizer cannot register as a participant.")
        if (t.maxParticipants > 0 && t.participantCount >= t.maxParticipants) failure(TournamentErrorCode.TOURNAMENT_FULL, "Tournament full.")
        if (seeds.isTournament(id)) { if (seeds.join(id, me)) return@transport TournamentReply(Unit) else failure(TournamentErrorCode.FORBIDDEN, "Unable to register.") }
        val result = try { supabase.from("tournament_participants").insert(buildJsonObject { put("tournament_id", id); put("user_id", me) }) }
        catch (e: PostgrestRestException) { if (e.code == "23505") return@transport TournamentReply(Unit) else throw e }
        reply(Unit, result)
    }

    override suspend fun leave(id: String): TournamentReply<Unit> = transport {
        val me = userId() ?: failure(TournamentErrorCode.AUTH_REQUIRED, "Sign in to leave.")
        val t = tournament(id).data
        if (t.status != TournamentStatus.OPEN) failure(TournamentErrorCode.INVALID_PHASE, "Tournament is not open.")
        if (!t.isParticipant && !seeds.isTournament(id)) return@transport TournamentReply(Unit)
        if (seeds.isTournament(id)) { if (!t.isParticipant || seeds.leave(id, me)) return@transport TournamentReply(Unit) else failure(TournamentErrorCode.INVALID_PHASE, "Not registered.") }
        val result = supabase.from("tournament_participants").delete { filter { eq("tournament_id", id); eq("user_id", me) } }
        reply(Unit, result)
    }

    override suspend fun start(id: String): TournamentReply<Unit> = transport {
        val me = userId() ?: failure(TournamentErrorCode.AUTH_REQUIRED, "Sign in to start.")
        val t = tournament(id).data
        if (!t.isOrganizer) failure(TournamentErrorCode.FORBIDDEN, "Only the organizer may start.")
        if (t.status == TournamentStatus.STARTED) return@transport TournamentReply(Unit)
        if (t.status != TournamentStatus.OPEN) failure(TournamentErrorCode.INVALID_PHASE, "Tournament is not open.")
        if (seeds.isTournament(id)) { if (seeds.start(id, me)) return@transport TournamentReply(Unit) else failure(TournamentErrorCode.INVALID_PHASE, "Unable to start.") }
        val players = participants(id).sortedWith(compareBy({ timestamp(it.joinedAt) ?: Long.MAX_VALUE }, { it.userId })).map { it.userId }
        if (players.size < 2) failure(TournamentErrorCode.INVALID_PHASE, "At least two participants are required.")
        if (players.size > BracketGenerator.MAX_PARTICIPANTS) failure(TournamentErrorCode.TOURNAMENT_FULL, "Too many participants.")
        val bracket = BracketGenerator.generate(players)
        val matches = JsonArray(bracket.rounds.flatMap { round -> round.matches.mapIndexed { position, match ->
            fun slot(s: Slot): JsonElement = if (round.index == 0 && s is Slot.Player) JsonPrimitive(s.participantId) else JsonNull
            buildJsonObject { put("round", round.index); put("position", position); put("slot_a", slot(match.slotA)); put("slot_b", slot(match.slotB)) }
        } })
        val result = supabase.postgrest.rpc("start_tournament", buildJsonObject { put("p_tournament_id", id); put("p_matches", matches) })
        reply(Unit, result)
    }

    override suspend fun cancel(id: String): TournamentReply<Unit> = transport {
        val me = userId() ?: failure(TournamentErrorCode.AUTH_REQUIRED, "Sign in to cancel.")
        val t = tournament(id).data
        if (!t.isOrganizer) failure(TournamentErrorCode.FORBIDDEN, "Only the organizer may cancel.")
        if (t.status == TournamentStatus.CANCELLED) return@transport TournamentReply(Unit)
        if (t.status != TournamentStatus.OPEN) failure(TournamentErrorCode.INVALID_PHASE, "Tournament is not open.")
        if (seeds.isTournament(id)) { if (seeds.cancel(id, me)) return@transport TournamentReply(Unit) else failure(TournamentErrorCode.INVALID_PHASE, "Unable to cancel.") }
        val result = supabase.postgrest.rpc("cancel_tournament", buildJsonObject { put("p_tournament_id", id) })
        reply(Unit, result)
    }

    override suspend fun report(tournamentId: String, matchId: String, winnerId: String): TournamentReply<Unit> = transport {
        val me = userId() ?: failure(TournamentErrorCode.AUTH_REQUIRED, "Sign in to report.")
        val t = tournament(tournamentId).data
        if (!t.isOrganizer) failure(TournamentErrorCode.FORBIDDEN, "Only the organizer may report.")
        if (t.status != TournamentStatus.STARTED && t.status != TournamentStatus.FINISHED) failure(TournamentErrorCode.INVALID_PHASE, "Tournament is not started.")
        if (seeds.isTournament(tournamentId)) {
            val detail = seeds.match(if (matchId.startsWith("$tournamentId:")) matchId else "$tournamentId:$matchId", me)
            if (detail?.winnerId == winnerId) return@transport TournamentReply(Unit)
            if (t.status != TournamentStatus.STARTED) failure(TournamentErrorCode.INVALID_PHASE, "Tournament has finished.")
            if (seeds.report(tournamentId, matchId, winnerId, me)) return@transport TournamentReply(Unit) else failure(TournamentErrorCode.INVALID_WINNER, "Unable to report winner.")
        }
        val match = supabase.from("matches").select { filter { eq("id", matchId); eq("tournament_id", tournamentId) }; limit(1) }.decodeList<MatchDto>().firstOrNull()
            ?: failure(TournamentErrorCode.NOT_FOUND, "Match not found.")
        if (match.status == "completed" && match.winner == winnerId) return@transport TournamentReply(Unit)
        if (t.status != TournamentStatus.STARTED) failure(TournamentErrorCode.INVALID_PHASE, "Tournament has finished.")
        if (match.status != "ready" || match.slotA == null || match.slotB == null) failure(TournamentErrorCode.INVALID_PHASE, "Match is not ready.")
        if (winnerId != match.slotA && winnerId != match.slotB) failure(TournamentErrorCode.INVALID_WINNER, "Winner must be a seated player.")
        // V1 SQL requires scores; these are compatibility markers, never exposed as bracket scores.
        val result = supabase.postgrest.rpc("report_match_result", buildJsonObject { put("p_match_id", matchId); put("p_winner_id", winnerId); put("p_score_a", if (winnerId == match.slotA) 1 else 0); put("p_score_b", if (winnerId == match.slotB) 1 else 0) })
        reply(Unit, result)
    }

    private suspend fun participants(id: String) = supabase.from("tournament_participants").select { filter { eq("tournament_id", id) } }.decodeList<ParticipantDto>()
    private suspend fun participantsFor(me: String) = supabase.from("tournament_participants").select { filter { eq("user_id", me) } }.decodeList<ParticipantDto>()
    private suspend fun champions(ids: List<String>): Map<String, String> {
        if (ids.isEmpty()) return emptyMap()
        return supabase.from("matches").select { filter { isIn("tournament_id", ids) }; order("round", Order.DESCENDING) }.decodeList<MatchDto>()
            .filter { it.tournamentId in ids && it.winner != null }.groupBy { it.tournamentId!! }.mapNotNull { (id, matches) -> matches.maxByOrNull { it.round ?: -1 }?.winner?.let { id to it } }.toMap()
    }
    private fun project(row: TournamentDto, participants: List<ParticipantDto>, me: String?, champion: String? = null) = row.domain().copy(participantCount = participants.size, isOrganizer = me != null && row.creator == me, isParticipant = me != null && participants.any { it.userId == me }, championId = row.champion ?: champion)
    private suspend fun profiles(ids: List<String>, participants: List<ParticipantDto>): Map<String, TeamDto> {
        val unique = ids.distinct(); if (unique.isEmpty()) return emptyMap()
        val profiles = supabase.from("profiles").select { filter { isIn("id", unique) } }.decodeList<ProfileDto>().associateBy { it.id }
        val seeds = participants.sortedWith(compareBy({ timestamp(it.joinedAt) ?: Long.MAX_VALUE }, { it.userId })).mapIndexed { index, p -> p.userId to index + 1 }.toMap()
        return unique.associateWith { id -> val p = profiles[id]; val name = p?.name ?: p?.username ?: id; TeamDto(id, name, initials(name), seeds[id], p?.avatar) }
    }
    private fun initials(name: String): String = CountdownFormat.initialsOf(name)
    private fun <T> reply(data: T, result: PostgrestResult?): TournamentReply<T> = TournamentReply(data, result?.let(::time), result?.let(::precision) ?: 0)
    private fun field(result: PostgrestResult): String? {
        val body = runCatching { tournamentJson.parseToJsonElement(result.data) as? JsonObject }.getOrNull()
        return ((body?.get("serverTime") ?: body?.get("server_time")) as? JsonPrimitive)?.content
    }
    private fun time(result: PostgrestResult): Long? = timestamp(field(result)) ?: timestamp(result.headers["X-Server-Time"]) ?: TournamentClock.fromHttpDate(result.headers["Date"])?.plus(500)
    private fun precision(result: PostgrestResult): Long = if (timestamp(field(result)) != null || timestamp(result.headers["X-Server-Time"]) != null) 0 else if (TournamentClock.fromHttpDate(result.headers["Date"]) != null) 1_000 else 0
    private suspend fun <T> transport(call: suspend () -> T): T = try { call() } catch (e: CancellationException) { throw e } catch (e: TournamentFailure) { throw e }
    catch (e: RestException) { throw tournamentError((e as? PostgrestRestException)?.code, e.error, e.statusCode) }
    catch (_: HttpRequestException) { throw TournamentFailure(TournamentErrorCode.NETWORK, "Unable to reach tournaments.") }
    catch (_: IOException) { throw TournamentFailure(TournamentErrorCode.NETWORK, "Unable to reach tournaments.") }
}
