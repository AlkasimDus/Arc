package com.arc.app.feature.chat.voice

import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Internal writer-barrier primitive. A writer can only be admitted through
 * [withWriter], which creates a dedicated child scope; callers cannot register a
 * long-lived ViewModel or logout job. The lifecycle owner must persist its
 * cleanup marker after [closeAdmission] and before calling [cancelAndDrain].
 * This primitive does not manage the journal, media handles, or cleanup.
 */
internal class VoiceWriterAdmission {
    private val lock = Any()
    private var account: String? = null
    private var admissionOpen = false
    private var drained = false
    private val workers = mutableSetOf<Job>()

    fun open(accountId: String): Boolean = synchronized(lock) {
        if (accountId.isBlank() || account != null || admissionOpen || workers.isNotEmpty()) return@synchronized false
        account = accountId
        admissionOpen = true
        true
    }

    /** Atomically reject future writers; does not cancel existing writers. */
    fun closeAdmission(accountId: String): Boolean = synchronized(lock) {
        if (account != accountId || !admissionOpen) return@synchronized false
        admissionOpen = false
        drained = false
        true
    }

    /** Null means admission was closed; exceptions and cancellation propagate. */
    suspend fun <T : Any> withWriter(accountId: String, block: suspend () -> T): T? = coroutineScope {
        val worker = checkNotNull(currentCoroutineContext()[Job])
        val admitted = synchronized(lock) {
            if (!admissionOpen || account != accountId || !worker.isActive) false
            else workers.add(worker)
        }
        if (!admitted) return@coroutineScope null
        // The child scope may still have children after block returns. Keep it
        // registered until the entire job, including its children, completes.
        worker.invokeOnCompletion { synchronized(lock) { workers.remove(worker) } }
        block()
    }

    /** Only call after the durable pending-cleanup marker has been written. */
    suspend fun cancelAndDrain(accountId: String, timeoutMs: Long): Boolean {
        val snapshot = synchronized(lock) {
            if (account != accountId || admissionOpen) return false
            workers.toList()
        }
        snapshot.forEach { it.cancel("Voice session is closing") }
        val completed = withTimeoutOrNull(timeoutMs) {
            snapshot.joinAll()
            true
        } == true
        if (completed) synchronized(lock) {
            // Completion handlers and joiners may run in either order.
            workers.removeAll { it.isCompleted }
            if (account == accountId && !admissionOpen && workers.isEmpty()) drained = true
        }
        return completed
    }

    /** Called by the lifecycle owner only after verified cleanup and marker removal. */
    fun cleanupCompleted(accountId: String): Boolean = synchronized(lock) {
        workers.removeAll { it.isCompleted }
        if (account != accountId || admissionOpen || !drained || workers.isNotEmpty()) return@synchronized false
        account = null
        drained = false
        true
    }
}
