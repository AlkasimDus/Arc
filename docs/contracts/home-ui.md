# Home UI contract — DEC-004v2 (Responsive fit-to-viewport)

**Status:** FROZEN for implementation waves that ship **`v1.2.4`**.
**Scope:** `app/src/main/java/com/arc/app/feature/home/ui/` and `app/src/test/java/com/arc/app/feature/home/` only.
**Consumers:** Agent 4 (layout), Agent 5 (components), Agent 6 (tests/device matrix). Agent 1 owns this document.
**Release boundary:** Home Parity (ARC-49..ARC-58) remains **closed at `v1.2.3`** on `dfb856c`. DEC-004v2 supersedes DEC-004 only on the vertical axis for `v1.2.4`; it does not re-open the `v1.2.3` release gate.

## 0. Provenance and supersession

No `docs/contracts/home-ui.md` and no single-scale `DEC-004` text existed on `origin/master` (`dfb856c`), on the branch base (`50a9ffc`), in Linear comments, in Gmail, or in Drive at the time of freezing. DEC-004v2 is therefore authored as the new canonical Home UI contract and records that limitation rather than pretending to quote a missing predecessor. It replaces the single-scale DEC-004 rule set (hero `300.dp`, `SectionGap = 24.dp`, fixed `152.dp` featured card, fixed `72.dp` quick tiles) with the responsive model below.

Owner directive (binding): **Home must adapt to ANY phone size — fit without scroll on typical devices, degrade gracefully (scroll) on small ones, never breach accessibility, never look stretched on tablets.**

---

## 1. Foundation — window classes and true available height

1. **Branch layout on `androidx.window.core.layout.WindowSizeClass`** (width × height, each `compact` / `medium` / `expanded`), using the standard breakpoints:

   | Dimension | Compact | Medium | Expanded |
   | --- | --- | --- | --- |
   | Width | `< 600.dp` | `600.dp..839.dp` | `>= 840.dp` |
   | Height | `< 480.dp` | `480.dp..900.dp` | `>= 900.dp` |

   Height class and all metric calculations use `availableHeight` (below), not raw screen height. Compute width class from `WindowSizeClass.widthSizeClass`.

2. **Available height is measured, never guessed.** Wrap the Home content in `BoxWithConstraints` inside `WindowInsets.safeDrawing` (`Modifier.windowInsetsPadding(WindowInsets.safeDrawing)` applied outside the measured content box). `availableHeight = constraints.maxHeight.toDp()` is the height **after** status bar, display cutout, navigation / gesture bar, and IME insets. When the IME is visible, `availableHeight` shrinks with it and the same formulas re-evaluate.

3. **No hardcoded device dimensions or device-model switches.** The only constants are layout constants: `designBaselineHeight = 840.dp` (the `safeDrawing`-adjusted height of the canonical `412 × 915` reference viewport: `915 - 48 status - 28 gesture = 839 ≈ 840`) and `heroFactor = 0.35f`. No `Build.MODEL`, display-metric lookup, or per-device table is permitted in production code; §8's device matrix is for verification only.

---

## 2. Elastic hero

```kotlin
hero = clamp(availableHeight * heroFactor, 160.dp, 320.dp)   // heroFactor = 0.35f
```

- Compact width (`< 600.dp`): full formula, band `160.dp..320.dp`.
  - Tall screens grow toward `320.dp`; short screens shrink toward `160.dp`.
  - At the canonical `412 × 915` viewport (`availableHeight ≈ 839.dp`), `hero ≈ 294.dp`, inside the required `280..300.dp` band.
  - At `412 × 960` (`availableHeight ≈ 884.dp`), `hero ≈ 309.dp` (grows, still under the `320.dp` ceiling).
- Medium / expanded width (tablet max-width column, §5): hero sits in the **max band** `clamp(availableHeight * 0.35f, 280.dp, 320.dp)` so the tall canvas is not under-filled.
- Hero internal composition (script "Arc", title, tagline, prize, CTA, pager dots, EX-1 orange CTA) stays in the same order with full-size Sora `tnum` prize and `>= 48.dp` CTA. No text scaling below the §4 floors; if a short hero cannot hold content at floors, prefer graceful overflow scroll over shrinking copy or touch targets.

---

## 3. Clamped vertical scale `s`

```kotlin
s = clamp(availableHeight / designBaselineHeight, 0.85f, 1.0f)   // designBaselineHeight = 840.dp
```

