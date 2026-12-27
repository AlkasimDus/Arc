package com.arc.app.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * One shared-shell destination. [label] must equal the screen title
 * (naming parity: "Chat", not "Chats"). [badgeCount] is a count only.
 */
data class ArcBottomNavItem(
    val label: String,
    val icon: ImageVector,
    val badgeCount: Int = 0,
)

/**
 * Frozen v1 bottom bar (design-system.md §2, DEC-007): WHITE surface, 1dp
 * [ArcHairline] top rule, h80, no shadow. Active = orange icon/label +
 * 24x3 orange underline; inactive [ArcInk3]; red count badge; NO tiles.
 */
@Composable
fun ArcBottomNav(
    items: List<ArcBottomNavItem>,
    selectedIndex: Int,
    onItemSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth().background(ArcWhite)) {
        Box(Modifier.fillMaxWidth().height(ArcHairlineWidth).background(ArcHairline))
        Row(Modifier.fillMaxWidth().height(ArcBottomNavHeight)) {
            items.forEachIndexed { index, item ->
                val active = index == selectedIndex
                val tint = if (active) ArcOrange else ArcInk3
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable { onItemSelected(index) }
                        .semantics {
                            role = Role.Tab
                            selected = active
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(Modifier.weight(1f))
                    Box(contentAlignment = Alignment.TopCenter) {
                        Icon(
                            item.icon,
                            if (item.badgeCount > 0) "${item.label}, ${item.badgeCount} unread" else item.label,
                            tint = tint,
                            modifier = Modifier.size(24.dp),
                        )
                        if (item.badgeCount > 0) {
                            Box(
                                Modifier
                                    .offset(x = 10.dp, y = (-6).dp)
                                    .heightIn(min = 16.dp)
                                    .background(ArcBadgeRed, CircleShape)
                                    .padding(horizontal = 4.dp, vertical = 1.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    if (item.badgeCount > 99) "99+" else item.badgeCount.toString(),
                                    style = ArcType.Label.copy(fontWeight = FontWeight.Bold, color = Color.White),
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(item.label, style = ArcType.Label, color = tint, maxLines = 1)
                    Spacer(Modifier.height(6.dp))
                    Box(
                        Modifier
                            .width(24.dp)
                            .height(3.dp)
                            .background(if (active) ArcOrange else Color.Transparent),
                    )
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}
