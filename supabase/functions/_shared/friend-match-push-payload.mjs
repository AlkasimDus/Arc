// ARC-21: privacy-safe Friend Match push payloads (contract sections 3, 7, 10).
//
// Push payloads are visible on lock screens, so they are built by
// whitelist only: routing identifiers plus generic copy keyed by
// notification type. Room codes, room passwords, push tokens, auth
// tokens, display names, scores and any caller-supplied secret field are
// never included -- and any request carrying a secret-looking key is
// rejected outright. No remote push may launch eFootball or auto-start
// an overlay service; deep links route through the app's membership
// guards.

import { createHash } from "node:crypto";

export const FRIEND_MATCH_NOTIFICATION_TYPES = [
  "MATCH_REQUEST",
  "REQUEST_ACCEPTED",
  "ROOM_JOINED",
  "READY_REMINDER",
  "IN_GAME_REMINDER",
  "RESULT_NEEDS_CONFIRMATION",
  "RESULT_DISPUTED",
  "NEXT_GAME_READY",
  "SERIES_COMPLETE",
  "FRIEND_REQUEST",
  "FRIEND_ACCEPTED",
];

export const FRIEND_MATCH_ENTITY_TYPES = ["LISTING", "REQUEST", "SESSION", "FRIEND_REQUEST"];

// Generic copy only. Deliberately identical for every recipient: it never
// names a player, a score, or a room secret, and host code reminders
// (60s / 5m) use the same secret-free text as any other nudge.
export const FRIEND_MATCH_GENERIC_COPY = {
  MATCH_REQUEST: { title: "Friend Match", body: "You have a new match request." },
  REQUEST_ACCEPTED: { title: "Friend Match", body: "Your match request was accepted." },
  ROOM_JOINED: { title: "Friend Match", body: "A player joined your room." },
  READY_REMINDER: { title: "Friend Match", body: "Your match is waiting. Open the lobby when ready." },
  IN_GAME_REMINDER: { title: "Friend Match", body: "Your match is still waiting. Open the lobby when ready." },
  RESULT_NEEDS_CONFIRMATION: { title: "Friend Match", body: "A match result needs your confirmation." },
  RESULT_DISPUTED: { title: "Friend Match", body: "A match result was disputed." },
  NEXT_GAME_READY: { title: "Friend Match", body: "The next game is ready." },
  SERIES_COMPLETE: { title: "Friend Match", body: "Your series has finished." },
  FRIEND_REQUEST: { title: "Friend Match", body: "You have a new friend request." },
  FRIEND_ACCEPTED: { title: "Friend Match", body: "Your friend request was accepted." },
};

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

const SECRET_KEY_RE = /(room[_-]?code|room[_-]?password|password|token|secret|auth)/i;

export function isUuid(value) {
  return typeof value === "string" && UUID_RE.test(value);
}

export function assertNoSecretKeys(value, path = "request") {
  if (Array.isArray(value)) {
    value.forEach((entry, index) => assertNoSecretKeys(entry, `${path}[${index}]`));
    return;
  }
  if (value && typeof value === "object") {
    for (const [key, entry] of Object.entries(value)) {
      if (SECRET_KEY_RE.test(key)) {
        throw new TypeError(`secret-bearing key rejected: ${path}.${key}`);
      }
      assertNoSecretKeys(entry, `${path}.${key}`);
    }
  }
}

// Deep links are bare-uuid path segments only (contract section 7). The
// entity id is validated as a UUID and interpolated verbatim; callers
// cannot smuggle a query string, code, or token into a link.
export function friendMatchDeepLink(entityType, entityId) {
  if (!FRIEND_MATCH_ENTITY_TYPES.includes(entityType)) {
    throw new TypeError(`unsupported entity_type: ${entityType}`);
  }
  if (!isUuid(entityId)) throw new TypeError("entity_id must be a uuid");
  const id = entityId.toLowerCase();
  switch (entityType) {
    case "LISTING":
      return `arc://friend-match/listings/${id}`;
    case "REQUEST":
      return `arc://friend-match/requests/${id}`;
    case "SESSION":
      return `arc://friend-match/sessions/${id}`;
    case "FRIEND_REQUEST":
      return `arc://friend-match/friends/${id}`;
  }
}

// Deterministic dedupe_key, byte-for-byte identical to the SQL
// fm_dedupe_key() in 20261223020001_friend_match_0005_limits_safety.sql:
// md5 of "<recipient>|<type>|<entity_type>|<entity_id>|<state_transition>"
// formatted as a UUID with version 4 and a variant bit. Stable for the
// same (recipient, type, entity, state transition); distinct transitions
// (e.g. host_code_reminder_60s vs host_code_reminder_5m) get distinct keys.
export function friendMatchDedupeKey(recipientId, type, entityType, entityId, stateTransition) {
  if (!isUuid(recipientId) || !isUuid(entityId)) throw new TypeError("recipient_id and entity_id must be uuids");
  if (!FRIEND_MATCH_NOTIFICATION_TYPES.includes(type)) throw new TypeError(`unsupported type: ${type}`);
  if (!FRIEND_MATCH_ENTITY_TYPES.includes(entityType)) throw new TypeError(`unsupported entity_type: ${entityType}`);
  if (typeof stateTransition !== "string" || stateTransition.length === 0 || stateTransition.length > 64) {
    throw new TypeError("state_transition must be a non-empty string up to 64 characters");
  }
  const hex = createHash("md5")
    .update(`${recipientId.toLowerCase()}|${type}|${entityType}|${entityId.toLowerCase()}|${stateTransition}`)
    .digest("hex");
  const variant = ["8", "9", "a", "b"].includes(hex[16]) ? hex[16] : "8";
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-4${hex.slice(13, 16)}-${variant}${hex.slice(17, 20)}-${hex.slice(20, 32)}`;
}

// Builds the exact PushData shape (contract section 3): notification_id,
// dedupe_key, type, entity_type, entity_id, deep_link. Title/body come
// from the generic copy table only. Extra caller fields are ignored
// (whitelist), and secret-bearing keys are rejected before any send.
export function buildFriendMatchPushPayload(input) {
  assertNoSecretKeys(input);
  const {
    notification_id: notificationId,
    recipient_id: recipientId,
    type,
    entity_type: entityType,
    entity_id: entityId,
    state_transition: stateTransition,
  } = input ?? {};
  if (!isUuid(notificationId)) throw new TypeError("notification_id must be a uuid");
  const dedupeKey = friendMatchDedupeKey(recipientId, type, entityType, entityId, stateTransition);
  const copy = FRIEND_MATCH_GENERIC_COPY[type];
  return {
    notification_id: notificationId,
    dedupe_key: dedupeKey,
    type,
    entity_type: entityType,
    entity_id: entityId,
    deep_link: friendMatchDeepLink(entityType, entityId),
    title: copy.title,
    body: copy.body,
  };
}

// Foreground suppression: suppress while the recipient is foregrounded
// on the entity. Callers pass the foreground entity id reported by the
// client (or null when backgrounded/killed); the dispatcher records a
// SUPPRESSED_FOREGROUND delivery instead of sending.
export function shouldSuppressForForeground(entityId, foregroundEntityId) {
  return typeof foregroundEntityId === "string" && foregroundEntityId === entityId;
}