For medium/expanded width (tablet column), **`s = 1.0f`** fixed — no stretch and no compression. For compact width, `s` is computed from `availableHeight` only; `s ∈ [0.85, 1.0]` produces `SectionGap ∈ [20.4, 24.0] dp` (inside the allowed `18..24 dp` band).

**`s` applies ONLY to vertical metrics.** Horizontal metrics are frozen (§3.2).

### 3.1 Vertical metrics (scaled baseline → formula)

| Metric | Baseline (`s = 1.0`) | DEC-004v2 formula | Floor / note |
| --- | --- | --- | --- |
| `hero` | `300.dp` | `clamp(availableHeight * 0.35f, 160.dp, 320.dp)` | `>= 160.dp`; medium/expanded width `>= 280.dp` |
| `HomeSpacing.SectionGap` | `24.dp` | `24.dp * s` | `18..24.dp` band (actual `20.4..24.0.dp`) |
| `HomeSpacing.ItemGap` | `12.dp` | `12.dp * s` | `10.2..12.0.dp` |
| Featured card height | `152.dp` | `152.dp * s` | `heightIn(min = 128.dp)`; inner content wraps, never clips |
| Live rail card height | `136.dp` (intrinsic) | `136.dp * s` target | `heightIn(min = 136.dp * s)` with `wrapContent`; crest/score row `56.dp` + text floors are intrinsic minima (`>= 130.dp` realized) — never clip score or status |
| Quick-tile height | `72.dp` | `max(72.dp * s, 48.dp)` | `>= 48.dp` touch floor; `61.2..72.0.dp` |
| Category chip / All tile row height | `88.dp` | `max(88.dp * s, 48.dp)` | `>= 48.dp` touch floor; `74.8..88.0.dp` |
| Vertical card/section paddings | `12.dp`, `10.dp`, feed bottom `24.dp` | `12.dp * s`, `10.dp * s`, `24.dp * s` | Never scale below keeping text and icons unclipped |
| Top bar / bottom bar height | `56.dp` / `80.dp` | **FIXED** (`56.dp`, `80.dp`) | Top bar houses a `48.dp` bell target; bottom bar pinned |

### 3.2 Fixed horizontal metrics (zero tolerance, all size classes)

- Screen horizontal padding: `HomeSpacing.Horizontal = 16.dp`.
- Search + `48 × 48.dp` filter button row, `ItemGap` horizontal spacing.
- Category **All tile width `88.dp`** (height is elastic per §3.1); chips scroll/wrap horizontally as frozen, never vertically clipped.
- Featured card: full content width (`fillMaxWidth()` inside `16.dp` h-pad), left trophy band `132.dp`.
- Live rail: **`268.dp` card width**, `12.dp` horizontal gap, `16.dp` content padding, **3rd card clips at the right edge, no wrap**. `268.dp` is a horizontal metric and is NOT scaled by `s`.
- Quick actions: 2-column equal-weight grid inside `16.dp` h-pad, `ItemGap` horizontal spacing.
- Bottom bar: full width of the content column (or window on compact width), 5 tabs, each `>= 48.dp` touch target.

---

## 4. Hard floors and graceful scroll fallback (non-negotiable)

These floors apply at **every** `WindowSizeClass` and every `availableHeight`; they are never compromised to achieve zero scroll:

1. **Touch targets `>= 48.dp`** in both axes: hero CTA, category chips / All tile, bottom-bar tabs, See All, search bar, filter button, notifications bell, quick tiles, error Retry CTA.
2. **Text `>= 13.sp` body / `>= 12.sp` label.** Headings, greeting, hero copy, and section titles keep their frozen `HomeType` sizes. No `sp` scaling with `s`.
3. **Scores and prize keep Sora `tnum` full size** (`HomeType.Score`, `HomeType.ScoreSmall`, `HomeType.HeroPrize` with `Tabular` feature settings). Never scale, ellipsize, or wrap tabular scores/prize.
4. **Bottom bar pinned to the bottom of the window** (`HomeSpacing.BottomBarHeight = 80.dp`, `WindowInsets.safeDrawing` respected); it is never scrolled underneath and is always visible and tappable.
5. **No clipping at any size class:** no text, score, prize, icon, CTA, or card content is cut off by an elastic container.

**Scroll fallback rule:**

