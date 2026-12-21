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
    // TEMP fail-closed binding; the owner binds the approved C3 queue at integration.
    // Never claim enqueue or delivery from this branch-local seam.
    @Provides
    @Singleton
    fun provideVoiceDraftHandoff(): VoiceDraftHandoff = VoiceDraftHandoff { false }
}
