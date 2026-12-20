package com.arc.app.feature.tournaments.domain

/** SCR-08 tab selector: Open (joinable now) vs Mine (created + joined). */
enum class TournamentFilter { OPEN, MINE }

/** `tournaments.status` (docs/07-database.md §2.2). */
enum class TournamentStatus(val db: String) {
    OPEN("open"),
    STARTED("started"),
    FINISHED("finished"),
    CANCELLED("cancelled");

    companion object {
        /** Null for unknown values — callers hide such rows (forward-compat guard). */
        fun fromDb(raw: String): TournamentStatus? = entries.firstOrNull { it.db == raw }
    }
}

/** Row rendered on an SCR-08 list card (docs/04 §C). */
data class TournamentCard(
    val id: String,
    val name: String,
    val format: String,
    val participantCount: Int,
    val maxParticipants: Int,
    val startsAtMillis: Long?,
    val status: TournamentStatus,
)