- Attach `verticalScroll(rememberScrollState())` to the feed column **iff `contentHeight > availableHeight - BottomBarHeight` at floors**. Equivalently: scroll is present exactly when the content measured with all §4 floors intact exceeds the viewport. No unconditional scroll on screens where the fitted content is shorter, and no artificial "no-scroll" clamp that breaks a floor.
- **Small-phone scroll is ACCEPTABLE and EXPECTED.** A `360 × 640` phone scrolls with all floors intact; this is a pass, not a defect. Do not crush floors to force zero scroll.
- **Zero-swipe definition for the device matrix:** "zero swipe" means the **primary fit-to-viewport fold** (sections 1–6: Top bar, Greeting, Search + filter, Hero, Category chips, Featured Tournaments header + card) is completely visible above the pinned bottom bar with no scroll gesture. Overflow sections (Live Now, Recent Activity when non-empty, Quick Actions) remain below in the same `verticalScroll` flow and are reached by scroll.
- **Why the fold is the zero-swipe unit:** with the frozen 9-section vertical structure, `>= 48.dp` targets, `>= 13/12.sp` text, and `hero ≈ 294.dp`, the minimum full-stack height is ~`1,296.dp` versus a `760.dp` content viewport at `412 × 915` (`839 - 80`). Full-feed zero-scroll is arithmetically impossible without violating structure or §4 floors. The two legal degrees of freedom are the elastic hero and `s`; §4 floors always win over zero-scroll. Agents 4/5/6 must assert zero-swipe on the primary fold and graceful scroll on overflow, never fake zero-scroll by shrinking a floor.

---

## 5. Medium / expanded width — no stretched tablets

- All width classes `>= 600.dp` (Medium `600..839.dp` and Expanded `>= 840.dp`) use a **single centered content column capped at `600.dp` max-width** (`Modifier.widthIn(max = 600.dp)` + horizontal centering inside the `safeDrawing` box). Nothing stretches edge-to-edge on a tablet or unfolded foldable.
- Spacing is fixed at **`s = 1.0f`** (no vertical stretch or compression from a taller tablet viewport).
- Hero uses the max band `clamp(availableHeight * 0.35f, 280.dp, 320.dp)` (capped at `320.dp`).
- Horizontal metrics inside the capped column stay at §3.2 values (including `16.dp` internal h-pad, `268.dp` rail cards with 3rd-card clip, `88.dp` All tile width).
- `800 × 1280` is **Medium width / Expanded height** under `androidx.window` and `673 × 841` is **Medium width / Medium height**; both take the `600.dp` centered column by the `>= 600.dp` width rule.

---

## 6. Scaled metric table per size class (for Agent 6)

Values are computed from the §2/§3 formulas. Illustrative `safeDrawing` insets for the table: `48.dp` status + `28.dp` gesture nav = `76.dp`; runtime implementations MUST read `WindowInsets.safeDrawing`, not these illustrative numbers. `Rail*` is the target height before its intrinsic-content floor (`>= 130.dp`).

| Size class / device | W × H | `availableHeight` | Width × Height class | Col width | `s` | `hero` | `SectionGap` | `ItemGap` | Featured | Rail target | Quick tile | All-tile height | Expected fit |
| --- | --- | ---: | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | --- |
| 360×640 phone | 360×640 | 564 | Compact × Medium | full | 0.850 | 197.4 | 20.4 | 10.2 | 129.2 | 115.6 (≥130) | 61.2 | 74.8 | **Scroll OK**, floors intact |
| 412×915 phone (baseline) | 412×915 | 839 | Compact × Medium | full | 0.999 | 293.6 | 24.0 | 12.0 | 151.8 | 135.8 | 71.9 | 87.9 | **Zero swipe** (fold) |
| 412×960 phone (tall) | 412×960 | 884 | Compact × Medium | full | 1.000 | 309.4 | 24.0 | 12.0 | 152.0 | 136.0 | 72.0 | 88.0 | **Zero swipe**, hero grows |
| 393×873 phone | 393×873 | 797 | Compact × Medium | full | 0.949 | 278.9 | 22.8 | 11.4 | 144.2 | 129.0 (≥130) | 68.3 | 83.5 | **Zero swipe** (fold) |
| 360×800 foldable cover | 360×800 | 724 | Compact × Medium | full | 0.862 | 253.4 | 20.7 | 10.3 | 131.0 | 117.2 (≥130) | 62.1 | 75.8 | **Zero swipe or 1-tap scroll** |
| 673×841 foldable open | 673×841 | 765 | Medium × Medium | 600 centered | 1.000 | 280.0 | 24.0 | 12.0 | 152.0 | 136.0 | 72.0 | 88.0 | Medium width, centered column |
| 800×1280 tablet | 800×1280 | 1204 | Medium × Expanded | 600 centered | 1.000 | 320.0 | 24.0 | 12.0 | 152.0 | 136.0 | 72.0 | 88.0 | Max-width column, hero at max |

