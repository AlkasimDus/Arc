package com.arc.app.feature.tournaments.data

import com.arc.app.core.domain.AppResult
import com.arc.app.core.domain.toAppError
import com.arc.app.feature.tournaments.domain.TournamentCard
import com.arc.app.feature.tournaments.domain.TournamentFilter
import com.arc.app.feature.tournaments.domain.TournamentStatus
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.text.SimpleDateFormat
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** `tournaments` row — only the columns SCR-08 cards need (docs/07 §2.2). */
@Serializable
private data class TournamentRow(
    @SerialName("id") val id: String,
    @SerialName("creator_id") val creatorId: String,
    @SerialName("name") val name: String,
    @SerialName("format") val format: String,
    @SerialName("max_participants") val maxParticipants: Int,
    @SerialName("starts_at") val startsAt: String,
    @SerialName("status") val status: String,
)

/** `tournament_participants` row — used for counts and "Mine" membership. */
@Serializable
private data class ParticipantRow(
    @SerialName("tournament_id") val tournamentId: String,
    @SerialName("user_id") val userId: String,
)

/**
 * supabase-kt implementation (docs/06 A4). RLS is the security boundary:
 * SELECT policies are `authenticated`-only, so signed-out sessions read
 * zero rows (list honestly shows empty until auth lands in SCR-03..06).
 */
@Singleton
class SupabaseTournamentRepository @Inject constructor(
    private val supabase: SupabaseClient,
) : TournamentRepository {

    override suspend fun getTournaments(filter: TournamentFilter): AppResult<List<TournamentCard>> =
        try {
            val rows = when (filter) {
                TournamentFilter.OPEN -> fetchOpenRows()
                TournamentFilter.MINE -> fetchMineRows()
            }
            AppResult.Success(withCounts(rows))
        } catch (e: CancellationException) {
            throw e // structured-concurrency rule: never swallow cancellation
        } catch (t: Throwable) {
            AppResult.Failure(t.toAppError())
        }

    /** Open tab: joinable tournaments, soonest first (FR-TO-02). */
    private suspend fun fetchOpenRows(): List<TournamentRow> =
        supabase.from("tournaments").select {
            filter { eq("status", "open") }
            order("starts_at", Order.ASCENDING)
        }.decodeList<TournamentRow>()

    /** Mine tab: tournaments I created OR joined (FR-TO-07 history lives here too). */
    private suspend fun fetchMineRows(): List<TournamentRow> {
        val me = supabase.auth.currentUserOrNull()?.id ?: return emptyList()
        val joinedIds = supabase.from("tournament_participants").select {
            filter { eq("user_id", me) }
        }.decodeList<ParticipantRow>().map { it.tournamentId }

        val created = supabase.from("tournaments").select {
            filter { eq("creator_id", me) }
            order("starts_at", Order.ASCENDING)
        }.decodeList<TournamentRow>()

        val joined = if (joinedIds.isEmpty()) {
            emptyList()
        } else {
            supabase.from("tournaments").select {
                filter { isIn("id", joinedIds) }
                order("starts_at", Order.ASCENDING)
            }.decodeList<TournamentRow>()
        }
        return (created + joined).distinctBy { it.id }
    }

    /** One extra query: participant counts for every card shown (FR-TO-02 live count on refresh). */
    private suspend fun withCounts(rows: List<TournamentRow>): List<TournamentCard> {
        if (rows.isEmpty()) return emptyList()
        val participants = supabase.from("tournament_participants").select {
            filter { isIn("tournament_id", rows.map { it.id }) }
        }.decodeList<ParticipantRow>()
        val counts = participants.groupingBy { it.tournamentId }.eachCount()

        return rows.mapNotNull { row ->
            val status = TournamentStatus.fromDb(row.status) ?: return@mapNotNull null
            TournamentCard(
                id = row.id,
                name = row.name,
                format = row.format,
                participantCount = counts[row.id] ?: 0,
                maxParticipants = row.maxParticipants,
                startsAtMillis = parseIsoMillis(row.startsAt),
                status = status,
            )
        }
    }

    companion object {
        /**
         * ISO-8601 timestamptz → epoch millis. Handles optional fractional
         * seconds and `Z`/`±HH:MM` offsets; null on anything unparseable.
         */
        internal fun parseIsoMillis(raw: String): Long? = try {
            val normalized = raw.replace(Regex("\\.\\d+"), "") // drop fraction: ...ss.SSSSSS+00:00 → ...ss+00:00
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).parse(normalized)?.time
        } catch (e: Exception) {
            null
        }
    }
}
