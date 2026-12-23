# Friend Match — Supabase security penetration harness

**Status: authored, NOT executed.** No Friend Match schema exists in this
repository yet (contract freeze only — `docs/contracts/friend-match.md`).
This harness becomes runnable once ARC-26 (core schema), ARC-22 (RLS/grants
& secret lockdown) and ARC-19 (RPC layer) land, and must only ever run
against a local or non-production database.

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
