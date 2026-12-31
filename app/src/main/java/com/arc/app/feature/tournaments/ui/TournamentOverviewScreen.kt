package com.arc.app.feature.tournaments.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arc.app.R
import com.arc.app.core.designsystem.ArcType
import com.arc.app.feature.tournaments.data.ArcChampionsCupSeed.GroupStandingRow
import com.arc.app.feature.tournaments.data.ArcChampionsCupSeed.TournamentOverview
import com.arc.app.feature.tournaments.data.ArcChampionsCupSeed.UpcomingFixture
import com.arc.app.feature.tournaments.domain.Tournament
import com.arc.app.feature.tournaments.domain.TournamentStatus

/*
 * SCR-10 — "Arc Champions Cup" overview, rebuilt to the shipped Figma frame
 * (docs/13-tournament-overview.md).
 *
 * Frame anatomy, top to bottom: navy hero (badge, UPCOMING pill, title,
 * subtitle, hairline, prize/players/date meta row, orange corner wedge), five
 * icon tabs with an orange active underline, then the white Standing and
 * Upcoming Fixtures cards. Every measurement below is the frame's pixels
 * divided by 3.7305 (see the doc), snapped to the nearest 1dp so it renders
 * identically on a 412dp phone.
 *
 * All colour/type comes from the frozen v1 tokens (UC, UT, ArcType) plus the
 * three hero values sampled from the frame, so dark mode and the contrast
 * suites keep their single source of truth.
 */

/** Sampled hero navy of the frame (#021A3E); deeper than ArcInk so the hero reads as a surface. */
internal val UHeroNavy: Color = Color(0xFF021A3E)

/** Hairline / vertical rules on the hero: 18% white. */
internal val UHeroRule: Color = Color(0x2EFFFFFF)

/** Secondary hero ink (subtitle): 85% white. */
internal val UHeroInk: Color = Color(0xD9FFFFFF)

/** Card corner radius and page gutters measured off the frame (9.4dp / 13dp). */
internal val UCardRadius: Dp = 12.dp
internal val UCardGutter: Dp = 10.dp
internal val UCardInner: Dp = 14.dp

/** Hero text gutter. Cards are wider than the text column: 10 + 14 == 24. */
internal val UHeroGutter: Dp = 24.dp

private val HeroTitle: TextStyle = ArcType.DisplayLg.copy(letterSpacing = (-0.6).sp)
private val HeroSubtitle: TextStyle = ArcType.Body.copy(color = UHeroInk)
private val HeroMeta: TextStyle = ArcType.Label.copy(fontWeight = FontWeight.SemiBold)
private val CardTitle: TextStyle = ArcType.TitleSm.copy(fontSize = 20.sp)
private val CardLink: TextStyle = ArcType.Label.copy(fontSize = 13.sp)
private val TableHead: TextStyle = ArcType.Label.copy(
    fontWeight = FontWeight.Medium,
    color = UC.Muted,
)
private val TableCell: TextStyle = ArcType.BodySm.copy(
    fontWeight = FontWeight.Medium,
    color = UC.Secondary,
)
private val TableTeam: TextStyle = ArcType.Body.copy(fontWeight = FontWeight.SemiBold)
private val TablePoints: TextStyle = ArcType.TitleSm.copy(fontSize = 17.sp, color = UC.Orange)
private val TabLabelStyle: TextStyle = ArcType.Label.copy(fontSize = 13.sp)

/** Frame columns: P, W, D, L are narrow numerics; GD and Pts need one more digit. */
private val UStandingColumns: List<Pair<String, Dp>> = listOf(
    "P" to 32.dp,
    "W" to 32.dp,
    "D" to 32.dp,
    "L" to 32.dp,
    "GD" to 34.dp,
    "Pts" to 32.dp,
)

private val URankColW: Dp = 18.dp
private val UCrestColW: Dp = 28.dp

private data class UIconTab(val label: String, val iconRes: Int)

/** Frame tab order — trophy, tiles, swords, tree, crest. */
private val UIconTabs: List<UIconTab> = listOf(
    UIconTab("Overview", R.drawable.ic_home_trophy),
    UIconTab("Table", R.drawable.ic_cup_grid),
    UIconTab("Fixtures", R.drawable.ic_cup_swords),
    UIconTab("Bracket", R.drawable.ic_cup_bracket),
    UIconTab("Teams", R.drawable.ic_cup_teams),
)

/**
 * Navy hero: badge + status pill, tournament title, tagline, hairline and the
 * prize / players / kickoff meta row, with the orange wedge bleeding into the
 * top-right corner. Every string comes from the tournament projection.
 */
