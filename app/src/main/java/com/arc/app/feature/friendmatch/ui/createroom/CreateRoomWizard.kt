package com.arc.app.feature.friendmatch.ui.createroom

import com.arc.app.feature.friendmatch.ui.common.FriendMatchFailure
import com.arc.app.feature.friendmatch.ui.common.MatchRulesUi
import com.arc.app.feature.friendmatch.ui.common.PlatformUi
import com.arc.app.feature.friendmatch.ui.common.RoomListingCardUi
import com.arc.app.feature.friendmatch.ui.common.SeriesFormatUi
import com.arc.app.feature.friendmatch.ui.common.TeamTypeUi
import com.arc.app.feature.friendmatch.ui.common.isValidGameCode
import com.arc.app.feature.friendmatch.ui.common.isValidRoomPassword

/** ARC-29 — 3-step Create Room wizard (setup → rules → code). */
enum class CreateRoomStep(val title: String) {
    SETUP("Setup"),
    RULES("Rules"),
    CODE("Code"),
}

data class CreateRoomWizardState(
    val step: CreateRoomStep = CreateRoomStep.SETUP,
    val platformConfirmed: Boolean = false,
    val seriesFormat: SeriesFormatUi = SeriesFormatUi.SINGLE,
    val teamType: TeamTypeUi = TeamTypeUi.DREAM_TEAM,
    val region: String? = null,
    val language: String? = null,
    val ttlMinutes: Int = 15,
    val rules: MatchRulesUi = MatchRulesUi(),
    val code: String = "",
    val password: String = "",
    val submitting: Boolean = false,
    val idempotencyKey: String? = null,
    val inlineErrors: Map<String, String> = emptyMap(),
    val serverFailure: FriendMatchFailure? = null,
    val createdListing: RoomListingCardUi? = null,
    val announcement: String? = null,
)

sealed interface CreateRoomIntent {
    data class GoToStep(val step: CreateRoomStep) : CreateRoomIntent
    data object Next : CreateRoomIntent
    data object Back : CreateRoomIntent
    data class SetPlatformConfirmed(val confirmed: Boolean) : CreateRoomIntent
    data class SetFormat(val format: SeriesFormatUi) : CreateRoomIntent
    data class SetTeamType(val teamType: TeamTypeUi) : CreateRoomIntent
    data class SetRegion(val region: String) : CreateRoomIntent
    data class SetLanguage(val language: String) : CreateRoomIntent
    data class SetTtl(val minutes: Int) : CreateRoomIntent
    data class SetMatchLength(val minutes: Int) : CreateRoomIntent
    data class SetExtraTime(val enabled: Boolean) : CreateRoomIntent
    data class SetPenalties(val enabled: Boolean) : CreateRoomIntent
    data class SetMaxSubstitutions(val count: Int) : CreateRoomIntent
    data class SetCode(val raw: String) : CreateRoomIntent
    data class SetPassword(val password: String) : CreateRoomIntent
    data class Submit(val idempotencyKey: String) : CreateRoomIntent
    data class Submitted(val listing: RoomListingCardUi) : CreateRoomIntent
    data class Failed(val failure: FriendMatchFailure) : CreateRoomIntent
    data object Reset : CreateRoomIntent
}

/** Wire payload for `fm_create_listing` (§4); nullable region/language/code/password. */
data class CreateListingInput(
    val platform: PlatformUi,
    val seriesFormat: SeriesFormatUi,
    val teamType: TeamTypeUi,
    val region: String?,
    val language: String?,
    val rules: MatchRulesUi,
    val ttlMinutes: Int,
    val roomCode: String?,
    val roomPassword: String?,
    val idempotencyKey: String,
)

/** Keeps only ASCII digits up to 8 characters, preserving leading zeroes. */
fun sanitizeCodeInput(raw: String): String = raw.filter { it in '0'..'9' }.take(8)

fun validateCreateRoom(state: CreateRoomWizardState): Map<String, String> {
    val errors = mutableMapOf<String, String>()
    if (!state.platformConfirmed) {
        errors["platform"] = "Confirm you're playing eFootball Android."
    }
    if (state.ttlMinutes !in 5..30) {
        errors["ttl"] = "Room lifetime must be between 5 and 30 minutes."
    }
    if (state.rules.matchLengthMinutes !in setOf(5, 10, 15)) {
        errors["length"] = "Match length must be 5, 10, or 15 minutes."
    }
    if (state.rules.maxSubstitutions !in 0..5) {
        errors["subs"] = "Substitutions must be between 0 and 5."
    }
    if (state.code.isNotEmpty() && !isValidGameCode(state.code)) {
        errors["code"] = "Enter exactly 8 digits, keeping leading zeroes."
    }
    if (state.code.isEmpty() && state.password.isNotEmpty()) {
        errors["password"] = "Set an 8-digit room code before adding a password."
    }
    if (state.password.isNotEmpty() && !isValidRoomPassword(state.password)) {
        errors["password"] = "Password must be 1–64 printable characters with no control characters."
    }
    return errors
}

