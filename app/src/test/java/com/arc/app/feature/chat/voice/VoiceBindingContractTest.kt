package com.arc.app.feature.chat.voice

import com.arc.app.feature.chat.data.ChatDataModule
import com.arc.app.feature.chat.data.SupabaseChatRepository
import com.arc.app.feature.chat.data.SupabaseRealtimeChatSource
import dagger.Provides
import javax.inject.Singleton
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/** Static binding contract; KSP compilation validates the generated Hilt graph. */
class VoiceBindingContractTest {
    private fun assertSingletonProviders(module: Class<*>, expected: Set<String>) {
        val providers = module.declaredMethods.filter { it.getAnnotation(Provides::class.java) != null }
        val names = providers.map { it.name.substringBefore('$') }.toSet()
        assertEquals("${module.simpleName} provider inventory", expected, names)
        providers.forEach { method ->
            assertNotNull("${module.simpleName}.${method.name} must be app-scoped", method.getAnnotation(Singleton::class.java))
        }
    }

    private fun assertSingletonType(type: Class<*>) {
        assertNotNull("${type.simpleName} must be app-scoped", type.getAnnotation(Singleton::class.java))
    }

    @Test
    fun `voice capture storage send cache and lifecycle bindings are singleton scoped`() {
        assertSingletonProviders(
            ChatDataModule::class.java,
            setOf(
                "provideChatRepository",
                "provideChatRealtimeSource",
                "provideVoiceStorageGateway",
                "provideVoiceSendFlow",
            ),
        )
        assertSingletonProviders(
            VoiceMediaModule::class.java,
            setOf("recorderEngine", "recorderController", "playerEngine", "playbackController"),
        )
        assertSingletonProviders(
            VoiceKeyValidatorModule::class.java,
            setOf("provideVoiceKeyValidator"),
        )
        assertSingletonProviders(
            VoicePlaybackCacheModule::class.java,
            setOf("provideVoicePlaybackCache", "provideVoiceHttpClient", "provideVoiceObjectReader"),
        )
        assertSingletonProviders(
            VoiceLifecycleModule::class.java,
            setOf(
                "provideVoiceAccountProvider",
                "provideVoiceWriterAdmission",
                "provideVoiceMediaRegistry",
                "provideVoiceDraftRepository",
                "provideVoiceLifecycleCoordinator",
            ),
        )

        listOf(
            SupabaseChatRepository::class.java,
            SupabaseRealtimeChatSource::class.java,
            VoiceDraftStore::class.java,
            FileVoicePlaybackCache::class.java,
            DefaultVoiceLifecycleCoordinator::class.java,
            VoiceCleanupJournal::class.java,
            VoiceApplicationScope::class.java,
        ).forEach(::assertSingletonType)
    }
}
