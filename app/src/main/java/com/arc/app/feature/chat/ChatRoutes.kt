package com.arc.app.feature.chat

/** Chat navigation (docs/04 §E; Phase 4 scope item 1). */
object ChatRoutes {
    /** Thread detail — bottom bar hides (not a top-level destination). */
    const val THREAD_PATTERN = "chat/{conversationId}"

    fun thread(conversationId: String): String = "chat/$conversationId"
}
