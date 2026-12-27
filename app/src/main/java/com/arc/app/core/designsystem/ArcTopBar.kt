package com.arc.app.core.designsystem

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Frozen v1 top bar (design-system.md §2): h56, white surface, 1dp
 * [ArcHairline] bottom rule, no shadow, Sora 24 bold [ArcInk] title,
 * 48dp actions. Brand variant for root tabs, detail for drill-ins.
 */
@Composable
fun ArcTopBar(
    modifier: Modifier = Modifier,
    wordmark: String = "Arc",
    logo: Painter? = null,
    logoContentDescription: String? = "Arc logo",
    actions: @Composable RowScope.() -> Unit = {},
) {
    ArcTopBarScaffold(modifier) {
        if (logo != null) {
            Image(logo, logoContentDescription, Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)))
            Spacer(Modifier.width(8.dp))
        }
        Text(wordmark, style = ArcType.Title, color = ArcInk, maxLines = 1)
        Spacer(Modifier.weight(1f))
        actions()
    }
}

@Composable
fun ArcDetailTopBar(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    backContentDescription: String = "Back",
    actions: @Composable RowScope.() -> Unit = {},
) {
    ArcTopBarScaffold(modifier) {
        if (onBack != null) {
            ArcTopBarAction(Icons.AutoMirrored.Filled.ArrowBack, backContentDescription, onBack)
        }
        Text(
            title,
            style = ArcType.Title,
            color = ArcInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).padding(start = if (onBack != null) 4.dp else 0.dp),
        )
        Spacer(Modifier.weight(1f))
        actions()
    }
}

/** 48dp trailing action for [ArcTopBar] / [ArcDetailTopBar]. */
@Composable
fun ArcTopBarAction(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    IconButton(onClick, modifier.size(ArcMinTouchTarget)) {
        Icon(icon, contentDescription, tint = ArcInk, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun ArcTopBarScaffold(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth().background(ArcWhite)) {
        Row(
            Modifier.fillMaxWidth().height(ArcTopBarHeight).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
        Box(Modifier.fillMaxWidth().height(ArcHairlineWidth).background(ArcHairline))
    }
}
