package com.arc.app.feature.chat.voice

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/** Device adapter for a single player; completion/error callbacks must be delivered on the caller thread. */
interface AudioPlayerEngine {
    var onInterruption: (() -> Unit)?
    fun play(file: File, onComplete: () -> Unit, onError: () -> Unit)
    fun stop()
    fun pause()
    fun resume()
    fun seekTo(positionMs: Int)
    fun release()
}

sealed interface PlaybackState {
    data object Idle : PlaybackState
    data class Playing(val messageId: String) : PlaybackState
    data class Paused(val messageId: String) : PlaybackState
    data class Failed(val messageId: String) : PlaybackState
}

/** No network or repository assumptions: accepts only a file already made available locally. */
class AudioPlaybackController(private val engine: AudioPlayerEngine) {
    private val mutableState = MutableStateFlow<PlaybackState>(PlaybackState.Idle)
    val stateFlow: StateFlow<PlaybackState> = mutableState.asStateFlow()
    var state: PlaybackState
        get() = mutableState.value
        private set(value) { mutableState.value = value }

    private var generation = 0L

    init { engine.onInterruption = ::onInterruption }

    fun isCurrentToken(token: Long): Boolean = generation == token

    fun play(messageId: String, file: File, onEnded: (String) -> Unit = {}): Long {
        val token = ++generation
        try {
            engine.stop()
            state = PlaybackState.Playing(messageId)
            engine.play(file,
                onComplete = {
                    if (generation == token) {
                        state = PlaybackState.Idle
                        onEnded(messageId)
                    }
                },
                onError = {
                    if (generation == token) {
                        state = PlaybackState.Failed(messageId)
                        onEnded(messageId)
                    }
                },
            )
        } catch (_: Exception) {
            if (generation == token) state = PlaybackState.Failed(messageId)
        }
        return token
    }

    fun pause() {
        val current = state as? PlaybackState.Playing ?: return
        try {
            engine.pause()
            state = PlaybackState.Paused(current.messageId)
        } catch (_: Exception) {
            state = PlaybackState.Failed(current.messageId)
        }
    }

    fun resume() {
        val current = state as? PlaybackState.Paused ?: return
        try {
            engine.resume()
            state = PlaybackState.Playing(current.messageId)
        } catch (_: Exception) {
            state = PlaybackState.Failed(current.messageId)
        }
    }

    /** Called by the platform adapter on transient focus loss or noisy output. */
    fun onInterruption() = pause()

    fun seekTo(positionMs: Int) {
        val id = when (val current = state) {
            is PlaybackState.Playing -> current.messageId
            is PlaybackState.Paused -> current.messageId
            else -> return
        }
        try { engine.seekTo(positionMs.coerceAtLeast(0)) }
        catch (_: Exception) { state = PlaybackState.Failed(id) }
    }

    /** Stop resources while retaining the app-scoped engine for the next message. */
    fun stop(expectedToken: Long? = null) {
        if (expectedToken != null && expectedToken != generation) return
        generation++
        try { engine.stop() } finally { state = PlaybackState.Idle }
    }

    fun release() {
        stop()
        try { engine.onInterruption = null; engine.release() } finally { state = PlaybackState.Idle }
    }
}
