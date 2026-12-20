# Stage 7 — Database & Backend Plan

**App:** eArena — backend: Supabase project `eArena` (`krqhbunzsyzooghthhwt`, Postgres 17, eu-west-1)
**Version:** Draft 0.1 — for Product Owner approval (schema not yet applied to the database)
**Date:** 2026-12-16
**Covers:** PRD FR-AC/TO/FR/CH/X · Architecture §5–8

---

## 1. Entity Relationship Overview

```
auth.users ─1:1─ profiles ──< tournament_participants >── tournaments ──< matches
                     │                                          │
                     ├──< friendly_requests ─1:1─ friendly_matches ──< friendly_reports
                     ├──< conversations ──< messages
                     ├──< blocks / reports / push_tokens
                     └──< notifications (server-generated)
```

**Conventions:** `uuid` PKs (`gen_random_uuid()`), `timestamptz` timestamps, `created_at` default `now()`, `updated_at` via trigger, **every user FK → `profiles(id) ON DELETE CASCADE`** (chain reaches `auth.users` → true account deletion, PRD FR-AC-04).

## 2. Tables

### 2.1 `profiles` (FR-AC-02/03)

| Column | Type | Rules |
|--------|------|-------|
| `id` | uuid PK | = `auth.users.id`, ON DELETE CASCADE |
| `username` | text | NOT NULL, 3–20 `[a-z0-9_]`, unique via index on `lower(username)` |
| `display_name` | text | NOT NULL, 1–40 chars |
| `avatar_url` | text | nullable |
| `bio` | text | ≤ 300 chars |
| `platform` | text | CHECK IN (`mobile`,`console`,`pc`) |
| `region` | text | nullable, ≤ 60 |
| `created_at` / `updated_at` | timestamptz | |

### 2.2 `tournaments` (FR-TO-01/06)

| Column | Type | Rules |
|--------|------|-------|
| `id` | uuid PK | |
| `creator_id` | uuid FK profiles | NOT NULL |
| `name` | text | 1–60 |
| `description` | text | ≤ 1000 |
| `format` | text | CHECK = `single_elimination` (only V1 value) |
| `max_participants` | int | CHECK 2–64 |
| `starts_at` | timestamptz | must be future at creation (validated app+RPC) |
| `rules_text` | text | ≤ 2000 |
| `status` | text | CHECK IN (`open`,`started`,`finished`,`cancelled`) default `open` |
| `created_at` / `updated_at` | timestamptz | |

### 2.3 `tournament_participants` (FR-TO-02)

| Column | Type | Rules |
|--------|------|-------|
| `tournament_id` | uuid FK | composite PK with `user_id` |
| `user_id` | uuid FK profiles | |
| `joined_at` | timestamptz | default now() — **seed = rank by `joined_at`** (approved join-order seeding) |

### 2.4 `matches` — bracket (FR-TO-03/04)

| Column | Type | Rules |
|--------|------|-------|
| `id` | uuid PK | |
| `tournament_id` | uuid FK | |
| `round` | int | ≥ 0 (0 = round of 16-style first round) |
| `position` | int | ≥ 0; UNIQUE (`tournament_id`,`round`,`position`) |
| `slot_a` / `slot_b` | uuid NULL FK profiles | NULL = TBD (later rounds) or bye |
| `winner_id` | uuid NULL FK profiles | |
| `score_a` / `score_b` | int NULL | ≥ 0 |
| `reported_by` | uuid FK profiles | who reported winning result |
| `status` | text | CHECK IN (`pending`,`ready`,`completed`) default `pending` |
| `completed_at` | timestamptz | |

- **Bye:** `ready` match with one NULL slot → winner auto-set to the present participant (no row written by client — done inside `start_tournament`/`report_match_result` RPCs).
- **No direct client writes** — see §3 RPCs.

### 2.5 `friendly_requests` (FR-FR-01/02/05)

| Column | Type | Rules |
|--------|------|-------|
| `id` | uuid PK | |
| `requester_id` | uuid FK profiles | |
| `target_user_id` | uuid NULL FK profiles | NULL = open board · set = direct challenge (FR-FR-05) |
| `title` | text | 1–80 |
| `platform` | text | CHECK IN (`mobile`,`console`,`pc`) |
| `region` | text | ≤ 60 |
| `scheduled_for` | timestamptz NULL | NULL = "Now" |
| `note` | text | ≤ 200 |
| `status` | text | CHECK IN (`open`,`accepted`,`declined`,`cancelled`) default `open` |
| `created_at` | timestamptz | |

