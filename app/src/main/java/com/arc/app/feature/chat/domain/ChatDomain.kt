package com.arc.app.feature.chat.domain

import com.arc.app.feature.chat.ChatConversationUi
import com.arc.app.feature.chat.ChatDayGroup
import com.arc.app.feature.chat.ChatMessageUi
import com.arc.app.feature.chat.ChatVoiceUi
import com.arc.app.feature.chat.StatusGlyph
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

/** Conversation as the inbox sees it (FR-CH-03; `chat_inbox()` projection). */
data class Conversation(
    val id: String,
    val peerId: String,
    val peerName: String,
    val peerUsername: String,
    /** Last message body — null when the thread has no messages yet. */
    val preview: String?,
    /** Epoch millis of `last_message_at`, null before any message. */
    val lastMessageAt: Long?,
    val unreadCount: Int,
    /**
     * Step 6: peer's `*_last_read_at` (epoch ms, null = never) — seed for
     * READ receipts when a thread opens; live updates arrive via broadcast.
     */
    val peerLastReadAt: Long? = null,
)

/** Client-side message lifecycle (docs/09 §4). */
enum class MessageStatus { PENDING, SENT, READ, FAILED }

data class Message(
    /** Client-generated UUID string — idempotent retries (docs/09 §4). */
    val id: String,
    val conversationId: String,
    val senderId: String,
    val body: String?,
    /** Epoch millis; optimistic messages carry a local estimate until ack. */
    val createdAt: Long,
    val status: MessageStatus,
    /**
     * Phase 6 (design v1.2 §6): non-null for voice rows — exactly one of
     * (body, audio) is set, mirroring `messages_body_audio_exclusive`.
     * Default null keeps every existing text construction unchanged.
     */
    val audio: VoiceAudio? = null,
)

/** Outbound payload — [id] is assigned client-side before the first send. */
data class MessageDraft(
    val id: String,
    val conversationId: String,
    val senderId: String,
    val body: String,
)

// ── Validation (FR-CH-06 — pure, unit-tested) ────────────────────────────────

const val MESSAGE_MAX_CHARS = 1000

sealed interface DraftError {
    /** Blank after control-char strip + trim. */
    data object Empty : DraftError

    /** Over the 1000-char cap (docs/07 CHECK `messages_body_check`). */
    data object TooLong : DraftError
}

data class PreparedDraft(
    /** Stripped + trimmed body — what gets inserted. */
    val body: String,
    /** null when sendable. */
    val error: DraftError?,
)

/**
 * FR-CH-06: strip control characters (C0/C1 — single-line V1 input, newlines
 * included), trim, then enforce the 1–1000 cap. Never mutates emoji/surrogates.
 */
fun prepareDraft(raw: String): PreparedDraft {
    val stripped = buildString(raw.length) {
        for (c in raw) {
            val code = c.code
            val control = code < 0x20 || code in 0x7F..0x9F
            if (!control) append(c)
        }
    }
    val body = stripped.trim()
    return when {
        body.isEmpty() -> PreparedDraft("", DraftError.Empty)
        body.length > MESSAGE_MAX_CHARS -> PreparedDraft(body, DraftError.TooLong)
        else -> PreparedDraft(body, null)
    }
}

/** Fresh client UUID for a new outbound message (idempotency key). */
fun newMessageDraft(conversationId: String, senderId: String, body: String): MessageDraft =
    MessageDraft(
        id = UUID.randomUUID().toString(),
        conversationId = conversationId,
        senderId = senderId,
        body = body,
    )

// ── Canonical merge/dedup (Phase 5 Step 3 — unique client uuids, R2 order) ──

/**
 * Total message order: (createdAt, id). Every ingest path funnels through
 * this so the same rows always render identically — ties broken by uuid
 * (docs/09 §5 R2).
 */
val MESSAGE_ORDER: Comparator<Message> = compareBy({ it.createdAt }, { it.id })

/**
 * Idempotent ingest of ONE message: a duplicate [Message.id] never adds a
 * second bubble. A server-confirmed row (SENT/READ) replaces a held
 * PENDING/FAILED optimistic row; otherwise the held row wins — a confirmed
 * row is never downgraded.
 */
