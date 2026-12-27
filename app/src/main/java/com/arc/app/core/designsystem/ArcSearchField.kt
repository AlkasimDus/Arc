package com.arc.app.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Frozen v1 search field: [ArcTrack] pill, h48, search glyph, muted hint,
 * optional 48dp trailing filter, no shadow (Home parity geometry).
 */
@Composable
fun ArcSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Search",
    onSearch: (() -> Unit)? = null,
    onFilterClick: (() -> Unit)? = null,
    filterIcon: ImageVector? = null,
    searchContentDescription: String = "Search",
    filterContentDescription: String = "Filter",
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(ArcSearchFieldHeight)
            .background(ArcTrack, CircleShape)
            .padding(start = 16.dp, end = 4.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = null,
                tint = ArcInk3,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch?.invoke() }),
                textStyle = ArcType.Body.copy(color = ArcInk),
                cursorBrush = SolidColor(ArcOrange),
                modifier = Modifier
                    .weight(1f)
                    .semantics { contentDescription = searchContentDescription },
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty()) {
                            Text(
                                text = placeholder,
                                style = ArcType.Body,
                                color = ArcInk3,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        } else {
                            inner()
                        }
                    }
                },
            )
            if (onFilterClick != null && filterIcon != null) {
                IconButton(
                    onClick = onFilterClick,
                    modifier = Modifier.size(ArcMinTouchTarget),
                ) {
                    Icon(
                        imageVector = filterIcon,
                        contentDescription = filterContentDescription,
                        tint = ArcInk,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }
}
