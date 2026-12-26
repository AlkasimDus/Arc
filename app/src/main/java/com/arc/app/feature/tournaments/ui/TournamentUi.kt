package com.arc.app.feature.tournaments.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.arc.app.R
import com.arc.app.feature.tournaments.domain.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

/** Arc palette unified with Home (white-on-orange primary CTAs). */
object TC {
    val O300 = Color(0xFFFFB067); val O500 = Color(0xFFF97A0E); val O700 = Color(0xFFC25A04)
    val N950 = Color(0xFF070726); val N900 = Color(0xFF0A0A38); val N800 = Color(0xFF0C1B4C)
    val N700 = Color(0xFF102460); val N600 = Color(0xFF1A3380)
    val White = Color.White; val G100 = Color(0xFFEAECF0); val G200 = Color(0xFFE4E7EC)
    val G400 = Color(0xFF98A2B3); val G600 = Color(0xFF475467); val G900 = Color(0xFF101828)
    val Success = Color(0xFF12B76A); val Error = Color(0xFFF04438); val Warning = Color(0xFFF79009)
    val OTint = O500.copy(alpha = 0.12f); val GreenTint = Success.copy(alpha = 0.12f); val RedTint = Error.copy(alpha = 0.12f)
}
private val ArcSora = FontFamily(Font(R.font.sora_variable))
private val ArcInter = FontFamily(Font(R.font.inter_variable))

/** Bundled Arc fonts aligned with Home: Sora for headers/scores, Inter for body/labels. */
object TT {
    val T1 = TextStyle(fontFamily = ArcSora, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp)
    val T2 = TextStyle(fontFamily = ArcSora, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp)
    val T3 = TextStyle(fontFamily = ArcSora, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp)
    val B1 = TextStyle(fontFamily = ArcInter, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp)
    val B2 = TextStyle(fontFamily = ArcInter, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp)
    val L = TextStyle(fontFamily = ArcInter, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp)
    val Cap = TextStyle(fontFamily = ArcInter, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp)
    val Tab2 = T2.copy(fontFeatureSettings = "tnum"); val TabL = L.copy(fontFeatureSettings = "tnum"); val TabCap = Cap.copy(fontFeatureSettings = "tnum")
}
object TS {
    val Xs = 4.dp; val Sm = 8.dp; val Md = 12.dp; val Lg = 16.dp; val Xl = 20.dp; val Xxl = 24.dp; val Huge = 32.dp
    val Touch = 48.dp; val Btn = 52.dp; val TopBar = 64.dp; val Offline = 32.dp; val Tablet = 600.dp
    val Radius24 = 24.dp; val DialogMax = 312.dp
}
enum class TSize { Compact, Medium, Expanded }
data class TMetrics(val width: TSize, val scale: Float, val tablet: Boolean, val maxWidth: Dp?, val verticalFallback: Boolean) {
    fun v(base: Dp, floor: Dp = Dp.Unspecified): Dp = if (floor == Dp.Unspecified) base * scale else maxOf(base * scale, floor)
}
val LocalTMetrics = staticCompositionLocalOf { TMetrics(TSize.Compact, 1f, false, null, false) }

