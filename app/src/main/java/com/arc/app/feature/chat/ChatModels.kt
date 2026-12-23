package com.arc.app.feature.chat

import com.arc.app.core.domain.AppError

/** Delivery/read state of an outgoing message — derived receipt (docs/09 §12.1). */
enum class StatusGlyph { NONE, SENT, DELIVERED, READ }

/** Voice-note payload rendered by the voice bubble (docs/05 §6). */
data class ChatVoiceUi(
    /** m:ss label, e.g. "0:06" (duration bounds 1–60 s, D2). */
    val durationLabel: String,
    /** Normalised waveform peaks 0..1 (from `messages.audio_peaks`). */
    val peaks: List<Float>,
    /** Playback playhead 0..1; this is not upload-byte progress. */
    val progress: Float = 0f,
    val isPlaying: Boolean = false,
    /** Playback failed; the play control remains available as an inline retry. */
    val playbackFailed: Boolean = false,
    /** Typed playback failure, retained for retry/reporting instead of opaque DOWNLOAD_FAILED. */
    val playbackFailureReason: String? = null,
    /** A temporary media URL expired or the audio is no longer available. */
    val isUnavailable: Boolean = false,
)

/** Local send lifecycle; it never implies server delivery until [VoiceSendState.Sent]. */
sealed interface VoiceSendState {
    data object Queued : VoiceSendState
    data object Uploading : VoiceSendState
    data object Verifying : VoiceSendState
    data object Inserting : VoiceSendState
    data object Sent : VoiceSendState
    data class Failed(val reason: VoiceSendFailureReason, val retryable: Boolean) : VoiceSendState
}

enum class VoiceSendFailureReason {
    INVALID_DRAFT,
    SESSION_CLOSED,
    STORAGE,
    CONTENT_MISMATCH,
    INSERT,
    LOCAL_CLEANUP,
}

/**
 * One message row in a thread. [isGroupLast] drives both the tail corner and
 * the inline meta row (time + status ticks) — only the last bubble of a
 * same-sender group shows them (docs/05 "Bubble group").
 */
data class ChatMessageUi(
    val id: String,
    val isOutgoing: Boolean,
    val body: String? = null,
    val voice: ChatVoiceUi? = null,
    val timeLabel: String,
    val status: StatusGlyph = StatusGlyph.NONE,
    val isFailed: Boolean = false,
    val canRetry: Boolean = isFailed,
    val voiceSendState: VoiceSendState? = null,
    val isGroupLast: Boolean = true,
    /** Emoji-only body renders at large scale (WhatsApp-parity). */
    val isEmojiLarge: Boolean = false,
)

/** Day-separated section of the thread (divider pill + messages). */
data class ChatDayGroup(
    val label: String,
    val messages: List<ChatMessageUi>,
)

/** Inbox row model (docs/05 "Conversation row"). */
data class ChatConversationUi(
    val id: String,
    val name: String,
    /** Avatar initials fallback (navy-700 circle, docs/05 Avatar). */
    val initials: String,
    val preview: String,
    /** Outgoing status glyph shown before the preview text. */
    val previewGlyph: StatusGlyph = StatusGlyph.NONE,
    /** Non-null → preview renders mic icon + `Voice message (m:ss)`. */
    val voiceDurationLabel: String? = null,
    /** True when chat_inbox() has a timestamp but NULL preview (voice, no RPC change). */
    val isVoicePreview: Boolean = false,
    val timeLabel: String,
    val unreadCount: Int = 0,
)

enum class ChatInboxFilter { ALL, UNREAD }

/** Pure inbox state (docs/04 SCR-16 / SCR-22). */
data class ChatInboxUiState(
    val isLoading: Boolean = false,
    val error: AppError? = null,
    val query: String = "",
    val filter: ChatInboxFilter = ChatInboxFilter.ALL,
    val conversations: List<ChatConversationUi> = emptyList(),
)

