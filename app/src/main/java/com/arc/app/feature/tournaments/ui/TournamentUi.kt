package com.arc.app.feature.tournaments.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.arc.app.R

/** Frozen Arc palette: orange action, navy headers, white canvas, neutrals & semantic accents. */
object UC {
    val Orange = Color(0xFFFF6B00)
    val Navy = Color(0xFF091326)
    val Canvas = Color.White
    val Track = Color(0xFFE9EDF5)
    val Secondary = Color(0xFF475569)
    val Muted = Color(0xFF7A8BA8)
    val Line = Color(0xFFCBD5E1)
    val Green = Color(0xFF22C55E)
    val Red = Color(0xFFEF4444)
    val Amber = Color(0xFFF59E0B)
    val Violet = Color(0xFFA493FF)
    val OrangeTint = Orange.copy(alpha = 0.12f)
    val VioletTint = Violet.copy(alpha = 0.14f)
    val GreenTint = Green.copy(alpha = 0.14f)
    val RedTint = Red.copy(alpha = 0.14f)
    val AmberTint = Amber.copy(alpha = 0.14f)
}

private val Sora = FontFamily(Font(R.font.sora_variable))
private val Inter = FontFamily(Font(R.font.inter_variable))

/** Sora for headers/scores, Inter for body; tabular figures on numeric columns. */
object UT {
    val Header = TextStyle(fontFamily = Sora, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp, color = UC.Navy)
    val Title = TextStyle(fontFamily = Sora, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp, color = UC.Navy)
    val Section = TextStyle(fontFamily = Sora, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 24.sp, color = UC.Navy)
    val Score = TextStyle(fontFamily = Sora, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 34.sp, color = UC.Navy, fontFeatureSettings = "tnum")
    val ScoreSm = TextStyle(fontFamily = Sora, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 22.sp, color = UC.Navy, fontFeatureSettings = "tnum")
    val CardTitle = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp, color = UC.Navy)
    val Body = TextStyle(fontFamily = Inter, fontSize = 15.sp, lineHeight = 20.sp, color = UC.Navy)
    val BodySm = TextStyle(fontFamily = Inter, fontSize = 13.sp, lineHeight = 18.sp, color = UC.Secondary)
    val Cap = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, color = UC.Secondary)
    val Num = TextStyle(fontFamily = Inter, fontSize = 13.sp, lineHeight = 18.sp, color = UC.Secondary, fontFeatureSettings = "tnum")
    val NumBold = Num.copy(fontWeight = FontWeight.Bold, color = UC.Navy)
    fun on(color: Color, style: TextStyle) = style.copy(color = color)
}

/** Frozen Home-token parity aliases (ARC-75 TournamentTokenParityTest). */
object TT {
    val T1 = TextStyle(fontFamily = Sora, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp)
    val B1 = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp)
    val B2 = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp)
}

object US {
    val Pad = 16.dp
    val GapSection = 24.dp
    val GapItem = 12.dp
    val Touch = 48.dp
    val Top = 56.dp
    val Nav = 80.dp
    val Tablet = 600.dp
}

/** safeDrawing + <=600.dp centered tablet column. */
@Composable
fun URoot(content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).background(UC.Canvas)) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val column = if (maxWidth >= 600.dp) Modifier.widthIn(max = US.Tablet) else Modifier.fillMaxWidth()
            Box(Modifier.fillMaxSize(), Alignment.TopCenter) { Column(Modifier.fillMaxHeight().then(column).background(UC.Canvas), content = content) }
        }
    }
}

@Composable
fun UTopBar(title: String, onBack: (() -> Unit)? = null, actionLabel: String? = null, onAction: (() -> Unit)? = null, dark: Boolean = false) {
    val ink = if (dark) Color.White else UC.Navy
    Row(Modifier.fillMaxWidth().height(US.Top).background(if (dark) UC.Navy else UC.Canvas).padding(horizontal = US.Pad), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) UIconButton(dark, "Back", onBack)
        Text(title, style = UT.on(ink, UT.Section), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = US.GapItem))
        if (actionLabel != null && onAction != null) {
            Box(Modifier.size(US.Touch).clip(CircleShape).clickable(onClick = onAction)
                .semantics { role = Role.Button; contentDescription = actionLabel }, Alignment.Center) {
                Icon(painterResource(R.drawable.ic_home_sliders), null, tint = ink, modifier = Modifier.size(24.dp))
            }
        }
    }
}

