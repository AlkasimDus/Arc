package com.arc.app.feature.friendmatch.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.arc.app.core.designsystem.ArcEmptyState
import com.arc.app.ui.components.ArcButton
import com.arc.app.ui.components.ArcButtonVariant
import com.arc.app.ui.components.StatusPill
import com.arc.app.ui.theme.ArcColors
import com.arc.app.ui.theme.ArcShape
import com.arc.app.ui.theme.ArcSpacing
import com.arc.app.ui.theme.ArcTone

/** Minimum accessible touch target (48 dp) shared across Friend Match UI. */
val FmMinTouchTarget = 48.dp

enum class FmStatusTone(val color: Long, val icon: ImageVector, val arcTone: ArcTone) {
    POSITIVE(ArcColors.Green.value.toLong(), Icons.Filled.Check, ArcTone.GREEN),
    NEGATIVE(ArcColors.Red.value.toLong(), Icons.Filled.Close, ArcTone.RED),
    CAUTION(ArcColors.Yellow.value.toLong(), Icons.Filled.Warning, ArcTone.YELLOW),
    NEUTRAL(ArcColors.Text2.value.toLong(), Icons.Filled.Info, ArcTone.NEUTRAL),
}

/** Status is always text + symbol + color — never color-only (ARC-30 a11y). */
@Composable
fun FmStatusChip(
    label: String,
    tone: FmStatusTone,
    modifier: Modifier = Modifier,
) {
    StatusPill(
        label = label,
        tone = tone.arcTone,
        icon = tone.icon,
        modifier = modifier,
    )
}

@Composable
fun FmSectionTitle(
    text: String,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = text, style = MaterialTheme.typography.titleMedium)
        trailing?.invoke()
    }
}

@Composable
fun FmTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(ArcColors.Bg)
            .heightIn(min = FmMinTouchTarget)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.sizeIn(minWidth = FmMinTouchTarget, minHeight = FmMinTouchTarget),
            ) {
                Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
    }
    HorizontalDivider(color = ArcColors.Line)
}

/** Single-line or multi-line actionable error with polite screen-reader announcement. */
@Composable
fun FmErrorBanner(
    failure: FriendMatchFailure,
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val copy = failure.toErrorCopy()
    FmMessageBanner(
        title = copy.title,
        body = copy.body,
        actionLabel = copy.retryLabel?.takeIf { onRetry != null },
        onAction = onRetry,
        tone = FmStatusTone.NEGATIVE,
        modifier = modifier,
    )
}

@Composable
fun FmMessageBanner(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    tone: FmStatusTone = FmStatusTone.NEUTRAL,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = ArcShape.Card,
        colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = ArcColors.Surface1),
        border = androidx.compose.foundation.BorderStroke(1.dp, ArcColors.Line),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = tone.icon,
                contentDescription = null,
                tint = Color(tone.color),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleMedium)
                Text(text = body, style = MaterialTheme.typography.bodyMedium)
                if (actionLabel != null && onAction != null) {
                    Spacer(Modifier.height(6.dp))
                    TextButton(
                        onClick = onAction,
                        modifier = Modifier.sizeIn(minHeight = FmMinTouchTarget),
                    ) { Text(actionLabel) }
                }
            }
        }
    }
}

/** Announces result confirmation, quick chat, and state changes to TalkBack. */
@Composable
fun FmLiveAnnouncement(text: String?, modifier: Modifier = Modifier) {
    if (!text.isNullOrBlank()) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

@Composable
fun FmLoadingState(
    label: String = "Loading…",
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator()
        Spacer(Modifier.width(12.dp))
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun FmAsyncContent(
    isLoading: Boolean,
    items: List<*>,
    emptyTitle: String,
    emptyBody: String,
    emptyActionLabel: String? = null,
    onEmptyAction: (() -> Unit)? = null,
    emptyContent: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    when {
        isLoading -> FmLoadingState()
        items.isEmpty() -> if (emptyContent != null) {
            emptyContent()
        } else {
            ArcEmptyState(
                icon = Icons.Filled.Info,
                title = emptyTitle,
                body = emptyBody,
                actionLabel = emptyActionLabel,
                onAction = onEmptyAction,
            )
        }
        else -> content()
    }
}

@Composable
fun FmRulesSummary(
    seriesFormat: SeriesFormatUi,
    teamType: TeamTypeUi,
    rules: MatchRulesUi,
    platform: PlatformUi = PlatformUi.EFOOTBALL_ANDROID,
    region: String? = null,
    language: String? = null,
    expiresAt: String? = null,
    ttlSeconds: Int? = null,
    nowMillis: Long = System.currentTimeMillis(),
) {
    val details = buildList {
        add("${platform.wire} · ${seriesFormat.wire} · ${teamType.wire}")
        add("${rules.matchLengthMinutes} min · extra time ${if (rules.extraTime) "on" else "off"} · penalties ${if (rules.penalties) "on" else "off"} · ${rules.maxSubstitutions} subs")
        if (region != null || language != null) add(listOfNotNull(region, language).joinToString(" · "))
        val seconds = secondsUntilServerDeadline(expiresAt, nowMillis) ?: ttlSeconds?.toLong()
        if (seconds != null) add("Time left (estimate): ${formatCountdown(seconds)}")
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        details.forEach { line ->
            Text(text = line, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Display hint only; server `expires_at` decides expiry (§6). */
@Composable
fun FmCountdownHint(expiresAt: String?, prefix: String, nowMillis: Long = System.currentTimeMillis()) {
    val seconds = secondsUntilServerDeadline(expiresAt, nowMillis) ?: return
    Text(
        text = "$prefix ${formatCountdown(seconds)}",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
fun FmConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    dismissLabel: String = "Cancel",
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title, style = MaterialTheme.typography.titleMedium) },
        text = { Text(text = body, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                modifier = Modifier.sizeIn(minHeight = FmMinTouchTarget),
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.sizeIn(minHeight = FmMinTouchTarget),
            ) { Text(dismissLabel) }
        },
    )
}

@Composable
fun FmPrimaryButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    a11yLabel: String? = null,
) {
    ArcButton(
        text = text,
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        variant = ArcButtonVariant.PRIMARY,
        a11yLabel = a11yLabel,
    )
}

@Composable
fun FmSecondaryButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    a11yLabel: String? = null,
    maxLines: Int = Int.MAX_VALUE,
    softWrap: Boolean = true,
) {
    ArcButton(
        text = text,
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        variant = ArcButtonVariant.SECONDARY,
        a11yLabel = a11yLabel,
        maxLines = maxLines,
        softWrap = softWrap,
    )
}

/** Clickable card row wrapper with accessible label and minimum touch height. */
@Composable
fun FmClickableCard(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .heightIn(min = FmMinTouchTarget)
            .clickable(onClickLabel = contentDescription, onClick = onClick),
        shape = ArcShape.Card,
        colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = ArcColors.Surface1),
        border = androidx.compose.foundation.BorderStroke(1.dp, ArcColors.Line),
    ) {
        Column(modifier = Modifier.padding(14.dp)) { content() }
    }
}
