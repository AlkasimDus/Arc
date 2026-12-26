package com.arc.app.feature.tournaments.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.arc.app.feature.tournaments.domain.*
import java.text.DateFormat
import java.util.Date

enum class UIPhase { LOADING, EMPTY, ERROR, OFFLINE, POPULATED }
enum class S1Sort { START, PARTICIPANTS, NAME }
data class S1State(val tab: TournamentTab = TournamentTab.OPEN, val result: TournamentResult<List<Tournament>>? = null,
    val sort: S1Sort = S1Sort.START, val status: TournamentStatus? = null, val sheet: Boolean = false)
fun s1Data(s: S1State): List<Tournament> {
    val all = (s.result as? TournamentResult.Success)?.data ?: (s.result as? TournamentResult.OfflineCached)?.data ?: emptyList()
    val scoped = if (s.tab == TournamentTab.OPEN) all.filter { it.status == TournamentStatus.OPEN }
    else all.filter { it.isOrganizer || it.isParticipant }
    val filtered = scoped.filter { s.status == null || it.status == s.status }
    return when (s.sort) {
        S1Sort.START -> filtered.sortedBy { it.startsAt ?: Long.MAX_VALUE }
        S1Sort.PARTICIPANTS -> filtered.sortedByDescending { it.participantCount }
        S1Sort.NAME -> filtered.sortedBy { it.name }
    }
}
fun s1Phase(s: S1State) = when (s.result) {
    null -> UIPhase.LOADING; is TournamentResult.Error -> UIPhase.ERROR
    is TournamentResult.OfflineCached -> if (s1Data(s).isEmpty()) UIPhase.EMPTY else UIPhase.OFFLINE
    is TournamentResult.Success -> if (s1Data(s).isEmpty()) UIPhase.EMPTY else UIPhase.POPULATED
}
enum class S2Dlg { CANCEL, JOIN, LEAVE, START }
data class S2State(val result: TournamentResult<Tournament>? = null, val participants: List<Participant> = emptyList(),
    val now: Long = 0L, val tab: Tab? = null, val dialog: S2Dlg? = null)

