# Friend Match v0.2 — implementation contract

**Status:** Wave 1 freeze for Agents 2–5
**Contract version:** `1`
**Product scope:** Android 1v1 eFootball Friend Matches; co-op is excluded.

## Source and freeze notes

The task named `feature-design-v0.2.md` and `docs/MULTI_AGENT_PLAYBOOK.md`, but neither file exists in the checked-out branch nor in `origin/master` (checked at `c83da9e9d8bfae0180401579a729d5cfce00ccbd`); no exact-title source was found in connected Drive or the Friend Match Linear project documents. The frozen inputs available here are the approved Friend Match Linear project/issue breakdown and the explicit Wave 1 brief. To avoid silently blocking Agents 2–5, the decisions below are the normative v0.2 contract. The v0.2 design file, if supplied later and different, must be reconciled by the tech lead before changing this contract or generated schema.

The Kotlin/Jetpack Compose + Supabase (`supabase-kt`) stack remains provisional pending Open Question 5. This contract does not add Firebase, select a remote-config vendor, automate/read eFootball, or request Konami credentials.

### Frozen Android and Supabase file boundaries

The repository roots are `app/src/main/java/com/arc/app/` and `app/src/test/java/com/arc/app/`, alongside `supabase/migrations/` and `supabase/functions/`. Do not introduce an `apps/android/` tree. The Friend Match feature uses this package-by-feature layout:

- `app/src/main/java/com/arc/app/feature/friendmatch/domain/`: pure Kotlin domain DTOs, validation, series rules, and state decisions; no Android or Supabase SDK imports.
- `app/src/main/java/com/arc/app/feature/friendmatch/data/`: RPC/realtime wire DTOs, serializers, repository interfaces/implementations, and domain mapping; no UI state authority.
- `app/src/main/java/com/arc/app/feature/friendmatch/ui/`: Compose screens, reusable UI components, and route-level ViewModels.
- `app/src/main/java/com/arc/app/feature/friendmatch/overlay/`: overlay permission/onboarding and bubble/panel UI adapters; it follows §8 and never becomes server authority.
- `app/src/main/java/com/arc/app/feature/friendmatch/service/`: foreground-service lifecycle, active-session notification handling, and the explicit user-initiated eFootball package launch. Push/realtime events must not start the service or launch the game.
- `app/src/main/java/com/arc/app/feature/friendmatch/navigation/`: feature route constants/arguments; register them in the existing `app/src/main/java/com/arc/app/navigation/ArcAppShell.kt` and apply the guards in §7.
- `app/src/main/java/com/arc/app/core/config/FriendMatchRemoteConfigKeys.kt` and `app/src/main/res/raw/friend_match_remote_config_defaults.json`: provider-neutral config keys and safe defaults.

Tests mirror the feature packages under `app/src/test/java/com/arc/app/feature/friendmatch/`: `domain/` for rules/state, `data/` for DTO/repository contracts, `ui/` for Compose behavior, `overlay/` for permission/privacy behavior, `service/` for lifecycle/launch behavior, and `navigation/` for route/membership guards. Keep these JVM/Robolectric tests in the existing `:app` module; do not create a parallel Android root or module for Friend Match.

- `supabase/migrations/<14-digit-timestamp>_friend_match_<slice>.sql`: ordered schema, constraints, indexes, RLS/grants, transactional RPCs, and expiry changes. Keep schema/RPC/security slices in timestamp order; never add service credentials or secrets.
- `supabase/functions/friend-match-notifications/index.ts`: server-only notification dispatcher when the approved push implementation uses Supabase Edge Functions. Provider keys belong in Supabase secrets, never in the repo or APK.
- `supabase/tests/friend_match_rls.sql`, `supabase/tests/friend_match_rpc.sql`, `supabase/tests/friend_match_concurrency.sql`, and `supabase/tests/friend_match_expiry.sql`: cross-user access/secret tests, RPC contract tests, concurrency tests, and expiry/timeout tests.

These paths are frozen for the implementation waves. This Wave 1 change establishes contract/config/CI boundaries; it does not add Friend Match tables, RPC implementations, Edge Functions, or feature screens. The Kotlin/Compose + Supabase stack itself remains provisional pending Open Question 5.

## 1. Wire conventions and authorization

- RPC names and JSON fields use `snake_case`; enum literals are uppercase ASCII.
- Identifiers are UUIDs. Timestamps are RFC 3339 UTC (`timestamptz` in Postgres). Scores are integers in `[0, 99]`.
- Every RPC returns `jsonb` using the same envelope:

```json
{"ok":true,"data":{}}
{"ok":false,"error":{"code":"ROOM_FULL","message":"This room is full.","retryable":false,"retry_after_seconds":null}}
```

`message` is safe, user-displayable copy; never include SQL, secret values, block state, or internal identifiers. `retry_after_seconds` is present only for `RATE_LIMITED`. PostgREST/authentication failures remain transport/auth failures and are not re-mapped to a made-up Friend Match code.

