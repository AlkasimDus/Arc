package com.arc.app.feature.friendmatch.overlay.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.arc.app.feature.friendmatch.data.session.FriendMatchSessionRepository
import com.arc.app.feature.friendmatch.data.session.GameCodeVault
import com.arc.app.feature.friendmatch.domain.session.FriendMatchErrorCode
import com.arc.app.feature.friendmatch.domain.session.GameAttemptStatus
import com.arc.app.feature.friendmatch.domain.session.ParticipantRole
import com.arc.app.feature.friendmatch.domain.session.SessionAction
import com.arc.app.feature.friendmatch.domain.session.SessionConnection
import com.arc.app.feature.friendmatch.domain.session.SessionFailure
import com.arc.app.feature.friendmatch.domain.session.SessionResult
import com.arc.app.feature.friendmatch.domain.session.SessionSnapshot
import com.arc.app.feature.friendmatch.domain.session.SessionStatus
import com.arc.app.feature.friendmatch.domain.session.SharedSessionState
import com.arc.app.feature.friendmatch.overlay.onboarding.OverlayRemoteConfigSnapshot
import com.arc.app.feature.friendmatch.service.GameLaunchResult
import com.arc.app.feature.friendmatch.service.OverlayControls
import com.arc.app.feature.friendmatch.ui.common.OverlaySurfaceUi
import com.arc.app.feature.friendmatch.ui.common.ParticipantRoleUi
import com.arc.app.feature.friendmatch.ui.common.SessionStatusUi
import com.arc.app.feature.friendmatch.ui.common.isValidGameCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.time.Instant
import com.arc.app.feature.friendmatch.ui.common.FriendMatchErrorCode as ErrorCodeUi

/**
 * What the session DTO does not say, remembered while the overlay service runs, because the window
 * and its UI are rebuilt every time the player visits Arc. It holds no secret.
 */
internal class OverlayProgress {
    private var codeSharedIn: GameSlot? = null
    private var inRoomIn: GameSlot? = null
    private var gamesOf: String? = null
    private var games: Map<Int, OverlayScore> = emptyMap()

    fun setCodeShared(slot: GameSlot, isShared: Boolean) {
        codeSharedIn = slot.takeIf { isShared }
    }

    fun setInRoom(slot: GameSlot) {
        inRoomIn = slot
    }

    fun isCodeShared(slot: GameSlot): Boolean = codeSharedIn == slot
    fun isInRoom(slot: GameSlot): Boolean = inRoomIn == slot

    fun confirmedGames(snapshot: SessionSnapshot, score: OverlayScore?): Map<Int, OverlayScore> {
        val session = snapshot.session
        if (gamesOf != session.sessionId) games = emptyMap()
        gamesOf = session.sessionId
        if (snapshot.attempt?.status == GameAttemptStatus.CONFIRMED && score != null) {
            games = games + (snapshot.attempt.gameNo to score)
        }
        return games
    }
}

/** One attempt at one game. A new attempt needs a new room and a new code. */
internal data class GameSlot(val sessionId: String, val gameNo: Int, val attemptNo: Int)

internal val SessionSnapshot.slot: GameSlot
    get() = GameSlot(session.sessionId, session.currentGameNo, attempt?.attemptNo ?: 1)