/** S1 — Tournament List (SCR-08): Open/Mine, cards, Champion League CTA, no create form. */
@Composable
fun S1Screen(s: S1State, onTab: (TournamentTab) -> Unit, onOpen: (String) -> Unit, onLeague: () -> Unit,
             onRetry: () -> Unit, onSheet: (Boolean) -> Unit, onSort: (S1Sort) -> Unit, onStatus: (TournamentStatus?) -> Unit) {
    val m = LocalTMetrics.current; val phase = s1Phase(s)
    TRoot {
        TColumn {
            TTopBar("Tournaments", actionLabel = "Filter and sort tournaments", onAction = { onSheet(true) })
            TTabs(listOf("Open", "Mine"), s.tab.ordinal) { onTab(if (it == 0) TournamentTab.OPEN else TournamentTab.MINE) }
            if (phase == UIPhase.OFFLINE) TOffline()
            when (phase) {
                UIPhase.LOADING -> TSkeleton(3, m.v(116.dp, 96.dp))
                UIPhase.ERROR -> TError(tError((s.result as TournamentResult.Error).code, (s.result as TournamentResult.Error).message), onRetry)
                UIPhase.EMPTY -> TEmptyBox(
                    if (s.tab == TournamentTab.OPEN) "No open tournaments" else "Nothing here yet",
                    if (s.tab == TournamentTab.OPEN) "New brackets appear here as organizers open them." else "Tournaments you join will show up here.",
                    if (s.tab == TournamentTab.OPEN) "Join the Champion League" else "Explore open tournaments",
                    if (s.tab == TournamentTab.OPEN) onLeague else { { onTab(TournamentTab.OPEN) } },
                )
                UIPhase.OFFLINE, UIPhase.POPULATED -> LazyColumn(
                    contentPadding = PaddingValues(TS.Lg, TS.Md), verticalArrangement = Arrangement.spacedBy(TS.Md)) {
                    item { TLeagueEntry(onLeague) }
                    items(s1Data(s), key = { it.id }) { TCardItem(it, m) { onOpen(it.id) } }
                }
            }
        }
    }
    if (s.sheet) TSheet("Filter and sort", { onSheet(false) }) {
        THeading("Sort by")
        listOf(S1Sort.START to "Start time", S1Sort.PARTICIPANTS to "Most participants", S1Sort.NAME to "Name A–Z").forEach { (k, l) ->
            TRow(l, s.sort == k) { onSort(k); onSheet(false) }
        }
        Spacer(Modifier.height(TS.Lg)); THeading("Status")
        listOf(null to "All statuses", TournamentStatus.OPEN to "Open", TournamentStatus.STARTED to "Started").forEach { (k, l) ->
            TRow(l, s.status == k) { onStatus(k); onSheet(false) }
        }
    }
}
@Composable private fun TLeagueEntry(onOpen: () -> Unit) {
    Box(Modifier.fillMaxWidth().heightIn(96.dp).clip(RoundedCornerShape(16.dp)).background(TC.O500)
        .clickable(onClick = onOpen).semantics(mergeDescendants = true) { role = Role.Button; contentDescription = "Arc Champion League" }
        .padding(TS.Lg)) {
        Column(verticalArrangement = Arrangement.spacedBy(TS.Xs)) {
            Box(Modifier.width(32.dp).height(3.dp).background(TC.White))
            Text("Arc Champion League", style = TT.T3, color = TC.White)
            Text("36 clubs · W3 / D1 / L0 · League + UCL-style knockout", style = TT.B2, color = TC.White.copy(alpha = 0.9f))
            Text("Enter the season  →", style = TT.L, color = TC.White, modifier = Modifier.padding(top = TS.Xs))
        }
    }
}
@Composable private fun TCardItem(t: Tournament, m: TMetrics, onClick: () -> Unit) = TCard(onClick) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(t.name, style = TT.T3, color = TC.G900, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(TS.Sm)); TChip(t.status)
    }
    Spacer(Modifier.height(m.v(6.dp, 4.dp)))
    Text(tFormat(t.format), style = TT.B2, color = TC.G600)
    Spacer(Modifier.height(TS.Md))
    Row(verticalAlignment = Alignment.CenterVertically) {
        LinearProgressIndicator({ if (t.maxParticipants <= 0) 0f else (t.participantCount.toFloat() / t.maxParticipants).coerceIn(0f, 1f) },
            Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp)), color = TC.O500, trackColor = TC.G200)
        Spacer(Modifier.width(TS.Md)); Text("${t.participantCount}/${t.maxParticipants}", style = TT.TabL, color = TC.G900)
    }
    t.startsAt?.let {
        Spacer(Modifier.height(TS.Sm))
        Text("Starts " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it)), style = TT.TabCap, color = TC.G600)
    }
}
@Composable internal fun TEmptyBox(title: String, body: String, cta: String, onCta: () -> Unit) = Column(
    Modifier.fillMaxSize().padding(TS.Huge), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
    Text(title, style = TT.T2, color = TC.G900); Spacer(Modifier.height(TS.Sm))
    Text(body, style = TT.B2, color = TC.G600, textAlign = TextAlign.Center)
    Spacer(Modifier.height(TS.Xl)); TPrimary(cta, onCta)
}

