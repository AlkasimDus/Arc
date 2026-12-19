# Stage 4 — UI/UX Plan & Screen Specifications

**App:** Arc — eFootball Companion App
**Version:** Approved 2026-12-16 (5-tab nav confirmed; brand colors = orange / navy blue / white-grey) · **Revised 2026-12-17** (SCR-09 superseded → Arc Champion League; SCR-10/11 implemented; UEFA bracket directive)
**Date:** 2026-12-15
**Depends on:** `03-prd.md` (approved, incl. §9 defaults)

---

## 1. Navigation Architecture

**Pattern:** Single-activity, bottom navigation (5 tabs max — Android guidance), Navigation Compose.

```
┌─────────────────────────────────────────────┐
│  Top app bar (screen title / back / actions)│
├─────────────────────────────────────────────┤
│                                             │
│              Screen content                 │
│                                             │
├─────────────────────────────────────────────┤
│  🏠 Home   🏆 Tour.   ⚔️ Friendly   💬 Chat   👤 Me │
└─────────────────────────────────────────────┘
```

| Tab | Screen(s) | Badge |
|-----|-----------|-------|
| 🏠 Home | Dashboard | — |
| 🏆 Tournaments | List → Detail → Bracket; **Arc Champion League** (full-screen) | — |
| ⚔️ Friendlies | Board → Match room; Create request (full-screen) | New invites |
| 💬 Chat | Inbox → Thread | Unread count |
| 👤 Me | My Profile → Edit; Settings (from gear icon) | — |

**Navigation rules**
- Splash → session check → Onboarding (first launch) / Login / Home.
- Public actions that require auth redirect to Login, then return to origin.
- **Arc Champion League** is the full-screen tournament entry (create form superseded 2026-12-17 — users join/play only; creation is admin-managed). Create Friendly remains a full-screen form (modal-style, with discard confirmation if back pressed with input).
- Player Profile is a shared screen reachable from Chat, Tournaments, Friendlies, search.
- Every screen defines 4 states: **loading, content, empty, error** (+ offline banner where network matters).

## 2. Screen Inventory & Specifications

### A. Auth & Onboarding

| ID | Screen | Purpose & structure | States / notes |
|----|--------|--------------------|----------------|
| SCR-01 | Splash | Brand mark + app name; session restore. Auto-routes. | Timeout (>3 s) → Login with error toast. |
| SCR-02 | Welcome/Onboarding | 3-slide pager: find matches → compete → chat; "Get started" + "Log in"; unofficial-fan-made disclaimer footnote. | Skippable; shown once (DataStore flag). |
| SCR-03 | Sign Up | Email, password (strength meter), confirm password, ToS checkbox → Sign up. Inline validation on blur/submit. | Loading = button spinner; error = field + banner (email taken, network). |
| SCR-04 | Log In | Email, password, "Forgot password?" → reset email. Link to Sign Up. | Error states for wrong credentials / unconfirmed email (resend option). |
| SCR-05 | Verify Email | "We sent a code to {email}" — 6-digit OTP boxes + resend timer (30 s). | Expired/invalid code inline; resend disabled until timer ends. |
| SCR-06 | Profile Setup | Unique username (live availability check), display name, avatar picker (camera/gallery → crop → upload), platform chips (Mobile/Console/PC), region dropdown. | Step indicator (1/1 simple); "Skip" allowed → defaults applied. |

### B. Home (Dashboard)

| ID | Screen | Purpose & structure | States / notes |
|----|--------|--------------------|----------------|
| SCR-07 | Home | Personal hub: greeting + avatar; **quick actions** (Arc Champion League, Post friendly); "My next match" card (tournament match or accepted friendly, if any); recent activity feed (invites, results, messages teaser); open-tournaments preview strip. | Empty = illustration + "Find your first match" CTA; Loading = skeleton cards; Error = retry card. Offline banner + cached content. |

### C. Tournaments

