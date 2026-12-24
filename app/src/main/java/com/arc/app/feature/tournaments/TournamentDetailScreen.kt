package com.arc.app.feature.tournaments

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arc.app.R
import com.arc.app.core.designsystem.ArcColors
import com.arc.app.core.domain.AppError
import com.arc.app.core.domain.ScreenEvent
import com.arc.app.feature.tournaments.domain.CountdownFormat
import com.arc.app.feature.tournaments.domain.StartCountdown
import com.arc.app.feature.tournaments.domain.TournamentDetail
import com.arc.app.feature.tournaments.domain.TournamentStatus

/**
 * SCR-10 — Tournament Detail (docs/04 §C): header (name, status chip,
 * start countdown), meta (format/description/rules), participants grid,
 * phase-dependent action bar (Join/Leave · Start/Cancel · Report result)
 * and the View bracket link. Wrapper owns the ViewModel + events; content
 * is the pure Robolectric-testable surface.
 */
@Composable
fun TournamentDetailScreen(onBack: () -> Unit, onNavigate: (String) -> Unit) {
    val viewModel: TournamentDetailViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is ScreenEvent.Navigate -> onNavigate(event.route)
                is ScreenEvent.ShowMessage -> snackbarHostState.showSnackbar(event.text)
            }
        }
    }

    TournamentDetailContent(
        state = state,
        onIntent = viewModel::onIntent,
        onBack = onBack,
        snackbarHostState = snackbarHostState,
    )
}

