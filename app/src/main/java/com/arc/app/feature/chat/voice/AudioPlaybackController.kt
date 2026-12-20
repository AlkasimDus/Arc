package com.arc.app.feature.chat.voice

import java.io.File

/** Device adapter for a single player; completion/error callbacks must be delivered on the caller thread. */
interface AudioPlayerEngine {
    var onInterruption: (() -> Unit)?
    fun play(file: File, onComplete: () -> Unit, onError: () -> Unit)
    fun stop()
    fun pause()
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
    var state: PlaybackState = PlaybackState.Idle
        private set
    private var generation = 0L

    init { engine.onInterruption = ::onInterruption }

    fun play(messageId: String, file: File) {
        val token = ++generation
        try {
            engine.stop()
            state = PlaybackState.Playing(messageId)
            engine.play(file,
                onComplete = { if (generation == token) state = PlaybackState.Idle },
                onError = { if (generation == token) state = PlaybackState.Failed(messageId) },
            )
        } catch (_: Exception) {
            if (generation == token) state = PlaybackState.Failed(messageId)
        }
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

    fun release() {
        generation++
        try { engine.onInterruption = null; engine.release() } finally { state = PlaybackState.Idle }
    }
}
