package com.arc.app.feature.tournaments.data

import com.arc.app.core.domain.AppError
import com.arc.app.core.domain.AppResult
import com.arc.app.feature.tournaments.domain.TournamentCard
import com.arc.app.feature.tournaments.domain.TournamentDetail
import com.arc.app.feature.tournaments.domain.TournamentFilter
import com.arc.app.feature.tournaments.domain.TournamentParticipant
import com.arc.app.feature.tournaments.domain.TournamentStatus
import com.arc.app.feature.tournaments.domain.bracket.BracketGenerator
import com.arc.app.feature.tournaments.domain.bracket.BracketMatchView
import com.arc.app.feature.tournaments.domain.bracket.BracketPlayer
import com.arc.app.feature.tournaments.domain.bracket.BracketReducer
import com.arc.app.feature.tournaments.domain.bracket.BracketRoundView
import com.arc.app.feature.tournaments.domain.bracket.BracketSlotView
import com.arc.app.feature.tournaments.domain.bracket.BracketState
import com.arc.app.feature.tournaments.domain.bracket.BracketStatus
import com.arc.app.feature.tournaments.domain.bracket.ReduceOutcome
import com.arc.app.feature.tournaments.domain.bracket.Slot
import com.arc.app.feature.tournaments.domain.bracket.TournamentBracketView

/**
 * Seeded in-memory repository powering BOTH the SCR-08 list and the SCR-10
 * detail (product decision2026-12-17: mock_flip — the Supabase implementation
 * stays in the codebase with its tests; DI flips back at the admin phase).
 *
 * One mutable source of truth: cards and details derive from the same
 * entries, so joining in detail updates the list count on the next read.
 * All mutations are synchronous-safe (synchronized) and deterministic —
 * seed offsets are fixed relative to construction time so the countdown
 * always shows a live future date in the demo.
 */