@Composable
fun TournamentDetailContent(
    state: TournamentDetailUiState,
    onIntent: (TournamentDetailIntent) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 8.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.detail_back),
                    modifier = Modifier
                        .size(40.dp)
                        .clickable { onBack() }
                        .padding(8.dp),
                )
                Text(
                    text = stringResource(R.string.detail_top_bar),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
        },
        bottomBar = {
            state.detail?.let { detail ->
                ActionBar(detail = detail, onIntent = onIntent)
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize(),
        ) {
            when {
                state.isLoading && state.detail == null -> DetailSkeleton()
                state.error != null -> DetailError(state.error) { onIntent(TournamentDetailIntent.Retry) }
                state.detail == null -> Unit
                else -> DetailBody(state.detail, onIntent)
            }
        }
    }
    if (state.confirmCancel) {
        CancelConfirmDialog(onIntent = onIntent)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailBody(detail: TournamentDetail, onIntent: (TournamentDetailIntent) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Header: name, status chip, countdown.
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = detail.name,
                style = MaterialTheme.typography.headlineSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                TournamentStatusChip(status = detail.status)
                Spacer(modifier = Modifier.width(8.dp))
                CountdownLine(detail)
            }
        }

        // Meta: format + description + rules.
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = formatLabel(detail.format),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (detail.description.isNotBlank()) {
                Text(text = detail.description, style = MaterialTheme.typography.bodyMedium)
            }
            if (detail.rulesText.isNotBlank()) {
                Text(
                    text = stringResource(R.string.detail_rules),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = detail.rulesText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Participants grid (avatars).
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = stringResource(
                    R.string.detail_participants,
                    detail.participantCount,
                    detail.maxParticipants,
                ),
                style = MaterialTheme.typography.titleSmall,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                detail.participants.forEach { participant ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.width(64.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(
                                    if (participant.isYou) Color(ArcColors.ORANGE_300)
                                    else Color(ArcColors.NAVY_700),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = CountdownFormat.initialsOf(participant.displayName),
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(ArcColors.WHITE),
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = participant.displayName,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = if (participant.isYou) Color(ArcColors.ORANGE_300)
                            else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        // View bracket link (SCR-11 stub lands next).
        OutlinedButton(
            onClick = { onIntent(TournamentDetailIntent.ViewBracket) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.detail_bracket))
        }
    }
}

@Composable
private fun CountdownLine(detail: TournamentDetail) {
    val now = remember { System.currentTimeMillis() }
    when (val countdown = CountdownFormat.countdownFor(detail.status, detail.startsAtMillis, now)) {
        is StartCountdown.Until -> {
            val text = if (countdown.days > 0) {
                stringResource(R.string.detail_starts_in_dh, countdown.days, countdown.hours)
            } else {
                stringResource(R.string.detail_starts_in_hm, countdown.hours, countdown.minutes)
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        StartCountdown.StartingSoon -> Text(
            text = stringResource(R.string.detail_starting_soon),
            style = MaterialTheme.typography.bodySmall,
            color = Color(ArcColors.ORANGE_300),
        )
        StartCountdown.UnderWay -> Text(
            text = stringResource(R.string.detail_underway),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        StartCountdown.Hidden -> Unit
    }
}

/**
 * Phase-dependent action bar (docs/04 SCR-10 "States by phase"):
 * Open → Join/Leave (participant) or Start/Cancel (organizer);
 * Started → Report result (paired participants, inert until SCR-11/12);
 * Finished/Cancelled → no actions (bracket link lives in the body).
 */
@Composable
private fun ActionBar(detail: TournamentDetail, onIntent: (TournamentDetailIntent) -> Unit) {
    val buttons: (@Composable () -> Unit)? = when {
        detail.status == TournamentStatus.OPEN && detail.isCreator -> {
            {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Button(
                        onClick = { onIntent(TournamentDetailIntent.Start) },
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.detail_start)) }
                    OutlinedButton(
                        onClick = { onIntent(TournamentDetailIntent.RequestCancel) },
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.detail_cancel)) }
                }
            }
        }
        detail.status == TournamentStatus.OPEN && !detail.isCreator -> {
            {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (detail.youJoined) {
                        OutlinedButton(
                            onClick = { onIntent(TournamentDetailIntent.Leave) },
                            modifier = Modifier.weight(1f),
                        ) { Text(stringResource(R.string.detail_leave)) }
                    } else {
                        Button(
                            onClick = { onIntent(TournamentDetailIntent.Join) },
                            enabled = !detail.isFull,
                            modifier = Modifier.weight(1f),
                        ) { Text(stringResource(R.string.detail_join)) }
                        if (detail.isFull) {
                            Text(
                                text = stringResource(R.string.detail_full),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
        detail.status == TournamentStatus.STARTED && detail.youJoined && detail.youPaired -> {
            {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                ) {
                    OutlinedButton(
                        onClick = { onIntent(TournamentDetailIntent.ReportResult) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.detail_report)) }
                }
            }
        }
        else -> null
    }

    if (buttons != null) {
        Surface(shadowElevation = 8.dp) {
            buttons()
        }
    }
}

@Composable
private fun CancelConfirmDialog(onIntent: (TournamentDetailIntent) -> Unit) {
    AlertDialog(
        onDismissRequest = { onIntent(TournamentDetailIntent.DismissCancel) },
        title = { Text(stringResource(R.string.detail_cancel_title)) },
        text = { Text(stringResource(R.string.detail_cancel_body)) },
        confirmButton = {
            TextButton(onClick = { onIntent(TournamentDetailIntent.ConfirmCancel) }) {
                Text(stringResource(R.string.detail_cancel_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = { onIntent(TournamentDetailIntent.DismissCancel) }) {
                Text(stringResource(R.string.detail_cancel_keep))
            }
        },
    )
}

@Composable
private fun DetailError(error: AppError, onRetry: () -> Unit) {
    val message = when (error) {
        AppError.Network -> stringResource(R.string.error_network)
        else -> stringResource(R.string.error_generic)
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )
        OutlinedButton(onClick = onRetry, modifier = Modifier.padding(top = 16.dp)) {
            Text(stringResource(R.string.tournaments_retry))
        }
    }
}

@Composable
private fun DetailSkeleton() {
    val transition = rememberInfiniteTransition(label = "detail-skeleton")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(700),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "skeleton-alpha",
    )
    Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = alpha)),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(96.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = alpha)),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = alpha)),
        )
    }
}

@Composable
private fun formatLabel(format: String): String = when (format) {
    "single_elimination" -> stringResource(R.string.format_single_elimination)
    else -> format
}