- Every mutation takes a caller-generated `p_idempotency_key uuid`, except `fm_get_game_code`, which takes `p_reveal_attempt_id uuid`. The server scopes idempotency to `(auth.uid(), RPC name, key)` and stores the original result. Replaying the same key is safe; a new key is a new attempt and is subject to rate limits.
- All mutating RPCs are `SECURITY DEFINER`, use `SET search_path = ''`, fully qualify objects, and authorize with `auth.uid()`. Revoke execution from `PUBLIC` and `anon`; grant only intended client functions to `authenticated`. Moderator-only resolution is not callable by ordinary authenticated clients.
- App clients do not write tables directly. Enable RLS on all exposed tables. Secret tables have no client policies and no client table grants. Session reads and realtime subscriptions require current participant membership.
- Server state is authoritative. Client optimistic state is reconciled with the RPC response/realtime snapshot; client timestamps never decide expiry or game outcome.

## 2. Frozen enum values

These values are exact and case-sensitive on the wire.

| Type | Values | Meaning |
|---|---|---|
| `Platform` | `EFOOTBALL_ANDROID` | The only supported Friend Match game platform in v0.2. |
| `SeriesFormat` | `SINGLE`, `BO3`, `BO5` | One, best-of-three, or best-of-five series. |
| `TeamType` | `DREAM_TEAM`, `AUTHENTIC_TEAM` | eFootball team mode. |
| `ListingStatus` | `OPEN`, `CLAIMED`, `CLOSED`, `EXPIRED` | A listing is claimable only while `OPEN`. |
| `RequestStatus` | `OPEN`, `ACCEPTED`, `CANCELED`, `EXPIRED` | Accept is an atomic, single-winner transition. |
| `SessionStatus` | `READY_CHECK`, `CODE_EXCHANGE`, `IN_GAME`, `RESULT_PENDING`, `DISPUTED`, `NEXT_GAME_READY`, `COMPLETED`, `CANCELED`, `EXPIRED` | Server-owned session state. |
| `GameAttemptStatus` | `READY`, `IN_PROGRESS`, `RESULT_PENDING`, `DISPUTED`, `CONFIRMED`, `VOID` | Status of one attempt within a logical game slot. |
| `GameResult` | `WIN`, `LOSS`, `DRAW` | Result from the caller’s perspective; history is caller-relative. |
| `SeriesResult` | `WIN`, `LOSS`, `DRAW` | Result from the caller’s perspective; nullable for unfinished/canceled sessions. |
| `ParticipantRole` | `HOST`, `JOINER` | Fixed for the life of a session. The request owner is host for request-created sessions. |
| `JoinMethod` | `OVERLAY`, `MANUAL` | Overlay assistance or the in-app fallback. |
| `FriendRequestStatus` | `PENDING`, `ACCEPTED`, `DECLINED`, `CANCELED` | Friend lifecycle. |
| `ReportCategory` | `FAKE_CODE`, `FAKE_RESULT`, `HARASSMENT`, `SPAM`, `OTHER` | Moderation queue category. |
| `PushPlatform` | `ANDROID` | Device platform for push-token registration in this Android-only MVP. |
| `PushEntityType` | `LISTING`, `REQUEST`, `SESSION`, `FRIEND_REQUEST` | `PushData.entity_type` discriminator. |
| `DisputeResolution` | `ACCEPT_PROPOSED_RESULT`, `SET_FINAL_SCORE`, `VOID_ATTEMPT` | Moderator/service-only `p_resolution` values; score parameters are used only for `SET_FINAL_SCORE`. |
| `NotificationType` | `MATCH_REQUEST`, `REQUEST_ACCEPTED`, `ROOM_JOINED`, `READY_REMINDER`, `IN_GAME_REMINDER`, `RESULT_NEEDS_CONFIRMATION`, `RESULT_DISPUTED`, `NEXT_GAME_READY`, `SERIES_COMPLETE`, `FRIEND_REQUEST`, `FRIEND_ACCEPTED` | Push/in-app event discriminator. |
| `OverlaySurface` | `HIDDEN`, `BUBBLE`, `PANEL` | Local overlay presentation, independent of server session status. |
| `OverlayPanel` | `WAITING`, `CODE_ENTRY`, `CODE_CARD`, `IN_ROOM`, `PLAYING`, `RESULT_ENTRY`, `RESULT_PENDING`, `DISPUTED`, `NEXT_GAME`, `COMPLETE`, `ERROR` | Expanded overlay content. |

