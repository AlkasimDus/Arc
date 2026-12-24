package com.arc.app.feature.friendmatch.ui.requests

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.arc.app.feature.friendmatch.ui.common.FmAsyncContent
import com.arc.app.feature.friendmatch.ui.common.FmCountdownHint
import com.arc.app.feature.friendmatch.ui.common.FmErrorBanner
import com.arc.app.feature.friendmatch.ui.common.FmLiveAnnouncement
import com.arc.app.feature.friendmatch.ui.common.FmMinTouchTarget
import com.arc.app.feature.friendmatch.ui.common.FmPrimaryButton
import com.arc.app.feature.friendmatch.ui.common.FmRulesSummary
import com.arc.app.feature.friendmatch.ui.common.FmSecondaryButton
import com.arc.app.feature.friendmatch.ui.common.FmStatusChip
import com.arc.app.feature.friendmatch.ui.common.FmStatusTone
import com.arc.app.ui.components.ArcFilterChip
import com.arc.app.feature.friendmatch.ui.common.FmTopBar
import com.arc.app.feature.friendmatch.ui.common.MatchRequestCardUi
import com.arc.app.feature.friendmatch.ui.common.SeriesFormatUi
import com.arc.app.feature.friendmatch.ui.common.TeamTypeUi
import com.arc.app.feature.friendmatch.ui.common.RequestStatusUi

/**
 * ARC-29 — match request browse/create/accept. The request owner is host for
 * request-created sessions; exactly one acceptor wins (server-enforced).
 */
