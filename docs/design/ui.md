
# Arc — Friend Match UI Design

- **Status:** Draft for review
- **Version:** 0.4
- **Date:** 2026-12-19
- **Source specs:** [feature-design-v0.2.md](feature-design-v0.2.md) · [task-breakdown-v0.2.md](task-breakdown-v0.2.md)
- **High-fidelity mockups:** [mockups/index.html](mockups/index.html) — open in any browser (9 key screens + design language). **Note:** mockups still render the v0.2 lime palette; re-skin to the v0.4 Arc tokens before review.
- **Platform:** Android (Kotlin + Jetpack Compose), dark-first, 390×844 reference, edge-to-edge
- **v0.4 changelog:** Locked the Arc brand palette to Electric Orange `#FF6B00`, Deep Navy `#060D1C`, navy surfaces `#0C1830` / `#132342` / `#1B3057`, Crisp White `#FFFFFF`, and Cool Grey `#B8C4D9` / `#7A8BA8`. Contrast guidance and overlay glass colors are updated; screen structure and flows are unchanged.

---

## 1. Design direction

**Theme name: “Stadium Night.”** Built on Arc's official palette — navy blue, orange, white-grey. A floodlit-pitch aesthetic: deep brand-navy canvas, **floodlight orange as the single action color**, live cyan for in-progress states, signal yellow for “pending / needs your attention,” violet for series context, green for confirmed, red for danger. White-grey type with bold geometric headings and huge tabular numerals make scores and room codes readable at arm's length, mid-game, on a phone held at an angle.

**Brand trio:** Electric Orange `#FF6B00` · Deep Navy canvas `#060D1C` with surfaces `#0C1830` / `#132342` / `#1B3057` · Crisp White `#FFFFFF` and Cool Grey `#B8C4D9` / `#7A8BA8`.

### Principles

1. **Scoreboard clarity first.** Series score, game number, and whose turn it is must be legible in under a second. Numerals are tabular and oversized; state is always icon + text, never color alone.
2. **One orange CTA per state.** Play, Share code, Copy, Confirm, Continue — exactly one primary action per screen/panel state. Listing cards use a tonal “Join” button so they never compete with the screen CTA.
3. **Secrets are treated like one-time passes.** Codes are masked by default, monospaced, grouped `1234 5678`, auto-hide with a visible countdown, and never appear in notifications, thumbnails, previews, or logs.
4. **Calm under chaos.** Network loss, host timeout, dispute, expired room — every state shows *what happened* plus *one next step*. No dead ends, no blame.
5. **Thumb-first.** Primary actions sit in the bottom third. The overlay panel is compact, draggable, and leaves the pitch visible.
6. **Sport, not casino.** Restrained glow and haptics; no confetti storms, no fake coins, no Konami/eFootball assets or logos.

### Brand & visual assets

- **Arc mark:** rounded-square Electric Orange `#FF6B00` tile with a bold Deep Navy `#060D1C`-ink `A` (or custom arc glyph) — used in app bar, overlay bubble, and launcher (orange on navy).
- **No third-party IP:** eFootball screens are never imitated or shown; the mockup's overlay scene is an abstract pitch stand-in labeled as such.
- **Illustrations:** minimal line-art pitch markings (center circle, touchline) for empty states and the overlay onboarding sheet, drawn in `text-3` with orange accents.
- **Avatars:** circular, gradient fallback with initials; no default photos.

---

## 2. Design tokens

**Token migration (v0.2 → v0.4):** rename `lime → orange`, `lime-ink → orange-ink`, `lime-text → orange-text`, `amber → yellow`, `amber-text → yellow-text`, and `tonal-lime → tonal-orange`; replace prior v0.3 swatches with the exact v0.4 Arc palette below. Feature code consumes tokens only.

### 2.1 Color — dark (default)

| Token | Hex | Use |
|---|---|---|
| `bg` | `#060D1C` | App canvas (brand navy, deepest) |
| `surface-1` | `#0C1830` | Cards, sheets, overlay panel base (brand navy) |
| `surface-2` | `#132342` | Inputs, chips, segmented track, tiles |
| `surface-3` | `#1B3057` | Selected segment, pressed states, icon buttons |
| `line` | `#1B3057` | 1dp card/input borders |
| `line-strong` | `#7A8BA8` | Selected/focused borders |
| `text` | `#FFFFFF` | Primary text (brand white) |
| `text-2` | `#B8C4D9` | Secondary text, icons (white-grey) |
| `text-3` | `#7A8BA8` | Helper text, disabled, placeholders |
| `orange` | `#FF6B00` | Primary action, win, active nav (brand orange) |
| `orange-ink` | `#060D1C` | Text/icons on orange fills (navy ink — white fails contrast on orange) |
| `cyan` | `#49D6FF` | Live / launching / info / Bo3 format |
| `yellow` | `#FFD60A` | Needs your attention, confirmation pending, warning, draw (shifted from amber to stay distinct from brand orange) |
| `green` | `#39D98A` | Confirmed / success |
| `red` | `#FF5D6C` | Loss, destructive, dispute, abandoned |
| `violet` | `#A493FF` | Series context, between-games, Bo5 format |

**Tints** (used for chips/badges): color at 10–14% alpha fill + 30–45% alpha border, full-strength text.

### 2.2 Color — light (tokens defined now, optional at launch)

| Token | Hex |
|---|---|
| `bg` | `#F5F7FA` |
| `surface-1` | `#FFFFFF` |
| `surface-2` | `#EDF1F7` |
| `surface-3` | `#E2E8F1` |
| `line` / `line-strong` | `#D9E0EA` / `#B9C4D6` |
| `text` / `text-2` / `text-3` | `#060D1C` (brand navy) / `#47536B` / `#66738C` |
| `orange` (fill) | `#FF6B00` (text on it stays navy ink `#060D1C`) |
| `orange-text` | `#B45309` (orange used as text/icon on light, ≈5:1 on white) |
| `cyan-text` | `#0B7FA6` |
| `yellow-text` | `#8A6D00` |
| `green-text` | `#0B7F4B` |
| `red-text` | `#C4263A` |
| `violet-text` | `#5B4BD6` |

### 2.3 State → tone → icon map

| Context | Label | Tone | Icon |
|---|---|---|---|
| Session `forming` | “Waiting for acceptance” | neutral | clock |
| `ready_check` (your move) | “Your turn to Play” | orange | play |
| `ready_check` (waiting) | “Waiting for {name}” | neutral | clock |
| `launching` | “Opening eFootball” | cyan | refresh |
| `code_exchange` (host) | “Enter room code” | yellow | edit |
| `code_exchange` (joiner, ready) | “Code ready” | orange | key |
| `in_progress` | “LIVE” | cyan + pulse | ball |
| `between_games` | “Between games” | violet | flag |
| `completed` | “Completed” | green | check |
| `cancelled` | “Closed” | neutral | x |
| `abandoned` | “Abandoned” | red | x |
| `expired` | “Expired” | neutral | clock |
| Game `pending` | “Upcoming” | neutral | — |
| Game `code_shared` | “Code shared” | cyan | key |
| Game `awaiting_confirm` | “Awaiting confirmation” | yellow | clock |
| Game `confirmed` | “Confirmed” | green | check |
| Game `disputed` | “Disputed” | red | flag |
| Game `void` | “Not counted” | neutral | x |