`region` is a server-normalized opaque region slug (not a client-created enum) and may be `null`; `language` is a BCP-47 tag and may be `null`. `match_length_minutes` is one of `5`, `10`, or `15`; `max_substitutions` is an integer from `0` through `5`. Game `p_platform` must be `EFOOTBALL_ANDROID`. Create/accept calls require exact non-null `p_series_format` and `p_team_type` literals; list calls may pass `null` for either filter to mean “all supported values.” `p_join_method` and `p_resolution` must be exact enum literals from §2. `fm_register_push_token.p_platform` must be `ANDROID`. The room wizard may not submit other rule values.

## 3. DTOs

All ordinary listing/session/history/realtime DTOs are secret-free. Nullable fields are explicitly `null`; do not omit them to encode state.

### `PublicPlayer`

```json
{"user_id":"uuid","display_name":"string","avatar_url":null,"region":null,"language":null}
```
`region` and `language` may be `null` when the profile has no matching preference. No email, phone, auth metadata, push token, or block/report details.

### `MatchRules`

```json
{"match_length_minutes":10,"extra_time":false,"penalties":false,"max_substitutions":5}
```
`team_type` and `series_format` are separate fields on the listing/request/session. Validate rules on the server.

### `RoomListingCard`

```json
{"listing_id":"uuid","host":{"user_id":"uuid","display_name":"string","avatar_url":null,"region":null,"language":null},"platform":"EFOOTBALL_ANDROID","series_format":"BO3","team_type":"DREAM_TEAM","rules":{"match_length_minutes":10,"extra_time":false,"penalties":false,"max_substitutions":5},"region":"africa-west","language":"en","status":"OPEN","created_at":"2026-12-19T12:00:00Z","expires_at":"2026-12-19T12:15:00Z","ttl_seconds":900}
```
`room_code` and `room_password` are forbidden in this DTO, list/search RPCs, realtime events, analytics, logs, and notification payloads.

### `MatchRequestCard`

```json
{"request_id":"uuid","requester":{"user_id":"uuid","display_name":"string","avatar_url":null,"region":null,"language":null},"platform":"EFOOTBALL_ANDROID","series_format":"SINGLE","team_type":"AUTHENTIC_TEAM","rules":{"match_length_minutes":5,"extra_time":false,"penalties":false,"max_substitutions":3},"region":"africa-west","language":"en","status":"OPEN","created_at":"2026-12-19T12:00:00Z","expires_at":"2026-12-19T12:15:00Z"}
```

### `MatchSession`

```json
{"session_id":"uuid","listing_id":null,"request_id":"uuid","host":{"user_id":"uuid","display_name":"string","avatar_url":null,"region":null,"language":null},"joiner":{"user_id":"uuid","display_name":"string","avatar_url":null,"region":null,"language":null},"platform":"EFOOTBALL_ANDROID","series_format":"BO3","team_type":"DREAM_TEAM","rules":{"match_length_minutes":10,"extra_time":false,"penalties":false,"max_substitutions":5},"status":"READY_CHECK","host_ready":false,"joiner_ready":false,"host_next_ready":false,"joiner_next_ready":false,"join_method":null,"current_game_no":1,"max_games":3,"wins_needed":2,"host_series_wins":0,"joiner_series_wins":0,"expires_at":"2026-12-19T12:05:00Z","created_at":"2026-12-19T12:00:00Z","updated_at":"2026-12-19T12:00:00Z"}
```
Exactly one of `listing_id` and `request_id` is non-null. The server computes `max_games` and `wins_needed` from `series_format`; clients never send them. A session exists only after two participants are atomically assigned. It starts at `current_game_no=1` with a `READY` attempt numbered `1`; scores begin `null`.

### `GameAttempt`

```json
{"session_id":"uuid","game_no":1,"attempt_no":1,"status":"RESULT_PENDING","host_score":2,"joiner_score":1,"submitted_by":"uuid","confirmed_at":null,"voided_at":null}
```
Before result submission, `host_score`, `joiner_score`, and `submitted_by` are `null`; timestamps are `null` unless the corresponding transition occurred. `series_games` has one row per logical `(session_id, game_no)`; retries are separate `game_attempts` with increasing `attempt_no`. A void attempt consumes no logical slot. There is at most one nonterminal attempt for a game slot.

### `PlayerStats`

```json
{"series":{"wins":0,"losses":0,"draws":0,"win_rate":null},"games":{"wins":0,"losses":0,"draws":0,"goals_for":0,"goals_against":0,"win_rate":null},"current_streak":0,"best_win_streak":0,"by_format":{},"by_team_type":{}}
```
Only confirmed game attempts count. Series W/L/D is recorded once when a series becomes terminal. `win_rate = wins / (wins + losses)`; draws are excluded and rate is `null` when the denominator is zero. A tied series after all logical game slots is a series draw. Drawn games count in game W/L/D and goals but do not increment series wins. `current_streak` is signed (positive for consecutive series wins, negative for consecutive losses, zero when there is no current win/loss streak); `best_win_streak` is non-negative. `by_format` and `by_team_type` map each frozen enum literal to the same `series` and `games` aggregate objects. Empty buckets are omitted.

