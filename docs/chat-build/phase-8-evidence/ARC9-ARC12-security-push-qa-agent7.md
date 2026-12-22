# ARC-9 / ARC-12 — security penetration & push routing QA (Agent 7)

Branch: `arena/4e5e1f03-first-repo` · Synced with `origin/master` (`af4ec16`) via
merge `7f691ac` — histories are unrelated on GitHub (master rewritten as a
single root commit), so the merge used `--allow-unrelated-histories -X theirs`:
shared files now match master byte-for-byte; branch-added ARC files are kept.
Diff vs master is now additive-only (clean PR #18).

Test placement note: the suites live under `app/src/test/java/com/arc/app/security/`
and `.../e2e/` (not top-level `tests/`) because Gradle only executes the
`app/src/test` source set — top-level `tests/` files would never run in CI.

## ARC-9 — adversarial RLS/RPC/storage penetration suite

`ChatSecurityPenetrationTest` (static contract over in-repo migration 005) +
`ChatSenderSpoofingTest` (client-side, Robolectric/fakes). 14 tests:

- Every SECURITY DEFINER function (3) pins `SET search_path = public`.
- `enforce_send_rate`: REVOKE FROM PUBLIC, never granted to a login role,
  BEFORE INSERT trigger, 30/60s raise.
- `mark_conversation_read`: only `p_conversation uuid` param (no spoofable
  user id), membership via `auth.uid()`, `not_a_member` fail-closed raise,
  advances only caller's own side.
- `chat_inbox`: `me := auth.uid()`, rows restricted to caller membership,
  preview/unread probes scoped to caller's conversations, blocks excluded.
- RPC grants: REVOKE FROM PUBLIC + GRANT TO authenticated only; no anon grant
  in migration intent.
- `chat-audio` bucket `public=false`; exactly 2 storage policies (member-read
  via `foldername(name)[1]`, owner-write `owner = auth.uid()`); no UPDATE/
  DELETE policies; no `USING (true)` anywhere.
- Payload exclusivity + duration constraints present.
- (Removed this session: the branch-local ARC-4/5 draft migration and audit
  doc were dropped from this branch — PR #22 is the canonical carrier for
  ARC-4/ARC-5. This suite now pins only the applied migration 005 contract.)
- Voice key validator: canonical `conversationId/messageId.m4a` accepted;
  traversal/shape attacks (`../`, extra segments, empty segments, wrong
  suffix) rejected.
- Client spoofing: text + voice senderId stamped from session (never peer);
  signed-out and traversal-crafted voice drafts refused before any
  upload/insert; storage key scoped as `c-spoof/msg-1.m4a`.

**Not done (PARTIAL):** live rival-token API/SQL denial runs (401/403/empty
proof). Blocked: no authorized non-prod environment or test users; the
Supabase connector authenticates as postgres and cannot impersonate
anon/authenticated roles. Table RLS policies live in migrations 001–004
(not in repo; catalog-audited read-only under ARC-4). Residual risk carried
from ARC-4/ARC-5: live ACL drift (anon EXECUTE) vs 005 file intent — runtime
re-verification after applying the draft hardening is still required.

## ARC-12 — push dedup & deep-link routing matrix

`PushRoutingMatrixTest`, 9 tests. **Finding: the push stack is planned but
not implemented** — no FCM dependency/service, no `notification/` package,
no deep-link intent-filter, `MainActivity` ignores intent data (plan: docs/02,
docs/06, docs/07 `send-push`, docs/09 item 7). Real-device
foreground/background/killed ACs are blocked on implementation.

Pinned contract for the future implementation:
- Thread route pattern `chat/{conversationId}` uses exactly the ViewModel's
  `ARG_CONVERSATION_ID`; builder round-trips a bare uuid.
- Degenerate/injection ids characterized (blank → guard required; `/`, `?`,
  spaces → payload must be sanitized/rejected by the notification layer).
- Dedup foundation via `mergeMessages` (union by client uuid): repeated
  foreground delivery, background catch-up refetch, double-tap reopen, and
  FAILED-over-SENT resurrection cases all render each message exactly once
  in canonical order.
- Tripwire test fails if FCM/deep-link manifest entries appear, forcing this
  matrix to be extended with true device-state cases when push lands.

## Verification

Phase 6 head build & test gate (checks out the triggering branch head) run
51079477850 @ `ee286c00a91e27109abf0af031c5fe020c17de2b` — annotations:
files=65 total=434 passed=434 failed=0 errors=0 skipped=0 (compile=0 test=0).
This includes all 23 ARC-9/ARC-12 tests plus the earlier ARC-2/ARC-6 chaos
tests, adapted to the merged-master ViewModel (voice-stack constructor
collaborators, persisted draft journal requirement in transmitVoice,
canonical-UUID voice key segments, VoiceSendFailureReason vocabulary,
voiceSendStates under uiState).

CI correctness note: the "Arc App Build Gate" workflow always checks out the
pinned commit `6df1452f...` regardless of dispatch ref — it does NOT test
branch heads. Earlier dispatches in this session therefore verified only
that pinned tree. All branch-head verification above uses the head gate.

No production database changes; no live device runs performed.
