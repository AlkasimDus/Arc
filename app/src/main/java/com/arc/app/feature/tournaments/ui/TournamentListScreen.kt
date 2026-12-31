package com.arc.app.feature.tournaments.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.arc.app.feature.tournaments.data.ArcChampionsCupSeed

enum class ListTab { FEATURED, UPCOMING, ONGOING, COMPLETED }
data class S1State(val query: String = "", val tab: ListTab = ListTab.FEATURED,
    val registered: Int = 48, val max: Int = 64)

/** Part 1 — minimalist Tournaments list: header, search, 4 underline tabs, one horizontal card. */
@Composable
fun S1Screen(s: S1State, onQuery: (String) -> Unit, onTab: (ListTab) -> Unit, onOpen: () -> Unit) {
    val t = ArcChampionsCupSeed.tournament()
    URoot {
        UTopBar("Tournaments", actionLabel = "Filter and sort tournaments", onAction = {})
        USearchBar(s.query, onQuery)
        UUnderlineTabs(listOf("Featured", "Upcoming", "Ongoing", "Completed"), s.tab.ordinal) { onTab(ListTab.entries[it]) }
        if (s.tab == ListTab.FEATURED || s.tab == ListTab.UPCOMING) {
            if (t.name.contains(s.query.trim(), ignoreCase = true)) {
                Column(Modifier.fillMaxWidth().padding(horizontal = US.Pad, vertical = US.GapItem)) {
                    UChampionsCard(t.name, t.description, s.registered, s.max, onOpen)
                }
            }
        }
    }
}

/**
 * ARC-80 — the whole card is tappable (ripple/press) and opens the Detail
 * screen; the orange Register button is gone and the content fills the freed
 * width. Keeps: navy logo tile, UPCOMING pill, title, meta line, progress
 * bar and the registration count.
 */
@Composable
private fun UChampionsCard(title: String, details: String, registered: Int, max: Int, onOpen: () -> Unit) =
    Row(Modifier.fillMaxWidth().heightIn(136.dp).clip(RoundedCornerShape(US.CardRadius)).background(UC.Card)
        .border(1.dp, UC.Hairline, RoundedCornerShape(US.CardRadius))
        .clickable(onClick = onOpen)
        .semantics(mergeDescendants = true) { role = Role.Button; contentDescription = "Open $title details" }
        .padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        UArcLogo(80.dp)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            UTournamentStatus("UPCOMING")
            Text(title, style = UT.CardTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(details, style = UT.BodySm.copy(fontSize = 10.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            UProgressBar(registered.toFloat() / max)
            Text("$registered/$max registered", style = UT.Num, maxLines = 1)
        }
    }