@Composable
fun UTournamentHero(
    tournament: Tournament,
    overview: TournamentOverview,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .drawBehind {
                drawRect(UHeroNavy)
                val wedgeW = 96.dp.toPx()
                val wedgeH = 90.dp.toPx()
                val wedge = Path().apply {
                    moveTo(size.width - wedgeW, 0f)
                    lineTo(size.width, 0f)
                    lineTo(size.width, wedgeH)
                    close()
                }
                drawPath(wedge, UC.Orange)
            }
            .padding(horizontal = UHeroGutter)
            .padding(top = 16.dp, bottom = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painterResource(R.drawable.ic_cup_arc_shield),
                contentDescription = null,
                tint = Color.Unspecified,
                modifier = Modifier.size(32.dp),
            )
            Spacer(Modifier.width(12.dp))
            UHeroStatusPill(tournament.status)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = tournament.name,
            style = HeroTitle,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = overview.subtitle,
            style = HeroSubtitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(UHeroRule))
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            UHeroMetaItem(R.drawable.ic_home_trophy, "${overview.prize} Prize")
            UHeroMetaRule()
            UHeroMetaItem(R.drawable.ic_home_people, "${overview.players} Players")
            UHeroMetaRule()
            UHeroMetaItem(R.drawable.ic_home_calendar, overview.startDate)
        }
    }
}

/** Filled status pill: UPCOMING orange, LIVE green, finished muted. */
@Composable
private fun UHeroStatusPill(status: TournamentStatus) {
    val label: String
    val fill: Color
    val description: String
    when (status) {
        TournamentStatus.STARTED -> {
            label = "LIVE"; fill = UC.Green; description = "Live tournament"
        }
        TournamentStatus.FINISHED -> {
            label = "FINISHED"; fill = UC.Muted; description = "Finished tournament"
        }
        else -> {
            label = "UPCOMING"; fill = UC.Orange; description = "Upcoming tournament"
        }
    }
    Box(
        Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(fill)
            .semantics { contentDescription = description }
            .padding(horizontal = 10.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = ArcType.Label.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp),
            color = Color.White,
            maxLines = 1,
        )
    }
}

@Composable
private fun UHeroMetaItem(iconRes: Int, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            painterResource(iconRes),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(17.dp),
        )
        Spacer(Modifier.width(7.dp))
        Text(
            text = label,
            style = HeroMeta,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun UHeroMetaRule() {
    Box(Modifier.width(1.dp).height(16.dp).background(UHeroRule))
}

/**
 * Icon tab bar: 64dp tall, five equal tabs, navy icon + label, and an orange
 * 48x3 underline flush with the bottom edge of the active tab.
 */
@Composable
fun UTournamentIconTabs(
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth().height(64.dp).background(UC.Card)) {
        UIconTabs.forEachIndexed { index, tab ->
            val active = index == selectedIndex
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable { onSelected(index) }
                    .semantics(mergeDescendants = true) {
                        role = Role.Tab
                        this.selected = active
                        contentDescription = tab.label
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.weight(1f))
                Icon(
                    painterResource(tab.iconRes),
                    contentDescription = null,
                    tint = UC.Navy,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = tab.label,
                    style = TabLabelStyle,
                    color = UC.Navy,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 2.dp),
                )
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier
                        .width(48.dp)
                        .height(3.dp)
                        .background(if (active) UC.Orange else Color.Transparent),
                )
            }
        }
    }
}

/**
 * Overview body: the Standing table card and the Upcoming Fixtures card on the
 * canvas. Both card headers carry the frame's "View all" links, which switch
 * the host screen to the matching tab instead of pushing a new route.
 */
@Composable
fun UTournamentOverviewBody(
    overview: TournamentOverview,
    onViewAllGroups: () -> Unit,
    onViewAllFixtures: () -> Unit,
    onOpenFixture: (UpcomingFixture) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = UCardGutter)
            .padding(top = 8.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        UStandingCard(overview.groupStandings, onViewAllGroups)
        UUpcomingFixturesCard(overview.upcomingFixtures, onViewAllFixtures, onOpenFixture)
    }
}

/** Group Standing card: bars glyph, title, "View All Groups", header row, ranked rows. */
@Composable
fun UStandingCard(
    rows: List<GroupStandingRow>,
    onViewAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    UCard(modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = UCardInner)
                .padding(top = 14.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painterResource(R.drawable.ic_cup_bars),
                contentDescription = null,
                tint = UC.Orange,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = "Standing",
                style = CardTitle,
                color = UC.Navy,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            UCardLink("View All Groups", onViewAll)
        }
        Row(
            Modifier
                .fillMaxWidth()
                .height(30.dp)
                .padding(horizontal = UCardInner),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("#", style = TableHead, maxLines = 1, modifier = Modifier.width(URankColW))
            Spacer(Modifier.width(6.dp))
            Spacer(Modifier.width(UCrestColW))
            Spacer(Modifier.width(10.dp))
            Text(
                text = "Players",
                style = TableHead,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            UStandingColumns.forEach { (label, width) ->
                Text(
                    text = label,
                    style = TableHead,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.width(width),
                )
            }
        }
        rows.forEachIndexed { index, row ->
            UStandingRowView(row, last = index == rows.lastIndex)
        }
    }
}

