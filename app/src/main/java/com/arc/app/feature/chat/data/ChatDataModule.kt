package com.arc.app.feature.chat.data

import dagger.Module
import io.github.jan.supabase.SupabaseClient
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Chat repository bindings (docs/06 A6) — live Supabase from Phase 2 on. */
@Module
@InstallIn(SingletonComponent::class)
object ChatDataModule {

    @Provides
    @Singleton
    fun provideChatRepository(
        repository: SupabaseChatRepository,
    ): ChatRepository = repository

    @Provides
    @Singleton
    fun provideChatRealtimeSource(
        source: SupabaseRealtimeChatSource,
    ): ChatRealtimeSource = source

    @Provides
    @Singleton
    fun provideVoiceStorageGateway(supabase: SupabaseClient): VoiceStorageGateway =
        SupabaseVoiceStorage(supabase)

    @Provides
    @Singleton
    fun provideVoiceSendFlow(storage: VoiceStorageGateway): VoiceSendFlow =
        VoiceSendFlow(storage)
}
