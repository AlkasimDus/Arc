package com.arc.app.feature.chat.voice

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Temporary branch-local boundary. False means the persisted draft remains pending. */
fun interface VoiceDraftHandoff {
    suspend fun offer(draft: VoiceDraftMetadata): Boolean
}

@Module
@InstallIn(SingletonComponent::class)
object VoiceDraftHandoffModule {
    // TEMP: MD binds to C3 enqueueVoiceDraft at ChatThreadViewModel:407 on
    // arena/4e5e1f03-first-repo at integration; never claim enqueue here.
    @Provides
    @Singleton
    fun provideVoiceDraftHandoff(): VoiceDraftHandoff = VoiceDraftHandoff { false }
}
