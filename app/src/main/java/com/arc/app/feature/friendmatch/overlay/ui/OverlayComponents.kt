package com.arc.app.feature.friendmatch.overlay.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.arc.app.R
import com.arc.app.feature.friendmatch.ui.common.FmMinTouchTarget
import com.arc.app.feature.friendmatch.ui.common.fmPoliteAnnouncement
import com.arc.app.feature.friendmatch.ui.common.formatCountdown

/** Everything a tap inside the overlay can ask of whoever shows it. */
interface OverlayWidgetCallbacks {
    fun onAction(action: OverlayAction) = Unit
    fun onEdit(edit: OverlayEdit) = Unit

    /** An explicit tap on a copy button, never anything automatic. */
    fun onCopy(text: String) = Unit
    fun onPasteCode() = Unit
    fun onTextInputActive(active: Boolean) = Unit
    fun onOpenGame() = Unit
    fun onBackToArc() = Unit
    fun onDragStart() = Unit
    fun onInteraction() = Unit
}

/** From here on two things side by side no longer fit, so they stack instead of shrinking. */
private const val STACKING_FONT_SCALE = 1.3f

@Composable
internal fun isLargeText(): Boolean = LocalDensity.current.fontScale >= STACKING_FONT_SCALE

/**
 * The scrolling middle of the panel with its actions pinned below: in landscape the panel is short,
 * and the thumb has to reach the main button without scrolling to it.
 */
@Composable
internal fun ColumnScope.PanelContent(
    footer: @Composable ColumnScope.() -> Unit = {},
    body: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .weight(1f, fill = false)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = body,
    )
    Column(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        content = footer,
    )
}

internal enum class OverlayButtonStyle { PRIMARY, TONAL, DANGER }

@Composable
internal fun OverlayButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: OverlayButtonStyle = OverlayButtonStyle.PRIMARY,
    glyph: OverlayGlyph? = null,
    enabled: Boolean = true,
    isPending: Boolean = false,
) {
    val isActive = enabled || isPending
    val content = when {
        !isActive -> OverlayColors.Text3
        style == OverlayButtonStyle.PRIMARY -> OverlayColors.OrangeInk
        style == OverlayButtonStyle.DANGER -> OverlayColors.Red
        else -> OverlayColors.Text
    }
    Surface(
        onClick = onClick,
        enabled = enabled && !isPending,
        modifier = modifier.fillMaxWidth().heightIn(min = 50.dp).semantics { role = Role.Button },
        shape = OverlayShapes.Button,
        color = when {
            !isActive || style == OverlayButtonStyle.DANGER -> Color.Transparent
            style == OverlayButtonStyle.PRIMARY -> OverlayColors.Orange
            else -> OverlayColors.Surface3
        },
        contentColor = content,
        border = when {
            !isActive -> BorderStroke(1.dp, OverlayColors.Line)
            style == OverlayButtonStyle.DANGER -> BorderStroke(1.dp, OverlayColors.Red.copy(alpha = 0.45f))
            else -> null
        },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isPending) {
                CircularProgressIndicator(Modifier.size(18.dp), color = content, strokeWidth = 2.dp)
            } else if (glyph != null) {
                OverlayIcon(glyph, tint = content)
            }
            Text(text, style = OverlayType.Body.copy(fontWeight = OverlayType.Label.fontWeight), textAlign = TextAlign.Center)
        }
    }
}

/** A quiet text link below the main button. */
@Composable
internal fun OverlayLink(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = OverlayColors.Text2,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = FmMinTouchTarget).semantics { role = Role.Button },
        shape = OverlayShapes.Button,
        color = Color.Transparent,
        contentColor = if (enabled) color else OverlayColors.Text3,
    ) {
        Box(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
            Text(text, style = OverlayType.Label, textAlign = TextAlign.Center)
        }
    }
}

@Composable
internal fun OverlayIconButton(
    glyph: OverlayGlyph,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** The 48 dp around it stay tappable whatever is drawn inside. */
    background: Color = Color.Transparent,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.size(FmMinTouchTarget).semantics {
            role = Role.Button
            contentDescription = label
        },
        shape = CircleShape,
        color = Color.Transparent,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Box(Modifier.size(34.dp).background(background, CircleShape), contentAlignment = Alignment.Center) {
                OverlayIcon(glyph, tint = if (enabled) OverlayColors.Text2 else OverlayColors.Text3)
            }
        }
    }
}