/** Lays a server snapshot under the local presentation state. Leaving a stage closes its drafts. */
internal fun OverlayUiState.withSession(
    shared: SharedSessionState,
    progress: OverlayProgress,
    nowMillis: Long,
): OverlayUiState {
    val isReconnecting = shared.connection == SessionConnection.RECONNECTING
    val connection = local.copy(
        isReconnecting = isReconnecting,
        isOffline = isReconnecting && shared.failure == SessionFailure.Network,
    )
    val snapshot = shared.snapshot ?: return copy(local = connection)
    val session = snapshot.session
    val attempt = snapshot.attempt
    val isHost = shared.role == ParticipantRole.HOST
    fun <T> mine(host: T, joiner: T): T = if (isHost) host else joiner
    fun <T> theirs(host: T, joiner: T): T = if (isHost) joiner else host

    val score = if (attempt?.hostScore != null && attempt.joinerScore != null) {
        OverlayScore(
            own = mine(attempt.hostScore, attempt.joinerScore),
            opponent = theirs(attempt.hostScore, attempt.joinerScore),
        )
    } else {
        null
    }
    val status = SessionStatusUi.valueOf(session.status.name)
    val isSameStage = status == server_status &&
        session.currentGameNo == match.gameNo &&
        snapshot.slot.attemptNo == match.attemptNo
    return copy(
        session_id = session.sessionId,
        server_status = status,
        role = shared.role?.let { ParticipantRoleUi.valueOf(it.name) },
        expires_at = shared.deadline?.let { Instant.fromEpochMilliseconds(it.expiresAtMs).toString() },
        error_code = if (isSameStage) error_code else null,
        // A new stage is news: an open panel stays open long enough to read it.
        last_interaction_millis = if (isSameStage) last_interaction_millis else nowMillis,
        end_session_confirmation = isSameStage && end_session_confirmation,
        match = OverlayMatchUi(
            opponentName = theirs(session.host, session.joiner).displayName,
            ownWins = mine(session.hostSeriesWins, session.joinerSeriesWins),
            opponentWins = theirs(session.hostSeriesWins, session.joinerSeriesWins),
            gameNo = session.currentGameNo,
            maxGames = session.maxGames,
            attemptNo = snapshot.slot.attemptNo,
            rules = session.rules,
            score = score,
            isOwnReport = attempt?.submittedBy != null && attempt.submittedBy == shared.selfId,
            isReady = when (session.status) {
                SessionStatus.NEXT_GAME_READY -> mine(session.hostNextReady, session.joinerNextReady)
                else -> mine(session.hostReady, session.joinerReady)
            },
            games = progress.confirmedGames(snapshot, score),
        ),
        local = (if (isSameStage) connection else OverlayLocalUi(
            isReconnecting = connection.isReconnecting,
            isOffline = connection.isOffline,
            pendingAction = connection.pendingAction,
        )).copy(
            isCodeShared = progress.isCodeShared(snapshot.slot),
            isInRoom = progress.isInRoom(snapshot.slot),
        ),
    )
}

/** The server's refusal in the terms of what the player just tried. */
internal fun noticeFor(action: OverlayAction, failure: SessionFailure): OverlayNotice = when (failure) {
    is SessionFailure.Rejected -> when (failure.code) {
        FriendMatchErrorCode.INVALID_CODE -> OverlayNotice.INVALID_CODE
        FriendMatchErrorCode.RATE_LIMITED -> OverlayNotice.RATE_LIMITED
        FriendMatchErrorCode.CODE_NOT_SHARED ->
            if (action == OverlayAction.START_GAME) OverlayNotice.CODE_MISSING else OverlayNotice.CODE_NOT_SHARED
        // `joiner_in_room` is not in the session DTO; this refusal is the only place it shows.
        FriendMatchErrorCode.INVALID_STATE ->
            if (action == OverlayAction.START_GAME) OverlayNotice.OPPONENT_NOT_IN_ROOM else OverlayNotice.MATCH_MOVED_ON
        FriendMatchErrorCode.INVALID_GAME -> OverlayNotice.MATCH_MOVED_ON
        else -> OverlayNotice.FAILED
    }
    SessionFailure.Network -> OverlayNotice.NO_CONNECTION
    SessionFailure.Unauthorized, SessionFailure.NotOpen, SessionFailure.Unknown -> OverlayNotice.FAILED
}

/**
 * Runs one overlay window: folds taps into [state] and sends the ones the server must decide.
 * Main thread only. It exists as long as its window does.
 *
 * It never stores the revealed code. That stays in [GameCodeVault], and the UI reads it from there.
 *
 * @param scope outlives the window, so a confirmed result still arrives when the player leaves for
 *   Arc right after the tap.
 */
