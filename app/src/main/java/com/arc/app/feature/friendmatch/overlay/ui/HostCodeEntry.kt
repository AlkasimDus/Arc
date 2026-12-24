package com.arc.app.feature.friendmatch.overlay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.password
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.arc.app.R
import com.arc.app.feature.friendmatch.domain.session.MatchRules

/** Host, code not set: create the room in eFootball, then hand over its number. */
@Composable
internal fun ColumnScope.HostCodeEntry(
    state: OverlayUiState,
    secrets: OverlaySecretMemory,
    nowMillis: Long,
    secondsLeft: Long?,
    callbacks: OverlayWidgetCallbacks,
) = PanelContent(
    footer = {
        OverlayButton(
            stringResource(R.string.fm_overlay_share_code),
            onClick = { callbacks.onAction(OverlayAction.SET_CODE) },
            modifier = Modifier.testTag("overlay_share_code"),
            glyph = OverlayGlyph.KEY,
            enabled = state.local.canAct && secrets.host_code_entry.length == GAME_CODE_LENGTH,
            isPending = state.local.pendingAction == OverlayAction.SET_CODE,
        )
        // The first game of a listing starts with the code the host published it with.
        if (state.match.gameNo == 1 && state.match.attemptNo == 1) {
            OverlayLink(
                stringResource(R.string.fm_overlay_code_from_listing),
                onClick = { callbacks.onEdit(OverlayEdit.CodeShared(isShared = true)) },
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
    },
) {
    val isVisible = isHostEntryVisible(state, nowMillis)
    HostChecklist(state.match.rules)
    // Around both fields: moving from one to the other must not drop the keyboard.
    Column(
        modifier = Modifier.onFocusChanged { callbacks.onTextInputActive(it.hasFocus) },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        DisposableEffect(callbacks) { onDispose { callbacks.onTextInputActive(false) } }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.fm_overlay_room_number),
                style = OverlayType.Overline,
                color = OverlayColors.Text2,
                modifier = Modifier.weight(1f),
            )
            OverlayCountdown(secondsLeft)
            OverlayLink(stringResource(R.string.fm_overlay_paste), callbacks::onPasteCode, color = OverlayColors.Text)
        }
        CodeField(secrets.host_code_entry, isVisible, callbacks)
        OverlayNoticeRow(state)
        PasswordField(secrets.host_password_entry, isVisible, callbacks)
    }
    OverlayNote(stringResource(R.string.fm_overlay_privacy_note), OverlayGlyph.SHIELD)
}

@Composable
private fun HostChecklist(rules: MatchRules?) = OverlayCard {
    ChecklistRow(1, stringResource(R.string.fm_overlay_host_step_open))
    ChecklistRow(2, stringResource(R.string.fm_overlay_host_step_create))
    if (rules != null) ChecklistRow(3, stringResource(R.string.fm_overlay_host_step_rules, rulesText(rules)))
}

@Composable
private fun rulesText(rules: MatchRules): String = listOf(
    stringResource(R.string.fm_overlay_rule_minutes, rules.matchLengthMinutes),
    stringResource(if (rules.extraTime) R.string.fm_overlay_rule_extra_time else R.string.fm_overlay_rule_no_extra_time),
    stringResource(if (rules.penalties) R.string.fm_overlay_rule_penalties else R.string.fm_overlay_rule_no_penalties),
    pluralStringResource(R.plurals.fm_overlay_rule_subs, rules.maxSubstitutions, rules.maxSubstitutions),
).joinToString(" · ")

@Composable
internal fun ChecklistRow(number: Int, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(22.dp).background(OverlayColors.Surface3, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(number.toString(), style = OverlayType.Micro, color = OverlayColors.Text)
        }
        Text(text, style = OverlayType.BodySm, color = OverlayColors.Text, modifier = Modifier.weight(1f))
    }
}

/**
 * One text field that looks like eight boxes. The real text underneath is invisible and its cursor
 * always sits at the end, because a box is not something to put a cursor into.
 */
@Composable
private fun CodeField(code: String, isVisible: Boolean, callbacks: OverlayWidgetCallbacks) {
    val label = stringResource(R.string.fm_overlay_code_progress, code.length, GAME_CODE_LENGTH)
    val focus = LocalFocusManager.current
    var isFocused by remember { mutableStateOf(false) }
    ShowKeyboardWhenFocused(isFocused)
    // Nothing is left to type, and the keyboard covers half of the game.
    LaunchedEffect(code.length) { if (isFocused && code.length == GAME_CODE_LENGTH) focus.clearFocus() }
    BasicTextField(
        value = TextFieldValue(code, selection = TextRange(code.length)),
        onValueChange = { if (it.text != code) callbacks.onEdit(OverlayEdit.HostCode(it.text)) },
        modifier = Modifier
            .testTag("overlay_code_input")
            .fillMaxWidth()
            .onFocusChanged { isFocused = it.isFocused }
            // `password` keeps a screen reader from saying the digits aloud.
            .semantics {
                contentDescription = label
                password()
            },
        // The password variant is the one that keyboards neither learn from nor suggest for.
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.NumberPassword,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        singleLine = true,
        decorationBox = { inner ->
            Box {
                Box(Modifier.matchParentSize().alpha(0f)) { inner() }
                CodeBoxes(code, isVisible, activeIndex = if (isFocused) code.length else -1)
            }
        },
    )
}

