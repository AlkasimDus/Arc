package com.arc.app.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.util.Locale

/**
 * Frozen v1 tabs/segmented (design-system.md §2). [ArcTabs]: 1dp baseline,
 * orange active underline, uppercase 11sp, >= 48dp targets. [ArcSegmented]:
 * white fill, 1dp hairline border, orange active segment, no shadow.
 */
@Composable
fun ArcTabs(
    tabs: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth()) {
            tabs.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                Box(
                    Modifier
                        .weight(1f)
                        .heightIn(min = ArcMinTouchTarget)
                        .clickable { onSelected(index) }
                        .semantics {
                            role = Role.Tab
                            this.selected = selected
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label.uppercase(Locale.ROOT),
                        style = ArcType.TabLabel,
                        color = if (selected) ArcInk else ArcInk3,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(3.dp)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(ArcHairlineWidth)
                    .align(Alignment.BottomCenter)
                    .background(ArcHairline),
            )
            Row(Modifier.fillMaxSize()) {
                tabs.indices.forEach { index ->
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(if (index == selectedIndex) ArcOrange else Color.Transparent),
                    )
                }
            }
        }
    }
}

/** Segmented toggle: orange active segment on white, hairline border. */
@Composable
fun ArcSegmented(
    options: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(ArcRadiusButton)
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = ArcMinTouchTarget)
            .clip(shape)
            .background(ArcWhite)
            .border(ArcHairlineWidth, ArcHairline, shape),
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(if (selected) ArcOrange else Color.Transparent)
                    .clickable { onSelected(index) }
                    .semantics {
                        role = Role.Tab
                        this.selected = selected
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    style = ArcType.Button,
                    color = if (selected) Color.White else ArcInk2,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
            }
        }
    }
}
