package com.arc.app.feature.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import com.arc.app.core.domain.ScreenEvent
import com.arc.app.feature.chat.voice.rememberMicrophonePermissionRequest

/**
 * SCR-17 — chat thread (docs/04 §E): wired to [ChatThreadViewModel].
 * `Back` and the post-block exit are handled here (pop), everything else
 * flows through the VM; send failures surface via snackbar + failed bubble.
 */
@Composable
fun ChatThreadScreen(
    conversationId: String,
    onBack: () -> Unit,
) {
    val viewModel: ChatThreadViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val requestMicrophoneAndStart = rememberMicrophonePermissionRequest {
        viewModel.onIntent(ChatThreadIntent.StartRecording)
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is ScreenEvent.Navigate -> onBack()
                is ScreenEvent.ShowMessage -> snackbarHostState.showSnackbar(event.text)
            }
        }
    }
    // Block succeeded → thread exits (docs/04 SCR-17).
    LaunchedEffect(state.exitThread) {
        if (state.exitThread) onBack()
    }
    // Step 6: resume → kick the socket check + backfill missed rows now
    // (docs/09 §5) instead of waiting for the reconnect supervisor.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.onResumed()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box {
        ChatThreadContent(
            state = state,
            onIntent = { intent ->
                when (intent) {
                    ChatThreadIntent.Back -> onBack()
                    ChatThreadIntent.StartRecording -> requestMicrophoneAndStart()
                    else -> viewModel.onIntent(intent)
                }
            },
            onLoadOlder = { viewModel.onIntent(ChatThreadIntent.LoadOlder) },
        )
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}
