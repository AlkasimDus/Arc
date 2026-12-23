package com.arc.app.feature.friendmatch.data.session

import com.arc.app.feature.friendmatch.domain.session.FriendMatchErrorCode
import com.arc.app.feature.friendmatch.domain.session.ReconnectBackoff
import com.arc.app.feature.friendmatch.domain.session.SessionAction
import com.arc.app.feature.friendmatch.domain.session.SessionConnection
import com.arc.app.feature.friendmatch.domain.session.SessionFailure
import com.arc.app.feature.friendmatch.domain.session.SessionResult
import com.arc.app.feature.friendmatch.domain.session.SessionSnapshot
import com.arc.app.feature.friendmatch.domain.session.SharedSessionState
import com.arc.app.feature.friendmatch.domain.session.optimisticPatch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/**
 * The one process-wide view of the caller's active session (ARC-40). The app and the overlay both
 * observe it, so they share one subscription, one set of timers and one state.
 */
interface FriendMatchSessionRepository {
    /**
     * Collecting keeps the shared subscription open; it closes shortly after the last collector
     * leaves. The flow completes when the session is replaced by another one or the user logs out.
     */
    fun observe(sessionId: String): Flow<SharedSessionState>

    /** The current state without holding the subscription open. */
    fun peek(sessionId: String): SharedSessionState?

    suspend fun perform(sessionId: String, action: SessionAction): SessionResult<Unit>

    /** Explicit user reveal only. The code goes to [GameCodeVault], never into the shared state. */
    suspend fun revealCode(sessionId: String): SessionResult<Unit>

    /** Asks the server for the current state now. */
    fun refresh(sessionId: String)
}

data class SessionTiming(
    /** Keeps the subscription across an app → overlay handover or a rotation. */
    val lingerMs: Long = 5_000L,
    /** Catches changes that realtime missed or was never allowed to deliver. */
    val resyncMs: Long = 30_000L,
    /** Lets the server pass its own deadline before it is asked about it. */
    val deadlineSlackMs: Long = 1_000L,
    /** A connection shorter than this keeps growing the backoff, so flapping cannot turn into a hot loop. */
    val stableConnectionMs: Long = 10_000L,
)

/**
 * @param identity signed-in user id, null once signed out. Any change drops the open session.
 * @param recovery emits when the app returns to the foreground or the network comes back.
 */
