package com.arc.app.feature.friendmatch.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MailOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.arc.app.ui.theme.ArcColors
import com.arc.app.ui.theme.ArcType

/** Four quick destinations inside Friend Match, beside the Play board header. */
enum class FriendMatchQuickTab(val label: String) {
    PLAY("Play"),
    LOBBY("Lobby"),
    MATCHES("Matches"),
    STATS("Stats"),
}

/** Compact, always-labelled Friend Match quick access from ui.md §3. */
@Composable
fun FriendMatchQuickAccess(
    selected: FriendMatchQuickTab,
    onPlay: () -> Unit,
    onLobby: () -> Unit,
    onMatches: () -> Unit,
    onStats: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val actions = listOf(
        FriendMatchQuickTab.PLAY to onPlay,
        FriendMatchQuickTab.LOBBY to onLobby,
        FriendMatchQuickTab.MATCHES to onMatches,
        FriendMatchQuickTab.STATS to onStats,
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(horizontal = 20.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(ArcColors.Surface1)
            .padding(horizontal = 4.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        actions.forEach { (tab, action) ->
            val isSelected = selected == tab
            val icon = when (tab) {
                FriendMatchQuickTab.PLAY -> Icons.Filled.PlayArrow
                FriendMatchQuickTab.LOBBY -> Icons.Filled.MailOutline
                FriendMatchQuickTab.MATCHES -> Icons.Filled.Star
                FriendMatchQuickTab.STATS -> Icons.Filled.Info
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .selectable(
                        selected = isSelected,
                        role = Role.Tab,
                        onClick = action,
                    )
                    .semantics {
                        contentDescription = "${tab.label} tab"
                        stateDescription = if (isSelected) "Selected" else "Not selected"
                    }
                    .padding(vertical = 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isSelected) ArcColors.Orange else ArcColors.Text3,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = tab.label,
                    style = ArcType.Micro,
                    color = if (isSelected) ArcColors.Orange else ArcColors.Text3,
                )
                Box(
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(width = 16.dp, height = 2.dp)
                        .background(if (isSelected) ArcColors.OrangeFill else ArcColors.Surface1),
                )
            }
        }
    }
}
