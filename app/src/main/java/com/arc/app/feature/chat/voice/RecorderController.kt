package com.arc.app.feature.chat.voice

import java.io.File

/** Local capture result only; this is not a message or a send-domain model. */
data class CapturedRecording(val file: File, val durationMs: Long)

/** Implementations own the file while recording and remove it on cancellation. */
interface VoiceRecorderEngine {
    fun start(file: File, onLimit: () -> Unit)
    fun stop(): CapturedRecording
    fun cancel()
    fun amplitude(): Int
}

sealed interface RecorderState {
    data object Idle : RecorderState
    data object AwaitingPermission : RecorderState
    data object PermissionDenied : RecorderState
    data class Recording(val locked: Boolean = false) : RecorderState
    data class Draft(val recording: CapturedRecording) : RecorderState
    data class Failed(val reason: String) : RecorderState
}

/** Independent capture state machine. Calls must be serialized on the UI thread. */
class RecorderController(private val engine: VoiceRecorderEngine) {
    var state: RecorderState = RecorderState.Idle
        private set

    // Each callback belongs to one capture, not to whatever capture is active later.
    private var captureToken: Any? = null

    fun requestRecording() {
        if (state == RecorderState.Idle || state is RecorderState.PermissionDenied) {
            state = RecorderState.AwaitingPermission
        }
    }

    fun permissionResult(granted: Boolean, file: File) {
        if (state != RecorderState.AwaitingPermission) return
        if (!granted) {
            state = RecorderState.PermissionDenied
            return
        }
        try {
            // Set state first: a synchronous fake can invoke the limit callback in start().
            val token = Any()
            captureToken = token
            state = RecorderState.Recording()
            engine.start(file) { if (captureToken === token) stop() }
        } catch (_: Exception) {
            captureToken = null
            runCatching { engine.cancel() }
            state = RecorderState.Failed("Could not start recording")
        }
    }

    fun lock() {
        if (state is RecorderState.Recording) state = RecorderState.Recording(locked = true)
    }

    fun stop() {
        if (state !is RecorderState.Recording) return
        // Prevent duplicate and stale callbacks from stopping a later capture.
        captureToken = null
        state = RecorderState.Idle
        try {
            val result = engine.stop()
            if (result.durationMs < 1_000 || result.durationMs > 60_000) {
                result.file.delete()
            } else {
                state = RecorderState.Draft(result)
            }
        } catch (_: Exception) {
            runCatching { engine.cancel() }
            state = RecorderState.Failed("Could not finish recording")
        }
    }

    /** Transfer a finalized file to VoiceDraftStore without deleting it. */
    fun takeDraft(): CapturedRecording? {
        val current = state as? RecorderState.Draft ?: return null
        state = RecorderState.Idle
        return current.recording
    }

    fun cancel() {
        captureToken = null
        when (val current = state) {
            is RecorderState.Recording -> runCatching { engine.cancel() }
            is RecorderState.Draft -> current.recording.file.delete()
            else -> Unit
        }
        state = RecorderState.Idle
    }
}
