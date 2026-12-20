# P6-C1 Slices 2–3 Implementation Evidence

**Agent:** 04 — Balkisu
**Branch:** `arena/af14acb5-first-repo`
**Status:** **IN PROGRESS — awaiting Agent 07 review and C2 interface agreement**
**Implementation head tested:** `40b391f0b282899cfa3e687adaa88bd87e319d90`

## Slice 2 — Realtime, repository mapping, backfill, inbox

- `insertToMessage` now accepts a voice row with `body = NULL` only when all voice fields are present and valid. It validates the object key against `{conversationId}/{messageId}.m4a`, validates duration/peaks, and maps `audio_url`, `audio_duration_ms`, and `audio_peaks` to `Message.audio`. Invalid, incomplete, or mixed text+voice payloads remain poison-skipped.
- Text rows still require a body, preserve the existing text value and `SENT` status, and map to `audio = null`.
- The persisted `Message.body` type is nullable to represent the server's voice-row NULL. Text retry guards against a null body rather than routing voice messages through the text retry path.
- `MessageRow` maps the nullable body and three audio columns to the domain message. History/backfill and retry-by-id use explicit `MESSAGE_COLUMN_NAMES`, including all audio columns.
- The `chat_inbox()` RPC was not changed. A NULL preview with a non-null `last_message_at` is marked as voice and rendered as exactly **“Voice message”** (no duration); a genuinely empty conversation is not labeled voice.

## Slice 3 — DI and integration review

- `ChatDataModule` now provides singleton `VoiceStorageGateway` (`SupabaseVoiceStorage`) and singleton `VoiceSendFlow`.
- Reviewed the C1 gateway boundary: `exists(path)`, `upload(path, bytes)` with no upsert option, and `download(path)`. The production download delegates to authenticated `downloadAuthenticated(path)`; the voice URL field remains an object key, not a public URL.
- `VoiceSendFlow` was not changed. Its existing single-flight guard, 409 re-check, and SHA-256 verification-before-reuse remain intact. The gateway cannot express upsert, and the adapter makes a plain upload with default `upsert = false`; no `x-upsert`, overwrite, storage delete, migration, bucket, RLS, or policy operation was added.
- The flow is now available through Hilt, but the existing text-only `ChatRepository.sendMessage` and `ChatThreadViewModel` FIFO do not yet invoke it for voice. That end-to-end send-queue integration is intentionally left for Agent 07/C3 after the C2 contract below is agreed; no C2-owned local draft type was substituted with `VoiceAudio`.

## C2-facing interface proposal — Agent 07 decision requested

The following is a proposal only; it is **not frozen or implemented**. It keeps a local recorder artifact separate from persisted `VoiceAudio` metadata.

### 1. Local recorded-draft representation

```kotlin
import java.io.File

data class RecordedVoiceDraft(
    val conversationId: String,
    val messageId: String,
    val localFile: File,
    val durationMs: Int,
    val startedAtMs: Long,
    val peaks: List<Int>,
)
```

`localFile` is the staged file at the design location `cacheDir/voice-drafts/{conversationId}.m4a`; the DataStore metadata retains path, duration, start time, and message ID. This type is not `VoiceAudio`: `VoiceAudio.url` is the persisted private-bucket object key, whereas `RecordedVoiceDraft.localFile` is local input bytes.

### 2. FIFO submission method and proposed queue integration

The current implementation is `Channel<MessageDraft>(Channel.UNLIMITED)` with one `for (draft in sendQueue) transmitNow(draft)` consumer. Proposed replacement, pending Agent 07 agreement:

```kotlin
sealed interface ChatSendCommand {
    data class Text(val draft: MessageDraft) : ChatSendCommand
    data class Voice(val draft: RecordedVoiceDraft) : ChatSendCommand
}

private val sendQueue = Channel<ChatSendCommand>(Channel.UNLIMITED)

fun enqueueVoiceDraft(draft: RecordedVoiceDraft): Boolean =
    sendQueue.trySend(ChatSendCommand.Voice(draft)).isSuccess
```

The current text enqueue becomes `sendQueue.trySend(ChatSendCommand.Text(draft))`. Keep one consumer and dispatch the sealed command there:

```kotlin
for (command in sendQueue) {
    when (command) {
        is ChatSendCommand.Text -> transmitNow(command.draft)
        is ChatSendCommand.Voice -> transmitVoiceNow(command.draft)
    }
}
```

For the voice branch, preserve the existing local `messageId`, derive `key = "${draft.conversationId}/${draft.messageId}.m4a"`, validate the local file, then call `VoiceSendFlow.send(key, draft.localFile.readBytes())`. Its insert callback should call the *separate persisted insert API* below only after upload/reuse verification. Retry resubmits the same immutable local draft and ID; the existing single-flight guard continues to suppress a duplicate in-flight ID. This queue conversion and its call sites are proposals only—not implemented.

Proposed repository boundary, also pending Agent 07 approval:

```kotlin
data class VoiceMessageInsert(
    val id: String,
    val conversationId: String,
    val senderId: String,
    val audio: VoiceAudio,
)

suspend fun insertVoiceMessage(message: VoiceMessageInsert): AppResult<Message>
```

This is intentionally distinct from `RecordedVoiceDraft`: the local file is input to upload; `VoiceAudio` contains the persisted object key and server metadata. The insert API must only be invoked from the verified-upload callback, send `body = NULL`, and map the returned row. It must not itself upload or bypass the single-flight/SHA checks.

