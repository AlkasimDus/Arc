package com.arc.app.feature.chat

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arc.app.R
import com.arc.app.core.domain.AppError
import com.arc.app.core.domain.AppResult
import com.arc.app.core.domain.ScreenEvent
import com.arc.app.core.domain.toAppError
import com.arc.app.feature.chat.data.ChatOutboundEvent
import com.arc.app.feature.chat.data.ChatRealtimeEvent
import com.arc.app.feature.chat.data.ChatRealtimeSource
import com.arc.app.feature.chat.data.ChatRepository
import com.arc.app.feature.chat.data.ChatSyncState
import com.arc.app.feature.chat.data.VoiceMessageInsert
import com.arc.app.feature.chat.data.VoiceSendFlow
import com.arc.app.feature.chat.data.VoiceSendOutcome
import com.arc.app.feature.chat.data.VoiceUploadConflict
import com.arc.app.feature.chat.domain.Message
import com.arc.app.feature.chat.domain.MessageDraft
import com.arc.app.feature.chat.domain.MessageStatus
import com.arc.app.feature.chat.domain.RecordedVoiceDraft
import com.arc.app.feature.chat.domain.VoiceAudio
import com.arc.app.feature.chat.domain.VOICE_MAX_BYTES
import com.arc.app.feature.chat.domain.isValidVoiceKey
import com.arc.app.feature.chat.domain.validateVoice
import com.arc.app.feature.chat.domain.TimeLabels
import com.arc.app.feature.chat.domain.loadedStatus
import com.arc.app.feature.chat.domain.mapThread
import com.arc.app.feature.chat.domain.mergeMessages
import com.arc.app.feature.chat.domain.newMessageDraft
import com.arc.app.feature.chat.domain.prepareDraft
import com.arc.app.feature.chat.domain.upsertMessage
import com.arc.app.feature.chat.voice.AudioPlaybackController
import com.arc.app.feature.chat.voice.CapturedRecording
import com.arc.app.feature.chat.voice.PlaybackFileLease
import com.arc.app.feature.chat.voice.RetainablePlaybackFileLease
import com.arc.app.feature.chat.voice.PlaybackState
import com.arc.app.feature.chat.voice.RecorderController
import com.arc.app.feature.chat.voice.RecorderState
import com.arc.app.feature.chat.voice.VoiceApplicationScope
import com.arc.app.feature.chat.voice.VoiceCacheFailure
import com.arc.app.feature.chat.voice.VoiceCacheResult
import com.arc.app.feature.chat.voice.VoiceDraftHandoff
import com.arc.app.feature.chat.voice.VoiceDraftMetadata
import com.arc.app.feature.chat.voice.VoiceDraftPhase
import com.arc.app.feature.chat.voice.VoiceDraftRepository
import com.arc.app.feature.chat.voice.VoiceRecordingFinalizer
import com.arc.app.feature.chat.voice.VoiceDraftFinalizationResult
import com.arc.app.feature.chat.voice.VoiceLifecycleCoordinator
import com.arc.app.feature.chat.voice.VoiceMediaHandle
import com.arc.app.feature.chat.voice.VoicePlaybackCache
import com.arc.app.feature.chat.voice.VoiceRecorderEngine
import com.arc.app.feature.chat.voice.VoiceLeaseResult
import com.arc.app.feature.chat.voice.VoiceWriterLease
import com.arc.app.feature.chat.voice.WaveformSampler
import com.arc.app.feature.chat.voice.sampleRecordingAmplitude
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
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
    private val voiceSendFlow: VoiceSendFlow,
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val draftRepository: VoiceDraftRepository,
    private val voiceLifecycle: VoiceLifecycleCoordinator,
    private val voicePlaybackCache: VoicePlaybackCache,
    private val recorderController: RecorderController,
    private val recorderEngine: VoiceRecorderEngine,
    private val playbackController: AudioPlaybackController,
    private val voiceApplicationScope: VoiceApplicationScope,
) : ViewModel() {

    private val conversationId: String =
        savedStateHandle.get<String>(ARG_CONVERSATION_ID).orEmpty()

    private var me: String = ""
    private var conversationReady = false
    private var pendingVoiceHandoffDraft: VoiceDraftMetadata? = null
    private var voiceHandoffRetryJob: Job? = null
    private var peerLastReadAt: Long? = null // seed from row (Step 6) + live broadcast
    private val messages = mutableListOf<Message>()

    private sealed interface CaptureCommand {
        data object Cancel : CaptureCommand
        data class Finalize(
            val draft: VoiceDraftMetadata,
            val result: kotlinx.coroutines.CompletableDeferred<FinalizeOutcome>,
        ) : CaptureCommand
    }

    private sealed interface ChatSendCommand {
        data class Text(val draft: MessageDraft) : ChatSendCommand
        data class Voice(val draft: RecordedVoiceDraft) : ChatSendCommand
    }

    private class VoiceInsertFailure(
        val error: AppError,
        /** A decode failure after insert may hide a committed row; retry with the same ID. */
        val retryable: Boolean? = null,
    ) : Exception()

    private data class PendingVoiceFailure(
        val reason: VoiceSendFailureReason,
        val retryable: Boolean,
        val error: AppError?,
    )

    private sealed interface FinalizeOutcome {
        data object Offered : FinalizeOutcome
        data object PendingHandoff : FinalizeOutcome
        data class Failed(val cause: Exception) : FinalizeOutcome
    }

    private class CaptureRun(
        val accountId: String,
        val conversationId: String,
        val messageId: String,
        val startedAtMs: Long,
        val file: File,
    ) {
        val startedAtElapsedMs: Long = SystemClock.elapsedRealtime()
        val sampler = WaveformSampler()
        val commands = Channel<CaptureCommand>(capacity = 1)
        lateinit var workerJob: Job
        var writerLease: VoiceWriterLease? = null
        var amplitudeJob: Job? = null
        var timerJob: Job? = null
        var handle: RecordingMediaHandle? = null
        var finalizing: Boolean = false
    }

    private val voiceDraftFinalizer = VoiceRecordingFinalizer(
        drafts = draftRepository,
        handoff = VoiceDraftHandoff { draft -> enqueueVoiceDraft(draft) },
    )
    private var activeCapture: CaptureRun? = null
    private var captureStarting = false
    private var activePlayback: PlaybackMediaHandle? = null
    private var playbackResolveJob: Job? = null
    private val voicePlaybackFailures = mutableMapOf<String, VoiceCacheFailure>()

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
    private val sendQueue = Channel<ChatSendCommand>(capacity = Channel.UNLIMITED)
    private val voiceReservationLock = Any()
    /** IDs are reserved across queued + active voice work, until a terminal result. */
    private val reservedVoiceMessageIds = mutableSetOf<String>()
    /** Retryable failure is exposed only after its queued worker releases the reservation. */
    private val pendingVoiceFailures = mutableMapOf<String, PendingVoiceFailure>()

    /** Ids whose last failure was a network error (auto-retry on reconnect). */
    private val networkFailedIds = mutableSetOf<String>()

    private val _uiState = MutableStateFlow(
        ChatThreadUiState(conversationId = conversationId, isLoading = true),
    )
    val uiState: StateFlow<ChatThreadUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<ScreenEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<ScreenEvent> = _events.asSharedFlow()

    init {
        viewModelScope.launch {
            playbackController.stateFlow.collect { playbackState ->
                if (playbackState is PlaybackState.Failed) {
                    setVoicePlaybackFailure(playbackState.messageId, failed = true)
                }
                _uiState.update { it.withMappedMessages() }
                val handle = activePlayback
                if (handle != null && handle.shouldReleaseFor(playbackState)) {
                    voiceApplicationScope.scope.launch {
                        if (activePlayback === handle) activePlayback = null
                        handle.stopAndJoin()
                        voiceLifecycle.unregisterMedia(handle)
                    }
                }
            }
        }
        load()
        // One FIFO consumer preserves text/voice ordering and serializes inserts.
        viewModelScope.launch {
            for (command in sendQueue) {
                when (command) {
                    is ChatSendCommand.Text -> transmitNow(command.draft)
                    is ChatSendCommand.Voice -> {
                        // Give the lifecycle coordinator a per-message worker Job
                        // to cancel during logout; never lease the queue consumer.
                        val voiceWorker = viewModelScope.launch(start = CoroutineStart.LAZY) {
                            transmitVoice(command.draft)
                        }
                        try {
                            voiceWorker.start()
                            voiceWorker.join()
                        } finally {
                            if (voiceWorker.isActive) voiceWorker.cancel()
                            releaseVoiceReservation(command.draft.messageId)
                        }
                    }
                }
            }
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
            is ChatThreadIntent.ToggleVoicePlayback -> toggleVoicePlayback(intent.id)
            ChatThreadIntent.StartRecording -> startVoiceRecording()
            ChatThreadIntent.CancelRecording -> cancelVoiceRecording()
            ChatThreadIntent.LockRecording -> lockVoiceRecording()
            ChatThreadIntent.SendRecording -> sendVoiceRecording()
            ChatThreadIntent.RetryVoiceHandoff -> retryVoiceHandoff()
        }
    }

    // ── Voice capture, draft handoff and playback ────────────────────────────

    private fun startVoiceRecording() {
        if (activeCapture != null || captureStarting) return
        // Defensive guard for intents arriving outside the disabled mic UI. The
        // authenticated account and conversation membership must both be known
        // before allocating a recording that could later be rejected at handoff.
        if (me.isBlank() || !conversationReady) return
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            showVoiceMessage(R.string.chat_microphone_permission_body)
            return
        }
        captureStarting = true
        viewModelScope.launch {
            var run: CaptureRun? = null
            var handle: RecordingMediaHandle? = null
            try {
                val accountId = repository.currentUserId().orEmpty()
                if (conversationId.isBlank() || !voiceLifecycle.openSession(accountId)) {
                    showVoiceMessage(R.string.chat_action_failed)
                    return@launch
                }
                val pendingDraft = try {
                    draftRepository.restore(accountId, conversationId)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
                if (pendingDraft != null) {
                    when (val sendState = _uiState.value.voiceSendStates[pendingDraft.messageId]) {
                        VoiceSendState.Sent -> {
                            val ownsCleanup = synchronized(voiceReservationLock) {
                                reservedVoiceMessageIds.add(pendingDraft.messageId)
                            }
                            if (!ownsCleanup) {
                                showVoiceMessage(R.string.chat_voice_saved_pending)
                                return@launch
                            }
                            val cleanupSucceeded = try {
                                clearSentVoiceDraft(accountId, pendingDraft.toRecordedVoiceDraft())
                                true
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                false
                            } finally {
                                releaseVoiceReservation(pendingDraft.messageId)
                            }
                            if (!cleanupSucceeded) {
                                showVoiceMessage(R.string.chat_voice_saved_pending)
                                return@launch
                            }
                        }
                        is VoiceSendState.Failed -> {
                            if (!sendState.retryable) {
                                showVoiceMessage(R.string.chat_voice_send_failed)
                                return@launch
                            }
                            val queued = offerRecoveredVoiceDraft(pendingDraft)
                            showVoiceMessage(if (queued) R.string.chat_voice_queued else R.string.chat_voice_handoff_retry)
                            return@launch
                        }
                        else -> {
                            val queued = offerRecoveredVoiceDraft(pendingDraft)
                            showVoiceMessage(if (queued) R.string.chat_voice_queued else R.string.chat_voice_handoff_retry)
                            return@launch
                        }
                    }
                }
                val messageId = UUID.randomUUID().toString()
                val file = draftRepository.createRecordingFile(accountId, conversationId, messageId)
                val currentRun = CaptureRun(accountId, conversationId, messageId, System.currentTimeMillis(), file)
                run = currentRun
                startCaptureWorker(currentRun)
                currentRun.workerJob.start()
                val writer = voiceLifecycle.acquireWriter(accountId, currentRun.workerJob) as? VoiceLeaseResult.Granted
                if (writer == null) {
                    discardPartialCapture(currentRun, null)
                    showVoiceMessage(R.string.chat_action_failed)
                    return@launch
                }
                currentRun.writerLease = writer.lease
                val currentHandle = RecordingMediaHandle(currentRun)
                handle = currentHandle
                currentRun.handle = currentHandle
                activeCapture = currentRun
                if (!voiceLifecycle.registerMedia(accountId, currentHandle)) {
                    discardPartialCapture(currentRun, currentHandle)
                    showVoiceMessage(R.string.chat_action_failed)
                    return@launch
                }
                if (!currentHandle.beginCapture()) {
                    discardPartialCapture(currentRun, currentHandle)
                    showVoiceMessage(R.string.chat_action_failed)
                    return@launch
                }

                val captureScope = CoroutineScope(viewModelScope.coroutineContext + currentRun.workerJob)
                currentRun.amplitudeJob = sampleRecordingAmplitude(
                    scope = captureScope,
                    engine = recorderEngine,
                    elapsedMs = { (SystemClock.elapsedRealtime() - currentRun.startedAtElapsedMs).coerceAtLeast(0L) },
                    sampler = currentRun.sampler,
                    onFailure = { requestCaptureDiscard(currentRun, R.string.chat_action_failed) },
                )
                currentRun.timerJob = captureScope.launch { monitorCapture(currentRun) }
                _uiState.update { it.copy(isRecording = true, recordSeconds = 0, recordingPeaks = emptyList()) }
            } catch (cancelled: CancellationException) {
                withContext(kotlinx.coroutines.NonCancellable) {
                    try {
                        discardPartialCapture(run, handle)
                    } catch (_: Exception) {
                        // Preserve the original cancellation after best-effort cleanup.
                    }
                }
                throw cancelled
            } catch (_: Exception) {
                withContext(kotlinx.coroutines.NonCancellable) {
                    try {
                        discardPartialCapture(run, handle)
                    } catch (_: Exception) {
                        // Best-effort cleanup; report the capture failure below.
                    }
                }
                showVoiceMessage(R.string.chat_action_failed)
            } finally {
                captureStarting = false
            }
        }
    }

    private suspend fun discardPartialCapture(run: CaptureRun?, handle: RecordingMediaHandle?) {
        if (handle != null) {
            try {
                handle.discardAndJoin()
            } finally {
                voiceLifecycle.unregisterMedia(handle)
            }
        } else if (run != null) {
            run.workerJob.cancelAndJoin()
            run.file.delete()
        }
        if (run != null && activeCapture === run) activeCapture = null
        _uiState.update { it.copy(isRecording = false, recordSeconds = 0, recordingPeaks = emptyList()) }
    }

    private fun startCaptureWorker(run: CaptureRun) {
        run.workerJob = viewModelScope.launch(start = CoroutineStart.LAZY) {
            var pendingFinalize: CaptureCommand.Finalize? = null
            try {
                when (val command = run.commands.receive()) {
                    CaptureCommand.Cancel -> Unit
                    is CaptureCommand.Finalize -> {
                        pendingFinalize = command
                        command.result.complete(
                            when (voiceDraftFinalizer.finalize(command.draft)) {
                                VoiceDraftFinalizationResult.Offered -> FinalizeOutcome.Offered
                                VoiceDraftFinalizationResult.PendingHandoff -> FinalizeOutcome.PendingHandoff
                            },
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                pendingFinalize?.result?.cancel(cancelled)
                throw cancelled
            } catch (error: Exception) {
                pendingFinalize?.result?.complete(FinalizeOutcome.Failed(error))
            } finally {
                run.writerLease?.close()
                run.commands.close()
            }
        }
    }

    private suspend fun monitorCapture(run: CaptureRun) {
        while (!run.finalizing && activeCapture === run) {
            val elapsedMs = (SystemClock.elapsedRealtime() - run.startedAtElapsedMs).coerceAtLeast(0L)
            if (elapsedMs >= MAX_RECORDING_MS && recorderController.state is RecorderState.Recording) {
                recorderController.stop()
            }
            when (val current = recorderController.state) {
                is RecorderState.Recording -> _uiState.update {
                    it.copy(
                        isRecording = true,
                        recordSeconds = (elapsedMs / 1_000L).toInt().coerceAtMost(60),
                        recordingPeaks = run.sampler.peaks(),
                    )
                }
                is RecorderState.Draft -> {
                    _uiState.update {
                        it.copy(
                            isRecording = true,
                            recordSeconds = (current.recording.durationMs / 1_000L).toInt(),
                            recordingPeaks = run.sampler.peaks().ifEmpty { listOf(0) },
                        )
                    }
                    return
                }
                is RecorderState.Failed -> {
                    requestCaptureDiscard(run, R.string.chat_action_failed)
                    return
                }
                RecorderState.Idle -> {
                    requestCaptureDiscard(run, null)
                    return
                }
                RecorderState.AwaitingPermission, RecorderState.PermissionDenied -> {
                    requestCaptureDiscard(run, R.string.chat_action_failed)
                    return
                }
            }
            delay(100L)
        }
    }

    private fun requestCaptureDiscard(run: CaptureRun, messageRes: Int?) {
        if (activeCapture !== run || run.finalizing) return
        run.finalizing = true
        viewModelScope.launch {
            val handle = run.handle
            if (handle != null) {
                handle.discardAndJoin()
                voiceLifecycle.unregisterMedia(handle)
            } else {
                run.file.delete()
                run.commands.trySend(CaptureCommand.Cancel)
                run.workerJob.join()
            }
            if (activeCapture === run) activeCapture = null
            _uiState.update { it.copy(isRecording = false, recordSeconds = 0, recordingPeaks = emptyList()) }
            if (messageRes != null) showVoiceMessage(messageRes)
        }
    }

    private fun cancelVoiceRecording() {
        val run = activeCapture ?: return
        if (run.finalizing) return
        run.finalizing = true
        viewModelScope.launch {
            val handle = run.handle
            if (handle != null) {
                handle.discardAndJoin()
                voiceLifecycle.unregisterMedia(handle)
            } else {
                run.file.delete()
                run.commands.trySend(CaptureCommand.Cancel)
                run.workerJob.join()
            }
            if (activeCapture === run) activeCapture = null
            _uiState.update { it.copy(isRecording = false, recordSeconds = 0, recordingPeaks = emptyList()) }
        }
    }

    private fun lockVoiceRecording() {
        if (activeCapture?.finalizing == true) return
        recorderController.lock()
    }

    private fun sendVoiceRecording() {
        val run = activeCapture ?: return
        if (run.finalizing) return
        val handle = run.handle ?: return
        val recording = handle.stopForSend()
        if (recording == null) {
            // RecorderController silently deletes captures outside the 1–60 s
            // contract and leaves it Idle. Keep sub-second sends silent; only
            // surface an error when the engine itself failed to stop.
            val messageRes = if (recorderController.state == RecorderState.Idle) {
                null
            } else {
                R.string.chat_action_failed
            }
            requestCaptureDiscard(run, messageRes)
            return
        }
        run.finalizing = true
        val peaks = run.sampler.peaks().ifEmpty { listOf(0) }.take(120)
        val metadata = VoiceDraftMetadata(
            accountId = run.accountId,
            conversationId = run.conversationId,
            messageId = run.messageId,
            localPath = recording.file,
            startedAtMs = run.startedAtMs,
            durationMs = recording.durationMs.toInt(),
            peaks = peaks,
            phase = VoiceDraftPhase.FINALIZED,
        )
        val result = CompletableDeferred<FinalizeOutcome>(run.workerJob)
        if (!run.commands.trySend(CaptureCommand.Finalize(metadata, result)).isSuccess) {
            // Persist the stopped recording even if the capture worker has already
            // closed its command channel. Never delete the only recoverable bytes.
            viewModelScope.launch {
                val outcome = try {
                    when (voiceDraftFinalizer.finalize(metadata)) {
                        VoiceDraftFinalizationResult.Offered -> FinalizeOutcome.Offered
                        VoiceDraftFinalizationResult.PendingHandoff -> FinalizeOutcome.PendingHandoff
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    FinalizeOutcome.Failed(error)
                }
                handle.markRetained()
                voiceLifecycle.unregisterMedia(handle)
                if (activeCapture === run) activeCapture = null
                _uiState.update { it.copy(isRecording = false, recordSeconds = 0, recordingPeaks = emptyList()) }
                handleVoiceFinalizeOutcome(metadata, outcome)
            }
            return
        }
        _uiState.update { it.copy(isRecording = false) }
        viewModelScope.launch {
            val outcome = try {
                result.await()
            } catch (_: CancellationException) {
                null
            }
            run.workerJob.join()
            if (outcome != null) handle.markRetained()
            voiceLifecycle.unregisterMedia(handle)
            if (activeCapture === run) activeCapture = null
            _uiState.update { it.copy(isRecording = false, recordSeconds = 0, recordingPeaks = emptyList()) }
            if (outcome != null) handleVoiceFinalizeOutcome(metadata, outcome)
        }
    }

    private fun handleVoiceFinalizeOutcome(
        draft: VoiceDraftMetadata,
        outcome: FinalizeOutcome,
    ) {
        when (outcome) {
            FinalizeOutcome.Offered -> {
                pendingVoiceHandoffDraft = null
                _uiState.update { it.copy(voiceHandoffRetryAvailable = false, voiceHandoffRetrying = false) }
                showVoiceMessage(R.string.chat_voice_queued)
            }
            FinalizeOutcome.PendingHandoff -> {
                pendingVoiceHandoffDraft = draft.copy(phase = VoiceDraftPhase.ENQUEUE_PENDING)
                _uiState.update { it.copy(voiceHandoffRetryAvailable = true, voiceHandoffRetrying = false) }
                showVoiceMessage(R.string.chat_voice_handoff_retry)
            }
            is FinalizeOutcome.Failed -> {
                // Keep the finalized metadata and local file. Retry reruns the
                // same handoff with the same message id; it never creates a new bubble.
                pendingVoiceHandoffDraft = draft.copy(phase = VoiceDraftPhase.ENQUEUE_PENDING)
                _uiState.update { it.copy(voiceHandoffRetryAvailable = true, voiceHandoffRetrying = false) }
                showVoiceMessage(R.string.chat_voice_handoff_retry)
            }
        }
    }

    /** Queue an existing journal entry or expose a same-ID retry if rejected. */
    private fun offerRecoveredVoiceDraft(draft: VoiceDraftMetadata): Boolean {
        if (enqueueVoiceDraft(draft.toRecordedVoiceDraft())) {
            pendingVoiceHandoffDraft = null
            _uiState.update { it.copy(voiceHandoffRetryAvailable = false, voiceHandoffRetrying = false) }
            return true
        }
        val existing = _uiState.value.voiceSendStates[draft.messageId]
        val alreadyOwned = existing == VoiceSendState.Queued || existing == VoiceSendState.Uploading ||
            existing == VoiceSendState.Verifying || existing == VoiceSendState.Inserting ||
            existing == VoiceSendState.Sent
        if (alreadyOwned) return true
        pendingVoiceHandoffDraft = draft.copy(phase = VoiceDraftPhase.ENQUEUE_PENDING)
        _uiState.update { it.copy(voiceHandoffRetryAvailable = true, voiceHandoffRetrying = false) }
        return false
    }

    private fun retryVoiceHandoff() {
        val draft = pendingVoiceHandoffDraft ?: return
        if (!conversationReady || me.isBlank() || draft.accountId != me || draft.conversationId != conversationId) return
        if (voiceHandoffRetryJob?.isActive == true) return
        voiceHandoffRetryJob = viewModelScope.launch {
            _uiState.update { it.copy(voiceHandoffRetrying = true) }
            val outcome = try {
                when (voiceDraftFinalizer.finalize(draft.copy(phase = VoiceDraftPhase.FINALIZED))) {
                    VoiceDraftFinalizationResult.Offered -> FinalizeOutcome.Offered
                    VoiceDraftFinalizationResult.PendingHandoff -> FinalizeOutcome.PendingHandoff
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                FinalizeOutcome.Failed(error)
            }
            handleVoiceFinalizeOutcome(draft, outcome)
        }
    }

    private fun toggleVoicePlayback(messageId: String) {
        when (val current = playbackController.state) {
            is PlaybackState.Playing -> if (current.messageId == messageId) {
                playbackController.pause()
                _uiState.update { it.withMappedMessages() }
                return
            }
            is PlaybackState.Paused -> if (current.messageId == messageId) {
                playbackController.resume()
                _uiState.update { it.withMappedMessages() }
                return
            }
            else -> Unit
        }
        setVoicePlaybackFailure(messageId, failed = false)
        playbackResolveJob?.cancel()
        playbackResolveJob = viewModelScope.launch {
            try {
                stopActivePlayback()
                val message = messages.firstOrNull { it.id == messageId } ?: return@launch
                val audio = message.audio ?: return@launch
                val accountId = repository.currentUserId().orEmpty()
                if (!voiceLifecycle.openSession(accountId)) {
                    setVoicePlaybackFailure(messageId, failed = true, reason = VoiceCacheFailure.SESSION_CLOSED)
                    return@launch
                }
                val resolved = try {
                    voicePlaybackCache.resolve(accountId, audio.url)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    VoiceCacheResult.Failed(VoiceCacheFailure.DOWNLOAD_FAILED)
                }
                when (resolved) {
                    is VoiceCacheResult.Failed -> setVoicePlaybackFailure(
                        messageId,
                        failed = true,
                        reason = resolved.reason,
                    )
                    is VoiceCacheResult.Ready -> {
                        val handle = PlaybackMediaHandle(accountId, messageId, resolved.lease)
                        var retainedForPlayback = false
                        try {
                            val transferableLease = resolved.lease as? RetainablePlaybackFileLease
                            if (transferableLease != null && !transferableLease.retainForPlayback()) {
                                setVoicePlaybackFailure(messageId, failed = true)
                                return@launch
                            }
                            if (!voiceLifecycle.registerMedia(accountId, handle)) {
                                setVoicePlaybackFailure(messageId, failed = true)
                                return@launch
                            }
                            activePlayback = handle
                            val started = withContext(Dispatchers.Main.immediate) {
                                handle.start { endedMessageId -> onPlaybackEnded(handle, endedMessageId) }
                            }
                            if (started) {
                                retainedForPlayback = true
                            } else {
                                if (activePlayback === handle) activePlayback = null
                                setVoicePlaybackFailure(messageId, failed = true)
                            }
                        } finally {
                            if (!retainedForPlayback) {
                                if (activePlayback === handle) activePlayback = null
                                withContext(kotlinx.coroutines.NonCancellable) {
                                    try {
                                        handle.stopAndJoin()
                                    } finally {
                                        voiceLifecycle.unregisterMedia(handle)
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                setVoicePlaybackFailure(messageId, failed = true)
            }
        }
    }

    private suspend fun stopActivePlayback() {
        val handle = activePlayback ?: return
        activePlayback = null
        try {
            handle.stopAndJoin()
        } finally {
            voiceLifecycle.unregisterMedia(handle)
        }
    }

    private fun onPlaybackEnded(handle: PlaybackMediaHandle, messageId: String) {
        if (handle.messageId != messageId) return
        if (playbackController.state == PlaybackState.Failed(messageId)) {
            setVoicePlaybackFailure(messageId, failed = true)
        }
        voiceApplicationScope.scope.launch {
            if (activePlayback === handle) activePlayback = null
            try {
                handle.stopAndJoin()
            } finally {
                voiceLifecycle.unregisterMedia(handle)
            }
        }
    }

    private fun setVoicePlaybackFailure(
        messageId: String,
        failed: Boolean,
        reason: VoiceCacheFailure = VoiceCacheFailure.DOWNLOAD_FAILED,
    ) {
        val changed = synchronized(voicePlaybackFailures) {
            if (failed) voicePlaybackFailures.put(messageId, reason) != reason
            else voicePlaybackFailures.remove(messageId) != null
        }
        if (changed) _uiState.update { it.withMappedMessages() }
    }

    private fun voicePlaybackFailureReason(messageId: String): VoiceCacheFailure? =
        synchronized(voicePlaybackFailures) { voicePlaybackFailures[messageId] }

    private fun showVoiceMessage(messageRes: Int) {
        _events.tryEmit(ScreenEvent.ShowMessage(context.getString(messageRes)))
    }

    private inner class RecordingMediaHandle(private val run: CaptureRun) : VoiceMediaHandle {
        private val guard = Any()
        private val stopped = AtomicBoolean(false)
        private val disposed = AtomicBoolean(false)
        private var ownsRecorderState = false

        fun beginCapture(): Boolean = synchronized(guard) {
            if (stopped.get()) return@synchronized false
            if (recorderController.state !is RecorderState.Idle &&
                recorderController.state !is RecorderState.PermissionDenied) return@synchronized false
            ownsRecorderState = true
            recorderController.requestRecording()
            recorderController.permissionResult(granted = true, file = run.file)
            recorderController.state is RecorderState.Recording
        }

        fun stopForSend(): CapturedRecording? = synchronized(guard) {
            if (!ownsRecorderState || !stopped.compareAndSet(false, true)) return@synchronized null
            run.timerJob?.cancel()
            run.amplitudeJob?.cancel()
            if (recorderController.state is RecorderState.Recording) recorderController.stop()
            val recording = recorderController.takeDraft()
            if (recording != null || recorderController.state == RecorderState.Idle) ownsRecorderState = false
            recording
        }

        suspend fun discardAndJoin() {
            withContext(Dispatchers.Main.immediate) {
                if (disposed.compareAndSet(false, true)) {
                    stopped.set(true)
                    run.timerJob?.cancel()
                    run.amplitudeJob?.cancel()
                    if (ownsRecorderState) recorderController.cancel()
                    ownsRecorderState = false
                    run.file.delete()
                    run.commands.trySend(CaptureCommand.Cancel)
                }
            }
            run.timerJob?.cancelAndJoin()
            run.amplitudeJob?.cancelAndJoin()
            run.workerJob.join()
        }

        suspend fun disposeOnViewModelClear(preserveIfSaved: Boolean) {
            if (!preserveIfSaved) {
                stopAndJoin()
                return
            }
            stopped.set(true)
            withContext(Dispatchers.Main.immediate) {
                run.timerJob?.cancel()
                run.amplitudeJob?.cancel()
                if (ownsRecorderState) recorderController.cancel()
                ownsRecorderState = false
                run.commands.close()
            }
            run.timerJob?.cancelAndJoin()
            run.amplitudeJob?.cancelAndJoin()
            run.workerJob.cancelAndJoin()
        }

        fun markRetained() {
            stopped.set(true)
            disposed.set(true)
        }

        override suspend fun stopAndJoin() {
            stopped.set(true)
            withContext(Dispatchers.Main.immediate) {
                run.timerJob?.cancel()
                run.amplitudeJob?.cancel()
                if (ownsRecorderState) recorderController.cancel()
                ownsRecorderState = false
                run.file.delete()
                run.commands.close()
            }
            run.timerJob?.cancelAndJoin()
            run.amplitudeJob?.cancelAndJoin()
            run.workerJob.cancelAndJoin()
        }
    }

    private inner class PlaybackMediaHandle(
        val accountId: String,
        val messageId: String,
        private val lease: PlaybackFileLease,
    ) : VoiceMediaHandle {
        private val stopped = AtomicBoolean(false)
        @Volatile private var controllerToken: Long? = null

        fun start(onEnded: (String) -> Unit): Boolean {
            if (stopped.get()) return false
            controllerToken = playbackController.play(messageId, lease.file, onEnded)
            if (stopped.get()) return false
            return when (val current = playbackController.state) {
                is PlaybackState.Playing -> current.messageId == messageId
                is PlaybackState.Paused -> current.messageId == messageId
                else -> false
            }
        }

        fun shouldReleaseFor(state: PlaybackState): Boolean {
            val token = controllerToken ?: return false
            if (!playbackController.isCurrentToken(token)) return true
            return when (state) {
                is PlaybackState.Playing -> state.messageId != messageId
                is PlaybackState.Paused -> state.messageId != messageId
                is PlaybackState.Failed, PlaybackState.Idle -> true
            }
        }

        override suspend fun stopAndJoin() {
            if (stopped.get()) return
            val token = controllerToken
            withContext(Dispatchers.Main.immediate) {
                if (token != null) playbackController.stop(expectedToken = token)
            }
            lease.close()
            stopped.set(true)
        }
    }

    override fun onCleared() {
        val capture = activeCapture
        activeCapture = null
        val playback = activePlayback
        activePlayback = null
        capture?.let { run ->
            voiceApplicationScope.scope.launch {
                val handle = run.handle
                try {
                    if (handle != null) handle.disposeOnViewModelClear(preserveIfSaved = run.finalizing)
                    else run.workerJob.cancelAndJoin()
                    if (run.finalizing) {
                        var restoreSucceeded = false
                        val restored = try {
                            draftRepository.restore(run.accountId, run.conversationId)
                                .also { restoreSucceeded = true }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            null
                        }
                        // Delete only when the metadata read succeeded and identifies a
                        // different draft. Missing/corrupt metadata is not proof that this
                        // possibly-finalized recording was safely delivered or disposable.
                        if (restoreSucceeded && restored != null && restored.messageId != run.messageId) {
                            run.file.delete()
                        }
                    }
                } finally {
                    if (handle != null) voiceLifecycle.unregisterMedia(handle)
                }
            }
        }
        playback?.let { handle ->
            voiceApplicationScope.scope.launch {
                handle.stopAndJoin()
                voiceLifecycle.unregisterMedia(handle)
            }
        }
        super.onCleared()
    }

    // ── Load (history newest-first + header; mark-read after success) ────────

    private fun load() {
        conversationReady = false
        _uiState.update { it.copy(isLoading = true, error = null, canRecordVoice = false) }
        viewModelScope.launch {
            me = repository.currentUserId().orEmpty()
            if (conversationId.isBlank() || me.isBlank()) {
                _uiState.update {
                    it.copy(isLoading = false, error = AppError.Unknown)
                }
                return@launch
            }
            voiceLifecycle.openSession(me)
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
                    conversationReady = true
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
                            canRecordVoice = true,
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
                        try {
                            realtimeSource.publish(ChatOutboundEvent.Read(System.currentTimeMillis()))
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            // Best-effort broadcast; history/read state is already committed.
                        }
                    }
                    // Phase 5 Step 2: history in, then live events (docs/09 §5).
                    startRealtime()
                    restorePendingVoiceDraft()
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

    // ── Send (FR-CH-01/06) and C3 voice queue ───────────────────────────────

    /** Atomic queue acceptance: reserve messageId across queued and active work. */
    internal fun enqueueVoiceDraft(draft: RecordedVoiceDraft): Boolean {
        val key = "${draft.conversationId}/${draft.messageId}.m4a"
        if (me.isBlank() || draft.conversationId != conversationId || !isValidVoiceKey(key)) return false

        return synchronized(voiceReservationLock) {
            if (!reservedVoiceMessageIds.add(draft.messageId)) return@synchronized false

            val existingIndex = messages.indexOfFirst { it.id == draft.messageId }
            val existingMessage = messages.getOrNull(existingIndex)
            if (existingMessage != null && (
                    existingMessage.conversationId != draft.conversationId ||
                        existingMessage.senderId != me || existingMessage.body != null ||
                        existingMessage.audio != VoiceAudio(key, draft.durationMs, draft.peaks) ||
                        existingMessage.status == MessageStatus.SENT ||
                        existingMessage.status == MessageStatus.READ
                    )
            ) {
                reservedVoiceMessageIds.remove(draft.messageId)
                return@synchronized false
            }

            val previousState = _uiState.value.voiceSendStates[draft.messageId]
            if (existingMessage == null) {
                messages += Message(
                    id = draft.messageId,
                    conversationId = draft.conversationId,
                    senderId = me,
                    body = null,
                    createdAt = displayNow(),
                    status = MessageStatus.PENDING,
                    audio = VoiceAudio(key, draft.durationMs, draft.peaks),
                )
            } else if (existingMessage.status == MessageStatus.FAILED) {
                messages[existingIndex] = existingMessage.copy(status = MessageStatus.PENDING)
            }
            updateVoiceSendState(draft.messageId, VoiceSendState.Queued)

            if (sendQueue.trySend(ChatSendCommand.Voice(draft)).isSuccess) {
                true
            } else {
                reservedVoiceMessageIds.remove(draft.messageId)
                if (existingMessage == null) {
                    messages.removeAll { it.id == draft.messageId }
                } else {
                    messages[existingIndex] = existingMessage
                }
                _uiState.update { current ->
                    val states = if (previousState == null) {
                        current.voiceSendStates - draft.messageId
                    } else {
                        current.voiceSendStates + (draft.messageId to previousState)
                    }
                    current.copy(voiceSendStates = states).withMappedMessages()
                }
                false
            }
        }
    }

    private fun releaseVoiceReservation(messageId: String) {
        val messageRes = synchronized(voiceReservationLock) {
            reservedVoiceMessageIds.remove(messageId)
            pendingVoiceFailures.remove(messageId)?.let { applyVoiceFailure(messageId, it) }
        }
        messageRes?.let(::showVoiceFailure)
    }

    private fun updateVoiceSendState(messageId: String, state: VoiceSendState) {
        _uiState.update { current ->
            current.copy(voiceSendStates = current.voiceSendStates + (messageId to state))
                .withMappedMessages()
        }
    }

    private fun VoiceDraftMetadata.toRecordedVoiceDraft() = RecordedVoiceDraft(
        conversationId = conversationId,
        messageId = messageId,
        localFile = localPath,
        durationMs = durationMs,
        startedAtMs = startedAtMs,
        peaks = peaks,
    )

    private suspend fun restorePendingVoiceDraft() {
        val accountId = repository.currentUserId().orEmpty()
        if (accountId.isBlank() || accountId != me) return
        val restored = try {
            draftRepository.restore(accountId, conversationId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        } ?: return
        val expectedAudio = VoiceAudio(
            url = "$conversationId/${restored.messageId}.m4a",
            durationMs = restored.durationMs,
            peaks = restored.peaks,
        )
        val serverMessage = messages.firstOrNull {
            it.id == restored.messageId && it.conversationId == conversationId &&
                it.senderId == accountId && it.body == null && it.audio == expectedAudio &&
                it.status in setOf(MessageStatus.SENT, MessageStatus.READ)
        }
        if (serverMessage != null) {
            val ownsReconciliation = synchronized(voiceReservationLock) {
                reservedVoiceMessageIds.add(restored.messageId)
            }
            if (!ownsReconciliation) return
            try {
                updateVoiceSendState(restored.messageId, VoiceSendState.Sent)
                try {
                    clearSentVoiceDraft(accountId, restored.toRecordedVoiceDraft())
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // A later thread entry can reconcile the retained journal.
                }
            } finally {
                releaseVoiceReservation(restored.messageId)
            }
            return
        }
        val priorSendState = _uiState.value.voiceSendStates[restored.messageId]
        if (priorSendState is VoiceSendState.Failed && !priorSendState.retryable) return

        val enqueuePending = if (restored.phase == VoiceDraftPhase.FINALIZED) {
            restored.copy(phase = VoiceDraftPhase.ENQUEUE_PENDING).also { pending ->
                try {
                    draftRepository.save(pending)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    updateVoiceSendState(
                        restored.messageId,
                        VoiceSendState.Failed(VoiceSendFailureReason.LOCAL_CLEANUP, retryable = true),
                    )
                    return
                }
            }
        } else restored
        offerRecoveredVoiceDraft(enqueuePending)
        // A duplicate acceptance is a no-op by contract (the ID may already be
        // queued/active after a concurrent reload); terminal send results own
        // subsequent updates to the keyed voice state.
    }

    /** One serial queue branch for upload/verify/insert; local draft remains until confirmed. */
    private suspend fun transmitVoice(draft: RecordedVoiceDraft) {
        val accountId: String
        val writerLease: VoiceWriterLease
        try {
            accountId = repository.currentUserId().orEmpty()
            if (accountId.isBlank() || accountId != me) {
                recordVoiceFailure(
                    draft.messageId,
                    VoiceSendFailureReason.SESSION_CLOSED,
                    retryable = false,
                    error = null,
                )
                return
            }
            if (!voiceLifecycle.openSession(accountId)) {
                recordVoiceFailure(
                    draft.messageId,
                    VoiceSendFailureReason.SESSION_CLOSED,
                    retryable = true,
                    error = null,
                )
                return
            }
            val worker = kotlinx.coroutines.currentCoroutineContext()[Job]
            if (worker == null) {
                recordVoiceFailure(draft.messageId, VoiceSendFailureReason.SESSION_CLOSED, false, null)
                return
            }
            writerLease = when (val result = voiceLifecycle.acquireWriter(accountId, worker)) {
                is VoiceLeaseResult.Granted -> result.lease
                VoiceLeaseResult.SessionClosed -> {
                    recordVoiceFailure(draft.messageId, VoiceSendFailureReason.SESSION_CLOSED, true, null)
                    return
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            val appError = error.toAppError()
            recordVoiceFailure(
                draft.messageId,
                VoiceSendFailureReason.SESSION_CLOSED,
                retryable = isRetryableVoiceError(appError),
                error = appError,
            )
            return
        }

        var metadata: VoiceDraftMetadata? = null
        try {
            val stored = draftRepository.restore(accountId, draft.conversationId)
            if (stored == null || stored.schemaVersion != 1 || stored.accountId != accountId ||
                stored.conversationId != draft.conversationId || stored.messageId != draft.messageId ||
                stored.localPath != draft.localFile || stored.durationMs != draft.durationMs ||
                stored.startedAtMs != draft.startedAtMs || stored.peaks != draft.peaks
            ) {
                recordVoiceFailure(draft.messageId, VoiceSendFailureReason.INVALID_DRAFT, false, null)
                return
            }
            metadata = stored
            val key = "${draft.conversationId}/${draft.messageId}.m4a"
            val sizeBytes = withContext(Dispatchers.IO) {
                if (draft.localFile.isFile) draft.localFile.length() else 0L
            }
            if (validateVoice(draft.durationMs, sizeBytes, draft.peaks, key) != null ||
                sizeBytes !in 1L..VOICE_MAX_BYTES
            ) {
                recordVoiceFailure(draft.messageId, VoiceSendFailureReason.INVALID_DRAFT, false, null)
                return
            }
            val localBytes = withContext(Dispatchers.IO) { draft.localFile.readBytes() }
            if (localBytes.size.toLong() != sizeBytes || localBytes.size.toLong() > VOICE_MAX_BYTES) {
                recordVoiceFailure(draft.messageId, VoiceSendFailureReason.INVALID_DRAFT, false, null)
                return
            }

            val uncertain = stored.copy(phase = VoiceDraftPhase.OUTCOME_UNCERTAIN)
            try {
                draftRepository.save(uncertain)
                metadata = uncertain
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                recordVoiceFailure(draft.messageId, VoiceSendFailureReason.LOCAL_CLEANUP, true, null)
                return
            }

            var inserted: Message? = null
            var outcome: VoiceSendOutcome
            do {
                updateVoiceSendState(draft.messageId, VoiceSendState.Uploading)
                // Preserve the frozen send entry point and single-flight span; the internal
                // observer only maps the existing-object integrity check to UI status.
                outcome = voiceSendFlow.send(
                    key = key,
                    localBytes = localBytes,
                    insert = {
                        updateVoiceSendState(draft.messageId, VoiceSendState.Inserting)
                        when (val result = repository.insertVoiceMessage(
                            VoiceMessageInsert(
                                id = draft.messageId,
                                conversationId = draft.conversationId,
                                senderId = accountId,
                                audio = VoiceAudio(key, draft.durationMs, draft.peaks),
                            ),
                        )) {
                            is AppResult.Success -> {
                                val message = result.data
                                if (message.id != draft.messageId ||
                                    message.conversationId != draft.conversationId ||
                                    message.senderId != accountId || message.body != null ||
                                    message.audio != VoiceAudio(key, draft.durationMs, draft.peaks)
                                ) {
                                    throw VoiceInsertFailure(AppError.Serialization, retryable = false)
                                }
                                inserted = message
                            }
                            is AppResult.Failure -> throw VoiceInsertFailure(
                                result.error,
                                // Serialization can hide a committed insert, while network,
                                // unknown, conflict, rate-limit, and server failures are
                                // explicitly retryable by the voice-send contract.
                                retryable = result.error == AppError.Serialization ||
                                    isRetryableVoiceError(result.error),
                            )
                        }
                    },
                    onVerifying = {
                        updateVoiceSendState(draft.messageId, VoiceSendState.Verifying)
                    },
                )
                if (outcome == VoiceSendOutcome.InFlight) {
                    updateVoiceSendState(draft.messageId, VoiceSendState.Queued)
                    delay(VOICE_IN_FLIGHT_RETRY_DELAY_MS)
                }
            } while (outcome == VoiceSendOutcome.InFlight)

            when (outcome) {
                VoiceSendOutcome.ContentMismatch -> {
                    try {
                        draftRepository.save(stored.copy(phase = VoiceDraftPhase.ENQUEUE_PENDING))
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        // Keep the existing uncertain journal; the draft remains local.
                    }
                    recordVoiceFailure(
                        draft.messageId,
                        VoiceSendFailureReason.CONTENT_MISMATCH,
                        retryable = false,
                        error = null,
                    )
                }
                VoiceSendOutcome.InFlight -> Unit // handled by the deferred loop above
                is VoiceSendOutcome.Uploaded, is VoiceSendOutcome.Reused -> {
                    val sent = inserted ?: throw VoiceInsertFailure(AppError.Unknown)
                    networkFailedIds.remove(draft.messageId)
                    val merged = upsertMessage(messages, sent)
                    messages.clear()
                    messages.addAll(merged)
                    updateVoiceSendState(draft.messageId, VoiceSendState.Sent)
                    // A cleanup failure never downgrades a confirmed server row. The
                    // OUTCOME_UNCERTAIN journal lets a later restore reconcile 409.
                    try {
                        clearSentVoiceDraft(accountId, draft)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        // Preserve recovery state for a later confirmed-success reconciliation.
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                metadata?.let { draftMetadata ->
                    try {
                        draftRepository.save(draftMetadata.copy(phase = VoiceDraftPhase.OUTCOME_UNCERTAIN))
                    } catch (_: Exception) {
                        // Preserve the original cancellation; the prior journal remains local.
                    }
                }
            }
            throw cancelled
        } catch (failure: VoiceInsertFailure) {
            val keepUncertain = failure.error is AppError.Network ||
                failure.error is AppError.Unknown || failure.error is AppError.Serialization ||
                (failure.error as? AppError.Http)?.statusCode?.let { it >= 500 } == true
            if (!keepUncertain) {
                // The authenticated cleanup Edge Function re-checks membership,
                // owner, and absence of a committed row before deleting an orphan.
                try {
                    voiceSendFlow.cleanupUncommitted("${draft.conversationId}/${draft.messageId}.m4a")
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Keep original insert error and draft; server cleanup is safely retryable.
                }
            }
            metadata?.let { draftMetadata ->
                try {
                    draftRepository.save(
                        draftMetadata.copy(
                            phase = if (keepUncertain) VoiceDraftPhase.OUTCOME_UNCERTAIN
                            else VoiceDraftPhase.ENQUEUE_PENDING,
                        ),
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // The prior OUTCOME_UNCERTAIN write is already the safe recovery default.
                }
            }
            recordVoiceFailure(
                draft.messageId,
                VoiceSendFailureReason.INSERT,
                retryable = failure.retryable ?: isRetryableVoiceError(failure.error),
                error = failure.error,
            )
        } catch (error: Exception) {
            metadata?.let { draftMetadata ->
                try {
                    draftRepository.save(draftMetadata.copy(phase = VoiceDraftPhase.OUTCOME_UNCERTAIN))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // The earlier uncertain phase is the safe recovery default.
                }
            }
            val appError = if (error is VoiceUploadConflict) AppError.Http(409) else error.toAppError()
            recordVoiceFailure(
                draft.messageId,
                VoiceSendFailureReason.STORAGE,
                retryable = isRetryableVoiceError(appError),
                error = appError,
            )
        } finally {
            writerLease.close()
        }
    }

    private suspend fun clearSentVoiceDraft(accountId: String, draft: RecordedVoiceDraft) {
        val stored = draftRepository.restore(accountId, draft.conversationId)
        if (stored != null && stored.messageId != draft.messageId) {
            throw IllegalStateException("Pending voice draft changed before cleanup")
        }
        withContext(Dispatchers.IO) {
            if (draft.localFile.exists() && !draft.localFile.delete()) {
                throw java.io.IOException("Could not remove sent voice draft")
            }
        }
        if (stored?.messageId == draft.messageId) draftRepository.clear(accountId, draft.conversationId)
    }

    private fun recordVoiceFailure(
        messageId: String,
        reason: VoiceSendFailureReason,
        retryable: Boolean,
        error: AppError?,
    ) {
        val failure = PendingVoiceFailure(reason, retryable, error)
        val messageRes = synchronized(voiceReservationLock) {
            if (messageId in reservedVoiceMessageIds) {
                // Don't expose retry until the FIFO worker has released this ID.
                // Otherwise an immediate retry can be rejected as already in-flight.
                pendingVoiceFailures[messageId] = failure
                null
            } else {
                applyVoiceFailure(messageId, failure)
            }
        }
        messageRes?.let(::showVoiceFailure)
    }

    /** Caller holds [voiceReservationLock] so failure publication is ordered with retries. */
    private fun applyVoiceFailure(messageId: String, failure: PendingVoiceFailure): Int {
        val error = failure.error
        if (error is AppError.Network) networkFailedIds.add(messageId) else networkFailedIds.remove(messageId)
        setLocalStatus(messageId, MessageStatus.FAILED)
        updateVoiceSendState(messageId, VoiceSendState.Failed(failure.reason, failure.retryable))
        val rateLimited = (error as? AppError.Http)?.statusCode == 429
        return when {
            rateLimited -> R.string.chat_rate_limited
            failure.retryable && failure.reason == VoiceSendFailureReason.STORAGE -> R.string.chat_voice_upload_failed
            failure.retryable && failure.reason == VoiceSendFailureReason.INSERT -> R.string.chat_voice_insert_failed
            failure.retryable && failure.reason == VoiceSendFailureReason.LOCAL_CLEANUP -> R.string.chat_voice_cleanup_failed
            failure.retryable && failure.reason == VoiceSendFailureReason.SESSION_CLOSED -> R.string.chat_voice_session_failed
            failure.retryable -> R.string.chat_voice_send_retryable
            failure.reason == VoiceSendFailureReason.CONTENT_MISMATCH -> R.string.chat_voice_content_mismatch
            failure.reason == VoiceSendFailureReason.INVALID_DRAFT -> R.string.chat_voice_invalid_draft
            else -> R.string.chat_voice_send_failed
        }
    }

    private fun showVoiceFailure(messageRes: Int) {
        _events.tryEmit(ScreenEvent.ShowMessage(context.getString(messageRes)))
    }

    private fun isRetryableVoiceError(error: AppError): Boolean = when (error) {
        AppError.Network, AppError.Unknown -> true
        is AppError.Http -> error.statusCode == 409 || error.statusCode == 429 || error.statusCode >= 500
        AppError.Serialization -> false
    }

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
        sendQueue.trySend(ChatSendCommand.Text(draft))
    }

    private fun retry(messageId: String) {
        val failed = messages.find { it.id == messageId && it.status == MessageStatus.FAILED }
            ?: return
        if (failed.audio != null) {
            val failure = _uiState.value.voiceSendStates[messageId] as? VoiceSendState.Failed ?: return
            if (!failure.retryable) return
            viewModelScope.launch {
                val accountId = repository.currentUserId().orEmpty()
                val persisted = try {
                    draftRepository.restore(accountId, failed.conversationId)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
                if (persisted == null || persisted.messageId != failed.id) {
                    updateVoiceSendState(
                        failed.id,
                        VoiceSendState.Failed(VoiceSendFailureReason.INVALID_DRAFT, retryable = false),
                    )
                    return@launch
                }
                offerRecoveredVoiceDraft(persisted)
            }
            return
        }

        val failedBody = failed.body ?: return
        setLocalStatus(messageId, MessageStatus.PENDING)
        sendQueue.trySend(
            ChatSendCommand.Text(
                newMessageDraft(failed.conversationId, failed.senderId, failedBody).copy(id = failed.id),
            ),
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
            try {
                realtimeSource.publish(ChatOutboundEvent.Typing)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Typing is best-effort and does not affect the chat send path.
            }
        }
    }

    private fun onRemoteDelete(messageId: String) {
        if (messages.removeAll { it.id == messageId }) {
            _uiState.update { it.withMappedMessages() }
        }
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private fun ChatThreadUiState.withMappedMessages(): ChatThreadUiState {
        val playback = playbackController.state
        val mapped = mapThread(
            me = me,
            peerLastReadAt = peerLastReadAt,
            messages = messages,
            labels = timeLabels(),
        ).map { group ->
            group.copy(messages = group.messages.map { bubble ->
                val audio = messages.firstOrNull { it.id == bubble.id }?.audio
                val voice = audio?.let {
                    ChatVoiceUi(
                        durationLabel = formatVoiceDuration(it.durationMs),
                        peaks = it.peaks.map { peak -> (peak / 1000f).coerceIn(0f, 1f) },
                        progress = 0f,
                        isPlaying = playback is PlaybackState.Playing && playback.messageId == bubble.id,
                        playbackFailed = voicePlaybackFailureReason(bubble.id) != null,
                        playbackFailureReason = voicePlaybackFailureReason(bubble.id)?.name,
                    )
                } ?: bubble.voice?.copy(
                    isPlaying = playback is PlaybackState.Playing && playback.messageId == bubble.id,
                )
                val sendState = voiceSendStates[bubble.id]
                val failedState = sendState as? VoiceSendState.Failed
                bubble.copy(
                    voice = voice,
                    voiceSendState = sendState,
                    isFailed = bubble.isFailed || failedState != null,
                    canRetry = failedState?.retryable ?: bubble.canRetry,
                )
            })
        }
        return copy(dayGroups = mapped)
    }

    private fun formatVoiceDuration(durationMs: Int): String {
        val totalSeconds = ((durationMs.coerceAtLeast(0) + 999) / 1_000).coerceAtMost(60)
        return "${totalSeconds / 60}:${(totalSeconds % 60).toString().padStart(2, '0')}"
    }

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

        /** Delay before retrying a flow-level single-flight result (OD-7 deferred retry). */
        const val VOICE_IN_FLIGHT_RETRY_DELAY_MS = 250L

        /** Frozen voice capture ceiling; RecorderController enforces the same bound. */
        const val MAX_RECORDING_MS = 60_000L
    }
}
