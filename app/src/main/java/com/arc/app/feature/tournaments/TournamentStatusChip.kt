package com.arc.app.feature.tournaments

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.arc.app.R
import com.arc.app.core.designsystem.ArcColors
import com.arc.app.feature.tournaments.domain.TournamentStatus

/**
 * Shared status chip (SCR-08 list cards + SCR-10 detail header).
 * Colours from the Arc token system (docs/05).
 */
@Composable
fun TournamentStatusChip(status: TournamentStatus, modifier: Modifier = Modifier) {
    val background: Long
    val foreground: Long
    when (status) {
        TournamentStatus.OPEN -> {
            background = ArcColors.ORANGE_300
            foreground = ArcColors.NAVY_900
        }
        TournamentStatus.STARTED -> {
            background = ArcColors.NAVY_700
            foreground = ArcColors.WHITE
        }
        TournamentStatus.FINISHED -> {
            background = ArcColors.GREY_200
            foreground = ArcColors.GREY_900
        }
        TournamentStatus.CANCELLED -> {
            background = ArcColors.GREY_100
            foreground = ArcColors.GREY_600
        }
    }
    val label = when (status) {
        TournamentStatus.OPEN -> stringResource(R.string.tournament_status_open)
        TournamentStatus.STARTED -> stringResource(R.string.tournament_status_started)
        TournamentStatus.FINISHED -> stringResource(R.string.tournament_status_finished)
        TournamentStatus.CANCELLED -> stringResource(R.string.tournament_status_cancelled)
    }
    Surface(
        color = Color(background),
        shape = RoundedCornerShape(50),
        modifier = modifier,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color(foreground),
            modifier = Modifier.padding(horizontal =10.dp, vertical =4.dp),
        )
    }
}
