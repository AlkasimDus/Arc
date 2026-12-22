package com.arc.app.feature.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arc.app.R
import com.arc.app.core.domain.AppError
import com.arc.app.core.domain.AppResult
import com.arc.app.core.domain.ScreenEvent
import com.arc.app.feature.chat.data.ChatOutboundEvent
import com.arc.app.feature.chat.data.ChatRealtimeEvent
import com.arc.app.feature.chat.data.ChatRealtimeSource
import com.arc.app.feature.chat.data.ChatRepository
import com.arc.app.feature.chat.data.ChatSyncState
import com.arc.app.feature.chat.domain.Message
import com.arc.app.feature.chat.domain.MessageStatus
import com.arc.app.feature.chat.domain.TimeLabels
import com.arc.app.feature.chat.domain.loadedStatus
import com.arc.app.feature.chat.domain.mapThread
import com.arc.app.feature.chat.domain.mergeMessages
import com.arc.app.feature.chat.domain.newMessageDraft
import com.arc.app.feature.chat.domain.prepareDraft
import com.arc.app.feature.chat.domain.upsertMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * SCR-17 thread wiring (docs/04 §E, FR-CH-01/02/06): load history newest-
 * first, mark-read on open (§6), optimistic send with idempotent retry,
 * older-page pagination, block/report actions per SCR-24/25. Realtime
 * live-push, typing and READ-marker refresh land Phase 5.
 */
