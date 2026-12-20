# eFootball Companion App — Product Purpose

**App name:** eArena (confirmed by Product Owner 2026-12-16)
**Version:** Draft 0.3 — approved (scope updated per PO decision 2026-12-15)
**Date:** 2026-12-15

---

## 1. Purpose

A third-party companion app for eFootball players that turns solo play into a **community experience**: find matches, compete in tournaments, plan squads, and connect with other players — all in one place.

## 2. Target Users

- Competitive eFootball players who want organized matches and tournaments.
- Casual players looking for friendlies and a community to play with.
- Strategists who enjoy squad building and gameplay planning.

## 3. Core Features (V1 Scope)

| # | Feature | What it does |
|---|---------|--------------|
| 1 | **Tournaments** | Create/join tournaments, brackets, seeding, match results. |
| 2 | **Friendlies** | Find and arrange casual matches with other players. |
| 3 | **In-App Chat** | Real-time messaging between players and inside teams. |

**Deferred — preserved in roadmap, not built until a detailed plan is approved (PO decision 2026-12-15):**

| Feature | Status |
|---------|--------|
| **Squad Builder & Strategy** | Preserved. Requires detailed planning (data strategy, UX flows) before implementation. |
| **Team Building** | Preserved. Requires detailed planning (club model, roles, invites) before implementation. |

## 4. Out of Scope for V1

- Cheats, hacks, or anything affecting the eFootball game itself (companion only).
- In-app purchases / payments (to be evaluated later).
- Live match spectating or game data streaming (no official eFootball API exists).

## 5. Success Definition

Players use the app as their go-to hub **before and after** each eFootball session: they find opponents, organize competition, improve their squads, and keep conversations inside the app.

---

## 6. Additional Recommendations

1. **Player profiles with reputation/ratings** — after every match, players rate each other. This prevents no-shows in tournaments and builds trustworthy matchmaking. Cheap to build, high value for competitive users.
2. **Clubs with roles** — extend "team building" into proper clubs (captain, members, invite links) so groups return to the app repeatedly.
3. **Notifications** — match reminders, tournament brackets advancing, chat messages. This is the #1 retention driver for competitive apps.
4. **Leaderboards & rankings** — ELO-style rating per player/club. Competitive users stay engaged when there is something to climb.
5. **Safety & moderation tools** — report, block, mute, and message filters in chat. Required for any app with user-to-user messaging.
6. **Match history & stats** — win/loss records, recent form, head-to-head. Feeds the reputation system (recommendation 1).
7. **Legal positioning** — the app must be clearly labeled **unofficial / fan-made**, must not use Konami or eFootball logos/artwork, and should reference the game only nominatively. This protects the app from takedowns.

---

## 7. Open Questions for the Product Owner

1. Working name: is "PlayLink" acceptable as a placeholder, or do you have a name?
2. Priority order of the 5 core features for V1 (which one ships first)?
3. Do you want player ratings/leaderboards in V1 (recommendations 1 + 4), or keep V1 minimal?
4. Target: does the app assume players share the same platform (mobile), or cross-platform (console/PC too)?