### `MatchHistoryItem`

```json
{"session_id":"uuid","opponent":{"user_id":"uuid","display_name":"string","avatar_url":null,"region":null,"language":null},"my_role":"HOST","platform":"EFOOTBALL_ANDROID","series_format":"BO3","team_type":"DREAM_TEAM","status":"COMPLETED","series_result":"WIN","host_series_wins":2,"joiner_series_wins":0,"games":[{"game_no":1,"host_score":2,"joiner_score":0},{"game_no":2,"host_score":1,"joiner_score":0}],"completed_at":"2026-12-19T12:30:00Z"}
```
History is private to the caller. `series_result` is `WIN`, `LOSS`, `DRAW`, or `null` for a canceled/expired/nonterminal series. Only confirmed games appear in `games`; do not expose disputed/void proposals as results. The server orders by `(completed_at DESC, session_id DESC)` and returns a stable opaque cursor.

### `FriendCard` and `FriendRequestCard`

```json
{"user":{"user_id":"uuid","display_name":"string","avatar_url":null,"region":null,"language":null},"created_at":"2026-12-19T12:00:00Z"}
{"request_id":"uuid","sender":{"user_id":"uuid","display_name":"string","avatar_url":null,"region":null,"language":null},"recipient":{"user_id":"uuid","display_name":"string","avatar_url":null,"region":null,"language":null},"status":"PENDING","created_at":"2026-12-19T12:00:00Z"}
```
Friend DTOs never reveal a block or report record. The caller receives only friend requests addressed to them and their own sent requests.

### `PrivateGameCode` (only `fm_get_game_code` response)

```json
{"session_id":"uuid","game_no":1,"code":"01234567","password":null,"revealed_at":"2026-12-19T12:01:00Z","expires_at":"2026-12-19T12:01:30Z"}
```
The code is exactly eight numeric characters (leading zeroes preserved); the optional password is never returned unless the host set one. This is the only DTO allowed to contain a code/password and is returned only to an authorized participant on an explicit reveal call.

### `PushData`

```json
{"notification_id":"uuid","dedupe_key":"uuid","type":"IN_GAME_REMINDER","entity_type":"SESSION","entity_id":"uuid","deep_link":"arc://friend-match/sessions/uuid"}
```
`dedupe_key` is stable for the same `(recipient, type, entity, state transition)` and unique across distinct transitions; the dispatcher records it before send and suppresses retries/foreground duplicates. Push title/body is generic and generated without secret data. Suppress while the recipient is foregrounded on the entity. No remote push may launch eFootball or auto-start an overlay service.

### Pagination and head-to-head data

```json
{"items":[{}],"next_cursor":"opaque-server-cursor-or-null"}
```
`Page<T>` uses `items` plus a stable opaque `next_cursor`. `fm_list_rooms` returns `Page<RoomListingCard>`; `fm_list_requests` returns `Page<MatchRequestCard>`; `fm_get_my_history` returns `Page<MatchHistoryItem>`. `fm_get_head_to_head` returns `{"opponent":PublicPlayer,"series":PlayerStats.series,"games":PlayerStats.games,"recent_matches":Page<MatchHistoryItem>}`. Empty collections are `[]`; exhausted cursors are `null`.

### RPC result mapping

The `data` field uses these DTOs: create/extend/close listing returns `{"listing":RoomListingCard}` (closed listings may return the resulting status); create/cancel request returns `{"request":MatchRequestCard}`; join/accept returns `{"session":MatchSession}`; `fm_get_session` and session mutations return `{"session":MatchSession,"current_attempt":GameAttempt|null}`; code set returns `{"session":MatchSession}` without a secret; explicit code reveal returns `PrivateGameCode`; submit/confirm/dispute/resolve result returns `{"session":MatchSession,"attempt":GameAttempt}`; history/stats/head-to-head use §3 DTOs. `fm_list_friends` returns `Page<FriendCard>` and `fm_list_friend_requests` returns `Page<FriendRequestCard>`; friend-request mutations return `FriendRequestCard` or `FriendCard` as applicable. Block, unblock, report, push-token, leave, and close calls return `{"changed":true}` or a safe receipt without exposing private data. `fm_register_push_token` never echoes the token. `fm_get_game_code` is the only RPC response permitted to return a room code or password.

## 4. RPC signatures

All signatures below are Postgres functions with the indicated named arguments and `RETURNS jsonb` using the envelope in §1. Parameters are required (no overloaded/defaulted signatures). `p_limit` is clamped to `1..50`. Every list `p_cursor` is nullable opaque `text`, encoding a server-issued stable keyset cursor (never a client timestamp); successful pages return `next_cursor` as opaque `text` or `null` when exhausted. For the create/extend calls, the client sends `15` as the default TTL; the server accepts only `5..30` minutes.

### Listings and requests

