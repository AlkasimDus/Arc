package com.arc.app.feature.tournaments.data

import com.arc.app.feature.tournaments.domain.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultTournamentRpcTest {
    private val base = Tournament("t", "Cup", format = TournamentFormat.SINGLE_ELIM, maxParticipants = 8, participantCount = 1)

    @Test fun `registration is optimistic before gateway completion and reconciles`() = runBlocking {
        val gateway = FakeGateway(base)
        val gate = CompletableDeferred<Unit>()
        gateway.joinGate = gate
        val rpc = DefaultTournamentRpc(gateway, MemoryCache(), pollMillis = 10_000, retryMillis = 1)
        val events = Channel<TournamentResult<Tournament>>(Channel.UNLIMITED)
        val observer = launch(start = CoroutineStart.UNDISPATCHED) { rpc.observeTournament("t").collect { events.send(it) } }
        assertFalse(data(events.receive()).isParticipant)
        val command = async(start = CoroutineStart.UNDISPATCHED) { rpc.register("t") }
        val optimistic = data(withTimeout(1_000) { events.receive() })
        assertTrue(optimistic.isParticipant)
        assertEquals(2, optimistic.participantCount)
        gate.complete(Unit)
        assertTrue(command.await() is TournamentResult.Success)
        val refreshed = data(withTimeout(1_000) { events.receive() })
        assertTrue(refreshed.isParticipant)
        assertEquals(2, refreshed.participantCount)
        observer.cancelAndJoin()
    }

    @Test fun `registration rolls back after a single transient retry`() = runBlocking {
        val gateway = FakeGateway(base)
        gateway.joinFailure = TournamentFailure(TournamentErrorCode.NETWORK, "offline")
        val cache = MemoryCache()
        val rpc = DefaultTournamentRpc(gateway, cache, pollMillis = 10_000, retryMillis = 1)
        val events = Channel<TournamentResult<Tournament>>(Channel.UNLIMITED)
        val observer = launch(start = CoroutineStart.UNDISPATCHED) { rpc.observeTournament("t").collect { events.send(it) } }
        events.receive()
        val command = async(start = CoroutineStart.UNDISPATCHED) { rpc.register("t") }
        assertTrue(data(withTimeout(1_000) { events.receive() }).isParticipant)
        val failure = command.await() as TournamentResult.Error
        assertEquals(TournamentErrorCode.NETWORK, failure.code)
        assertEquals(2, gateway.joinCalls)
        var rolledBack = false
        for (i in 0 until 3) { if (!data(withTimeout(1_000) { events.receive() }).isParticipant) { rolledBack = true; break } }
        assertTrue(rolledBack)
        assertTrue(cache.read("u:tournament:t") != null)
        observer.cancelAndJoin()
    }

    @Test fun `cached data is read first and survives a failed live refresh`() = runBlocking {
        val cache = MemoryCache()
        cache.write("u:tournament:t", TournamentCodecs.tournament.encode(base.copy(name = "Cached")))
        val gateway = FakeGateway(base)
        gateway.readFailure = TournamentFailure(TournamentErrorCode.NETWORK, "offline")
        val rpc = DefaultTournamentRpc(gateway, cache, pollMillis = 10_000, retryMillis = 1)
        val events = Channel<TournamentResult<Tournament>>(Channel.UNLIMITED)
        val observer = launch(start = CoroutineStart.UNDISPATCHED) { rpc.observeTournament("t").collect { events.send(it) } }
        val cached = events.receive() as TournamentResult.OfflineCached
        assertEquals("Cached", cached.data.name)
        val failedRefresh = withTimeout(1_000) { events.receive() } as TournamentResult.OfflineCached
        assertEquals("Cached", failedRefresh.data.name)
        assertEquals(2, gateway.readCalls)
        assertTrue(cache.read("u:tournament:t") != null)
        observer.cancelAndJoin()
    }

    @Test fun `polling and realtime both refresh while account cache keys stay isolated`() = runBlocking {
        val cache = MemoryCache()
        val gateway = FakeGateway(base)
        val rpc = DefaultTournamentRpc(gateway, cache, pollMillis = 200, retryMillis = 1)
        val events = Channel<TournamentResult<Tournament>>(Channel.UNLIMITED)
        val observer = launch(start = CoroutineStart.UNDISPATCHED) { rpc.observeTournament("t").collect { events.send(it) } }
        repeat(3) { withTimeout(1_000) { events.receive() } }
        assertTrue(gateway.readCalls >= 3)
        val before = gateway.readCalls
        gateway.changes.emit(Unit)
        withTimeout(150) { events.receive() }
        assertTrue(gateway.readCalls > before)
        observer.cancelAndJoin()
        assertTrue(cache.read("u:tournament:t") != null)
        gateway.owner = "other"
        val separate = rpc.observeTournament("t").first() as TournamentResult.Success
        assertEquals("Cup", separate.data.name)
        assertTrue(cache.read("other:tournament:t") != null)
    }

    @Test fun `successful registration writes through without an active observer`() = runBlocking {
        val gateway = FakeGateway(base)
        val cache = MemoryCache()
        val rpc = DefaultTournamentRpc(gateway, cache)
        assertTrue(rpc.register("t") is TournamentResult.Success)
        val stored = TournamentCodecs.tournament.decode(cache.read("u:tournament:t")!!)
        assertTrue(stored.isParticipant)
        assertEquals(2, stored.participantCount)
    }

    @Test fun `open list filters stale cached and live rows by status`() = runBlocking {
        val started = base.copy(status = TournamentStatus.STARTED)
        val cache = MemoryCache()
        cache.write("u:list:OPEN", TournamentCodecs.tournaments.encode(listOf(started)))
        val rpc = DefaultTournamentRpc(FakeGateway(started), cache, pollMillis = 10_000)
        val snapshots = rpc.observeTournaments(TournamentTab.OPEN).take(2).toList()
        assertEquals(2, snapshots.size)
        assertTrue((snapshots[0] as TournamentResult.OfflineCached).data.isEmpty())
        assertTrue((snapshots[1] as TournamentResult.Success).data.isEmpty())
    }

    @Test fun `registration adds an open tournament to an existing empty list cache`() = runBlocking {
        val cache = MemoryCache()
        cache.write("u:list:OPEN", TournamentCodecs.tournaments.encode(emptyList()))
        val rpc = DefaultTournamentRpc(FakeGateway(base), cache)
        assertTrue(rpc.register("t") is TournamentResult.Success)
        val cached = TournamentCodecs.tournaments.decode(cache.read("u:list:OPEN")!!)
        assertEquals(listOf("t"), cached.map { it.id })
        assertTrue(cached.single().isParticipant)
    }

    @Test fun `mine list optimistically includes a tournament known from open`() = runBlocking {
        val gateway = FakeGateway(base)
        val gate = CompletableDeferred<Unit>()
        gateway.joinGate = gate
        val rpc = DefaultTournamentRpc(gateway, MemoryCache(), pollMillis = 10_000, retryMillis = 1)
        val open = Channel<TournamentResult<List<Tournament>>>(Channel.UNLIMITED)
        val mine = Channel<TournamentResult<List<Tournament>>>(Channel.UNLIMITED)
        val openObserver = launch(start = CoroutineStart.UNDISPATCHED) { rpc.observeTournaments(TournamentTab.OPEN).collect { open.send(it) } }
        val mineObserver = launch(start = CoroutineStart.UNDISPATCHED) { rpc.observeTournaments(TournamentTab.MINE).collect { mine.send(it) } }
        open.receive(); assertTrue((mine.receive() as TournamentResult.Success).data.isEmpty())
        val command = async(start = CoroutineStart.UNDISPATCHED) { rpc.register("t") }
        val projected = (withTimeout(1_000) { mine.receive() } as TournamentResult.Success).data.single()
        assertTrue(projected.isParticipant)
        assertEquals(2, projected.participantCount)
        gate.complete(Unit); command.await()
        openObserver.cancelAndJoin(); mineObserver.cancelAndJoin()
    }

    @Test fun `guest registration is rejected without a mutation`() = runBlocking {
        val gateway = FakeGateway(base).apply { owner = null }
        val rpc = DefaultTournamentRpc(gateway, MemoryCache())
        val result = rpc.register("t") as TournamentResult.Error
        assertEquals(TournamentErrorCode.AUTH_REQUIRED, result.code)
        assertEquals(0, gateway.joinCalls)
    }

    @Test fun `a live reply synchronizes server time`() = runBlocking {
        val gateway = FakeGateway(base).apply { serverTime = 10_000L }
        var mono = 100L
        val clock = TournamentClock({ mono }, { 1_000L })
        val rpc = DefaultTournamentRpc(gateway, MemoryCache(), clock)
        rpc.observeTournament("t").first()
        assertEquals(10_000L, clock.serverTime())
        mono += 500
        assertEquals(10_500L, clock.serverTime())
    }

    private fun data(result: TournamentResult<Tournament>): Tournament = when (result) { is TournamentResult.Success -> result.data; is TournamentResult.OfflineCached -> result.data; is TournamentResult.Error -> error(result.message) }

    private class MemoryCache : TournamentCache {
        private val values = mutableMapOf<String, String>()
        override suspend fun read(key: String) = values[key]
        override suspend fun write(key: String, value: String) { values[key] = value }
        override suspend fun remove(key: String) { values.remove(key) }
        override suspend fun clear(owner: String?) { if (owner == null) values.clear() else values.keys.filter { it.startsWith("$owner:") }.forEach { values.remove(it) } }
    }

    private class FakeGateway(initial: Tournament) : TournamentGateway {
        var owner: String? = "u"
        var tournament = initial
        var readCalls = 0
        var joinCalls = 0
        var readFailure: TournamentFailure? = null
        var joinFailure: TournamentFailure? = null
        var joinGate: CompletableDeferred<Unit>? = null
        var serverTime: Long? = null
        override val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
        override suspend fun userId() = owner
        override suspend fun tournaments(tab: TournamentTab) = TournamentReply(if (tab == TournamentTab.MINE && !tournament.isParticipant && !tournament.isOrganizer) emptyList() else listOf(tournament), serverTime)
        override suspend fun tournament(id: String): TournamentReply<Tournament> { readCalls++; readFailure?.let { throw it }; return TournamentReply(tournament, serverTime) }
        override suspend fun bracket(id: String) = TournamentReply(emptyList<BracketRound>())
        override suspend fun season(id: String) = TournamentReply(LeagueSeason(id, "Season"))
        override suspend fun match(id: String) = TournamentReply(MatchDetail(id))
        override suspend fun join(id: String): TournamentReply<Unit> { joinCalls++; joinGate?.await(); joinFailure?.let { throw it }; tournament = tournament.copy(isParticipant = true, participantCount = tournament.participantCount + 1); return TournamentReply(Unit) }
        override suspend fun leave(id: String): TournamentReply<Unit> { tournament = tournament.copy(isParticipant = false, participantCount = tournament.participantCount - 1); return TournamentReply(Unit) }
        override suspend fun start(id: String) = TournamentReply(Unit)
        override suspend fun cancel(id: String) = TournamentReply(Unit)
        override suspend fun report(tournamentId: String, matchId: String, winnerId: String) = TournamentReply(Unit)
    }
}
