package com.arc.app.feature.tournaments.data

import com.arc.app.feature.tournaments.domain.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

class DefaultTournamentRpc(
    private val gateway: TournamentGateway,
    private val cache: TournamentCache,
    val clock: TournamentClock = TournamentClock(),
    private val pollMillis: Long = 30_000,
    private val retryMillis: Long = 250,
) : TournamentRpc {
    private enum class Signal { INITIAL, REFRESH, OPTIMISTIC, REMOTE }
    private val signals = MutableSharedFlow<Signal>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val known = ConcurrentHashMap<String, Tournament>()
    private val optimistic = ConcurrentHashMap<String, Boolean>()
    private val locks = ConcurrentHashMap<String, Mutex>()

    override fun observeTournaments(tab: TournamentTab): Flow<TournamentResult<List<Tournament>>> = observe("list", tab.name, TournamentCodecs.tournaments, { gateway.tournaments(tab) }) { list, owner ->
        val projected = list.map { project(it, owner) }.filter { matchesTab(tab, it) }.filterNot { tab == TournamentTab.MINE && optimistic[id(owner, it.id)] == false && !it.isOrganizer }
        if (tab != TournamentTab.MINE) projected else projected + known.filter { (key, t) -> key.startsWith("$owner:") && optimistic[key] == true && projected.none { it.id == t.id } }.values.map { project(it, owner) }
    }
    override fun observeTournament(id: String): Flow<TournamentResult<Tournament>> = observe("tournament", id, TournamentCodecs.tournament, { gateway.tournament(id) }) { t, owner -> project(t, owner) }
    override fun observeBracket(id: String): Flow<TournamentResult<List<BracketRound>>> = observe("bracket", id, TournamentCodecs.bracket, { gateway.bracket(id) })
    override fun observeLeagueSeason(seasonId: String): Flow<TournamentResult<LeagueSeason>> = observe("season", seasonId, TournamentCodecs.season, { gateway.season(seasonId) })
    override fun observeMatchDetail(matchId: String): Flow<TournamentResult<MatchDetail>> = observe("match", matchId, TournamentCodecs.match, { gateway.match(matchId) })

    override suspend fun joinTournament(id: String): TournamentResult<Unit> = register(id, true)
    override suspend fun leaveTournament(id: String): TournamentResult<Unit> = register(id, false)
    override suspend fun register(id: String): TournamentResult<Unit> = joinTournament(id)
    override suspend fun startTournament(id: String): TournamentResult<Unit> = command(id) { gateway.start(id) }
    override suspend fun cancelTournament(id: String): TournamentResult<Unit> = command(id) { gateway.cancel(id) }
    override suspend fun reportBracketWinner(tournamentId: String, matchId: String, winnerId: String): TournamentResult<Unit> = command(tournamentId, matchId) { gateway.report(tournamentId, matchId, winnerId) }

    private fun <T> observe(kind: String, target: String, codec: TournamentCodec<T>, fetch: suspend () -> TournamentReply<T>, project: (T, String) -> T = { value, _ -> value }): Flow<TournamentResult<T>> = flow {
        var owner = owner()
        var key = key(owner, kind, target)
        var current: T? = read(key, codec)?.also { remember(owner, it, reconcile = false); emit(TournamentResult.OfflineCached(project(it, owner))) }
        val ticker = flow { while (true) { delay(pollMillis); emit(Signal.REFRESH) } }
        merge(flowOf(Signal.INITIAL), ticker, gateway.changes.map { Signal.REMOTE }.catch { }, signals).collect { signal ->
            val newOwner = owner()
            if (newOwner != owner) {
                owner = newOwner; key = key(owner, kind, target); current = read(key, codec)
                current?.let { remember(owner, it, reconcile = false); emit(TournamentResult.OfflineCached(project(it, owner))) }
            }
            if (signal == Signal.OPTIMISTIC) { current?.let { emit(TournamentResult.Success(project(it, owner))) }; return@collect }
            // Realtime logically invalidates the snapshot; keep the last good disk copy until a refresh succeeds.
            try {
                val reply = request(fetch)
                current = reply.data; remember(owner, current); safe { cache.write(key, codec.encode(reply.data)) }
                emit(TournamentResult.Success(project(reply.data, owner)))
            } catch (e: TournamentFailure) {
                if (e.code == TournamentErrorCode.NOT_FOUND) safe { cache.remove(key) }
                val old = current
                if (e.code == TournamentErrorCode.NETWORK && old != null) emit(TournamentResult.OfflineCached(project(old, owner)))
                else emit(TournamentResult.Error(e.code, e.message ?: "Tournament request failed"))
            }
        }
    }

    private suspend fun register(id: String, joined: Boolean): TournamentResult<Unit> {
        val owner = owner()
        if (owner == "guest") return TournamentResult.Error(TournamentErrorCode.AUTH_REQUIRED, "Sign in to register.")
        val key = id(owner, id)
        return locks.getOrPut(key) { Mutex() }.withLock {
            val t = known[key]
            if (optimistic[key] == joined) return@withLock TournamentResult.Success(Unit)
            if (t?.isParticipant == joined && optimistic[key] == null) return@withLock TournamentResult.Success(Unit)
            if (t != null && t.status != TournamentStatus.OPEN) return@withLock TournamentResult.Error(TournamentErrorCode.INVALID_PHASE, "Tournament is not open.")
            if (joined && t?.isOrganizer == true) return@withLock TournamentResult.Error(TournamentErrorCode.FORBIDDEN, "The organizer cannot register as a participant.")
            if (joined && t != null && t.maxParticipants > 0 && t.participantCount >= t.maxParticipants) return@withLock TournamentResult.Error(TournamentErrorCode.TOURNAMENT_FULL, "Tournament full.")
            optimistic[key] = joined; signals.emit(Signal.OPTIMISTIC)
            try {
                request { if (joined) gateway.join(id) else gateway.leave(id) }
                known[key]?.let { persistTournament(owner, id, it) }
                refreshAfterMutation(owner, id); signals.emit(Signal.REFRESH); TournamentResult.Success(Unit)
            } catch (e: TournamentFailure) {
                optimistic.remove(key); signals.emit(Signal.OPTIMISTIC); signals.emit(Signal.REFRESH)
                TournamentResult.Error(e.code, e.message ?: "Registration failed")
            }
        }
    }

    private suspend fun command(id: String, matchId: String? = null, call: suspend () -> TournamentReply<Unit>): TournamentResult<Unit> = try {
        request(call); refreshAfterMutation(owner(), id, matchId, bracket = true); signals.emit(Signal.REFRESH); TournamentResult.Success(Unit)
    } catch (e: TournamentFailure) { TournamentResult.Error(e.code, e.message ?: "Tournament request failed") }

    private suspend fun <T> request(call: suspend () -> TournamentReply<T>): TournamentReply<T> {
        repeat(2) { attempt ->
            try { return call().also { it.serverTime?.let { time -> clock.sync(time, it.serverTimePrecisionMillis) } } }
            catch (e: CancellationException) { throw e }
            catch (e: TournamentFailure) { if (attempt == 1 || e.code !in setOf(TournamentErrorCode.NETWORK, TournamentErrorCode.RATE_LIMITED)) throw e; delay(retryMillis) }
            catch (_: IOException) { if (attempt == 1) throw TournamentFailure(TournamentErrorCode.NETWORK, "Unable to reach tournaments."); delay(retryMillis) }
            catch (_: Exception) { throw TournamentFailure(TournamentErrorCode.NETWORK, "Invalid tournament response.") }
        }
        error("unreachable")
    }

    private suspend fun owner() = gateway.userId() ?: "guest"
    private fun id(owner: String, id: String) = "$owner:$id"
    private fun key(owner: String, kind: String, target: String) = "$owner:$kind:$target"
    private fun project(t: Tournament, owner: String): Tournament {
        val joined = optimistic[id(owner, t.id)] ?: return t
        if (joined == t.isParticipant) return t
        val count = (t.participantCount + if (joined) 1 else -1).coerceAtLeast(0)
        return t.copy(isParticipant = joined, participantCount = if (t.maxParticipants > 0) count.coerceAtMost(t.maxParticipants) else count)
    }
    private fun remember(owner: String, value: Any?, reconcile: Boolean = true) {
        val list = if (value is Tournament) listOf(value) else if (value is List<*>) value.filterIsInstance<Tournament>() else emptyList()
        list.forEach { t ->
            val key = id(owner, t.id)
            if (reconcile || optimistic[key] == null || !known.containsKey(key)) known[key] = t
            if (reconcile && optimistic[key] == t.isParticipant) optimistic.remove(key)
        }
    }
    private suspend fun <T> read(key: String, codec: TournamentCodec<T>): T? = safe { cache.read(key)?.let { raw -> runCatching { codec.decode(raw) }.getOrNull() } }
    private suspend fun refreshAfterMutation(owner: String, id: String, matchId: String? = null, bracket: Boolean = false) {
        val tournament = safe { withTimeoutOrNull(2_000) { request { gateway.tournament(id) } } }?.data
        if (tournament != null) { remember(owner, tournament); persistTournament(owner, id, tournament) }
        if (bracket) safe { withTimeoutOrNull(2_000) { request { gateway.bracket(id) } } }?.let { reply -> safe { cache.write(key(owner, "bracket", id), TournamentCodecs.bracket.encode(reply.data)) } }
        if (matchId != null) safe { withTimeoutOrNull(2_000) { request { gateway.match(matchId) } } }?.let { reply -> safe { cache.write(key(owner, "match", matchId), TournamentCodecs.match.encode(reply.data)) } }
    }

    private fun matchesTab(tab: TournamentTab, tournament: Tournament): Boolean = when (tab) {
        TournamentTab.OPEN -> tournament.status == TournamentStatus.OPEN
        TournamentTab.MINE -> tournament.isParticipant || tournament.isOrganizer
    }

    private suspend fun persistTournament(owner: String, id: String, tournament: Tournament) {
        val projected = project(tournament, owner)
        safe { cache.write(key(owner, "tournament", id), TournamentCodecs.tournament.encode(projected)) }
        for (tab in TournamentTab.entries) {
            val cacheKey = key(owner, "list", tab.name)
            val list = safe { cache.read(cacheKey)?.let { TournamentCodecs.tournaments.decode(it) } } ?: continue
            val updated = list.map { if (it.id == id) projected else it }.toMutableList()
            if (matchesTab(tab, projected)) { if (updated.none { it.id == id }) updated.add(projected) }
            else updated.removeAll { it.id == id }
            safe { cache.write(cacheKey, TournamentCodecs.tournaments.encode(updated)) }
        }
    }
    private suspend fun <T> safe(block: suspend () -> T): T? = try { block() } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
}