```text
fm_list_rooms(p_platform text, p_series_format text, p_team_type text, p_region text, p_language text, p_cursor text, p_limit smallint) -> jsonb
fm_create_listing(p_platform text, p_series_format text, p_team_type text, p_region text, p_language text, p_rules jsonb, p_ttl_minutes smallint, p_room_code text, p_room_password text, p_idempotency_key uuid) -> jsonb
fm_extend_listing(p_listing_id uuid, p_ttl_minutes smallint, p_idempotency_key uuid) -> jsonb
fm_close_listing(p_listing_id uuid, p_idempotency_key uuid) -> jsonb
fm_join_listing(p_listing_id uuid, p_platform text, p_idempotency_key uuid) -> jsonb
fm_create_request(p_platform text, p_series_format text, p_team_type text, p_region text, p_language text, p_rules jsonb, p_ttl_minutes smallint, p_idempotency_key uuid) -> jsonb
fm_list_requests(p_platform text, p_series_format text, p_team_type text, p_region text, p_language text, p_cursor text, p_limit smallint) -> jsonb
fm_accept_request(p_request_id uuid, p_platform text, p_idempotency_key uuid) -> jsonb
fm_cancel_request(p_request_id uuid, p_idempotency_key uuid) -> jsonb
```

`fm_join_listing` locks/claims the open listing and creates one session in the same transaction. `fm_accept_request` locks/claims the request; the request owner is host and exactly one acceptor becomes joiner. A losing concurrent caller gets `REQUEST_TAKEN`. The request owner may cancel only an `OPEN` request. The first participant may not create another active session while already in one. Listing/request TTL is `5..30` minutes; the client sends `15` for the default. `p_room_code`/`p_room_password` are nullable to create a listing without a pre-shared code; a password without a code is invalid. `fm_extend_listing` is host-only while `OPEN`; `p_ttl_minutes` is the new TTL from the call time, and the resulting expiry may not exceed 30 minutes from that call. Null region/language values mean “unspecified” on create and “no filter” in list calls; they are not silently copied from the profile.

### Session, Play, and code exchange

```text
fm_get_session(p_session_id uuid) -> jsonb
fm_set_ready(p_session_id uuid, p_ready boolean, p_idempotency_key uuid) -> jsonb
fm_set_join_method(p_session_id uuid, p_join_method text, p_idempotency_key uuid) -> jsonb
fm_set_game_code(p_session_id uuid, p_game_no smallint, p_code text, p_password text, p_idempotency_key uuid) -> jsonb
fm_get_game_code(p_session_id uuid, p_game_no smallint, p_reveal_attempt_id uuid) -> jsonb
fm_mark_in_room(p_session_id uuid, p_idempotency_key uuid) -> jsonb
fm_start_game(p_session_id uuid, p_game_no smallint, p_idempotency_key uuid) -> jsonb
fm_send_in_game_reminder(p_session_id uuid, p_idempotency_key uuid) -> jsonb
fm_remove_participant(p_session_id uuid, p_user_id uuid, p_idempotency_key uuid) -> jsonb
fm_leave_session(p_session_id uuid, p_idempotency_key uuid) -> jsonb
fm_close_session(p_session_id uuid, p_idempotency_key uuid) -> jsonb
```

The host owns code set/correction. A code is exactly eight ASCII digits (leading zeroes are significant); the optional password is `null` or 1–64 printable UTF-8 bytes with no control characters, preserved exactly. The same validation applies to `p_room_code`/`p_room_password` on listing creation. `fm_get_game_code` requires an explicit reveal action, current participant membership, and the current logical game; every distinct `p_reveal_attempt_id` is audited/rate-limited. A repeated ID is idempotent for that same caller. No code is sent by realtime or fetched automatically on route entry/resume. `fm_mark_in_room` is the joiner’s acknowledgement. `fm_start_game` is host-only and requires both ready, a shared code, and joiner in-room acknowledgement. Every game slot requires a fresh eFootball code; codes are never copied forward to the next game. The reminder RPC only nudges the existing opponent; it never adds a third participant. `fm_remove_participant` is host-only, may target only the joiner, and is allowed only before any code reveal or game start. `fm_leave_session` is available to either participant; `fm_close_session` is host-only. Leaving/closing never silently confirms a result or changes stats.

### Results, series, and stats

```text
fm_submit_result(p_session_id uuid, p_game_no smallint, p_host_score smallint, p_joiner_score smallint, p_idempotency_key uuid) -> jsonb
fm_confirm_result(p_session_id uuid, p_game_no smallint, p_idempotency_key uuid) -> jsonb
fm_dispute_result(p_session_id uuid, p_game_no smallint, p_reason text, p_idempotency_key uuid) -> jsonb
fm_resolve_dispute(p_session_id uuid, p_game_no smallint, p_resolution text, p_host_score smallint, p_joiner_score smallint, p_idempotency_key uuid) -> jsonb
fm_start_next_game(p_session_id uuid, p_idempotency_key uuid) -> jsonb
fm_get_my_history(p_cursor text, p_limit smallint) -> jsonb
fm_get_my_stats() -> jsonb
fm_get_head_to_head(p_opponent_id uuid, p_cursor text, p_limit smallint) -> jsonb
```