/** safeDrawing + BoxWithConstraints; <=600.dp centered tablet column (DEC-004v2/DEC-006). */
@Composable
fun TRoot(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val w = when { maxWidth >= 840.dp -> TSize.Expanded; maxWidth >= 600.dp -> TSize.Medium; else -> TSize.Compact }
            val tablet = w != TSize.Compact
            val m = TMetrics(w, if (tablet) 1f else (maxHeight / 840.dp).coerceIn(0.85f, 1f), tablet, if (tablet) TS.Tablet else null, maxHeight < 380.dp)
            CompositionLocalProvider(LocalTMetrics provides m) {
                Box(Modifier.fillMaxSize(), Alignment.TopCenter) { content() }
            }
        }
    }
}
@Composable fun TColumn(bg: Color = TC.White, content: @Composable ColumnScope.() -> Unit) {
    val m = LocalTMetrics.current
    Column(Modifier.fillMaxHeight().then(m.maxWidth?.let { Modifier.widthIn(max = it) } ?: Modifier.fillMaxWidth()).background(bg), content = content)
}
@Composable fun TTopBar(title: String, onBack: (() -> Unit)? = null, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().height(TS.TopBar).background(TC.White).padding(horizontal = TS.Sm), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) TIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onBack)
        Text(title, style = TT.T2, color = TC.G900, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = TS.Sm))
        if (actionLabel != null && onAction != null) TSliderButton(actionLabel, onAction)
    }
}
@Composable private fun TIconButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.size(TS.Touch).clip(CircleShape).clickable(onClick = onClick).semantics { role = Role.Button; contentDescription = label }, Alignment.Center) {
        Icon(icon, null, tint = TC.G900, modifier = Modifier.size(24.dp))
    }
}
/** Sliders (tune) icon for filter/sort — drawn locally since material-icons-core omits Tune. */
@Composable private fun TSliderButton(label: String, onClick: () -> Unit) {
    Box(Modifier.size(TS.Touch).clip(CircleShape).clickable(onClick = onClick).semantics { role = Role.Button; contentDescription = label }, Alignment.Center) {
        Canvas(Modifier.size(24.dp)) {
            val s = size.width / 24f; val stroke = 2.dp.toPx(); val r = 3.2.dp.toPx()
            listOf(6f, 12f, 18f).forEach { y -> drawLine(TC.G900, Offset(2f * s, y * s), Offset(22f * s, y * s), stroke) }
            listOf(8f, 16f, 10f).forEachIndexed { i, x ->
                val c = Offset(x * s, (6f + i * 6f) * s)
                drawCircle(TC.White, r, c); drawCircle(TC.G900, r, c, style = Stroke(stroke))
            }
        }
    }
}
@Composable fun TOffline() = Box(Modifier.fillMaxWidth().height(TS.Offline).background(TC.Warning), Alignment.Center) {
    Text("Offline — showing cached results", style = TT.Cap, color = TC.N900, maxLines = 1, overflow = TextOverflow.Ellipsis)
}
@Composable fun TError(message: String, onRetry: () -> Unit) = Column(
    Modifier.fillMaxWidth().padding(TS.Huge), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
    Text(message, style = TT.B1, color = TC.G900, textAlign = TextAlign.Center)
    Spacer(Modifier.height(TS.Lg))
    TPrimary("Retry", onRetry, Modifier.widthIn(min = 140.dp))
}
@Composable fun TLoading(message: String) = Column(Modifier.fillMaxWidth().padding(TS.Xxl), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(TS.Md)) {
    CircularProgressIndicator(color = TC.O500)
    Text(message, style = TT.B2, color = TC.G600)
}
@Composable fun TSkeleton(count: Int = 3, height: Dp = 104.dp) {
    val t = rememberInfiniteTransition("skeleton"); val a by t.animateFloat(0.4f, 0.9f, infiniteRepeatable(tween(750), RepeatMode.Reverse), "a")
    Column(Modifier.padding(TS.Lg), verticalArrangement = Arrangement.spacedBy(TS.Md)) {
        repeat(count) { Box(Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(16.dp)).background(TC.G200.copy(alpha = a))) }
    }
}
@Composable fun TPill(label: String, dot: Color, tint: Color, ink: Color) = Row(
    Modifier.clip(CircleShape).background(tint).heightIn(28.dp).padding(horizontal = TS.Md, vertical = TS.Xs)
        .semantics { contentDescription = "Status $label" }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(TS.Xs)) {
    Box(Modifier.size(8.dp).clip(CircleShape).background(dot)); Text(label, style = TT.Cap, color = ink)
}
@Composable fun TChip(status: TournamentStatus, full: Boolean = false) {
    val (label, dot, tint, ink) = when {
        full && status == TournamentStatus.OPEN -> Quad("Full", TC.G400, TC.G100, TC.G600)
        status == TournamentStatus.OPEN -> Quad("Open", TC.White, TC.O500, TC.White)
        status == TournamentStatus.STARTED -> Quad("Started", TC.Success, TC.GreenTint, TC.G900)
        status == TournamentStatus.FINISHED -> Quad("Finished", TC.G400, TC.G100, TC.G600)
        else -> Quad("Cancelled", TC.Error, TC.RedTint, TC.Error)
    }
    TPill(label, dot, tint, ink)
}
@Composable fun TPrimary(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) =
    Surface(onClick = onClick, enabled = enabled, shape = CircleShape, color = if (enabled) TC.O500 else TC.G200,
        modifier = modifier.heightIn(TS.Btn).semantics(mergeDescendants = true) { role = Role.Button }) {
        Box(Modifier.padding(horizontal = TS.Lg), Alignment.Center) {
            Text(label, style = TT.L, color = if (enabled) TC.White else TC.G400, textAlign = TextAlign.Center)
        }
    }
