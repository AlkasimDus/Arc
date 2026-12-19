# Stage 5 — eArena Design System

**App:** eArena (eFootball Companion App)
**Version:** Approved 2026-12-16 (PO decisions: light theme default; logo kept, IP revisit at Stage 12)
**Date:** 2026-12-16
**Brand source:** `brand/earena-logo.png` — palette sampled directly from the logo
**Official colors (PO):** Orange · Navy Blue · White/Grey

---

## 1. Brand Identity

| Asset | Value |
|-------|-------|
| App name | **eArena** |
| Logo | `brand/earena-logo.png` (rounded-square emblem, white "e" on navy with orange swoosh) |
| Personality | Competitive, energetic, trustworthy — a pre/post-match hub |
| Wordmark rule | "eArena" — lowercase "e" + capital "A", never split |

> ⚠️ **IP review flag (for PO decision):** the emblem's stylized "e" + swoosh composition is visually close to the official eFootball logo style. Before store submission (Stage 12), decide: keep (risk: Konami takedown) or commission a differentiated variant. Not blocking development.

## 2. Color Tokens

Sampled from logo, then normalized into a usable scale.

### 2.1 Brand — Orange (primary action / energy)

| Token | Hex | Usage |
|-------|-----|-------|
| `orange-300` | `#FFB067` | Highlights on dark, gradients |
| `orange-500` | `#F97A0E` | **Primary**: buttons, active nav, badges, FAB |
| `orange-600` | `#E06A05` | Pressed state |
| `orange-700` | `#C25A04` | Text-on-light where contrast passes (≥18.66px bold only) |

### 2.2 Brand — Navy (structure / trust)

| Token | Hex | Usage |
|-------|-----|-------|
| `navy-950` | `#070726` | Darkest background (dark theme root) |
| `navy-900` | `#0A0A38` | **Primary dark surface** (app bar, bottom nav in dark) |
| `navy-800` | `#0C1B4C` | Cards in dark theme |
| `navy-700` | `#102460` | Elevated surfaces, outgoing message bubbles |
| `navy-600` | `#1A3380` | Interactive accent, links, selected states |

### 2.3 Neutrals — White/Grey

| Token | Hex | Usage |
|-------|-----|-------|
| `white` | `#FFFFFF` | Light theme background, text on navy/orange* |
| `grey-50` | `#F5F6F8` | Light theme secondary background |
| `grey-100` | `#EAECF0` | Dividers (light) |
| `grey-200` | `#E4E7EC` | Borders, input outlines |
| `grey-400` | `#98A2B3` | Placeholder, disabled text |
| `grey-600` | `#475467` | Secondary text (light theme) |
| `grey-900` | `#101828` | Primary text (light theme) |

### 2.4 Semantic (status — never brand-confused)

| Token | Hex | Usage |
|-------|-----|-------|
| `success` | `#12B76A` | Won, completed, online |
| `error` | `#F04438` | Failures, destructive, reported |
| `warning` | `#F79009` | Disputed results, expiring |
| `info` | `#2E90FA` | Neutral notices |

### 2.5 Theme Structure

| Role | Light (**default** — PO decision 2026-12-16) | Dark (switchable in Settings) |
|------|----------------------------------------------|-------------------------------|
| Background | `white` | `navy-950` |
| Surface / cards | `white` + `grey-200` border | `navy-800` |
| App bar / bottom nav | `white` + `grey-100` divider | `navy-900` |
| Primary text | `grey-900` | `#F2F4F7` |
| Secondary text | `grey-600` | `#98A2B3` |
| Primary action | `orange-500` + **navy-900 label** | same |

### 2.6 Contrast Rules (WCAG AA — verified by calculation)

| Combination | Ratio | Verdict |
|-------------|-------|---------|
| `orange-500` text on `navy-900` | ≈ 7.0:1 | ✅ AAA |
| `navy-900` label on `orange-500` button | ≈ 7.0:1 | ✅ AAA |
| **White text on `orange-500`** | ≈ 2.7:1 | ❌ **BANNED** — never use white on orange; buttons use navy labels |
| White on `navy-900` | ≈ 19:1 | ✅ AAA |
| `grey-600` on white | ≈ 7.4:1 | ✅ AAA |
| `grey-400` on `navy-800` | ≈ 5.4:1 | ✅ AA (placeholders only) |

## 3. Typography

