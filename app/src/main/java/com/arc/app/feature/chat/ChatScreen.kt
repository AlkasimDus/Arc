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

/**
 * SCR-16 — Chat inbox tab (docs/04 §E): real list wired to
 * [ChatInboxViewModel]; rows navigate to `chat/{conversationId}`.
 * Refresh on every (re)entry keeps the unread badge accurate (docs/09 §6).
 */
@Composable
fun ChatScreen(onNavigate: (String) -> Unit) {
    val viewModel: ChatInboxViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is ScreenEvent.Navigate -> onNavigate(event.route)
                is ScreenEvent.ShowMessage -> snackbarHostState.showSnackbar(event.text)
            }
        }
    }
    // Step 6: refresh on (re)entry AND on app background→foreground
    // (docs/09 §5a) — one hook covers both; skipped while initial load runs.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.onResumed()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box {
        ChatInboxContent(
            state = state,
            onIntent = viewModel::onIntent,
        )
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}