### 3. Progress, success, and failure contract

Proposed per-message UI state:

```kotlin
enum class VoiceSendFailure {
    VALIDATION, UPLOAD, CONTENT_MISMATCH, INSERT, DOWNLOAD,
}

sealed interface VoiceSendState {
    data object Queued : VoiceSendState
    data class Uploading(val bytesSent: Long?, val totalBytes: Long?) : VoiceSendState
    data object Verifying : VoiceSendState
    data object Inserting : VoiceSendState
    data object Sent : VoiceSendState
    data class Failed(val reason: VoiceSendFailure, val retryable: Boolean) : VoiceSendState
}
```

The present `VoiceSendFlow` outcomes are `Uploaded`, `Reused(verifiedBytes)`, `ContentMismatch`, and `InFlight`; exceptions represent upload/download/insert failure at the caller. `VoiceStorageGateway.upload` currently has no progress callback, so byte counters are unavailable and should remain null/indeterminate until Agent 07 approves a progress-capable gateway change. A retry must reuse the same message ID/key and local draft. This UI state contract is a proposal, not implemented.

### 4. Authenticated audio retrieval

Current C1 contract: `suspend fun VoiceStorageGateway.download(path: String): ByteArray`, implemented by `bucket.downloadAuthenticated(path)`. Callers pass `VoiceAudio.url` (the private object key), never `publicUrl`. Playback/cache code should not bypass this gateway.

### 5. Cache ownership and logout cleanup

Proposal: Agent 05/C2's playback controller owns the playback LRU cache (design §5: `cacheDir/chat-audio/{conversationId}/{messageId}.m4a`, soft cap 100 MB); C2's recorder/draft owner deletes its local draft and DataStore metadata on cancel/success. An auth/session logout boundary must invoke both draft cleanup and playback-cache clearing. There is no cache or logout cleanup implementation in C1 slice 2–3; Agent 07 should confirm the ownership/hook before C2 finalizes interfaces.

## Tests and build evidence

Added eight test cases:

- `RealtimeChatSourceTest`: NULL-body voice metadata mapping; reject missing/ambiguous NULL-body and text+audio payloads; reject incomplete voice metadata. Existing text INSERT test now explicitly checks `audio == null` and preserves its prior text assertions.
- `SupabaseMessageMappingTest`: text row mapping; voice row mapping including nullable body and all audio columns; explicit history/backfill selection includes all three audio columns.
- `ChatDomainTest`: NULL RPC preview + timestamp becomes durationless voice preview; empty conversation is not labeled voice.

**First head-gate attempt:** [run 50629435071](https://github.com/AlkasimDus/First-repo/actions/runs/50629435071), head `f55ab7811aa6cf9f67b9c0e678e88d20285a65b7`, **FAILED** at compilation. The test JSON-array builder used `Int` where it requires `JsonElement`; `compile=1`, `test=1`, no JUnit XML / no tests executed. Corrected in commit `40b391f`.

**Final approved head build gate:** [run 50629865935](https://github.com/AlkasimDus/First-repo/actions/runs/50629865935), head `40b391f0b282899cfa3e687adaa88bd87e319d90`, **SUCCESS**. Exact annotation counts: `files=39 total=301 passed=301 failed=0 errors=0 skipped=0`; `compile=0 test=0`; `unique_failure_messages=0`. Baseline at synchronized C1 slice 1 was 293 tests, so the eight added tests are included in the 301 total.

These are automated CI compile/unit-test results only. No live Supabase upload/download/integration query and no physical-device verification were performed.

## Exact implementation file list

Source and tests changed by C1 slices 2–3:

1. `app/src/main/java/com/arc/app/feature/chat/ChatInboxContent.kt`
2. `app/src/main/java/com/arc/app/feature/chat/ChatModels.kt`
3. `app/src/main/java/com/arc/app/feature/chat/ChatThreadViewModel.kt`
4. `app/src/main/java/com/arc/app/feature/chat/data/ChatDataModule.kt`
5. `app/src/main/java/com/arc/app/feature/chat/data/RealtimeChatSource.kt`
6. `app/src/main/java/com/arc/app/feature/chat/data/SupabaseChatRepository.kt`
7. `app/src/main/java/com/arc/app/feature/chat/domain/ChatDomain.kt`
8. `app/src/main/res/values/strings.xml`
9. `app/src/test/java/com/arc/app/feature/chat/data/RealtimeChatSourceTest.kt`
10. `app/src/test/java/com/arc/app/feature/chat/data/SupabaseMessageMappingTest.kt`
11. `app/src/test/java/com/arc/app/feature/chat/domain/ChatDomainTest.kt`

Tracker and evidence documentation are updated separately. The existing untracked Agent 01 report was preserved under `access-verification-agent01-aisha-local.md`; it was not included in the implementation commit.

## Remaining review items / limitations

- Agent 07 must approve or revise the C2/C3 contracts above before any queue, local draft, progress, playback cache, or logout API is finalized.
- End-to-end voice enqueue/upload/insert and playback cache integration are not claimed as complete.
- No live backend or device verification; no DB, RPC, bucket, RLS, or storage-policy change.
- C1 remains **IN PROGRESS** until Agent 07 reviews this evidence and confirms completion.
