package com.arc.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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

/**
 * Filter chip with a 48dp hit area and a 34dp visual. Selected state is the
 * 10% orange fill + orange outline/text, not the generic tinted-tag treatment.
 */
@Composable
fun ArcFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    a11yLabel: String = label,
) {
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .semantics {
                contentDescription = a11yLabel
                stateDescription = if (selected) "Selected" else "Not selected"
            },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .height(34.dp)
                .defaultMinSize(minWidth = 52.dp)
                .background(
                    color = if (selected) ArcColors.FilterSelectedFill else ArcColors.Surface2,
                    shape = ArcShape.Pill,
                )
                .border(
                    width = if (selected) 1.5.dp else 1.dp,
                    color = if (selected) ArcColors.Orange else ArcColors.LineStrong.copy(alpha = 0.55f),
                    shape = ArcShape.Pill,
                )
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (selected) {
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier
                        .size(5.dp)
                        .background(ArcColors.OrangeFill, androidx.compose.foundation.shape.CircleShape),
                )
            }
            Text(
                text = label,
                style = ArcType.Micro.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
                color = if (selected) ArcColors.Orange else ArcColors.Text2,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Brand segmented control: surface-2 track and lifted surface-3 selection. */
@Composable
fun ArcSegmentedControl(
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = "Choose an option",
) {
    Row(
        modifier = modifier
            .background(ArcColors.Surface2, ArcShape.Button)
            .border(1.dp, ArcColors.Line, ArcShape.Button)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .selectable(
                        selected = isSelected,
                        role = Role.Tab,
                        onClick = { onSelect(option) },
                    )
                    .background(if (isSelected) ArcColors.Surface3 else androidx.compose.ui.graphics.Color.Transparent)
                    .semantics(mergeDescendants = true) {
                        this.contentDescription = "$contentDescription: $option"
                        stateDescription = if (isSelected) "Selected" else "Not selected"
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = option,
                    style = ArcType.Label,
                    color = if (isSelected) ArcColors.Orange else ArcColors.Text2,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
