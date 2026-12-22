package com.arc.app.feature.chat.voice

/** Cross-branch seam; the integration binding delegates to C1's canonical validator. */
fun interface VoiceKeyValidator {
    fun isValid(objectKey: String): Boolean
}
