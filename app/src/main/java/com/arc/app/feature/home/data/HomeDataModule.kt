package com.arc.app.feature.home.data

import com.arc.app.feature.home.data.cache.DataStoreHomeFeedCache
import com.arc.app.feature.home.data.cache.HomeFeedCache
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.github.jan.supabase.SupabaseClient
import javax.inject.Singleton

/** Wiring for the home feed data layer (ARC-51). */
@Module
@InstallIn(SingletonComponent::class)
abstract class HomeDataModule {

    @Binds
    abstract fun bindHomeRepository(impl: DefaultHomeRepository): HomeRepository

    @Binds
    abstract fun bindHomeFeedCache(impl: DataStoreHomeFeedCache): HomeFeedCache

    companion object {
        @Provides
        @Singleton
        fun provideHomeRpcClient(supabase: SupabaseClient): HomeRpcClient =
            SupabaseHomeRpcClient(supabase)
    }
}
