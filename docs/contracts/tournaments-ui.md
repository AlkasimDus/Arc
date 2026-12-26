# Tournaments UI contract — TOURNAMENTS-SPEC v1

**Status:** FROZEN for the Tournaments implementation cycle.
**Scope:** `app/src/main/java/com/arc/app/feature/tournaments/`, `app/src/test/java/com/arc/app/feature/tournaments/`, `supabase/migrations/` (tournaments slices only), and `docs/contracts/tournaments-ui.md`.
**Owner:** Agent 1 (Lead Coordinator). Agent 1 issues ALL Linear IDs and merges all qualifying PRs.
**Ticket IDs (ID LOCK):** ARC-72 `[T-Types]` P1 · ARC-73 `[T-UI]` P2 · ARC-74 `[T-Data]` P3 · ARC-75 `[T-QA]` P4. No agent may invent or reuse an ARC-XX ID; a PR referencing an unissued or duplicate ID is REJECTED.
**Release boundary:** Home Responsive Fit closed at annotated `v1.2.4` (`d8dbdedd`). The Tournaments version tag is owner-confirmed only at final Visual Sign-off.

## 0. Provenance and speed rules

The prompt named an attached `TOURNAMENTS-SPEC.md`, but no such file was present in the workspace, `origin/master` (`d8dbdedd`), the connected Drive, Gmail, or Linear documents at freeze time. This document is therefore authored as the canonical Tournaments contract from the frozen repository specs (`docs/03-prd.md` §4.2, `docs/04-ui-ux-spec.md` §2C / §3, `docs/05-design-system.md`) and the established contract conventions in `docs/contracts/friend-match.md` and `docs/contracts/home-ui.md`. It records that limitation rather than pretending to quote a missing attachment; if the owner's `TOURNAMENTS-SPEC.md` arrives and differs, Agent 1 reconciles it by explicit amendment before implementation changes.

**5 SPEED RULES (binding on every agent, including Agent 1):**

1. **MERGE AUTHORITY:** Agent 1 has standing authority to merge immediately (no owner ask) any PR that is (a) CI-green, (b) strictly in-scope and `< 50 files`, and (c) rebased onto `master`. The owner appears only for final Visual Sign-off and Version Tag.
2. **MANDATORY REBASE:** Every agent runs `git fetch origin && git rebase origin/master` before opening a PR. Any PR showing `> 1000` lines of diff (stale-branch pollution) is REJECTED and the agent must rebase. No `+40k` line diffs.
3. **ID LOCK:** Agent 1 creates all Linear tickets upfront. Agents use only the issued ARC-XX IDs; invented or duplicate IDs are rejected with the PR.
4. **PARALLEL EXECUTION:** Once P1 (ARC-72, Interface) is merged, P2 (ARC-73, UI) and P3 (ARC-74, Data) run **in parallel**; neither waits for the other.
5. **INLINE ASSETS:** Screenshots are pasted **INLINE** into the chat message and PR body (Markdown image embed or attachment visible in the thread). Bare GitHub URLs alone do not satisfy this rule — the owner cannot see them.

## 1. Screen map — S1–S4 + Sheets

All screens live inside the existing 5-tab Arc shell with the pinned bottom bar. All colours come from `docs/05-design-system.md` tokens (Arc palette only: `orange-500 #F97A0E`, navy family, white-grey). **White text on `orange-500` is BANNED** (≈2.7:1); primary buttons use `navy-900` labels on `orange-500`. Accessibility floors: `>= 48.dp` touch targets, `>= 13/12.sp` text, TalkBack roles/contentDescriptions, no clipping, responsive fit-to-viewport with floors intact (never shrink a floor to fake zero scroll).

