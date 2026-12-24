package com.arc.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.arc.app.feature.friendmatch.ui.common.SeriesFormatUi
import com.arc.app.ui.theme.ArcColors
import com.arc.app.ui.theme.ArcShape
import com.arc.app.ui.theme.ArcSpacing
import com.arc.app.ui.theme.ArcTone
import com.arc.app.ui.theme.ArcType

/** Circular initials avatar (ui.md §1 Brand & visual assets). */
@Composable
fun ArcAvatar(
    name: String,
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp = 40.dp,
) {
    val initials = name.trim().take(2).uppercase().ifBlank { "A" }
    Box(
        modifier = modifier
            .size(size)
            .background(ArcColors.Surface3, CircleShape)
            .border(1.dp, ArcColors.LineStrong.copy(alpha = 0.4f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(initials, style = ArcType.Label, color = ArcColors.Orange)
    }
}

/** Arc brand mark: orange rounded tile with Deep Navy "A" glyph. */
@Composable
fun ArcMark(
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp = 28.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .background(ArcColors.OrangeFill, ArcShape.Tag),
        contentAlignment = Alignment.Center,
    ) {
        Text("A", style = ArcType.TitleSm, color = ArcColors.BrandNavy)
    }
}

/**
 * Room listing card (ui.md §4): avatar + host + format chip, single-line rule
 * tags, TTL countdown + progress bar (orange > 50%, yellow 20–50%, red < 20%)
 * and a tonal-orange Join action that never competes with the screen CTA.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ListingCard(
    hostName: String,
    hostHandle: String?,
    format: SeriesFormatUi,
    ruleTags: List<String>,
    countdownLabel: String,
    ttlProgress: Float,
    hasPassword: Boolean,
    isJoining: Boolean,
    onJoin: () -> Unit,
    modifier: Modifier = Modifier,
    joinA11yLabel: String = "Join $hostName's room",
    statusLabel: String? = null,
) {
    Card(
        modifier = modifier.fillMaxWidth().testTag("board_listing_card"),
        shape = ArcShape.Card,
        colors = CardDefaults.cardColors(containerColor = ArcColors.Surface1),
        border = androidx.compose.foundation.BorderStroke(1.dp, ArcColors.Line),
    ) {
        Column(modifier = Modifier.padding(ArcSpacing.CompactCardPadding)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ArcAvatar(name = hostName)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = hostName.ifBlank { "Arc player" },
                        style = ArcType.TitleSm,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!hostHandle.isNullOrBlank()) {
                        Text(text = hostHandle, style = ArcType.BodySm, maxLines = 1)
                    }
                }
                FormatChip(format = format)
            }
            if (ruleTags.isNotEmpty() || hasPassword) {
                Spacer(Modifier.height(10.dp))
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ruleTags.forEach { tag -> RuleTag(text = tag) }
                    if (hasPassword) {
                        TagChip(label = "Password protected", tone = ArcTone.YELLOW)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = countdownLabel,
                    style = ArcType.Label,
                    color = ArcColors.Text2,
                    maxLines = 1,
                    softWrap = false,
                )
                Spacer(Modifier.width(8.dp))
                TtlProgress(progress = ttlProgress)
                Spacer(Modifier.weight(1f))
                if (statusLabel != null) {
                    StatusPill(label = statusLabel, tone = ArcTone.GREEN)
                }
                Spacer(Modifier.width(8.dp))
                ArcButton(
                    text = if (isJoining) "Joining…" else "Join",
                    onClick = onJoin,
                    enabled = !isJoining,
                    variant = ArcButtonVariant.TONAL_ORANGE,
                    minHeight = ArcSpacing.ChipHeight,
                    a11yLabel = joinA11yLabel,
                    modifier = Modifier.testTag("join_button"),
                )
            }
        }
    }
}

/** Horizontal TTL progress bar, single-line and color-plus-text safe. */
@Composable
fun TtlProgress(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val clamped = progress.coerceIn(0f, 1f)
    val barColor = when {
        clamped > 0.5f -> ArcColors.OrangeFill
        clamped > 0.2f -> ArcColors.Yellow
        else -> ArcColors.Red
    }
    Canvas(
        modifier = modifier
            .height(6.dp)
            .width(64.dp)
            .semantics { contentDescription = "Time remaining ${(clamped * 100).toInt()} percent" },
    ) {
        drawLine(ArcColors.Surface3, Offset(0f, center.y), Offset(size.width, center.y), 6.dp.toPx(), StrokeCap.Round)
        drawLine(barColor, Offset(0f, center.y), Offset(size.width * clamped, center.y), 6.dp.toPx(), StrokeCap.Round)
    }
}