| ID | Screen | Purpose & structure | States / notes |
|----|--------|--------------------|----------------|
| SCR-08 | Tournament List | Tabs: **Open** (joinable) / **Mine** (created + joined). Cards: name, format, participants bar (e.g., 12/16), start time, status chip (Open/Started/Finished). CTA: **Arc Champion League** entry (no create form — product framing 2026-12-17). | Empty (each tab) = distinct copy + CTA; Loading = skeletons; Error = retry. |
| SCR-09 | Arc Champion League | **Supersedes the create-form spec (PO 2026-12-17: users join/play only; creation is admin-managed).** Full-screen season hub mimicking the UEFA Champions League: header (season label + next-matchday countdown), segmented tabs **Standings / Fixtures / Knockout**. *Standings:* 36-team table (you = seed 36 among 35 NPC clubs), zone stripes for ranks 1–8 / 9–24 / 25–36, columns P W D L GF GA GD PTS; ordering pts → GD → H2H → joined_at/seed with **W3/D1/L0**. *Fixtures:* grouped by matchday (MD1–7 league, MD8–9 playoff path), opponent, H/A, venue, score or kick-off, result chip; live "your next match" card on top with countdown. *Knockout:* navy UEFA board — play-offs → R16 → QF → SF → Final with placeholder ties (e.g. "Winner: 9v24"). | Loading = skeleton; Error = retry. Engine-backed (144 fixtures, results hashed per matchday, your results played last); **mock V1** — Supabase/realtime with the admin phase. Visual language follows uefa.com (segmented headers, seed badges, board) in the official Arc palette only. |
| SCR-10 | Tournament Detail | Header: name, status chip, **"Starts in" countdown**; meta: format, description, rules; participants grid (avatar initials, joined order, count n/m). Phase action bars: **Open** → Join / Leave (full → disabled "Tournament full"); organizer adds **Start** + **Cancel**; **Started** → **Report result** + **View bracket** (both open the bracket ladder); **Finished** → View bracket; **Cancelled** → notice line. Cancel = confirm dialog. | States by phase + loading skeleton + error retry — all implemented. Mock-backed (mock_flip: DI returns to Supabase at the admin phase). Reporting happens per match inside SCR-11. |
| SCR-11 | Bracket View (UEFA-style) | Replicates the **UEFA.com bracket structure** (PO directive 2026-12-17) rendered **only in the official Arc palette** (orange / navy blue / white-grey). Horizontally scrollable ladder: one column per round — title + orange rule — over a navy board with orthogonal connector wires; match pills = two stacked rows (seed · 3-letter crest code · name; winner marked with orange bar + bold name); round titles from match count (Final / Semi-finals / Quarter-finals / Round of N). Organizer gets a **Report result** strip on every seated unplayed match → dialog "Pick the winner" (FR-TO-04, reducer-validated; the final report records the champion and finishes the tournament). Participants get **YOUR NEXT MATCH** (orange border + label) auto-highlighted; finished ladders show a CHAMPION banner. | Byes render as **Advance**; unpaired slots as **TBD**. Empty (not started) = "Bracket generates when the organizer starts"; cancelled = notice; loading = spinner + message; error = retry. Engine is **winner-only — no score field** (the spec's "score" = winner highlight until match reporting lands). Live Realtime updates = admin phase (mock now). |

### D. Friendlies

| ID | Screen | Purpose & structure | States / notes |
|----|--------|--------------------|----------------|
| SCR-12 | Friendly Board | Open match-request cards: title, platform chip, region, time ("Now" / scheduled), requester avatar. Filters row (platform, region, sort). CTA per card: **Accept**. Tabs: **Open** / **My requests**. FAB: Post request. | Empty = "No open matches — post one!" CTA; live refresh; Loading/Error standard. |
| SCR-13 | Create Friendly Request | Form: title*, platform*, region*, time (Now or pick), note (optional, ≤200 chars). | Validation FR-FR-01; discard-confirm on back. |
| SCR-14 | Match Room | Created when accepted: both players' cards, match details (platform/region/time), **status timeline** (Requested → Accepted → Completed/Disputed/Cancelled), embedded shortcut to 1:1 chat with that player, result section: "Report result" (Win/Loss/Draw) — both-report model, mismatch → **Disputed** chip. | States per status; Loading/Error standard. |
| SCR-15 | Challenge (from profile) | Bottom-sheet pre-fill of SCR-13 targeting a specific player. | Cancel/confirm; sends invite → recipient notified. |

### E. Chat

| ID | Screen | Purpose & structure | States / notes |
|----|--------|--------------------|----------------|
> **PO directive 2026-12-17:** the chat UI **mirrors the WhatsApp reference screenshots** (structure/anatomy exactly: search + filter chips + preview rows; day dividers + grouped bubbles with inline time/ticks; voice bubbles with play/waveform/duration/avatar-mic; mic↔send input bar) — **colours always from docs/05 tokens** (no WhatsApp green), visual-only controls with no V1 feature behind them (attach/camera/sticker, call/video, Favourites/Groups chips, compose FAB) are omitted and noted per row.

| ID | Screen | Purpose & structure | States / notes |
|----|--------|--------------------|----------------|
| SCR-16 | Chat Inbox | WhatsApp-style list: top bar **"Chats"**; **search field** ("Search players" — V1-lite filters the list by username); **filter chips** `All` / `Unread n` (Favourites/Groups = no V1 feature, omitted); **conversation row** (docs/05): 40 dp avatar · name (Title 2) · preview line = status glyph (✓✓ outgoing) + text **or** mic icon + `Voice message (m:ss)` · trailing column = time (today `HH:mm` → `Yesterday` → date) + **unread pill** (`orange-500`, white count; unread = bold name); blocked threads hidden server-side (FR-CH-04). Renders inside Arc's existing 5-tab shell (WhatsApp's bottom bar = Arc shell, not chat-owned). Compose FAB **reserved post-V1** (entry points today = profile "Message" / match shortcut). | Loading = row skeletons; **Empty + search-no-results = SCR-22**; **Error = ErrorRetry** (`error_network`) — four states (principle 4); offline banner strip. |
| SCR-17 | Chat Thread | WhatsApp-style thread: **header** = back · 40 dp avatar + name (tap → Player Profile) · overflow menu (**Block / Report** — call/video icons omitted, no V1 feature); **day-divider pills** (`Today` / `Yesterday` / weekday); **bubble groups**: consecutive same-sender ≤ 30 min → one group — incoming `navy-800` left (tail bottom-left), outgoing `navy-700` right (tail bottom-right), max width 78%; **last bubble of the group** carries inline Caption time + **status ticks**: ✓ sent · ✓✓ delivered (both `grey-600`) · ✓✓ **read = `orange-500`** (derived receipt, docs/09 §12.1 — **supersedes "V1: delivered tick only"**, architecture checkpoint 5); **voice bubble** = play/pause + waveform (`audio_peaks`) + scrubber + `m:ss` + avatar with mic badge (docs/05); emoji-only body renders large; **typing indicator** (3-dot bubble) while peer types; **input bar** = rounded field (hint `Message`; `n/1000` counter appears ≤ 100 remaining) + trailing **mic ↔ send swap** (empty → mic `orange-500`, text → send); **jump-to-bottom FAB** when scrolled up; failed send = bubble + error glyph + tap-to-retry. Long-press bubble → **SCR-24** menu. | Loading = skeleton bubbles; Error = ErrorRetry (draft preserved); offline = queued banner + pending state; block → **SCR-25** confirm then exits thread; rate-limit / validation feedback = inline snackbar (FR-CH-06). |
| SCR-22 | Chat Empty & Search States | Inbox empty = `ArcEmptyState` (MailOutline) — title "No conversations yet", body "Message an opponent after a match or from any player's profile."; search-no-results = distinct copy `No players match "query"` + **Clear search** action. | Loading skeletons ≠ empty (never both at once); error state separate (principle 4); both variants keep search + chips visible above. |
| SCR-23 | Voice Recorder | Recording UI **replaces the input bar** while active (mic tap/hold): live **amplitude waveform strip** (bars `grey-400`, playhead `orange-500`), timer Caption `m:ss` (auto-stop at **60 s**, D2 cap), actions = **Cancel** (close icon, slide-left gesture) · **Lock** (hands-free) · **Send** (`orange-500` FAB); back with content → discard-confirm (**SCR-25** pattern). | < 1 s recording discarded silently; D2 floor (1000 ms) rejection → inline error (FR-CH-06); mic permission denied = rationale dialog + Settings deep link; permission + recorder logic land Phase 6 (this row = UI only). |
| SCR-24 | Message Long-Press Menu | Long-press bubble → bubble enters selected state (1.5 dp `orange-500` outline) + **bottom action sheet** (docs/05 sheet): **Copy** (clipboard + "Copied" snackbar), **Report** (→ SCR-25 confirm; reason/note step = FR-CH-05 wiring). **V1 menu = Copy / Report only** — no edit/delete (docs/09 §1 OUT, confirmed architecture §12.2). | Scrim tap / back dismisses; selection closes the sheet; menu row = 48 dp target + TalkBack label (core icons only — text rows, docs/05 §7). |
| SCR-25 | Chat Confirm Dialogs | Shared dialogs (docs/05 Dialog spec, r=24 / 312 dp): **Block** — `Block {name}?` + body "They won't be able to message you and this conversation will be hidden." → Cancel / Block (destructive `error` text) → server block + exit thread (FR-CH-04); **Report** — `Report this message?` + neutral body (no tipping-off, FR-CH-05) → Cancel / Report; **Discard draft** — `Discard draft?` → Keep editing / Discard. | All three are state-driven renders (`visible` flag + callbacks) — Robolectric fixtures in Phase 3 tests; report reason/note form = Phase 5. |

