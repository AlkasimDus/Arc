package com.arc.app.feature.tournaments.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.jan.supabase.SupabaseClient
import javax.inject.Singleton

private val Context.tournamentDataStore by preferencesDataStore(name = "arc_tournaments_cache")

/**
 * Repository bindings (docs/06 A6).
 *
 * SCR-10 (product decision2026-12-17 — mock_flip): both the list and the
 * detail read from the seeded [MockTournamentRepository] so the whole
 * user-side flow is demo-able in-app. `SupabaseTournamentRepository` stays
 * compiled and unit-tested; flip [provideTournamentRepository] back to it
 * (and bind the detail interface to a Supabase impl) at the admin phase.
 */
@Module
@InstallIn(SingletonComponent::class)
object TournamentDataModule {

    @Provides
    @Singleton
    fun provideMockRepository(): MockTournamentRepository = MockTournamentRepository()

    @Provides
    @Singleton
    fun provideTournamentRepository(
        mock: MockTournamentRepository,
    ): TournamentRepository = mock

    @Provides
    @Singleton
    fun provideTournamentDetailRepository(
        mock: MockTournamentRepository,
    ): TournamentDetailRepository = mock

    @Provides
    @Singleton
    fun provideTournamentBracketRepository(
        mock: MockTournamentRepository,
    ): TournamentBracketRepository = mock

    @Provides @Singleton @TournamentPreferences
    fun provideTournamentPreferences(@ApplicationContext context: Context): DataStore<Preferences> = context.applicationContext.tournamentDataStore

    @Provides @Singleton
    fun provideTournamentCache(@TournamentPreferences store: DataStore<Preferences>): TournamentCache = DataStoreTournamentCache(store)

    @Provides @Singleton
    fun provideTournamentGateway(supabase: SupabaseClient): TournamentGateway = SupabaseTournamentGateway(supabase)

    @Provides @Singleton
    fun provideTournamentClock(): TournamentClock = TournamentClock()

    @Provides @Singleton
    fun provideTournamentRpc(gateway: TournamentGateway, cache: TournamentCache, clock: TournamentClock): TournamentRpc =
        DefaultTournamentRpc(gateway, cache, clock)
}
