package com.arc.app.feature.friendmatch.overlay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arc.app.feature.friendmatch.domain.session.MatchRules
import com.arc.app.feature.friendmatch.ui.common.OverlaySurfaceUi
import com.arc.app.feature.friendmatch.ui.common.ParticipantRoleUi
import com.arc.app.feature.friendmatch.ui.common.PrivateGameCodeUi
import com.arc.app.feature.friendmatch.ui.common.SessionStatusUi

/**
 * One entry per state of ui.md §6, with made-up players and the code `0000 0000` only. The previews
 * below show them, and `OverlayWidgetContentTest` renders every one of them.
 */
internal enum class OverlaySample(
    val state: OverlayUiState,
    val secrets: OverlaySecretMemory = OverlaySecretMemory(),
    val secondsLeft: Long? = null,
) {
    BUBBLE_WAITING(sample(SessionStatusUi.CODE_EXCHANGE, isPanel = false, local = OverlayLocalUi(isInRoom = true))),
    BUBBLE_CODE_READY(sample(SessionStatusUi.CODE_EXCHANGE, isPanel = false)),
    BUBBLE_ENTER_CODE(sample(SessionStatusUi.CODE_EXCHANGE, ParticipantRoleUi.HOST, isPanel = false)),
    BUBBLE_LIVE(sample(SessionStatusUi.IN_GAME, isPanel = false)),
    BUBBLE_CONFIRM(sample(SessionStatusUi.RESULT_PENDING, isPanel = false), secondsLeft = 281),
    BUBBLE_SERIES_DONE(sample(SessionStatusUi.COMPLETED, isPanel = false)),

    READY_CHECK(sample(SessionStatusUi.READY_CHECK), secondsLeft = 54),
    READY_CHECK_AFTER_VOID(sample(SessionStatusUi.READY_CHECK, match = sampleMatch.copy(attemptNo = 2)), secondsLeft = 54),

    HOST_CODE_EMPTY(sample(SessionStatusUi.CODE_EXCHANGE, ParticipantRoleUi.HOST), secondsLeft = 840),
    HOST_CODE_ENTERED(
        sample(SessionStatusUi.CODE_EXCHANGE, ParticipantRoleUi.HOST),
        OverlaySecretMemory(host_code_entry = SAMPLE_CODE),
        secondsLeft = 780,
    ),
    HOST_CODE_REJECTED(
        sample(
            SessionStatusUi.CODE_EXCHANGE,
            ParticipantRoleUi.HOST,
            local = OverlayLocalUi(notice = OverlayNotice.INVALID_CODE),
        ),
        OverlaySecretMemory(host_code_entry = "0000"),
        secondsLeft = 780,
    ),
    HOST_START_GAME(
        sample(SessionStatusUi.CODE_EXCHANGE, ParticipantRoleUi.HOST, local = OverlayLocalUi(isCodeShared = true)),
        secondsLeft = 600,
    ),

    JOINER_CODE_HIDDEN(sample(SessionStatusUi.CODE_EXCHANGE), secondsLeft = 600),
    JOINER_CODE_REVEALED(
        sample(SessionStatusUi.CODE_EXCHANGE).copy(is_code_revealed = true),
        OverlaySecretMemory(code = PrivateGameCodeUi(gameNo = 2, code = SAMPLE_CODE), revealed_at_millis = SAMPLE_NOW),
        secondsLeft = 600,
    ),
    JOINER_CODE_LAST_SECONDS(
        sample(SessionStatusUi.CODE_EXCHANGE).copy(is_code_revealed = true),
        OverlaySecretMemory(
            code = PrivateGameCodeUi(gameNo = 2, code = SAMPLE_CODE, password = "0000"),
            revealed_at_millis = SAMPLE_NOW - 23_000L,
        ),
        secondsLeft = 577,
    ),
    JOINER_CODE_NOT_SHARED(
        sample(SessionStatusUi.CODE_EXCHANGE, local = OverlayLocalUi(notice = OverlayNotice.CODE_NOT_SHARED)),
        secondsLeft = 600,
    ),
    JOINER_IN_ROOM(sample(SessionStatusUi.CODE_EXCHANGE, local = OverlayLocalUi(isInRoom = true)), secondsLeft = 420),

    PLAYING(sample(SessionStatusUi.IN_GAME)),
    RESULT_ENTRY(
        sample(
            SessionStatusUi.IN_GAME,
            local = OverlayLocalUi(isResultEntryOpen = true, draft = OverlayScore(own = 3, opponent = 2)),
        ),
    ),
    RESULT_REPORTED(
        sample(SessionStatusUi.RESULT_PENDING, match = sampleMatch.copy(isOwnReport = true)),
        secondsLeft = 281,
    ),
    RESULT_CONFIRM(sample(SessionStatusUi.RESULT_PENDING), secondsLeft = 281),
    DISPUTE_CONFIRMATION(
        sample(SessionStatusUi.RESULT_PENDING, local = OverlayLocalUi(disputeConfirmation = true)),
        secondsLeft = 281,
    ),
    DISPUTED(sample(SessionStatusUi.DISPUTED)),

    BETWEEN_GAMES_HOST(sample(SessionStatusUi.NEXT_GAME_READY, ParticipantRoleUi.HOST), secondsLeft = 290),
    BETWEEN_GAMES_WAITING(
        sample(SessionStatusUi.NEXT_GAME_READY, match = sampleMatch.copy(isReady = true)),
        secondsLeft = 290,
    ),

    SERIES_WON(sample(SessionStatusUi.COMPLETED, match = sampleMatch.copy(ownWins = 2))),
    SERIES_DRAWN(sample(SessionStatusUi.COMPLETED)),
    SERIES_LOST(
        sample(
            SessionStatusUi.COMPLETED,
            match = sampleMatch.copy(
                opponentWins = 2,
                games = sampleMatch.games + (3 to OverlayScore(own = 1, opponent = 4)),
            ),
        ),
    ),

    MENU(sample(SessionStatusUi.IN_GAME, local = OverlayLocalUi(isMenuOpen = true))),
    END_CONFIRMATION(sample(SessionStatusUi.IN_GAME).copy(end_session_confirmation = true)),
    CLOSED(sample(SessionStatusUi.CANCELED)),
    EXPIRED(sample(SessionStatusUi.EXPIRED)),
    ERROR_RATE_LIMITED(
        sample(
            SessionStatusUi.CODE_EXCHANGE,
            local = OverlayLocalUi(notice = OverlayNotice.RATE_LIMITED, retryAfterSeconds = 40),
        ),
        secondsLeft = 600,
    ),
    OFFLINE(
        sample(
            SessionStatusUi.RESULT_PENDING,
            local = OverlayLocalUi(isReconnecting = true, isOffline = true, notice = OverlayNotice.NO_CONNECTION),
        ),
        secondsLeft = 120,
    ),
}