@Composable fun TSecondary(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, border: Color = TC.N600, ink: Color = TC.N600) =
    Surface(onClick = onClick, shape = CircleShape, color = TC.White, border = BorderStroke(1.5.dp, border),
        modifier = modifier.heightIn(TS.Btn).semantics(mergeDescendants = true) { role = Role.Button }) {
        Box(Modifier.padding(horizontal = TS.Lg), Alignment.Center) { Text(label, style = TT.L, color = ink, textAlign = TextAlign.Center) }
    }
@Composable fun TCountdown(label: String, seconds: Long) = Text(label, style = TT.Tab2,
    color = if (seconds < 60L) TC.Warning else TC.O500, maxLines = 1, overflow = TextOverflow.Ellipsis,
    modifier = Modifier.semantics { contentDescription = if (seconds < 60L) "Warning: $label" else label })
@Composable fun TTabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) = Row(
    Modifier.fillMaxWidth().background(TC.White).padding(horizontal = TS.Lg), horizontalArrangement = Arrangement.spacedBy(TS.Sm)) {
    labels.forEachIndexed { i, label ->
        val on = i == selected
        Surface(onClick = { onSelect(i) }, shape = CircleShape, color = if (on) TC.O500 else TC.G100,
            modifier = Modifier.weight(1f).heightIn(TS.Touch).semantics(mergeDescendants = true) { role = Role.Tab; contentDescription = label }) {
            Box(Modifier.padding(horizontal = TS.Xs), Alignment.Center) {
                Text(label, style = TT.L, color = if (on) TC.White else TC.G600, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
@Composable fun TRow(label: String, selected: Boolean = false, destructive: Boolean = false, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(TS.Touch).clickable(onClick = onClick).semantics(mergeDescendants = true) { role = Role.Button; contentDescription = label }
        .padding(horizontal = TS.Sm), verticalAlignment = Alignment.CenterVertically) {
    Text(label, style = TT.B1, color = when { destructive -> TC.Error; selected -> TC.O700; else -> TC.G900 }, modifier = Modifier.weight(1f))
    if (selected) Box(Modifier.size(10.dp).clip(CircleShape).background(TC.O500))
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun TSheet(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = TS.Radius24, topEnd = TS.Radius24), containerColor = TC.White,
        dragHandle = { Box(Modifier.padding(top = TS.Sm).size(32.dp, 4.dp).clip(CircleShape).background(TC.G400).semantics { contentDescription = "Sheet drag handle" }) }) {
        Column(Modifier.fillMaxWidth().padding(TS.Lg)) {
            Text(title, style = TT.T3, color = TC.G900, modifier = Modifier.padding(bottom = TS.Sm)); content(); Spacer(Modifier.height(TS.Xl))
        }
    }
}
@Composable fun TDialog(title: String, body: String, confirm: String, dismiss: String = "Keep it", destructive: Boolean = false, onConfirm: () -> Unit, onDismiss: () -> Unit) =
    AlertDialog(onDismissRequest = onDismiss, modifier = Modifier.widthIn(max = TS.DialogMax), shape = RoundedCornerShape(TS.Radius24), containerColor = TC.White,
        title = { Text(title, style = TT.T3, color = TC.G900) }, text = { Text(body, style = TT.B2, color = TC.G600) },
        confirmButton = { TextButton(onConfirm, Modifier.heightIn(TS.Touch)) { Text(confirm, style = TT.L, color = if (destructive) TC.Error else TC.O700) } },
        dismissButton = { TextButton(onDismiss, Modifier.heightIn(TS.Touch)) { Text(dismiss, style = TT.L, color = TC.G600) } })
@Composable fun TCard(onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val hit = if (onClick == null) Modifier else Modifier.clickable(onClick = onClick).semantics(mergeDescendants = true) { role = Role.Button }
    Surface(shape = RoundedCornerShape(16.dp), color = TC.White, modifier = Modifier.fillMaxWidth().then(hit)) {
        Column(Modifier.padding(TS.Lg), content = content)
    }
}
@Composable fun TAvatar(initials: String, you: Boolean = false) = Box(Modifier.size(40.dp).clip(CircleShape).background(if (you) TC.O500 else TC.N700), Alignment.Center) {
    Text(initials.ifBlank { "?" }, style = TT.Cap, color = TC.White)
}
@Composable fun THeading(text: String) = Text(text, style = TT.T3, color = TC.G900)
fun tError(code: TournamentErrorCode?, fallback: String) = when (code) {
    TournamentErrorCode.NETWORK -> "Couldn't reach Arc. Check your connection."
    TournamentErrorCode.AUTH_REQUIRED -> "Sign in to continue."
    TournamentErrorCode.NOT_FOUND -> "This tournament could not be found."
    TournamentErrorCode.FORBIDDEN -> "You don't have permission for this action."
    TournamentErrorCode.TOURNAMENT_FULL -> "Tournament full"
    TournamentErrorCode.INVALID_PHASE -> "Not available in this phase."
    TournamentErrorCode.INVALID_WINNER -> "Pick a player seated in this match."
    TournamentErrorCode.RATE_LIMITED -> "Too many requests. Try again."
    null -> fallback
}
fun tFormat(f: TournamentFormat) = when (f) {
    TournamentFormat.LEAGUE_KNOCKOUT -> "League + Knockout"; TournamentFormat.SINGLE_ELIM -> "Single elimination"
    TournamentFormat.DOUBLE_ELIM -> "Double elimination"; TournamentFormat.ROUND_ROBIN -> "Round robin"
}
fun tTabLabel(t: Tab) = when (t) { Tab.TABLE -> "Table"; Tab.FIXTURES -> "Fixtures"; Tab.BRACKET -> "Bracket" }
fun tStartsIn(startsAt: Long?, now: Long, status: TournamentStatus): String? {
    if (status != TournamentStatus.OPEN || startsAt == null) return null
    val r = startsAt - now
    if (r <= 0) return "Starts in <1m"
    val d = r / 86_400_000L; val h = r % 86_400_000L / 3_600_000L
    val m = r % 3_600_000L / 60_000L; val s = r % 60_000L / 1_000L
    return when { d > 0 -> "Starts in ${d}d ${h}h"; h > 0 -> "Starts in ${h}h ${m}m"; m > 0 -> "Starts in ${m}m ${String.format("%02d", s)}s"; else -> "Starts in ${s}s" }
}
fun tStartsAt(ts: Long): String = "Starts " + SimpleDateFormat("dd MMM yyyy HH:mm", Locale.ENGLISH).format(Date(ts))
fun tSeconds(at: Long?, now: Long) = max(0L, ((at ?: now) - now) / 1000L)
fun tCrest(name: String) = name.filter { it.isLetter() || it.isDigit() }.take(3).uppercase().padEnd(3, '-')
fun tDuration(sec: Long): String {
    val d = sec / 86_400; val h = sec % 86_400 / 3_600; val m = sec % 3_600 / 60; val s = sec % 60
    return when { d > 0 -> "${d}d ${h}h"; h > 0 -> "${h}h ${m}m"; else -> "${m}m ${String.format("%02d", s)}s" }
}
fun tOrder(rows: List<StandingsRow>) = rows.sortedWith(compareByDescending<StandingsRow> { it.points }.thenByDescending { it.gd }.thenBy { it.club.name.lowercase() }.thenBy { it.seed })
fun tMatchdays(fixtures: List<Fixture>) = fixtures.groupBy { it.matchday }.toSortedMap().map { (d, l) -> d to l.sortedBy { it.kickoffAt ?: Long.MAX_VALUE } }
fun tReportable(m: BracketMatch) = m.winnerId == null && m.playerA != null && m.playerB != null &&
    m.state != MatchState.BYE && m.state != MatchState.TBD
private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
