# App-Wide Design System — FROZEN v1

**Status:** FROZEN v1 for the App-Wide Design System Unification cycle.
**Owner:** Agent 1 (Lead Coordinator). **Single source of truth every tab imports** from `com.arc.app.core.designsystem`; per-feature headers, bottom bars, typography fallbacks, search fields, buttons, and tab/segmented strips are retired.
**Scope:** `app/src/main/java/com/arc/app/core/designsystem/`, `app/src/main/java/com/arc/app/navigation/ArcAppShell.kt`, all 5 feature UI packages (`feature/home/ui/`, `feature/tournaments/ui/`, `feature/friendlies/`, `feature/chat/`, `feature/profile/`), and their test packages.
**Release boundary:** Home Responsive Fit closed at `v1.2.4`; Tournaments minimalist closed at annotated `v1.3.0` (`789cb19`). This contract governs the next release; no earlier tag is reopened.

## 0. Provenance, owner decision & ID lock

Owner visual review of all 5 tabs found **inconsistent headers, 3 different bottom bars, and non-uniform fonts**. Owner decision: **one shared shell, modern minimalist, professional; bottom bar = WHITE + orange active (no filled tiles)**, recorded as **DEC-007** in `docs/contracts/home-ui.md` (contract gate for the Home migration, with Home parity bar assertion rebased from navy fill to white fill + orange active). This document freezes the single import surface derived from the existing shared tokens (`ArcColors.kt`, `ArcType.kt`, `ArcSpacing.kt`, `ArcShape.kt`) and the minimalist `v1.3.0` polish.

**Issued REAL Linear IDs — ID LOCK (Agent 1 issues all ARC-XX IDs; agents must use only these, never invent/duplicate):**

| ID | Ticket | Gate |
| --- | --- | --- |
| `ARC-78` | `[DS-types]` Shared components — **P1 interface gate, merge FIRST** | unblocks all 5 tabs |
| `ARC-79` | `[DS-Home]` Migrate Home to shared shell + DEC-007 parity rebaseline | P2 parallel |
| `ARC-80` | `[DS-Tournaments]` Migrate Tournaments to shared shell | P2 parallel |
| `ARC-81` | `[DS-Friendlies]` Migrate Friendlies to shared shell | P2 parallel |
| `ARC-82` | `[DS-Chat]` Migrate Chat to shared shell | P2 parallel |
| `ARC-83` | `[DS-Me]` Migrate Me (Profile/Settings) to shared shell | P2 parallel |
| `ARC-84` | `[DS-verify]` Cross-feature design consistency guard (5 tabs) | P3 gate |

**5 SPEED RULES still in force:**
1. **MERGE AUTHORITY:** Agent 1 has standing authority to merge immediately (no owner ask) any PR that is (a) CI-green, (b) strictly in-scope `< 50` files, (c) rebased onto `master`. Owner appears only for final Visual Sign-off and Version Tag.
2. **MANDATORY AUTO-REBASE:** every agent runs `git fetch origin && git rebase origin/master` before opening a PR; a `> 1000`-line stale-pollution diff is **REJECTED** and sent back to rebase.
3. **ID LOCK:** use only the ARC-XX IDs above; invented/duplicate IDs reject the PR. Once ARC-78 merges, ARC-79/80/81/82/83 run **in parallel**; ARC-84 is gated on all five.
4. **INLINE SHOTS:** screenshots pasted **INLINE** into chat and PR body, not just GitHub URLs (owner cannot see bare links).
5. **DESIGN-ASSERTED TESTS:** tests assert frozen design tokens/structure (bar surface, active treatment, typography, hairlines, accent, targets), not merely compile.

## 1. Canonical tokens

No raw hex or `FontFamily.SansSerif` in feature screens; every color, type style, and shape comes from `com.arc.app.core.designsystem` (aliasing `com.arc.app.ui.theme` so there is one naming surface).

| Token | Value | Role |
| --- | --- | --- |
| `ArcCanvas` | `#F3F5F9` | Page background |
| `ArcCard` / `ArcWhite` | `#FFFFFF` | Cards, sheets, top bar, bottom nav surface |
| `ArcHairline` | `1.dp` `#E9EDF5` | **Only** divider/border treatment; replaces filled header bars, shadows, zebra rows |
| `ArcTrack` | `#E9EDF5` | Search field grey track |
| `ArcInk` / `ArcInk2` / `ArcInk3` | `#091326` / `#475569` / `#7A8BA8` | Primary / secondary / inactive & muted ink (bottom-nav inactive = `#7A8BA8`) |
| `ArcOrange` | `#FF6B00` | **ONLY brand accent** — active nav, CTA, user path only |
| `ArcPeach` | `#FBE8D8` | Tinted button fill |
| `ArcBadgeRed` | `#EF4444` | Chat unread badge only (status, not accent) |
| `ArcRadiusCard` / `ArcRadiusButton` | `16.dp` / `14.dp` | Uniform geometry; pill for chips |
| `ArcElevation` | `0.dp` | **NO shadows** anywhere; separation by `1.dp` hairline + surface tint only |
| `ArcZebra` / `ArcShadow` | forbidden | **NO zebra/striped rows**, no filled table headers, no shadows, no filled tiles in the bottom nav |

Orange `#FF6B00` is used **only for active / CTA / user-path**; semantic status colors (red badge, success, warning, violet bracket YOU path where pre-existing) are never repurposed as general accents.

## 2. Shared components (ARC-78 — every tab imports these)