private const val SAMPLE_CODE = "00000000"
internal const val SAMPLE_NOW = 60_000L

private val sampleMatch = OverlayMatchUi(
    opponentName = "Kenji T.",
    ownWins = 1,
    opponentWins = 1,
    gameNo = 2,
    maxGames = 3,
    rules = MatchRules(matchLengthMinutes = 6, extraTime = true, penalties = true, maxSubstitutions = 3),
    score = OverlayScore(own = 1, opponent = 2),
    games = mapOf(1 to OverlayScore(own = 3, opponent = 2), 2 to OverlayScore(own = 1, opponent = 2)),
)

private fun sample(
    status: SessionStatusUi,
    role: ParticipantRoleUi = ParticipantRoleUi.JOINER,
    isPanel: Boolean = true,
    match: OverlayMatchUi = sampleMatch,
    local: OverlayLocalUi = OverlayLocalUi(),
): OverlayUiState {
    val state = OverlayUiState(
        surface = if (isPanel) OverlaySurfaceUi.PANEL else OverlaySurfaceUi.BUBBLE,
        session_id = "preview",
        server_status = status,
        role = role,
        last_interaction_millis = SAMPLE_NOW,
        match = match,
        local = local,
    )
    return state.copy(panel = if (isPanel) panelFor(state) else null)
}

@Composable
internal fun OverlaySampleContent(sample: OverlaySample, callbacks: OverlayWidgetCallbacks = NoCallbacks) =
    OverlayWidgetContent(
        state = sample.state,
        callbacks = callbacks,
        nowMillis = SAMPLE_NOW,
        secrets = sample.secrets,
        secondsLeft = sample.secondsLeft,
    )

private object NoCallbacks : OverlayWidgetCallbacks

/** Something green behind it, because that is what will be there. */
@Composable
private fun OnPitch(sample: OverlaySample) = OverlayTheme {
    Box(Modifier.background(Color(0xFF1E6B3A)).padding(16.dp)) { OverlaySampleContent(sample) }
}

/** The panel at its full width on a common phone. */
@Preview(widthDp = PANEL_WIDTH, heightDp = PANEL_HEIGHT)
private annotation class PanelPreview

/** 200 %, the largest text Android offers: groups stack and the middle scrolls. */
@Preview(widthDp = PANEL_WIDTH, heightDp = PANEL_HEIGHT, fontScale = 2f)
private annotation class LargeTextPreview

/** The height that is left when eFootball holds the phone in landscape. */
@Preview(widthDp = PANEL_WIDTH, heightDp = 248)
private annotation class LandscapePreview

/** Everything mirrors except the digits of a code. */
@Preview(widthDp = PANEL_WIDTH, heightDp = PANEL_HEIGHT, locale = "ar")
private annotation class RtlPreview

private const val PANEL_WIDTH = 360
private const val PANEL_HEIGHT = 600

