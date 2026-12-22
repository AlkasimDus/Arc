package com.arc.app.feature.chat.voice

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Result of the internal barrier only; it does not sign out or perform cleanup. */
internal enum class VoiceDrainResult { SAFE_TO_CLEAN, TIMEOUT, JOURNAL_FAILURE, STOP_FAILURE, INVALID_STATE }

/**
 * Ordered logout drain for a single admitted session. All voice admission must
 * go through its owner; the owner must serialize session transitions with this
 * barrier. This is not the public lifecycle coordinator and is not wired to auth.
 */
internal class VoiceLogoutBarrier(
    private val accountId: String,
    private val writers: VoiceWriterAdmission,
    private val media: VoiceMediaRegistry,
    private val markPending: suspend (String) -> Unit,
) {
    private val operation = Mutex()
    private var admissionClosed = false
    private var markerWritten = false
    private var invalidAdmissionState = false

    suspend fun closeAndDrain(timeoutMs: Long): VoiceDrainResult = operation.withLock {
        if (!admissionClosed) {
            // Both registries are closed before the first suspension. Even if an
            // invariant is violated, never attempt cleanup on that path.
            val writersClosed = writers.closeAdmission(accountId)
            val mediaClosed = media.closeAdmission(accountId)
            admissionClosed = true
            invalidAdmissionState = !writersClosed || !mediaClosed
        }
        if (!markerWritten) {
            try {
                // Once admission closes, finish attempting the durable marker even
                // if the caller is cancelled. A failed write still fails closed.
                withContext(NonCancellable) { markPending(accountId); markerWritten = true }
            } catch (_: Exception) {
                return@withLock VoiceDrainResult.JOURNAL_FAILURE
            }
        }
        // Honour cancellation only after the marker attempt; never begin cleanup.
        currentCoroutineContext().ensureActive()
        // A partially closed or externally closed session is not proof of ownership.
        // Never convert that failure into permission to clean on a later retry.
        if (invalidAdmissionState) return@withLock VoiceDrainResult.INVALID_STATE
        try {
            val drained = withTimeoutOrNull(timeoutMs) {
                writers.cancelAndDrain(accountId, timeoutMs) && media.stopAndDrain(accountId, timeoutMs)
            } == true
            if (drained) VoiceDrainResult.SAFE_TO_CLEAN else VoiceDrainResult.TIMEOUT
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            VoiceDrainResult.STOP_FAILURE
        }
    }
}