/** Two equal choices: side by side, or one above the other when the text is large. */
@Composable
internal fun PairLayout(first: @Composable (Modifier) -> Unit, second: @Composable (Modifier) -> Unit) {
    if (isLargeText()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            first(Modifier)
            second(Modifier)
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            first(Modifier.weight(1f))
            second(Modifier.weight(1f))
        }
    }
}

@Composable
internal fun OverlayCard(
    modifier: Modifier = Modifier,
    tone: OverlayTone? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(tone?.color?.copy(alpha = 0.12f) ?: OverlayColors.Surface2, OverlayShapes.Card)
            .border(1.dp, tone?.color?.copy(alpha = 0.4f) ?: OverlayColors.Line, OverlayShapes.Card)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
internal fun OverlayHeading(text: String, modifier: Modifier = Modifier, style: TextStyle = OverlayType.TitleSm) {
    Text(text, style = style, color = OverlayColors.Text, modifier = modifier.semantics { heading() })
}

@Composable
internal fun OverlayNote(text: String, glyph: OverlayGlyph? = null) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (glyph != null) OverlayIcon(glyph, tint = OverlayColors.Text2, size = 14.dp)
        Text(text, style = OverlayType.BodySm, color = OverlayColors.Text2)
    }
}

/** A line of state: glyph, color and words together. Announced when it changes. */
@Composable
internal fun OverlayStatusRow(glyph: OverlayGlyph, tint: Color, text: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fmPoliteAnnouncement(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OverlayIcon(glyph, tint = tint)
        Text(text, style = OverlayType.Label, color = OverlayColors.Text)
    }
}

/** Counts down every second for the eye and in whole minutes for the ear. */
@Composable
internal fun OverlayCountdown(secondsLeft: Long?, modifier: Modifier = Modifier, style: TextStyle = OverlayType.Label) {
    if (secondsLeft == null) return
    val minutes = ((secondsLeft + 59) / 60).toInt()
    val spoken = pluralStringResource(R.plurals.fm_overlay_minutes_left, minutes, minutes)
    Row(
        modifier = modifier.clearAndSetSemantics { contentDescription = spoken },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val color = if (secondsLeft < 60) OverlayColors.Yellow else OverlayColors.Text2
        OverlayIcon(OverlayGlyph.CLOCK, tint = color, size = 14.dp)
        Text(formatCountdown(secondsLeft), style = style, color = color)
    }
}

/** Why the last tap did not work. */
@Composable
internal fun OverlayNoticeRow(state: OverlayUiState) {
    val name = state.match.opponentName
    val text = when (state.local.notice) {
        null -> return
        OverlayNotice.INVALID_CODE -> stringResource(R.string.fm_overlay_notice_invalid_code)
        OverlayNotice.RATE_LIMITED -> state.local.retryAfterSeconds
            ?.let { pluralStringResource(R.plurals.fm_overlay_notice_rate_limited_for, it, it) }
            ?: stringResource(R.string.fm_overlay_notice_rate_limited)
        OverlayNotice.CODE_NOT_SHARED -> stringResource(R.string.fm_overlay_waiting_code)
        OverlayNotice.CODE_MISSING -> stringResource(R.string.fm_overlay_notice_code_missing)
        OverlayNotice.OPPONENT_NOT_IN_ROOM -> stringResource(R.string.fm_overlay_notice_not_in_room, name)
        OverlayNotice.MATCH_MOVED_ON -> stringResource(R.string.fm_overlay_notice_moved_on)
        OverlayNotice.NO_CONNECTION -> stringResource(R.string.fm_overlay_notice_no_connection)
        OverlayNotice.FAILED -> stringResource(R.string.fm_overlay_notice_failed)
        OverlayNotice.GAME_NOT_INSTALLED -> stringResource(R.string.fm_overlay_game_not_installed)
        OverlayNotice.GAME_NOT_OPENED -> stringResource(R.string.fm_overlay_game_failed)
    }
    OverlayStatusRow(OverlayGlyph.ALERT, OverlayColors.Yellow, text)
}
