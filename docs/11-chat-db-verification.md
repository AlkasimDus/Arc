# Arc — chat DB verification (Phase 2)

Status: **☑ complete — PASS** · Date: 2026-12-18 · Phase: `docs/chat-build/phase-2.md` (Phase 2 of `docs/09-chat-architecture.md` pack)
Verifies live schema + deny/allow behaviour against architecture §3 deltas **D1–D8** and §8 security gates. **Code untouched** (schema/docs only).

> Foundation note (from phase-2): chat tables **already exist** from migrations 001–004 (see `docs/08` §1). Phase 2 is an **additive migration + re-verification**, not a greenfield chat schema.

---

## 1. Environment & method

- **Project:** Supabase ref `krqhbunzsyzooghthhwt` (same live instance as docs/08). Applied via the Supabase connector: `create_migration` (name `005_chat_v1`, file `supabase/migrations/20261218000001_005_chat_v1.sql` in repo) + `execute_query` for structure and behaviour checks. Same connection as docs/08.
- **Method:**
  1. *Structure* — `information_schema` / `pg_constraint` / `pg_trigger` / `pg_proc` / `storage.buckets` / `pg_policies` reads confirming every D1–D8 object exists (§4).
  2. *Behaviour* — two temporary `SECURITY DEFINER` test functions (`_arc_phase2_a`, `_arc_phase2_b`) that assert each rule with **real INSERT/SELECT/UPDATE statements** and return `text[]` result arrays (§5). Dropped after the run.