### F. Profile, Notifications, Settings

| ID | Screen | Purpose & structure | States / notes |
|----|--------|--------------------|----------------|
| SCR-18 | Player Profile (public) | Avatar, display name (@username), platform/region chips, bio, stat placeholders (tournaments played — from data, no ELO), action row: **Message** / **Challenge** / overflow (Report, Block). | Self-view = "Edit profile" instead of actions; not-found state (deleted user). |
| SCR-19 | Edit Profile | Same fields as SCR-06, editable; Save button with success feedback. | Username-change rules noted inline; upload progress states. |
| SCR-20 | Notifications | In-app list of events (invites, bracket advances, results, new messages) grouped by day; tap → deep link to source screen; "Mark all read". | Empty = friendly illustration; unread styling. |
| SCR-21 | Settings | Sections: **Account** (edit, change password, delete account), **Notifications** (category toggles: DMs, friendlies, tournaments), **Blocked users** (list, unblock), **About** (version, unofficial disclaimer, privacy policy). | Destructive actions (logout, delete) = confirm dialogs; delete account = typed-confirmation. |

**Shared components specified here, styled in Stage 5:** app top bar, bottom nav, buttons (primary/secondary/text/icon), text fields with error, chips, cards, avatars, status chips, bottom sheets, dialogs, snackbars, skeletons, empty-state illustrations, offline banner, section headers, countdown timer, bracket match pill + connector board (UEFA-style), league table row with zone stripes.