fun upsertMessage(existing: List<Message>, incoming: Message): List<Message> =
    mergeMessages(existing, listOf(incoming))

/**
 * Canonical union by client uuid — history pages, older pages and live
 * events all merge through here, so duplicates are impossible by
 * construction and order is always [MESSAGE_ORDER].
 */
fun mergeMessages(existing: List<Message>, incoming: List<Message>): List<Message> {
    val byId = LinkedHashMap<String, Message>(existing.size + incoming.size)
    existing.forEach { byId[it.id] = it }
    for (next in incoming) {
        val held = byId[next.id]
        byId[next.id] = if (held == null) next else resolveDuplicate(held, next)
    }
    return byId.values.sortedWith(MESSAGE_ORDER)
}

private fun resolveDuplicate(held: Message, incoming: Message): Message {
    val heldUnacked = held.status == MessageStatus.PENDING || held.status == MessageStatus.FAILED
    val incomingConfirmed =
        incoming.status == MessageStatus.SENT || incoming.status == MessageStatus.READ
    return if (heldUnacked && incomingConfirmed) incoming else held
}

// ── Status derivation (docs/09 §12.1 — derived receipts) ────────────────────

/**
 * Status for a message loaded from the server. Own messages are READ when
 * the peer's `*_last_read_at ≥ ts`, otherwise SENT (row exists = delivered
 * to peer history, §4). Incoming messages carry no ticks — the UI mapper
 * renders them `StatusGlyph.NONE` regardless of this value.
 */
fun loadedStatus(
    me: String,
    senderId: String,
    peerLastReadAt: Long?,
    createdAt: Long,
): MessageStatus = when {
    senderId != me -> MessageStatus.SENT
    peerLastReadAt != null && createdAt <= peerLastReadAt -> MessageStatus.READ
    else -> MessageStatus.SENT
}

// ── Time labels (pure; caller supplies localized words) ─────────────────────

/**
 * Localized words + reference clock for formatters — VM supplies context
 * strings, tests supply fixed values (deterministic JVM formatting).
 */
data class TimeLabels(
    val today: String,
    val yesterday: String,
    val now: Long,
)

private fun sameLocalDay(a: Long, b: Long): Boolean =
    localDayKey(a) == localDayKey(b)

private fun localDayKey(epochMillis: Long): Long {
    val c = Calendar.getInstance().apply { timeInMillis = epochMillis }
    return c.get(Calendar.YEAR) * 10_000L + c.get(Calendar.DAY_OF_YEAR)
}

/** Inbox row time: today → HH:mm, yesterday → word, else dd/MM/yyyy. */
fun formatListTime(epochMillis: Long?, labels: TimeLabels): String {
    if (epochMillis == null) return ""
    return when {
        sameLocalDay(epochMillis, labels.now) ->
            SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(epochMillis))
        sameLocalDay(epochMillis, labels.now - 86_400_000L) -> labels.yesterday
        else -> SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(epochMillis))
    }
}

/** Day-divider pill: Today / Yesterday / weekday+date (docs/04 SCR-17). */
fun dayLabel(epochMillis: Long, labels: TimeLabels): String = when {
    sameLocalDay(epochMillis, labels.now) -> labels.today
    sameLocalDay(epochMillis, labels.now - 86_400_000L) -> labels.yesterday
    else -> SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(Date(epochMillis))
}

/** Bubble time (Caption inside the group's last bubble). */
fun formatBubbleTime(epochMillis: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(epochMillis))

// ── Mappers: domain → Phase-3 UI models ─────────────────────────────────────

fun Conversation.toInboxRowUi(labels: TimeLabels): ChatConversationUi =
    ChatConversationUi(
        id = id,
        name = peerName,
        initials = peerName.trim().take(1).uppercase(Locale.getDefault()),
        preview = preview.orEmpty(),
        previewGlyph = StatusGlyph.NONE, // sender not in chat_inbox() — Phase 5
        voiceDurationLabel = null,
        isVoicePreview = preview == null && lastMessageAt != null,
        timeLabel = formatListTime(lastMessageAt, labels),
        unreadCount = unreadCount,
    )

