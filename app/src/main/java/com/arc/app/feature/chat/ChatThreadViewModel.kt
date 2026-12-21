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
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val draftRepository: VoiceDraftRepository,
    private val draftHandoff: VoiceDraftHandoff,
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
    private var peerLastReadAt: Long? = null // seed from row (Step 6) + live broadcast
    private val messages = mutableListOf<Message>()

    private sealed interface CaptureCommand {
        data object Cancel : CaptureCommand
        data class Finalize(
            val draft: VoiceDraftMetadata,
            val result: kotlinx.coroutines.CompletableDeferred<FinalizeOutcome>,
        ) : CaptureCommand
    }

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

    private val voiceDraftFinalizer = VoiceRecordingFinalizer(draftRepository, draftHandoff)
    private var activeCapture: CaptureRun? = null
    private var captureStarting = false
    private var activePlayback: PlaybackMediaHandle? = null
    private var playbackResolveJob: Job? = null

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
        viewModelScope.launch {
            playbackController.stateFlow.collect { playbackState ->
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
            is ChatThreadIntent.ToggleVoicePlayback -> toggleVoicePlayback(intent.id)
            ChatThreadIntent.StartRecording -> startVoiceRecording()
            ChatThreadIntent.CancelRecording -> cancelVoiceRecording()
            ChatThreadIntent.LockRecording -> lockVoiceRecording()
            ChatThreadIntent.SendRecording -> sendVoiceRecording()
        }
    }

    // ── Voice capture, draft handoff and playback ────────────────────────────

    private fun startVoiceRecording() {
        if (activeCapture != null || captureStarting) return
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
                    runCatching { discardPartialCapture(run, handle) }
                }
                throw cancelled
            } catch (_: Exception) {
                withContext(kotlinx.coroutines.NonCancellable) {
                    runCatching { discardPartialCapture(run, handle) }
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
            requestCaptureDiscard(run, R.string.chat_action_failed)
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
            run.finalizing = false
            requestCaptureDiscard(run, R.string.chat_action_failed)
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
            when (outcome) {
                FinalizeOutcome.Offered -> showVoiceMessage(R.string.chat_voice_queued)
                FinalizeOutcome.PendingHandoff -> showVoiceMessage(R.string.chat_voice_saved_pending)
                is FinalizeOutcome.Failed -> showVoiceMessage(R.string.chat_action_failed)
                null -> Unit
            }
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
        playbackResolveJob?.cancel()
        playbackResolveJob = viewModelScope.launch {
            stopActivePlayback()
            val message = messages.firstOrNull { it.id == messageId } ?: return@launch
            val audio = message.audio ?: return@launch
            val accountId = repository.currentUserId().orEmpty()
            if (!voiceLifecycle.openSession(accountId)) {
                showVoiceMessage(R.string.chat_action_failed)
                return@launch
            }
            when (val resolved = voicePlaybackCache.resolve(accountId, audio.url)) {
                is VoiceCacheResult.Failed -> {
                    showVoiceMessage(
                        if (resolved.reason == VoiceCacheFailure.SESSION_CLOSED ||
                            resolved.reason == VoiceCacheFailure.UNAUTHORIZED) R.string.chat_action_failed
                        else R.string.chat_action_failed,
                    )
                }
                is VoiceCacheResult.Ready -> {
                    val handle = PlaybackMediaHandle(accountId, messageId, resolved.lease)
                    var retainedForPlayback = false
                    try {
                        val transferableLease = resolved.lease as? RetainablePlaybackFileLease
                        if (transferableLease != null && !transferableLease.retainForPlayback()) {
                            showVoiceMessage(R.string.chat_action_failed)
                            return@launch
                        }
                        if (!voiceLifecycle.registerMedia(accountId, handle)) {
                            showVoiceMessage(R.string.chat_action_failed)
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
                            showVoiceMessage(R.string.chat_action_failed)
                        }
                    } finally {
                        if (!retainedForPlayback) {
                            if (activePlayback === handle) activePlayback = null
                            withContext(kotlinx.coroutines.NonCancellable) {
                                handle.stopAndJoin()
                                voiceLifecycle.unregisterMedia(handle)
                            }
                        }
                    }
                }
            }
        }
    }

    private suspend fun stopActivePlayback() {
        val handle = activePlayback ?: return
        activePlayback = null
        handle.stopAndJoin()
        voiceLifecycle.unregisterMedia(handle)
    }

    private fun onPlaybackEnded(handle: PlaybackMediaHandle, messageId: String) {
        if (handle.messageId != messageId) return
        voiceApplicationScope.scope.launch {
            if (activePlayback === handle) activePlayback = null
            handle.stopAndJoin()
            voiceLifecycle.unregisterMedia(handle)
        }
    }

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
                if (handle != null) handle.disposeOnViewModelClear(preserveIfSaved = run.finalizing)
                else run.workerJob.cancelAndJoin()
                if (run.finalizing) {
                    val restored = runCatching { draftRepository.restore(run.accountId, run.conversationId) }.getOrNull()
                    if (restored?.messageId != run.messageId) run.file.delete()
                }
                if (handle != null) voiceLifecycle.unregisterMedia(handle)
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
        _uiState.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            me = repository.currentUserId().orEmpty()
            if (me.isNotBlank()) voiceLifecycle.openSession(me)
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
        val failedBody = failed.body ?: return // voice retries use the audio send path
        setLocalStatus(messageId, MessageStatus.PENDING)
        sendQueue.trySend(
            newMessageDraft(failed.conversationId, failed.senderId, failedBody).copy(id = failed.id),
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
                if (audio == null) bubble else bubble.copy(
                    voice = ChatVoiceUi(
                        durationLabel = formatVoiceDuration(audio.durationMs),
                        peaks = audio.peaks.map { (it / 1000f).coerceIn(0f, 1f) },
                        progress = 0f,
                        isPlaying = playback is PlaybackState.Playing && playback.messageId == bubble.id,
                    ),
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

        /** Frozen voice capture ceiling; RecorderController enforces the same bound. */
        const val MAX_RECORDING_MS = 60_000L
    }
}
