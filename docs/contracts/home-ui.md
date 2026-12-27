# Home UI contract — DEC-004v2 (Responsive fit-to-viewport)

**Status:** FROZEN for implementation waves that ship **`v1.2.4`** — vertical budget as amended by
**DEC-008 (ARC-85)**: hero band `[160, 265]` with a `55.dp * s` crop to the frozen copy block and bottom-anchored art, `SectionGap`
`16.dp * s`, `ItemGap` `12.dp * s`; horizontal metrics, §4 floors, DEC-005 chips and the DEC-007 white bar unchanged.
**Scope:** `app/src/main/java/com/arc/app/feature/home/ui/` and `app/src/test/java/com/arc/app/feature/home/` only.
**Consumers:** Agent 4 (layout), Agent 5 (components), Agent 6 (tests/device matrix). Agent 1 owns this document.
**Release boundary:** Home Parity (ARC-49..ARC-58) remains **closed at `v1.2.3`** on `dfb856c`. DEC-004v2 supersedes DEC-004 only on the vertical axis for `v1.2.4`; it does not re-open the `v1.2.3` release gate.

## 0. Provenance and supersession

No `docs/contracts/home-ui.md` and no single-scale `DEC-004` text existed on `origin/master` (`dfb856c`), on the branch base (`50a9ffc`), in Linear comments, in Gmail, or in Drive at the time of freezing. DEC-004v2 is therefore authored as the new canonical Home UI contract and records that limitation rather than pretending to quote a missing predecessor. It replaces the single-scale DEC-004 rule set (hero `300.dp`, `SectionGap = 24.dp`, fixed `152.dp` featured card, fixed `72.dp` quick tiles) with the responsive model below.

Owner directive (binding): **Home must adapt to ANY phone size — fit without scroll on typical devices, degrade gracefully (scroll) on small ones, never breach accessibility, never look stretched on tablets.**

Owner directive **DEC-005** (below) removes the "All" tile from Home entirely for `v1.2.4+`; it supersedes/retires **EX-3 (All tile)** for Home while `v1.2.3` EX-3 stays historical.

---

## DEC-005 — Remove the "All" tile from Home (`v1.2.4+`)

1. **The orange `88 × 88.dp` "All" tile is REMOVED from the Home filter-chips row entirely.** No replacement tile and no "All" chip. **EX-3 (All tile) is SUPERSEDED/retired for Home**; `v1.2.3` EX-3 remains historical and is never re-litigated as a failure of the closed `v1.2.3` release.
2. **Chips row order becomes:** `Tournaments · Friendlies · Teams · Rankings · Favorites` — the row **starts with the Tournaments pill**, remains horizontally scrollable, and pills remain toggleable with unchanged grey-pill styling and `>= 48.dp` touch targets.
3. **Default filter state = `NONE` selected.** This is semantically equivalent to the former "All" = show all content; **no chip renders active by default**. Selecting a chip activates that filter; deactivating it returns to `NONE` (show all).
4. **Parity impact (Agent 6):** drop the All-tile presence/size assertions (including the orange `88 × 88` tile / `home_category_all` tag); **assert the row's FIRST element is the Tournaments pill and that no orange `88 × 88` tile exists**; assert default `NONE` (no active chip). Keep all other structure/text/order zero tolerance and every DEC-004v2 floor/matrix invariant.
5. **Skeleton (Agent 5):** remove the All-tile block from `SkeletonHome`; the skeleton chips row starts with the Tournaments pill and contains no orange `88 × 88` placeholder.
6. **Version boundary:** `v1.2.3` EX-3 stays historical; **DEC-005 governs `v1.2.4+`**. All DEC-004v2 responsive rules elsewhere in this document stay in force except where explicitly amended here.

---

## DEC-006 — Compact-height scroll is SPECIFIED; D1 accepted (`v1.2.4`)

**Governing disposition (closes the last open contract item of the Home Responsive Fit cycle):**