Fixed across every row: h-pad `16.dp`, All tile width `88.dp`, rail card width `268.dp` + 3rd-card clip, top bar `56.dp`, bottom bar `80.dp`, touch targets `>= 48.dp`, text `>= 13/12.sp`, Sora `tnum` scores/prize unchanged.

---

## 7. Parity re-baseline (ARC-53 → DEC-004v2)

ARC-53 (`v1.2.3`) asserted fixed vertical heights; those vertical asserts are **superseded** on the vertical axis for `v1.2.4`. Everything horizontal and all copy/structure remain frozen.

| Invariant | ARC-53 (`v1.2.3`) | DEC-004v2 (`v1.2.4`) |
| --- | --- | --- |
| Horizontal metrics (`16.dp` h-pad, `88.dp` All tile width, `268.dp` rail card width + 3rd-card clip, `48.dp` filter) | Zero tolerance | **UNCHANGED — zero tolerance** |
| Section structure, exact copy, vertical section order | Zero tolerance | **UNCHANGED — zero tolerance** |
| Vertical geometry (hero `300`, featured `152`, `SectionGap = 24`, `quick tile = 72`) | Fixed asserts (±2 dp) | **SUPERSEDED** by `hero`, `s`, and §3.1 formulas (±2 dp against computed value) |
| Accessibility floors (`>= 48.dp` targets, `>= 13/12.sp` text, Sora `tnum` scores + prize, TalkBack roles/contentDescriptions, EX-1/EX-2 owner exceptions) | Asserted | **UNCHANGED — never breached at ANY size class** |
| Scroll | Always-present `verticalScroll` under pinned bar | **Present iff `contentHeight > availableHeight - BottomBarHeight` at floors**; small-phone scroll expected/pass |
| Bottom bar | Pinned to window bottom | **UNCHANGED — always visible, never scrolled under** |
| Clipping | No clipping @412×915 | **No clipping at ANY size class** |
| Tablet width | Not constrained | **Capped `600.dp` centered column, `s = 1.0`, hero max band** |

Test assertion rule for Agent 6: assert formulas against measured `availableHeight` and `WindowSizeClass` (±2 dp tolerance), assert §4 floors as absolute inequalities (no tolerance below floor), assert structure/text/order with exact zero tolerance, and assert `scrollEnabled == (contentHeight > viewport)`.

---

## 8. Consumption guide

- **Agent 4 (layout):** implement `WindowSizeClass` + `safeDrawing` + `BoxWithConstraints` measurement at the `HomeScreen` boundary; compute `availableHeight`, `s`, and `hero` once and pass them down; apply §3.1 vertical scaling only, keep §3.2 horizontal values fixed; enforce §4 floors and the conditional `verticalScroll`; center a `<= 600.dp` column at width `>= 600.dp`.
- **Agent 5 (components):** accept scaled vertical heights as parameters; use `heightIn(min = ...)`/`wrapContent` so cards never clip; keep `>= 48.dp` clickable bounds, `>= 13/12.sp` text, full-size Sora `tnum` scores/prize, and `268.dp` rail cards with 3rd-card clip.
- **Agent 6 (tests):** build the §6 matrix at runtime-injected `availableHeight` / size classes (Robolectric or Compose `setContent` with `WindowMetrics`/insets fakes), assert the §7 invariants, include `360 × 640` scroll-with-floors as an explicit **pass**, and verify no clipping and a visible pinned bottom bar at every row. Verify `412 × 915` zero-swipe on the primary fold and `412 × 960` hero growth over `412 × 915`.

---

## 9. Versioning and release boundary

- This contract ships **`v1.2.4`**. Its merge does **not** create a tag, release, APK, or migration.
- Home Parity remains **closed at annotated `v1.2.3`** (commit `dfb856c`, release `https://github.com/AlkasimDus/Arc/releases/tag/v1.2.3`).
- No production secrets, remote config, database, or live Supabase state change under ARC-59.