@HiltViewModel
class ChatThreadViewModel @Inject constructor(
    private val repository: ChatRepository,
    private val realtimeSource: ChatRealtimeSource,
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val conversationId: String =
        savedStateHandle.get<String>(ARG_CONVERSATION_ID).orEmpty()

    private var me: String = ""
    private var peerLastReadAt: Long? = null // seed from row (Step 6) + live broadcast
    private val messages = mutableListOf<Message>()

    /** Phase 5 Step 2: live channel state (docs/09 §5) — UI-ready, no redesign. */
    private val _syncState = MutableStateFlow(ChatSyncState.CONNECTING)
    val syncState: StateFlow<ChatSyncState> = _syncState.asStateFlow()
    private var realtimeStarted = false
    private var backfillInFlight = false

    /** Step 6: typing cadence (emit ≥2 s apart) + peer indicator expiry. */
    private var lastTypingSentAt = 0L
    private var typingClearJob: Job? = null

    /**
     * Step 7 (scope 4): FIFO send queue — one transmit at a time, so rapid
     * sends keep their order; the worker is the only transmit caller.
     */
    private val sendQueue = Channel<com.arc.app.feature.chat.domain.MessageDraft>(
        capacity = Channel.UNLIMITED,
    )

    /** Ids whose last failure was a network error (auto-retry on reconnect). */
    private val networkFailedIds = mutableSetOf<String>()

    private val _uiState = MutableStateFlow(
        ChatThreadUiState(conversationId = conversationId, isLoading = true),
    )
    val uiState: StateFlow<ChatThreadUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<ScreenEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<ScreenEvent> = _events.asSharedFlow()

    init {
        load()
        // Single consumer = strict send ordering (scope 4).
        viewModelScope.launch {
            for (draft in sendQueue) transmitNow(draft)
        }
    }

    fun onIntent(intent: ChatThreadIntent) {
        when (intent) {
            ChatThreadIntent.Back -> Unit // intercepted by the screen (pop)
            ChatThreadIntent.Retry -> load()
            ChatThreadIntent.Send -> sendCurrentDraft()
            is ChatThreadIntent.InputChanged -> {
                _uiState.update { it.copy(inputText = intent.text) }
                maybeSendTyping(intent.text)
            }
            is ChatThreadIntent.RetrySend -> retry(intent.id)
            is ChatThreadIntent.LongPress -> _uiState.update {
                it.copy(showActions = true, selectedMessageId = intent.id)
            }
            ChatThreadIntent.DismissActions -> _uiState.update {
                it.copy(showActions = false, selectedMessageId = null)
            }
            ChatThreadIntent.JumpBottom -> Unit // scroll handled in Content
            ChatThreadIntent.OpenProfile -> Unit // public profile route — SCR-18 later
            ChatThreadIntent.OpenHeaderMenu -> _uiState.update { it.copy(showMenu = true) }
            ChatThreadIntent.DismissMenu -> _uiState.update { it.copy(showMenu = false) }
            ChatThreadIntent.LoadOlder -> loadOlder()

            // ── SCR-24 action sheet ──
            is ChatThreadIntent.CopyMessage -> copyMessage(intent.id)
            is ChatThreadIntent.ReportMessage -> _uiState.update {
                it.copy(showActions = false, selectedMessageId = null, showReportDialog = true, reportMessageId = intent.id)
            }

            // ── SCR-25 report dialog ──
            ChatThreadIntent.RequestReportUser -> _uiState.update {
                it.copy(showMenu = false, showReportDialog = true, reportMessageId = null)
            }
            ChatThreadIntent.DismissReport -> _uiState.update {
                it.copy(showReportDialog = false, reportMessageId = null)
            }
            ChatThreadIntent.ConfirmReport -> confirmReport()

            // ── SCR-25 block dialog ──
            ChatThreadIntent.RequestBlock -> _uiState.update {
                it.copy(showMenu = false, showBlockDialog = true)
            }
            ChatThreadIntent.DismissBlock -> _uiState.update { it.copy(showBlockDialog = false) }
            ChatThreadIntent.ConfirmBlock -> confirmBlock()

            // Voice — Phase 6
            ChatThreadIntent.StartRecording,
            ChatThreadIntent.CancelRecording,
            ChatThreadIntent.LockRecording,
            ChatThreadIntent.SendRecording,
            -> Unit
        }
    }

    // ── Load (history newest-first + header; mark-read after success) ────────

    private fun load() {
        _uiState.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            // Route arguments are untrusted input; never fetch private thread data
            // until the current session exists and the backend confirms access.
            me = repository.currentUserId().orEmpty()
            if (conversationId.isBlank() || me.isBlank()) {
                _uiState.update {
                    it.copy(isLoading = false, error = AppError.Unknown)
                }
                return@launch
            }
            val conversation = repository.getConversation(conversationId)
            if (conversation is AppResult.Failure) {
                _uiState.update { it.copy(isLoading = false, error = conversation.error) }
                return@launch
            }
            val peer = (conversation as AppResult.Success).data
            peerLastReadAt = peer.peerLastReadAt
            when (val page = repository.getMessages(conversationId, beforeCreatedAt = null)) {
                is AppResult.Failure -> _uiState.update {
                    it.copy(isLoading = false, error = page.error)
                }
                is AppResult.Success -> {
                    messages.clear()
                    messages += mergeMessages(
                        emptyList(),
                        page.data.map {
                            it.copy(status = loadedStatus(me, it.senderId, peerLastReadAt, it.createdAt))
                        },
                    )
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            error = null,
                            peerId = peer.peerId,
                            peerName = peer.peerName,
                            peerInitials = peer.peerName.trim().take(1).uppercase(),
                            hasMore = page.data.size >= ChatRepository.PAGE_SIZE,
                        ).withMappedMessages()
                    }
                    // Unread badge clears on open (docs/09 §6) — best effort.
                    // Step 6: success → broadcast `read` so the peer's other
                    // device flips our bubbles to READ without refetching.
                    if (repository.markRead(conversationId) is AppResult.Success) {
                        runCatching {
                            realtimeSource.publish(
                                ChatOutboundEvent.Read(System.currentTimeMillis()),
                            )
                        }
                    }
                    // Phase 5 Step 2: history in, then live events (docs/09 §5).
                    startRealtime()
                }
            }
        }
    }

    private fun loadOlder() {
        val current = _uiState.value
        if (current.isLoadingMore || !current.hasMore || messages.isEmpty()) return
        _uiState.update { it.copy(isLoadingMore = true) }
        val oldest = messages.minOf { it.createdAt }
        viewModelScope.launch {
            when (val page = repository.getMessages(conversationId, beforeCreatedAt = oldest)) {
                is AppResult.Failure -> _uiState.update { it.copy(isLoadingMore = false) }
                is AppResult.Success -> {
                    val older = page.data.map {
                        it.copy(status = loadedStatus(me, it.senderId, peerLastReadAt, it.createdAt))
                    }
                    // Canonical union — uuid-deduped, (createdAt, id) ordered.
                    val merged = mergeMessages(messages, older)
                    messages.clear()
                    messages.addAll(merged)
                    _uiState.update {
                        it.copy(
                            isLoadingMore = false,
                            hasMore = page.data.size >= ChatRepository.PAGE_SIZE,
                        ).withMappedMessages()
                    }
                }
            }
        }
    }

    // ── Send (FR-CH-01/06): validate → optimistic → ack/fail → retry ────────

    private fun sendCurrentDraft() {
        val text = _uiState.value.inputText
        val prepared = prepareDraft(text)
        when (prepared.error) {
            com.arc.app.feature.chat.domain.DraftError.Empty -> return
            com.arc.app.feature.chat.domain.DraftError.TooLong -> {
                _events.tryEmit(ScreenEvent.ShowMessage(context.getString(R.string.chat_too_long)))
                return
            }
            null -> Unit
        }
        val draft = newMessageDraft(conversationId, me, prepared.body)
        val optimistic = Message(
            id = draft.id,
            conversationId = conversationId,
            senderId = me,
            body = draft.body,
            createdAt = displayNow(),
            status = MessageStatus.PENDING,
        )
        messages += optimistic
        _uiState.update {
            it.copy(inputText = "").withMappedMessages()
        }
        sendQueue.trySend(draft)
    }

    private fun retry(messageId: String) {
        val failed = messages.find { it.id == messageId && it.status == MessageStatus.FAILED }
            ?: return
        setLocalStatus(messageId, MessageStatus.PENDING)
        sendQueue.trySend(
            newMessageDraft(failed.conversationId, failed.senderId, failed.body).copy(id = failed.id),
        )
    }

    /**
     * One transmit path — runs on the queue worker, so transmits never
     * overlap (scope 4 ordering). Retry reuses the client uuid (§4
     * idempotent); network failures are tracked for the reconnect sweep.
     */
    private suspend fun transmitNow(draft: com.arc.app.feature.chat.domain.MessageDraft) {
        when (val result = repository.sendMessage(draft)) {
            is AppResult.Success -> {
                networkFailedIds.remove(draft.id)
                // Server row confirms the optimistic id — canonical upsert.
                val merged = upsertMessage(messages, result.data)
                messages.clear()
                messages.addAll(merged)
                _uiState.update { it.withMappedMessages() }
            }
            is AppResult.Failure -> {
                if (result.error is AppError.Network) {
                    networkFailedIds.add(draft.id)
                } else {
                    networkFailedIds.remove(draft.id)
                }
                setLocalStatus(draft.id, MessageStatus.FAILED)
                val rateLimited =
                    (result.error as? AppError.Http)?.statusCode == 429
                val text = context.getString(
                    if (rateLimited) R.string.chat_rate_limited else R.string.chat_send_failed,
                )
                _events.tryEmit(ScreenEvent.ShowMessage(text))
            }
        }
    }

    /**
     * Step 7 (scope 4) — no lost sends on a brief disconnect: messages that
     * failed with a network error re-enter the FIFO queue the next time the
     * connection goes LIVE (same client uuid → idempotent server-side).
     * Non-network failures (4xx/5xx/429) stay manual. Re-entrancy safe:
     * [retry] only acts on FAILED rows, so a PENDING one is skipped.
     */
    private fun retryFailedAfterReconnect() {
        messages
            .filter { it.status == MessageStatus.FAILED && networkFailedIds.contains(it.id) }
            .forEach { failed -> retry(failed.id) }
    }

    private fun setLocalStatus(messageId: String, status: MessageStatus) {
        val index = messages.indexOfFirst { it.id == messageId }
        if (index >= 0) messages[index] = messages[index].copy(status = status)
        _uiState.update { it.withMappedMessages() }
    }

    private fun copyMessage(messageId: String) {
        val body = messages.find { it.id == messageId }?.body ?: return
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("message", body))
        _uiState.update { it.copy(showActions = false, selectedMessageId = null) }
        _events.tryEmit(ScreenEvent.ShowMessage(context.getString(R.string.chat_copied)))
    }

    private fun confirmReport() {
        val target = _uiState.value
        val isMessage = target.reportMessageId != null
        viewModelScope.launch {
            when (
                repository.report(
                    reportedId = target.peerId,
                    contextType = if (isMessage) "message" else "user",
                    contextId = target.reportMessageId,
                )
            ) {
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(showReportDialog = false, reportMessageId = null)
                    }
                    _events.tryEmit(ScreenEvent.ShowMessage(context.getString(R.string.chat_reported)))
                }
                is AppResult.Failure -> {
                    _uiState.update {
                        it.copy(showReportDialog = false, reportMessageId = null)
                    }
                    _events.tryEmit(ScreenEvent.ShowMessage(context.getString(R.string.chat_report_failed)))
                }
            }
        }
    }

    private fun confirmBlock() {
        val peerId = _uiState.value.peerId
        if (peerId.isEmpty()) return
        viewModelScope.launch {
            when (repository.blockUser(peerId)) {
                is AppResult.Success ->
                    // Thread exits on block (docs/04 SCR-17) — screen pops.
                    _uiState.update { it.copy(showBlockDialog = false, exitThread = true) }
                is AppResult.Failure -> {
                    _uiState.update { it.copy(showBlockDialog = false) }
                    _events.tryEmit(ScreenEvent.ShowMessage(context.getString(R.string.chat_block_failed)))
                }
            }
        }
    }

    // ── Realtime (Phase 5 Step 2 — subscribe on open, cleanup on exit) ──────

    /**
     * Step 6 — app/screen resume (docs/09 §5 recovery): kick one reconnect
     * check now instead of waiting for the supervisor's poll, and refill
     * any gap missed while backgrounded (idempotent — safe even if LIVE).
     */
    fun onResumed() {
        if (!realtimeStarted || conversationId.isEmpty()) return
        viewModelScope.launch { realtimeSource.kickConnection() }
        backfillMissed()
    }

    private fun startRealtime() {
        if (realtimeStarted || conversationId.isEmpty()) return
        realtimeStarted = true
        viewModelScope.launch {
            realtimeSource.observeConversation(conversationId).collect { event ->
                when (event) {
                    is ChatRealtimeEvent.MessageUpsert -> onRemoteUpsert(event.message)
                    is ChatRealtimeEvent.MessageDeleted -> onRemoteDelete(event.messageId)
                    is ChatRealtimeEvent.Connection -> {
                        val previous = _syncState.value
                        _syncState.value = event.state
                        // Step 5: every (re)connection fills the gap from the
                        // newest known row forward — covers the load→subscribe
                        // race and anything missed while OFFLINE.
                        if (event.state == ChatSyncState.LIVE &&
                            previous != ChatSyncState.LIVE
                        ) {
                            backfillMissed()
                            retryFailedAfterReconnect()
                        }
                    }
                    is ChatRealtimeEvent.PeerRead -> onPeerRead(event.userId, event.at)
                    is ChatRealtimeEvent.PeerTyping -> onPeerTyping(event.userId)
                }
            }
        }
    }

    /**
     * Step 5 — keyset backfill: page forward from the newest known
     * `created_at` (gt, ASC) until caught up, merging through the canonical
     * uuid-dedup so backfill and live events can overlap safely. Bounded by
     * [BACKFILL_MAX_PAGES]; a full last page re-arms another pass so a huge
     * gap still drains instead of stalling. Best effort: a failed page ends
     * the pass — the next LIVE transition retries.
     */
    private fun backfillMissed() {
        if (backfillInFlight || conversationId.isEmpty()) return
        backfillInFlight = true
        viewModelScope.launch {
            var rearm = false
            try {
                var after = messages.maxOfOrNull { it.createdAt } ?: return@launch
                repeat(BACKFILL_MAX_PAGES) {
                    when (
                        val page = repository.getMessages(
                            conversationId = conversationId,
                            beforeCreatedAt = null,
                            afterCreatedAt = after,
                        )
                    ) {
                        is AppResult.Failure -> return@launch
                        is AppResult.Success -> {
                            // Short/empty page proves caught-up — clear any
                            // pending rearm (no pointless extra pass).
                            if (page.data.isEmpty()) {
                                rearm = false
                                return@launch
                            }
                            val mapped = page.data.map {
                                it.copy(
                                    status = loadedStatus(
                                        me, it.senderId, peerLastReadAt, it.createdAt,
                                    ),
                                )
                            }
                            val merged = mergeMessages(messages, mapped)
                            if (merged != messages) {
                                messages.clear()
                                messages.addAll(merged)
                                _uiState.update { it.withMappedMessages() }
                            }
                            val progressed = page.data.maxOf { it.createdAt }
                            if (progressed <= after) return@launch // safety: no progress
                            after = progressed
                            if (page.data.size < ChatRepository.PAGE_SIZE) {
                                rearm = false
                                return@launch
                            }
                            rearm = true // full page — more may remain
                        }
                    }
                }
            } finally {
                backfillInFlight = false
            }
            if (rearm) backfillMissed()
        }
    }

    /**
     * uuid-deduped ingest (docs/09 §5): one canonical [upsertMessage] —
     * duplicates never double-render, a server-confirmed row reconciles an
     * unacked optimistic one, ordering stays (createdAt, id).
     */
    private fun onRemoteUpsert(message: Message) {
        // Step 8: defense-in-depth — never render a row from another thread
        // (the channel filter + RLS already prevent this upstream).
        if (message.conversationId != conversationId) return
        // A peer message ends their typing indicator (docs/09 §5).
        if (message.senderId == _uiState.value.peerId) stopPeerTyping()
        val mapped = message.copy(
            status = loadedStatus(me, message.senderId, peerLastReadAt, message.createdAt),
        )
        val merged = upsertMessage(messages, mapped)
        if (merged != messages) {
            messages.clear()
            messages.addAll(merged)
            _uiState.update { it.withMappedMessages() }
        }
    }

    // ── Step 6 — multi-device receipts + typing (docs/09 §5 broadcasts) ─────

    /**
     * Peer marked the conversation read (any of their devices): bump
     * `peerLastReadAt` and re-derive ticks. Unacked optimistic rows
     * (PENDING/FAILED) never flip — they have no server timestamp yet.
     */
    private fun onPeerRead(userId: String, at: Long) {
        if (userId.isEmpty() || userId != _uiState.value.peerId) return
        if (at <= (peerLastReadAt ?: 0L)) return
        peerLastReadAt = at
        val remapped = messages.map { message ->
            val unacked = message.senderId == me &&
                message.status != MessageStatus.SENT &&
                message.status != MessageStatus.READ
            if (unacked) {
                message
            } else {
                message.copy(
                    status = loadedStatus(me, message.senderId, peerLastReadAt, message.createdAt),
                )
            }
        }
        if (remapped != messages) {
            messages.clear()
            messages.addAll(remapped)
            _uiState.update { it.withMappedMessages() }
        }
    }

    /** Peer is typing — show the indicator, auto-hide [PEER_TYPING_TIMEOUT_MS] after. */
    private fun onPeerTyping(userId: String) {
        if (userId.isEmpty() || userId != _uiState.value.peerId) return
        typingClearJob?.cancel()
        typingClearJob = viewModelScope.launch {
            delay(PEER_TYPING_TIMEOUT_MS)
            _uiState.update { it.copy(isPeerTyping = false) }
        }
        if (!_uiState.value.isPeerTyping) {
            _uiState.update { it.copy(isPeerTyping = true) }
        }
    }

    private fun stopPeerTyping() {
        typingClearJob?.cancel()
        typingClearJob = null
        if (_uiState.value.isPeerTyping) {
            _uiState.update { it.copy(isPeerTyping = false) }
        }
    }

    /** Outbound typing: throttled to one broadcast per [TYPING_INTERVAL_MS]. */
    private fun maybeSendTyping(text: String) {
        if (text.isEmpty() || !realtimeStarted || _uiState.value.peerId.isEmpty()) return
        val now = System.currentTimeMillis()
        if (now - lastTypingSentAt < TYPING_INTERVAL_MS) return
        lastTypingSentAt = now
        viewModelScope.launch {
            runCatching { realtimeSource.publish(ChatOutboundEvent.Typing) }
        }
    }

    private fun onRemoteDelete(messageId: String) {
        if (messages.removeAll { it.id == messageId }) {
            _uiState.update { it.withMappedMessages() }
        }
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private fun ChatThreadUiState.withMappedMessages(): ChatThreadUiState =
        copy(
            dayGroups = mapThread(
                me = me,
                peerLastReadAt = peerLastReadAt,
                messages = messages,
                labels = timeLabels(),
            ),
        )

    /** Display-only clock: bottom of the list until the server acks (§4). */
    private fun displayNow(): Long {
        val last = messages.maxOfOrNull { it.createdAt } ?: 0L
        return maxOf(System.currentTimeMillis(), last + 1)
    }

    private fun timeLabels(): TimeLabels = TimeLabels(
        today = context.getString(R.string.chat_today),
        yesterday = context.getString(R.string.chat_time_yesterday),
        now = System.currentTimeMillis(),
    )

    companion object {
        const val ARG_CONVERSATION_ID = "conversationId"

        /** Step 5: backfill page cap per pass (50 rows each → 500 max). */
        const val BACKFILL_MAX_PAGES = 10

        /** Step 6: outbound typing cadence (docs/09 §5 — every ~2 s). */
        const val TYPING_INTERVAL_MS = 2_000L

        /** Step 6: hide the peer typing row this long after their last event. */
        const val PEER_TYPING_TIMEOUT_MS = 3_000L
    }
}