class MockTournamentRepository :
    TournamentRepository,
    TournamentDetailRepository,
    TournamentBracketRepository {

    private data class Entry(
        val id: String,
        val name: String,
        val description: String,
        val rulesText: String,
        val format: String,
        val startsAtMillis: Long,
        var status: TournamentStatus,
        val maxParticipants: Int,
        val creatorId: String,
        val participants: MutableList<TournamentParticipant>,
        val pairedIds: Set<String>,
        /** SCR-11: null until the tournament starts (FR-TO-03). */
        var bracket: BracketState? = null,
    )

    private val lock = Any()
    private val entries: List<Entry>

    init {
        val now = System.currentTimeMillis()
        val day =24 *60 *60 *1000L
        val hour =60 *60 *1000L

        fun players(count: Int, withYou: Boolean): MutableList<TournamentParticipant> {
            val pool = PLAYER_POOL.take(count)
            val list = pool.mapIndexed { index, name ->
                TournamentParticipant(
                    userId = "u-${index +1}",
                    displayName = name,
                    joinedAtMillis = JOIN_BASE + index *60_000L,
                )
            }.toMutableList()
            if (withYou) {
                list += TournamentParticipant(
                    userId = YOU_ID,
                    displayName = "You",
                    joinedAtMillis = JOIN_BASE + count *60_000L,
                    isYou = true,
                )
            }
            return list
        }

        entries = listOf(
            Entry(
                id = "t-kano-weekend",
                name = "Kano Weekend Cup",
                description = "Weekly6v6 cup for the Kano scene. Open brackets, fast rounds.",
                rulesText = "Single elimination. Be ready5 minutes before your fixture — walkover after10.",
                format = "single_elimination",
                startsAtMillis = now +3 * day,
                status = TournamentStatus.OPEN,
                maxParticipants =16,
                creatorId = "u-shadow",
                participants = players(12, withYou = false),
                pairedIds = emptySet(),
            ),
            Entry(
                id = "t-rookie-rumble",
                name = "Rookie Rumble",
                description = "Beginner-friendly bracket to test the waters. You organize this one.",
                rulesText = "Single elimination, no extra time. Substitutions allowed before kick-off.",
                format = "single_elimination",
                startsAtMillis = now +26 * hour,
                status = TournamentStatus.OPEN,
                maxParticipants =8,
                creatorId = YOU_ID,
                participants = players(5, withYou = false),
                pairedIds = emptySet(),
            ),
            Entry(
                id = "t-kano-masters",
                name = "Kano Masters",
                description = "Invite-only showdown — the bracket is already full.",
                rulesText = "Single elimination. Seeding locked at kick-off.",
                format = "single_elimination",
                startsAtMillis = now +5 * day,
                status = TournamentStatus.OPEN,
                maxParticipants =4,
                creatorId = "u-blanko",
                participants = players(4, withYou = false),
                pairedIds = emptySet(),
            ),
            Entry(
                id = "t-friday-knockout",
                name = "Friday Night Knockout",
                description = "The regular Friday bracket — you are through to the first round.",
                rulesText = "Single elimination. Report scores within15 minutes of the match.",
                format = "single_elimination",
                startsAtMillis = now -2 * hour,
                status = TournamentStatus.STARTED,
                maxParticipants =16,
                creatorId = "u-tiki",
                participants = players(13, withYou = true),
                pairedIds = setOf(YOU_ID, "u-7"),
            ),
            Entry(
                id = "t-harmattan-league",
                name = "Harmattan League",
                description = "Season league that wrapped up last week — full history below.",
                rulesText = "Single elimination. Champion recorded in the bracket.",
                format = "single_elimination",
                startsAtMillis = now -7 * day,
                status = TournamentStatus.FINISHED,
                maxParticipants =16,
                creatorId = "u-maestro",
                participants = players(15, withYou = true),
                pairedIds = emptySet(),
            ),
            Entry(
                id = "t-rainy-season",
                name = "Rainy Season Cup",
                description = "Called off by the organizer — power cuts across the city.",
                rulesText = "Single elimination.",
                format = "single_elimination",
                startsAtMillis = now +2 * day,
                status = TournamentStatus.CANCELLED,
                maxParticipants =12,
                creatorId = "u-calcio",
                participants = players(7, withYou = true),
                pairedIds = emptySet(),
            ),
        )

        // SCR-11 pre-seeded brackets: the started Friday tournament is live
        // (unplayed — the organizer reports results); the finished Harmattan
        // league plays through automatically so the demo shows a champion.
        entries.firstOrNull { it.id == "t-friday-knockout" }?.let { entry ->
            entry.bracket = BracketGenerator.generate(joinOrder(entry))
        }
        entries.firstOrNull { it.id == "t-harmattan-league" }?.let { entry ->
            entry.bracket = playToCompletion(BracketGenerator.generate(joinOrder(entry)))
        }
    }

    // ------------------------------------------------------- TournamentRepository

    override suspend fun getTournaments(filter: TournamentFilter): AppResult<List<TournamentCard>> =
        synchronized(lock) {
            val cards = entries
                .asSequence()
                .filter { entry ->
                    when (filter) {
                        TournamentFilter.OPEN -> entry.status == TournamentStatus.OPEN
                        TournamentFilter.MINE ->
                            entry.creatorId == YOU_ID || entry.participants.any { it.isYou }
                    }
                }
                .sortedBy { it.startsAtMillis }
                .map { it.toCard() }
                .toList()
            AppResult.Success(cards)
        }

    // ------------------------------------------------ TournamentDetailRepository

    override suspend fun getTournament(id: String): AppResult<TournamentDetail> =
        synchronized(lock) {
            val entry = entryOrNull(id)
            if (entry == null) AppResult.Failure(AppError.Http(404))
            else AppResult.Success(entry.toDetail())
        }

    override suspend fun joinTournament(id: String): AppResult<TournamentDetail> =
        synchronized(lock) {
            val entry = entryOrNull(id) ?: return@synchronized failure()
            when {
                entry.status != TournamentStatus.OPEN -> failure()
                entry.creatorId == YOU_ID -> failure()
                entry.isFullLocked() -> failure()
                entry.participants.any { it.isYou } -> failure()
                else -> {
                    entry.participants += TournamentParticipant(
                        userId = YOU_ID,
                        displayName = "You",
                        joinedAtMillis = entry.participants.maxOf { it.joinedAtMillis } +1,
                        isYou = true,
                    )
                    AppResult.Success(entry.toDetail())
                }
            }
        }

    override suspend fun leaveTournament(id: String): AppResult<TournamentDetail> =
        synchronized(lock) {
            val entry = entryOrNull(id) ?: return@synchronized failure()
            when {
                entry.status != TournamentStatus.OPEN -> failure()
                entry.creatorId == YOU_ID -> failure()
                else -> {
                    val removed = entry.participants.removeAll { it.isYou }
                    if (removed) AppResult.Success(entry.toDetail()) else failure()
                }
            }
        }

    override suspend fun startTournament(id: String): AppResult<TournamentDetail> =
        synchronized(lock) {
            val entry = entryOrNull(id) ?: return@synchronized failure()
            if (entry.creatorId == YOU_ID && entry.status == TournamentStatus.OPEN) {
                entry.status = TournamentStatus.STARTED
                // FR-TO-03: bracket generated from join order on start.
                if (entry.bracket == null) {
                    entry.bracket = BracketGenerator.generate(joinOrder(entry))
                }
                AppResult.Success(entry.toDetail())
            } else {
                failure()
            }
        }

    override suspend fun cancelTournament(id: String): AppResult<TournamentDetail> =
        synchronized(lock) {
            val entry = entryOrNull(id) ?: return@synchronized failure()
            val cancellable = entry.creatorId == YOU_ID &&
                (entry.status == TournamentStatus.OPEN || entry.status == TournamentStatus.STARTED)
            if (cancellable) {
                entry.status = TournamentStatus.CANCELLED
                AppResult.Success(entry.toDetail())
            } else {
                failure()
            }
        }

    // ------------------------------------------------------------------ helpers

    private fun entryOrNull(id: String): Entry? = entries.firstOrNull { it.id == id }

    private fun failure(): AppResult<TournamentDetail> = AppResult.Failure(AppError.Unknown)

    private fun <T> bracketFailure(): AppResult<T> = AppResult.Failure(AppError.Unknown)

    // ---------------------------------------------------------- SCR-11 bracket

    override suspend fun getBracket(tournamentId: String): AppResult<TournamentBracketView> =
        synchronized(lock) {
            val entry = entryOrNull(tournamentId) ?: return@synchronized bracketFailure()
            AppResult.Success(entry.toBracketView())
        }

    /**
     * FR-TO-04: the organizer reports one unpaired match; [BracketReducer]
     * validates (same rules as the SQL RPC). The final report flips the
     * tournament to FINISHED and records the champion.
     */
    override suspend fun reportResult(
        tournamentId: String,
        matchId: String,
        winnerId: String,
    ): AppResult<TournamentBracketView> = synchronized(lock) {
        val entry = entryOrNull(tournamentId) ?: return@synchronized bracketFailure()
        val bracket = entry.bracket
        if (entry.creatorId != YOU_ID ||
            entry.status != TournamentStatus.STARTED ||
            bracket == null
        ) {
            return@synchronized bracketFailure()
        }
        when (val outcome = BracketReducer.reduce(bracket, matchId, winnerId)) {
            is ReduceOutcome.Ok -> {
                entry.bracket = outcome.state
                if (outcome.state.status == BracketStatus.FINISHED) {
                    entry.status = TournamentStatus.FINISHED
                }
                AppResult.Success(entry.toBracketView())
            }
            is ReduceOutcome.Err -> bracketFailure()
        }
    }

    /** FR-TO-03: bracket seeds follow join (paid_at) order. */
    private fun joinOrder(entry: Entry): List<String> =
        entry.participants.sortedBy { it.joinedAtMillis }.map { it.userId }

    /**
     * Demo helper: play every paired match to completion — the lower seed
     * number always wins, so the champion is the first player in join order.
     */
    private fun playToCompletion(state: BracketState): BracketState {
        var current = state
        while (current.status == BracketStatus.IN_PROGRESS) {
            val match = current.rounds.asSequence()
                .flatMap { it.matches }
                .firstOrNull { m -> m.isPaired && m.winnerId == null } ?: break
            val winner = listOfNotNull(
                match.slotA as? Slot.Player,
                match.slotB as? Slot.Player,
            ).minByOrNull { it.seed } ?: break
            when (val outcome = BracketReducer.reduce(current, match.id, winner.participantId)) {
                is ReduceOutcome.Ok -> current = outcome.state
                is ReduceOutcome.Err -> break
            }
        }
        return current
    }

    /**
     * Rounds projected to display views. OPEN / cancelled tournaments have
     * no bracket yet — they project with empty rounds so the screen can
     * render its "not drawn yet" / cancelled states.
     */
    private fun Entry.toBracketView(): TournamentBracketView {
        val bracketState = bracket
        val byId = participants.associateBy { it.userId }
        val rounds = bracketState?.rounds?.mapIndexed { index, round ->
            BracketRoundView(
                index = index,
                matches = round.matches.map { match ->
                    BracketMatchView(
                        id = match.id,
                        roundIndex = index,
                        slotA = match.slotA.toSlotView(byId),
                        slotB = match.slotB.toSlotView(byId),
                        winnerId = match.winnerId,
                    )
                },
            )
        } ?: emptyList()
        val canReport = creatorId == YOU_ID &&
            status == TournamentStatus.STARTED &&
            bracketState?.status == BracketStatus.IN_PROGRESS
        val yourNextMatchId = rounds
            .flatMap { it.matches }
            .firstOrNull { m ->
                m.winnerId == null && !m.isBye && listOf(m.slotA, m.slotB).any { slot ->
                    slot is BracketSlotView.Seated && slot.player.isYou
                }
            }?.id
        return TournamentBracketView(
            tournamentId = id,
            tournamentName = name,
            tournamentStatus = status,
            bracketStatus = bracketState?.status,
            rounds = rounds,
            canReport = canReport,
            yourNextMatchId = yourNextMatchId,
        )
    }

    private fun Slot.toSlotView(byId: Map<String, TournamentParticipant>): BracketSlotView =
        when (this) {
            is Slot.Bye -> BracketSlotView.Advance
            is Slot.Tbd -> BracketSlotView.Pending
            is Slot.Player -> {
                val participant = byId[participantId]
                BracketSlotView.Seated(
                    BracketPlayer(
                        participantId = participantId,
                        displayName = participant?.displayName ?: participantId,
                        seed = seed,
                        isYou = participantId == YOU_ID,
                    ),
                )
            }
        }

    private fun Entry.isFullLocked(): Boolean = participants.size >= maxParticipants

    private fun Entry.toCard() = TournamentCard(
        id = id,
        name = name,
        format = format,
        participantCount = participants.size,
        maxParticipants = maxParticipants,
        startsAtMillis = startsAtMillis,
        status = status,
    )

    private fun Entry.toDetail() = TournamentDetail(
        id = id,
        name = name,
        description = description,
        rulesText = rulesText,
        format = format,
        startsAtMillis = startsAtMillis,
        status = status,
        maxParticipants = maxParticipants,
        participants = participants.sortedBy { it.joinedAtMillis },
        isCreator = creatorId == YOU_ID,
        youPaired = status == TournamentStatus.STARTED && pairedIds.contains(YOU_ID),
    )

    companion object {
        const val YOU_ID = "you-user"
        private const val JOIN_BASE =1_700_000_000_000L
        private val PLAYER_POOL = listOf(
            "ShadowKop", "TikiMaster", "KanoStriker", "Gegenpress", "False9",
            "NutmegKing", "CalcioLoco", "Panenka", "CruyffTurn", "TopBins",
            "Maestro10", "WingWizard", "TargetMan", "Playmaker", "LowBlock",
            "HighLine",
        )
    }
}