@Preview @Composable private fun BubbleWaiting() = OnPitch(OverlaySample.BUBBLE_WAITING)

@Preview @Composable private fun BubbleCodeReady() = OnPitch(OverlaySample.BUBBLE_CODE_READY)

@Preview @Composable private fun BubbleEnterCode() = OnPitch(OverlaySample.BUBBLE_ENTER_CODE)

@Preview @Composable private fun BubbleLive() = OnPitch(OverlaySample.BUBBLE_LIVE)

@Preview @Composable private fun BubbleConfirm() = OnPitch(OverlaySample.BUBBLE_CONFIRM)

@Preview @Composable private fun BubbleSeriesDone() = OnPitch(OverlaySample.BUBBLE_SERIES_DONE)

@PanelPreview @Composable private fun ReadyCheck() = OnPitch(OverlaySample.READY_CHECK)

@PanelPreview @Composable private fun ReadyCheckAfterVoid() = OnPitch(OverlaySample.READY_CHECK_AFTER_VOID)

@PanelPreview @Composable private fun HostCodeEmpty() = OnPitch(OverlaySample.HOST_CODE_EMPTY)

@PanelPreview @LandscapePreview @Composable
private fun HostCodeEntered() = OnPitch(OverlaySample.HOST_CODE_ENTERED)

@PanelPreview @Composable private fun HostCodeRejected() = OnPitch(OverlaySample.HOST_CODE_REJECTED)

@PanelPreview @Composable private fun HostStart() = OnPitch(OverlaySample.HOST_START_GAME)

@PanelPreview @Composable private fun JoinerCodeHidden() = OnPitch(OverlaySample.JOINER_CODE_HIDDEN)

@PanelPreview @LandscapePreview @RtlPreview @Composable
private fun JoinerCodeRevealed() = OnPitch(OverlaySample.JOINER_CODE_REVEALED)

@PanelPreview @Composable private fun JoinerCodeLastSeconds() = OnPitch(OverlaySample.JOINER_CODE_LAST_SECONDS)

@PanelPreview @Composable private fun JoinerCodeNotShared() = OnPitch(OverlaySample.JOINER_CODE_NOT_SHARED)

@PanelPreview @Composable private fun JoinerWaitingForStart() = OnPitch(OverlaySample.JOINER_IN_ROOM)

@PanelPreview @Composable private fun Playing() = OnPitch(OverlaySample.PLAYING)

@PanelPreview @LandscapePreview @RtlPreview @Composable
private fun ResultEntry() = OnPitch(OverlaySample.RESULT_ENTRY)

@PanelPreview @Composable private fun ResultReported() = OnPitch(OverlaySample.RESULT_REPORTED)

@PanelPreview @Composable private fun ResultConfirm() = OnPitch(OverlaySample.RESULT_CONFIRM)

@PanelPreview @Composable private fun DisputeConfirmation() = OnPitch(OverlaySample.DISPUTE_CONFIRMATION)

@PanelPreview @Composable private fun Disputed() = OnPitch(OverlaySample.DISPUTED)

@PanelPreview @Composable private fun BetweenGamesHost() = OnPitch(OverlaySample.BETWEEN_GAMES_HOST)

@PanelPreview @Composable private fun BetweenGamesWaiting() = OnPitch(OverlaySample.BETWEEN_GAMES_WAITING)

@PanelPreview @Composable private fun SeriesWon() = OnPitch(OverlaySample.SERIES_WON)

@PanelPreview @Composable private fun SeriesDrawn() = OnPitch(OverlaySample.SERIES_DRAWN)

@PanelPreview @Composable private fun SeriesLost() = OnPitch(OverlaySample.SERIES_LOST)

@PanelPreview @Composable private fun PanelMenu() = OnPitch(OverlaySample.MENU)

@PanelPreview @Composable private fun EndConfirmation() = OnPitch(OverlaySample.END_CONFIRMATION)

@PanelPreview @Composable private fun Closed() = OnPitch(OverlaySample.CLOSED)

@PanelPreview @Composable private fun Expired() = OnPitch(OverlaySample.EXPIRED)

@PanelPreview @Composable private fun RateLimited() = OnPitch(OverlaySample.ERROR_RATE_LIMITED)

@PanelPreview @Composable private fun Offline() = OnPitch(OverlaySample.OFFLINE)

@LargeTextPreview @Composable private fun LargeTextHostCode() = OnPitch(OverlaySample.HOST_CODE_ENTERED)

@LargeTextPreview @Composable private fun LargeTextJoinerCode() = OnPitch(OverlaySample.JOINER_CODE_REVEALED)

@LargeTextPreview @Composable private fun LargeTextResultEntry() = OnPitch(OverlaySample.RESULT_ENTRY)

@LargeTextPreview @Composable private fun LargeTextBetweenGames() = OnPitch(OverlaySample.BETWEEN_GAMES_HOST)
