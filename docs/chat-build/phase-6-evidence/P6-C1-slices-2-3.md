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

## Revised C2/C3 contract proposal — Agent 07 review

**Status:** approved in principle by Agent 07 with the corrections below; still proposal-only. No source/API contract changes were made in response.

### Local draft vs persisted message

```kotlin
import java.io.File

data class RecordedVoiceDraft(
    val conversationId: String,
    val messageId: String,
    val localFile: File, // cacheDir/voice-drafts/{conversationId}/{messageId}.m4a
    val durationMs: Int,
    val startedAtMs: Long,
    val peaks: List<Int>,
)

data class VoiceAudio(
    val url: String, // persisted private-bucket object key, not a public URL
    val durationMs: Int,
    val peaks: List<Int>,
)
```

`RecordedVoiceDraft` is local recorder state; `VoiceAudio` is persisted row metadata. DataStore stores the local file path and draft metadata (at minimum message ID, duration and start time), never audio bytes. Retries retain the exact message ID, object key and recording file.

### Queue and keyed send state proposal

```kotlin
sealed interface ChatSendCommand {
    data class Text(val draft: MessageDraft) : ChatSendCommand
    data class Voice(val draft: RecordedVoiceDraft) : ChatSendCommand
}

private val sendQueue = Channel<ChatSendCommand>(Channel.UNLIMITED)

fun enqueueVoiceDraft(draft: RecordedVoiceDraft): Boolean =
    sendQueue.trySend(ChatSendCommand.Voice(draft)).isSuccess // queue acceptance only

val voiceSendStates: StateFlow<Map<String, VoiceSendState>> // keyed by stable messageId
```

Keep exactly one FIFO consumer, dispatching text and voice work. A successful `enqueueVoiceDraft` means only that the queue accepted the request; send success/failure is reported separately in `voiceSendStates[messageId]`. Proposed state values are `Queued`, `Uploading(bytesSent?, totalBytes?)`, `Verifying`, `Inserting`, `Sent`, and `Failed(reason, retryable)`. Current storage upload has no progress callback, so byte counters remain unknown until a progress-capable gateway is separately approved.

### Exact existing C1 methods C3 must use

These signatures exist now:

```kotlin
// ChatThreadViewModel — current text-intent entry point; the channel itself is private.
fun onIntent(intent: ChatThreadIntent)

// ChatRepository — text-only; do not pass a voice draft here.
suspend fun sendMessage(draft: MessageDraft): AppResult<Message>

// VoiceSendFlow — C3 voice path must go through this verified upload/reuse flow.
suspend fun send(
    key: String,
    localBytes: ByteArray,
    insert: suspend () -> Unit,
): VoiceSendOutcome

suspend fun ensureObject(key: String, localBytes: ByteArray): VoiceSendOutcome

// Storage gateway — authenticated download is implemented with downloadAuthenticated.
suspend fun exists(path: String): Boolean
suspend fun upload(path: String, bytes: ByteArray)
suspend fun download(path: String): ByteArray
```

`VoiceSendFlow.send` is the entry point that combines `ensureObject` with the insert callback. C3 should derive and retain `key = "${conversationId}/${messageId}.m4a"`, pass the same local bytes on retry, and perform voice row insertion only inside that callback after upload/reuse integrity checks. The current `ChatThreadViewModel` FIFO is private and accepts only `MessageDraft`; **`enqueueVoiceDraft` does not exist yet**. The proposed queue type/method and keyed `StateFlow` therefore need coordinated C3 changes after approval. Likewise, no voice-row insert API exists today: `ChatRepository.sendMessage(MessageDraft)` is text-only. The following remains a proposal requiring Agent 07 agreement before it is added:

```kotlin
data class VoiceMessageInsert(
    val id: String,
    val conversationId: String,
    val senderId: String,
    val audio: VoiceAudio,
)

suspend fun insertVoiceMessage(message: VoiceMessageInsert): AppResult<Message>
```

This insert must persist `body = NULL` and audio columns; it must not upload directly or bypass `VoiceSendFlow`.

### Retrieval and cache ownership

Use the existing `VoiceStorageGateway.download(path)` / authenticated `downloadAuthenticated(path)` with the object key only. Proposed ownership: C2's playback controller owns the LRU playback cache at `cacheDir/chat-audio/{conversationId}/{messageId}.m4a`; C2's recorder/draft owner removes the local recording plus DataStore metadata on cancel/success; logout triggers cleanup of both. These cache/cleanup contracts are not implemented in C1 and require Agent 07 confirmation.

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
