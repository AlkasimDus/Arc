package com.arc.app.feature.chat.voice

import com.arc.app.feature.chat.domain.RecordedVoiceDraft

/**
 * Queue-acceptance boundary between the C2 persisted draft and the C3 send
 * queue. `true` means accepted by the local queue only, never uploaded or sent.
 */
fun interface VoiceDraftHandoff {
    suspend fun offer(draft: RecordedVoiceDraft): Boolean
}