**Format chips:** Single = neutral; Best of 3 = cyan tint; Best of 5 = violet tint. **Win/Loss/Draw pills:** orange / red / yellow.

### 2.4 Typography

Fonts: **Sora** (600/700/800) for display, numerals, overlines; **Inter** (400/500/600/700) for body and UI. Both OFL — bundle in `res/font` (fallback `FontFamily.SansSerif`). All numeric fields use tabular figures.

| Token | Font | Size/Line | Weight | Use |
|---|---|---|---|---|
| `display-xl` | Sora | 40/44 | 800 | Series result headline |
| `display-lg` | Sora | 32/36 | 800 | Score, big code |
| `display-md` | Sora | 26/32 | 700 | Screen titles |
| `title` | Sora | 20/26 | 700 | Card heroes, panel headers |
| `title-sm` | Sora | 17/24 | 700 | Section titles, buttons (xl) |
| `body` | Inter | 15/22 | 400 | Default |
| `body-sm` | Inter | 13/18 | 400 | Helpers, captions |
| `label` | Inter | 13/18 | 600 | Chips, rows, buttons |
| `overline` | Sora | 11/16 | 700, tracking 0.12em, uppercase | Section labels, format labels |
| `micro` | Inter | 10.5/14 | 600 | Badges, privacy notes |
| `code` | Sora | 32/36 | 800, tracking 0.08em, tabular | Revealed room code |
| `score` | Sora | 44/44 | 800, tabular | Series score |

### 2.5 Spacing, layout, shape

- **Grid:** 4dp base; scale 2, 4, 6, 8, 12, 16, 20, 24, 32, 40. Screen side padding **20dp**; card padding **16dp** (14dp for compact tiles); section gap **20–24dp**.
- **Radius:** inputs/buttons 14–16; small chips/tags 8–10; cards 20; sheets/hero/overlay panel 24–26; pills 999.
- **Borders & glow:** 1dp `line` on all cards; 1dp inner top highlight `rgba(255,255,255,.045)`; primary CTA glow `0 10px 26px rgba(255,107,0,.25)` — used nowhere else.
- **Touch targets:** ≥ 48dp; visual chip height 34dp with 48dp hit area.
- **Bottom nav:** 76dp incl. gesture inset; 4 items; active = orange icon + label + 2dp dot. Labels always visible.

### 2.6 Motion & haptics

| Moment | Motion | Duration | Haptic |
|---|---|---|---|
| Button press | scale 0.98 | 120 ms | light |
| Segment / chip select | crossfade + 2dp lift | 180 ms | selection |
| Sheet / panel enter | slide up + fade | 280 ms, emphasized `cubic-bezier(.2,.8,.2,1)` | — |
| Overlay expand | scale 0.96→1 + fade from bubble origin | 180 ms | medium |
| Bubble snap | spring to edge | 260 ms | light |
| Code reveal | flip / crossfade mask→digits | 220 ms | medium |
| Score update | number bump 1→1.12→1 + pip fill | 260 ms | light |
| LIVE / current game pip | 1.8 s pulse ring | loop | — |
| Series win | orange glow fade-in, no confetti | 420 ms | success pattern |

Reduced motion: replace slides/scales with fades ≤ 100 ms; disable pulse; keep haptics.

### 2.7 Iconography

Rounded 1.8dp stroke, 20dp default (14dp inline, 22dp hero). Core set: play, check, copy, lock, key, bell, users, list, chart, clock, plus, x, back, more, crown (host), shield (privacy/reliability), chevron, down, search, filter, edit, flag, ball, wifi-off, flame, trophy. Ship as a single `ArcIcons.kt` with vector drawables; no mixed icon packs.

---

## 3. Information architecture

### Bottom navigation (4 tabs)

| Tab | Screen | Purpose |
|---|---|---|
| **Play** | Room Board (segmented Rooms / Requests) | Discover & join; create entry point |
| **Lobby** | Active session (or empty state) | Live coordination, Play, fallback code card |
| **Matches** | History + active card | Past series, per-game scores, head-to-head entry |
| **Stats** | My stats | Records, streaks, breakdowns, H2H list |

**Header actions on Play:** avatar → Profile; friends icon → Friends; bell → Notifications.
**Overflow / sheets:** Filters, Create chooser, Listing detail, Host controls, Report, Block, Leave.

### Route map

| Route / deep link | Screen | Guard |
|---|---|---|
| `arc://play` | Room Board | auth |
| `arc://play/create` | Create chooser | auth, no active session? (allowed; server rejects join) |
| `arc://play/create/room` | Create Room wizard | auth |
| `arc://play/create/request` | Create Request | auth |
| `arc://lobby` | Active lobby or empty | auth |
| `arc://session/{id}` | Match Lobby | participant only → else generic “Unavailable” |
| `arc://session/{id}?overlay=1` | Lobby + arm overlay | participant + overlay permission |
| `arc://matches` | History | auth |
| `arc://matches/{sessionId}` | Series detail | participant only |
| `arc://stats` | Stats | auth |
| `arc://head-to-head/{userId}` | Head-to-head | auth |
| `arc://friends` | Friends | auth |
| `arc://profile` | Profile & Settings | auth |

---

## 4. Component library

All components live in `ui/components/` and consume tokens only — no hardcoded colors in feature code.

