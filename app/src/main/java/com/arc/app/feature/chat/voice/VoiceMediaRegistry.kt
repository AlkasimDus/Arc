package com.arc.app.feature.chat.voice

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** Owns platform media and releases its resources and any playback lease before returning. */
interface VoiceMediaHandle {
    suspend fun stopAndJoin()
}

/**
 * Coordinator-internal admission for recorder/player handles. This class does
 * not write a logout marker or clean files. A lifecycle owner must close media
 * admission, persist the marker, then invoke stopAndDrain; only after writers
 * and media are both drained may it perform cleanup and clear the marker.
 */
internal class VoiceMediaRegistry {
    private val lock = Any()
    private val drainLock = Mutex()
    private var account: String? = null
    private var accepting = false
    private var drained = false
    private val handles = mutableSetOf<VoiceMediaHandle>()

    fun open(accountId: String): Boolean = synchronized(lock) {
        if (accountId.isBlank() || account != null || handles.isNotEmpty()) return@synchronized false
        account = accountId
        accepting = true
        true
    }

    fun register(accountId: String, handle: VoiceMediaHandle): Boolean = synchronized(lock) {
        if (!accepting || account != accountId) return@synchronized false
        handles.add(handle)
    }

    /**
     * The caller must have stopped and joined the handle before unregistering.
     * Once closure starts, only a successful barrier stop may remove it: an
     * unregister racing an interrupted stop must not make a retry look drained.
     */
    fun unregister(handle: VoiceMediaHandle) = synchronized(lock) {
        if (accepting) handles.remove(handle)
        Unit
    }

    fun closeAdmission(accountId: String): Boolean = synchronized(lock) {
        if (!accepting || account != accountId) return@synchronized false
        accepting = false
        drained = false
        true
    }

    /** Stop is idempotent and platform-thread dispatch is the handle's responsibility. */
    suspend fun stopAndDrain(accountId: String, timeoutMs: Long): Boolean = drainLock.withLock {
        val snapshot = synchronized(lock) {
            if (account != accountId || accepting) return@withLock false
            handles.toList()
        }
        val complete = withTimeoutOrNull(timeoutMs) {
            for (handle in snapshot) {
                handle.stopAndJoin()
                synchronized(lock) { handles.remove(handle) }
            }
            true
        } == true
        if (complete) synchronized(lock) {
            if (account == accountId && !accepting && handles.isEmpty()) drained = true
        }
        complete
    }

    /** Called only after verified cleanup and marker removal. */
    fun cleanupCompleted(accountId: String): Boolean = synchronized(lock) {
        if (account != accountId || accepting || !drained || handles.isNotEmpty()) return@synchronized false
        account = null
        drained = false
        true
    }
}
