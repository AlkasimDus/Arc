package com.arc.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.arc.app.feature.friendmatch.ui.common.SeriesFormatUi
import com.arc.app.ui.theme.ArcColors
import com.arc.app.ui.theme.ArcShape
import com.arc.app.ui.theme.ArcSpacing
import com.arc.app.ui.theme.ArcTone
import com.arc.app.ui.theme.ArcType

/** Format chip (ui.md §4): Single = neutral, Bo3 = cyan, Bo5 = violet. */
@Composable
fun FormatChip(
    format: SeriesFormatUi?,
    modifier: Modifier = Modifier,
) {
    val tone = when (format) {
        SeriesFormatUi.BO3 -> ArcTone.CYAN
        SeriesFormatUi.BO5 -> ArcTone.VIOLET
        else -> ArcTone.NEUTRAL
    }
    val label = when (format) {
        SeriesFormatUi.SINGLE -> "SINGLE MATCH"
        SeriesFormatUi.BO3 -> "BEST OF 3 · FIRST TO 2"
        SeriesFormatUi.BO5 -> "BEST OF 5 · FIRST TO 3"
        null -> "ALL FORMATS"
    }
    TagChip(label = label, tone = tone, modifier = modifier, labelDescription = "$label format")
}

/** Status pill (ui.md §2.3 / §4): icon + dot + label, never color alone. */
@Composable
fun StatusPill(
    label: String,
    tone: ArcTone,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .heightIn(min = 28.dp)
            .background(tone.tint, ArcShape.Pill)
            .border(1.dp, tone.color.copy(alpha = 0.35f), ArcShape.Pill)
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .semantics(mergeDescendants = true) { contentDescription = "$label status" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (icon != null) {
            Icon(imageVector = icon, contentDescription = null, tint = tone.color, modifier = Modifier.size(14.dp))
        } else {
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(tone.color, androidx.compose.foundation.shape.CircleShape),
            )
        }
        Text(
            text = label,
            style = ArcType.Micro,
            color = tone.color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Compact single-line rule tag ("6 min", "Extra time", "3 subs"). */
@Composable
fun RuleTag(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = ArcType.Micro,
        color = ArcColors.Text2,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .height(ArcSpacing.ChipHeight)
            .background(ArcColors.Surface2, ArcShape.Tag)
            .padding(horizontal = 8.dp)
            .wrapContentSize(Alignment.Center),
    )
}

/** Generic tinted tag used by FormatChip and filter rows. */
@Composable
fun TagChip(
    label: String,
    tone: ArcTone,
    modifier: Modifier = Modifier,
    labelDescription: String? = null,
) {
    Row(
        modifier = modifier
            .height(ArcSpacing.ChipHeight)
            .background(tone.tint, ArcShape.Chip)
            .border(1.dp, tone.color.copy(alpha = 0.35f), ArcShape.Chip)
            .padding(horizontal = 10.dp)
            .semantics(mergeDescendants = true) {
                if (labelDescription != null) this.contentDescription = labelDescription
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = ArcType.Micro.copy(fontWeight = FontWeight.Bold),
            color = tone.color,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
