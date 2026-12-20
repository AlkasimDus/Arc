package com.arc.app.feature.tournaments

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arc.app.R
import com.arc.app.core.designsystem.ArcColors
import com.arc.app.feature.tournaments.domain.bracket.BracketLabels
import com.arc.app.feature.tournaments.domain.bracket.BracketMatchView
import com.arc.app.feature.tournaments.domain.bracket.BracketSlotView
import com.arc.app.feature.tournaments.domain.bracket.BracketStatus
import com.arc.app.feature.tournaments.domain.bracket.TournamentBracketView

/**
 * SCR-11 — UEFA-style bracket ladder (docs/04:67): horizontally scrollable
 * single elimination, columns = rounds, match pills with seed + crest code,
 * organizer "Report result" per match, "YOUR NEXT MATCH" auto-highlight,
 * byes as "Advance", empty/loading states. Structure mirrors the UEFA.com
 * bracket view; colors are the official Arc palette only.
 */
@Composable
fun TournamentBracketScreen(
    tournamentId: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: TournamentBracketViewModel = hiltViewModel()
    LaunchedEffect(tournamentId) { viewModel.load(tournamentId) }
    val state by viewModel.state.collectAsStateWithLifecycle()

    TournamentBracketContent(
        state = state,
        onAction = viewModel::onAction,
        onReport = viewModel::openReport,
        onPick = viewModel::reportPick,
        onBack = onBack,
        modifier = modifier,
    )
}

@Composable
fun TournamentBracketContent(
    state: TournamentBracketState,
    onAction: (TournamentBracketAction) -> Unit,
    onReport: (String) -> Unit,
    onPick: (matchId: String, winnerId: String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal =4.dp, vertical =8.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.detail_back),
                    modifier = Modifier
                        .size(40.dp)
                        .clickable { onBack() }
                        .padding(8.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.bracket_title),
                    style = MaterialTheme.typography.titleLarge,
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize(),
        ) {
            when {
                state.isLoading && state.view == null -> BracketLoading()
                state.error -> BracketError { onAction(TournamentBracketAction.Retry) }
                state.view == null -> BracketLoading()
                else -> BracketBody(
                    view = state.view,
                    onReport = onReport,
                )
            }
        }
    }

    // Organizer report dialog (FR-TO-04).
    val view = state.view
    val dialogMatchId = state.dialogMatchId
    if (view != null && dialogMatchId != null) {
        val match = view.rounds
            .flatMap { it.matches }
            .firstOrNull { it.id == dialogMatchId }
        if (match != null) {
            UefaReportDialog(
                card = match.toCard(canReport = view.canReport, yourNextId = view.yourNextMatchId),
                onPick = { winnerId -> onPick(match.id, winnerId) },
                onDismiss = { onAction(TournamentBracketAction.DialogDismiss) },
            )
        }
    }
}

@Composable
private fun BracketLoading() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
    ) {
        CircularProgressIndicator()
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.bracket_loading),
            style = MaterialTheme.typography.bodyMedium,
            color = Color(ArcColors.GREY_600),
        )
    }
}

@Composable
private fun BracketError(onRetry: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
    ) {
        Text(
            text = stringResource(R.string.bracket_error),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        TextButton(onClick = onRetry) {
            Text(stringResource(R.string.bracket_retry))
        }
    }
}

@Composable
private fun BracketBody(
    view: TournamentBracketView,
    onReport: (String) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        // Header: tournament name + status.
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal =16.dp, vertical =10.dp),
        ) {
            Text(
                text = view.tournamentName,
                style = MaterialTheme.typography.headlineSmall,
                maxLines =2,
                overflow = TextOverflow.Ellipsis,
            )
            TournamentStatusChip(status = view.tournamentStatus)
        }

        if (!view.hasBracket) {
            BracketEmptyState(view)
            return
        }

        if (view.bracketStatus == BracketStatus.FINISHED) {
            view.championName()?.let { champion ->
                Box(modifier = Modifier.padding(horizontal =16.dp)) {
                    UefaChampionBanner(name = champion)
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
        }

        // UEFA board: navy canvas, horizontally scrollable round columns.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(ArcColors.NAVY_900)),
        ) {
            UefaBracketCanvas(
                columns = view.toUefaColumns(),
                onReport = onReport,
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(16.dp),
            )
        }
    }
}

@Composable
private fun BracketEmptyState(view: TournamentBracketView) {
    val cancelled = view.tournamentStatus ==
        com.arc.app.feature.tournaments.domain.TournamentStatus.CANCELLED
    val heading = if (cancelled) {
        stringResource(R.string.bracket_cancelled_heading)
    } else {
        stringResource(R.string.bracket_empty_heading)
    }
    val body = if (cancelled) {
        stringResource(R.string.bracket_cancelled)
    } else {
        stringResource(R.string.bracket_empty)
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
    ) {
        Text(
            text = heading,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = Color(ArcColors.GREY_600),
            textAlign = TextAlign.Center,
        )
    }
}

// ------------------------------------------------------------ presentation mapping

private fun TournamentBracketView.toUefaColumns(): List<UefaBracketColumn> =
    rounds.map { round ->
        UefaBracketColumn(
            title = BracketLabels.roundTitle(round.matches.size),
            matches = round.matches.map { it.toCard(canReport, yourNextMatchId) },
        )
    }

private fun BracketMatchView.toCard(
    canReport: Boolean,
    yourNextId: String?,
): UefaMatchCard = UefaMatchCard(
    id = id,
    sideA = slotA.toSide(winnerId),
    sideB = slotB.toSide(winnerId),
    isReportable = canReport && isReportable,
    isYourNext = id == yourNextId,
)

private fun BracketSlotView.toSide(winnerId: String?): UefaSide = when (this) {
    is BracketSlotView.Seated -> UefaSide(
        participantId = player.participantId,
        name = player.displayName,
        seed = player.seed,
        isYou = player.isYou,
        isWinner = winnerId == player.participantId,
        kind = UefaSideKind.SEATED,
    )
    is BracketSlotView.Advance -> UefaSide(
        participantId = null,
        name = "",
        seed =0,
        isYou = false,
        isWinner = false,
        kind = UefaSideKind.ADVANCE,
    )
    is BracketSlotView.Pending -> UefaSide(
        participantId = null,
        name = "",
        seed =0,
        isYou = false,
        isWinner = false,
        kind = UefaSideKind.PENDING,
    )
}

private fun TournamentBracketView.championName(): String? {
    val finalMatch = rounds.lastOrNull()?.matches?.firstOrNull() ?: return null
    val winnerId = finalMatch.winnerId ?: return null
    return listOf(finalMatch.slotA, finalMatch.slotB)
        .filterIsInstance<BracketSlotView.Seated>()
        .firstOrNull { it.player.participantId == winnerId }
        ?.player
        ?.displayName
}
