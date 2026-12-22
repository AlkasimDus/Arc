// Offline-safe queue contract. The platform adapter must persist this queue
// locally (never in a URL); flush is called after connectivity/auth returns.
export class PendingTokenUnlinkQueue {
  constructor(storage) { this.storage = storage; }
  async enqueue(userId, token) {
    if (!userId || !token) throw new TypeError("user and token required");
    const entries = await this.storage.read();
    if (!entries.some((e) => e.user_id === userId && e.token === token)) {
      entries.push({ user_id: userId, token });
      await this.storage.write(entries);
    }
  }
  async flush(deleteOwnedToken, currentUserId) {
    const entries = await this.storage.read();
    const remaining = [];
    for (const entry of entries) {
      // RLS permits unlink only in the corresponding owner's authenticated session.
      if (entry.user_id !== currentUserId) { remaining.push(entry); continue; }
      try { await deleteOwnedToken(entry.token); }
      catch { remaining.push(entry); }
    }
    await this.storage.write(remaining);
    return entries.length - remaining.length;
  }
}