/** S2 — Tournament Detail (SCR-10): header + countdown, format tabs, participants, phase bars, dialogs. */
@Composable
fun S2Screen(s: S2State, now: Long, onBack: () -> Unit, onRetry: () -> Unit, onTab: (Tab) -> Unit,
             onDialog: (S2Dlg?) -> Unit, onConfirm: (S2Dlg) -> Unit, onBracket: () -> Unit, onLeague: () -> Unit) {
    val m = LocalTMetrics.current
    val t = (s.result as? TournamentResult.Success)?.data ?: (s.result as? TournamentResult.OfflineCached)?.data
    val phase = when (s.result) {
        null -> UIPhase.LOADING; is TournamentResult.Error -> UIPhase.ERROR
        is TournamentResult.OfflineCached -> UIPhase.OFFLINE; is TournamentResult.Success -> UIPhase.POPULATED
    }
    TRoot {
        TColumn {
            TTopBar("Tournament", onBack)
            if (phase == UIPhase.OFFLINE) TOffline()
            when (phase) {
                UIPhase.LOADING -> TSkeleton(3, m.v(128.dp, 96.dp))
                UIPhase.ERROR -> TError(tError((s.result as TournamentResult.Error).code, (s.result as TournamentResult.Error).message), onRetry)
                UIPhase.EMPTY -> TEmptyBox("No tournament selected", "Pick an open tournament or enter the Champion League.", "Join the Champion League", onLeague)
                UIPhase.OFFLINE, UIPhase.POPULATED -> {
                    if (t == null) TSkeleton(2) else {
                        val tabs = tabsFor(t.format)
                        val tab = s.tab?.takeIf { it in tabs } ?: defaultTab(t.format)
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(TS.Lg), verticalArrangement = Arrangement.spacedBy(TS.Lg)) {
                            Text(t.name, style = TT.T1, color = TC.G900, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(TS.Md)) {
                                TChip(t.status)
                                tStartsIn(t.startsAt, now, t.status)?.let { TCountdown(it, tSeconds(t.startsAt, now)) }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(TS.Xs)) {
                                THeading(tFormat(t.format))
                                if (t.description.isNotBlank()) Text(t.description, style = TT.B2, color = TC.G600)
                                if (t.rules.isNotBlank()) Text("Rules: ${t.rules}", style = TT.B2, color = TC.G600)
                            }
                            THeading("Participants (${t.participantCount}/${t.maxParticipants})")
                            if (s.participants.isEmpty()) Text("No players have joined yet.", style = TT.B2, color = TC.G600)
                            else FlowRow(horizontalArrangement = Arrangement.spacedBy(TS.Md), verticalArrangement = Arrangement.spacedBy(TS.Md)) {
                                s.participants.forEach { p -> Column(Modifier.width(68.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    TAvatar(p.initials, p.id == Samples.YOU); Spacer(Modifier.height(TS.Xs))
                                    Text("${p.seed}. ${p.username}", style = TT.Cap, color = TC.G900, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                } }
                            }
                            TTabs(tabs.map(::tTabLabel), tabs.indexOf(tab).coerceAtLeast(0)) { onTab(tabs[it]) }
                            TCard {
                                when (tab) {
                                    Tab.TABLE -> { THeading("Seeded players"); s.participants.take(8).forEach { p ->
                                        Row(Modifier.fillMaxWidth().heightIn(TS.Touch), verticalAlignment = Alignment.CenterVertically) {
                                            Text("#${p.seed}", style = TT.TabCap, color = TC.G600, modifier = Modifier.width(36.dp))
                                            Text(p.username, style = TT.B2, color = TC.G900, modifier = Modifier.weight(1f))
                                        } } }
                                    else -> {
                                        THeading(tTabLabel(tab))
                                        Text(if (t.status == TournamentStatus.OPEN) "Generates when the organizer starts." else "Match-by-match reporting happens in the bracket.",
                                            style = TT.B2, color = TC.G600)
                                        Spacer(Modifier.height(TS.Sm)); TSecondary("View bracket", onBracket)
                                    }
                                }
                            }
                        }
                        S2Bar(t, onDialog, onBracket)
                    }
                }
            }
        }
    }
    when (s.dialog) {
        S2Dlg.CANCEL -> TDialog("Cancel tournament?", "Everyone taking part will be notified. This can't be undone.", "Cancel tournament", "Keep it", true, { onConfirm(S2Dlg.CANCEL) }, { onDialog(null) })
        S2Dlg.JOIN -> TDialog("Join this tournament?", "Your join order sets your seed in the bracket.", "Join", "Not now", false, { onConfirm(S2Dlg.JOIN) }, { onDialog(null) })
        S2Dlg.LEAVE -> TDialog("Leave this tournament?", "You can rejoin while places remain open.", "Leave", "Stay", true, { onConfirm(S2Dlg.LEAVE) }, { onDialog(null) })
        S2Dlg.START -> TDialog("Start the tournament?", "The bracket generates from the current join order.", "Start tournament", "Not yet", false, { onConfirm(S2Dlg.START) }, { onDialog(null) })
        null -> Unit
    }
}
@Composable private fun S2Bar(t: Tournament, onDialog: (S2Dlg?) -> Unit, onBracket: () -> Unit) =
    Row(Modifier.fillMaxWidth().background(TC.White).padding(TS.Lg), horizontalArrangement = Arrangement.spacedBy(TS.Sm), verticalAlignment = Alignment.CenterVertically) {
        when (t.status) {
            TournamentStatus.OPEN -> when {
                t.isOrganizer -> { TPrimary("Start", { onDialog(S2Dlg.START) }, Modifier.weight(1f)); TSecondary("Cancel", { onDialog(S2Dlg.CANCEL) }, Modifier.weight(1f), TC.Error, TC.Error) }
                t.isParticipant -> TSecondary("Leave", { onDialog(S2Dlg.LEAVE) }, Modifier.weight(1f))
                else -> {
                    TPrimary("Join", { onDialog(S2Dlg.JOIN) }, Modifier.weight(1f), t.participantCount < t.maxParticipants)
                    if (t.participantCount >= t.maxParticipants) Text("Tournament full", style = TT.Cap, color = TC.Error)
                }
            }
            TournamentStatus.STARTED -> {
                if (t.isOrganizer || t.isParticipant) TSecondary("Report result", onBracket, Modifier.weight(1f))
                TPrimary("View bracket", onBracket, Modifier.weight(1f))
            }
            TournamentStatus.FINISHED -> TPrimary("View bracket", onBracket, Modifier.fillMaxWidth())
            TournamentStatus.CANCELLED -> Text("This tournament was cancelled. No further actions are available.", style = TT.B2, color = TC.Error)
        }
    }