/** Validates the fields of the current wizard step only (inline, actionable). */
fun validateStep(state: CreateRoomWizardState, step: CreateRoomStep): Map<String, String> {
    val all = validateCreateRoom(state)
    return when (step) {
        CreateRoomStep.SETUP -> all.filterKeys { it == "platform" || it == "ttl" }
        CreateRoomStep.RULES -> all.filterKeys { it == "length" || it == "subs" }
        CreateRoomStep.CODE -> all.filterKeys { it == "code" || it == "password" }
    }
}

fun buildCreateListingInput(state: CreateRoomWizardState, idempotencyKey: String): CreateListingInput? {
    if (validateCreateRoom(state).isNotEmpty()) return null
    return CreateListingInput(
        platform = PlatformUi.EFOOTBALL_ANDROID,
        seriesFormat = state.seriesFormat,
        teamType = state.teamType,
        region = state.region?.trim()?.takeIf { it.isNotEmpty() },
        language = state.language?.trim()?.takeIf { it.isNotEmpty() },
        rules = state.rules,
        ttlMinutes = state.ttlMinutes,
        roomCode = state.code.takeIf { it.isNotEmpty() },
        roomPassword = state.password.takeIf { it.isNotEmpty() },
        idempotencyKey = idempotencyKey,
    )
}

fun reduceCreateRoom(state: CreateRoomWizardState, intent: CreateRoomIntent): CreateRoomWizardState =
    when (intent) {
        is CreateRoomIntent.GoToStep -> state.copy(step = intent.step, inlineErrors = emptyMap())
        CreateRoomIntent.Next -> {
            val errors = validateStep(state, state.step)
            if (errors.isNotEmpty()) {
                state.copy(inlineErrors = errors, announcement = "Check the highlighted fields")
            } else {
                val next = CreateRoomStep.entries[(state.step.ordinal + 1).coerceAtMost(CreateRoomStep.entries.lastIndex)]
                state.copy(step = next, inlineErrors = emptyMap())
            }
        }
        CreateRoomIntent.Back -> {
            val previous = CreateRoomStep.entries[(state.step.ordinal - 1).coerceAtLeast(0)]
            state.copy(step = previous, inlineErrors = emptyMap(), serverFailure = null)
        }
        is CreateRoomIntent.SetPlatformConfirmed -> state.copy(platformConfirmed = intent.confirmed, inlineErrors = emptyMap())
        // UI gating is display-only; server validates the actual series format (§2, §9).
        is CreateRoomIntent.SetFormat -> state.copy(seriesFormat = intent.format)
        is CreateRoomIntent.SetTeamType -> state.copy(teamType = intent.teamType)
        is CreateRoomIntent.SetRegion -> state.copy(region = intent.region.takeIf { it.isNotBlank() })
        is CreateRoomIntent.SetLanguage -> state.copy(language = intent.language.takeIf { it.isNotBlank() })
        is CreateRoomIntent.SetTtl -> state.copy(ttlMinutes = intent.minutes, inlineErrors = emptyMap())
        is CreateRoomIntent.SetMatchLength -> state.copy(
            rules = state.rules.copy(matchLengthMinutes = intent.minutes),
            inlineErrors = emptyMap(),
        )
        is CreateRoomIntent.SetExtraTime -> state.copy(rules = state.rules.copy(extraTime = intent.enabled))
        is CreateRoomIntent.SetPenalties -> state.copy(rules = state.rules.copy(penalties = intent.enabled))
        is CreateRoomIntent.SetMaxSubstitutions -> state.copy(
            rules = state.rules.copy(maxSubstitutions = intent.count),
            inlineErrors = emptyMap(),
        )
        is CreateRoomIntent.SetCode -> state.copy(
            code = sanitizeCodeInput(intent.raw),
            inlineErrors = emptyMap(),
            serverFailure = null,
        )
        is CreateRoomIntent.SetPassword -> state.copy(
            password = intent.password,
            inlineErrors = emptyMap(),
            serverFailure = null,
        )
        is CreateRoomIntent.Submit -> {
            val errors = validateCreateRoom(state)
            if (errors.isNotEmpty()) {
                state.copy(
                    inlineErrors = errors,
                    announcement = "Check the highlighted fields",
                )
            } else if (state.submitting || state.idempotencyKey == intent.idempotencyKey) {
                // Duplicate submission guard: the same idempotency key is never sent twice.
                state
            } else {
                state.copy(
                    submitting = true,
                    idempotencyKey = intent.idempotencyKey,
                    serverFailure = null,
                    announcement = "Creating room",
                )
            }
        }
        is CreateRoomIntent.Submitted -> state.copy(
            submitting = false,
            createdListing = intent.listing,
            code = "",
            password = "",
            announcement = "Room created",
        )
        is CreateRoomIntent.Failed -> state.copy(
            submitting = false,
            serverFailure = intent.failure,
            idempotencyKey = null, // a new key is a new attempt (§1)
            announcement = "Room creation failed",
        )
        CreateRoomIntent.Reset -> CreateRoomWizardState()
    }