**Family:** Roboto (system default — zero bundle cost; custom display font evaluated post-V1).

| Style | Size / Line | Weight | Usage |
|-------|-------------|--------|-------|
| Display | 32 / 40 | Bold | Onboarding headlines |
| Title 1 | 28 / 34 | Bold | Screen hero (tournament name) |
| Title 2 | 22 / 28 | SemiBold | Screen titles (top bar) |
| Title 3 | 18 / 24 | SemiBold | Card titles, section heads |
| Body 1 | 16 / 24 | Regular | Primary content, chat input |
| Body 2 | 14 / 20 | Regular | Secondary content, lists |
| Label | 14 / 20 | Medium | Buttons, chips, nav labels |
| Caption | 12 / 16 | Medium | Timestamps, meta, counters |

**Rules:** text scales with system font up to 200% without clipping (sp height wrapping, never fixed heights on text) · left-aligned by default · max line length ~40ch for body.

## 4. Spacing & Layout

- **Grid:** 4 dp base — `4 · 8 · 12 · 16 · 20 · 24 · 32 · 40 · 48`
- **Screen gutter:** 16 dp horizontal (all screens)
- **Card padding:** 16 dp · **Card gap:** 12 dp · **Section gap:** 24 dp
- **Touch targets:** ≥ 48 × 48 dp (icons may visually be 24 dp with padded hit area)
- **Bottom nav height:** 80 dp (incl. 24 dp padding) · **Top bar:** 64 dp

## 5. Shape & Elevation

| Element | Radius |
|---------|--------|
| Buttons, inputs, chips | Full pill (50%) / 12 dp for text fields |
| Cards, sheets | 16 dp |
| Bottom sheets (top) | 24 dp |
| Dialogs | 24 dp |
| Avatars | Circle |
| App icon (adaptive) | 108 dp canvas, 72 dp safe zone |

**Elevation (dark theme):** no drop shadows — surface tint instead (card = `navy-800` on `navy-950`, elevated = `navy-700`). Light theme: `0 1 2 rgba(16,24,40,0.06)` resting, `0 4 8 rgba(16,24,40,0.10)` raised.

## 6. Component Specifications

