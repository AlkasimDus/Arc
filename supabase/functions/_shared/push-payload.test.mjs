import test from "node:test";
import assert from "node:assert/strict";
import { makeChatPushPayload } from "./push-payload.mjs";
import { PendingTokenUnlinkQueue } from "./token-unlink-queue.mjs";

test("private notification payload contains routing only", () => {
  const payload = makeChatPushPayload({ conversationId: "c-1", messageId: "m-1" });
  assert.deepEqual(payload, { conversation_id: "c-1", message_id: "m-1" });
  assert.equal(JSON.stringify(payload).includes("body"), false);
});

test("opted-in payload text remains generic and never contains message content", () => {
  assert.deepEqual(makeChatPushPayload({ conversationId: "c", messageId: "m", notificationsPrivate: false }), {
    conversation_id: "c", message_id: "m", title: "New message", body: "You have a new message",
  });
});

test("missing routing identifiers fail closed", () => {
  assert.throws(() => makeChatPushPayload({ conversationId: "c" }), TypeError);
});

test("offline token unlink persists, deduplicates and retries for matching owner", async () => {
  let rows = [];
  const queue = new PendingTokenUnlinkQueue({ read: async () => rows, write: async (next) => { rows = next; } });
  await queue.enqueue("u1", "fcm-a");
  await queue.enqueue("u1", "fcm-a");
  await queue.enqueue("u2", "fcm-b");
  assert.equal(rows.length, 2);
  let attempted = [];
  const removed = await queue.flush(async (token) => { attempted.push(token); }, "u1");
  assert.equal(removed, 1);
  assert.deepEqual(attempted, ["fcm-a"]);
  assert.deepEqual(rows, [{ user_id: "u2", token: "fcm-b" }]);
});

test("failed server unlink remains queued", async () => {
  let rows = [{ user_id: "u", token: "fcm" }];
  const queue = new PendingTokenUnlinkQueue({ read: async () => rows, write: async (next) => { rows = next; } });
  assert.equal(await queue.flush(async () => { throw new Error("offline"); }, "u"), 0);
  assert.deepEqual(rows, [{ user_id: "u", token: "fcm" }]);
});