| Component | Key specs |
|---|---|
| **ArcButton** | Heights 34 (sm) / 50 (md) / 60 (xl); radius 11/16/20. Variants: `primary` (orange fill, navy-ink text, glow), `secondary` (surface-3, 1dp line-strong), `tonal-orange` (Join: 12% orange fill, orange border/text), `ghost`, `danger` (12% red fill). Loading = inline spinner, label kept, disabled. |
| **Segmented** | Track surface-2 + 1dp line, radius 14, 4dp inner padding; selected = surface-3 + orange text. Used for Rooms/Requests, Series/Games, team type, quick winner. |
| **Chip / Filter chip** | Height 34, radius pill; selected = 10% orange fill, 45% orange border, orange text. Horizontal scroll row with 8dp gap; fade mask at right edge. |
| **Tag** | 11px, radius 8, surface-2 — rule chips (“6 min”, “Extra time”, “3 subs”). |
| **FormatChip** | 10px Sora 700 uppercase: `BEST OF 3 · FIRST TO 2` (cyan), `BEST OF 5 · FIRST TO 3` (violet), `SINGLE MATCH` (neutral). |
| **StatusPill** | 28dp, dot + label, tinted per §2.3. `LIVE` uses pulsing dot. |
| **ListingCard** | Avatar + host + positive badge + @handle · platform; format chip top-right; rule tags row; TTL row: clock + tabular `mm:ss` + progress bar (orange > 50%, yellow 20–50%, red < 20%) + tonal-orange **Join** (34dp). Password rooms show a lock tag. |
| **PlayerTile** | 40dp avatar, name, status line with dot/icon (“Not ready”, “Ready”, “In eFootball”, “In room”). Host gets crown badge. |
| **SeriesScoreboard** | Overline “Best of 3 · First to 2 wins” + “Game 2 of 3”; pips (won=orange, lost=red, draw=yellow, current=orange ring pulse, pending=outline); side avatars/names with 44dp tabular score between. |
| **Pips** | 11dp circles, 7dp gap. Always paired with a legend/aria label (“Game 1 won, Game 2 in progress, Game 3 upcoming”). |
| **CodeInput** | 8 boxes in two groups of 4 (8dp group gap); 46dp tall; numeric keyboard; auto-advance; active box orange border; Paste button; strips non-digits; preserves leading zeros; 8 digits → enables CTA. |
| **CodeDisplay** | Masked `•••• ••••` → revealed `1234 5678` in 32sp Sora, orange on orange-tint card. Copy button with 1.5s “Copied ✓” state. Auto-hide progress bar + `30s` countdown beginning at code reveal. Optional password row with its own copy. |
| **CountdownText / Bar** | Tabular; screen readers announce rounded minutes (“Room closes in 12 minutes”). Under 60s turns yellow, then red; never the only signal. |
| **Stepper** | − value + ; 30dp square buttons; value tabular; bounds enforced; long-press repeat. |
| **Toggle** | 44×26; on = orange track tint + orange knob right. |
| **Quick chat** | Preset chips only: Ready · Creating room · One moment · In eFootball now · GG. Incoming messages appear as small bubbles above the chip row (max 20/session). |
| **Banner** | Offline / reconnecting / info; full-width, 12dp radius, icon + text + optional Retry. |
| **BottomSheet / Dialog** | Surface-1, radius 26 top corners, drag handle 38×4, scrim 60%. Destructive dialogs use danger button as primary. |
| **EmptyState** | Line-art pitch illustration, title, one-sentence body, one CTA. |
| **Skeleton** | Surface-2 blocks with 1.2s shimmer; board shows 3 card skeletons. |
| **StatCard / Ring** | 124dp ring, conic orange arc for win rate; tabular values; `overline` labels. |
| **ResultPill** | 26dp rounded square: `W` orange tint, `L` red tint, `D` yellow tint. |
| **OverlayBubble** | 58dp circle, Arc mark (orange tile), status badge glyph, 4dp orange halo; idle alpha .78. |
| **OverlayPanel** | 26dp radius, `rgba(12,24,48,.95)` (surface-1 navy) + 22dp blur, 1dp `rgba(255,255,255,.14)` border, drag handle, header, scroll body, sticky primary CTA. |

---

## 5. Screen specifications

### 5.1 Onboarding & profile setup

**A. Welcome**
- Centered Arc mark; headline “Find your next 1v1.”; sub “Match with players on your platform, run Best-of-3 and Best-of-5 series, and swap room codes without leaving eFootball.”
- Three value rows (icons): Find 1v1 opponents · Single, Bo3, Bo5 series · In-game code panel.
- Age confirmation checkbox (“I meet the minimum age required in my region”).
- Disclaimer card: “Arc is an independent companion app. Not affiliated with Konami or eFootball.”
- Buttons: “Continue with Google” (primary), “Continue with email” (secondary).
- Links: Terms · Privacy.

**B. Profile setup** (after first sign-in)
- Avatar picker (initials or photo), Display name, @handle (live availability check, inline error “That handle is taken”).
- **Platform ecosystem** required: Mobile (selected), Console and PC shown disabled with “Coming soon”. Helper warning: “Friend Match only works between players on the same platform.”
- Region dropdown, Languages multi-select (chips).
- Optional eFootball display name with helper: “Only visible to friends and match participants. Arc never asks for your Konami account.”
- CTA “Start playing”. Error states inline; offline shows retry banner.

### 5.2 Play — Room Board

```
┌──────────────────────────────────────┐
│ 9:41                          ▮▮▮ ▰ │
│ [A]  ARC·            [friends] [bell]│
│ Find a 1v1                  [＋ Create]│
│ Mobile · same platform only          │
│ ┌────────────────┬─────────────────┐ │
│ │   ● Rooms      │    Requests     │ │
│ └────────────────┴─────────────────┘ │
│ (All formats)(Single)(Best of 3)(…)  │
│ ┌──────────────────────────────────┐ │
│ │ (Y) Youssef M. ✓10+  [BO3·F2]    │ │
│ │     @youssef · Mobile            │ │
│ │ (Dream Team)(6 min)(ET)(Pens)…   │ │
│ │ ⏱ 12:48 ▓▓▓▓▓▓▓▓░░░      [ Join ]│ │
│ └──────────────────────────────────┘ │
│ ┌──────────────────────────────────┐ │
│ │ (K) Kenji T.  [BO5·F3] 🔒        │ │
│ │     …                            │ │
│ └──────────────────────────────────┘ │
│ ● Play   ○ Lobby   ○ Matches  ○ Stats│
└──────────────────────────────────────┘
```

- **Header:** Arc mark; title “Find a 1v1” + context line; friends icon (badge = pending requests); bell (unread dot). Create CTA is a tonal-orange pill `＋ Create` in the header (or `Post request` on the Requests tab) — no FAB overlapping cards.
- **Segmented:** Rooms | Requests.
- **Filters:** horizontal chips `All formats · Single · Best of 3 · Best of 5` + filter icon opens a sheet for team type, region, language, password-free only.
- **Rooms cards:** as component spec. Tapping the card opens a **Listing Detail sheet** (full rules, host mini-profile, “Join room” sticky CTA). Tapping **Join** on the card acts directly with an idempotency key.
- **Requests cards:** owner + format chip + “Looking for a host” tag + rule tags + TTL + **Accept** tonal button. Tapping opens Request Detail sheet explaining “{name} hosts by default and creates the room in eFootball.”
- **States:** 3-card skeleton; empty state (“No open 1v1 rooms on Mobile right now. Create one or post a match request — we'll notify you when someone's ready.” with two CTAs); offline banner + cached list; `ROOM_FULL` → card slides out + snackbar; `ROOM_EXPIRED` → card removed; join in-flight → button spinner, all other Joins disabled.
- **Data:** `list_room_listings` / `list_match_requests` DTOs; never any code field. TTL ticks locally from `expires_at`, isolated per card.

### 5.3 Create chooser, Create Room wizard, Create Request

**Create chooser (bottom sheet):**
- Option 1 (primary card): **“I already have a room”** — “Post your 8-digit Match Room No. It stays hidden until someone joins.” → wizard.
- Option 2: **“I need an opponent”** — “Post a request and let someone host the room.” → Create Request.
- Note: “You can only be in one lobby at a time.”

**Create Room — 3 steps** (progress bar; title “Create room”, subtitle “Step 2 of 3 · Rules”):