1. **Compact-height devices:** **scroll-with-all-floors-intact is the SPECIFIED behavior**, not a defect and not a failure. On compact-height windows the floored primary fold cannot fit above the pinned bottom bar, so the feed scrolls while every §4 floor, the pinned bar, and no-clip invariants remain intact. Never crush floors to force zero swipe.
2. **Zero-swipe requirement applies ONLY to tablet / expanded-height windows** (e.g. `800 × 1280`, `<= 600.dp` centered column, `s = 1.0`, hero max band, where floored content fits the viewport). Assert zero swipe there; do not assert it on compact-height phones/foldables.
3. **D1 (zero-swipe fold overflow on compact heights) is ACCEPTED, not a defect.** Measured with the §4 floors on the final integrated build: fold ≈ `712.dp` vs fold viewport `560.dp` @`360×640` (overflow `+319`), `720` @`360×800` (`+177`), `793` @`393×873` (`+112`), `835` @`412×915` (`+70`), `880` @`412×960` (`+25`), `761` @`673×841` (`+133`), and `1200` @`800×1280` (`−306`, fits → zero swipe). The D1 `FoldBudget.overflowDp` pin is retired as a failure condition and becomes an accepted-behavior record; a future `ui/` or contract change that alters these numbers requires a deliberate re-baseline, not a red gate. **These seven numbers are SUPERSEDED by DEC-008 §3** (`+226 / +77.3 / +14 / −29 / −74 / +35 / −405`): after the hero crop the primary fold fits at `412×915`, `412×960` and on tablet, and D1 remains an accepted defect-free behavior at `360×640` / `360×800` (and marginally at `393×873` / `673×841`, where only the last rows of the Featured card need the swipe).
4. **Operator visual sign-off GIVEN** on the `412dp` capture: no All tile, Tournaments-first chips, hero capped `<= 320.dp` with CTA fully visible, bottom bar pinned, no overlap. **The `<= 320.dp` hero band in this sign-off is superseded by DEC-008 (target band `<= 265.dp`, growth cap `281.dp`, art bottom-anchored, no empty navy tail).** D2 (hero CTA clip), D3 (unreachable tail), and D4 (hero overshoot) are fixed and asserted; D1 is accepted here.
5. **Version boundary:** DEC-006 ships **`v1.2.4`** alongside DEC-004v2 and DEC-005; Home Parity stays closed at `v1.2.3`. It governs §4, §6, §7, and §8 below wherever zero-swipe is mentioned.

---

## DEC-007 — Home bottom bar navy → WHITE (contract gate for the Home migration)

**Owner decision (App-Wide Design System Unification cycle, ARC-79):** **the Home bottom bar changes from navy to WHITE (`#FFFFFF`) + orange active (`#FF6B00`) to match the unified shell, with NO filled tiles.** Rationale: owner visual review of all 5 tabs found inconsistent headers, **3 different bottom bars**, and non-uniform fonts; the owner chose a single modern minimalist shared shell with a white bottom bar, orange icon/label + `24 × 3` orange underline for the active item, `#7A8BA8` inactive items, `1.dp` `#E9EDF5` top hairline, `h80`, and a red Chat badge (`#EF4444`). Canonical source of truth: `docs/contracts/design-system.md` FROZEN v1 (`ArcBottomNav`), imported by every tab from `com.arc.app.core.designsystem`.

1. **Bar token rebaseline:** the legacy navy `#091326` / `HomeColors.Navy` bar token of `v1.2.3` and `v1.2.4` is **SUPERSEDED** on this cycle. Home renders `ArcBottomNav`, whose bar surface token is `ArcWhite = #FFFFFF` (white fill), top hairline `1.dp` `#E9EDF5`, `h80`, pinned above `safeDrawing`, never scrolled under, no shadow, no filled active tile.
2. **Parity assert rebaseline (navy fill → white fill + orange active):** `HomeParityTest`'s `navy bottom bar` test name and colour assertion `assertEquals("navy bottom bar", HomeColors.Navy.toArgb(), bitmap.getPixel(206, 912))` are updated to assert the **white fill** (`#FFFFFF` at that bar-surface pixel) plus **orange active** icon/label/`24 × 3` underline (`#FF6B00`) and red Chat badge (`#EF4444`); the bar-height and pinned-position asserts stay `80.dp` / window bottom. All other Home parity invariants — §4 floors, structure, exact copy, vertical order, DEC-005 chips, DEC-006 compact-height scroll/D1 acceptance, `360×640`…`800×1280` matrix, no clipping — stay **zero-tolerance unchanged**. This is a bar-colour/ownership rebaseline only, **not** a reopening of `v1.2.4` or `v1.3.0`.
3. **Contract gate:** DEC-007 is the contract gate for the ARC-79 `[DS-Home]` migration — no Home migration PR may merge with a navy bar or a feature-local bar. Feature-local bottom bars (including the Tournaments UEFA `UBottomBar`) are retired; `ArcAppShell.kt` renders exactly one `ArcBottomNav` for all 5 tabs. Cross-feature design-asserted consistency is gated by ARC-84.

## DEC-008 — Hero crop + tightened vertical rhythm (owner red-box directive, ARC-85)

**Status:** BINDING for `v1.2.4+`, supersedes DEC-004v2 §2 / §3.1 (`hero`, `SectionGap`) / §6 and the
DEC-006 §3 fold numbers **on the vertical axis only**. Nothing else in this document moves: structure,
exact copy, vertical order, every §3.2 horizontal metric, the §4 floors and the DEC-007 white bar stay
zero tolerance.