// So = pictographs, Sk = skin tones, Mn = variation selectors (❤️), Cf = ZWJ joins.
private val emojiOnly = Regex("""^[\p{So}\p{Sk}\p{Mn}\p{Cf}\s]+$""")

/** Same-sender runs ≤ 30 min belong to one bubble group (docs/05). */
private const val GROUP_GAP_MILLIS = 30L * 60_000L

/**
 * Full thread mapping (docs/04 SCR-17): server order (createdAt, uuid tie),
 * day sections, same-sender ≤30 min groups, tail + inline meta (time + status
 * ticks) only on each group's last bubble, derived READ for own messages.
 */
fun mapThread(
    me: String,
    peerLastReadAt: Long?,
    messages: List<Message>,
    labels: TimeLabels,
): List<ChatDayGroup> {
    val ordered = messages.sortedWith(compareBy({ it.createdAt }, { it.id }))
    if (ordered.isEmpty()) return emptyList()

    val result = mutableListOf<ChatDayGroup>()
    var dayKey = -1L
    var dayList = mutableListOf<ChatMessageUi>()

    fun flushDay() {
        if (dayList.isNotEmpty()) {
            result += ChatDayGroup(
                label = dayLabelFromKey(dayKey, labels),
                messages = dayList,
            )
            dayList = mutableListOf()
        }
    }

    ordered.forEachIndexed { index, message ->
        val key = localDayKey(message.createdAt)
        if (key != dayKey) {
            flushDay()
            dayKey = key
        }
        val next = ordered.getOrNull(index + 1)?.takeIf { localDayKey(it.createdAt) == key }
        val endsGroup = next == null ||
            next.senderId != message.senderId ||
            next.createdAt - message.createdAt > GROUP_GAP_MILLIS

        val derived = message.toBubbleUi(me, peerLastReadAt, labels)
        dayList += derived.copy(
            isGroupLast = endsGroup,
            status = if (endsGroup) derived.status else StatusGlyph.NONE,
        )
    }
    flushDay()
    return result
}

private fun dayLabelFromKey(dayKey: Long, labels: TimeLabels): String {
    val nowKey = localDayKey(labels.now)
    val yesterdayKey = localDayKey(labels.now - 86_400_000L)
    return when (dayKey) {
        nowKey -> labels.today
        yesterdayKey -> labels.yesterday
        else -> {
            val c = Calendar.getInstance().apply {
                set(Calendar.YEAR, (dayKey / 10_000L).toInt())
                set(Calendar.DAY_OF_YEAR, (dayKey % 10_000L).toInt())
                set(Calendar.HOUR_OF_DAY, 12)
            }
            SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(c.time)
        }
    }
}

internal fun Message.toBubbleUi(
    me: String,
    peerLastReadAt: Long?,
    labels: TimeLabels,
): ChatMessageUi =
    ChatMessageUi(
        id = id,
        isOutgoing = senderId == me,
        body = body,
        voice = audio?.let { voice ->
            ChatVoiceUi(
                durationLabel = "${voice.durationMs / 60_000}:${((voice.durationMs % 60_000) / 1000).toString().padStart(2, '0')}",
                peaks = voice.peaks.map { it.coerceIn(0, VOICE_PEAK_MAX) / VOICE_PEAK_MAX.toFloat() },
            )
        },
        timeLabel = formatBubbleTime(if (createdAt == 0L) labels.now else createdAt),
        status = if (senderId == me) {
            when (status) {
                MessageStatus.READ -> StatusGlyph.READ
                MessageStatus.SENT -> StatusGlyph.SENT
                MessageStatus.PENDING -> StatusGlyph.NONE
                MessageStatus.FAILED -> StatusGlyph.NONE
            }
        } else {
            StatusGlyph.NONE
        },
        isFailed = status == MessageStatus.FAILED,
        isGroupLast = true,
        isEmojiLarge = body?.let { text ->
            text.isNotBlank() && text.any { !it.isWhitespace() } && emojiOnly.matches(text.trim())
        } ?: false,
    )
