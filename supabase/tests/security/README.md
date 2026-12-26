# Friend Match — Supabase security penetration harness

**Status: authored; schema now landed.** Friend Match migrations 0001-0006
are on `master`, so this harness is runnable on ephemeral/local Postgres
(see the Homepage suite bootstrap notes below; it must only ever run
against a local or non-production database). A dedicated executed run of
this Friend Match harness is still pending, tracked separately from ARC-54.

## What it covers (ARC-38)

`friend_match_penetration.sql` asserts, per contract §1/§3–§6/§10:

- `anon`/`PUBLIC` hold zero `EXECUTE` on every `fm_*` RPC.
- `game_secrets` / `listing_secrets`: zero client table privileges, RLS on.
- Every `fm_*` function is `SECURITY DEFINER` with `search_path = ''`.
- Host/joiner/rival isolation through the real RPC surface: rival gets
  generic `NOT_PARTICIPANT` for session read, code reveal, and code set;
  joiner cannot set/correct the host-owned code.
- `fm_get_game_code`: pre-share → `CODE_NOT_SHARED`; participant reveal
  succeeds; same `p_reveal_attempt_id` replay is idempotent; distinct
  reveal bursts eventually return `RATE_LIMITED`.
- Secret-freedom of `fm_list_rooms` / `fm_get_session` / listing-create
  responses (no `room_code`/`room_password` anywhere in payloads).
- Idempotency: replayed `fm_create_listing` returns the original listing.
- Direct `game_secrets` SELECT denied for both `anon` and `authenticated`.

Stale-JWT/transport failures are intentionally not asserted here — the
contract (§1) keeps PostgREST auth failures unmapped; they are client-side
concerns covered by the Android contract tests.

## Prerequisites

1. ARC-26 + ARC-22 + ARC-19 migrations applied to a **non-production** DB.
2. Three seeded auth users (host `11111111-…`, joiner `2222…`, rival
   `3333…` — see the SQL header) with whatever profile rows the schema
   requires.
3. `psql` access as a role permitted to `SET LOCAL ROLE` (local Supabase
   `postgres` works; hosted projects: run via the SQL editor or a CI
   service role against a preview branch database).

## Run

```bash
psql "$NONPROD_DATABASE_URL" -v ON_ERROR_STOP=1 \
  -f supabase/tests/security/friend_match_penetration.sql
```

Everything runs in one transaction and rolls back; fixtures never persist.
Any violation raises `FMTEST FAIL: …` and aborts with non-zero exit.

## Companion CI-runnable tests

`app/src/test/java/com/arc/app/feature/friendmatch/` pins the same
invariants against the frozen contract text and the live manifest today, so
protections cannot be silently edited away before the schema lands.

## Homepage suite (ARC-54) — `home_security.sql`

Cross-JWT penetration suite for the six `home_*` RPCs (`home_user_summary`,
`home_resume_card`, `home_room_highlights`, `home_featured_tournaments`,
`home_live_now`, `home_recent_activity`). One transaction, fully rolled
back; exits non-zero on any failed invariant (the three strict
both-directions block checks in section 8 are soft-recorded and fail the
suite at the end so one run prints the complete matrix).

Covers: A/B/C/public fixtures with private notifications, chat, tournaments
and matches; every RPC as A, as B, as C, as `anon` (EXECUTE must be denied),
and as `service_role` without a uid; secret-freedom of every payload (no
room codes/passwords, no other user's private rows); caller-direction and
strict both-directions block exclusion; `SECURITY DEFINER` + empty
`search_path` posture; catalog ACL posture (explicit ACL, no PUBLIC/anon
EXECUTE, EXECUTE granted to `authenticated`); function-body scans (no
secret-store reads, no `fm_get_game_code`); and the dev-seed guard
(`app.seed_dev` / production).

### Ephemeral run (never production)

Repo migrations 001-004 exist only as a comment-only catalog snapshot, so
an ephemeral database needs a minimal prior-schema bootstrap first:

1. Create roles `anon`, `authenticated`, `service_role`; stub `auth`
   (`auth.users(id)`, `auth.uid()` reading `request.jwt.claims->>sub`);
   create the prior public tables the migrations reference (`profiles`,
   `blocks`, `conversations`, `messages`, `notifications`, `tournaments`,
   `tournament_participants`, `matches`, `friendly_matches`) plus a minimal
   `storage` stub (`buckets`, `objects`, `foldername(text)`).
2. Apply `supabase/migrations/*.sql` in filename order.
3. Run the suite:

```bash
psql "$EPHEMERAL_DATABASE_URL" -v ON_ERROR_STOP=1 \
  -f supabase/tests/security/home_security.sql
```

Current matrix (ephemeral run, 2026-12-24): 104 assertions executed —
101 hard PASS, 3 soft FAIL. All role/posture/secret-freedom/caller-block
checks pass; the 3 failures are one finding (L1, strict both-directions
block exclusion on `home_room_highlights` / `home_featured_tournaments` /
`home_live_now`) detailed in the ARC-54 PR. The suite stays red until the
home RPCs apply the bidirectional block filter.

---

## Tournaments RPC — cross-JWT checks (ARC-75)

`tournament_rpcs_security.sql` (same house style: `pg_temp.act_as`
JWT simulation, `ON_ERROR_STOP=1`, single rolled-back transaction; run
against a DB with migrations 001–004 applied) asserts, per RPC:

- `cancel_tournament(uuid)` — creator-only: outsider/participant JWTs get
  `not_tournament_creator` and the row stays `open`; anon gets 42501.
- `start_tournament(uuid, jsonb)` — creator-only; anon denied; seating a
  non-participant is rejected (`invalid_bracket: slot_b is not a participant`).
- `report_match_result(uuid, uuid, int, int)` — only the creator or a seated
  slot player may report (`not_allowed_to_report` otherwise); winner must be
  a slot player; scores must be non-negative; anon denied.
- `advance_winner(uuid, int, int, uuid)` — internal helper revoked from
  `anon` **and** `authenticated` (even the tournament creator): 42501.

Fixtures use `session_replication_role = replica` to bypass the
`profiles.id → auth.users.id` FK, so no GoTrue users are needed.