### `ArcTopBar`
- **Variants:** `brand` (logo + wordmark + trailing 48dp action buttons) and `detail` (back + title + trailing 48dp action buttons).
- **Metrics:** `h56`, surface `#FFFFFF`, `1.dp` `#E9EDF5` bottom hairline, no shadow, no filled band.
- **Typography:** title **Sora 24 bold** `ArcInk`; action buttons `48.dp` touch targets.
- **Rule:** **No per-feature headers** — Home, Tournaments, Friendlies, Chat, Me all use `ArcTopBar` with the appropriate variant.

### `ArcBottomNav`
- **Surface:** **WHITE `#FFFFFF`**, top hairline `1.dp` `#E9EDF5`, height `h80`, pinned above `safeDrawing`, never scrolled under, no shadow.
- **Items:** 5 items (`Home`, `Tournaments`, `Friendlies`, `Chat`, `Me`), each `>= 48.dp` touch target.
- **Active:** **orange icon + orange label + `24 × 3` orange underline** (`#FF6B00`). **NO filled tiles** — no filled pill/tile behind the active item.
- **Inactive:** `#7A8BA8` icon and label.
- **Chat badge:** **red badge** (`#EF4444`) for unread count.
- **Rule:** exactly ONE bottom bar in `ArcAppShell.kt`; replaces the legacy Home navy bar (DEC-007) and the Tournaments UEFA `UBottomBar`.

### `ArcType`
- **Sora** for titles and scores; **Inter** for body and labels.
- **BAN `FontFamily.SansSerif` app-wide** (compile/lint/test asserted; no default Material font fallback in feature code).
- Uniform scale (Sora `Display 40/32/26`, `Title 24 bold` top-bar, `TitleSm 17`; Inter `Body 14`, `Label 12`), `tnum` for numeric scores, absolute floors `>= 13.sp` body / `>= 12.sp` labels, bold reserved for Pts and hero score in the minimalist tables.

### `ArcSearchField`
- Grey track `#E9EDF5`, height `h48`, leading search glyph, muted hint, optional trailing filter button (`48.dp` target), no shadow.

### `ArcButton` set
| Variant | Treatment |
| --- | --- |
| `ArcPrimaryButton` | Orange fill `#FF6B00`, **white** label, radius `14.dp`, `52.dp` height (or `h48` inline), no shadow |
| `ArcSecondaryButton` | Outline on `#FFFFFF`, `1.dp` `#E9EDF5` border, `ArcInk` label, radius `14.dp` |
| `ArcTintedButton` | Peach fill `#FBE8D8`, `ArcInk`/orange label, radius `14.dp` |

Disabled state uses `#E9EDF5` + muted ink; all button targets `>= 48.dp`.

### `ArcTabs` and `ArcSegmented`
- **`ArcTabs`** — underline tab strip for **content tabs**: `1.dp` `#E9EDF5` baseline, orange active underline, uppercase 11sp muted labels, `>= 48.dp` targets.
- **`ArcSegmented`** — **binary toggles** (e.g. two-option mode switches): white fill, `1.dp` `#E9EDF5` border, orange active segment, no shadow.

### Naming parity
**Nav label == screen title** everywhere (e.g. `Chat`, not `Chats`; `Tournaments`, `Friendlies`, `Home`, `Me`). No feature may introduce a competing local `UBottomBar`, `HomeColors.Navy`, bespoke header, or default `FontFamily.SansSerif`. Feature-owned vertical layout metrics (e.g. `HomeMetrics` responsive scaling, DEC-004v2/006 floors) stay feature-local and never override shell tokens.

## 3. Per-tab migration gates & verification

- **ARC-79 DS-Home:** import shared shell; DEC-007 rebaseline `HomeParityTest` `navy bottom bar` test name and `assertEquals("navy bottom bar", HomeColors.Navy.toArgb(), bitmap.getPixel(206, 912))` → WHITE `#FFFFFF` fill + orange active + red Chat badge; all DEC-004v2/005/006 structure, copy, order, floors, scroll/D1 acceptance and responsive matrix remain zero-tolerance unchanged.
- **ARC-80 DS-Tournaments:** import shared shell; remove `UBottomBar`; preserve minimalist v1.3.0 layout (no navy header, no zebra, 3dp zone bars, bold only Pts, bracket connectors + violet YOU path, match detail).
- **ARC-81 DS-Friendlies:** import shared shell; preserve board/request/match-room flows.
- **ARC-82 DS-Chat:** import shared shell; preserve WhatsApp-style message anatomy, voice bubble lifecycle, read receipts, red unread badge.
- **ARC-83 DS-Me:** import shared shell; preserve profile/settings/appearance flows.
- **ARC-84 DS-verify:** design-asserted cross-feature guard rendering all 5 tabs — asserts one `ArcTopBar` (brand/detail variants, h56, Sora 24 bold), one WHITE + orange-active `ArcBottomNav` (h80, 24×3 underline, `#7A8BA8` inactive, red Chat badge, NO filled tiles), `ArcType` (no `FontFamily.SansSerif`), `ArcSearchField` h48, `ArcButton` variants, `ArcTabs`/`ArcSegmented`, naming parity, `1.dp` hairlines, orange-only accent, no shadows, no zebra, `>= 48.dp` targets.

## 4. Gate & merge protocol

Each PR references one issued ARC-XX ID, is rebased on `origin/master`, stays `< 50` files and `<= 1000` diff lines, passes CI (contract, secrets, whitespace, Android lint, compile, JVM unit + design-asserted tests), and embeds screenshots **INLINE** in the PR body. Agent 1 merges qualifying PRs immediately; owner appears only for final Visual Sign-off and Version Tag.
