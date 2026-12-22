package com.arc.app.feature.chat.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceKeyValidatorTest {
    private val validator = VoiceKeyValidatorModule.provideVoiceKeyValidator()
    private val conversation = "a1111111-1111-4111-8111-111111111111"
    private val message = "22222222-2222-4222-8222-222222222222"

    @Test fun `accepts canonical UUID object keys in either letter case`() {
        assertTrue(validator.isValid("$conversation/$message.m4a"))
        assertTrue(validator.isValid("${conversation.uppercase()}/${message.uppercase()}.m4a"))
    }

    @Test fun `rejects malformed key shapes and UUIDs`() {
        for (key in listOf("$conversation/$message.mp3", "$conversation/$message.m4a/extra",
            "$conversation/not-a-uuid.m4a", "../$message.m4a", "$conversation/$message.m4a/",
            "$conversation//${message}.m4a", "1-1-1-1-1/$message.m4a")) {
            assertFalse(key, validator.isValid(key))
        }
    }
}
