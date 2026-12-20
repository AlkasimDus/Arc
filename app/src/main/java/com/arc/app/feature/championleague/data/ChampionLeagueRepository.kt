package com.arc.app.feature.championleague.data

import com.arc.app.feature.championleague.domain.LeagueFixture
import com.arc.app.feature.championleague.domain.LeagueFixtureGenerator
import com.arc.app.feature.championleague.domain.LeaguePlayer
import com.arc.app.feature.championleague.domain.MatchResult
import javax.inject.Inject
import javax.inject.Singleton
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * SCR-09 data seam — mock/seeded only (product decision2026-12-17):
 * no Supabase writes until the admin phase. The competition exists as a
 * single fixed36-player league:35 NPCs + the local user's reserved slot,
 * one generated fixture list (144 matches) and simulated results for the
 * first [PLAYED_MATCHDAYS] matchdays (NPC-vs-NPC only — the user's own
 * fixtures stay unplayed until they join and the schedule catches up).
 */
interface ChampionLeagueRepository {
    /** All36 slots — NPCs plus the "you" player (present whether joined or not). */
    val players: List<LeaguePlayer>

    /** Whether the local user has joined the competition. */
    val joined: Boolean

    /** Full league fixture list (matchdays1..[matchdays]). */
    val fixtures: List<LeagueFixture>

    /** Simulated results for matchdays ≤ [PLAYED_MATCHDAYS]. */
    val results: List<MatchResult>

    fun join()
}

@Singleton
class InMemoryChampionLeagueRepository @Inject constructor() : ChampionLeagueRepository {

    override val players: List<LeaguePlayer>
    override val fixtures: List<LeagueFixture>
    override val results: List<MatchResult>
    override var joined: Boolean = false
        private set

    init {
        val npcs = NPC_TAGS.mapIndexed { index, tag ->
            LeaguePlayer(id = "npc${index +1}", name = tag, seedOrder = index +1)
        }
        val you = LeaguePlayer(id = PLAYER_YOU, name = "You", seedOrder = NPC_TAGS.size +1)
        players = npcs + you
        fixtures = LeagueFixtureGenerator.generate(players).fixtures
        results = simulatePlayedMatchdays()
    }

    override fun join() {
        joined = true
    }

    /** Deterministic seeded scores for matchdays1..5, skipping your matches. */
    private fun simulatePlayedMatchdays(): List<MatchResult> =
        fixtures
            .filter { it.matchday <= PLAYED_MATCHDAYS && PLAYER_YOU !in listOf(it.homeId, it.awayId) }
            .map { f ->
                val rng = kotlin.random.Random((f.homeId + "#" + f.awayId).hashCode())
                MatchResult(
                    homeId = f.homeId,
                    awayId = f.awayId,
                    homeGoals = rng.nextInt(0, GOALS_CEILING +1),
                    awayGoals = rng.nextInt(0, GOALS_CEILING +1),
                )
            }

    companion object {
        const val PLAYER_YOU = "you"
        const val PLAYED_MATCHDAYS =5
        private const val GOALS_CEILING =3
    }
}

@Module
@InstallIn(SingletonComponent::class)
object ChampionLeagueDataModule {
    @Provides
    @Singleton
    fun provideChampionLeagueRepository(): ChampionLeagueRepository =
        InMemoryChampionLeagueRepository()
}

/** Gamertag pool for the35 NPC entrants (mock data). */
private val NPC_TAGS = listOf(
    "ElRabona", "TikiMaster", "KanoStriker", "Gegenpress", "False9",
    "NutmegKing", "CalcioLoco", "ViaDolorosa", "Panenka", "RabonaFlair",
    "CruyffTurn", "TacticalTiki", "PressingPack", "LiberoLegend", "BicycleKick",
    "NutmegNinja", "TopBins", "CurlerKing", "DunkirkDuo", "Maestro10",
    "ShadowStriker", "WingWizard", "TargetMan", "Playmaker", "KeeperSweeper",
    "MidfieldMaestro", "CounterKing", "SetPieceAce", "OverlapRun", "HalfSpaceHero",
    "LowBlock", "HighLine", "ZonalMark", "SweeperKeeper", "TrapAndPress",
)
