package com.arc.app.feature.friendmatch.ui.createroom

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.drawscope.Stroke
import com.arc.app.core.designsystem.ArcTheme
import com.arc.app.feature.friendmatch.ui.common.FmErrorBanner
import com.arc.app.feature.friendmatch.ui.common.FmLiveAnnouncement
import com.arc.app.feature.friendmatch.ui.common.FmMessageBanner
import com.arc.app.feature.friendmatch.ui.common.FmPrimaryButton
import com.arc.app.feature.friendmatch.ui.common.FmSecondaryButton
import com.arc.app.feature.friendmatch.ui.common.FmStatusTone
import com.arc.app.feature.friendmatch.ui.common.FmMinTouchTarget
import com.arc.app.feature.friendmatch.ui.common.PlatformUi
import com.arc.app.feature.friendmatch.ui.common.SeriesFormatUi
import com.arc.app.feature.friendmatch.ui.common.TeamTypeUi
import com.arc.app.feature.friendmatch.ui.common.formatGameCode
import com.arc.app.ui.components.ArcFilterChip
import com.arc.app.ui.components.ArcSegmentedControl
import com.arc.app.ui.theme.ArcColors
import com.arc.app.ui.theme.ArcShape
import com.arc.app.ui.theme.ArcType

/** ARC-29 — 3-step Create Room wizard with the ui.md §5.3 visual hierarchy. */
@Composable
fun CreateRoomContent(
    state: CreateRoomWizardState,
    seriesEnabled: Boolean,
    onIntent: (CreateRoomIntent) -> Unit,
    onSubmit: () -> Unit,
    onCreated: () -> Unit,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArcColors.Bg),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = {
                    if (state.step == CreateRoomStep.SETUP) onBack() else onIntent(CreateRoomIntent.Back)
                },
                modifier = Modifier.heightIn(min = FmMinTouchTarget),
            ) {
                Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
            }
            Text(
                text = "Create room · Step ${state.step.ordinal + 1} of 3",
                style = ArcType.TitleSm,
                modifier = Modifier.weight(1f),
                maxLines = 1,
            )
            IconButton(onClick = onBack, modifier = Modifier.heightIn(min = FmMinTouchTarget)) {
                Icon(Icons.Filled.Close, contentDescription = "Close create room")
            }
        }
        LinearProgressIndicator(
            progress = { (state.step.ordinal + 1) / CreateRoomStep.entries.size.toFloat() },
            modifier = Modifier.fillMaxWidth().height(4.dp),
            color = ArcColors.OrangeFill,
            trackColor = ArcColors.Surface2,
        )
        FmLiveAnnouncement(state.announcement)
        state.serverFailure?.let { FmErrorBanner(failure = it) }

        val created = state.createdListing
        if (created != null) {
            Column(
                modifier = Modifier.fillMaxSize().padding(top = 8.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                FmMessageBanner(
                    title = "Room posted",
                    body = "Your room is open for ${created.ttlSeconds ?: 900} seconds. Don't share the code outside the match.",
                    tone = FmStatusTone.POSITIVE,
                )
                FmPrimaryButton(
                    text = "Back to rooms",
                    onClick = onCreated,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                when (state.step) {
                    CreateRoomStep.SETUP -> SetupStep()
                    CreateRoomStep.RULES -> RulesStep(state, seriesEnabled, onIntent)
                    CreateRoomStep.CODE -> CodeStep(state, onIntent)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.step != CreateRoomStep.SETUP) {
                    FmSecondaryButton(
                        text = "Back",
                        onClick = { onIntent(CreateRoomIntent.Back) },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (state.step != CreateRoomStep.CODE) {
                    FmPrimaryButton(
                        text = if (state.step == CreateRoomStep.SETUP) "I have the code" else "Continue",
                        onClick = { onIntent(CreateRoomIntent.Next) },
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    FmPrimaryButton(
                        text = if (state.submitting) "Publishing…" else "Publish listing",
                        onClick = onSubmit,
                        enabled = !state.submitting,
                        modifier = Modifier.weight(1f).testTag("publish_listing"),
                    )
                }
            }
        }
    }
}

@Composable
private fun SetupStep() {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Set up your room in eFootball", style = ArcType.Title)
        Text(
            "Create the match first, then publish it here for an opponent.",
            style = ArcType.BodySm,
            color = ArcColors.Text2,
        )
        Card(
            shape = ArcShape.Card,
            colors = CardDefaults.cardColors(containerColor = ArcColors.Surface1),
            border = BorderStroke(1.dp, ArcColors.Line),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SetupPitchIllustration(
                    modifier = Modifier.fillMaxWidth().height(112.dp),
                )
                SetupInstruction("1", "Open Match → Friend Match.")
                SetupInstruction("2", "Create a 1 vs 1 Match Room and set the agreed rules.")
                SetupInstruction("3", "Copy the 8-digit Match Room No.")
            }
        }
        Text(
            "Keep eFootball open — you’ll enter the code in Arc after someone joins.",
            style = ArcType.BodySm,
            color = ArcColors.Text2,
        )
    }
}

@Composable
private fun SetupPitchIllustration(modifier: Modifier = Modifier) {
    Canvas(
        modifier = modifier.semantics {
            contentDescription = "Abstract football pitch illustration"
        },
    ) {
        val stroke = 1.5.dp.toPx()
        val inset = 6.dp.toPx()
        val fieldWidth = size.width - inset * 2
        val fieldHeight = size.height - inset * 2
        val line = ArcColors.Cyan.copy(alpha = 0.55f)
        drawRoundRect(
            color = line,
            topLeft = Offset(inset, inset),
            size = Size(fieldWidth, fieldHeight),
            cornerRadius = CornerRadius(10.dp.toPx()),
            style = Stroke(stroke),
        )
        drawLine(line, Offset(size.width / 2f, inset), Offset(size.width / 2f, size.height - inset), stroke)
        drawCircle(
            color = line,
            radius = fieldHeight * 0.22f,
            center = Offset(size.width / 2f, size.height / 2f),
            style = Stroke(stroke),
        )
        drawArc(
            color = ArcColors.OrangeFill.copy(alpha = 0.85f),
            startAngle = -55f,
            sweepAngle = 110f,
            useCenter = false,
            topLeft = Offset(size.width / 2f - 11.dp.toPx(), size.height / 2f - 11.dp.toPx()),
            size = Size(22.dp.toPx(), 22.dp.toPx()),
            style = Stroke(2.dp.toPx()),
        )
    }
}

@Composable
private fun SetupInstruction(number: String, text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(number, style = ArcType.Label, color = ArcColors.Orange)
        Text(text, style = ArcType.Body, color = ArcColors.Text)
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun RulesStep(
    state: CreateRoomWizardState,
    seriesEnabled: Boolean,
    onIntent: (CreateRoomIntent) -> Unit,
) {
    var passwordEnabled by remember(state.password.isNotEmpty()) {
        mutableStateOf(state.password.isNotEmpty())
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Match rules", style = ArcType.Title)
        Text("These settings must match the room you create in eFootball.", style = ArcType.BodySm)

        Text("Series format", style = ArcType.Overline)
        val formats = if (seriesEnabled) SeriesFormatUi.entries else listOf(SeriesFormatUi.SINGLE)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            formats.forEach { format ->
                val selected = state.seriesFormat == format
                val title = when (format) {
                    SeriesFormatUi.SINGLE -> "Single"
                    SeriesFormatUi.BO3 -> "Best of 3"
                    SeriesFormatUi.BO5 -> "Best of 5"
                }
                val description = when (format) {
                    SeriesFormatUi.SINGLE -> "1 game"
                    SeriesFormatUi.BO3 -> "First to 2"
                    SeriesFormatUi.BO5 -> "First to 3"
                }
                Card(
                    onClick = { onIntent(CreateRoomIntent.SetFormat(format)) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 108.dp)
                        .testTag("series_format_option")
                        .semantics {
                            role = Role.RadioButton
                            this.selected = selected
                            contentDescription = "$title, $description"
                        },
                    shape = ArcShape.Button,
                    colors = CardDefaults.cardColors(
                        containerColor = if (selected) ArcColors.SeriesSelectedTint else ArcColors.Surface1,
                    ),
                    border = BorderStroke(
                        width = if (selected) 1.5.dp else 1.dp,
                        color = if (selected) ArcColors.Orange else ArcColors.Line,
                    ),
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(10.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        if (selected) {
                            Icon(
                                Icons.Filled.Check,
                                contentDescription = "Selected",
                                tint = ArcColors.Orange,
                                modifier = Modifier.align(Alignment.End),
                            )
                        } else {
                            Spacer(Modifier.height(24.dp))
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(title, style = ArcType.Label, color = if (selected) ArcColors.Orange else ArcColors.Text, maxLines = 1)
                            Text(description, style = ArcType.Micro, color = ArcColors.Text2, maxLines = 1)
                        }
                    }
                }
            }
        }
        if (!seriesEnabled) {
            Text("Best-of series are not enabled yet.", style = ArcType.BodySm, color = ArcColors.Text3)
        }

        Text("Team type", style = ArcType.Overline)
        val teamLabel = when (state.teamType) {
            TeamTypeUi.DREAM_TEAM -> "Dream Team"
            TeamTypeUi.AUTHENTIC_TEAM -> "Authentic"
        }
        ArcSegmentedControl(
            options = listOf("Dream Team", "Authentic"),
            selected = teamLabel,
            onSelect = { label ->
                onIntent(
                    CreateRoomIntent.SetTeamType(
                        if (label == "Authentic") TeamTypeUi.AUTHENTIC_TEAM else TeamTypeUi.DREAM_TEAM,
                    ),
                )
            },
            modifier = Modifier.fillMaxWidth(),
            contentDescription = "Team type",
        )

        Text("Match length", style = ArcType.Overline)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            FmSecondaryButton(
                text = "−",
                onClick = {
                    val index = listOf(5, 10, 15).indexOf(state.rules.matchLengthMinutes).coerceAtLeast(0)
                    onIntent(CreateRoomIntent.SetMatchLength(listOf(5, 10, 15)[(index - 1).coerceAtLeast(0)]))
                },
                enabled = state.rules.matchLengthMinutes > 5,
                a11yLabel = "Decrease match length",
            )
            Text("${state.rules.matchLengthMinutes} min", style = ArcType.DisplayMd, color = ArcColors.Text)
            FmSecondaryButton(
                text = "+",
                onClick = {
                    val index = listOf(5, 10, 15).indexOf(state.rules.matchLengthMinutes).coerceAtLeast(0)
                    onIntent(CreateRoomIntent.SetMatchLength(listOf(5, 10, 15)[(index + 1).coerceAtMost(2)]))
                },
                enabled = state.rules.matchLengthMinutes < 15,
                a11yLabel = "Increase match length",
            )
        }
        state.inlineErrors["length"]?.let { InlineError(it) }

        ToggleRow(
            title = "Extra time",
            detail = "Play extra time if the match is level.",
            checked = state.rules.extraTime,
            onCheckedChange = { onIntent(CreateRoomIntent.SetExtraTime(it)) },
        )
        ToggleRow(
            title = "Penalty shootout",
            detail = "Enable penalties after extra time.",
            checked = state.rules.penalties,
            onCheckedChange = { onIntent(CreateRoomIntent.SetPenalties(it)) },
        )

        Text("Maximum substitutions", style = ArcType.Overline)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            FmSecondaryButton(
                text = "−",
                onClick = { onIntent(CreateRoomIntent.SetMaxSubstitutions((state.rules.maxSubstitutions - 1).coerceAtLeast(0))) },
                enabled = state.rules.maxSubstitutions > 0,
                a11yLabel = "Decrease maximum substitutions",
            )
            Text("${state.rules.maxSubstitutions}", style = ArcType.DisplayMd)
            FmSecondaryButton(
                text = "+",
                onClick = { onIntent(CreateRoomIntent.SetMaxSubstitutions((state.rules.maxSubstitutions + 1).coerceAtMost(5))) },
                enabled = state.rules.maxSubstitutions < 5,
                a11yLabel = "Increase maximum substitutions",
            )
        }
        state.inlineErrors["subs"]?.let { InlineError(it) }

        OutlinedTextField(
            value = state.region.orEmpty(),
            onValueChange = { onIntent(CreateRoomIntent.SetRegion(it)) },
            label = { Text("Region (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = state.language.orEmpty(),
            onValueChange = { onIntent(CreateRoomIntent.SetLanguage(it)) },
            label = { Text("Language tag, e.g. en (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = FmMinTouchTarget),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Room password", style = ArcType.Label)
                Text("Shared only with your opponent.", style = ArcType.BodySm, color = ArcColors.Text2)
            }
            Switch(
                checked = passwordEnabled,
                onCheckedChange = { enabled ->
                    passwordEnabled = enabled
                    if (!enabled) onIntent(CreateRoomIntent.SetPassword(""))
                },
            )
        }
        if (passwordEnabled) {
            OutlinedTextField(
                value = state.password,
                onValueChange = { onIntent(CreateRoomIntent.SetPassword(it)) },
                label = { Text("Optional room password") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            state.inlineErrors["password"]?.let { InlineError(it) }
        }

        Text("Listing closes in", style = ArcType.Overline)
        FlowRow(
            modifier = Modifier.fillMaxWidth().testTag("create-room-ttl-row"),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            listOf(5, 10, 15, 30).forEach { minutes ->
                ArcFilterChip(
                    label = "$minutes min",
                    selected = state.ttlMinutes == minutes,
                    onClick = { onIntent(CreateRoomIntent.SetTtl(minutes)) },
                    a11yLabel = "Listing closes in $minutes minutes",
                    modifier = Modifier.testTag("filter_chip"),
                )
            }
        }
        Text("Default 15 minutes", style = ArcType.BodySm, color = ArcColors.Text3)
        state.inlineErrors["ttl"]?.let { InlineError(it) }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    detail: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Card(
        shape = ArcShape.Button,
        colors = CardDefaults.cardColors(containerColor = ArcColors.Surface1),
        border = BorderStroke(1.dp, ArcColors.Line),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = ArcType.Label)
                Text(detail, style = ArcType.BodySm)
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}

@Composable
private fun CodeStep(state: CreateRoomWizardState, onIntent: (CreateRoomIntent) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Code & publish", style = ArcType.Title)
        FmMessageBanner(
            title = "${PlatformUi.EFOOTBALL_ANDROID.wire} · same platform only",
            body = "Only players on the same platform can join this room. Your room number stays hidden until the listing is joined.",
            tone = FmStatusTone.NEUTRAL,
        )
        Card(
            shape = ArcShape.Button,
            colors = CardDefaults.cardColors(containerColor = ArcColors.Surface1),
            border = BorderStroke(1.dp, ArcColors.Line),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = state.platformConfirmed,
                    onCheckedChange = { onIntent(CreateRoomIntent.SetPlatformConfirmed(it)) },
                    modifier = Modifier.semantics {
                        contentDescription = "Confirm eFootball Android platform"
                    },
                )
                Text(
                    "I confirm this listing is for eFootball Android",
                    style = ArcType.Label,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        state.inlineErrors["platform"]?.let { InlineError(it) }
        Text("Room code (optional)", style = ArcType.Overline)
        Text(
            "Enter the 8-digit Match Room No. from eFootball. Leading zeroes are kept.",
            style = ArcType.BodySm,
            color = ArcColors.Text2,
        )
        OutlinedTextField(
            value = formatGameCode(state.code),
            onValueChange = { onIntent(CreateRoomIntent.SetCode(it)) },
            label = { Text("8-digit room code") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        state.inlineErrors["code"]?.let { InlineError(it) }
        state.inlineErrors["password"]?.let { InlineError(it) }

        Card(
            shape = ArcShape.Card,
            colors = CardDefaults.cardColors(containerColor = ArcColors.Surface1),
            border = BorderStroke(1.dp, ArcColors.Line),
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Listing summary", style = ArcType.TitleSm)
                Text(
                    "${state.seriesFormat.wire} · ${state.teamType.wire.replace('_', ' ')}",
                    style = ArcType.Label,
                )
                Text(
                    "${state.rules.matchLengthMinutes} min · extra time ${if (state.rules.extraTime) "on" else "off"} · penalties ${if (state.rules.penalties) "on" else "off"} · ${state.rules.maxSubstitutions} subs · ${state.ttlMinutes} min",
                    style = ArcType.BodySm,
                    color = ArcColors.Text2,
                )
            }
        }
    }
}

@Composable
private fun InlineError(message: String) {
    Text(
        text = message,
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(top = 2.dp),
    )
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844, name = "Create room · Step 1")
@Composable
private fun CreateRoomPreview() {
    ArcTheme {
        CreateRoomContent(
            state = CreateRoomWizardState(),
            seriesEnabled = true,
            onIntent = {},
            onSubmit = {},
            onCreated = {},
            onBack = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844, name = "Create room · Step 2")
@Composable
private fun CreateRoomRulesPreview() {
    ArcTheme {
        CreateRoomContent(
            state = CreateRoomWizardState(
                step = CreateRoomStep.RULES,
                platformConfirmed = true,
                seriesFormat = SeriesFormatUi.BO3,
            ),
            seriesEnabled = true,
            onIntent = {},
            onSubmit = {},
            onCreated = {},
            onBack = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844, name = "Create room · Step 3")
@Composable
private fun CreateRoomCodePreview() {
    ArcTheme {
        CreateRoomContent(
            state = CreateRoomWizardState(
                step = CreateRoomStep.CODE,
                platformConfirmed = true,
                seriesFormat = SeriesFormatUi.BO3,
            ),
            seriesEnabled = true,
            onIntent = {},
            onSubmit = {},
            onCreated = {},
            onBack = {},
        )
    }
}