internal class OverlayWidgetController(
    private val repository: FriendMatchSessionRepository,
    private val vault: GameCodeVault,
    private val controls: OverlayControls,
    private val progress: OverlayProgress,
    private val scope: CoroutineScope,
    private val nowMs: () -> Long,
) {
    var state by mutableStateOf(
        OverlayUiState(surface = OverlaySurfaceUi.BUBBLE, last_interaction_millis = nowMs()),
    )
        private set

    /** The host's unsent digits and password; [OverlaySecretMemory.code] stays empty here. */
    var secrets by mutableStateOf(OverlaySecretMemory())
        private set

    private var shared: SharedSessionState? = null
    private var isTyping = false

    fun onSession(next: SharedSessionState?) {
        shared = next ?: return
        val before = state.server_status to state.match.gameNo
        show(state.withSession(next, progress, nowMs()))
        if (before != state.server_status to state.match.gameNo) secrets = OverlaySecretMemory()
    }

    fun onAction(action: OverlayAction) {
        if (state.local.pendingAction != null && action !in ALWAYS_ALLOWED) return
        val entry = secrets
        var forServer: OverlayAction? = null
        val (next, memory) = reduceOverlay(
            state, secrets, action, GATED_BY_SERVICE, permissionGranted = true, activeSession = true, nowMs(),
        ) { forServer = it }
        secrets = memory
        show(next)
        if (action == OverlayAction.HIDE_IN_ARC || action == OverlayAction.STOP_SERVICE) controls.hide()
        forServer?.let { send(it, entry) }
    }

    fun onEdit(edit: OverlayEdit) {
        val slot = shared?.server?.slot
        if (edit is OverlayEdit.CodeShared && slot != null) progress.setCodeShared(slot, edit.isShared)
        val (next, memory) = reduceOverlayEdit(state, secrets, edit, nowMs())
        secrets = memory
        show(next)
    }

    /** Runs for every touch event, so it only writes when the idle timers would notice. */
    fun onInteraction() {
        val now = nowMs()
        if (now - state.last_interaction_millis >= 1_000L) state = state.copy(last_interaction_millis = now)
    }

    fun setTextInputActive(active: Boolean) {
        isTyping = active
        controls.setTextInputActive(active)
    }

    fun openGame() {
        val notice = when (controls.launchGame()) {
            GameLaunchResult.LAUNCHED -> null
            GameLaunchResult.NOT_INSTALLED -> OverlayNotice.GAME_NOT_INSTALLED
            GameLaunchResult.NOT_CONFIGURED, GameLaunchResult.FAILED -> OverlayNotice.GAME_NOT_OPENED
        }
        show(state.copy(local = state.local.copy(isMenuOpen = false, notice = notice)))
    }

    /** Call about once a second. Reading a code or typing one is not idling. */
    fun onTick() {
        val isBusy = isTyping || state.local.pendingAction != null ||
            vault.revealed.value != null || secrets.host_code_entry.isNotEmpty()
        if (!isBusy) show(autoCollapse(state, nowMs()))
    }

    fun onWindowGone() {
        secrets = OverlaySecretMemory()
    }

    /** The one place that changes the surface, so a folded or hidden panel can never keep a code. */
    private fun show(next: OverlayUiState) {
        val isOpen = next.surface == OverlaySurfaceUi.PANEL
        if (isOpen != (state.surface == OverlaySurfaceUi.PANEL)) controls.setExpanded(isOpen)
        state = next.copy(panel = if (isOpen) panelFor(next) else null)
        if (!isOpen) {
            secrets = OverlaySecretMemory()
            vault.clear()
        }
    }

    private fun send(action: OverlayAction, entry: OverlaySecretMemory) {
        val snapshot = shared?.server ?: return
        val id = snapshot.session.sessionId
        val gameNo = snapshot.session.currentGameNo
        val isHost = shared?.role == ParticipantRole.HOST
        fun perform(mutation: SessionAction, onSuccess: () -> Unit = {}) =
            launch(action, onSuccess) { repository.perform(id, mutation) }

        when (action) {
            OverlayAction.REVEAL_CODE -> launch(action) { repository.revealCode(id) }
            OverlayAction.SET_CODE -> {
                if (!isValidGameCode(entry.host_code_entry)) {
                    show(state.copy(local = state.local.copy(notice = OverlayNotice.INVALID_CODE)))
                    return
                }
                val password = entry.host_password_entry.ifEmpty { null }
                perform(SessionAction.SetGameCode(gameNo, entry.host_code_entry, password)) {
                    onEdit(OverlayEdit.CodeShared(isShared = true))
                }
            }
            OverlayAction.MARK_IN_ROOM -> perform(SessionAction.MarkInRoom) {
                progress.setInRoom(snapshot.slot)
                vault.clear()
                onSession(shared)
            }
            OverlayAction.START_GAME -> perform(SessionAction.StartGame(gameNo))
            OverlayAction.SUBMIT_RESULT -> {
                val (own, opponent) = state.local.draft
                perform(
                    SessionAction.SubmitResult(
                        gameNo = gameNo,
                        hostScore = if (isHost) own else opponent,
                        joinerScore = if (isHost) opponent else own,
                    ),
                )
            }
            OverlayAction.CONFIRM_RESULT -> perform(SessionAction.ConfirmResult(gameNo))
            OverlayAction.DISPUTE_RESULT -> perform(SessionAction.DisputeResult(gameNo, DISPUTE_REASON))
            OverlayAction.NEXT_GAME -> perform(
                if (snapshot.session.status == SessionStatus.READY_CHECK) {
                    SessionAction.SetReady(ready = true)
                } else {
                    SessionAction.StartNextGame
                },
            )
            // Whoever ended the match does not need to be told that it ended.
            OverlayAction.END_SESSION ->
                perform(if (isHost) SessionAction.Close else SessionAction.Leave, onSuccess = controls::hide)
            OverlayAction.RETRY -> repository.refresh(id)
            else -> Unit
        }
    }

    private fun launch(
        action: OverlayAction,
        onSuccess: () -> Unit = {},
        call: suspend () -> SessionResult<Unit>,
    ) {
        state = state.copy(
            error_code = null,
            local = state.local.copy(pendingAction = action, notice = null, retryAfterSeconds = null),
        )
        scope.launch {
            val result = try {
                call()
            } finally {
                state = state.copy(local = state.local.copy(pendingAction = null))
            }
            when (result) {
                is SessionResult.Success -> onSuccess()
                is SessionResult.Failure -> onFailure(action, result.failure)
            }
        }
    }

    private fun onFailure(action: OverlayAction, failure: SessionFailure) {
        val rejection = failure as? SessionFailure.Rejected
        val notice = noticeFor(action, failure)
        val slot = shared?.server?.slot
        // The host believed a code was out. Back to the field where it can be entered.
        if (notice == OverlayNotice.CODE_MISSING && slot != null) progress.setCodeShared(slot, isShared = false)
        show(
            state.copy(
                // Ending hides the panel at once; if it did not work, the player has to know.
                surface = if (action == OverlayAction.END_SESSION) OverlaySurfaceUi.PANEL else state.surface,
                error_code = rejection?.let { ErrorCodeUi.valueOf(it.code.name) },
                last_interaction_millis = nowMs(),
                local = state.local.copy(
                    disputeConfirmation = false,
                    isCodeShared = state.local.isCodeShared && notice != OverlayNotice.CODE_MISSING,
                    notice = notice,
                    retryAfterSeconds = rejection?.retryAfterSeconds,
                ),
            ),
        )
    }

    private companion object {
        /** `overlayGate()` has decided before this window exists, and closes it when that changes. */
        val GATED_BY_SERVICE = OverlayRemoteConfigSnapshot(overlayEnabled = true, killSwitch = false)

        val ALWAYS_ALLOWED = setOf(
            OverlayAction.EXPAND, OverlayAction.COLLAPSE, OverlayAction.COPY_CODE,
            OverlayAction.HIDE_IN_ARC, OverlayAction.STOP_SERVICE,
        )

        /** Data for the other player and the moderators, not UI text; the panel has no free-text field. */
        const val DISPUTE_REASON = "The reported score is wrong."
    }
}
