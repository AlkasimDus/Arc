# 13 — Arc Champions Cup overview (design → code)

Ships the attached "Arc Champions Cup" frame to Compose. This is the SCR-10
tournament detail (`tournaments/{id}`), rebuilt around the frame's navy hero and
icon tabs instead of the previous light summary card + pill tabs.

Source of truth: the frame export (`Arc Champions Cup`, 1536×2752 px, 3.7305 px
per dp — i.e. a 412dp phone). The Figma connection on this workspace can read
credentials but is denied access to the team's file list, so the export was
measured directly; paste the file URL into a follow-up and the numbers below can
be re-read from the frame's variables instead of sampled pixels.

## 1. Frame measurements → tokens

Every value is the frame's pixel measurement divided by 3.7305 and snapped to
the nearest whole dp. Component tokens live in
`ui/TournamentOverviewScreen.kt`; colour/type otherwise come from the frozen v1
tokens (`UC`, `UT`, `ArcType`).

| Frame element | px | dp used | Notes |
| --- | --- | --- | --- |
| Hero height (status bar → white) | 665 | — | hero is content-sized + status-bar inset |
| Hero navy | `#021A3E` | `UHeroNavy` | deeper than `ArcInk (#091326)` so the hero reads as a surface |
| Orange (pill, wedge, block, links) | `#F96400` | `UC.Orange #FF6B00` | brand accent; 5% lighter than the frame export |
| Hero rule / meta separators | 18% white | `UHeroRule` | 1dp hairline, 1×16dp vertical rules |
| Badge disc | 118 | 32 | `ic_cup_arc_shield` |
| Status pill | 283×68 | 76×18 | 7dp corners, 11sp bold uppercase |
| Title | cap 93 | `ArcType.DisplayLg` | Sora ExtraBold 32sp, −0.6sp tracking |
| Tagline | cap 40 | `ArcType.Body` 14sp | 85% white |
| Meta labels | cap 41 | `ArcType.Label` 12sp semibold | icon 17dp + 7dp gap |
| Hero gutter | 84 | `UHeroGutter` 24 | aligns with card content, not the card edge |
| Corner wedge | 355×336 | 96×90 | triangle from the top-right corner |
| Tab bar | ×237 | 64 | white, hairline-free, five equal tabs |
| Tab icon / label | 89 / cap 38 | 24 / 13sp semibold | navy for every tab; state is the underline |
| Active underline | 183×10 | 48×3 | flush with the tab bar's bottom edge |
| Card side gutter | 35 | `UCardGutter` 10 | cards bleed wider than the text column |
| Card corner radius | ×36 | `UCardRadius` 12 | no shadow, no border (v1 separation rule) |
| Card inner padding | 49 | `UCardInner` 14 | 10 + 14 = 24 = hero gutter |
| Card title | cap 59 | `ArcType.TitleSm` 20sp | Sora bold navy |
| Card link | cap 40 | 13sp semibold | orange, 16dp arrow, 32dp tap target |
| Standing row | 152 pitch | ≥40 | 1dp hairline only between rows |
| Rank / numeric cells | — | 18 / 32 / 34 | P·W·D·L 32dp, GD 34dp, Pts 32dp, end-aligned |
| Group crest disc | 100 | 28 | navy disc, 14sp white letter |
| Points cell | cap 51 | 17sp bold | the only orange numeral |
| Kickoff block | 346×155 | 92×42 | 10dp corners, 15sp bold time over 12sp date |
| Fixture row | ×154 | 12dp vertical padding | crest + name · block · crest + name |

## 2. Anatomy and behaviour

`UTournamentHero` → `UTournamentIconTabs` → `UTournamentOverviewBody`:

- **Hero** — badge, status pill (`UPCOMING` orange / `LIVE` green / `FINISHED`
  muted, content description kept from the old surface), tournament name,
  tagline, then `prize · players · kickoff` meta. All strings are rendered from
  `ArcChampionsCupSeed.tournament()` + `.overview()`, nothing is hardcoded.
- **Tabs** — `Overview · Table · Fixtures · Bracket · Teams`, each a `Role.Tab`
  with `selected` semantics. Table / Fixtures / Bracket / Teams reuse the
  existing minimalist views unchanged, including the bracket's match-detail
  drill-down.
- **Standing card** — header glyph + title + `View All Groups` (switches to the
  Table tab), the `# · Players · P W D L GD Pts` header, and the four group rows
  with letter crests. Each row is one accessibility node ("Rank 1, Alpha FC,
  9 points").
- **Upcoming Fixtures card** — `View All` switches to the Fixtures tab; each row
  is a 48dp-tall button that opens the live Fixtures tab. The orange kickoff
  block is the frame's centrepiece: time on line 1, date on line 2.

The frame carries no back affordance (the badge owns the top-left corner) and it
keeps the bottom navigation visible with **Tournaments** active. `ArcAppShell`
now renders the bar on `tournaments/{id}` for exactly that reason, so tapping
Tournaments pops back to the list and system back still works.

## 3. Deliberate deviations

1. **Canvas** — frame `#F7F7FB`, app `ArcCanvas #F3F5F9`. Token discipline wins;
   the extra contrast also survives outdoor/brightness QA better.
2. **Orange** — frame `#F96400`, app `ArcOrange #FF6B00` (frozen brand accent).
3. **No shadow** — the export has a very soft card shadow; v1 bans elevation, so
   cards separate by surface tint only.
4. **Status bar** — the shell pads every destination below the status bar, so the
   hero starts under it rather than behind it. Blending it would need a
   shell-wide inset change; noted for the design-system backlog.
5. **Nested card nav** — `View All Groups` / `View All` switch tabs instead of
   pushing routes, keeping one back stack entry for the whole cup.

## 4. Files

| File | Change |
| --- | --- |
| `ui/TournamentOverviewScreen.kt` | new — hero, icon tabs, Standing + Upcoming Fixtures cards |
| `ui/TournamentDetailScreens.kt` | `UDetailScreen` re-hosted on the new chrome; ARC-80 overview blocks removed |
| `data/ArcChampionsCupSeed.kt` | group crests, `timeLabel`/`dateLabel`, two group kick-offs |
| `app/src/main/res/drawable/ic_cup_*` | new vectors: grid, swords, bracket tree, teams crest, bars, Arc shield badge |
| `navigation/ArcAppShell.kt` | bottom bar visible on the tournament detail, Tournaments selected |
| `test/.../TournamentParityTest.kt` | detail assertions rewritten to the new frame |
| `test/.../TournamentOverviewScreenshotTest.kt` | new 412×915 evidence render → `app/reports/tournament-overview-screenshots/overview_412dp.png` |
| `docs/13-overview-spec-render.png` | layout proof rendered from these dp values (not a Compose capture — see §5) |

## 5. Render evidence

`TournamentOverviewScreenshotTest` is the evidence source of truth: it captures
`UDetailScreen` at 412×915 (mdpi, `1dp == 1px`) and writes
`app/reports/tournament-overview-screenshots/overview_412dp.png`, the same
convention as the Home parity render.

`docs/13-overview-spec-render.png` is a **layout proof**, not a Compose capture:
this workspace has no JDK/Android SDK, so the PNG was drawn from the exact dp
values above with the repo's own bundled Sora/Inter variable fonts and the same
`ic_cup_*` / `ic_home_*` vector paths (plus the shell's bottom bar, which
`ArcAppShell` draws, not this composable). Regenerate the real capture by
running the test.
