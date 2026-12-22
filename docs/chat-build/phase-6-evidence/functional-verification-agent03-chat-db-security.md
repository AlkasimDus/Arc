# Functional Verification — Area 03: Chat architecture, database integration, security & RLS

**Audit:** Arc Phase 0–5 functional verification (pre-Phase 6) · **Date:** 2026-12-19
**Baseline:** `arena/7c78580b-first-repo` @ `e0c922044f1d83a460f359ce4769c44eb8ef3d0e` (PR #17 OPEN)
**Assigned area:** Agent 03 (Khalifa) per audit team mapping.

> **Investigator transparency:** Agents 01–06 sessions were not activated for this audit and no
> self-published agent reports existed at audit time. Agent 07 (MD) performed this investigation
> directly as lead auditor. These are MD's own findings, not agent self-evidence.

**Evidence basis:** static inspection of migration/client code at baseline SHA · **executed
DB-side verification** as recorded in `docs/08-db-verification.md` (2026-12-16) and
`docs/11-chat-db-verification.md` (2026-12-18, PASS) · executed app tests = run
[`50588425736`](https://github.com/AlkasimDus/First-repo/actions/runs/50588425736) (275/275).
No live SQL was re-run during this audit (read-only audit; Supabase connector was available but
re-running production-state probes was out of scope and risked touching live data).

## 1. Schema & migrations

| Field | Finding |
|---|---|
| In repo | `supabase/migrations/20261218000001_005_chat_v1.sql` (136 L) — additive D1–D8: voice columns + `messages_body_audio_exclusive` / `messages_audio_duration_check` (1000–60000 ms) CHECKs; `user_a/b_last_read_at`; `profiles.notifications_private` (default true); `enforce_send_rate()` trigger (≤30/60 s); `mark_conversation_read(uuid)`; `chat_inbox()`; private `chat-audio` bucket + `chat_audio_read_member` / `chat_audio_write_self` policies |
| Not in repo | `001_init_schema` (13 tables), `002_rls` (RLS on all 13 + 27 policies + storage), `003_functions` (5 triggers, 7 RPCs, avatars bucket, realtime publication on 6 tables), `004_seed_dev` — **applied live only**, content documented in `docs/07-database.md` / `docs/08` |
| Inspected | full text of migration 005; docs/07 policy table (§136+); docs/08 applied-migrations table |
| **Status** | Chat deltas **VERIFIED in repo**; foundation schema **VERIFIED via recorded live application** (`docs/08` §1) — repo alone cannot re-derive 001–004 (evidence-location gap) |

## 2. RLS & security verification (executed, recorded)

From `docs/08` (all executed against live project `eArena`):
- **Positive P1–P7 PASS:** profile self-update; tournament create/join; send message; mark notification read; direct `UPDATE matches` as non-owner → 0 rows; **friendly lifecycle challenge→accept→agree→completed PASS**; friendly dispute → `disputed` PASS; `start_tournament`/`report_match_result` RPCs PASS; notification routing 8/8 exact.
- **Negative N1–N7 all DENIED:** insert profile for another user → `42501 RLS`; client-insert notification → denied; tamper notification title → permission denied; invalid bracket → rejected; non-creator start → `not_tournament_creator`; **message after block → `blocked_between_users`** (RLS + security-definer trigger dual path); direct client `UPDATE matches` → no-op.
- **Structural:** 0 unsecured public tables · 6 tables in realtime publication · 7 RPCs granted to `authenticated` only (internal helpers revoked) · post-test cleanup verified (0 test rows remain).

From `docs/11` (Phase 2, verdict **PASS**):
- Structure D1–D8 all present (live output recorded) incl. existing triggers preserved (`messages_enforce_rules` block trigger, `messages_touch_conversation`).
- Behaviour Test A: body+audio both set → rejected; neither → rejected; voice-only 5000 ms → accepted; 500 ms → rejected; 31 rapid sends → 30 ok + limit fired.
- Behaviour Test B: member insert ok; 1001-char body rejected; block insert ok; **send after block denied**; `chat_inbox()` excludes blocked; peer SELECT ok; unread counts + preview correct; `mark_conversation_read` zeroes own side only.
- Production state restored post-test (cleanup recorded).

| Field | Finding |
|---|---|
| **Status (DB security)** | **VERIFIED** — executed deny/allow evidence recorded for RLS, blocks, rate limit, inbox privacy, read markers |

## 3. Client-side integration

| Field | Finding |
|---|---|
| Source | `core/data/SupabaseModule.kt` (single client: Auth+Postgrest+Realtime+Storage; `BuildConfig.SUPABASE_URL`/`SUPABASE_ANON_KEY` — **anon key only, publishable by design; comment states service-role never enters process**); `feature/chat/data/SupabaseChatRepository.kt` (363 L: `conversations`/`messages`/`profiles`/`blocks`/`reports` + RPCs `chat_inbox`, `mark_conversation_read`); `RealtimeChatSource.kt` (333 L); `ChatDataModule.kt` (live bindings) |
| Tests | `SupabaseClientCreationTest.kt` (2: client constructs with shipped configuration; ktor engine on classpath), `RealtimeChatSourceTest.kt` (7: topic id, socket/channel state matrix, reconnect matrix, kick cadence, insert-record mapping, incomplete records skipped), `ChatProjectionTest.kt` (4) |
| Actually tested | client construction + realtime state machine + timestamp parsing — **no credentialed request is executed in CI** (workflow contains no secrets by charter §8) |
| Result | PASS |
| Limitations | Live RPC/insert/select round-trip untested in automation; DB-side behaviour covered by docs/08/11 instead |
| **Status (client↔live backend)** | **IMPLEMENTED, NOT FUNCTIONALLY VERIFIED** by automation |

## 4. Backend dependencies & permissions inventory

- Tables: `profiles`, `conversations`, `messages`, `blocks`, `reports`, `notifications`, `tournaments`, `matches`, `friendlies`, … (13 total per docs/07); RPCs: `chat_inbox`, `mark_conversation_read`, `start_tournament`, `report_match_result`, + 3 more (7 client RPCs); triggers: rate limit, block enforcement, touch-conversation, notification fan-out.
- Storage: `chat-audio` (private; member-read via conversation membership, owner-write) — voice upload ready for Phase 6; `avatars` (public read, owner-path write, 5 MB).
- Realtime publication: 6 tables.
- Auth config: email+password, confirmation required, JWT 3600 s, refresh rotation, rate limits (`docs/08` §1).

## 5. Gaps / defects (area 03)

1. **No automated client↔Supabase integration test** exists (and charter forbids secrets in the workflow) — live path relies on recorded SQL verification + future manual/device runs (phase-9 multi-account suite).
2. Foundation migrations 001–004 exist only as live state + docs — not reproducible from the repo alone.
3. No re-execution of DB probes during this audit (read-only scope) — findings cite recorded executed results, not fresh runs.
4. Realtime end-to-end (two clients) never executed; `docs/chat-build/phase-5.md` manual checklist results absent from repo.
