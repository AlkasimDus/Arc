package com.arc.app.feature.home.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.arc.app.feature.home.ui.theme.HomeColors
import com.arc.app.feature.home.ui.theme.HomeShape
import com.arc.app.feature.home.ui.theme.HomeSpacing
import com.arc.app.feature.home.ui.theme.HomeType

/**
 * Stale-cache banner: track background, secondary message, orange retry >=48dp.
 * TalkBack reads the banner once through its `contentDescription` (the visible message node is
 * cleared to avoid a double announcement) and the retry as a separate Button.
 */
@Composable
fun OfflineRetryBanner(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    message: String = "You're offline. Showing saved content.",
    retryLabel: String = "Retry",
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(HomeShape.Tile)
            .background(HomeColors.Track)
            .padding(horizontal = HomeSpacing.Horizontal, vertical = HomeSpacing.ItemGap)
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
