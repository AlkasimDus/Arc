package com.arc.app.core.image

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.arc.app.BuildConfig
import com.arc.app.core.designsystem.ArcColors

/**
 * Avatar circle with an initials fallback (docs/05 §6). The initials stay underneath the image, so
 * a slow, missing or refused picture never leaves a hole or shifts the row.
 *
 * Decorative: the player's name always stands next to it, and hearing it twice helps nobody.
 */
@Composable
fun PlayerAvatar(
    displayName: String,
    avatarUrl: String?,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
) {
    val url = remember(avatarUrl) { trustedAvatarUrl(avatarUrl) }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(ArcColors.NAVY_700))
            .clearAndSetSemantics { },
    ) {
        Text(
            text = remember(displayName) { initialsOf(displayName) },
            color = Color(ArcColors.WHITE),
            style = MaterialTheme.typography.labelLarge,
        )
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * Accepts pictures from Arc's own public `avatars` bucket only. `avatar_url` is free text that
 * players write themselves; loading any address would hand the IP address of everyone who scrolls
 * past to whoever runs that server.
 */
internal fun trustedAvatarUrl(url: String?, projectUrl: String = BuildConfig.SUPABASE_URL): String? =
    url?.takeIf { it.startsWith("$projectUrl/storage/v1/object/public/avatars/") && ".." !in it }

internal fun initialsOf(displayName: String): String {
    val words = displayName.split(' ').filter { it.isNotBlank() }
    val picked = if (words.size > 1) listOf(words.first(), words.last()) else words
    // By code point, so that a name starting with an emoji does not turn into half a character.
    return picked.joinToString("") { String(Character.toChars(it.codePointAt(0))).uppercase() }.ifEmpty { "?" }
}