## 3. Key Flows (lifecycle diagrams)

**Tournament:** Seeded/admin-managed (creation deferred to the admin phase) → players Join → Organizer Start → bracket generated from join order (FR-TO-03) → organizer reports each match in the ladder (FR-TO-04, SCR-11) → final report records the champion → history. Cancel possible only pre-start (participants notified).

**Arc Champion League:** enter from Tournaments → engine renders standings + fixtures (W3/D1/L0, zones 1–8 / 9–24 / 25–36) → your next fixture card with countdown → knockout board after the league phase → season persists (mock V1; Supabase with the admin phase).

**Friendly:** Post request → other player Accepts → Match Room opens → chat coordinates → both report result → Completed (agree) or Disputed (mismatch) → optional rematch via new request.

**Chat:** Profile "Message" or post-match shortcut → thread created → realtime messaging → block/report available at any time (server-enforced).

## 4. UX Principles for this Product (design system inputs)

1. **Thumb-first:** all primary actions in bottom 40% (FABs, sticky CTAs, bottom nav).
2. **Competitive clarity:** status chips, countdowns, and brackets must be readable at a glance — this is a "before/after every match" tool, used in short sessions.
3. **One-handed use:** forms single-column, large targets (≥48 dp).
4. **State honesty:** every network screen has loading → empty → error designed — never a blank screen.
5. **Light theme as default** (PO decision 2026-12-16) with full dark theme switchable in Settings; navy anchors the identity in both themes.
6. **Motion:** purposeful only — bracket advance animation, message send micro-animation, skeleton shimmer ≤ 1.5 s loops; all respect system "remove animations" accessibility setting.

## 5. Accessibility Baseline (verified at Stage 10)

TalkBack labels on all interactive elements · contrast ≥ 4.5:1 text · font scaling to 200% without clipping · touch targets ≥ 48 dp · focus order follows visual order · color never sole signifier of status (chips carry text).

## 6. Open Items — RESOLVED

1. ✅ App name: **eArena → Arc** (PO decision 2026-12-17; label "Arc" title case, navy tile icon; `brand/Logo system.png` = color source of truth: navy `#0B1F44` / orange `#F26B1D` / white-grey `#F2F3F5`).
2. ✅ **5-tab navigation** confirmed.
3. ✅ Theme resolved: official colors **orange, navy blue, white/grey**; **light theme default**, dark switchable (PO decision 2026-12-16, design system §2.5).
4. ✅ **SCR-09 create form superseded** → *Arc Champion League* (PO 2026-12-17): users join/play only; tournament creation is admin-managed (PRD FR-TO-01 moves to the admin phase).
5. ✅ **SCR-11 styling directive** (PO 2026-12-17): replicate the UEFA.com bracket view structure; UEFA page design language influences Arc Champion League screens — always in the official Arc palette only.