Either participant may submit the proposed host/joiner score; only the other participant may explicitly confirm or dispute it. A dispute reason is 1–500 characters and is visible only to the other participant and moderators. Disagreement moves the attempt to `DISPUTED`; neither disputed, void, timed-out, nor unconfirmed results affect series state or stats. Dispute resolution is moderator/service-only and audited: `ACCEPT_PROPOSED_RESULT` uses the submitted scores and requires both score arguments `null`; `SET_FINAL_SCORE` requires both scores in `[0, 99]`; `VOID_ATTEMPT` requires both score arguments `null`, marks the attempt void, and retries the same logical slot with the next `attempt_no`. Score confirmation, logical game progression, and both participants’ stats update atomically under a session lock and are idempotent. `SINGLE=(wins_needed=1,max_games=1)`, `BO3=(2,3)`, `BO5=(3,5)`. A confirmed draw consumes a logical slot but not a series win. A series ends as soon as a player reaches wins-needed; if the final slot is confirmed without a clincher, record a series draw. A canceled/expired unfinished series records no series W/L/D; already-confirmed games remain in game stats, while an unconfirmed proposal never counts.

### Friends, blocks, reports, and push-token lifecycle

```text
fm_list_friends(p_cursor text, p_limit smallint) -> jsonb
fm_list_friend_requests(p_cursor text, p_limit smallint) -> jsonb
fm_send_friend_request(p_recipient_id uuid, p_idempotency_key uuid) -> jsonb
fm_cancel_friend_request(p_request_id uuid, p_idempotency_key uuid) -> jsonb
fm_respond_friend_request(p_request_id uuid, p_accept boolean, p_idempotency_key uuid) -> jsonb
fm_remove_friend(p_user_id uuid, p_idempotency_key uuid) -> jsonb
fm_block_user(p_user_id uuid, p_idempotency_key uuid) -> jsonb
fm_unblock_user(p_user_id uuid, p_idempotency_key uuid) -> jsonb
fm_report_user(p_user_id uuid, p_category text, p_session_id uuid, p_detail text, p_idempotency_key uuid) -> jsonb
fm_register_push_token(p_device_id uuid, p_token text, p_platform text, p_idempotency_key uuid) -> jsonb
fm_deactivate_push_token(p_device_id uuid, p_idempotency_key uuid) -> jsonb
```

Blocks apply in both directions to discovery/matching and return the generic `BLOCKED` error; never expose which side blocked. Reports enter a human moderation queue. Report count alone never auto-suspends an account; abuse cooldowns are server-owned, separate from moderation, and return `RATE_LIMITED` with `retry_after_seconds`. Push tokens are private device data, rotated/deactivated on logout and removed on provider invalid-token responses.

## 5. Stable error codes

These are the complete Friend Match v0.2 application error-code set; do not invent per-client variants.

| Code | When returned | Retry guidance |
|---|---|---|
| `ROOM_FULL` | Listing has already been claimed or has no slot. | No; refresh board. |
| `ROOM_EXPIRED` | Listing/request is closed, expired, or unavailable (also used for unknown IDs to avoid enumeration). | No; return to board. |
| `PLATFORM_MISMATCH` | Requested listing/session platform differs from this client’s supported platform. | No; show compatible rooms. |
| `BLOCKED` | A block prevents viewing/matching/action. | No; generic copy only. |
| `ALREADY_IN_SESSION` | Caller already has an active session. | No; offer current session. |
| `REQUEST_TAKEN` | Another acceptor won the atomic request claim. | No; refresh requests. |
| `INVALID_CODE` | Code is not exactly eight ASCII digits or violates password/code validation. | Correct the input. |
| `NOT_PARTICIPANT` | Caller is not an authorized session participant/actor for that action. | No; show generic unavailable. |
| `CODE_NOT_SHARED` | Current game has no host-set code. | Yes; wait for host. |
| `INVALID_STATE` | Well-formed action is not legal in the current state or supplied enum/rule value is unsupported. | Depends on fresh state; fetch before retry. |
| `INVALID_GAME` | Game slot is outside the series format or is not the current eligible slot. | Fetch the current session. |
| `RATE_LIMITED` | Server-owned per-user/IP/action limit is exceeded. | Yes; honor `retry_after_seconds`. |

Role failures use `NOT_PARTICIPANT` to keep the public error surface small. Input parsing/authentication failures handled by PostgREST remain HTTP/transport failures; never expose internal SQL messages.

## 6. State transitions and timeouts

### Listing/request

