package com.arc.app.feature.tournaments

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Card
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arc.app.R
import com.arc.app.core.designsystem.ArcColors
import com.arc.app.core.designsystem.ArcEmptyState
import com.arc.app.core.domain.AppError
import com.arc.app.core.domain.ScreenEvent
import com.arc.app.feature.tournaments.domain.TournamentCard
import com.arc.app.feature.tournaments.domain.TournamentFilter
import com.arc.app.feature.tournaments.domain.TournamentStatus
import java.text.DateFormat
import java.util.Date

/**
 * SCR-08 — Tournament list (docs/04 §C): Open/Mine tabs, cards with
 * participants bar + status chip, Create FAB, distinct empties, skeleton
 * loading, retryable error. Wrapper owns the ViewModel; [TournamentsContent]
 * is the pure, Robolectric-testable surface.
 */
@Composable
fun TournamentsScreen(onNavigate: (String) -> Unit) {
    val viewModel: TournamentListViewModel = hiltViewModel()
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
    // Initial load + refresh on every (re)entry — e.g. back from detail after joining.
    LaunchedEffect(Unit) { viewModel.onIntent(TournamentListIntent.Refresh) }

    TournamentsContent(
        state = state,
        onIntent = viewModel::onIntent,
        snackbarHostState = snackbarHostState,
    )
}

/** Pure screen surface: all inputs passed in — no Hilt, no network (test seam). */
@Composable
fun TournamentsContent(
    state: TournamentListUiState,
    onIntent: (TournamentListIntent) -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        // SCR-09: no Create FAB — creation is admin-only; users enter the
        // Arc Champion League through the featured banner below.
    ) { innerPadding ->
        Column(modifier = Modifier.padding(innerPadding)) {
            Text(
                text = stringResource(R.string.nav_tournaments),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )
            PrimaryTabRow(selectedTabIndex = state.activeFilter.ordinal) {
                Tab(
                    selected = state.activeFilter == TournamentFilter.OPEN,
                    onClick = { onIntent(TournamentListIntent.SwitchTab(TournamentFilter.OPEN)) },
                    text = { Text(stringResource(R.string.tournaments_tab_open)) },
                )
                Tab(
                    selected = state.activeFilter == TournamentFilter.MINE,
                    onClick = { onIntent(TournamentListIntent.SwitchTab(TournamentFilter.MINE)) },
                    text = { Text(stringResource(R.string.tournaments_tab_mine)) },
                )
            }
            if (state.activeFilter == TournamentFilter.OPEN) {
                ChampionLeagueBanner { onIntent(TournamentListIntent.OpenChampionLeague) }
            }
            when {
                state.isLoading && state.tournaments.isEmpty() -> TournamentSkeletons()
                state.error != null -> ErrorRetry(state.error) { onIntent(TournamentListIntent.Retry) }
                state.tournaments.isEmpty() -> EmptyTab(state.activeFilter) {
                    onIntent(TournamentListIntent.OpenChampionLeague)
                }
                else -> TournamentList(state.tournaments) { id ->
                    onIntent(TournamentListIntent.OpenTournament(id))
                }
            }
        }
    }
}

@Composable
private fun TournamentList(
    tournaments: List<TournamentCard>,
    onOpen: (String) -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(tournaments, key = { it.id }) { card ->
            TournamentCardItem(card = card, onClick = { onOpen(card.id) })
        }
    }
}

@Composable
private fun TournamentCardItem(
    card: TournamentCard,
    onClick: () -> Unit,
) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = card.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                TournamentStatusChip(status = card.status)
            }
            Text(
                text = formatLabel(card.format),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                LinearProgressIndicator(
                    progress = {
                        if (card.maxParticipants == 0) 0f
                        else card.participantCount.toFloat() / card.maxParticipants
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp)),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(
                        R.string.tournaments_participants,
                        card.participantCount,
                        card.maxParticipants,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            card.startsAtMillis?.let { millis ->
                val formatted = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                    .format(Date(millis))
                Text(
                    text = stringResource(R.string.tournaments_starts, formatted),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun formatLabel(format: String): String = when (format) {
    "single_elimination" -> stringResource(R.string.format_single_elimination)
    else -> format
}

/** SCR-09 featured entry — the only way users reach the Arc Champion League. */
@Composable
private fun ChampionLeagueBanner(onOpen: () -> Unit) {
    Card(
        onClick = onOpen,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal =16.dp, vertical =8.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(R.string.cl_banner_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(R.string.cl_banner_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EmptyTab(filter: TournamentFilter, onCreate: () -> Unit) {
    when (filter) {
        TournamentFilter.OPEN -> ArcEmptyState(
            icon = Icons.Filled.Star,
            title = stringResource(R.string.empty_open_title),
            body = stringResource(R.string.empty_open_body),
            actionLabel = stringResource(R.string.empty_cta_create),
            onAction = onCreate,
        )
        TournamentFilter.MINE -> ArcEmptyState(
            icon = Icons.Filled.Person,
            title = stringResource(R.string.empty_mine_title),
            body = stringResource(R.string.empty_mine_body),
            actionLabel = stringResource(R.string.empty_cta_create),
            onAction = onCreate,
        )
    }
}

@Composable
private fun ErrorRetry(error: AppError, onRetry: () -> Unit) {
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
private fun TournamentSkeletons() {
    val transition = rememberInfiniteTransition(label = "skeleton")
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
        repeat(3) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(116.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = alpha),
                    ),
            )
        }
    }
}