@Composable
private fun UIconButton(dark: Boolean, label: String, onClick: () -> Unit) {
    Box(Modifier.size(US.Touch).clip(CircleShape).clickable(onClick = onClick)
        .semantics { role = Role.Button; contentDescription = label }, Alignment.Center) {
        Icon(painterResource(R.drawable.ic_home_arrow), null, tint = if (dark) Color.White else UC.Navy,
            modifier = Modifier.size(24.dp).graphicsLayer { rotationZ = 180f })
    }
}

@Composable
fun USearchBar(query: String, onQuery: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = US.Pad).height(US.Touch).clip(RoundedCornerShape(24.dp)).background(UC.Track)
        .padding(horizontal = US.Pad), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_home_search), null, tint = UC.Muted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(US.GapItem))
        BasicTextField(query, onQuery, singleLine = true, textStyle = UT.BodySm.copy(color = UC.Navy),
            decorationBox = { inner -> Box(Modifier.weight(1f), Alignment.CenterStart) {
                if (query.isEmpty()) Text("Search tournaments", style = UT.BodySm); inner()
            } })
    }
}

/** 48dp tab row: active tab = orange 24x3dp underline, 7dp above bottom. */
@Composable
fun UUnderlineTabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().height(US.Touch).background(UC.Canvas)) {
        labels.forEachIndexed { i, label ->
            val on = i == selected
            Box(Modifier.weight(1f).fillMaxHeight().clickable(onClick = { onSelect(i) })
                .semantics(mergeDescendants = true) { role = Role.Tab; this.selected = on; contentDescription = label }) {
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.weight(1f))
                    Text(label, style = if (on) UT.on(UC.Navy, UT.BodySm.copy(fontWeight = FontWeight.Bold)) else UT.BodySm,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(7.dp))
                    Box(Modifier.size(24.dp, 3.dp).background(if (on) UC.Orange else Color.Transparent))
                    Spacer(Modifier.height(7.dp))
                }
            }
        }
    }
}

@Composable
fun UPill(label: String, fill: Color, ink: Color = Color.White, description: String = label) = Box(
    Modifier.clip(RoundedCornerShape(14.dp)).background(fill).heightIn(26.dp).padding(horizontal = 10.dp, vertical = 3.dp)
        .semantics { contentDescription = description }, Alignment.Center) {
    Text(label, style = UT.Cap.copy(color = ink), maxLines = 1)
}

@Composable
fun UArcLogo(size: Dp = 80.dp) = Box(Modifier.size(size).clip(RoundedCornerShape(16.dp)).background(UC.Navy), Alignment.Center) {
    Canvas(Modifier.size(size * 0.62f)) {
        val s = size.toPx() * 0.62f
        drawArc(Color.White, 200f, 140f, false, topLeft = Offset(0f, 0f), size = androidx.compose.ui.geometry.Size(s, s), style = Stroke(4.dp.toPx()))
        drawArc(UC.Orange, 20f, 110f, false, topLeft = Offset(s * 0.18f, s * 0.18f), size = androidx.compose.ui.geometry.Size(s * 0.64f, s * 0.64f), style = Stroke(3.dp.toPx()))
    }
}

@Composable
fun UCrest(name: String?, size: Dp = 24.dp, you: Boolean = false) {
    val code = name?.filter { it.isLetter() || it.isDigit() }?.take(3)?.uppercase().orEmpty().padEnd(3, '-')
    Box(Modifier.size(size).clip(CircleShape).background(if (you) UC.OrangeTint else UC.Navy), Alignment.Center) {
        Text(code, style = UT.Cap.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold, color = if (you) UC.Orange else Color.White), maxLines = 1)
    }
}

@Composable
fun UProgressBar(fraction: Float) {
    Row(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(UC.Track), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(8.dp).background(UC.Orange))
    }
}

fun uNumCell(label: String) = if (label.length >= 2) 34.dp else 22.dp
fun uZoneColor(rank: Int) = when { rank <= 8 -> UC.Orange; rank <= 24 -> UC.Navy; else -> UC.Line }
