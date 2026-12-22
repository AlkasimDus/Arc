package com.arc.app.feature.chat.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class MicrophonePermissionTest {
    @Test fun `granted permission starts capture even if previously denied`() {
        assertEquals(MicrophonePermissionAction.START_RECORDING, microphonePermissionAction(true, true))
    }
    @Test fun `first request launches permission dialog`() {
        assertEquals(MicrophonePermissionAction.REQUEST_PERMISSION, microphonePermissionAction(false, false))
    }
    @Test fun `denial leads to rationale and settings option`() {
        assertEquals(MicrophonePermissionAction.SHOW_RATIONALE, microphonePermissionAction(false, true))
    }
}
