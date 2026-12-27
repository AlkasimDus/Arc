package com.arc.app.feature.home.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.arc.app.feature.home.ui.theme.HomeColors
import com.arc.app.feature.home.ui.theme.HomeShape
import com.arc.app.feature.home.ui.theme.HomeSizeClass
import com.arc.app.feature.home.ui.theme.HomeSpacing
import com.arc.app.feature.home.ui.theme.HomeType
import com.arc.app.feature.home.ui.theme.LocalHomeMetrics

/**
 * Stale-cache banner: track background, secondary message, orange retry >=48dp.
 * TalkBack reads the banner once through its `contentDescription` (the visible message node is
 * cleared to avoid a double announcement) and the retry as a separate Button.
 *
 * Vertical padding scales with [LocalHomeMetrics.vs]; horizontal padding, spacing and the 48dp
 * [HomeRetryCta] floor stay fixed. Centered and capped at 600dp on
 * [HomeSizeClass.Medium]/[HomeSizeClass.Expanded].
 */
@Composable
fun OfflineRetryBanner(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    message: String = "You're offline. Showing saved content.",
    retryLabel: String = "Retry",
) {
    val metrics = LocalHomeMetrics.current
    val rowModifier = if (metrics.sizeClass != HomeSizeClass.Compact) {
        Modifier
            .widthIn(max = metrics.contentMaxWidth ?: 600.dp)
            .fillMaxWidth()
    } else {
        Modifier.fillMaxWidth()
    }
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Row(
            modifier = rowModifier
                .clip(HomeShape.Tile)
                .background(HomeColors.Track)
                .padding(
                    horizontal = HomeSpacing.Horizontal,
                    vertical = metrics.vs(HomeSpacing.ItemGap),
                )
                .semantics { contentDescription = message }
                .testTag(HomeComponentTags.OfflineBanner),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap),
        ) {
            Text(
                text = message,
                style = HomeType.Body,
                modifier = Modifier
                    .weight(1f)
                    .clearAndSetSemantics { },
            )
            HomeRetryCta(
                label = retryLabel,
                onClick = onRetry,
                testTag = HomeComponentTags.OfflineRetry,
            )
        }
    }
}
