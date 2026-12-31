package com.arc.app.feature.tournaments.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.arc.app.feature.tournaments.data.ArcChampionsCupSeed

/** Route strings identical to the existing shell destinations. */
object TournamentUiRoutes {
    const val LIST = "tournaments"
    const val CHAMPION_LEAGUE = "tournaments/champion-league"
    const val DETAIL_PATTERN = "tournaments/{id}"
    const val BRACKET_PATTERN = "tournaments/{id}/bracket"
    fun detail(id: String) = "tournaments/$id"
    fun bracket(id: String) = "tournaments/$id/bracket"
}

@Composable
fun S1Host(onNavigate: (String) -> Unit) {
    var s by remember { mutableStateOf(S1State()) }
    S1Screen(
        s,
        { s = s.copy(query = it) },
        { s = s.copy(tab = it) },
    ) {
        onNavigate(TournamentUiRoutes.detail(ArcChampionsCupSeed.TOURNAMENT_ID))
    }
}

@Composable
fun S2Host(tournamentId: String, onBack: () -> Unit, onNavigate: (String) -> Unit) =
    UDetailScreen(onBack = onBack, onNavigate = onNavigate)

@Composable
fun S3Host(tournamentId: String, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    var matchId by remember { mutableStateOf<String?>(null) }
    val detail = matchId?.let { ArcChampionsCupSeed.matchDetail(it) }
    if (detail != null) { UMatchDetailView(detail, onBack = { matchId = null }); return }
    URoot {
        UTopBar("Knockout Bracket", onBack)
        Column(Modifier.fillMaxSize()) {
            UNextMatchBanner()
            UBracketView(ArcChampionsCupSeed.bracket(), ArcChampionsCupSeed.bracketScores(), setOf("r16-4", "qf-2")) { matchId = it }
        }
    }
}

@Composable
fun S4Host(onBack: () -> Unit) = UDetailHub(initialTab = 0, onBack = onBack)
