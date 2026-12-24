package com.arc.app.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.arc.app.ui.theme.ArcColors
import com.arc.app.ui.theme.ArcShape
import com.arc.app.ui.theme.ArcSpacing
import com.arc.app.ui.theme.ArcType

/** Masked code text (`•••• ••••`) used when a revealed code is hidden. */
fun maskCode(): String = "•••• ••••"

/**
 * CodeDisplay (ui.md §4): masked by default, revealed as grouped `1234 5678`
 * in 32sp orange on an orange-tint card, copy button with "Copied ✓" state,
 * and a 30s auto-hide progress bar + countdown.
 */
@Composable
fun CodeDisplay(
    code: String,
    revealed: Boolean,
    countdownSeconds: Int? = null,
    autoHideProgress: Float? = null,
    copied: Boolean = false,
    password: String? = null,
    onReveal: (() -> Unit)? = null,
    onCopy: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = ArcShape.Card,
        colors = CardDefaults.cardColors(containerColor = ArcColors.OrangeTint),
        border = androidx.compose.foundation.BorderStroke(1.dp, ArcColors.OrangeBorder),
    ) {
        Column(modifier = Modifier.padding(ArcSpacing.CardPadding)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("MATCH ROOM NO.", style = ArcType.Overline)
                if (countdownSeconds != null && revealed) {
                    Text("${countdownSeconds}s", style = ArcType.Label, color = ArcColors.Orange)
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = if (revealed) formatCodeGrouped(code) else maskCode(),
                style = ArcType.Code,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        contentDescription = if (revealed) "Room code ${formatCodeGrouped(code)}" else "Room code hidden, double tap to reveal"
                    },
            )
            if (!password.isNullOrBlank() && revealed) {
                Text("Password $password", style = ArcType.BodySm, color = ArcColors.Text2)
            }
            if (autoHideProgress != null && revealed) {
                Spacer(Modifier.height(8.dp))
                TtlProgress(progress = autoHideProgress)
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!revealed && onReveal != null) {
                    ArcButton(text = "Reveal", onClick = onReveal, variant = ArcButtonVariant.TONAL_ORANGE, modifier = Modifier.weight(1f).testTag("reveal_code_button"))
                }
                if (revealed && onCopy != null) {
                    ArcButton(
                        text = if (copied) "Copied ✓" else "Copy code",
                        onClick = onCopy,
                        variant = ArcButtonVariant.PRIMARY,
                        modifier = Modifier.weight(1f).testTag("copy_code_button"),
                    )
                }
            }
        }
    }
}
