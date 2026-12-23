import test from "node:test";
import assert from "node:assert/strict";
import {
  FRIEND_MATCH_NOTIFICATION_TYPES,
  buildFriendMatchPushPayload,
  friendMatchDeepLink,
  friendMatchDedupeKey,
  shouldSuppressForForeground,
} from "./friend-match-push-payload.mjs";

const HOST = "11111111-1111-4111-8111-111111111111";
const JOINER = "22222222-2222-4222-8222-222222222222";
const SESSION = "33333333-3333-4333-8333-333333333333";
const NOTIFICATION = "44444444-4444-4444-8444-444444444444";

test("payload contains only the frozen PushData shape plus generic copy", () => {
  const payload = buildFriendMatchPushPayload({
    notification_id: NOTIFICATION,
    recipient_id: JOINER,
    type: "IN_GAME_REMINDER",
    entity_type: "SESSION",
    entity_id: SESSION,
    state_transition: "host_code_reminder_60s",
  });
  assert.deepEqual(Object.keys(payload).sort(), [
    "body", "dedupe_key", "deep_link", "entity_id", "entity_type",
    "notification_id", "title", "type",
  ]);
  assert.equal(payload.deep_link, `arc://friend-match/sessions/${SESSION}`);
  assert.equal(payload.title, "Friend Match");
  assert.equal(payload.body, "Your match is still waiting. Open the lobby when ready.");
  const serialized = JSON.stringify(payload).toLowerCase();
  assert.equal(serialized.includes("room_code"), false);
  assert.equal(serialized.includes("password"), false);
  assert.equal(serialized.includes("01234567"), false);
});

test("dedupe_key is stable per transition and distinct across transitions", () => {
  const key60 = friendMatchDedupeKey(JOINER, "IN_GAME_REMINDER", "SESSION", SESSION, "host_code_reminder_60s");
  const key5m = friendMatchDedupeKey(JOINER, "IN_GAME_REMINDER", "SESSION", SESSION, "host_code_reminder_5m");
  assert.equal(key60, friendMatchDedupeKey(JOINER, "IN_GAME_REMINDER", "SESSION", SESSION, "host_code_reminder_60s"));
  assert.notEqual(key60, key5m);
  // Byte-for-byte vector shared with the SQL fm_dedupe_key() and Kotlin
  // FriendMatchPush.dedupeKey.
  assert.equal(key60, "460a8eb5-1f4e-4305-8e49-59f56e8cfb04");
  assert.equal(key5m, "14dc1770-f91a-4bb4-82a9-cdc396b90b42");
});

test("secret-bearing request keys are rejected before any send", () => {
  assert.throws(() => buildFriendMatchPushPayload({
    notification_id: NOTIFICATION, recipient_id: JOINER, type: "ROOM_JOINED",
    entity_type: "SESSION", entity_id: SESSION, state_transition: "joined",
    room_code: "01234567",
  }), TypeError);
  assert.throws(() => buildFriendMatchPushPayload({
    notification_id: NOTIFICATION, recipient_id: JOINER, type: "ROOM_JOINED",
    entity_type: "SESSION", entity_id: SESSION, state_transition: "joined",
    nested: { password: "hunter2" },
  }), TypeError);
});

test("every frozen notification type has generic, secret-free copy", () => {
  for (const type of FRIEND_MATCH_NOTIFICATION_TYPES) {
    const payload = buildFriendMatchPushPayload({
      notification_id: NOTIFICATION, recipient_id: JOINER, type,
      entity_type: "SESSION", entity_id: SESSION, state_transition: "probe",
    });
    assert.equal(typeof payload.title, "string");
    assert.equal(typeof payload.body, "string");
    assert.equal(JSON.stringify(payload).toLowerCase().includes("password"), false);
  }
});

test("deep links carry bare uuid segments only", () => {
  assert.equal(friendMatchDeepLink("LISTING", HOST), `arc://friend-match/listings/${HOST}`);
  assert.equal(friendMatchDeepLink("REQUEST", HOST), `arc://friend-match/requests/${HOST}`);
  assert.equal(friendMatchDeepLink("FRIEND_REQUEST", HOST), `arc://friend-match/friends/${HOST}`);
  assert.throws(() => friendMatchDeepLink("SESSION", "not-a-uuid?code=01234567"), TypeError);
  assert.throws(() => friendMatchDeepLink("SESSION", `${SESSION}/extra`), TypeError);
});

test("foreground suppression only fires on the same entity", () => {
  assert.equal(shouldSuppressForForeground(SESSION, SESSION), true);
  assert.equal(shouldSuppressForForeground(SESSION, HOST), false);
  assert.equal(shouldSuppressForForeground(SESSION, null), false);
  assert.equal(shouldSuppressForForeground(SESSION, undefined), false);
});
