package com.arc.app.feature.friendmatch.domain

import java.security.MessageDigest
import java.util.UUID

/**
 * ARC-21 (Agent 3): provider-neutral Friend Match push domain.
 *
 * Pure Kotlin only -- no Android or Supabase imports -- so the privacy
 * rules stay unit-testable and no push vendor is introduced (contract
 * section 9). Mirrors `supabase/functions/_shared/friend-match-push-payload.mjs`
 * and the SQL `fm_dedupe_key()` in migration 20261223020001 byte-for-byte:
 * if the three derivations ever disagree, dedupe breaks silently.
 *
 * Privacy invariants: payloads carry routing identifiers plus generic
 * copy only. Zero room codes, room passwords, push tokens, display
 * names, or scores. No remote push may launch eFootball or auto-start
 * an overlay service; deep links route through membership guards.
 */

enum class FriendMatchNotificationType {
    MATCH_REQUEST,
    REQUEST_ACCEPTED,
    ROOM_JOINED,
    READY_REMINDER,
    IN_GAME_REMINDER,
    RESULT_NEEDS_CONFIRMATION,
    RESULT_DISPUTED,
    NEXT_GAME_READY,
    SERIES_COMPLETE,
    FRIEND_REQUEST,
    FRIEND_ACCEPTED,
}

enum class FriendMatchPushEntityType {
    LISTING,
    REQUEST,
    SESSION,
    FRIEND_REQUEST,
}

data class FriendMatchPushCopy(val title: String, val body: String)

/** Generic copy only -- identical for every recipient, never secret-bearing. */
fun friendMatchGenericCopy(type: FriendMatchNotificationType): FriendMatchPushCopy = when (type) {
    FriendMatchNotificationType.MATCH_REQUEST ->
        FriendMatchPushCopy("Friend Match", "You have a new match request.")
    FriendMatchNotificationType.REQUEST_ACCEPTED ->
        FriendMatchPushCopy("Friend Match", "Your match request was accepted.")
    FriendMatchNotificationType.ROOM_JOINED ->
        FriendMatchPushCopy("Friend Match", "A player joined your room.")
    FriendMatchNotificationType.READY_REMINDER ->
        FriendMatchPushCopy("Friend Match", "Your match is waiting. Open the lobby when ready.")
    FriendMatchNotificationType.IN_GAME_REMINDER ->
        FriendMatchPushCopy("Friend Match", "Your match is still waiting. Open the lobby when ready.")
    FriendMatchNotificationType.RESULT_NEEDS_CONFIRMATION ->
        FriendMatchPushCopy("Friend Match", "A match result needs your confirmation.")
    FriendMatchNotificationType.RESULT_DISPUTED ->
        FriendMatchPushCopy("Friend Match", "A match result was disputed.")
    FriendMatchNotificationType.NEXT_GAME_READY ->
        FriendMatchPushCopy("Friend Match", "The next game is ready.")
    FriendMatchNotificationType.SERIES_COMPLETE ->
        FriendMatchPushCopy("Friend Match", "Your series has finished.")
    FriendMatchNotificationType.FRIEND_REQUEST ->
        FriendMatchPushCopy("Friend Match", "You have a new friend request.")
    FriendMatchNotificationType.FRIEND_ACCEPTED ->
        FriendMatchPushCopy("Friend Match", "Your friend request was accepted.")
}

/**
 * Deterministic dedupe key: md5 of
 * `<recipient>|<type>|<entity_type>|<entity_id>|<state_transition>`
 * formatted as a UUID (version 4, variant bit). Stable for the same
 * (recipient, type, entity, state transition); distinct transitions --
 * e.g. `host_code_reminder_60s` vs `host_code_reminder_5m` -- get
 * distinct keys.
 */
fun friendMatchDedupeKey(
    recipientId: UUID,
    type: FriendMatchNotificationType,
    entityType: FriendMatchPushEntityType,
    entityId: UUID,
    stateTransition: String,
): UUID {
    require(stateTransition.isNotBlank() && stateTransition.length <= 64) {
        "state_transition must be a non-empty string up to 64 characters"
    }
    val canonical = "$recipientId|${type.name}|${entityType.name}|$entityId|$stateTransition"
    val hex = MessageDigest.getInstance("MD5").digest(canonical.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }
    val variant = if (hex[16] in "89ab") hex[16].toString() else "8"
    return UUID.fromString(
        "${hex.substring(0, 8)}-${hex.substring(8, 12)}-4${hex.substring(13, 16)}-" +
            "$variant${hex.substring(17, 20)}-${hex.substring(20, 32)}",
    )
}

/** Bare-uuid path segments only (contract section 7); never a query string. */
fun friendMatchDeepLink(entityType: FriendMatchPushEntityType, entityId: UUID): String = when (entityType) {
    FriendMatchPushEntityType.LISTING -> "arc://friend-match/listings/$entityId"
    FriendMatchPushEntityType.REQUEST -> "arc://friend-match/requests/$entityId"
    FriendMatchPushEntityType.SESSION -> "arc://friend-match/sessions/$entityId"
    FriendMatchPushEntityType.FRIEND_REQUEST -> "arc://friend-match/friends/$entityId"
}

data class FriendMatchPushPayload(
    val notificationId: UUID,
    val dedupeKey: UUID,
    val type: FriendMatchNotificationType,
    val entityType: FriendMatchPushEntityType,
    val entityId: UUID,
    val deepLink: String,
    val title: String,
    val body: String,
) {
    companion object {
        fun build(
            notificationId: UUID,
            recipientId: UUID,
            type: FriendMatchNotificationType,
            entityType: FriendMatchPushEntityType,
            entityId: UUID,
            stateTransition: String,
        ): FriendMatchPushPayload {
            val copy = friendMatchGenericCopy(type)
            return FriendMatchPushPayload(
                notificationId = notificationId,
                dedupeKey = friendMatchDedupeKey(recipientId, type, entityType, entityId, stateTransition),
                type = type,
                entityType = entityType,
                entityId = entityId,
                deepLink = friendMatchDeepLink(entityType, entityId),
                title = copy.title,
                body = copy.body,
            )
        }
    }
}

/** Suppress while the recipient is foregrounded on the entity. */
fun shouldSuppressForForeground(entityId: UUID, foregroundEntityId: UUID?): Boolean =
    foregroundEntityId != null && foregroundEntityId == entityId

/** Secret-looking payload keys are rejected before any send. */
val FRIEND_MATCH_SECRET_KEY_PATTERN = Regex(
    "(?i)room[_-]?code|room[_-]?password|password|token|secret|auth",
)

fun assertNoSecretKeys(keys: Collection<String>) {
    keys.firstOrNull { FRIEND_MATCH_SECRET_KEY_PATTERN.containsMatchIn(it) }
        ?.let { throw IllegalArgumentException("secret-bearing key rejected: $it") }
}
