package com.arc.app.feature.friendmatch.ui.requests

import com.arc.app.feature.friendmatch.ui.common.FriendMatchFailure
import com.arc.app.feature.friendmatch.ui.common.FriendMatchFilters
import com.arc.app.feature.friendmatch.ui.common.MatchRequestCardUi
import com.arc.app.feature.friendmatch.ui.common.MatchRulesUi
import com.arc.app.feature.friendmatch.ui.common.PageUi
import com.arc.app.feature.friendmatch.ui.common.SeriesFormatUi
import com.arc.app.feature.friendmatch.ui.common.TeamTypeUi

/** ARC-29 — match request create/browse/accept state. */
data class MatchRequestDraft(
    val seriesFormat: SeriesFormatUi = SeriesFormatUi.SINGLE,
    val teamType: TeamTypeUi = TeamTypeUi.DREAM_TEAM,
    val region: String? = null,
    val language: String? = null,
    val ttlMinutes: Int = 15,
    val rules: MatchRulesUi = MatchRulesUi(),
)

data class RequestsUiState(
    val filters: FriendMatchFilters = FriendMatchFilters(),
    val requests: List<MatchRequestCardUi> = emptyList(),
    val nextCursor: String? = null,
    val isLoading: Boolean = false,
    val isCreating: Boolean = false,
    val createDraft: MatchRequestDraft? = null,
    val acceptingRequestId: String? = null,
    val acceptIdempotencyKey: String? = null,
    val inlineFailure: FriendMatchFailure? = null,
    val announcement: String? = null,
)

sealed interface RequestsIntent {
    data object Load : RequestsIntent
    data object Refresh : RequestsIntent
    data object LoadMore : RequestsIntent
    data class SetFormat(val format: SeriesFormatUi?) : RequestsIntent
    data class SetTeamType(val teamType: TeamTypeUi?) : RequestsIntent
    data object OpenCreate : RequestsIntent
    data object CloseCreate : RequestsIntent
    data class SetDraft(val draft: MatchRequestDraft) : RequestsIntent
    data class Create(val idempotencyKey: String, val draft: MatchRequestDraft? = null) : RequestsIntent
    data class Accept(val requestId: String, val idempotencyKey: String) : RequestsIntent
    data class Cancel(val requestId: String, val idempotencyKey: String) : RequestsIntent
    data class RequestsLoaded(val page: PageUi<MatchRequestCardUi>, val append: Boolean) : RequestsIntent
    data class RequestCreated(val request: MatchRequestCardUi) : RequestsIntent
    data class RequestCanceled(val request: MatchRequestCardUi) : RequestsIntent
    data object ActionFinished : RequestsIntent
    data class ActionFailed(val failure: FriendMatchFailure) : RequestsIntent
}

fun validateRequestDraft(draft: MatchRequestDraft): Map<String, String> = buildMap {
    if (draft.ttlMinutes !in 5..30) put("ttl", "Request lifetime must be between 5 and 30 minutes.")
    if (draft.rules.matchLengthMinutes !in setOf(5, 10, 15)) put("length", "Match length must be 5, 10, or 15 minutes.")
    if (draft.rules.maxSubstitutions !in 0..5) put("subs", "Substitutions must be between 0 and 5.")
}

fun reduceRequests(state: RequestsUiState, intent: RequestsIntent): RequestsUiState = when (intent) {
    RequestsIntent.Load -> state.copy(isLoading = true, nextCursor = null, inlineFailure = null)
    RequestsIntent.Refresh -> state.copy(
        isLoading = true,
        nextCursor = null,
        inlineFailure = null,
        announcement = "Refreshing requests",
    )
    RequestsIntent.LoadMore -> if (state.nextCursor == null) state else state.copy(isLoading = true)
    is RequestsIntent.SetFormat -> state.copy(
        filters = state.filters.copy(seriesFormat = intent.format),
        requests = emptyList(),
        nextCursor = null,
        isLoading = true,
    )
    is RequestsIntent.SetTeamType -> state.copy(
        filters = state.filters.copy(teamType = intent.teamType),
        requests = emptyList(),
        nextCursor = null,
        isLoading = true,
    )
    RequestsIntent.OpenCreate -> state.copy(createDraft = MatchRequestDraft(), inlineFailure = null)
    RequestsIntent.CloseCreate -> state.copy(createDraft = null)
    is RequestsIntent.SetDraft -> state.copy(createDraft = intent.draft)
    is RequestsIntent.Create -> {
        val draft = intent.draft ?: state.createDraft
        val errors = draft?.let { validateRequestDraft(it) }.orEmpty()
        when {
            draft == null -> state
            errors.isNotEmpty() -> state.copy(announcement = "Check the request settings")
            state.isCreating -> state
            else -> state.copy(isCreating = true, inlineFailure = null, announcement = "Posting request")
        }
    }
    is RequestsIntent.Accept -> if (state.acceptingRequestId != null) state else state.copy(
        acceptingRequestId = intent.requestId,
        acceptIdempotencyKey = intent.idempotencyKey,
        inlineFailure = null,
    )
    is RequestsIntent.Cancel -> state.copy(inlineFailure = null)
    is RequestsIntent.RequestsLoaded -> state.copy(
        requests = if (intent.append) state.requests + intent.page.items else intent.page.items,
        nextCursor = intent.page.nextCursor,
        isLoading = false,
        inlineFailure = null,
    )
    is RequestsIntent.RequestCreated -> state.copy(
        isCreating = false,
        createDraft = null,
        announcement = "Match request posted",
    )
    is RequestsIntent.RequestCanceled -> state.copy(
        requests = state.requests.map { if (it.requestId == intent.request.requestId) intent.request else it },
        announcement = "Match request canceled",
    )
    RequestsIntent.ActionFinished -> state.copy(
        isCreating = false,
        acceptingRequestId = null,
        acceptIdempotencyKey = null,
        inlineFailure = null,
    )
    is RequestsIntent.ActionFailed -> state.copy(
        isCreating = false,
        acceptingRequestId = null,
        acceptIdempotencyKey = null,
        inlineFailure = intent.failure,
        // REQUEST_TAKEN / ROOM_EXPIRED require a fresh server snapshot.
        isLoading = true,
        announcement = "Request action failed",
    )
}