sealed interface ChatInboxIntent {
    data object Retry : ChatInboxIntent
    /** Re-fetch on every (re)entry — unread badge must stay accurate (§6). */
    data object Refresh : ChatInboxIntent
    data class OpenConversation(val id: String) : ChatInboxIntent
    data class QueryChanged(val query: String) : ChatInboxIntent
    data class FilterChanged(val filter: ChatInboxFilter) : ChatInboxIntent
    data object ClearSearch : ChatInboxIntent
}

/** Pure thread state (docs/04 SCR-17 / SCR-23; Phase 4 wiring fields added). */
data class ChatThreadUiState(
    val isLoading: Boolean = false,
    val error: AppError? = null,
    val conversationId: String = "",
    val peerId: String = "",
    val peerName: String = "",
    val peerInitials: String = "",
    val dayGroups: List<ChatDayGroup> = emptyList(),
    /** Voice queue/send state keyed by the immutable client message UUID. */
    val voiceSendStates: Map<String, VoiceSendState> = emptyMap(),
    val inputText: String = "",
    /** Mic is enabled only after auth and active-conversation membership resolve. */
    val canRecordVoice: Boolean = false,
    /** A locally retained recording needs an explicit retry of its queue handoff. */
    val voiceHandoffRetryAvailable: Boolean = false,
    val voiceHandoffRetrying: Boolean = false,
    /** Recording strip visible (SCR-23) — replaces the input row. */
    val isRecording: Boolean = false,
    val recordSeconds: Int = 0,
    /** Real amplitude buckets supplied by the recorder, in 0..1000. */
    val recordingPeaks: List<Int> = emptyList(),
    val isPeerTyping: Boolean = false,
    /** Older-history spinner pinned above the first day group. */
    val isLoadingMore: Boolean = false,
    val showJumpBottom: Boolean = false,
    /** True while older history pages remain (FR-CH-02 pagination). */
    val hasMore: Boolean = true,
    /** Header overflow menu open (SCR-17 Block / Report). */
    val showMenu: Boolean = false,
    /** Long-press action sheet open (SCR-24 Copy / Report). */
    val showActions: Boolean = false,
    val selectedMessageId: String? = null,
    /** SCR-25 dialogs. */
    val showBlockDialog: Boolean = false,
    val showReportDialog: Boolean = false,
    /** Non-null → report targets this message; null + dialog = user report. */
    val reportMessageId: String? = null,
    /** Block succeeded — screen pops the thread (docs/04 SCR-17 exits on block). */
    val exitThread: Boolean = false,
)

sealed interface ChatThreadIntent {
    data object Back : ChatThreadIntent
    data object Retry : ChatThreadIntent
    data object Send : ChatThreadIntent
    data class InputChanged(val text: String) : ChatThreadIntent
    data class RetrySend(val id: String) : ChatThreadIntent
    data class LongPress(val id: String) : ChatThreadIntent
    data object JumpBottom : ChatThreadIntent
    data object OpenProfile : ChatThreadIntent
    data object OpenHeaderMenu : ChatThreadIntent
    data object DismissMenu : ChatThreadIntent
    data class ToggleVoicePlayback(val id: String) : ChatThreadIntent
    data object StartRecording : ChatThreadIntent
    data object CancelRecording : ChatThreadIntent
    data object LockRecording : ChatThreadIntent
    data object SendRecording : ChatThreadIntent
    data object RetryVoiceHandoff : ChatThreadIntent

    // ── Phase 4 wiring ──
    /** Older-history page (FR-CH-02) — fired when the list is at the top. */
    data object LoadOlder : ChatThreadIntent
    data object DismissActions : ChatThreadIntent
    data class CopyMessage(val id: String) : ChatThreadIntent
    data class ReportMessage(val id: String) : ChatThreadIntent
    data object RequestReportUser : ChatThreadIntent
    data object DismissReport : ChatThreadIntent
    data object ConfirmReport : ChatThreadIntent
    data object RequestBlock : ChatThreadIntent
    data object DismissBlock : ChatThreadIntent
    data object ConfirmBlock : ChatThreadIntent
}
