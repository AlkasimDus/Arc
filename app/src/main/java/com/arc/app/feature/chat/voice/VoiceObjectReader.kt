package com.arc.app.feature.chat.voice

/** Branch-isolation seam; integration binds this to C1's authenticated gateway. */
fun interface VoiceObjectReader {
    suspend fun download(path: String): ByteArray
}
