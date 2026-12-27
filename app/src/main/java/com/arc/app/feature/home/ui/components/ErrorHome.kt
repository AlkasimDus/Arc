package com.arc.app.feature.home.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.arc.app.feature.home.ui.theme.HomeSizeClass
import com.arc.app.feature.home.ui.theme.HomeSpacing
import com.arc.app.feature.home.ui.theme.HomeType
import com.arc.app.feature.home.ui.theme.LocalHomeMetrics

/**
 * Feed error state: ink headline, secondary body and an orange retry CTA (>=48dp).
 * Use when the feed failed and nothing cached is worth showing.
 *
 * Vertical spacing scales with [LocalHomeMetrics.vs]; the 48dp [HomeRetryCta] floor stays fixed.
 * Centered and capped at 600dp on [HomeSizeClass.Medium]/[HomeSizeClass.Expanded].
 */
@Composable
fun ErrorHome(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = "Something went wrong",
    body: String = "We couldn't load your home feed. Check your connection and try again.",
    ctaLabel: String = "Retry",
) {
    val metrics = LocalHomeMetrics.current
    val columnModifier = if (metrics.sizeClass != HomeSizeClass.Compact) {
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
        Column(
            modifier = columnModifier
                .testTag(HomeComponentTags.Error),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(metrics.vs(HomeSpacing.ItemGap)),
        ) {
            Text(
                text = title,
                style = HomeType.SectionTitle,
                textAlign = TextAlign.Center,
            )
            Text(
                text = body,
                style = HomeType.Body,
                textAlign = TextAlign.Center,
            )
            HomeRetryCta(
                label = ctaLabel,
                onClick = onRetry,
                testTag = HomeComponentTags.ErrorRetry,
            )
        }
    }
}
