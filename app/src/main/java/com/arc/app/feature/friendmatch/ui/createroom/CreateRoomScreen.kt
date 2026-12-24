package com.arc.app.feature.friendmatch.ui.createroom

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.arc.app.feature.friendmatch.ui.common.FmErrorBanner
import com.arc.app.feature.friendmatch.ui.common.FmLiveAnnouncement
import com.arc.app.feature.friendmatch.ui.common.FmMessageBanner
import com.arc.app.feature.friendmatch.ui.common.FmMinTouchTarget
import com.arc.app.feature.friendmatch.ui.common.FmPrimaryButton
import com.arc.app.feature.friendmatch.ui.common.FmSecondaryButton
import com.arc.app.feature.friendmatch.ui.common.FmStatusTone
import com.arc.app.feature.friendmatch.ui.common.FmTopBar
import com.arc.app.feature.friendmatch.ui.common.PlatformUi
import com.arc.app.feature.friendmatch.ui.common.SeriesFormatUi
import com.arc.app.feature.friendmatch.ui.common.TeamTypeUi
import com.arc.app.feature.friendmatch.ui.common.formatGameCode
import com.arc.app.ui.theme.ArcColors

/**
 * ARC-29 — 3-step Create Room wizard. Code input is numeric, exactly 8 digits,
 * preserves leading zeroes, and displays as `1234 5678` without altering the wire value.
 */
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
        FmTopBar(title = "Create room", onBack = onBack)
        FmLiveAnnouncement(state.announcement)
        state.serverFailure?.let { FmErrorBanner(failure = it) }
        val created = state.createdListing
        if (created != null) {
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
        } else {
            StepIndicator(current = state.step, onIntent = onIntent)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (state.step) {
                    CreateRoomStep.SETUP -> SetupStep(state, seriesEnabled, onIntent)
                    CreateRoomStep.RULES -> RulesStep(state, onIntent)
                    CreateRoomStep.CODE -> CodeStep(state, onIntent)
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.step != CreateRoomStep.SETUP) {
                        FmSecondaryButton(
                            text = "Back",
                            onClick = { onIntent(CreateRoomIntent.Back) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (state.step != CreateRoomStep.CODE) {
                        FmPrimaryButton(
                            text = "Next",
                            onClick = { onIntent(CreateRoomIntent.Next) },
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        FmPrimaryButton(
                            text = if (state.submitting) "Posting…" else "Post room",
                            onClick = onSubmit,
                            enabled = !state.submitting,
                            modifier = Modifier.weight(1f).testTag("publish_listing"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StepIndicator(current: CreateRoomStep, onIntent: (CreateRoomIntent) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CreateRoomStep.entries.forEach { step ->
            FmSecondaryButton(
                text = "${step.ordinal + 1}. ${step.title}",
                onClick = { onIntent(CreateRoomIntent.GoToStep(step)) },
                enabled = step != current,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SetupStep(
    state: CreateRoomWizardState,
    seriesEnabled: Boolean,
    onIntent: (CreateRoomIntent) -> Unit,
) {
    Text("Platform", style = MaterialTheme.typography.titleMedium)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(
            checked = state.platformConfirmed,
            onCheckedChange = { onIntent(CreateRoomIntent.SetPlatformConfirmed(it)) },
        )
        Text("Confirm eFootball Android (${PlatformUi.EFOOTBALL_ANDROID.wire})")
    }
    state.inlineErrors["platform"]?.let { InlineError(it) }

    Text("Series format", style = MaterialTheme.typography.titleMedium)
    val formats = if (seriesEnabled) SeriesFormatUi.entries else listOf(SeriesFormatUi.SINGLE)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        formats.forEach { format ->
            FmSecondaryButton(
                text = format.wire,
                onClick = { onIntent(CreateRoomIntent.SetFormat(format)) },
                enabled = state.seriesFormat != format,
                modifier = Modifier.testTag("series_format_option"),
            )
        }
    }
    if (!seriesEnabled) {
        Text("Best-of series are not enabled yet.", style = MaterialTheme.typography.bodySmall)
    }

    Text("Team type", style = MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TeamTypeUi.entries.forEach { team ->
            FmSecondaryButton(
                text = team.wire.replace('_', ' '),
                onClick = { onIntent(CreateRoomIntent.SetTeamType(team)) },
                enabled = state.teamType != team,
            )
        }
    }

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

    Text("Room TTL: ${state.ttlMinutes} minutes (5–30)", style = MaterialTheme.typography.titleMedium)
    // ui.md §5.3: responsive FlowRow with non-wrapping single-line labels so
    // "30 min" never breaks vertically on narrow screens.
    FlowRow(
        modifier = Modifier.fillMaxWidth().testTag("create-room-ttl-row"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        listOf(5, 10, 15, 20, 30).forEach { minutes ->
            FmSecondaryButton(
                text = "$minutes min",
                onClick = { onIntent(CreateRoomIntent.SetTtl(minutes)) },
                enabled = state.ttlMinutes != minutes,
                maxLines = 1,
                softWrap = false,
                a11yLabel = "Listing closes in $minutes minutes",
                modifier = Modifier.testTag("filter_chip"),
            )
        }
    }
    state.inlineErrors["ttl"]?.let { InlineError(it) }
}

@Composable
private fun RulesStep(state: CreateRoomWizardState, onIntent: (CreateRoomIntent) -> Unit) {
    Text("Match length (minutes)", style = MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(5, 10, 15).forEach { minutes ->
            FmSecondaryButton(
                text = "$minutes min",
                onClick = { onIntent(CreateRoomIntent.SetMatchLength(minutes)) },
                enabled = state.rules.matchLengthMinutes != minutes,
            )
        }
    }
    state.inlineErrors["length"]?.let { InlineError(it) }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(
            checked = state.rules.extraTime,
            onCheckedChange = { onIntent(CreateRoomIntent.SetExtraTime(it)) },
        )
        Text("Extra time")
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(
            checked = state.rules.penalties,
            onCheckedChange = { onIntent(CreateRoomIntent.SetPenalties(it)) },
        )
        Text("Penalties")
    }

    Text("Max substitutions: ${state.rules.maxSubstitutions}", style = MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        (0..5).forEach { count ->
            FmSecondaryButton(
                text = "$count",
                onClick = { onIntent(CreateRoomIntent.SetMaxSubstitutions(count)) },
                enabled = state.rules.maxSubstitutions != count,
                modifier = Modifier.heightIn(min = FmMinTouchTarget),
            )
        }
    }
    state.inlineErrors["subs"]?.let { InlineError(it) }
}

@Composable
private fun CodeStep(state: CreateRoomWizardState, onIntent: (CreateRoomIntent) -> Unit) {
    Text("Room code (optional)", style = MaterialTheme.typography.titleMedium)
    Text(
        "8 digits, leading zeroes kept. Displayed as 1234 5678. Never shared in notifications or links.",
        style = MaterialTheme.typography.bodySmall,
    )
    OutlinedTextField(
        value = formatGameCode(state.code),
        onValueChange = { onIntent(CreateRoomIntent.SetCode(it)) },
        label = { Text("8-digit room code") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    state.inlineErrors["code"]?.let { InlineError(it) }

    OutlinedTextField(
        value = state.password,
        onValueChange = { onIntent(CreateRoomIntent.SetPassword(it)) },
        label = { Text("Password (optional, requires a code)") },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        modifier = Modifier.fillMaxWidth(),
    )
    state.inlineErrors["password"]?.let { InlineError(it) }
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