- Listing: `OPEN -> CLAIMED` on the single successful join; `OPEN -> CLOSED` by host; `OPEN -> EXPIRED` at server `expires_at`. No transition out of terminal states.
- Request: `OPEN -> ACCEPTED` on one atomic accept; `OPEN -> CANCELED` by requester; `OPEN -> EXPIRED` at server `expires_at`. No transition out of terminal states.

### Session/game

```text
READY_CHECK -> CODE_EXCHANGE -> IN_GAME -> RESULT_PENDING
RESULT_PENDING -> DISPUTED -> RESULT_PENDING (moderator accepts/sets a result)
RESULT_PENDING -> NEXT_GAME_READY -> READY_CHECK (both participants opt into the next logical game)
RESULT_PENDING -> COMPLETED (series clinched or final slot exhausted)
IN_GAME | RESULT_PENDING -> READY_CHECK (attempt timeout/void; retry same logical game)
any eligible nonterminal -> CANCELED | EXPIRED (authorized action/timeout)
```

- A session starts at `READY_CHECK`. Both players’ readiness is independent; tapping Play only marks the caller ready. Both-ready moves to `CODE_EXCHANGE`. A five-minute server deadline expires an unready session.
- The host sets a fresh code for each logical game. The joiner chooses `OVERLAY` or `MANUAL`, explicitly reveals if using the code card, and marks in-room. A 15-minute `CODE_EXCHANGE` deadline expires the session; no result or stats are inferred.
- `fm_start_game` moves the current attempt to `IN_PROGRESS`. If no result is submitted within 15 minutes, or a `RESULT_PENDING` proposal is not confirmed/disputed within five minutes, the server marks that attempt `VOID`, increments `attempt_no`, and returns the same logical `game_no` to `READY_CHECK` with both ready flags false. A void attempt is never counted. No timeout auto-confirms a score.
- After a confirmed result, if the series is not clinched and games remain, the session enters `NEXT_GAME_READY`; each participant calls `fm_start_next_game` to opt in. The first call sets that participant’s `*_next_ready` flag. The second distinct participant call increments `current_game_no`, creates a fresh `READY` attempt, resets both readiness and next-game flags, and returns to `READY_CHECK`. A five-minute opt-in deadline expires the session if both do not agree. A clinched series or confirmed final slot moves directly to `COMPLETED`.
- `DISPUTED` has no automatic score confirmation or timeout. It remains locked for moderator/service resolution or participant cancellation; neither the proposed score nor a canceled disputed attempt affects stats.
- Realtime updates communicate state and timestamps only; client timers are display hints. Read/action paths enforce expiry even when scheduled cleanup has not run.

Every transition is validated and committed under a session row lock. For a listing created with a code, the code lives in `listing_secrets` until join; `fm_join_listing` atomically transfers it to `game_secrets(session_id, game_no=1)` and deletes the staging row. This resolves the pre-session secret home. `game_secrets` is not directly selectable by client roles. `series_games` stores one logical slot; `game_attempts` stores retry attempts, resolving same-game retry uniqueness.

## 7. Deep links and navigation

Internal Navigation Compose routes:

```text
friend-match/home
friend-match/rooms
friend-match/rooms/{listing_id}
friend-match/create-room
friend-match/requests
friend-match/requests/{request_id}
friend-match/lobby/{session_id}
friend-match/history
friend-match/stats
friend-match/friends/{user_id}
friend-match/settings
```

External links (custom scheme; no web host is assumed in v0.2):

```text
arc://friend-match/rooms
arc://friend-match/listings/{listing_id}
arc://friend-match/requests/{request_id}
arc://friend-match/sessions/{session_id}
arc://friend-match/history
arc://friend-match/stats
arc://friend-match/friends/{user_id}
```

IDs are UUID path segments. Never put a room code, password, push token, auth token, or private payload in a path/query. Every session link re-checks authentication and current membership. Logged-out users return to the route after login; nonparticipants, blocked users, expired links, and closed sessions get the same generic unavailable screen. Notification links route through these same guards.

## 8. Overlay state/action contract

Overlay presentation is local state layered on `MatchSession.status`; it never becomes server authority.

```text
OverlayUiState = {
  surface: OverlaySurface,
  panel: OverlayPanel | null,
  session_id: UUID | null,
  server_status: SessionStatus | null,
  role: ParticipantRole | null,
  is_code_revealed: boolean,
  expires_at: RFC3339 | null,
  error_code: ErrorCode | null
}
```

Actions: `REQUEST_PERMISSION`, `START_SERVICE`, `STOP_SERVICE`, `EXPAND`, `COLLAPSE`, `HIDE_IN_ARC`, `REVEAL_CODE`, `COPY_CODE`, `SET_CODE`, `MARK_IN_ROOM`, `START_GAME`, `SUBMIT_RESULT`, `CONFIRM_RESULT`, `DISPUTE_RESULT`, `NEXT_GAME`, `END_SESSION`, `RETRY`.

