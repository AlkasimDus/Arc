package com.arc.app.feature.friendmatch.overlay.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arc.app.feature.friendmatch.data.session.GameCodeVault
import com.arc.app.feature.friendmatch.data.session.ServerClock
import com.arc.app.feature.friendmatch.domain.session.RevealedCode
import com.arc.app.feature.friendmatch.domain.session.SharedSessionState
import com.arc.app.feature.friendmatch.service.OverlayControls
import com.arc.app.feature.friendmatch.ui.common.OverlaySurfaceUi
import com.arc.app.feature.friendmatch.ui.common.PrivateGameCodeUi
import com.arc.app.feature.friendmatch.ui.common.secondsUntilServerDeadline
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Connects the overlay UI to the running session. Lives exactly as long as the window. */
@Composable
internal fun OverlayWidgetHost(
    session: StateFlow<SharedSessionState?>,
    controls: OverlayControls,
    vault: GameCodeVault,
    clock: ServerClock,
    createController: () -> OverlayWidgetController,
) {
    val controller = remember(session) { createController().apply { onSession(session.value) } }
    LaunchedEffect(controller) { session.collect(controller::onSession) }
    DisposableEffect(controller) { onDispose(controller::onWindowGone) }

    val state = controller.state
    // Read where it is shown and copied nowhere: when the vault forgets the code, so does this.
    val code by vault.revealed.collectAsStateWithLifecycle()
    val revealedAt = remember(code) { code?.let { clock.elapsedMs() - it.elapsedBeforeShown } }

    var now by remember { mutableLongStateOf(clock.elapsedMs()) }
    val needsSeconds = state.surface == OverlaySurfaceUi.PANEL || overlayLook(state).showsCountdown
    LaunchedEffect(controller, needsSeconds) {
        // A bubble without a countdown sleeps: it may sit on top of the game for ten minutes.
        while (needsSeconds) {
            now = clock.elapsedMs()
            controller.onTick()
            delay(TICK_MILLIS)
        }
    }

    val context = LocalContext.current
    val windowInfo = LocalWindowInfo.current
    val scope = rememberCoroutineScope()
    val callbacks = remember(controller, context, windowInfo) {
        HostCallbacks(controller, controls, context, windowInfo, scope)
    }
    OverlayWidgetContent(
        state = state.copy(is_code_revealed = code != null),
        callbacks = callbacks,
        // A code can arrive between two ticks, and must not look older than it is.
        nowMillis = maxOf(now, revealedAt ?: 0L),
        secrets = controller.secrets.copy(
            code = code?.let { PrivateGameCodeUi(gameNo = it.gameNo, code = it.code, password = it.password) },
            revealed_at_millis = revealedAt,
        ),
        secondsLeft = secondsUntilServerDeadline(state.expires_at, clock.nowMs()),
    )
}

/** The server may grant less than 30 s; then the countdown starts lower instead of ending early. */
private val RevealedCode.elapsedBeforeShown: Long
    get() = OverlayRevealAutoHideMillis - visibleForMs.coerceIn(0L, OverlayRevealAutoHideMillis)

private const val TICK_MILLIS = 1_000L
private const val FOCUS_TIMEOUT_MILLIS = 1_000L

private class HostCallbacks(
    private val controller: OverlayWidgetController,
    private val controls: OverlayControls,
    private val context: Context,
    private val windowInfo: WindowInfo,
    private val scope: CoroutineScope,
) : OverlayWidgetCallbacks {

    private val clipboard = context.getSystemService(ClipboardManager::class.java)

    override fun onAction(action: OverlayAction) = controller.onAction(action)
    override fun onEdit(edit: OverlayEdit) = controller.onEdit(edit)
    override fun onTextInputActive(active: Boolean) = controller.setTextInputActive(active)
    override fun onOpenGame() = controller.openGame()
    override fun onDragStart() = controls.startDrag()
    override fun onInteraction() = controller.onInteraction()

    /** The service hides the window once Arc is in front, and stops if the match is over. */
    override fun onBackToArc() = controls.openArc()

    override fun onCopy(text: String) {
        val clip = ClipData.newPlainText("", text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Keeps the digits out of the clipboard preview that Android shows on every copy.
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        // Some vendors throw when the clipboard is full or locked; the code is still on screen.
        runCatching { clipboard.setPrimaryClip(clip) }
    }

    /** Android only lets the focused window read the clipboard, so this one takes the focus briefly. */
    override fun onPasteCode() {
        val hadFocus = windowInfo.isWindowFocused
        scope.launch {
            controller.setTextInputActive(true)
            withTimeoutOrNull(FOCUS_TIMEOUT_MILLIS) { snapshotFlow { windowInfo.isWindowFocused }.first { it } }
            val text = runCatching {
                clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
            }.getOrNull()
            if (!hadFocus) controller.setTextInputActive(false)
            controller.onEdit(OverlayEdit.PastedCode(text.orEmpty()))
        }
    }
}