@Composable
fun RequestsContent(
    state: RequestsUiState,
    currentUserId: String?,
    seriesEnabled: Boolean,
    nowMillis: Long = System.currentTimeMillis(),
    onIntent: (RequestsIntent) -> Unit,
    onCreate: (MatchRequestDraft) -> Unit,
    onAccept: (String) -> Unit,
    onCancel: (String) -> Unit,
    onBack: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        FmTopBar(
            title = "Match requests",
            onBack = onBack,
            trailing = {
                FmSecondaryButton(
                    text = if (state.createDraft != null) "Close" else "Post request",
                    onClick = {
                        onIntent(if (state.createDraft != null) RequestsIntent.CloseCreate else RequestsIntent.OpenCreate)
                    },
                )
            },
        )
        FmLiveAnnouncement(state.announcement)
        state.inlineFailure?.let { FmErrorBanner(failure = it, onRetry = { onIntent(RequestsIntent.Refresh) }) }

        val draft = state.createDraft
        if (draft != null) {
            CreateRequestForm(
                draft = draft,
                seriesEnabled = seriesEnabled,
                isSubmitting = state.isCreating,
                onIntent = onIntent,
                onSubmit = { onCreate(draft) },
            )
        } else {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FmSecondaryButton(
                    text = "All formats",
                    onClick = { onIntent(RequestsIntent.SetFormat(null)) },
                    enabled = state.filters.seriesFormat != null,
                )
                val formats = if (seriesEnabled) SeriesFormatUi.entries else listOf(SeriesFormatUi.SINGLE)
                formats.forEach { format ->
                    FmSecondaryButton(
                        text = format.wire,
                        onClick = { onIntent(RequestsIntent.SetFormat(format)) },
                        enabled = state.filters.seriesFormat != format,
                    )
                }
            }
            FmAsyncContent(
                isLoading = state.isLoading && state.requests.isEmpty(),
                items = state.requests,
                emptyTitle = "No open requests",
                emptyBody = "Post a match request to challenge an opponent.",
                emptyActionLabel = "Post request",
                onEmptyAction = { onIntent(RequestsIntent.OpenCreate) },
            ) {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(items = state.requests, key = { it.requestId }) { request ->
                        RequestCard(
                            request = request,
                            isMine = request.requester.userId == currentUserId,
                            isAccepting = state.acceptingRequestId == request.requestId,
                            nowMillis = nowMillis,
                            onAccept = { onAccept(request.requestId) },
                            onCancel = { onCancel(request.requestId) },
                        )
                    }
                    item {
                        if (state.nextCursor != null) {
                            FmSecondaryButton(
                                text = "Load more requests",
                                onClick = { onIntent(RequestsIntent.LoadMore) },
                                enabled = !state.isLoading,
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateRequestForm(
    draft: MatchRequestDraft,
    seriesEnabled: Boolean,
    isSubmitting: Boolean,
    onIntent: (RequestsIntent) -> Unit,
    onSubmit: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Series format", style = MaterialTheme.typography.titleMedium)
        val formats = if (seriesEnabled) SeriesFormatUi.entries else listOf(SeriesFormatUi.SINGLE)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            formats.forEach { format ->
                ArcFilterChip(
                    label = format.wire,
                    selected = draft.seriesFormat == format,
                    onClick = { onIntent(RequestsIntent.SetDraft(draft.copy(seriesFormat = format))) },
                    modifier = Modifier.testTag("create_request_format_${format.name.lowercase()}"),
                )
            }
        }
        Text("Team type", style = MaterialTheme.typography.titleMedium)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            TeamTypeUi.entries.forEach { team ->
                ArcFilterChip(
                    label = team.wire.replace('_', ' '),
                    selected = draft.teamType == team,
                    onClick = { onIntent(RequestsIntent.SetDraft(draft.copy(teamType = team))) },
                    modifier = Modifier.testTag("create_request_team_${team.name.lowercase()}"),
                )
            }
        }
        Text("TTL: ${draft.ttlMinutes} minutes", style = MaterialTheme.typography.titleMedium)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            listOf(5, 15, 30).forEach { ttl ->
                ArcFilterChip(
                    label = "$ttl min",
                    selected = draft.ttlMinutes == ttl,
                    onClick = { onIntent(RequestsIntent.SetDraft(draft.copy(ttlMinutes = ttl))) },
                    modifier = Modifier.testTag("create_request_ttl_$ttl"),
                )
            }
        }
        Text("Match length", style = MaterialTheme.typography.titleMedium)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            listOf(5, 10, 15).forEach { length ->
                ArcFilterChip(
                    label = "$length min",
                    selected = draft.rules.matchLengthMinutes == length,
                    onClick = {
                        onIntent(RequestsIntent.SetDraft(draft.copy(rules = draft.rules.copy(matchLengthMinutes = length))))
                    },
                    modifier = Modifier.testTag("create_request_length_$length"),
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
                checked = draft.rules.extraTime,
                onCheckedChange = { onIntent(RequestsIntent.SetDraft(draft.copy(rules = draft.rules.copy(extraTime = it)))) },
            )
            Text("Extra time")
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
                checked = draft.rules.penalties,
                onCheckedChange = { onIntent(RequestsIntent.SetDraft(draft.copy(rules = draft.rules.copy(penalties = it)))) },
            )
            Text("Penalties")
        }
        Text("Max substitutions: ${draft.rules.maxSubstitutions}", style = MaterialTheme.typography.titleMedium)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            (0..5).forEach { count ->
                ArcFilterChip(
                    label = "$count",
                    selected = draft.rules.maxSubstitutions == count,
                    onClick = {
                        onIntent(RequestsIntent.SetDraft(draft.copy(rules = draft.rules.copy(maxSubstitutions = count))))
                    },
                    a11yLabel = "Maximum substitutions: $count",
                    modifier = Modifier.testTag("create_request_max_subs_$count"),
                )
            }
        }
        FmPrimaryButton(
            text = if (isSubmitting) "Posting…" else "Post request",
            onClick = onSubmit,
            enabled = !isSubmitting,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun RequestCard(
    request: MatchRequestCardUi,
    isMine: Boolean,
    isAccepting: Boolean,
    nowMillis: Long,
    onAccept: () -> Unit,
    onCancel: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (isMine) "Your request" else request.requester.displayName.ifBlank { "Arc player" },
                    style = MaterialTheme.typography.titleMedium,
                )
                FmStatusChip(
                    label = request.status.wire,
                    tone = if (request.status == RequestStatusUi.OPEN) {
                        FmStatusTone.POSITIVE
                    } else {
                        FmStatusTone.NEUTRAL
                    },
                )
            }
            Spacer(Modifier.height(6.dp))
            FmRulesSummary(
                seriesFormat = request.seriesFormat,
                teamType = request.teamType,
                rules = request.rules,
                region = request.region,
                language = request.language,
                expiresAt = request.expiresAt,
                nowMillis = nowMillis,
            )
            FmCountdownHint(expiresAt = request.expiresAt, prefix = "Expires in", nowMillis = nowMillis)
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            if (isMine) {
                FmSecondaryButton(
                    text = "Cancel request",
                    onClick = onCancel,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                FmPrimaryButton(
                    text = if (isAccepting) "Accepting…" else "Accept & play",
                    onClick = onAccept,
                    enabled = !isAccepting,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
