package com.arc.app.feature.friendmatch.service

import androidx.annotation.StringRes
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arc.app.R
import com.arc.app.feature.friendmatch.domain.session.ParticipantRole
import com.arc.app.feature.friendmatch.domain.session.SharedSessionState
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.StateFlow

/** ARC-32 replaces this binding with the full bubble/panel UI. */
@Module
@InstallIn(SingletonComponent::class)
object OverlayContentModule {
    @Provides
    fun provideOverlayContent(): OverlayContent =
        OverlayContent { state, controls -> DefaultOverlayContent(state, controls) }
}

/** The least that makes the window useful on its own: the opponent, the game, the way back. No code. */
@Composable
internal fun DefaultOverlayContent(state: StateFlow<SharedSessionState?>, controls: OverlayControls) {
    val current by state.collectAsStateWithLifecycle()
    var problem by remember { mutableStateOf<Int?>(null) }
    val session = current?.server?.session ?: return
    val opponent = if (current?.role == ParticipantRole.HOST) session.joiner else session.host
    Surface(
        shape = RoundedCornerShape(16.dp),
        shadowElevation = 4.dp,
        modifier = Modifier.pointerInput(controls) {
            detectDragGestures(onDragStart = { controls.startDrag() }) { change, _ -> change.consume() }
        },
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                text = stringResource(R.string.fm_overlay_match_against, opponent.displayName),
                style = MaterialTheme.typography.titleMedium,
            )
            TextButton(onClick = { problem = controls.launchGame().message() }) {
                Text(stringResource(R.string.fm_overlay_open_game))
            }
            problem?.let { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium) }
            TextButton(onClick = controls::openArc) { Text(stringResource(R.string.fm_overlay_open_arc)) }
            TextButton(onClick = controls::hide) { Text(stringResource(R.string.fm_overlay_hide)) }
        }
    }
}

@StringRes
private fun GameLaunchResult.message(): Int? = when (this) {
    GameLaunchResult.LAUNCHED -> null
    GameLaunchResult.NOT_INSTALLED -> R.string.fm_overlay_game_not_installed
    GameLaunchResult.NOT_CONFIGURED, GameLaunchResult.FAILED -> R.string.fm_overlay_game_failed
}
