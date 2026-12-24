package com.arc.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.arc.app.ui.theme.ArcColors
import com.arc.app.ui.theme.ArcShape
import com.arc.app.ui.theme.ArcType

/**
 * 8-digit numeric code input in two groups of four (ui.md §4).
 * Strips non-digits, preserves leading zeroes and uses the numeric keyboard;
 * [value] is always the raw 8-or-fewer-digit string.
 */
@Composable
fun CodeInput(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    error: String? = null,
) {
    val digits = value.filter { it in '0'..'9' }.take(8)
    Column(modifier = modifier.fillMaxWidth()) {
        BasicTextField(
            value = digits,
            onValueChange = { raw -> onValueChange(raw.filter { it in '0'..'9' }.take(8)) },
            enabled = enabled,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("code_input")
                .semantics { contentDescription = "8-digit match room number" },
            decorationBox = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    (0 until 4).forEach { index -> DigitBox(digits, index, isActive = digits.length == index) }
                    Spacer(Modifier.width(8.dp))
                    (4 until 8).forEach { index -> DigitBox(digits, index, isActive = digits.length == index) }
                }
            },
        )
        if (error != null) {
            Text(text = error, style = ArcType.BodySm, color = ArcColors.Red, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
private fun DigitBox(digits: String, index: Int, isActive: Boolean) {
    Box(
        modifier = Modifier
            .height(46.dp)
            .width(36.dp)
            .background(ArcColors.Surface2, ArcShape.Input)
            .border(
                width = if (isActive) 2.dp else 1.dp,
                color = if (isActive) ArcColors.Orange else ArcColors.Line,
                shape = ArcShape.Input,
            )
            .testTag("code_digit_${index + 1}")
            .semantics { contentDescription = "Digit ${index + 1} of 8" },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = digits.getOrNull(index)?.toString() ?: "·",
            style = ArcType.Title.copy(textAlign = TextAlign.Center),
            color = if (digits.length > index) ArcColors.Text else ArcColors.Text3,
            maxLines = 1,
        )
    }
}

/** Grouped display `1234 5678` for an 8-digit code, preserving leading zeroes. */
fun formatCodeGrouped(code: String): String {
    val digits = code.filter { it in '0'..'9' }.take(8)
    return if (digits.length > 4) "${digits.take(4)} ${digits.drop(4)}" else digits
}
