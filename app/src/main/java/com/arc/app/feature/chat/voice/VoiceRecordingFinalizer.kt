package com.arc.app.feature.chat.voice

import com.arc.app.feature.chat.domain.RecordedVoiceDraft

/** Result of the local C2→C3 boundary; queue acceptance is not insertion proof. */
sealed interface VoiceDraftFinalizationResult {
    data object Offered : VoiceDraftFinalizationResult
    data object PendingHandoff : VoiceDraftFinalizationResult
}

/** Persists immutable draft metadata before invoking the branch-local C3 seam exactly once. */
class VoiceRecordingFinalizer(
    private val drafts: VoiceDraftRepository,
    private val handoff: VoiceDraftHandoff,
) {
    suspend fun finalize(draft: VoiceDraftMetadata): VoiceDraftFinalizationResult {
        val finalized = draft.copy(phase = VoiceDraftPhase.FINALIZED)
        drafts.save(finalized)
        val enqueuePending = finalized.copy(phase = VoiceDraftPhase.ENQUEUE_PENDING)
        drafts.save(enqueuePending)
        val queueDraft = RecordedVoiceDraft(
            conversationId = enqueuePending.conversationId,
            messageId = enqueuePending.messageId,
            localFile = enqueuePending.localPath,
            durationMs = enqueuePending.durationMs,
            startedAtMs = enqueuePending.startedAtMs,
            peaks = enqueuePending.peaks,
        )
        return if (handoff.offer(queueDraft)) {
            VoiceDraftFinalizationResult.Offered
        } else {
            VoiceDraftFinalizationResult.PendingHandoff
        }
    }
}