1. **eFootball setup** — numbered instructions with line-art: `Match → Friend Match → Create 1 vs 1 Match Room → set the agreed rules → copy the 8-digit Match Room No.` Reminder: “Keep eFootball open — you'll enter the code in Arc after someone joins.” CTA “I have the code”.
2. **Rules** (wireframe below):
   - Info banner: “These settings must match the room you create in eFootball.”
   - **Series format** — three selectable cards: Single (1 game) · Best of 3 (First to 2) · Best of 5 (First to 3). Selected card = orange border, 8% orange fill, check badge.
   - Team type segmented: Dream Team | Authentic.
   - Match length stepper (eFootball minutes).
   - Extra time toggle; Penalty shootout toggle.
   - Max substitutions stepper (0–5).
   - Room password toggle + field (helper: “Shared only with your opponent”).
   - Region & language row → picker sheet.
   - Listing closes in: TTL chips `5 · 10 · 15 · 30 min` (default 15), laid out in a responsive `FlowRow`; each label uses one line (`maxLines = 1`, no soft wrap) so “30 min” never breaks vertically.
3. **Code & publish** — platform confirmation card (“Mobile — only Mobile players can join”); 8-digit CodeInput with Paste and numeric keypad; summary of rules; optional Preview; **Publish listing**. Errors inline: `INVALID_CODE` → “Room codes are 8 digits — check the Match Room No. in eFootball.”; `RATE_LIMITED` → inline cooldown copy. Success → listing detail sheet “Your listing is live” with countdown + “View on board”.

```
┌──────────────────────────────────────┐
│ ‹  Create room · Step 2 of 3     ✕   │
│ ▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓░░░░░░░░░             │
│ ⓘ These settings must match your room│
│ SERIES FORMAT                        │
│ ┌────────┬──────────┬──────────┐     │
│ │ Single │ Best of 3│ Best of 5│     │
│ │ 1 game │ First to 2│ First to 3│   │
│ └────────┴────✓─────┴──────────┘     │
│ Team type        [Dream Team|Auth.]  │
│ Match length             [−  6  +]   │
│ Extra time                   (●)     │
│ Penalty shootout             (●)     │
│ Max substitutions        [−  3  +]   │
│ Room password                ( )     │
│ Region & language      Global·EN ›   │
│ Listing closes in   (5)(10)(15)(30)  │
│ ┌──────────────────────────────────┐ │
│ │            Continue              │ │
│ └──────────────────────────────────┘ │
└──────────────────────────────────────┘
```

**Create Request:** same rules step (no eFootball-setup step, no code), TTL default 30 min, subtitle “Step 2 of 2 · Rules”, CTA “Post request”. Confirmation sheet: “Your request is live for 30 minutes.”

### 5.4 Match Lobby

```
┌──────────────────────────────────────┐
│ ‹  Match Lobby                   ⋯   │
│ ● Ready check      ⏱ 4:32 left       │
│ ┌──────────────────────────────────┐ │
│ │ BEST OF 3 · FIRST TO 2   G2 of 3 │ │
│ │ ●  ◉  ○                          │ │
│ │ (Y) You   1 : 0   Kenji T. (K)   │ │
│ └──────────────────────────────────┘ │
│ ┌───────────────┬──────────────────┐ │
│ │ (Y) You       │ (K) Kenji T.     │ │
│ │ ○ Not ready   │ ○ Not ready      │ │
│ └───────────────┴──────────────────┘ │
│ ① Play ── ② Code ── ③ In room ── ④ ⚽│
│ Rules (Dream Team)(6 min)(ET)(Pens)  │
│ Quick chat (Ready)(One moment)(GG)   │
│ ┌──────────────────────────────────┐ │
│ │        ▶  PLAY                   │ │
│ │ Opens eFootball + your match panel│ │
│ └──────────────────────────────────┘ │
│ Both players tap Play · 5:00 window  │
└──────────────────────────────────────┘
```

