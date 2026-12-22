package com.arc.app.feature.chat.data

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Storage seam for voice objects in the private `chat-audio` bucket
 * (design v1.2 §5). The interface **cannot express upsert** — there is no
 * upsert/overwrite parameter anywhere; the production adapter calls the plain
 * upload only (governance rule 3: never `x-upsert`).
 */
interface VoiceStorageGateway {
    /** Authenticated existence check (existing `chat_audio_read_member` SELECT policy). */
    suspend fun exists(path: String): Boolean

    /**
     * Plain POST upload — `upsert` remains its pinned default `false`.
     * Throws [VoiceUploadConflict] on HTTP 409 “The resource already exists”.
     */
    suspend fun upload(path: String, bytes: ByteArray)

    /** Authenticated download of the stored bytes (same SELECT policy). */
    suspend fun download(path: String): ByteArray

    /** Server-authorized cleanup for a key whose message insert definitively failed. */
    suspend fun cleanupUncommitted(path: String) = Unit
}

/** HTTP 409 from Storage — ambiguous timeout or concurrent commit (docs §Replace the file). */
class VoiceUploadConflict : Exception("storage upload conflict: 409 The resource already exists")

sealed interface VoiceSendOutcome {
    /** First upload succeeded for this key. */
    data object Uploaded : VoiceSendOutcome

    /** Object existed (or the 409 race resolved) and SHA-256 matched — safe reuse. */
    class Reused(val verifiedBytes: ByteArray) : VoiceSendOutcome

    /** Stored bytes differ from the local draft — reject, never overwrite (no UPDATE policy). */
    data object ContentMismatch : VoiceSendOutcome

    /** Single-flight: another transmit owns this key — this retry is ignored. */
    data object InFlight : VoiceSendOutcome
}

/** SHA-256 hex of [bytes] (design §5 — integrity proof; platform MessageDigest). */
fun sha256Hex(bytes: ByteArray): String {
    val digest = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
    val sb = StringBuilder(digest.size * 2)
    for (b in digest) sb.append("%02x".format(b))
    return sb.toString()
}

/**
 * Voice upload orchestration — design v1.2 §5 (owner final correction).
 *
 * Order: single-flight guard → existence check → upload (never upsert) →
 * 409 re-check → SHA-256 integrity verification → caller insert.
 *
 * Invariants:
 *  - per-key single-flight: a duplicate send/retry while a transmit owns the
 *    key returns [VoiceSendOutcome.InFlight] and does nothing;
 *  - HTTP 409 after an absent check is re-checked: present ⇒ concurrent
 *    success → verify; still absent ⇒ the conflict is rethrown (genuine failure);
 *  - an existing object is reused only after its bytes hash-match the local
 *    draft — size/etag are never treated as proof (no content hash is exposed
 *    by `FileObjectV2`, pinned 3.9.0);
 *  - mismatch ⇒ [VoiceSendOutcome.ContentMismatch], the stored object is never
 *    overwritten (would require an UPDATE policy the bucket does not have).
 */
class VoiceSendFlow(
    private val storage: VoiceStorageGateway,
    private val sha256: (ByteArray) -> String = { sha256Hex(it) },
) {
    private val mutex = Mutex()
    private val inFlight = HashSet<String>()

    /**
     * Ensure the object for [key] exists with verified content, then run
     * [insert] exactly once for this successful attempt (the caller's message
     * row insert). Outcomes [VoiceSendOutcome.InFlight] and
     * [VoiceSendOutcome.ContentMismatch] skip [insert].
     */
    suspend fun send(
        key: String,
        localBytes: ByteArray,
        insert: suspend () -> Unit,
    ): VoiceSendOutcome = send(key, localBytes, insert, onVerifying = {})

    /**
     * Internal status-observer overload for C3. The frozen three-argument API
     * remains intact; the callback only marks the verified-reuse phase and does
     * not change locking, network, insert, or outcome semantics.
     */
    internal suspend fun send(
        key: String,
        localBytes: ByteArray,
        insert: suspend () -> Unit,
        onVerifying: () -> Unit,
    ): VoiceSendOutcome {
        if (!reserve(key)) return VoiceSendOutcome.InFlight
        try {
            val outcome = ensureObjectReserved(key, localBytes, onVerifying)
            if (outcome is VoiceSendOutcome.Uploaded || outcome is VoiceSendOutcome.Reused) insert()
            return outcome
        } finally {
            release(key)
        }
    }

    /** Ask the backend to remove an orphan only after a definite insert failure. */
    suspend fun cleanupUncommitted(key: String) = storage.cleanupUncommitted(key)

    /** Upload/verify phase only (no insert) — see class doc for semantics. */
    suspend fun ensureObject(key: String, localBytes: ByteArray): VoiceSendOutcome {
        if (!reserve(key)) return VoiceSendOutcome.InFlight
        try {
            return ensureObjectReserved(key, localBytes)
        } finally {
            release(key)
        }
    }

    private suspend fun reserve(key: String): Boolean = mutex.withLock { inFlight.add(key) }
    private suspend fun release(key: String) { mutex.withLock { inFlight.remove(key) } }

    private suspend fun ensureObjectReserved(
        key: String,
        localBytes: ByteArray,
        onVerifying: () -> Unit = {},
    ): VoiceSendOutcome {
        val absent = !storage.exists(key)
        if (absent) {
            return try {
                storage.upload(key, localBytes)
                VoiceSendOutcome.Uploaded
            } catch (conflict: VoiceUploadConflict) {
                // Ambiguous outcome: the server may have committed an attempt
                // whose response we never received. Re-check — never assume.
                if (!storage.exists(key)) throw conflict
                verifyExisting(key, localBytes, onVerifying)
            }
        }
        return verifyExisting(key, localBytes, onVerifying)
    }

    private suspend fun verifyExisting(
        key: String,
        localBytes: ByteArray,
        onVerifying: () -> Unit,
    ): VoiceSendOutcome {
        onVerifying()
        val stored = storage.download(key)
        return if (sha256(stored) == sha256(localBytes)) {
            VoiceSendOutcome.Reused(stored)
        } else {
            VoiceSendOutcome.ContentMismatch
        }
    }
}
