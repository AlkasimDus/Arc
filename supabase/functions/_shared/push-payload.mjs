// Keep push payload content private by construction. Do not add message bodies,
// media URLs, or peer identity here: payloads are visible on lock screens.
export function makeChatPushPayload({ conversationId, messageId, notificationsPrivate = true }) {
  if (!conversationId || !messageId) throw new TypeError("routing identifiers required");
  const payload = { conversation_id: conversationId, message_id: messageId };
  if (!notificationsPrivate) {
    payload.title = "New message";
    payload.body = "You have a new message";
  }
  return payload;
}

// A logout can always make local state unusable immediately, even offline.
// The caller persists this record and retries server-side removal when online.
export function makeTokenUnlinkRecord(userId, token) {
  if (!userId || !token) throw new TypeError("user and token required");
  return { user_id: userId, token, pending: true };
}
