package com.arc.app.feature.friendmatch.data.session

import com.arc.app.feature.friendmatch.domain.session.GameAttempt
import com.arc.app.feature.friendmatch.domain.session.GameAttemptStatus
import com.arc.app.feature.friendmatch.domain.session.MatchRules
import com.arc.app.feature.friendmatch.domain.session.MatchSession
import com.arc.app.feature.friendmatch.domain.session.ReconnectBackoff
import com.arc.app.feature.friendmatch.domain.session.RevealedCode
import com.arc.app.feature.friendmatch.domain.session.SeriesFormat
import com.arc.app.feature.friendmatch.domain.session.SessionAction
import com.arc.app.feature.friendmatch.domain.session.SessionPlayer
import com.arc.app.feature.friendmatch.domain.session.SessionResult
import com.arc.app.feature.friendmatch.domain.session.SessionSnapshot
import com.arc.app.feature.friendmatch.domain.session.SessionStatus
import com.arc.app.feature.friendmatch.domain.session.TeamType
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlin.random.Random

internal const val SESSION_ID = "11111111-1111-4111-8111-111111111111"
internal const val HOST_ID = "host"
internal const val JOINER_ID = "joiner"

internal fun session(
    id: String = SESSION_ID,
    status: SessionStatus = SessionStatus.READY_CHECK,
    updatedAt: Long = 1L,
    expiresAtMs: Long? = null,
    gameNo: Int = 1,
    hostReady: Boolean = false,
    joinerReady: Boolean = false,
) = MatchSession(
    sessionId = id,
    host = SessionPlayer(HOST_ID, "Amina", null),
    joiner = SessionPlayer(JOINER_ID, "Bello", null),
    seriesFormat = SeriesFormat.BO3,
    teamType = TeamType.DREAM_TEAM,
    rules = MatchRules(matchLengthMinutes = 10, extraTime = false, penalties = false, maxSubstitutions = 5),
    status = status,
    hostReady = hostReady,
    joinerReady = joinerReady,
    hostNextReady = false,
    joinerNextReady = false,
    joinMethod = null,
    currentGameNo = gameNo,
    maxGames = 3,
    winsNeeded = 2,
    hostSeriesWins = 0,
    joinerSeriesWins = 0,
    expiresAtMs = expiresAtMs,
    updatedAtMicros = updatedAt,
)

internal fun snapshot(session: MatchSession) =
    SessionSnapshot(session, GameAttempt(session.currentGameNo, 1, GameAttemptStatus.READY, null, null, null))

/** Scriptable server: [server] is the truth, and `onSubmit`/`onFetch` override single calls. */
internal class FakeGateway(var server: MatchSession = session()) : SessionGateway {
    var userId: String? = HOST_ID
    var fetches = 0
    var reveals = 0
    val submittedKeys = mutableListOf<String>()
    var onFetch: suspend () -> SessionResult<SessionSnapshot> = { SessionResult.Success(snapshot(server)) }
    var onSubmit: suspend (SessionAction) -> SessionResult<SessionSnapshot?> =
        { SessionResult.Success(snapshot(server)) }
    var onReveal: suspend (Int) -> SessionResult<RevealedCode> =
        { SessionResult.Success(RevealedCode(it, "01234567", null, visibleForMs = 30_000L)) }

    override fun currentUserId(): String? = userId

    override suspend fun fetch(sessionId: String): SessionResult<SessionSnapshot> {
        fetches++
        return onFetch()
    }

    override suspend fun submit(
        sessionId: String,
        action: SessionAction,
        idempotencyKey: String,
    ): SessionResult<SessionSnapshot?> {
        submittedKeys += idempotencyKey
        return onSubmit(action)
    }

    override suspend fun revealCode(
        sessionId: String,
        gameNo: Int,
        revealAttemptId: String,
    ): SessionResult<RevealedCode> {
        reveals++
        return onReveal(gameNo)
    }
}

/** Counts open channels, so a leak or a duplicate subscription shows up as a number. */
internal class FakeRealtime : SessionRealtimeSource {
    var open = 0
    var maxOpen = 0
    var attempts = 0
    var refuse = false
    private var live: Channel<SessionSignal>? = null

    override fun signals(sessionId: String): Flow<SessionSignal> = flow {
        attempts++
        if (refuse) throw SessionRealtimeDropped()
        val channel = Channel<SessionSignal>(Channel.UNLIMITED).also { live = it }
        open++
        maxOpen = maxOf(maxOpen, open)
        try {
            emit(SessionSignal.Subscribed)
            for (signal in channel) emit(signal)
            throw SessionRealtimeDropped()
        } finally {
            open--
        }
    }

    fun emit(updatedAt: Long?) {
        live?.trySend(SessionSignal.Changed(updatedAt))
    }

    fun drop() {
        live?.close()
    }
}

/** No jitter: waits are always half a step plus nothing, so timings in tests are exact. */
internal val exactBackoff = ReconnectBackoff(
    random = object : Random() {
        override fun nextBits(bitCount: Int): Int = 0
        override fun nextLong(until: Long): Long = 0L
    },
)

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
internal class RepositoryHarness(test: TestScope) {
    val gateway = FakeGateway()
    val realtime = FakeRealtime()
    val identity = MutableStateFlow<String?>(HOST_ID)
    val recovery = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    val clock = ServerClock(monotonicMs = { test.testScheduler.currentTime }, deviceWallMs = 0L)
    val vault = GameCodeVault(test.backgroundScope)
    val repository = SharedSessionRepository(
        gateway = gateway,
        realtime = realtime,
        vault = vault,
        clock = clock,
        scope = test.backgroundScope,
        identity = identity,
        recovery = recovery,
        backoff = exactBackoff,
        timing = SessionTiming(resyncMs = NEVER_MS),
    )

    companion object {
        /** Tests that are not about the resync poll switch it off. */
        const val NEVER_MS = 1_000_000_000L
    }
}

internal suspend fun never(): Nothing = awaitCancellation()