class SharedSessionRepository(
    private val gateway: SessionGateway,
    private val realtime: SessionRealtimeSource,
    private val vault: GameCodeVault,
    private val clock: ServerClock,
    private val scope: CoroutineScope,
    identity: Flow<String?>,
    private val recovery: Flow<Unit>,
    private val backoff: ReconnectBackoff = ReconnectBackoff(),
    private val timing: SessionTiming = SessionTiming(),
) : FriendMatchSessionRepository {

    private val lock = Any()
    private var current: Engine? = null

    init {
        scope.launch {
            var last: String? = null
            identity.distinctUntilChanged().collect { userId ->
                if (last != null && userId != last) closeAll()
                last = userId
            }
        }
    }

    override fun observe(sessionId: String): Flow<SharedSessionState> = flow {
        val engine = acquire(sessionId)
        try {
            emitAll(engine.state.takeWhile { it != null }.filterNotNull())
        } finally {
            release(engine)
        }
    }

    override fun peek(sessionId: String): SharedSessionState? = open(sessionId)?.state?.value

    override suspend fun perform(sessionId: String, action: SessionAction): SessionResult<Unit> =
        open(sessionId)?.perform(action) ?: SessionResult.Failure(SessionFailure.NotOpen)

    override suspend fun revealCode(sessionId: String): SessionResult<Unit> =
        open(sessionId)?.revealCode() ?: SessionResult.Failure(SessionFailure.NotOpen)

    override fun refresh(sessionId: String) {
        open(sessionId)?.requestSync()
    }

    private fun open(sessionId: String): Engine? =
        synchronized(lock) { current?.takeIf { it.sessionId == sessionId } }

    private fun acquire(sessionId: String): Engine = synchronized(lock) {
        val existing = current
        val engine = if (existing != null && existing.isReusableFor(sessionId)) {
            existing
        } else {
            existing?.dispose()
            // Waiting for the old engine keeps two channels from ever sharing one topic.
            Engine(sessionId, previous = existing?.job).also { current = it }
        }
        engine.observers++
        engine.linger?.cancel()
        engine.linger = null
        engine.job.start()
        engine
    }

    private fun release(engine: Engine) = synchronized(lock) {
        if (--engine.observers > 0 || engine !== current) return@synchronized
        engine.linger = scope.launch {
            delay(timing.lingerMs)
            synchronized(lock) {
                if (engine.observers == 0 && engine === current) {
                    engine.dispose()
                    current = null
                }
            }
        }
    }

    private fun closeAll() = synchronized(lock) {
        current?.dispose()
        current = null
        vault.clear()
    }

    /** Everything that belongs to one open session. [dispose] ends all of it. */
    private inner class Engine(val sessionId: String, previous: Job?) {
        /** Null once disposed, which also completes every observer. */
        val state = MutableStateFlow<SharedSessionState?>(
            SharedSessionState(sessionId, selfId = gateway.currentUserId()),
        )
        var observers = 0
        var linger: Job? = null

        /** One RPC at a time makes response order the true order — see [SharedSessionState]. */
        private val rpc = Mutex()
        private val syncRequests = Channel<Long>(Channel.UNLIMITED)
        private val wake = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

        val job: Job = scope.launch(start = CoroutineStart.LAZY) {
            previous?.join()
            run()
        }

        fun isReusableFor(id: String): Boolean =
            id == sessionId && state.value?.let { !it.accessLost } == true

        fun requestSync() {
            syncRequests.trySend(FORCE_SYNC)
        }

        fun dispose() {
            linger?.cancel()
            job.cancel()
            state.value = null
            vault.clear()
        }

        private suspend fun run() = coroutineScope {
            requestSync()
            val workers = launch {
                launch { syncLoop() }
                launch { realtimeLoop() }
                launch { deadlineLoop() }
                launch { resyncLoop() }
                launch {
                    recovery.collect {
                        requestSync()
                        wake.tryEmit(Unit)
                    }
                }
            }
            // A finished session keeps its last snapshot on screen but holds no listener or timer.
            state.first { it == null || it.isFinished }
            workers.cancelAndJoin()
            edit { it.copy(connection = SessionConnection.CLOSED, dueReminder = null) }
            vault.clear()
        }

        /** The only reader of [syncRequests]: bursts collapse into one fetch, duplicates into none. */
        private suspend fun syncLoop() {
            while (true) {
                val requested = mutableSetOf(syncRequests.receive())
                while (true) requested += syncRequests.tryReceive().getOrNull() ?: break
                val known = state.value?.server?.session?.updatedAtMicros
                if (requested.all { it == known }) continue
                var failures = 0
                while (!sync()) pause(failures++)
            }
        }

        /** @return false when the attempt should be repeated after a wait. */
        private suspend fun sync(): Boolean = rpc.withLock {
            when (val result = gateway.fetch(sessionId)) {
                is SessionResult.Success -> {
                    accept(result.value)
                    true
                }
                is SessionResult.Failure -> fail(result.failure)
            }
        }

        private fun fail(failure: SessionFailure): Boolean {
            val code = (failure as? SessionFailure.Rejected)?.code
            val lost = code == FriendMatchErrorCode.NOT_PARTICIPANT || code == FriendMatchErrorCode.ROOM_EXPIRED
            edit {
                if (lost) it.copy(server = null, failure = failure, accessLost = true) else it.copy(failure = failure)
            }
            return code != null && code != FriendMatchErrorCode.RATE_LIMITED
        }

        private fun accept(snapshot: SessionSnapshot) {
            val before = state.value?.server?.session
            edit { it.withServer(snapshot) }
            val after = state.value?.server?.session
            // A code belongs to one stage of one game; nothing may outlive that.
            if (before?.status != after?.status || before?.currentGameNo != after?.currentGameNo) vault.clear()
        }

        private suspend fun realtimeLoop() {
            var failures = 0
            while (true) {
                var liveSince: Long? = null
                try {
                    realtime.signals(sessionId).collect { signal ->
                        when (signal) {
                            SessionSignal.Subscribed -> {
                                liveSince = clock.elapsedMs()
                                edit { it.copy(connection = SessionConnection.LIVE) }
                                requestSync()
                            }
                            is SessionSignal.Changed ->
                                syncRequests.trySend(signal.updatedAtMicros ?: FORCE_SYNC)
                        }
                    }
                } catch (_: Exception) {
                    // Any drop is retried. Only our own cancellation may leave this loop.
                    currentCoroutineContext().ensureActive()
                }
                edit { it.copy(connection = SessionConnection.RECONNECTING) }
                val wasStable = liveSince?.let { clock.elapsedMs() - it >= timing.stableConnectionMs } == true
                failures = if (wasStable) 0 else failures
                pause(failures++)
            }
        }

        private suspend fun resyncLoop() {
            while (true) {
                delay(timing.resyncMs)
                requestSync()
            }
        }

        /** Restarts whenever the server moves the deadline, which cancels all obsolete waiting. */
        @OptIn(ExperimentalCoroutinesApi::class)
        private suspend fun deadlineLoop() {
            state.map { it?.deadline }.distinctUntilChanged().collectLatest { deadline ->
                edit { it.copy(dueReminder = null) }
                if (deadline == null) return@collectLatest
                waitUntil(deadline.reminderAtMs)
                if (clock.nowMs() < deadline.expiresAtMs) edit { it.copy(dueReminder = deadline.kind) }
                waitUntil(deadline.expiresAtMs + timing.deadlineSlackMs)
                edit { it.copy(dueReminder = null) }
                // Only the server can say what the deadline meant. Ask until the answer changes.
                var asked = 0
                while (true) {
                    requestSync()
                    delay(backoff.delayMs(asked++))
                }
            }
        }

        /** Re-reads the clock at least every [CLOCK_CHECK_MS], because a sync can correct it. */
        private suspend fun waitUntil(serverTimeMs: Long) {
            while (true) {
                val left = serverTimeMs - clock.nowMs()
                if (left <= 0) return
                delay(left.coerceAtMost(CLOCK_CHECK_MS))
            }
        }

        /** Backoff that ends early when the app or the network comes back. */
        private suspend fun pause(failures: Int) {
            withTimeoutOrNull(backoff.delayMs(failures)) { wake.first() }
        }

        private inline fun edit(change: (SharedSessionState) -> SharedSessionState) =
            state.update { it?.let(change) }

        suspend fun perform(action: SessionAction): SessionResult<Unit> {
            // The same key for every retry, so a mutation that did land is not applied twice.
            val key = UUID.randomUUID().toString()
            action.optimisticPatch()?.let { patch -> edit { it.copy(pending = it.pending + (key to patch)) } }
            var confirmed = false
            try {
                var attempt = 0
                while (true) {
                    val result = rpc.withLock {
                        gateway.submit(sessionId, action, key).also { result ->
                            val snapshot = (result as? SessionResult.Success)?.value
                            // A replayed key returns the stored first response, which may be old by now.
                            if (snapshot != null && attempt == 0) {
                                accept(snapshot)
                                confirmed = true
                            } else if (result is SessionResult.Success) {
                                confirmed = refetchLocked()
                            }
                        }
                    }
                    if (result is SessionResult.Success) return SessionResult.Success(Unit)
                    val failure = (result as SessionResult.Failure).failure
                    if (failure != SessionFailure.Network || attempt == MAX_RETRIES) return result
                    delay(backoff.delayMs(attempt++))
                }
            } finally {
                edit { it.copy(pending = it.pending - key) }
                // Rejected, lost or cancelled: only the server knows whether it happened.
                if (!confirmed) requestSync()
            }
        }

        private suspend fun refetchLocked(): Boolean {
            val snapshot = (gateway.fetch(sessionId) as? SessionResult.Success)?.value ?: return false
            accept(snapshot)
            return true
        }

        suspend fun revealCode(): SessionResult<Unit> {
            val gameNo = state.value?.server?.session?.currentGameNo
                ?: return SessionResult.Failure(SessionFailure.NotOpen)
            val ticket = vault.ticket()
            val result = rpc.withLock { gateway.revealCode(sessionId, gameNo, UUID.randomUUID().toString()) }
            return when (result) {
                is SessionResult.Success -> {
                    vault.show(ticket, result.value)
                    SessionResult.Success(Unit)
                }
                is SessionResult.Failure -> {
                    if (result.failure is SessionFailure.Rejected) requestSync()
                    result
                }
            }
        }
    }

    private companion object {
        /** Never equal to a real `updated_at`, so it always causes a fetch. */
        const val FORCE_SYNC = Long.MIN_VALUE
        const val CLOCK_CHECK_MS = 15_000L
        const val MAX_RETRIES = 2
    }
}
