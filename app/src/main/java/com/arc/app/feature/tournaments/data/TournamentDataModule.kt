package com.arc.app.feature.tournaments.data

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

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
}
