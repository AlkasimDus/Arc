package com.arc.app.feature.tournaments.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.arc.app.R
import com.arc.app.feature.tournaments.data.ArcChampionsCupSeed

enum class ListTab { FEATURED, UPCOMING, ONGOING, COMPLETED }
data class S1State(val query: String = "", val tab: ListTab = ListTab.FEATURED,
    val registered: Int = 48, val max: Int = 64, val joined: Boolean = false)

/** Part 1 — UEFA-style Tournaments list: header, search, 4 underline tabs, one horizontal card. */
@Composable
fun S1Screen(s: S1State, onQuery: (String) -> Unit, onTab: (ListTab) -> Unit, onRegister: () -> Unit) {
    val t = ArcChampionsCupSeed.tournament()
    URoot {
        UTopBar("Tournaments", actionLabel = "Filter and sort tournaments", onAction = {})
        USearchBar(s.query, onQuery)
        UUnderlineTabs(listOf("Featured", "Upcoming", "Ongoing", "Completed"), s.tab.ordinal) { onTab(ListTab.entries[it]) }
        if (s.tab == ListTab.FEATURED || s.tab == ListTab.UPCOMING) {
            if (t.name.contains(s.query.trim(), ignoreCase = true)) {
                Column(Modifier.fillMaxWidth().padding(horizontal = US.Pad, vertical = US.GapItem)) {
                    UChampionsCard(t.name, t.description, s.registered, s.max, s.joined, onRegister)
                }
            }
        }
    }
}

@Composable
private fun UChampionsCard(title: String, details: String, registered: Int, max: Int, joined: Boolean, onRegister: () -> Unit) =
    Row(Modifier.fillMaxWidth().heightIn(136.dp).clip(RoundedCornerShape(20.dp)).background(UC.Canvas)
        .border(1.dp, UC.Line, RoundedCornerShape(20.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        UArcLogo(80.dp)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            UPill("UPCOMING", UC.Orange, Color.White, "Upcoming tournament")
            Text(title, style = UT.CardTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(details, style = UT.BodySm.copy(fontSize = 10.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            UProgressBar(registered.toFloat() / max)
            Text("$registered/$max registered", style = UT.Num, maxLines = 1)
        }
        Spacer(Modifier.width(8.dp))
        Box(Modifier.size(width = 80.dp, height = US.Touch).clip(RoundedCornerShape(12.dp))
            .background(if (joined) UC.Green else UC.Orange)
            .clickable(onClick = onRegister)
            .semantics(mergeDescendants = true) { role = Role.Button; contentDescription = if (joined) "Registered" else "Register" },
            Alignment.Center) {
            Text(if (joined) "Registered" else "Register", style = UT.on(Color.White, UT.Body.copy(fontWeight = FontWeight.SemiBold)), maxLines = 1)
        }
    }

/** Shell bottom bar (80dp): hexagon active mark, orange dot/underline, chat badge 3. */
@Composable
fun UBottomBar(activeRoute: String = "tournaments", unreadChat: Int = 3, onNavigate: (String) -> Unit) {
    val items = listOf(
        Triple("Home", "home", R.drawable.ic_home_home),
        Triple("Tournaments", "tournaments", R.drawable.ic_home_trophy),
        Triple("Friendlies", "friendlies", R.drawable.ic_home_gamepad),
        Triple("Chat", "chat", R.drawable.ic_home_chat),
        Triple("Me", "profile", R.drawable.ic_home_person),
    )
    Row(Modifier.fillMaxWidth().height(US.Nav).background(UC.Canvas)) {
        items.forEach { (label, route, icon) ->
            val on = route == activeRoute
            Box(Modifier.weight(1f).fillMaxHeight().clickable { onNavigate(route) }
                .semantics(mergeDescendants = true) { role = Role.Tab; this.selected = on; contentDescription = label }) {
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.weight(1f))
                    Box(contentAlignment = Alignment.Center) {
                        if (on && route == "tournaments") {
                            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(UC.Navy), Alignment.Center) {
                                Icon(painterResource(icon), null, tint = UC.Orange, modifier = Modifier.size(22.dp))
                            }
                            Box(Modifier.size(8.dp).clip(CircleShape).background(UC.Orange), Alignment.TopEnd) {}
                        } else {
                            Icon(painterResource(icon), null, tint = if (on) UC.Orange else UC.Muted, modifier = Modifier.size(24.dp))
                        }
                        if (route == "chat" && unreadChat > 0) {
                            Box(Modifier.size(16.dp).clip(CircleShape).background(UC.Red), Alignment.Center) {
                                Text(unreadChat.toString(), style = UT.Cap.copy(fontSize = 9.sp, color = Color.White), maxLines = 1)
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(label, style = UT.Cap.copy(color = if (on) UC.Orange else UC.Muted, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium),
                        maxLines = 1, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(6.dp))
                    Box(Modifier.size(24.dp, 3.dp).background(if (on) UC.Orange else Color.Transparent))
                    Spacer(Modifier.height(7.dp))
                }
            }
        }
    }
}