@Composable
private fun CodeBoxes(code: String, isVisible: Boolean, activeIndex: Int) {
    // The boxes share the width of the panel, so their digits only grow as far as a box allows.
    val digitSize = with(LocalDensity.current) { min(20.sp.toDp(), 26.dp).toSp() }
    // A number reads from left to right in every language.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(GAME_CODE_LENGTH) { index ->
                if (index == GAME_CODE_LENGTH / 2) Box(Modifier.size(4.dp))
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .background(OverlayColors.Surface2, OverlayShapes.Tile)
                        .border(
                            width = if (index == activeIndex) 2.dp else 1.dp,
                            color = if (index == activeIndex) OverlayColors.Orange else OverlayColors.LineStrong,
                            shape = OverlayShapes.Tile,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    val digit = code.getOrNull(index)
                    if (digit != null) {
                        Text(
                            text = if (isVisible) digit.toString() else "•",
                            style = OverlayType.Title.copy(fontSize = digitSize),
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PasswordField(password: String, isVisible: Boolean, callbacks: OverlayWidgetCallbacks) {
    var isOpen by remember { mutableStateOf(password.isNotEmpty()) }
    if (!isOpen) {
        OverlayLink(stringResource(R.string.fm_overlay_add_password), onClick = { isOpen = true })
        return
    }
    val label = stringResource(R.string.fm_overlay_password_optional)
    val focus = LocalFocusManager.current
    var isFocused by remember { mutableStateOf(false) }
    ShowKeyboardWhenFocused(isFocused)
    BasicTextField(
        value = password,
        onValueChange = { callbacks.onEdit(OverlayEdit.HostPassword(it)) },
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { isFocused = it.isFocused }
            .semantics {
                contentDescription = label
                password()
            },
        textStyle = OverlayType.Body.copy(color = OverlayColors.Text),
        cursorBrush = SolidColor(OverlayColors.Orange),
        visualTransformation = if (isVisible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        singleLine = true,
        decorationBox = { inner ->
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .background(OverlayColors.Surface2, OverlayShapes.Tile)
                    .border(
                        1.dp,
                        if (isFocused) OverlayColors.Orange else OverlayColors.LineStrong,
                        OverlayShapes.Tile,
                    )
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (password.isEmpty()) Text(label, style = OverlayType.BodySm, color = OverlayColors.Text2)
                inner()
            }
        },
    )
}

/**
 * The window only becomes focusable once a field asks for it, and by then the field's own request
 * for the keyboard has already been refused. So ask again when the focus has arrived.
 */
@Composable
private fun ShowKeyboardWhenFocused(isFocused: Boolean) {
    val keyboard = LocalSoftwareKeyboardController.current
    val isWindowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(isFocused, isWindowFocused) { if (isFocused && isWindowFocused) keyboard?.show() }
}

/** Host, code set. Whether the joiner has arrived is only known to the server until the game starts. */
@Composable
internal fun ColumnScope.HostStartGame(state: OverlayUiState, secondsLeft: Long?, callbacks: OverlayWidgetCallbacks) {
    val name = state.match.opponentName
    PanelContent(
        footer = {
            OverlayButton(
                stringResource(R.string.fm_overlay_start_game),
                onClick = { callbacks.onAction(OverlayAction.START_GAME) },
                modifier = Modifier.testTag("overlay_start_game"),
                glyph = OverlayGlyph.PLAY,
                enabled = state.local.canAct,
                isPending = state.local.pendingAction == OverlayAction.START_GAME,
            )
            OverlayLink(
                stringResource(R.string.fm_overlay_change_code),
                onClick = { callbacks.onEdit(OverlayEdit.CodeShared(isShared = false)) },
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        },
    ) {
        OverlayStatusRow(OverlayGlyph.CHECK, OverlayColors.Green, stringResource(R.string.fm_overlay_code_shared))
        OverlayNote(stringResource(R.string.fm_overlay_host_start_hint, name))
        OverlayCountdown(secondsLeft)
        OverlayNoticeRow(state)
    }
}