### 2.6 `friendly_matches` + `friendly_reports` (FR-FR-03/04)

`friendly_matches`: `id` PK · `request_id` UNIQUE FK · `requester_id` · `opponent_id` · `status` CHECK IN (`scheduled`,`completed`,`disputed`,`cancelled`) · `result` NULL CHECK IN (`requester_wins`,`opponent_wins`,`draw`) · timestamps.

`friendly_reports`: `match_id` FK · `reporter_id` FK · `reported_result` CHECK IN (`requester_wins`,`opponent_wins`,`draw`) · PK (`match_id`,`reporter_id`) — **both-report model**: agreement → `completed` + `result`; mismatch → `disputed` (resolved inside RPC, PRD default §9.5).

### 2.7 `conversations` + `messages` (FR-CH-01..03)

`conversations`: `id` PK · `user_a` / `user_b` FK profiles · **CHECK `user_a < user_b`** (canonical order prevents duplicate pairs) · UNIQUE (`user_a`,`user_b`) · `last_message_at` timestamptz.

`messages`: `id` PK · `conversation_id` FK · `sender_id` FK profiles · `body` text CHECK 1–1000 chars · `created_at` timestamptz · index (`conversation_id`,`created_at`). No client UPDATE/DELETE (V1: no edits/deletes).

### 2.8 Safety tables (FR-CH-04/05)

`blocks`: `blocker_id` · `blocked_id` · PK (both) · CHECK different · timestamps.
`reports`: `id` · `reporter_id` · `reported_id` · `reason` CHECK IN (`spam`,`harassment`,`cheating`,`other`) · `note` ≤ 500 · `context_type` CHECK IN (`message`,`user`,`tournament`) · `context_id` uuid NULL · `status` CHECK IN (`open`,`reviewed`,`actioned`) default `open` · `created_at`. *(V1: client inserts only; review queue read via service role / dashboard.)*

### 2.9 Notifications & push (FR-X-01/02)

`notifications`: `id` · `user_id` FK · `type` CHECK IN (`friendly_invite`,`friendly_response`,`tournament_started`,`match_ready`,`result_recorded`,`tournament_cancelled`) · `title` · `body` ≤ 200 · `data` jsonb · `read_at` timestamptz NULL · `created_at`. **Client never inserts** (server-side RPC/webhook only).

`push_tokens`: `user_id` FK · `token` text · `platform` = `android` · UNIQUE (`user_id`,`token`) · `created_at`. *(New messages: push sent by Edge Function on `messages` insert; no `notifications` row — avoids inbox spam, documented product choice.)*

## 3. Server-Side Logic (RPCs — the security boundary)

