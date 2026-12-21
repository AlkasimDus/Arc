package com.arc.app.feature.chat.voice

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.util.UUID
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object VoiceKeyValidatorModule {
    // TEMP binding — replaced by C1 canonical at integration (freeze §8 Amendment A1)
    @Provides
    @Singleton
    fun provideVoiceKeyValidator(): VoiceKeyValidator = VoiceKeyValidator { key ->
        val segments = key.split('/')
        fun isUuid(value: String): Boolean = try {
            UUID.fromString(value).toString() == value
        } catch (_: IllegalArgumentException) { false }
        segments.size == 2 && key.count { it == '/' } == 1 && segments[1].endsWith(".m4a") &&
            isUuid(segments[0]) && isUuid(segments[1].removeSuffix(".m4a"))
    }
}
