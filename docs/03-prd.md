# Stage 3 — Product Requirements Document (PRD)

**App:** eArena — eFootball Companion App
**Version:** Approved 2026-12-16 (incl. §9 defaults)
**Date:** 2026-12-15
**Depends on:** `01-app-purpose.md` (v0.2, approved), `02-feasibility.md` (approved)
**Backend:** Supabase project `eArena` (`krqhbunzsyzooghthhwt`, eu-west-1)

---

## 1. Introduction

A third-party, unofficial companion app for eFootball players. V1 turns three needs into a community hub: **finding matches (Friendlies), competing (Tournaments), and talking (Chat)**. Squad Builder and Team Building are preserved in the roadmap but deferred until their detailed plans are approved.

## 2. Goals & Non-Goals

**V1 Goals**
- A signed-up player can arrange and complete a friendly match with another player.
- A player can create, join, and finish a tournament with a working bracket.
- Two players can converse in real time, 1-on-1, inside the app.
- The app is safe to use: accounts, blocking/reporting, and private-by-default data.
- Runs smoothly on mid-range Android phones (2019+).

**Non-Goals (V1)**
- Squad Builder, Team Building/clubs, ratings/ELO, leaderboards (deferred — PO decision).
- Payments, ads, live game data, spectating, console/PC app versions.
- Group chat (arrives with Team Building), image/file messages, voice.

## 3. Users

| Persona | Need |
|---|---|
| **Competitive Sam** | Wants structured tournaments with brackets he can trust. |
| **Casual Chinedu** | Wants quick friendlies without hunting on external Discord groups. |
| **Community Ada** | Wants to talk to opponents/organizers directly in the app. |

## 4. Feature Requirements

### 4.1 Accounts & Profiles (foundation for all features)

| ID | Requirement | Acceptance criteria |
|----|-------------|---------------------|
| FR-AC-01 | Sign up / log in with email + password (Supabase Auth). | New user confirms email (or OTP), then reaches onboarding; existing user logs in; session persists across app restarts. |
| FR-AC-02 | Create profile: unique username, display name, avatar, bio, platform (Mobile/Console/PC), region. | Username uniqueness enforced; validation rejects empty/invalid input; avatar uploads to Supabase Storage. |
| FR-AC-03 | Edit profile; view any player's public profile. | Changes save and reflect everywhere; public profile shows no private data (email never exposed). |
| FR-AC-04 | Log out; account deletion request flow (Settings). | Session cleared locally and server-side; deletion request recorded. |

### 4.2 Tournaments (FR-TO)

| ID | Requirement | Acceptance criteria |
|----|-------------|---------------------|
| FR-TO-01 | Any signed-in user can create a tournament: name, description, format (single elimination), max participants, start time, rules text. | Form validated (name required, participants 2–64, future start time); created tournament visible in list. |
| FR-TO-02 | Players browse open tournaments and join while slots last. | Join blocked when full or tournament started; participant count updates live. |
| FR-TO-03 | Organizer starts the tournament → bracket auto-generated (seeding: join order in V1). | Bracket structure correct for any participant count (byes handled); all participants see it. |
| FR-TO-04 | Organizer reports match results → bracket advances winners automatically. | Invalid reports rejected (unknown match, finished tournament); bracket state consistent; every participant sees updates in real time. |
| FR-TO-05 | Participants get notified: tournament started, you're up (bracket advanced), result recorded. | Push notifications arrive when app is closed (FCM dependency — §7). |
| FR-TO-06 | Organizer can cancel tournament (with confirmation); participants notified. | Cancelled state shown everywhere; join/start blocked after cancellation. |
| FR-TO-07 | Users view their tournament history (past participations). | List shows finished/cancelled tournaments with result. |

### 4.3 Friendlies (FR-FR)

| ID | Requirement | Acceptance criteria |
|----|-------------|---------------------|
| FR-FR-01 | Post an open match request: title, platform, region, preferred time (or "now"). | Validated; appears on the open board for others. |
| FR-FR-02 | Browse the open board; filter by platform/region; refresh (live updates). | Filters work; expired/stale requests can be cancelled by their owner. |
| FR-FR-03 | Accept a request → both sides get a match room (chat link + confirmed details). | Both parties see confirmation; requester notified on accept. |
| FR-FR-04 | Optionally record a friendly result (win/loss/draw) — no ratings in V1. | Both players report; mismatch → shown as "disputed", no auto-winner. |
| FR-FR-05 | Direct challenge: "Challenge" button on any player's profile sends a friendly invite. | Recipient notified; can accept/decline. |

### 4.4 Direct Chat (FR-CH)