| Screen | Source | Structure (zero tolerance on product copy & section order) | States |
| --- | --- | --- | --- |
| **S1 — Tournament List** | SCR-08 | Segmented tabs **Open** (joinable) / **Mine** (created + joined). Cards: name, format, participants bar (`n/m`, e.g. `12/16`), start time, status chip (Open / Started / Finished / Cancelled). **Arc Champion League** entry CTA. **No tournament-create form** — creation is admin-managed (PO 2026-12-17 supersedes SCR-09 create form / PRD FR-TO-01). | Distinct empty copy + CTA per tab; skeleton loading; `ErrorRetry`; offline banner + cached content. |
| **S2 — Tournament Detail** | SCR-10 | Header: name, status chip, **"Starts in" countdown** (`Title 2`, tabular figures, `orange-500`; `warning` under 60 s). Meta: format, description, rules. Participants grid: avatar initials, joined order, `n/m`. Phase action bars: **Open** → Join / Leave (full → disabled "Tournament full"; organizer also Start + Cancel); **Started** → Report result / View bracket; **Finished** → View bracket; **Cancelled** → notice line. Cancel requires confirm dialog. | Phase-driven bars; loading skeleton; error retry; offline cached state. |
| **S3 — Bracket View (UEFA-style)** | SCR-11 | Horizontally scrollable ladder over a navy board: one column per round, round title + orange rule, orthogonal connector wires. Match pills = two stacked rows (seed · 3-letter crest code · name; winner marked with orange bar + bold name). Round titles derived from match count (Final / Semi-finals / Quarter-finals / Round of N). **Winner-only engine — no score field.** Byes render **Advance**, unpaired slots render **TBD**. Participant highlight = **YOUR NEXT MATCH** (orange border + label). Finished ladder shows **CHAMPION** banner. Organizer gets **Report result** strip on every seated unplayed match → **Pick the winner** sheet (FR-TO-04, reducer-validated; final report records champion and finishes tournament). | Not started = "Bracket generates when the organizer starts"; cancelled = notice; loading = spinner + message; error = retry. |
| **S4 — Arc Champion League** | SCR-09 | Full-screen season hub: header (season label + next-matchday countdown), segmented tabs **Standings / Fixtures / Knockout**. *Standings:* 36-team table (you = seed 36 among 35 NPC clubs), zone stripes ranks 1–8 / 9–24 / 25–36, columns P W D L GF GA GD PTS, ordering pts → GD → H2H → joined_at/seed, **W3/D1/L0**. *Fixtures:* grouped by matchday (MD1–7 league, MD8–9 playoff path), opponent, H/A, venue, score or kick-off, result chip; sticky "your next match" card with countdown. *Knockout:* navy UEFA board — play-offs → R16 → QF → SF → Final with placeholder ties. | Skeleton loading; error retry; offline cached read. Engine-backed V1; Supabase/realtime at admin phase. |

**Sheets & dialogs (shared):** bottom sheet = top radius `24.dp`, drag handle `32 × 4.dp` `grey-400`, padding `16.dp`, scrim tap / back dismisses; dialog = radius `24.dp`, max width `312.dp`, right-aligned text actions, destructive = `error` text. Required surfaces: **Pick the winner** (S3 organizer report, winner-only), **Cancel tournament** confirm, **Join / Leave** confirm, **Start tournament** confirm, filter/sort sheet for S1, and generic discard-confirm where a form exists. Every sheet row is `>= 48.dp` with TalkBack label; no visual-only controls without a backing feature.

## 2. P1 — Shared domain models & RPC interface (ARC-72)

Pure Kotlin domain layer (`feature/tournaments/domain/`) plus a data-layer RPC contract (`feature/tournaments/data/`). P1 is the **interface-only gate**: no screen implementation, no RPC backend implementation, no migrations. P2 and P3 both compile against these exact types once P1 merges.

