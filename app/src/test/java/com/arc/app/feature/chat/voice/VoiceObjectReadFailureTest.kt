package com.arc.app.feature.chat.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceObjectReadFailureTest {
    @Test fun `signed URL errors remain individually classifiable through cache`() {
        assertEquals(VoiceCacheFailure.UNAUTHORIZED, VoiceObjectReadFailure.UNAUTHENTICATED.toCacheFailure())
        assertEquals(VoiceCacheFailure.NOT_FOUND, VoiceObjectReadFailure.NOT_FOUND.toCacheFailure())
        assertEquals(VoiceCacheFailure.SIGNED_URL_EXPIRED, VoiceObjectReadFailure.SIGNED_URL_EXPIRED.toCacheFailure())
        assertEquals(VoiceCacheFailure.NETWORK_FAILURE, VoiceObjectReadFailure.NETWORK_FAILURE.toCacheFailure())
        assertEquals(VoiceCacheFailure.SIGNED_URL_FAILED, VoiceObjectReadFailure.SIGNED_URL_FAILED.toCacheFailure())
    }
}