- The service starts only from a user-initiated active-session flow after permission is granted. A remote event/push never starts a service or launches an Activity.
- Host panel owns code entry/correction; joiner panel shows a reveal-on-demand code card. Hide/background clears secret strings from memory; reveal auto-hides after 30 seconds. Do not put secrets in saved state, Room, DataStore, clipboard history intentionally, notification, or logs. `FLAG_SECURE` is defense-in-depth, not a guarantee against screenshots/recording.
- `HIDE_IN_ARC` stops the overlay window while preserving the server session. `END_SESSION` requires confirmation; minimize/hide is not end.
- eFootball launch is permitted only after an explicit foreground user tap. Resolve the package from the configured value; blank/invalid means “not configured” and the launch action stays disabled.
- Effective overlay enablement is `friend_match_overlay_enabled && !friend_match_overlay_kill_switch && SYSTEM_ALERT_WINDOW permission && active session`. Permission denial/revocation uses the in-app fallback.

## 9. Remote-config key contract

Stable names/defaults are in `app/src/main/res/raw/friend_match_remote_config_defaults.json` and Kotlin constants in `com.arc.app.core.config.FriendMatchRemoteConfigKeys`. The manifest is provider-neutral: origin/master has no Firebase/Remote Config SDK configured, so this issue does not silently add a provider or credentials.

| Key | Type | Safe default | Semantics |
|---|---|---|---|
| `friend_match_efootball_android_package_id` | string | `""` | Must remain blank until the package ID is verified by the product owner; never guess/fallback to a guessed package. |
| `friend_match_overlay_kill_switch` | boolean | `true` | `true` disables overlay immediately; fail closed when no config has loaded. |
| `friend_match_series_enabled` | boolean | `true` | Enables Bo3/Bo5 UI by default; server validates actual series format. |
| `friend_match_overlay_enabled` | boolean | `true` | Enables overlay setup by default. The independent `friend_match_overlay_kill_switch` remains `true`, so effective overlay activation stays fail-closed until it is explicitly disabled; Android permission and active-session checks still apply. |

These flags are not authorization. No code, password, user token, or secret belongs in remote config.

## 10. Abuse, privacy, and reporting invariants

- Rate limits are enforced transactionally/server-side; edge IP limits use only trusted provider headers. Clients cannot choose/override limits. Return only `RATE_LIMITED` and optional retry time.
- Block visibility is bidirectional. Reports are privately queued for human review/appeal; report volume by itself never suspends an account.
- Only confirmed games/series affect stats. A void, disputed, timed-out, or unconfirmed score is always visibly “Not counted”.
- The overlay and public board are privacy-sensitive; no eFootball automation, OCR/screen capture, Konami login, room secret in push/deep link/log, or background game launch is allowed.

## 11. Linear task-to-issue mapping

Queried from the Friend Match project (`e26d2708-000e-46f3-beaf-b19190cc267f`) in the Arc Messaging team; IDs below are the exact issue identifiers.

| Task | Issue | Title |
|---:|---|---|
| 1 | ARC-23 | Contract freeze, Android scaffold & CI skeleton |
| 2 | ARC-26 | Core schema migration |
| 3 | ARC-19 | RPC layer: listings, requests, sessions, Play, per-game codes |
| 4 | ARC-24 | Series & stats RPCs |
| 5 | ARC-22 | RLS, grants & secret lockdown + expiry sweep |
| 6 | ARC-20 | Server-side rate limiting & block/report enforcement |
| 7 | ARC-21 | Push token lifecycle + privacy-safe notification dispatcher |
| 8 | ARC-25 | Match Hub + Room Board |
| 9 | ARC-29 | Create Room wizard + Match Request flows |
| 10 | ARC-27 | Match Lobby |
| 11 | ARC-28 | Overlay permission onboarding & in-app fallback |
| 12 | ARC-32 | Code-exchange overlay widget UI |
| 13 | ARC-34 | Match History & Stats screens |
| 14 | ARC-30 | Route/membership guards, block/report UI, friends, a11y |
| 15 | ARC-31 | Board virtualization & list/image performance |
| 16 | ARC-33 | Overlay foreground service lifecycle & eFootball launch |
| 17 | ARC-40 | Shared realtime session repository, timer & listener disposal |
| 18 | ARC-37 | Concurrency tests |
| 19 | ARC-36 | Offline, slow-network & reconnect recovery tests |
| 20 | ARC-42 | Expiry & timeout tests |
| 21 | ARC-41 | Series & stats correctness tests |
| 22 | ARC-38 | Cross-user JWT/RLS/RPC/secret penetration tests |
| 23 | ARC-35 | Push dedup & deep-link routing matrix tests |
| 24 | ARC-39 | Overlay permission & privacy adversarial tests |