**Owner red-box directive (binding, verbatim intent):** on the approved `412 x 915` render the hero card
filled its whole `320.dp` band while its frozen copy block ended `213.dp` in, so a large **empty navy band
below the player's waist** was painted inside the card. The card must **END ~16dp below the lower of
(the "Register Now" button bottom, the figure's waist)** — i.e. remove the dead tail — and the hero **art
must be anchored to the BOTTOM** so the cropped figure emerges from the bottom edge with **no empty navy
band inside the card**. Title, orange dash, "Play . Compete . Enjoy", "Prize Pool: $5,000", "Register Now"
and "#10" must all stay inside.

**The replacement height is derived from the copy block, and the copy block is now measured, not estimated.**
CI run 52131491320 constrained the card to `229.dp` and the frozen copy Column's last child — the `48.dp`
"Register Now" CTA — came back starved at exactly `14.dp`. So the content budget was
`229 - 20 (padTop) - 14 (padBottom) = 195dp`, the stack above the CTA occupied `195 - 14 = 181dp`, and the
whole frozen block is `181 + 48 = **229dp**`. It never scales: no `sp` scaling, fixed inner spacers, frozen
`48.dp` CTA, fixed `250.dp` copy column at every width class. Hence

```
cropped card (copy bound) = 20.dp * s + 229.dp + 16.dp * s = 265.dp   at s = 1
DEC-008 crop              = 320.dp - 265.dp = 55.dp                    (the dead navy tail)
```

### 1. Cropped elastic hero (§2 replacement)

```kotlin
heroCopyBound = 20.dp * s + 229.dp + 16.dp * s                    // 265.dp at s = 1
hero          = clamp(availableHeight * 0.35f - 55.dp * s, heroMin, heroCopyBound)
heroCap       = heroCopyBound + 16.dp                             // 281.dp D4 growth ceiling
```

1. `heroFactor` stays **0.35**; the DEC-008 **`HeroCrop = 55.dp`** is subtracted **scaled by `s`** and the
   band moves by the same delta: compact `[160, 320] -> [160, 265]`, medium/expanded `[280, 320] ->
   [225, 265]`. Still fully scale-driven — every constant lives in `HomeResponsive`, `HomeMetrics.forViewport()`
   derives the rest, and no call site hardcodes a rendered hero dp or a device table.
2. The card hugs its copy with `heightIn(min = heroHeight, max = heroHeightMax)`, `heroHeightMax =
   HERO_COPY_BOUND + 16.dp = 281.dp`. **The guard is load-bearing:** ARC-70's D4 cap must bound hero
   growth (the defect was a `473dp` tablet hero) but capping *below* the copy block starves the Column's
   last child — which is precisely how the `48.dp` CTA became a `14.dp` sliver. The copy block is also
   **font-metric dependent**: CI measured `265dp` in the parity harness but `273dp` in an equivalent
   `412x915` window under the other theme, whose CTA was clipped to `44dp` by a band with 4dp of slack.
   16dp of guard absorbs that variance: the card still renders its own copy bound (`265dp` at s = 1), the
   CTA keeps `48.dp`, §4's floors hold without clipping, and hero growth stays bounded well below 320dp.
3. **Realized height:** `clamp(229 + 36 * s, heroHeight, 281)` = **259.6..265dp on every row of the §6
   matrix**, instead of a flat 320dp; the tail under the CTA is `16 * s` dp by construction, which is the
   owner's ~16dp red box. `HomeSpacing.SectionGap` drops to `16.dp` (§2 below), so the whole page loses
   `(320 - realized) + 5 * 8dp * s + 4dp ≈ 99dp` of vertical space.
4. **Art anchoring (binding):** the stadium image is bottom-anchored (`ContentScale.Crop` with
   `Alignment.BottomCenter`) and sized with `matchParentSize()` — so (a) the art never dictates the card
   height (that was the mechanism that pinned the hero to its cap) and (b) the figure's legs/feet meet the
   card's bottom edge: no navy band inside the card. Geometry check (accepted, no art change needed): at
   `412dp` the card is `380 x 265`, the `360 x 300` stadium vector is crop-scaled by width to `380 x 316.7`,
   so the bottom anchor sheds **~51.7dp off the TOP** — the roof arcs and the stars only. The player's head
   (art viewport `y 68..132`) stays fully inside, the orange belt/waist (`y 206..216`) lands ~88dp above the
   bottom edge, and the shorts, legs, feet and ball meet it. The drawn `#10` badge (`align(TopEnd)` + 88dp
   inset, ~61dp tall) ends ~115dp above the bottom edge. If the owner later wants the roof back, the fix is
   a tighter source crop in `ic_home_hero_stadium.xml` (follow-up visual item), not a taller card.

**Residual risk (accepted, recorded):** `HERO_COPY_BOUND` bakes the copy block's measured `229dp` into a
layout constant and the growth cap leaves `16dp` of slack above it. That is exact at the contract's
design conditions (`fontScale = 1`, no `sp` scaling of layout metrics, one-line title and single-line
tagline/prize inside the fixed `250.dp` copy column). Anything that grows the hero copy — a second title
line, a taller CTA, `sp`-scaled hero type, or accessibility font sizes that rewrap the copy — must
re-baseline `HERO_COPY_STACK` / `HERO_COPY_BOUND` **in the same PR**, because a cap below the copy block
starves the CTA. The DEC-006 D2 "no CTA clip" pin, the parity CTA-height pin and the matrix
`floors never breached` pin all go red if that happens; none of them may be relaxed to absorb it.

### 2. Tightened vertical rhythm (§3.1 replacement)

| Metric | DEC-004v2 | **DEC-008** | Note |
| --- | --- | --- | --- |
| `hero` band | `clamp(H*0.35, 160, 320)` | `clamp(H*0.35 - 55*s, 160\|225, 265)` | target and cap both drop 55dp to the copy bound |
| realized hero | `320.dp` (cap-bound) | **`259.6..265.dp`** | copy-bound after the crop (`229 + 36 * s`, growth cap `281.dp`) |
| hero internal bottom padding | `20.dp * s` | **`16.dp * s`** | this IS the red-box tail below the CTA |
| `HomeSpacing.SectionGap` | `24.dp * s` (`20.4..24.0`) | **`16.dp * s` (`13.6..16.0`)** | item 12dp / section 16dp |
| `HomeSpacing.ItemGap` | `12.dp * s` | **`12.dp * s` (unchanged)** | vertical only; horizontal stays 12dp |
| hero -> pager dots | `4.dp + 28 + 4.dp` = 36 | **`2.dp + 28 + 2.dp` = 32** | dot box stays 48x28 |
| top padding above hero, dots -> chips, chips -> "Featured" | `24 * s` each | **`16 * s` each** | one section gap, no extra spacers |
| feed bottom padding | `24 * s` | **`16 * s`** | follows the token |
| Featured / rail / quick tile / chip row / bars | `152/136/72/48/56/80` | **UNCHANGED** | §3.2 horizontal metrics frozen |

The skeleton hero block (it consumes `LocalHomeMetrics.heroHeight`) and `StableLazyLists` /
`EmptyPitch` / `SkeletonHome` section gaps (they consume `HomeSpacing.SectionGap`) follow this
re-baseline automatically; no component may re-hardcode `320.dp` or `24.dp`.

### 3. Re-baselined fold budget (DEC-006 §3 numbers SUPERSEDED)

Robolectric `0dp`-inset windows, measured `featured card bottom - (H - 80)`, `+` = overflow / scroll,
`-` = the primary fold fits above the pinned bar. **Middle column = the CI-measured overflow of run
52131491320**, where the hero card sat at that run's (too-low) 229dp cap; the DEC-008 column is that
measurement plus the only thing that changes afterwards: the hero card grows from that 229dp cap to its
copy bound, i.e. by `heroRealizedDp - 229` = `+36dp` at s = 1 and `+30.6dp` at s = 0.85. Anchoring on a
measurement instead of re-deriving the model is deliberate — the pins below are falsifiable against real
layout, not against my arithmetic.

| Row | DEC-006 §3 | 229-card measured | **DEC-008** | s | hero realized | Verdict |
| --- | ---: | ---: | ---: | ---: | ---: | --- |
| 360 x 640 | +319 | +195.4 | **+226** | 0.850 | 259.6 | scrolls — D1 accepted, floors intact |
| 360 x 800 | +177 | +43 | **+77.3** | 0.952 | 263.3 | scrolls — D1 accepted, floors intact |
| 393 x 873 | +112 | −22 | **+14** | 1.000 | 265.0 | hero+dots+chips+Featured header on screen; last 14dp of the card is not |
| 412 x 915 | +70 | −65 | **−29** | 1.000 | 265.0 | **fold fits** (zero-swipe fold) |
| 412 x 960 | +25 | −110 | **−74** | 1.000 | 265.0 | **fold fits** (zero-swipe fold) |
| 673 x 841 | +133 | −1 | **+35** | 1.000 | 265.0 | fold sections on screen; lower card rows scroll |
| 800 x 1280 | −306 | −441 | **−405** | 1.000 | 265.0 | zero swipe required — unchanged, wider margin |

Honest consequences that tests must pin (never relax):

1. **The `412 x 915` fold shows hero + dots + chips + Featured header + Featured card with no big gap**,
   exactly as the owner asked (`−29dp` of clearance above the pinned bar), and `Live Now` / `Quick Actions`
   follow one section gap later. The full feed still exceeds the viewport at every phone row, so the §4
   scroll fallback and the "no unreachable tail" pin are unchanged.
2. **D1 (compact-height fold overflow) stays ACCEPTED** and still applies at `360 x 640` / `360 x 800`; it
   also still bites marginally at `393 x 873` (+14) and `673 x 841` (+35), where everything above the
   Featured card is on screen and only the card's lower rows need the swipe. DEC-006 §2 is otherwise
   untouched: zero-swipe of the *whole* feed remains required only on tablet / expanded-height windows.
3. §4's "why compact zero-swipe is infeasible" arithmetic is restated with the cropped hero: the minimum
   floored fold is now `~780..806dp` versus `560..880dp` compact fold viewports — still infeasible at 360dp
   widths, floors still always win.
4. **A smaller hero does NOT automatically make every phone zero-swipe.** The first pass of this decision
   claimed −25/−4 fit values at `393 x 873` / `673 x 841` from a 193dp copy-block estimate; the real block
   is 229dp, so those two rows land just past the bar instead. The pins above are the corrected record.

### 4. DEC-008 §6 replacement — scaled metric table per size class (for Agent 6)

Illustrative `safeDrawing` insets as in §6 (`48.dp` status + `28.dp` gesture = `76.dp`); runtime
implementations read `WindowInsets.safeDrawing`. `hero target` = `clamp(H * 0.35 - 55 * s, 160|225, 265)`;
`hero realized` = `clamp(229 + 36 * s, hero target, 281)` — the copy-bound height the card actually renders.
Everything in the last five columns is UNCHANGED from DEC-004v2 §6.

| Size class / device | W × H | `availableHeight` | Col width | `s` | `hero` target | **`hero` realized** | `SectionGap` | `ItemGap` | Featured | Rail target | Quick tile | Chip row |
| --- | --- | ---: | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 360×640 phone | 360×640 | 564 | full | 0.850 | 160.0 | **259.6** | 13.6 | 10.2 | 129.2 | 115.6 (≥130) | 61.2 | 48.0 |
| 412×915 phone (baseline) | 412×915 | 839 | full | 0.999 | 238.7 | **265.0** | 16.0 | 12.0 | 151.8 | 135.8 | 71.9 | 48.0 |
| 412×960 phone (tall) | 412×960 | 884 | full | 1.000 | 254.4 | **265.0** | 16.0 | 12.0 | 152.0 | 136.0 | 72.0 | 48.0 |
| 393×873 phone | 393×873 | 797 | full | 0.949 | 226.8 | **263.2** | 15.2 | 11.4 | 144.2 | 129.0 (≥130) | 68.3 | 48.0 |
| 360×800 foldable cover | 360×800 | 724 | full | 0.862 | 206.0 | **260.0** | 13.8 | 10.3 | 131.0 | 117.2 (≥130) | 62.1 | 48.0 |
| 673×841 foldable open | 673×841 | 765 | 600 centered | 1.000 | 225.0 | **265.0** | 16.0 | 12.0 | 152.0 | 136.0 | 72.0 | 48.0 |
| 800×1280 tablet | 800×1280 | 1204 | 600 centered | 1.000 | 265.0 | **265.0** | 16.0 | 12.0 | 152.0 | 136.0 | 72.0 | 48.0 |

Fixed across every row: h-pad `16.dp`, rail card width `268.dp` + 3rd-card clip, top bar `56.dp`,
bottom bar `80.dp`, chips row `48.dp`, touch targets `>= 48.dp`, text `>= 13/12.sp`, Sora `tnum`
scores/prize unchanged, DEC-005 Tournaments-first chips with `NONE` default, DEC-007 white bar.

### 5. Parity re-baseline (Agent 6 / ARC-85)

* `HomeParityTest`: hero height asserted against the **cropped, copy-bound** realized value (±2dp), the
  **red-box tail** assert (`cardBottom - ctaBottom == 16 * s dp`, i.e. 16dp at this size), `hero <= 281dp`,
  `hero <= 300dp` (the crop must bite) and `ctaHeight == 48dp` (the cap may never starve the CTA);
  section-gap asserts move `24 * s -> 16 * s`; hero -> dots row `36 -> 32dp`; new fold-fits assert.
* `Dec004v2` oracle + `HomeResponsiveContractTest` §6 table + `PINNED` fold budgets move with this
  decision (they are the contract's own numbers; stale pins are a failure, not a pass).
* **Zero tolerance unchanged:** structure/copy/order, `16.dp` h-pad, `268.dp` rail + 3rd-card clip,
  `48.dp` chips/filter/CTA/targets, `13/12.sp` text floors, Sora `tnum`, `56/80dp` bars, DEC-005
  chips-first-Tournaments + `NONE` default, DEC-007 white bar, no clipping at any size class.

---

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

## 2. Elastic hero — **[SUPERSEDED on the vertical axis by DEC-008 §1: hero band
`[160, 320] -> [160, 265]` with a `55.dp * s` crop to the frozen copy block, growth cap `281.dp`]**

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
| `hero` | `300.dp` | ~~`clamp(availableHeight * 0.35f, 160.dp, 320.dp)`~~ **DEC-008: `clamp(H * 0.35f - 55.dp * s, 160.dp\|225.dp, 265.dp)`** | `>= 160.dp`; realized card hugs its `229 + 36 * s` copy block, growth cap `281.dp` |
| `HomeSpacing.SectionGap` | `24.dp` | ~~`24.dp * s`~~ **DEC-008: `16.dp * s`** | **DEC-008 band `13.6..16.0.dp`** (was `18..24.dp`) |
| `HomeSpacing.ItemGap` | `12.dp` | `12.dp * s` | `10.2..12.0.dp` |
| Featured card height | `152.dp` | `152.dp * s` | `heightIn(min = 128.dp)`; inner content wraps, never clips |
| Live rail card height | `136.dp` (intrinsic) | `136.dp * s` target | `heightIn(min = 136.dp * s)` with `wrapContent`; crest/score row `56.dp` + text floors are intrinsic minima (`>= 130.dp` realized) — never clip score or status |
| Quick-tile height | `72.dp` | `max(72.dp * s, 48.dp)` | `>= 48.dp` touch floor; `61.2..72.0.dp` |
| Category chip row height | `48.dp` | `48.dp` fixed | `>= 48.dp` touch floor; DEC-005 retires the former `88.dp` All-tile height and its `88*s` formula |
| Vertical card/section paddings | `12.dp`, `10.dp`, feed bottom `24.dp` | `12.dp * s`, `10.dp * s`, `24.dp * s` | Never scale below keeping text and icons unclipped |
| Top bar / bottom bar height | `56.dp` / `80.dp` | **FIXED** (`56.dp`, `80.dp`) | Top bar houses a `48.dp` bell target; bottom bar pinned |

### 3.2 Fixed horizontal metrics (zero tolerance, all size classes)

- Screen horizontal padding: `HomeSpacing.Horizontal = 16.dp`.
- Search + `48 × 48.dp` filter button row, `ItemGap` horizontal spacing.
- Category chips row: horizontally scrollable grey pills, height `48.dp` fixed (`>= 48.dp` touch floor); **no `88 × 88.dp` All tile (DEC-005)**; first chip is Tournaments, never vertically clipped.
- Featured card: full content width (`fillMaxWidth()` inside `16.dp` h-pad), left trophy band `132.dp`.
- Live rail: **`268.dp` card width**, `12.dp` horizontal gap, `16.dp` content padding, **3rd card clips at the right edge, no wrap**. `268.dp` is a horizontal metric and is NOT scaled by `s`.
- Quick actions: 2-column equal-weight grid inside `16.dp` h-pad, `ItemGap` horizontal spacing.
- Bottom bar: full width of the content column (or window on compact width), 5 tabs, each `>= 48.dp` touch target.

---

## 4. Hard floors and graceful scroll fallback (non-negotiable)

These floors apply at **every** `WindowSizeClass` and every `availableHeight`; they are never compromised to achieve zero scroll:

1. **Touch targets `>= 48.dp`** in both axes: hero CTA, category chips, bottom-bar tabs, See All, search bar, filter button, notifications bell, quick tiles, error Retry CTA.
2. **Text `>= 13.sp` body / `>= 12.sp` label.** Headings, greeting, hero copy, and section titles keep their frozen `HomeType` sizes. No `sp` scaling with `s`.
3. **Scores and prize keep Sora `tnum` full size** (`HomeType.Score`, `HomeType.ScoreSmall`, `HomeType.HeroPrize` with `Tabular` feature settings). Never scale, ellipsize, or wrap tabular scores/prize.
4. **Bottom bar pinned to the bottom of the window** (`HomeSpacing.BottomBarHeight = 80.dp`, `WindowInsets.safeDrawing` respected); it is never scrolled underneath and is always visible and tappable.
5. **No clipping at any size class:** no text, score, prize, icon, CTA, or card content is cut off by an elastic container.

**Scroll fallback rule:**

- Attach `verticalScroll(rememberScrollState())` to the feed column **iff `contentHeight > availableHeight - BottomBarHeight` at floors**. Equivalently: scroll is present exactly when the content measured with all §4 floors intact exceeds the viewport. No unconditional scroll on screens where the fitted content is shorter, and no artificial "no-scroll" clamp that breaks a floor.
- **Compact-height scroll is SPECIFIED (DEC-006).** A `360 × 640` phone — and every compact-height window whose floored fold exceeds the fold viewport — scrolls with all floors intact; **this is an explicit PASS, not a defect**. Do not crush floors to force zero scroll.
- **Zero-swipe is required ONLY on tablet / expanded-height windows (DEC-006).** "Zero swipe" means the entire floored content fits within the viewport above the pinned bottom bar with no scroll gesture (achieved on `800 × 1280` with the `<= 600.dp` centered column). On compact-height windows the primary fold overflows (D1), so graceful scroll-with-floors-intact is the expected contract outcome; D1 is accepted, not a failure.
- **Why compact-height zero-swipe is infeasible:** with the frozen 9-section vertical structure, `>= 48.dp` targets, `>= 13/12.sp` text, `hero <= 320.dp`, and no clipping, the minimum floored fold is ~`712.dp` versus `560..880.dp` compact fold viewports. §4 floors always win over zero-scroll; never fake zero-scroll by shrinking a floor.

---

## 5. Medium / expanded width — no stretched tablets

- All width classes `>= 600.dp` (Medium `600..839.dp` and Expanded `>= 840.dp`) use a **single centered content column capped at `600.dp` max-width** (`Modifier.widthIn(max = 600.dp)` + horizontal centering inside the `safeDrawing` box). Nothing stretches edge-to-edge on a tablet or unfolded foldable.
- Spacing is fixed at **`s = 1.0f`** (no vertical stretch or compression from a taller tablet viewport).
- Hero uses the max band `clamp(availableHeight * 0.35f, 280.dp, 320.dp)` (capped at `320.dp`).
- Horizontal metrics inside the capped column stay at §3.2 values (including `16.dp` internal h-pad, `268.dp` rail cards with 3rd-card clip, no `88 × 88.dp` All tile per DEC-005).
- `800 × 1280` is **Medium width / Expanded height** under `androidx.window` and `673 × 841` is **Medium width / Medium height**; both take the `600.dp` centered column by the `>= 600.dp` width rule.

---

## 6. Scaled metric table per size class (for Agent 6) — **SUPERSEDED by DEC-008: the DEC-008 §1/§3/§4 tables above are canonical**

Values are computed from the §2/§3 formulas. Illustrative `safeDrawing` insets for the table: `48.dp` status + `28.dp` gesture nav = `76.dp`; runtime implementations MUST read `WindowInsets.safeDrawing`, not these illustrative numbers. `Rail*` is the target height before its intrinsic-content floor (`>= 130.dp`).

| Size class / device | W × H | `availableHeight` | Width × Height class | Col width | `s` | `hero` | `SectionGap` | `ItemGap` | Featured | Rail target | Quick tile | Chip row height | Expected fit |
| --- | --- | ---: | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | --- |
| 360×640 phone | 360×640 | 564 | Compact × Medium | full | 0.850 | 197.4 | 20.4 | 10.2 | 129.2 | 115.6 (≥130) | 61.2 | 48.0 | **Scroll specified** (D1 accepted), floors intact |
| 412×915 phone (baseline) | 412×915 | 839 | Compact × Medium | full | 0.999 | 293.6 | 24.0 | 12.0 | 151.8 | 135.8 | 71.9 | 48.0 | **Scroll specified** (D1 accepted), 412dp sign-off |
| 412×960 phone (tall) | 412×960 | 884 | Compact × Medium | full | 1.000 | 309.4 | 24.0 | 12.0 | 152.0 | 136.0 | 72.0 | 48.0 | **Scroll specified** (D1 accepted), hero grows |
| 393×873 phone | 393×873 | 797 | Compact × Medium | full | 0.949 | 278.9 | 22.8 | 11.4 | 144.2 | 129.0 (≥130) | 68.3 | 48.0 | **Scroll specified** (D1 accepted), floors intact |
| 360×800 foldable cover | 360×800 | 724 | Compact × Medium | full | 0.862 | 253.4 | 20.7 | 10.3 | 131.0 | 117.2 (≥130) | 62.1 | 48.0 | **Scroll specified** (D1 accepted), floors intact |
| 673×841 foldable open | 673×841 | 765 | Medium × Medium | 600 centered | 1.000 | 280.0 | 24.0 | 12.0 | 152.0 | 136.0 | 72.0 | 48.0 | Centered column; scroll specified (D1 accepted) |
| 800×1280 tablet | 800×1280 | 1204 | Medium × Expanded | 600 centered | 1.000 | 320.0 | 24.0 | 12.0 | 152.0 | 136.0 | 72.0 | 48.0 | **Zero swipe required**, max-width col, hero max |

Fixed across every row: h-pad `16.dp`, **no `88 × 88.dp` All tile (DEC-005)** — first chip is Tournaments and default filter is `NONE`, rail card width `268.dp` + 3rd-card clip, top bar `56.dp`, bottom bar `80.dp`, touch targets `>= 48.dp`, text `>= 13/12.sp`, Sora `tnum` scores/prize unchanged.

---

## 7. Parity re-baseline (ARC-53 → DEC-004v2)

ARC-53 (`v1.2.3`) asserted fixed vertical heights; those vertical asserts are **superseded** on the vertical axis for `v1.2.4`. Everything horizontal and all copy/structure remain frozen except the explicit **DEC-005** All-tile removal delta below.

| Invariant | ARC-53 (`v1.2.3`) | DEC-004v2 + DEC-005 (`v1.2.4+`) |
| --- | --- | --- |
| Horizontal metrics (`16.dp` h-pad, `268.dp` rail card width + 3rd-card clip, `48.dp` filter) | Zero tolerance | **UNCHANGED — zero tolerance** (former `88.dp` All tile width removed by DEC-005) |
| Section structure, exact copy, vertical section order | Zero tolerance | **UNCHANGED — zero tolerance**, except DEC-005 removes the orange `88 × 88.dp` "All" tile; chips row starts with Tournaments, default filter `NONE`; EX-3 retired for Home (`v1.2.3` historical) |
| Vertical geometry (hero `300`, featured `152`, `SectionGap = 24`, `quick tile = 72`) | Fixed asserts (±2 dp) | **SUPERSEDED** by `hero`, `s`, and §3.1 formulas (±2 dp against computed value) |
| Accessibility floors (`>= 48.dp` targets, `>= 13/12.sp` text, Sora `tnum` scores + prize, TalkBack roles/contentDescriptions, EX-1/EX-2 owner exceptions) | Asserted | **UNCHANGED — never breached at ANY size class** |
| Scroll | Always-present `verticalScroll` under pinned bar | **Present iff `contentHeight > availableHeight - BottomBarHeight` at floors**; compact-height scroll-with-floors-intact is SPECIFIED (DEC-006, D1 accepted); zero swipe required only on tablet/expanded |
| Bottom bar | Pinned to window bottom (navy) | **Pinned, always visible, never scrolled under; COLOUR REBASELINED by DEC-007 → WHITE `#FFFFFF` + orange active + 1dp hairline** |
| Clipping | No clipping @412×915 | **No clipping at ANY size class** |
| Tablet width | Not constrained | **Capped `600.dp` centered column, `s = 1.0`, hero max band** |

Test assertion rule for Agent 6: assert formulas against measured `availableHeight` and `WindowSizeClass` (±2 dp tolerance), assert §4 floors as absolute inequalities (no tolerance below floor), assert structure/text/order with exact zero tolerance, and assert `scrollEnabled == (contentHeight > viewport)`.

---

## 8. Consumption guide

- **Agent 4 (layout, ARC-61 / ARC-66):** implement `WindowSizeClass` + `safeDrawing` + `BoxWithConstraints` measurement at the `HomeScreen` boundary; compute `availableHeight`, `s`, and `hero` once and pass them down; apply §3.1 vertical scaling only, keep §3.2 horizontal values fixed; enforce §4 floors and the conditional `verticalScroll`; center a `<= 600.dp` column at width `>= 600.dp`. Under DEC-005 remove the orange `88 × 88.dp` All tile from the populated chips row and default filter state to `NONE`.
- **Agent 5 (components, ARC-63 / ARC-67):** accept scaled vertical heights as parameters; use `heightIn(min = ...)`/`wrapContent` so cards never clip; keep `>= 48.dp` clickable bounds, `>= 13/12.sp` text, full-size Sora `tnum` scores/prize, and `268.dp` rail cards with 3rd-card clip. Under DEC-005 remove the All-tile block from `SkeletonHome` so the skeleton row starts with the Tournaments pill.
- **Agent 6 / DS-Home tests (ARC-64 / ARC-68 / ARC-79):** build the §6 matrix at runtime-injected `availableHeight` / size classes (Robolectric or Compose `setContent` with `WindowMetrics`/insets fakes), assert the §7 invariants, include `360 × 640` scroll-with-floors as an explicit **pass**, and verify no clipping and a visible pinned bottom bar at every row. Under **DEC-006**, assert scroll-with-floors-intact (D1 accepted, not a defect) on compact-height rows and **zero swipe required only on tablet/expanded** (`800 × 1280`). Under DEC-005 drop All-tile presence/size assertions, assert the chips row's FIRST element is Tournaments with no orange `88 × 88` tile, and assert default `NONE` (no active chip). Under **DEC-007**, rebaseline the bar-colour assertion from `HomeColors.Navy` to WHITE `#FFFFFF` surface + orange active + `1.dp` `#E9EDF5` hairline; all other parity assertions remain zero tolerance.

---

## 9. Versioning and release boundary

- **DEC-008 (ARC-85)** rebaselines the vertical budget only (hero band cropped `320 -> 265` to its copy
  block, growth cap `281`, `SectionGap 24 -> 16`, fold numbers). It supersedes DEC-004v2 §2/§3.1/§6 and DEC-006 §3 as marked there; DEC-007 (white bar) and
  every §3.2 horizontal metric and §4 floor survive untouched.
- DEC-004v2 (ARC-59, PR #55), DEC-005 (ARC-65, PR #59), and DEC-006 (last open contract item, D1 accepted) all ship **`v1.2.4`**. None of these docs merges creates a migration, release, or APK; the `v1.2.4` annotated tag is cut on the final green master head.
- **DEC-007 (ARC-78/79)** governs the App-Wide Design System Unification cycle (after `v1.3.0`); it supersedes only the bottom-bar colour/ownership assertions here and points to `docs/contracts/design-system.md` FROZEN v1 for the shared shell.
- Home Parity remains **closed at annotated `v1.2.3`** (commit `dfb856c`, release `https://github.com/AlkasimDus/Arc/releases/tag/v1.2.3`); **`v1.2.3` EX-3 (All tile) stays historical**, never retroactively failed.
- No production secrets, remote config, database, or live Supabase state change under ARC-59.