| RPC | Caller | Validates / does |
|-----|--------|------------------|
| `start_tournament(p_t_id)` | creator only | status `open` → `started`; seeds = join order; builds full bracket (structure **generated by the app's Kotlin Bracket Engine**, submitted atomically — see `submit_bracket` below); handles byes; notifies participants |
| `submit_bracket(p_t_id, p_matches jsonb)` | creator only, within `start_tournament` flow | **structural validation in SQL** (rounds complete, positions unique, slots ⊆ participants, exact count for bracket size) → bulk INSERT. Kotlin engine = single source of truth for *shape*; SQL = authority on *legality* (defense in depth) |
| `report_match_result(p_match_id, p_winner_id, p_score_a, p_score_b)` | participant of that match | match `ready`, caller ∈ slots, winner ∈ slots, no double-report → update + **auto-advance winner to next slot** (position math in SQL) → notify; final match → tournament `finished` |
| `cancel_tournament(p_t_id)` | creator, only while `open` | → `cancelled`, notify participants |
| `accept_friendly_request(p_req_id)` | `target_user_id` only | status `open`, not self-accept → create `friendly_matches`, status `accepted`, notify requester |
| `decline_friendly_request` / `cancel_friendly_request` | target / requester | status transitions with ownership checks |
| `report_friendly_result(p_match_id, p_result)` | match participant | insert report; both present → agree: `completed` + result, notify both · mismatch: `disputed`, notify both |

**Why RPCs instead of client writes:** single auditable place for every state transition; clients get `SELECT`-only on sensitive tables; rules testable directly via SQL (Stage 9).

## 4. Row-Level Security Matrix (enabled on ALL tables)

| Table | SELECT | INSERT | UPDATE | DELETE |
|-------|--------|--------|--------|--------|
| `profiles` | any authenticated | self (`id = auth.uid()`) | self | — (cascade only) |
| `tournaments` | any authenticated | — (app creates via insert policy: `creator_id = auth.uid()` + status `open`) | **RPC only** (direct UPDATE denied) | creator while `open` |
| `tournament_participants` | any authenticated | self + tournament `open` + not already in | — | self, while tournament `open` |
| `matches` | any authenticated | **denied** (RPC only) | **denied** (RPC only) | denied |
| `friendly_requests` | `open` board (non-targeted) **OR** targeted-at-me **OR** mine | self | cancel/decline: owner/target, status still `open` (accept via RPC) | — |
| `friendly_matches` | participants | **denied** (RPC only) | **denied** (RPC only) | denied |
| `friendly_reports` | participants | **denied** (RPC only) | denied | denied |
| `conversations` | participants (`user_a = me OR user_b = me`) | self as `user_a` or `user_b` (canonical order enforced) | participants (update `last_message_at` via trigger — trigger runs as owner, no client UPDATE needed) | — |
| `messages` | conversation participants | sender = me **AND** in conversation **AND** NOT blocked (either direction, subquery) **AND** length 1–1000 | denied | denied |
| `blocks` | own rows | self as `blocker_id` | — | own rows (unblock) |
| `reports` | own rows | self as `reporter_id` | denied | — |
| `notifications` | own rows | **denied** (server only) | own (`read_at` only) | — |
| `push_tokens` | own rows | self | self | own |

> Public-but-authenticated reads (tournaments, open board, profiles) are intentional: the app is a community hub — everything visible to signed-in players, writes locked down. Private data (email, reports, notifications) never leaves its owner.

## 5. Triggers & Functions (data integrity)

| Trigger | Purpose |
|---------|---------|
| `set_updated_at` | auto-touch `updated_at` (profiles, tournaments) |
| `touch_conversation` | on `messages` INSERT → set `conversations.last_message_at` |
| `enforce_block_on_message` | belt-and-braces block check inside INSERT (mirrors RLS) |
| `check_starts_at_future` | BEFORE INSERT on tournaments (app validates too — client+server) |

## 6. Indexes

`messages (conversation_id, created_at)` · `tournaments (status, starts_at)` · `friendly_requests (created_at) WHERE status='open'` · `notifications (user_id, created_at DESC) WHERE read_at IS NULL` · `matches (tournament_id, round)` · `reports (status)` · `lower(username)` unique.

## 7. Realtime Channels (architecture §5)

Tables added to `supabase_realtime` publication: **`messages`, `matches`, `friendly_requests`, `friendly_matches`, `tournament_participants`, `notifications`** — realtime enforces RLS per subscriber (clients only receive rows they may SELECT).

## 8. Storage

Bucket **`avatars`**: public read · authenticated write · owner path `{user_id}/…` · max 5 MB · mime `image/*` (png/jpg/webp) · no overwrite of others (policy on first path segment = `auth.uid()`).

## 9. Auth Configuration

Email + password, **email confirmation ON** with 6-digit code template (matches SCR-05 OTP UI) · JWT expiry 3600 s · refresh rotation ON · signup allowed · phone auth OFF.

## 10. Edge Functions (V1)

| Function | Trigger | Duty |
|----------|---------|------|
| `send-push` | DB webhook on `notifications` INSERT (+ `messages` INSERT) | Maps payload → FCM HTTP v1 using Firebase service-account secret (stored in Supabase secrets). Degrades gracefully: if secret absent → silent no-op (in-app notifications still work). |
| `delete-account` | client call (authenticated) | Service-role: deletes `auth.users` row → full cascade; audit log line. |

## 11. Data Lifecycle

- **Account deletion:** PRD FR-AC-04 → `delete-account` → cascades everything (profiles chain). Backups: Supabase free-plan PITR not included — documented limitation; V1 data is low-criticality (no payments).
- **Retention:** `reports` kept for moderation history; `notifications` pruned client-side after read > 30 days (V1.1 cron if needed).

## 12. Migration Plan (applies at Stage 8)

| Migration | Content |
|-----------|---------|
| `001_init_schema` | extensions (`uuid-ossp`/pgcrypto as needed), all tables, checks, FKs, indexes |
| `002_rls` | enable RLS + full policy set (§4) |
| `003_functions` | RPCs + triggers (§3, §5) + realtime publication + storage bucket |
| `004_seed_dev` | *(dev only)* disposable test data — never production |

**Verification at Stage 8:** after applying, automated SQL test pass — including **negative RLS tests** (user A reading/writing user B rows must FAIL) — before any app code depends on this schema.
