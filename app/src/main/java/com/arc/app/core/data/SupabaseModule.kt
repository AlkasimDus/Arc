package com.arc.app.core.data

import android.content.Context
import com.arc.app.BuildConfig
import com.russhwolf.settings.SharedPreferencesSettings
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.SettingsCodeVerifierCache
import io.github.jan.supabase.auth.SettingsSessionManager
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.storage.Storage
import javax.inject.Singleton

/**
 * Single Supabase client for the whole app (docs/06-architecture.md §5, A4).
 * Only the publishable anon key ships in the APK — RLS is the security boundary.
 * Secrets (service role) never enter this process.
 */
@Module
@InstallIn(SingletonComponent::class)
object SupabaseModule {

    @Provides
    @Singleton
    fun provideSupabaseClient(@ApplicationContext context: Context): SupabaseClient = createSupabaseClient(
        supabaseUrl = BuildConfig.SUPABASE_URL,
        supabaseKey = BuildConfig.SUPABASE_ANON_KEY,
    ) {
        install(Auth) {
            // Explicit SharedPreferences-backed session storage — same behaviour as
            // the on-device defaults, but deterministic in Robolectric tests too.
            val sessionSettings = SharedPreferencesSettings(
                context.getSharedPreferences("arc-auth", Context.MODE_PRIVATE),
            )
            sessionManager = SettingsSessionManager(sessionSettings)
            codeVerifierCache = SettingsCodeVerifierCache(sessionSettings)
        }
        install(Postgrest)
        install(Realtime)
        install(Storage)
    }
}