- **Enums:** `TournamentStatus { OPEN, STARTED, FINISHED, CANCELLED }`, `TournamentTab { OPEN, MINE }`, `LeagueTab { STANDINGS, FIXTURES, KNOCKOUT }`, `MatchState { PENDING, READY, DECIDED, BYE, TBD }`, `LeagueZone { TOP_8, MID_9_24, BOTTOM_25_36 }`.
- **Domain models:** `Tournament(id, name, description, format, rules, status, maxParticipants, participantCount, startsAt, isOrganizer, isParticipant, championId)`, `Participant(id, username, initials, seed, joinedAt)`, `BracketRound(title, matches)`, `BracketMatch(id, roundIndex, slot, seedA, playerA, seedB, playerB, winnerId, state, isYourMatch)`, `LeagueStanding(seed, club, played, won, drawn, lost, gf, ga, gd, points, zone)`, `LeagueFixture(id, matchday, opponent, homeAway, venue, kickoffAt, score, resultChip)`, `KnockoutTie(id, round, label, placeholder)`.
- **Wire DTOs & mapping:** `feature/tournaments/data/` holds Supabase-safe serializable DTOs and `toDomain()` mappers; no UI state authority in `data/`.
- **Repository interface:** `TournamentRepository` exposing `observeTournaments(tab)`, `observeTournament(id)`, `observeBracket(id)`, `reportBracketWinner(tournamentId, matchId, winnerId)`, `joinTournament(id)`, `leaveTournament(id)`, `startTournament(id)`, `cancelTournament(id)`, `observeLeagueSeason(seasonId)`; methods return a sealed `TournamentResult<T>` (`Success`, `Error(code, message)`, `OfflineCached(T)`).
- **Error codes:** `NETWORK`, `AUTH_REQUIRED`, `NOT_FOUND`, `FORBIDDEN`, `TOURNAMENT_FULL`, `INVALID_PHASE`, `INVALID_WINNER`, `RATE_LIMITED`. Retry policy is single-retry on transient errors; no silent swallow.

## 3. P3 — RPC implementation + cache (ARC-74)

Runs in parallel with P2 against the frozen P1 interface.

- **Migrations:** `supabase/migrations/<14-digit-timestamp>_tournaments_<slice>.sql` in strict timestamp order (schema/constraints/indexes, transactional RPCs, RLS/grants); never add service credentials or secrets to the repo or APK. Ordered slices mirror `docs/contracts/friend-match.md` conventions.
- **Authorization:** RLS enforces that only the organizer may `start`, `cancel`, or `reportBracketWinner`; only signed-in users may `join`/`leave` an `OPEN` tournament while slots remain; all participants may read their tournament's bracket and standings. Winner-only reducer validation rejects unknown matches, non-seated slots, already-decided matches, and reports after `FINISHED`.
- **Offline cache:** local repository cache keyed by tournament/season id; read-through on `observe*`, write-through after successful mutations, invalidation on realtime events; render `OfflineCached` with the offline banner. No destructive optimistic mutation that loses user data on conflict.

## 4. P2 — UI implementation (ARC-73)

Runs in parallel with P3 against the frozen P1 interface.

- **Files:** `app/src/main/java/com/arc/app/feature/tournaments/ui/` only; register routes in `app/src/main/java/com/arc/app/navigation/ArcAppShell.kt` without modifying home/friendmatch/chat behaviour.
- **State-driven rendering:** every screen renders Loading (skeleton), Empty (distinct copy + CTA), Error (`ErrorRetry`), Offline (banner + cached content), and populated state; never show loading and empty simultaneously.
- **Responsive:** apply the frozen DEC-004v2/DEC-006 principles — `WindowSizeClass` + `safeDrawing` + `BoxWithConstraints`, scaled verticals with absolute accessibility floors, `<= 600.dp` centered tablet column, conditional scroll with floors intact, pinned bottom bar, zero clipping.

## 5. P4 — Parity tests + security (ARC-75)

- **Device matrix:** `360×640`, `360×800`, `393×873`, `412×915`, `412×960`, `673×841`, `800×1280`. Assert S1–S4 + Sheets structure/copy/order with zero tolerance, a11y floors as absolute inequalities, no clipping, visible pinned bottom bar, and inline screenshot evidence pasted into the PR body.
- **Domain/data tests:** reducer validation for winner-only reporting, phase transitions, bye/TBD handling, cache read-through/invalidation, and offline error states.
- **Security:** RLS cross-user SQL tests (organizer vs participant vs outsider), migration-order check, added-line secret check, and `git diff --check` whitespace gate. No live production secrets or DB touched.

## 6. Merge protocol

Every PR references exactly one issued ARC-XX ID, is based on a rebased `origin/master` head, contains `< 50` changed files and `<= 1000` diff lines, has CI-green Android lint/compile/unit + contract/whitespace checks, and embeds screenshots INLINE in the PR body. Agent 1 merges qualifying PRs immediately under Speed Rule 1. Owner appears only for final Visual Sign-off and Version Tag.
