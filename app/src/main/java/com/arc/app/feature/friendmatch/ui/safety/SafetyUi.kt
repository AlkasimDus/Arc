package com.arc.app.feature.friendmatch.ui.safety

import com.arc.app.feature.friendmatch.ui.common.FriendMatchFailure
import com.arc.app.feature.friendmatch.ui.common.PublicPlayerUi
import com.arc.app.feature.friendmatch.ui.common.ReportCategoryUi

/**
 * ARC-30 — block/report UI shared by board, lobby, overlay, and history.
 *
 * Block visibility is bidirectional and never reveals which side blocked (§4,
 * §10). Report categories use exact frozen `ReportCategory` literals,
 * including FAKE_RESULT for fake-result moderation.
 */
enum class SafetySource(val wire: String) {
    BOARD("BOARD"),
    LOBBY("LOBBY"),
    OVERLAY("OVERLAY"),
    HISTORY("HISTORY"),
    FRIENDS("FRIENDS"),
}

data class SafetyTarget(
    val userId: String,
    val displayName: String,
)

data class SafetyPromptUiState(
    val target: SafetyTarget? = null,
    val source: SafetySource = SafetySource.LOBBY,
    val sessionId: String? = null,
    val mode: SafetyMode = SafetyMode.CLOSED,
    val category: ReportCategoryUi? = null,
    val detail: String = "",
    val submitting: Boolean = false,
    val failure: FriendMatchFailure? = null,
    val receipt: String? = null,
    val announcement: String? = null,
) {
    val targetCard: PublicPlayerUi
        get() = PublicPlayerUi(userId = target?.userId.orEmpty(), displayName = target?.displayName.orEmpty())
}

enum class SafetyMode { CLOSED, MENU, BLOCK_CONFIRM, REPORT_FORM }

sealed interface SafetyIntent {
    data class Open(
        val target: SafetyTarget,
        val source: SafetySource,
        val sessionId: String? = null,
    ) : SafetyIntent
    data object ShowMenu : SafetyIntent
    data object AskBlock : SafetyIntent
    data object AskReport : SafetyIntent
    data class SetCategory(val category: ReportCategoryUi) : SafetyIntent
    data class SetDetail(val detail: String) : SafetyIntent
    data class SubmitBlock(val idempotencyKey: String) : SafetyIntent
    data class SubmitReport(val idempotencyKey: String) : SafetyIntent
    data object Succeeded : SafetyIntent
    data class Failed(val failure: FriendMatchFailure) : SafetyIntent
    data object Dismiss : SafetyIntent
}

/** Report detail is bounded to 500 characters (same bound as dispute reasons). */
fun isValidReportDetail(detail: String): Boolean = detail.length <= 500

fun canSubmitReport(state: SafetyPromptUiState): Boolean =
    state.category != null && isValidReportDetail(state.detail) && !state.submitting

fun reduceSafety(state: SafetyPromptUiState, intent: SafetyIntent): SafetyPromptUiState = when (intent) {
    is SafetyIntent.Open -> SafetyPromptUiState(
        target = intent.target,
        source = intent.source,
        sessionId = intent.sessionId,
        mode = SafetyMode.MENU,
    )
    SafetyIntent.ShowMenu -> state.copy(mode = SafetyMode.MENU, failure = null)
    SafetyIntent.AskBlock -> state.copy(mode = SafetyMode.BLOCK_CONFIRM, failure = null)
    SafetyIntent.AskReport -> state.copy(mode = SafetyMode.REPORT_FORM, failure = null)
    is SafetyIntent.SetCategory -> state.copy(category = intent.category, failure = null)
    is SafetyIntent.SetDetail -> state.copy(detail = intent.detail.take(500), failure = null)
    is SafetyIntent.SubmitBlock, is SafetyIntent.SubmitReport -> if (state.submitting) state else state.copy(
        submitting = true,
        failure = null,
        announcement = "Submitting",
    )
    SafetyIntent.Succeeded -> state.copy(
        submitting = false,
        mode = SafetyMode.CLOSED,
        receipt = "Thanks. Your report was submitted privately for review.",
        announcement = "Report submitted",
    )
    is SafetyIntent.Failed -> state.copy(
        submitting = false,
        failure = intent.failure,
        announcement = "Couldn't complete that action",
    )
    SafetyIntent.Dismiss -> SafetyPromptUiState(receipt = state.receipt)
}
