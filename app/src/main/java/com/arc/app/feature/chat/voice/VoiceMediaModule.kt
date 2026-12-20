package com.arc.app.feature.chat.voice

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** App-scoped media owners; all engine and controller calls remain main-thread serialized. */
@Module
@InstallIn(SingletonComponent::class)
object VoiceMediaModule {
    @Provides
    @Singleton
    fun recorderEngine(@ApplicationContext context: Context): VoiceRecorderEngine =
        MediaRecorderVoiceEngine(context)

    @Provides
    @Singleton
    fun recorderController(engine: VoiceRecorderEngine): RecorderController =
        RecorderController(engine)

    @Provides
    @Singleton
    fun playerEngine(@ApplicationContext context: Context): AudioPlayerEngine =
        MediaPlayerAudioEngine(context)

    @Provides
    @Singleton
    fun playbackController(engine: AudioPlayerEngine): AudioPlaybackController =
        AudioPlaybackController(engine)
}