@Composable
private fun UStandingRowView(row: GroupStandingRow, last: Boolean) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .then(if (last) Modifier else Modifier.hairlineBottom())
            .semantics(mergeDescendants = true) {
                contentDescription =
                    "Rank ${row.rank}, ${row.team}, ${row.points} points"
            }
            .padding(horizontal = UCardInner, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "${row.rank}",
            style = TableCell,
            maxLines = 1,
            modifier = Modifier.width(URankColW),
        )
        Spacer(Modifier.width(6.dp))
        UCrestDisc(row.crest, UCrestColW)
        Spacer(Modifier.width(10.dp))
        Text(
            text = row.team,
            style = TableTeam,
            color = UC.Navy,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        val cells = listOf(row.played, row.won, row.drawn, row.lost)
        UStandingColumns.forEachIndexed { index, (_, width) ->
            val text = when (index) {
                4 -> if (row.gd > 0) "+${row.gd}" else "${row.gd}"
                5 -> "${row.points}"
                else -> "${cells[index]}"
            }
            Text(
                text = text,
                style = if (index == 5) TablePoints else TableCell,
                textAlign = TextAlign.End,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.width(width),
            )
        }
    }
}

/** Upcoming Fixtures card: calendar glyph, title, "View All" and the kickoff rows. */
@Composable
fun UUpcomingFixturesCard(
    fixtures: List<UpcomingFixture>,
    onViewAll: () -> Unit,
    onOpenFixture: (UpcomingFixture) -> Unit,
    modifier: Modifier = Modifier,
) {
    UCard(modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = UCardInner)
                .padding(top = 14.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painterResource(R.drawable.ic_home_calendar),
                contentDescription = null,
                tint = UC.Orange,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = "Upcoming Fixtures",
                style = CardTitle,
                color = UC.Navy,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            UCardLink("View All", onViewAll)
        }
        fixtures.forEach { fixture -> UUpcomingFixtureRow(fixture, onOpenFixture) }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun UUpcomingFixtureRow(
    fixture: UpcomingFixture,
    onOpen: (UpcomingFixture) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onOpen(fixture) }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription =
                    "${fixture.home} versus ${fixture.away}, " +
                        "${fixture.timeLabel} ${fixture.dateLabel}"
            }
            .padding(horizontal = UCardInner, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        UCrestDisc(fixture.homeCrest, UCrestColW)
        Spacer(Modifier.width(8.dp))
        Text(
            text = fixture.home,
            style = TableTeam,
            color = UC.Navy,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        UKickoffBlock(fixture.timeLabel, fixture.dateLabel)
        UCrestDisc(fixture.awayCrest, UCrestColW)
        Spacer(Modifier.width(8.dp))
        Text(
            text = fixture.away,
            style = TableTeam,
            color = UC.Navy,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

/** Orange kickoff block: 92x42, 10dp corners, bold time over the kickoff date. */
@Composable
private fun UKickoffBlock(timeLabel: String, dateLabel: String) {
    Column(
        Modifier
            .width(92.dp)
            .heightIn(min = 42.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(UC.Orange)
            .padding(horizontal = 4.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = timeLabel,
            style = ArcType.TitleSm.copy(fontSize = 15.sp),
            color = Color.White,
            maxLines = 1,
        )
        Text(
            text = dateLabel,
            style = ArcType.Label,
            color = Color.White.copy(alpha = 0.92f),
            maxLines = 1,
        )
    }
}

/** White 12dp card on the canvas: no shadow, no border (v1 separation rule). */
@Composable
private fun UCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(UCardRadius))
            .background(UC.Card),
        content = content,
    )
}

/** Orange card link with the arrow glyph; 32dp tall so the tap target survives. */
@Composable
private fun UCardLink(label: String, onClick: () -> Unit) {
    Row(
        Modifier
            .heightIn(min = 32.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .semantics {
                role = Role.Button
                contentDescription = label
            }
            .padding(start = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, style = CardLink, color = UC.Orange, maxLines = 1)
        Spacer(Modifier.width(6.dp))
        Icon(
            painterResource(R.drawable.ic_home_arrow),
            contentDescription = null,
            tint = UC.Orange,
            modifier = Modifier.size(16.dp),
        )
    }
}

/** Navy disc with a single white letter — the group crest used in both cards. */
@Composable
fun UCrestDisc(letter: String, size: Dp) {
    Box(
        Modifier.size(size).clip(CircleShape).background(UC.Navy),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = letter.trim().take(1).uppercase(),
            style = ArcType.TitleSm.copy(fontSize = (size.value * 0.5f).sp),
            color = Color.White,
            maxLines = 1,
        )
    }
}
