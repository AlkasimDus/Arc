package com.arc.app.feature.chat.voice

import com.arc.app.feature.chat.domain.isValidVoiceKey
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object VoiceKeyValidatorModule {
    // Integration binding delegates to C1's canonical validator (freeze §8 Amendment A1).
    @Provides
    @Singleton
    fun provideVoiceKeyValidator(): VoiceKeyValidator =
        VoiceKeyValidator { objectKey -> isValidVoiceKey(objectKey) }
}
