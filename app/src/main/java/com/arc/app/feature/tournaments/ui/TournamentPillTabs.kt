package com.arc.app.feature.tournaments.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.unit.dp
import com.arc.app.core.designsystem.ArcInk
import com.arc.app.core.designsystem.ArcInk2
import com.arc.app.core.designsystem.ArcOrange
import com.arc.app.core.designsystem.ArcTrack
import com.arc.app.core.designsystem.ArcType
import com.arc.app.core.designsystem.ArcWhite

/**
 * ARC-80 local pill tab bar (owner reference): active = filled pill with white
 * text + a 24x3 orange underline beneath it; inactive = light [ArcTrack] pill
 * with secondary ink. [activeFill] switches the segmented variant to the orange
 * active fill; the top-level Detail tabs use the frozen navy [ArcInk].
 */
@Composable
fun TournamentPillTabs(
    tabs: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    activeFill: Color = ArcInk,
) {
    Row(modifier.fillMaxWidth().padding(horizontal = US.Pad, vertical = US.GapItem)) {
        tabs.forEachIndexed { index, label ->
            val active = index == selectedIndex
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { onSelected(index) }
                    .semantics {
                        role = Role.Tab
                        this.selected = active
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
            ) {
                Box(
                    Modifier
                        .heightIn(min = 36.dp)
                        .padding(horizontal = 14.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (active) activeFill else ArcTrack),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = ArcType.Label,
                        color = if (active) ArcWhite else ArcInk2,
                        maxLines = 1,
                    )
                }
                if (active) {
                    Spacer(Modifier.height(6.dp))
                    Box(
                        Modifier
                            .width(24.dp)
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(ArcOrange),
                    )
                }
            }
        }
    }
}
