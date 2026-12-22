package com.arc.app.feature.chat.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import javax.inject.Singleton

class VoiceMediaModuleTest {
    @Test fun `media engine and controller bindings are singleton scoped`() {
        val methods = VoiceMediaModule::class.java.declaredMethods.filter {
            it.name in setOf("recorderEngine", "recorderController", "playerEngine", "playbackController")
        }
        assertEquals(4, methods.size)
        methods.forEach { assertNotNull(it.getAnnotation(Singleton::class.java)) }
    }
}