| Component | Spec |
|-----------|------|
| **Primary button** | Pill, `orange-500` bg, `navy-900` label (Label style), h=52 dp; pressed = `orange-600`; disabled = `grey-200` bg + `grey-400` label |
| **Secondary button** | Pill, transparent, 1.5 dp `navy-600` border (dark: `orange-300`), label matches border |
| **Destructive button** | Pill, `error` bg, white label (allowed — contrast 4.9:1) |
| **Text button** | No bg, `orange-500` label |
| **Text field** | h=56 dp, pill-12 radius, label floats; error = `error` border + 12 dp helper text; dark: bg `navy-800`, border `navy-600` |
| **Card** | r=16, padding 16, optional press state (scale 0.98, 150 ms) |
| **Status chip** | Pill, h=28 dp, Label/Caption text + dot: Open=`orange-500`, Live=`success`, Finished=`grey-400`, Disputed=`warning`, Cancelled=`error` |
| **Avatar** | Circle; 40 (list) / 56 (profile) / 96 (profile hero); initials fallback on `navy-700` + white text |
| **Bottom nav** | 5 items, icon 24 dp + Caption label; active = `orange-500` icon+label, inactive = `grey-400`; unread badge = `orange-500` pill with white count |
| **Top bar** | 64 dp, back arrow (48 dp target), Title 2, actions max 2 |
| **FAB** | 56 dp, `orange-500`, `navy-900` icon, r=16 (rounded-square to echo logo) |
| **Dialog** | r=24, max width 312 dp, Title 3 + Body 2, actions right-aligned text buttons; destructive = `error` text |
| **Bottom sheet** | r=24 top, drag handle 32×4 dp `grey-400`, padding 16 |
| **Snackbar** | Pill-12, `navy-700` bg (light: `grey-900`), white text, action in `orange-300` |
| **Skeleton** | Shape-matched blocks, shimmer 1.5 s loop, `navy-800`→`navy-700` (light: `grey-100`→`grey-200`) |
| **Empty state** | Centered illustration area 160 dp + Title 3 + Body 2 + primary CTA |
| **Offline banner** | 32 dp strip under top bar, `warning` bg, navy-900 text |
| **Message bubble** | Max width 78%, r=18 (tail corner 4), outgoing `navy-700`/white, incoming `navy-800`/`#F2F4F7`; time = Caption inside bubble |
| **Conversation row** | h=72 dp, horizontal padding 16; 40 dp avatar · name (Title 2, `grey-900`; unread → bold) · preview line (Caption `grey-600`, 1-line ellipsis): status glyph 14 dp + text, voice = mic icon 14 dp + `Voice message (m:ss)` · trailing column: time Caption `grey-600` + unread pill (min 20×20 dp, r=10, `orange-500` bg, white LabelSmall count); press = `grey-50` |
| **Bubble group + day divider** | Consecutive same-sender ≤ 30 min → one group (4 dp gaps inside, 12 dp between groups); tail corner 4 dp only on group edge bubbles (incoming bottom-left / outgoing bottom-right), others r=18; **day divider** = centered pill (`grey-100` bg, Caption `grey-600`, `Today`/`Yesterday`/weekday), 16 dp vertical margins; **status glyph** = double-check vector 14 dp — sent/delivered `grey-600`, **read `orange-500`** (never sole signifier: always paired with time, time+glyphs inline bottom-right of last bubble at 70 % contrast) |
| **Input bar** | Bottom bar h=64 dp, white + `grey-100` top divider; field = pill-12, min h=48 dp, `grey-50` bg, hint `Message` `grey-400`, grows to 120 dp then scrolls; trailing 56 dp circular FAB `orange-500` + `navy-900` icon: empty = **Mic**, text present = **Send** (state swap, `short` motion); counter Caption appears ≤ 100 remaining (`grey-600`, `warning` at 1000 limit); **V1 = no attach/camera/sticker controls** (image/file messages OUT, docs/09 §1); mic tap = record (SCR-23) |
| **Voice message bubble** | Row inside bubble: play/pause 40 dp target (`PlayArrow`/`Pause`, `orange-500` while playing) · waveform Canvas h=32 dp — bars 2 dp wide / 2 dp gap, heights 6–32 dp scaled from `audio_peaks` (0..1): played bars `orange-500`, unplayed `grey-400`, playhead dot 8 dp `orange-500` · avatar 40 dp at the bubble's outer edge with mic badge (16 dp circle `orange-500`, white Mic); under-row: duration Caption left, time + ticks right (group rules); scrub = horizontal drag on waveform exposing progress 0..1; duration bounds 1–60 s (D2) |
| **Typing indicator** | Incoming bubble (r=18, tail first) with three 8 dp dots `grey-400`, pulse `short`→`medium` loop (static dots when system "remove animations" is on); shown only while peer-typing event is fresh (< 5 s); TalkBack label `typing` |
| **Chat notification copy** | Lock-screen/shade copy governed by `notifications_private` (**default true**, D4): **hidden** → title `Arc`, body `New message` (never sender or content); **user opted out of privacy** → title `{name}`, body = text preview / `Voice message`; tap → deep-link to that conversation (dedup key = message uuid, docs/09 §7); identical rule for heads-up + wearable |
| **Bracket node** | Card min 140×64 dp, two rows (players + score); winner row = `success` left border 3 dp; your match = `orange-500` border |
| **Countdown** | Title 2, tabular figures, `orange-500`; < 60 s switches to `warning` |

## 7. Iconography

- **Material Symbols** (Outlined, weight 400, grade 0) — consistent 24 dp grid, optical alignment.
- Never emoji as UI icons. Brand-specific icons (bracket, friendly-crossed-swords) drawn as custom vectors in the same grid.

## 8. Motion

| Token | Value | Usage |
|-------|-------|-------|
| `short` | 150 ms | Presses, toggles |
| `medium` | 300 ms | Screen transitions (fade + 8 dp slide) |
| `deliberate` | 500 ms | Bracket advance highlight, result reveal |

- Easing: standard `CubicBezier(0.2, 0, 0, 1)`; spring for FAB/snackbar.
- **All motion disabled/respected** when system "Remove animations" is on (accessibility).

## 9. Design System Compliance Rules (enforced at Stage 10 review)

1. No hard-coded hex/size values in screens — tokens only.
2. Every screen uses shared components; a new one-off component requires design review.
3. Every interactive element: ≥48 dp target, TalkBack label, visible focus.
4. Orange never carries white text (§2.6 ban list).
5. States (loading/empty/error/offline) styled per system — never ad hoc.