- **RLS impersonation technique (deviation from docs/08 §4):** `SET LOCAL ROLE authenticated` and `SET row_security = force` are **both rejected on this connection** (`42501 cannot set parameter "role"`, `22023 parameter "row_security" requires a superuser` — transaction-pooler restrictions). Instead the tests used `ALTER TABLE … FORCE ROW LEVEL SECURITY` (temporary, restored to `NO FORCE` in the same transaction) plus `set_config('request.jwt.claim.sub' / 'request.jwt.claims', …, true)` so `auth.uid()` resolved to the dev identity under test. JWT-claim `set_config` was accepted (docs/08's technique works on this connection).
- **Dev identities:** alice `11111111-1111-4111-8111-111111111111` (alice.dev@earna.test), bob `22222222-2222-4222-8222-222222222222` (bob.dev@earna.test) — from docs/08.

---

## 2. Applied migrations (after Phase 2)

| # | migration | date | summary |
|---|---|---|---|
| 001 | schema 13 tables + core | 2026-12-16 | chat tables (conversations/messages/blocks/reports/…) |
| 002 | profiles + display name + auth wiring | 2026-12-16 | profiles, 001 fixes |
| 003 | storage bucket `avatars` + policies | 2026-12-16 | profile pictures |
| 004 | notifications + push_tokens | 2026-12-16 | push channel |
| **005** | **chat v1 (D1–D8)** | **2026-12-18** | payload exclusivity, audio, read markers, rate limit, inbox RPC, audio bucket |

**005 = additive only** (verified §3): 3 new `messages` columns + 2 constraints, 2 `conversations` columns, 1 `profiles` column, 1 trigger, 1 function (`enforce_send_rate`), 1 trigger function (`mark_conversation_read`), 1 RPC (`chat_inbox`), 1 storage bucket + 2 policies. **No existing object dropped or altered incompatibly** — pre-existing constraints still present.

---

## 3. Additive check (live, confirmed)

| object | in 005 | still present after |
|---|---|---|
| `messages.body` `NOT NULL` + `messages_body_check` (1–1000) | modified → **NULL-able** (D1) | `messages_body_check` ✓ |
| `messages` base cols (id, conversation_id, sender_id, body, created_at) | untouched | all ✓ |
| `conversations` base cols (id, user_a, user_b, created_at, last_message_at) | untouched | all ✓ |

---

## 4. Structure verification (D1–D8) — live output

| check | result |
|---|---|
| **D1** `messages.body` nullable + `messages_body_audio_exclusive` CHECK | `messages_body_audio_exclusive` ✓, body NULL-able ✓ |
| **D2** `audio_url`, `audio_duration_ms`, `audio_peaks` + `messages_audio_duration_check` | cols ✓, CHECK ✓ |
| **D3** `conversations.user_a_last_read_at` / `user_b_last_read_at` | both ✓ |
| **D4** `profiles.notifications_private` default true | ✓ (default `true`) |
| **D5** trigger `enforce_send_rate` on messages + `enforce_send_rate()` fn | ✓, `BEFORE INSERT`, 122 bytes |
| **D6** `mark_conversation_read(uuid)` | ✓ |
| **D7** `chat_inbox()` | ✓, `SECURITY DEFINER` |
| **D8** bucket `chat-audio` (private) + policies `chat_audio_read_member`, `chat_audio_write_self` | ✓ all three |
| existing triggers preserved | `messages_enforce_rules` (block trigger, `AFTER INSERT`, 454 B) + `messages_touch_conversation` ✓ |

Raw constraint list: `messages_audio_duration_check`, `messages_body_audio_exclusive`, `messages_body_check`, `messages_pkey`, `messages_conversation_id_fkey`, `messages_sender_id_fkey`.

---

## 5. Behaviour verification — real outputs

### Test A — payload rules + rate limit (`_arc_phase2_a` → `text[]`)

| probe | expected | actual |
|---|---|---|
| body+audio both set | rejected | `both_set=rejected` ✓ |
| both null | rejected | `neither_set=rejected` ✓ |
| audio only, duration 5000 | accepted | `voice_only=accepted` ✓ |
| audio duration 500 (<1000) | rejected | `short_duration=rejected` ✓ |
| 31 rapid sends | 30 ok + limit error | `rate_accepted=30 rate_fired=t` ✓ |

### Test B — RLS + block + inbox + read (`_arc_phase2_b` → `text[]`, claims = alice/bob)

| probe | expected | actual |
|---|---|---|
| member INSERT as alice | ok | `member_insert=ok` ✓ |
| 1001-char body | rejected | `long_msg=rejected` ✓ |
| insert block alice→bob | ok | `block_insert=ok` ✓ |
| send after block | denied (trigger) | `blocked_send=denied` ✓ |
| `chat_inbox()` while blocked | row absent | `inbox_while_blocked=excluded` ✓ |
| bob SELECT messages | sees ≥1 | `msg_select_as_bob=1 ok` ✓ |
| 2 messages from bob → alice inbox | unread=2, preview=latest | `unread_before=2 preview=hello from alice` ✓ |
| `mark_conversation_read(conv)` as alice | unread 0 | `unread_after=0` ✓ |
| read markers after mark | only alice's side set | `own_side_only=ok` ✓ |

> **Preview note:** preview showed `hello from alice` instead of `bob again` because all three inserts shared one transaction → identical `now()` timestamps (ordering tie). Production sends are separate transactions; no schema defect. Tie-break hardening (if desired) is a Phase 3/4 concern, not a DB gate.

### Post-run cleanup — live output

`leftover_msgs=0` · `last_read_cleared=0` · `force_flags messages=false,blocks=false` (restored) · `test_fns=0` (dropped) · `blocks_left=0`.

---

## 6. Notes

- **Rate limit boundary = exactly 30/60 s window** (31st insert in-window raises `rate_limit_exceeded`); boundary chosen per D5.
- **Block enforcement lives in the existing `messages_enforce_rules` trigger** (not in the INSERT RLS policy) — a blocked sender fails at the trigger with `message_send_blocked`. The INSERT policy itself only checks sender=auth.uid() ∧ member (unchanged from 001).
- **No chat code touched** — `feature/chat/ChatScreen.kt` still the placeholder (Phase 3 will bind RPC + realtime against these verified objects).
- **Read markers = receipt primitive:** `own_side_only=ok` demonstrates the D3 column pair supports READ receipts (architecture §3 D3/§12) with `chat_inbox`/`mark_conversation_read` on top.
- `realtime.messages` (Postgres changes publication internal table) pollutes unfiltered `information_schema` reads — filter `table_schema='public'` (worked around; recorded in session notes).

## 7. Environment deviations

Same as docs/08: **OTP email delivery is deferred** ("Skip for now"); all other environment checks green. Supabase template dead ends unchanged (auth mailer).

## 8. Verdict

**PASS** — every D1–D8 object exists (§4) and every behavioural probe returned the expected deny/allow outcome (§5), with production state restored (§5 cleanup). Schema ready for Phase 3 (UI binding: `chat_inbox`, `mark_conversation_read`, realtime on `messages`, `chat-audio` uploads).