- **Header:** back (to Play; session stays active), title “Match Lobby”, overflow: Host controls (host), Invite a friend, Report, Block, Leave lobby.
- **Status row:** StatusPill + deadline countdown (`ready_check` 5 min).
- **SeriesScoreboard:** always visible from game 1; for Single it collapses to “Single match” + score.
- **Player tiles:** status reflects participant state — Not ready / Ready / In eFootball / In room / Playing.
- **Flow strip:** 4-step indicator (Play → Code → In room → Kick-off) with the current step in orange; gives first-timers a mental model.
- **Rules:** tag wrap from the session rules snapshot; host tile carries a crown badge; join method shown (“Room code” or “In-game invite”).
- **Quick chat:** preset chips; incoming messages render as a compact stack above the chips with sender initials; rate-limited; empty until first message.
- **Play button states:**
  - Default: 60dp orange **▶ Play** (navy-ink label), subtitle “Opens eFootball + your match panel”.
  - After you tap (opponent hasn't): disabled tonal state “Waiting for {name}…” with spinner + “Nudge” text button (sends “Ready” quick chat).
  - Both tapped → transitions to `launching`: full-width state “Opening eFootball…” with a 1.5s progress, then the app backgrounds into eFootball and the overlay bubble appears. If launch fails / eFootball missing → dialog per §7.
- **Fallback code card** (shown in `code_exchange` when the overlay is unavailable/denied, or as a secondary reveal in-app): masked `•••• ••••` + **Reveal** (rate-limited) → CodeDisplay with Copy, 30s auto-hide bar, password row, instructions “eFootball → Friend Match → Search Match Room”, and **I'm in the room** toggle. In-memory only; auto-hides when the app backgrounds.
- **State variants:**
  - `launching`: “Opening eFootball…” + “Panel is ready” + secondary “Open eFootball manually” (in case auto-launch is blocked).
  - `code_exchange` (host, in-app): same host code-entry form as the overlay host panel.
  - `in_progress`: StatusPill LIVE + elapsed timer + “Record result” secondary CTA; Play area replaced by a compact “Game in progress” card.
  - `between_games`: confirmed score + updated pips; host sees **Create next room** primary (opens host code entry for game N+1); joiner sees “Waiting for {name} to create the next room” with spinner + nudge.
  - `completed`: auto-navigates to Series Complete; lobby remains in back stack as read-only.
  - `cancelled` / `abandoned` / `expired`: centered state card with reason, confirmed games note (“Confirmed games still count toward your stats”), and “Back to Play”.
  - Reconnecting: top banner “Reconnecting… your slot is held for {seconds}” and all mutating buttons disabled until the session refetches.
- **Confirm dialogs:** Leave (host: “Leaving ends the series. Confirmed games still count.”; joiner: “You'll give up your slot.”), Close lobby, Remove player (host, pre-code), Report (category list + optional details), Block (“You won't see each other on Arc or in matches.”).

### 5.5 Overlay permission onboarding

Bottom sheet shown on the first **Play** tap, before the system permission dialog:

- Illustration: abstract pitch with the 58dp bubble and a small panel.
- Title: **“Keep the code in reach”**
- Bullets:
  - Enter or copy the room code without leaving eFootball.
  - Record and confirm results between games.
  - **Arc never reads your game screen.** It only draws its own small panel.
- Primary: **Enable floating panel** → `ACTION_MANAGE_OVERLAY_PERMISSION`.
- Secondary text button: **Use in-app code card instead**.
- On Android 13+, the foreground-service notification permission is requested right after with a one-line rationale.
- Return states:
  - Granted → brief success sheet “You're set — your panel will appear over eFootball.” Auto-continues the Play flow.
  - Denied → “No overlay? No problem. The lobby will show the code — you'll switch to eFootball manually.” Session continues.
- Profile → Settings shows an **Overlay panel** row with status (Enabled / Off) and a Manage action; never prompted at app launch.

### 5.6 In-game overlay widget

See §6 for the full state matrix and window rules.

#### Collapsed bubble

- 58dp circle; Arc mark; status badge (22dp circle, top-right) with a **glyph** (not just color): clock = waiting, key = code ready, edit = host must enter code, flag = result/confirm, play = live, trophy = series done.
- Halo ring: neutral (waiting) / orange (your action or code ready) / yellow (pending confirm) / cyan pulse (live).
- Draggable anywhere within safe bounds; snaps to nearest side edge on release; position remembered (not a secret); never opens over the center of the screen; idle alpha .78; 48dp minimum touch target (visual 58dp).
- Tap → expand panel (haptic). TalkBack: custom actions “Expand panel” and “End session”; long-press opens a 2-item menu (Minimize / End session).

#### Expanded panel — shared chrome

- Width: `min(340dp, screenWidth − 32dp)`; max height: 72% portrait / 60% landscape; content scrolls; radius 26dp; 95% opaque navy surface (`rgba(12,24,48,.95)`) + blur; 1dp light border; shadow; **FLAG_SECURE**.
- Top: drag handle; header row: Arc mark (24dp) + “Arc · Best of 3 · Game 2 of 3” + “You 1 – 0 Kenji T.”; actions: minimize (chevron-down) and overflow (End session, Report, Block).
- Body: state content. Footer: one primary CTA (50dp) + optional text link.
- Auto-collapse after 15s idle (timer pauses while typing or scrolling); a pending confirm state shows the countdown on the bubble badge.
- Touches outside the panel pass through to eFootball (`FLAG_NOT_TOUCH_MODAL`); panel is user-positioned and remembers side/top offset per session.

#### Host view — code entry (`launching` / `between_games` before share)

```
┌────────────────────────────────────┐
│ ══  [A] Arc · Bo3 · Game 2   ▾  ⋯ │
│         You 1 – 0 Kenji T.         │
│ 1  eFootball → Match → Friend Match│
│ 2  Create 1 vs 1 Match Room        │
│ 3  Rules: 6 min · ET · Pens · 3subs│
│ MATCH ROOM NO.            [⧉ Paste]│
│ [4][7][2][0]  [3][1][9][5]         │
│ ＋ Add room password (optional)     │
│ ┌────────────────────────────────┐ │
│ │ 🔑 Share code                  │ │
│ └────────────────────────────────┘ │
│        Invite in-game instead      │
│    🛡 Arc can't see your game screen│
└────────────────────────────────────┘
```

- Checklist is 3 compact rows; the rule line reflects the session snapshot (read-only — no mid-series changes).
- CodeInput: 8 boxes, Paste primary path, numeric keypad; Share disabled until 8 digits. `set_game_code` errors: `INVALID_CODE` inline shake + copy; `RATE_LIMITED` → “Too fast — try again in {n}s”.
- After sharing → **host waiting/start view**:
  - Rows: “Code shared ✓” (green) · “{name} in room ○/✓”.
  - **Start game** primary, enabled when both are in room (host override allowed per RPC, show helper “You can start without waiting”).
  - Quick chat chips; “Edit code” text button; “Record result” appears once `in_progress`.
- In `in_progress`: compact LIVE header, elapsed timer, **Record result** primary, quick chat.

#### Joiner view — waiting

- Animated three-dot pulse; title “Waiting for the host to share the code…”; sub “The panel will light up the moment it's ready.”
- Mini instructions card: “Meanwhile in eFootball: Match → Friend Match → Search Match Room.”
- “Nudge host” text button (sends a quick chat; rate-limited).

#### Joiner view — code ready

```
┌────────────────────────────────────┐
│ ══  [A] Arc · Bo3 · Game 2   ▾  ⋯ │
│         You 0 – 1 Kenji T.         │
│ ✓ Host shared the room code        │
│ ┌────────────────────────────────┐ │
│ │ MATCH ROOM NO.        ⏱ 30s    │ │
│ │   4 8 2 0  3 1 9 5             │ │
│ │   Password 2468        [copy]  │ │
│ │   ▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓░░░░  (hide)  │ │
│ └────────────────────────────────┘ │
│ ┌────────────────────────────────┐ │
│ │ ⧉ Copy code                    │ │
│ └────────────────────────────────┘ │
│ eFootball → Friend Match →         │
│ Search Match Room → paste the code │
│ ┌────────────────────────────────┐ │
│ │ ✓ I'm in the room              │ │
│ └────────────────────────────────┘ │
│ 🛡 Hidden after 30s · screenshot-safe│
└────────────────────────────────────┘
```

- Code card: orange-tinted, 34sp tabular code grouped `4 4`; optional password row with its own copy; auto-hide bar (30s) and numeric countdown; after hiding → “Code hidden — tap to reveal (3 left)” (rate-limit aware).
- **Copy code** primary: copies digits only, 1.5s “Copied ✓” state, haptic; toast not needed. Collapsing or backgrounding clears the visible code.
- **I'm in the room** secondary: marks `in_room`; once both are in room, host's Start game enables and joiner sees “Waiting for the host to start…” with a subtle spinner. If host starts, joiner sees LIVE.
- If the host updates the code mid-exchange: panel flips to the new code with a “Host updated the room code” banner and a fresh 30s auto-hide.

#### Result entry (both roles, `in_progress`)

```
┌────────────────────────────────────┐
│ ══  [A] Game 2 result        ▾  ⋯ │
│         Best of 3 · 1–0            │
│ ┌───────────────┬────────────────┐ │
│ │     (Y)       │      (K)       │ │
│ │     You       │   Kenji T.     │ │
│ │  [−  3  +]    │   [−  2  +]    │ │
│ └───────────────┴────────────────┘ │
│ QUICK PICK  [ I won | Draw | Opp. ]│
│ ┌────────────────────────────────┐ │
│ │ 🏳 Report result               │ │
│ └────────────────────────────────┘ │
│ 🛡 Kenji confirms within 10 min    │
└────────────────────────────────────┘
```

- Uses “You” and opponent name; client maps You = home for host, You = away for joiner when calling `report_game_result`.
- Steppers 0–99 with ±; Quick pick sets both scores sensibly (I won → 1–0 if 0–0; Draw → equal; Opponent won → 0–1) and stays in sync with steppers.
- Submit → **waiting view**: “You reported 3–2 · Waiting for Kenji to confirm” + 10:00 countdown + “Cancel report” text button (allowed until confirmed; returns game to `in_progress`).
- **Confirm view** (opponent): “Kenji reported 3–2” + score card + 9:42 countdown + **Confirm result** (orange) + **Dispute** (danger ghost). Note: “Only confirmed results count toward the series and stats.”
- **Dispute sheet:** “Results need both players to agree. Replay the game or end the series — this game won't count.” → **Replay game** (game voided, same game number) / **End series** (host closes; unconfirmed excluded).
- **Timeout/void:** “No confirmation in time — this game was voided. Replay game 2?” (both see; host gets primary Replay).

#### Between games

- Confirmed result card (e.g., “Game 2 confirmed · You lead 2–0”), updated pips, series score.
- Host: **Create next room** primary → instructions + host code entry for game N+1 (same components; game counter increments). Joiner: waiting state “Waiting for Kenji to create game 3…” + nudge.
- If the series is decided or `max_games` reached → **Series end** view.

#### Series end

- Headline: “You win the series 2–1” / “Series drawn 1–1” / “Kenji wins the series 2–1”; overline `SERIES WON / LOST / DRAWN`.
- Compact game list (W/L/D pills + scores + status).
- Primary **Back to Arc** (opens the in-app Series Complete screen; overlay service stops); secondary **Done** (dismiss overlay, same stop).

### 5.7 Series Complete (in-app)

- Orange radial glow top; trophy tile; overline “Series won”; `display-xl` “You win 2–1”; sub “Best of 3 · vs Kenji T. · Dream Team”.
- Games card: rows `ResultPill` + “Game N” + status (“Confirmed” / “Not counted — void”) + tabular score.
- Stats delta card: “+1 series win · +2 game wins · +6 goals” (only confirmed games; computed server-side, UI displays the DTO).
- Actions: **Back to Play** (primary), **Add Kenji as friend** (secondary; hidden if already friends), Report (ghost). Rematch is post-MVP and omitted at launch.
- Note: “Saved to both players' stats.”

### 5.8 Matches (History) & Series detail

- **Active card** at top when a session is live: LIVE pill, format, “Game 2 of 3”, score, **Resume**.
- **Filters:** chips `All · Single · Best of 3 · Best of 5`.
- **Grouped by month.** Row: ResultPill, headline “Won 2–1 · Best of 3”, sub “vs Kenji T. · Today · Dream Team”, chevron.
- Tapping a row expands in place to show per-game lines (`Game 1 · W 3–2`, `Game 2 · L 1–2`, `Game 3 · W 2–0`); void/disputed games show “Not counted” in muted text with an info icon.
- **Series detail screen:** same header + scoreboard + games list + actions (Add friend, Report). Opponent row → **Head-to-head**.
- **Empty state:** “No matches yet. Once you and an opponent confirm a result, it shows up here.” + CTA “Find a 1v1”.
- Loading: 4 row skeletons. Error: retry banner.

### 5.9 Head-to-head

- Header: opponent avatar, name, @handle; “2 series · 5 games played”.
- Big record row: series `2–1` (W–L, draws noted if any), games `W–L–D`.
- Last 5 results as pills with scores and dates.
- Empty state if no confirmed games: “No confirmed games against this player yet.”

### 5.10 Stats

```
┌──────────────────────────────────────┐
│ Stats                     🔒 Private │
│ ┌───────────────┬──────────────────┐ │
│ │   ● Series    │     Games        │ │
│ └───────────────┴──────────────────┘ │
│ ┌──────────────────────────────────┐ │
│ │  ╭─────╮    SERIES RECORD        │ │
│ │  │ 60% │    12 W · 3 D · 5 L     │ │
│ │  ╰─────╯    20 series played     │ │
│ │             Games: 41W·6D·9L     │ │
│ └──────────────────────────────────┘ │
│ ┌───────────────┬──────────────────┐ │
│ │ CURRENT STREAK│ GOALS            │ │
│ │ 🔥 3  Best 6  │ 96 : 61          │ │
│ └───────────────┴──────────────────┘ │
│ BY FORMAT                            │
│ Single     ▓▓▓▓▓▓▓░░  7W·2D·2L       │
│ Best of 3  ▓▓▓▓▓▓░░░  4W·1D·2L       │
│ Best of 5  ▓▓▓▓▓░░░░  1W·0D·1L       │
│ RECENT FORM  (W)(W)(L)(W)(W)         │
│ HEAD-TO-HEAD                         │
│ (K) Kenji T.   2–1              ›    │
└──────────────────────────────────────┘
```

- **Privacy:** `Private` pill in the app bar; footer note “Only you can see your stats. Public profiles are opt-in.” Reliability/no-show counters never appear here.
- **Segmented Series | Games** switches the ring and the W-D-L headline (games view also shows goals).
- **Ring:** 124dp, orange arc, 60% for 12W·3D·5L (win rate = wins ÷ played). Numbers always come from `get_my_stats`.
- **By format:** horizontal bars (win rate) + compact record text; **Recent form:** last 5 confirmed games as W/L/D pills.
- **Head-to-head list:** most-played opponents, series record, tap → H2H screen.
- **Empty state:** “No confirmed matches yet. Play your first 1v1 and your stats will start here.” + CTA.
- Loading: ring skeleton + card skeletons.

### 5.11 Profile, Friends & Settings

- **Profile:** avatar + display name + @handle; platform badge (Mobile); region/languages; eFootball display name row (lock icon, “Visible to friends and participants”); Stats preview card → Stats; Friends row → Friends; Settings list.
- **Settings:** Notifications (per-category toggles + quiet hours), Overlay panel (status + Manage), Privacy (public stats toggle — disabled with “Coming soon” at MVP), Blocked users, Safety & disclaimer (“Arc is not affiliated with Konami or eFootball”), Terms & Privacy, Sign out, Delete account (danger, confirm dialog).
- **Friends:** segmented `Friends · Requests`; rows with avatar/name/handle + online-ish last-seen? (no presence at MVP) + **Invite to lobby** (enabled only when a lobby has an open slot) or overflow (Remove friend, Block); **Add friend** field by @handle; incoming requests Accept/Decline.
- **Recent opponents** section in Friends with “Add friend” / “Invite to rematch” (rematch post-MVP; show Add friend only).

### 5.12 Notifications & deep links (UI behavior)

- Heads-up push: generic title/body from the matrix in the feature spec; **no codes**. App icon monochrome.
- Cold start from a deep link: splash → resolve entity via RPC → destination, or a friendly **Unavailable** screen (“This match isn't available.” / “You're not part of this lobby.”) with “Back to Play”. Never reveal block state.
- `?overlay=1`: opens Lobby, then arms the overlay if permission exists; otherwise shows the fallback code card.
- Foreground on the same entity → suppress the push; show an in-app snackbar instead.

---

## 6. Overlay widget — complete state matrix

| Session / game state | Role | Bubble glyph + halo | Panel content | Primary CTA |
|---|---|---|---|---|
| `ready_check` (not launched yet) | both | hidden (overlay not started) | — | — |
| `launching`, code not set | host | edit · yellow | Checklist + CodeInput + password + “Invite in-game instead” | **Share code** (disabled < 8 digits) |
| `launching` / `code_exchange` | joiner | clock · neutral | Waiting pulse + instructions + Nudge host | — (text link) |
| `code_exchange` | host | key · orange | “Code shared ✓” + join status + Start game | **Start game** (enabled when both in room) |
| `code_exchange` | joiner | key · orange | CodeDisplay + auto-hide + Copy + instructions + I'm in room | **Copy code** |
| `in_progress` | both | ball · cyan pulse | LIVE + elapsed + Record result | **Record result** |
| `awaiting_confirm` (you reported) | reporter | clock · yellow | “Waiting for {name}” + countdown + Cancel report | — |
| `awaiting_confirm` (opponent reported) | confirmer | flag · yellow | Reported score + countdown | **Confirm result** (secondary: Dispute) |
| `disputed` | both | flag · red | Dispute explanation | **Replay game** (secondary: End series) |
| `between_games` (series not done) | host | edit · violet | Confirmed result + pips + “Create next room” | **Create next room** |
| `between_games` | joiner | clock · violet | Confirmed result + pips + “Waiting for host…” | — (Nudge) |
| `completed` | both | trophy · orange | Final headline + game list | **Back to Arc** |
| `cancelled` / `abandoned` / `expired` | both | x · neutral | Reason + “Confirmed games still count” | **Dismiss** (stops overlay) |
| offline / reconnecting | both | clock · neutral | “Reconnecting…” + retry; actions disabled | Retry |

### Window & privacy rules (visual contract)

- `TYPE_APPLICATION_OVERLAY`; bounded `WRAP_CONTENT`; `FLAG_NOT_TOUCH_MODAL`; `FLAG_SECURE`; `FLAG_NOT_FOCUSABLE` when collapsed.
- Overlay is hidden while Arc is foreground and shown only in `launching`, `code_exchange`, `in_progress`, `between_games`.
- Code lives in memory only; cleared on collapse, session end, logout; never in the service notification, recents thumbnail, logs, previews, or analytics.
- No AccessibilityService, no MediaProjection/screen capture; UI copy states “Arc can't see your game screen.”
- Panel never covers the full screen; default dock top-right (below status bar), remembered per user; bubble defaults to the right edge at ~65% height.

---

## 7. Feedback, empty & error states

| Trigger | Treatment | Copy |
|---|---|---|
| Board loading | 3 card skeletons | — |
| Board empty | EmptyState + 2 CTAs | “No open 1v1 rooms on Mobile right now. Create one or post a match request — we'll notify you when someone's ready.” |
| `ROOM_FULL` | Card exits + snackbar | “Someone just took the last slot. Check other open rooms.” |
| `ROOM_EXPIRED` | Card removed + snackbar | “This room closed. The host may have started or left.” |
| `PLATFORM_MISMATCH` | Inline banner in detail sheet | “Friend Match only works on the same platform. This room is Mobile only.” |
| `BLOCKED` | Generic unavailable sheet | “This room isn't available.” |
| `ALREADY_IN_SESSION` | Dialog with 2 actions | “You're already in a lobby. Leave it to join another.” → Go to lobby / Stay |
| `REQUEST_TAKEN` | Card removed + snackbar | “Someone just accepted this request. Check other requests.” |
| `CODE_NOT_SHARED` | Joiner waiting state | “Waiting for the host to share the room code.” |
| `INVALID_CODE` | Inline field error + shake | “Room codes are 8 digits — check the Match Room No. in eFootball.” |
| `RATE_LIMITED` | Inline / snackbar | “You're doing that too fast. Try again in {retry_after}s.” |
| `NOT_READY` | Start button disabled + helper | “Waiting for {name} to enter the room.” |
| `INVALID_STATE` | Toast + auto-refetch | “This match moved on. Refreshing…” |
| Host timeout (no code in 10 min) | Lobby state card | “The host didn't share a code in time. You can leave and post your own request.” |
| eFootball missing | Dialog | “We couldn't find eFootball on this device. Install it from the Play Store, then tap Play again.” |
| Overlay denied | Sheet + fallback | “No overlay? No problem. The lobby will show the code — you'll switch to eFootball manually.” |
| Offline / reconnect | Top banner, actions paused | “Reconnecting… your slot is held for {seconds}.” |
| Confirm timeout | Result card → void | “No confirmation in time — this game was voided. Replay game 2?” |
| Disputed | Dispute sheet | “Results need both players to agree. Replay the game or end the series — this game won't count.” |
| Series end | Complete screen | “You win the series 2–1” / “Series drawn 1–1” |
| Copy code success | Button state + haptic | “Copied ✓” |
| Code hidden | Card state | “Code hidden — tap to reveal ({n} left)” |

---

## 8. Accessibility

- **Contrast:** body text ≥ 4.5:1; large numerals ≥ 3:1. Electric Orange `#FF6B00` on Deep Navy `#060D1C` is ≈ 6.8:1; Cool Grey `#B8C4D9` on the canvas is ≈ 11:1 and `#7A8BA8` is ≈ 5.6:1. Use Deep Navy `#060D1C` ink on orange fills (≈ 6.8:1); **never white text on orange** (≈ 2.86:1, fails body-text AA). Light-theme text uses contrast-safe `-text` variants.
- **Touch targets:** ≥ 48dp everywhere, including overlay bubble (58dp), code boxes (46dp tall), steppers (30dp visual with 48dp hit area).
- **Not color-only:** status = glyph + label + tone; pips have text equivalents; TTL has text + bar. Orange (action/win) vs yellow (pending/draw) are also separated by icon and label, never hue alone.
- **TalkBack:** code boxes labeled “Digit 1 of 8”; masked code “Room code hidden, double tap to reveal”; countdowns announce rounded minutes and update politely (no per-second chatter); score changes announced via live region (“Game 2 confirmed. You lead 2–0.”); bubble custom actions Expand / End session (drag is not the only path).
- **Text scaling:** in-app supports up to 200% with reflow/scroll; overlay panel supports 130% and scrolls; code digits scale down only if needed, never below 24sp.
- **Motion:** respect `reduce motion`; pulses become static rings; sheets fade.
- **Focus order:** header → status → scoreboard → players → rules → quick chat → Play → footer.
- **Haptics** complement, never replace, visual feedback.

---

## 9. Localization & adaptation

- All strings in `strings.xml`; no concatenated sentences; plurals via resources; RTL mirroring (pips, chevrons, code grouping stay LTR for digits).
- Numbers, timers, and scores use locale-aware formatting; codes always `1234 5678` LTR.
- **Layouts:** compact 360dp → 430dp phones; landscape lobby uses two-column (scoreboard left, Play right); foldables/tablets cap content at 600dp and center; overlay panel max width 360dp.
- Date labels: “Today”, “Yesterday”, else locale medium date.
- Region/language lists come from remote config; launch set per owner decision.

---

## 10. Compose handoff

### File map (additions to the v0.2 task breakdown boundaries)

```
apps/android/app/src/main/java/app/arc/
├─ ui/theme/        Color.kt · Type.kt · Shape.kt · Spacing.kt · Motion.kt · ArcTheme.kt
├─ ui/components/   ArcButton · Segmented · Chip · Tag · FormatChip · StatusPill
│                   ListingCard · PlayerTile · SeriesScoreboard · Pips · ResultPill
│                   CodeInput · CodeDisplay · Countdown · Stepper · Toggle · QuickChat
│                   BottomSheet · Dialog · Banner · EmptyState · Skeleton · StatCard · Ring
├─ ui/icons/        ArcIcons.kt
├─ features/onboarding/ · auth/ · profile/ · friends/
├─ features/match-hub/       (board, filters, listing detail sheet)
├─ features/create-room/     (chooser, wizard, request)
├─ features/lobby/           (lobby + state sections + fallback code card)
├─ features/overlay-onboarding/
├─ features/history/ · stats/ · head-to-head/
├─ features/safety/          (report/block sheets)
└─ overlay/ui/      OverlayBubble · OverlayPanel · HostCodeEntry · JoinerCodeCard
                    OverlayWaiting · OverlayResultEntry · OverlayConfirm · OverlayDispute
                    OverlayBetweenGames · OverlaySeriesEnd · OverlayTheme
```

### Token sample

```kotlin
// ui/theme/Color.kt — v0.4 brand palette (orange / navy / white-grey)
object ArcColors {
    val Bg = Color(0xFF060D1C); val Surface1 = Color(0xFF0C1830)
    val Surface2 = Color(0xFF132342); val Surface3 = Color(0xFF1B3057)
    val Line = Color(0xFF1B3057); val LineStrong = Color(0xFF7A8BA8)
    val Text = Color(0xFFFFFFFF); val Text2 = Color(0xFFB8C4D9); val Text3 = Color(0xFF7A8BA8)
    val Orange = Color(0xFFFF6B00); val OrangeInk = Color(0xFF060D1C)
    val Cyan = Color(0xFF49D6FF); val Yellow = Color(0xFFFFD60A)
    val Green = Color(0xFF39D98A); val Red = Color(0xFFFF5D6C); val Violet = Color(0xFFA493FF)
}
```

- **Rename migration:** `Lime → Orange`, `LimeInk → OrangeInk`, `Amber → Yellow` (and light-theme `LimeText → OrangeText`, `AmberText → YellowText`). Components reference tokens only — no feature-code changes beyond the rename.
- Wrap the app in `ArcTheme` (Material 3 scheme derived from these tokens; **dynamic color disabled**).
- The overlay window has no Activity theme: wrap the `ComposeView` in `OverlayTheme` (same tokens, forced dark, `LocalInspectionMode` safe previews).
- `enableEdgeToEdge()`; consume `WindowInsets.statusBars` in app bars and `navigationBars` in bottom nav/footers.
- Fonts: Sora + Inter in `res/font`; `FontFamily(Font(R.font.sora_semibold, FontWeight.SemiBold), …)`; fallback `FontFamily.SansSerif`.
- Previews: one `@Preview` per state in this document using fake data and codes `0000 0000` only.

### Test tags (for Agent 6/7 UI + instrumentation tests)

`board_listing_card`, `join_button`, `accept_button`, `create_cta`, `filter_chip`, `series_format_option`, `code_input`, `code_digit_1..8`, `publish_listing`, `play_button`, `series_scoreboard`, `player_tile`, `quick_chat_chip`, `reveal_code_button`, `copy_code_button`, `in_room_button`, `overlay_bubble`, `overlay_panel`, `overlay_code_input`, `overlay_share_code`, `overlay_copy_code`, `overlay_in_room`, `overlay_start_game`, `overlay_report_result`, `overlay_confirm_result`, `overlay_dispute`, `overlay_minimize`, `overlay_end_session`, `stats_ring`, `history_row`, `result_pill`.

### UI definition of done (for Agent 4 issues #8–#14)

- [ ] Every state listed in §5/§6 implemented and previewable.
- [ ] No hardcoded colors/typography in feature code — tokens only; v0.4 Arc palette applied everywhere (no stale v0.2/v0.3 swatches, lime, or amber remnants).
- [ ] TalkBack labels and live regions per §8; 48dp targets; 200% font scale checked.
- [ ] No code/password in previews, logs, screenshots, notifications, or saved state.
- [ ] Reduced motion respected; RTL preview checked.
- [ ] Overlay expand renders < 100 ms; board 500+ items stays at 60 fps (Agent 5).
- [ ] Error copy matches §7 exactly (localized via resources).
- [ ] Contrast spot-checked with a tool on final renders (orange-on-navy, ink-on-orange, `-text` tokens on light).

### Mapping to existing issues

| Issue | Screens/components covered |
|---|---|
| #8 Match Hub + Room Board | Play, ListingCard, Request card, filters, detail sheets, empty/error |
| #9 Create Room + Requests | Chooser sheet, wizard steps 1–3, Create Request, CodeInput |
| #10 Match Lobby | Lobby all states, SeriesScoreboard, PlayerTile, Play, fallback CodeDisplay, quick chat, dialogs |
| #11 Overlay onboarding | Rationale sheet, settings status row, fallback messaging |
| #12 Overlay widget UI | Bubble, panel chrome, host/joiner/result/confirm/dispute/between/end views |
| #13 History & Stats | Matches, Series detail, H2H, Stats, Series Complete (with #10) |
| #14 Guards, safety, friends, a11y | Unavailable screens, report/block sheets, Friends, Profile/Settings, a11y pass |
| #15 Performance | Board virtualization visuals, avatar caching, countdown isolation |
| #16 Overlay service | Window flags, sizing, bubble snap, IME/code-entry spike |

---

## 11. UI review checklist & open questions

1. **Primary accent — resolved to brand:** Electric Orange `#FF6B00` on Deep Navy `#060D1C`; the palette is fixed for v0.4. Navy ink `#060D1C` on orange is ≈ 6.8:1; never use white text on orange.
2. **Fonts:** approve bundling Sora + Inter (OFL, ~150 KB) vs. system default?
3. **Theme scope at launch:** dark-only, or dark + light in the first release? (Tokens for both are defined; recommend dark-first, light if cheap.)
4. **Bottom nav:** 4 tabs — Play · Lobby · Matches · Stats — with Friends/Profile in the header. OK?
5. **Create CTA placement:** header pill instead of a FAB (keeps cards and Join buttons unobstructed). OK?
6. **Overlay default dock:** panel top-right, bubble right edge ~65% height; position remembered per user. OK?
7. **Draw pip color:** signal yellow `#FFD60A` for a drawn game in the series pips (alongside the `D` label), distinct from orange wins. OK?
8. **Series Complete CTA:** “Back to Play” + “Add friend” at launch; Rematch deferred to post-MVP. OK?
9. **Age gate copy** and minimum age per target store/region.
10. **Stats privacy:** owner-only at launch with the `Private` pill; public opt-in post-MVP. Confirm.
11. **Warning tone shift:** v0.2 amber `#FFB224` sat too close to brand orange and risked confusion with primary CTAs; moved to signal yellow `#FFD60A` for pending/warning/draw. Approve, or provide a brand-approved warning color?
