package com.arc.app.feature.home.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import com.arc.app.feature.home.data.cache.DataStoreHomeFeedCache
import com.arc.app.feature.home.data.cache.HomeFeedCache
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.jan.supabase.SupabaseClient
import javax.inject.Singleton

private val Context.homeFeedDataStore by preferencesDataStore(name = "arc_home_cache")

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
        fun provideHomeFeedDataStore(
            @ApplicationContext context: Context,
        ): DataStore<Preferences> = context.applicationContext.homeFeedDataStore

        @Provides
        @Singleton
        fun provideHomeRpcClient(supabase: SupabaseClient): HomeRpcClient =
            SupabaseHomeRpcClient(supabase)
    }
}
