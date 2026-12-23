package com.arc.app.feature.chat.voice

/** Reads bytes for an object key without exposing storage internals to the cache. */
fun interface VoiceObjectReader {
    suspend fun download(path: String): ByteArray
}

enum class VoiceObjectReadFailure {
    UNAUTHENTICATED,
    NOT_FOUND,
    SIGNED_URL_EXPIRED,
    SIGNED_URL_FAILED,
    NETWORK_FAILURE,
    DOWNLOAD_FAILED,
}

class VoiceObjectReadException(
    val reason: VoiceObjectReadFailure,
    val httpStatus: Int? = null,
    val responseDetail: String? = null,
    cause: Throwable? = null,
) : Exception("Voice object read failed: $reason${httpStatus?.let { " ($it)" }.orEmpty()}", cause)

fun VoiceObjectReadFailure.toCacheFailure(): VoiceCacheFailure = when (this) {
    VoiceObjectReadFailure.UNAUTHENTICATED -> VoiceCacheFailure.UNAUTHORIZED
    VoiceObjectReadFailure.NOT_FOUND -> VoiceCacheFailure.NOT_FOUND
    VoiceObjectReadFailure.SIGNED_URL_EXPIRED -> VoiceCacheFailure.SIGNED_URL_EXPIRED
    VoiceObjectReadFailure.SIGNED_URL_FAILED -> VoiceCacheFailure.SIGNED_URL_FAILED
    VoiceObjectReadFailure.NETWORK_FAILURE -> VoiceCacheFailure.NETWORK_FAILURE
    VoiceObjectReadFailure.DOWNLOAD_FAILED -> VoiceCacheFailure.DOWNLOAD_FAILED
}
