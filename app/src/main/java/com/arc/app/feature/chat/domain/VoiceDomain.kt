package com.arc.app.feature.chat.domain

import java.io.File
import java.util.UUID

/**
 * Voice-note content model (Phase 6 design v1.2 §6).
 *
 * Mirrors the live server columns exactly: `audio_url` (object **key**, never
 * a public URL — private bucket), `audio_duration_ms` (CHECK 1000–60000,
 * A1 §1) and `audio_peaks` (smallint[]). Text rows carry [VoiceAudio] == null;
 * voice rows carry it non-null — the client-side XOR mirror of
 * `messages_body_audio_exclusive`.
 */
data class VoiceAudio(
    /** Object key `{conversationId}/{messageId}.m4a`. */
    val url: String,
    val durationMs: Int,
    val peaks: List<Int>,
)

/** Local C1/C3 queue handoff. The persisted metadata superset remains C2-owned. */
data class RecordedVoiceDraft(
    val conversationId: String,
    /** Allocated when recording starts; retries must retain this exact ID. */
    val messageId: String,
    /** Private local recording file; audio bytes are never persisted in metadata. */
    val localFile: File,
    val durationMs: Int,
    val startedAtMs: Long,
    val peaks: List<Int>,
)

// ── Limits (design §6 — mirror of server CHECKs + owner Q2 decision) ────────

const val VOICE_MIN_DURATION_MS = 1000
const val VOICE_MAX_DURATION_MS = 60000
/** Q2 (owner-decided): 1 MB — client-side pre-upload cap. */
const val VOICE_MAX_BYTES = 1_048_576L
const val VOICE_MAX_PEAKS = 120
const val VOICE_PEAK_MAX = 1000

sealed interface VoiceError {
    /** < 1000 ms — mirrors `messages_audio_duration_check` floor. */
    data object TooShort : VoiceError

    /** > 60000 ms — mirrors the CHECK ceiling (also the 60 s auto-stop). */
    data object TooLong : VoiceError

    /** > 1 MB — client-side cap (server bucket limit is §14, pending approval). */
    data object TooLarge : VoiceError

    /** Empty, > 120 samples, or a sample outside 0..1000. */
    data object BadPeaks : VoiceError

    /** Not exactly `{conversationId}/{messageId}.m4a`. */
    data object BadKey : VoiceError

    /** XOR violation: body and audio present together, or neither. */
    data object ContentConflict : VoiceError
}

/**
 * Validate a voice recording before upload (design §6 table). Pure and
 * unit-tested; `null` = sendable. [key] is checked structurally when given:
 * exactly one `/`, canonical UUID segments (upper- or lower-case), and a
 * `.m4a` suffix.
 */
fun validateVoice(
    durationMs: Int,
    sizeBytes: Long,
    peaks: List<Int>,
    key: String? = null,
): VoiceError? = when {
    durationMs < VOICE_MIN_DURATION_MS -> VoiceError.TooShort
    durationMs > VOICE_MAX_DURATION_MS -> VoiceError.TooLong
    sizeBytes > VOICE_MAX_BYTES -> VoiceError.TooLarge
    peaks.isEmpty() || peaks.size > VOICE_MAX_PEAKS ||
        peaks.any { it < 0 || it > VOICE_PEAK_MAX } -> VoiceError.BadPeaks
    key != null && !isValidVoiceKey(key) -> VoiceError.BadKey
    else -> null
}

/** `{conversationId}/{messageId}.m4a`; UUID segments accept canonical case variants. */
fun isValidVoiceKey(key: String): Boolean {
    val suffix = ".m4a"
    if (!key.endsWith(suffix)) return false
    val slash = key.indexOf('/')
    if (slash <= 0 || slash != key.lastIndexOf('/') || slash >= key.length - suffix.length - 1) {
        return false
    }
    val conversationId = key.substring(0, slash)
    val messageId = key.substring(slash + 1, key.length - suffix.length)
    return isCanonicalUuid(conversationId) && isCanonicalUuid(messageId)
}

private fun isCanonicalUuid(value: String): Boolean = try {
    value.matches(UUID_PATTERN) && UUID.fromString(value).toString().equals(value, ignoreCase = true)
} catch (_: IllegalArgumentException) {
    false
}

private val UUID_PATTERN = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

/**
 * Client mirror of `messages_body_audio_exclusive` (A1 §1): exactly one of
 * (body, audio) must be present — never both, never neither.
 */
fun validateExclusiveContent(bodyPresent: Boolean, audioPresent: Boolean): VoiceError? =
    if (bodyPresent == audioPresent) VoiceError.ContentConflict else null
