# Functional Verification — Area 05: Friendlies, match-related functionality & UX

**Audit:** Arc Phase 0–5 functional verification (pre-Phase 6) · **Date:** 2026-12-19
**Baseline:** `arena/7c78580b-first-repo` @ `e0c922044f1d83a460f359ce4769c44eb8ef3d0e` (PR #17 OPEN)
**Assigned area:** Agent 05 (Maryam) per audit team mapping.

> **Investigator transparency:** Agents 01–06 sessions were not activated for this audit and no
> self-published agent reports existed at audit time. Agent 07 (MD) performed this investigation
> directly as lead auditor. These are MD's own findings, not agent self-evidence.

**Evidence basis:** static inspection at baseline SHA · executed tests = run
[`50588425736`](https://github.com/AlkasimDus/First-repo/actions/runs/50588425736) (275/275) ·
DB-side friendly evidence = `docs/08` (executed 2026-12-16). Local re-execution BLOCKED (no JDK).
No device evidence.

## 1. Friendly board (SCR-12) — app layer

| Field | Finding |
|---|---|
| Source | `feature/friendlies/FriendliesScreen.kt` — **32 lines total**: title + `ArcEmptyState` ("No open matches" / "Post a match request…"). KDoc: "SCR-12 — Friendly board (**FR-FR-01..05 land in the friendlies increment**)" |
| Tests | none for the screen itself; `ArcShellTest.tappingFriendliesOpensItsEmptyState` (Robolectric) confirms the tab renders the empty state; `ArcEmptyStateTest.kt` (2) covers the shared component |
| Inspected | full file — no VM, no repository, no filters, no cards, no FAB, no Accept action |
| Result | Empty-state rendering PASS (Robolectric) |
| **Status** | **NOT IMPLEMENTED** (friendly board functionality); placeholder renders as designed |

## 2. Create friendly (SCR-13), match room (SCR-14), challenge from profile (SCR-15)

| Field | Finding |
|---|---|
| Source | **none** — no composables, view models, routes, or navigation entries exist (`git ls-tree` of `app/src/main` contains no friendlies files beyond SCR-12 placeholder) |
| Tests | none |
| Inspected | full main tree + `ArcAppShell` NavHost (routes: home, tournaments, friendlies, chat, thread, profile, champion-league, tournament detail, bracket — **no friendly routes**) |
| **Status** | **NOT IMPLEMENTED** |

## 3. Friendly backend (DB layer — executed evidence)

| Field | Finding |
|---|---|
| Source (recorded) | `docs/08-db-verification.md` §2 — friendlies tables + lifecycle functions applied in `001_init_schema`/`003_functions` (applied live; not in repo migrations) |
| Executed tests | **P3 PASS:** challenge → accept → both report agree → `completed/requester_wins`. **P4 PASS:** mismatched reports → `disputed`. Notification routing (accept-responses → requester only) part of P7 8/8. |
| Limitations | recorded SQL-session results from 2026-12-16; not re-run in this audit; no app path exists to exercise them |
| **Status** | Backend **VERIFIED** (recorded executed evidence); unreachable from the app |

## 4. Match-related functionality elsewhere (cross-reference)

- **Tournament match reporting** (report winner → advance → champion): implemented + heavily tested — see area 04 (`BracketReducerTest` 12, `MockTournamentRepositoryTest` 17).
- **Chat match shortcut** (profile "Message" entry point, docs/04 SCR-16): profile is a placeholder (area 01) — shortcut **NOT IMPLEMENTED**.
- **Result reporting for friendlies** (both-report model with dispute): DB verified (P3/P4); app UI absent.
- Match room timeline + embedded 1:1 chat shortcut (SCR-14): not implemented (chat 1:1 exists independently via inbox).

## 5. UX findings (area 05)

- Placeholder copy is consistent with design system (`ArcEmptyState`, brand strings) — the tab does not crash or mislead beyond the placeholder text itself ("Post a match request…" CTA does nothing — **dead-end copy**: no FAB/action behind it; minor UX defect).
- Empty state is distinct per docs/05; no loading/error states needed yet (no data source).

## 6. Gaps / defects (area 05)

1. **Entire friendlies increment (FR-FR-01..05, SCR-12..15) not implemented in the app** while its DB backend is implemented and live-verified — the largest spec-vs-implementation gap in Phase 0–5.
2. Placeholder CTA text implies an action that does not exist (dead-end copy).
3. No automated tests for the friendlies tab beyond empty-state rendering.
4. No device evidence (nothing beyond the placeholder to verify).

## 7. Journeys that cannot be run today

Post request → browse open → accept → match room → both report → result/dispute → notification —
**blocked at step 1 in the app**; only the DB half of this journey is verified.