| ID | Requirement | Acceptance criteria |
|----|-------------|---------------------|
| FR-CH-01 | 1-on-1 text chat between any two users who have interacted (friendlies/tournament) or via profile "Message" button. | Conversation created on first message; both sides see it in inbox. |
| FR-CH-02 | Real-time delivery (Supabase Realtime) with persisted history (Postgres). | Message appears < 1 s on sender + recipient under normal network; history loads on login. |
| FR-CH-03 | Conversation list with unread counts and last message preview. | Unread badge accurate after opening a conversation. |
| FR-CH-04 | Block a user: blocked pair cannot message each other; existing thread hidden. | Block enforced server-side (RLS), not just UI. |
| FR-CH-05 | Report a user/message (reason + optional note) → goes to moderation queue table. | Report stored; reporter sees confirmation; no tipping-off the reported user. |
| FR-CH-06 | Text input validation: length cap (e.g., 1000 chars), strip control chars, rate-limit sends. | Abuse attempts rejected gracefully with inline feedback. |

### 4.5 Cross-cutting (FR-X)

| ID | Requirement | Acceptance criteria |
|----|-------------|---------------------|
| FR-X-01 | Push notifications (FCM): DM received, friendly invite/response, tournament events. | Delivered on device; user can toggle categories in Settings. |
| FR-X-02 | In-app notification list for the same events (fallback when push denied). | Badge/list accurate; tapping opens the right screen. |
| FR-X-03 | Unauthenticated users see app intro + sign-in only; all content behind auth. | Deep links to content redirect to login. |
| FR-X-04 | "Unofficial fan-made companion" disclaimer in Settings/About. | Visible text states no affiliation with Konami; no Konami assets used anywhere. |

## 5. Non-Functional Requirements

| Area | Requirement |
|------|-------------|
| **Compatibility** | minSdk 24 (Android 7.0), target latest; phones primary; portrait + landscape where natural. |
| **Performance** | Cold start ≤ 2.5 s on mid-range device; scroll at 60 fps on lists; chat delivery < 1 s; graceful behavior on weak network (retry + offline indicators). |
| **Security** | RLS on every table; no secrets in APK (only publishable anon key); all inputs validated client **and** server side; HTTPS/WSS only; auth tokens handled by Supabase SDK (no manual storage). |
| **Privacy** | Email never public; no data sold; account deletion supported (FR-AC-04). |
| **Accessibility** | TalkBack content labels on all interactive elements; ≥ 48 dp touch targets; light/dark theme; system font scaling respected. |
| **UX consistency** | Built on the Stage 5 design system (colors, type, spacing, components) — no one-off screens. |
| **Reliability** | Every network call has loading/error/empty states; crashes logged (locally in V1); no silent failures. |

## 6. V1 Release Criteria (Definition of Done)

1. All FR acceptance criteria above pass on a **real Android device** (not just emulator).
2. Unit + UI test suites green in CI-style local run; no regressions in existing features.
3. Security review passed: RLS policies tested (user A cannot read user B's private data).
4. No open P0 (crash/data-loss) or P1 (broken core flow) bugs.
5. Store-ready artifacts: signed release APK/AAB, privacy policy text, About disclaimer.

## 7. External Dependencies (needed before V1 release)

| # | Dependency | Owner | Status |
|---|-----------|-------|--------|
| D1 | Termux verification checklist (feasibility §4) run on your device | Product Owner | ⏳ Not yet run |
| D2 | Firebase project → FCM server key for push | Product Owner (Google account) | ⏳ Required at Stage 9/10; can start V1 without push (FR-X-02 fallback covers it) |
| D3 | App name | Product Owner | ✅ Resolved 2026-12-16: **eArena** (logo received, stored at `brand/earena-logo.png`) |

## 8. Deferred Feature Register (preserved — not lost)

| Feature | Trigger to resume | Planning required |
|---------|-------------------|-------------------|
| Squad Builder & Strategy | PO approval of detailed plan | Player-data strategy (feasibility §3), squad UX, share flows |
| Team Building (clubs) | PO approval of detailed plan | Club model (roles/invites), group chat design, moderation for groups |
| Ratings/leaderboards, ELO | After V1 ships | Match-result trust model |

## 9. Proposed Defaults (flagged — approve with the PRD or override)

1. **Auth = email + password** for V1 (Google sign-in later — avoids deep-link setup cost now).
2. **Tournament format = single elimination only** in V1 (round-robin/leagues in V1.1).
3. **Seeding = join order** in V1 (manual seeding later).
4. **Chat = text only**, 1-on-1 (group chat arrives with Team Building).
5. **Friendly results = both-report model** with disputes shown, no auto-resolution.
