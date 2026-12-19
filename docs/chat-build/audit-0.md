# Phase 0 Audit — Arc + SEFBubble reference (chat track)

**Date:** 2026-12-17/18 · **Author:** agent (PO session) · **Status:** ✅ build gate green; PO checkpoints pending (§4)
**Inputs:** workspace read-only inspection, Supabase connector, `ENV-SETUP.md`, this pack's README.

---

## 1. Arc architecture audit (read-only — no code changed)

### Navigation
- Single `NavHost`, 5 tabs, start = Home: `Home · Tournaments · Friendlies · Chat · Profile`
  (`ArcAppShell.kt`, locked by `ArcNavigationTest`).
- Increment routes exist only for tournaments: `TournamentRoutes.CHAMPION_LEAGUE`,
  `DETAIL_PATTERN = tournaments/{id}`, `BRACKET_PATTERN = tournaments/{id}/bracket`.
- **Chat is tab-only:** `TopLevelDestination.Chat` → `ChatScreen()` placeholder.
  **GAP: no `ChatRoutes`, no `chat/{conversationId}` route** (Phase 4 must add both —
  this is also the notification deep-link target for Phase 7).

### DI (Hilt)
- Modules today: `core/data/SupabaseModule` (Singleton SupabaseClient),
  `feature/tournaments/data/TournamentDataModule`, a module inside
  `feature/championleague/data/ChampionLeagueRepository.kt`.
- **Chat will add one data module** following the tournaments pattern
  (interface + impl + `@Provides` binding; fake repos for VM tests).

### Supabase client
- `SupabaseModule` builds `createSupabaseClient(BuildConfig.SUPABASE_URL, SUPABASE_ANON_KEY)`
  and installs **Auth + Postgrest + Realtime + Storage** — realtime and storage needed by
  chat are already wired at the client level.
- `build.gradle.kts:30-33`: URL `https://krqhbunzsyzooghthhwt.supabase.co`; only the
  publishable key ships in the APK (RLS = security boundary; service secrets never in app).

### Error handling / state
- `core/domain`: `AppError { Network, Serialization, Unknown }`, `AppResult<T>
  { Success, Failure }` — every chat repository/VM must use this pair (pattern proven in
  SCR-08..11).
- State pattern: `XxxState` + `sealed XxxIntent` + `onAction` + Robolectric content tests
  on stateless `XxxContent(...)` composables — chat follows it verbatim.

### Design system
- `ArcColors` (orange/navy/white-grey only), `ArcTheme` light default.
- docs/05 already specifies the **message bubble**: max width 78%, r=18 (tail corner 4),
  outgoing `navy-700`/white, incoming `navy-800`/`#F2F4F7`, time as Caption inside bubble.
- docs/04 §E specifies SCR-16 (inbox) and SCR-17 (thread) including long-press menu,
  day dividers, delivery ticks (V1: delivered only), 1000-char counter.

### Chat-adjacent inventory
| Item | State |
|---|---|
| `feature/chat/ChatScreen.kt` | placeholder: title + `ArcEmptyState` ("No conversations yet") |
| PRD §4.4 FR-CH-01..06 | approved (1:1, realtime+persist, unread inbox, server-side block, report queue, input validation) |
| docs/04 SCR-16/17 rows | present (to be extended in Phase 3) |
| Gradle deps | `supabase-realtime`, `supabase-storage`, auth — present |
| Tests | baseline **142 tests / 23 classes / 0 failures** — re-confirmed green post-recovery (this audit's gate) |

### Confirmed GAPS (what phases must build)
1. **No Firebase/FCM/google-services anywhere** in `app/build.gradle.kts`, root
   `build.gradle.kts`, `settings.gradle.kts`, version catalog → Phase 7 hard dep +
   `google-services.json` (PO input).
2. **No conversation route / ChatRoutes** → Phase 4.
3. **Chat tables EXIST (audit correction, Phase 1):** live project has all 13 Stage-7
   tables including `conversations`, `messages`, `blocks`, `reports`, `push_tokens`,
   `notifications` (connector-verified) — migrations `001–004` applied the full docs/07
   plan. Chat work = **additive migration `005_chat_v1`** (read state, voice columns,
   privacy flag, rate trigger, inbox/mark-read RPCs, `chat-audio` bucket) + verification,
   per `docs/09-chat-architecture.md` §3.
4. No chat repository/ViewModels/strings namespace (`chat_*`).
5. No device-token table, no FCM send path, no notification channel code.

## 2. SEFBubble reference audit

**Source not provided in this session** → audit performed from the README capability
checklist only. Evidence still missing (request from PO in Phase 0 review, or the
capability list suffices to design from scratch):

| Capability | Known from checklist | Missing evidence |
|---|---|---|
| 1:1 conversations | yes | table design, pair-uniqueness approach |
| Text messaging | yes | message states, ordering key, edit/delete policy |
| Voice drafts | yes (draft stage) | full lifecycle in Arc = Phase 6 (PO-optional) |
| Conversation/contact mgmt | yes | inbox query shape, archive/hide behavior |
| Supabase auth + RLS | yes | policy matrix details |
| FCM notifications | yes | payload shape, send mechanism (webhook/Edge/none) |
| Lock-screen privacy | yes | default mode + whether user-setting in V1 |
| Notification dedup | yes | dedup key |
| Tap → correct conversation | yes | routing/deeplink mechanics |

**If the PO supplies SEFBubble sources (path/paste), this table gets a third column
"SEFBubble actual" before Phase 1 starts; otherwise Phase 1 designs from column 2.**

## 3. Environment audit

### Connector (live, read-only)
- `get_auth_config` ✓ full config retrieved (this session).
- `list_migrations` ✓ exactly 4 Stage-8 migrations, none chat.
- Template writes are schema-blocked (docs/08 §4.1) — irrelevant to chat phases except
  Phase 7 notification content (in-app, not email).

### Infrastructure event + recovery (this session — timeline)
1. **22:03** — `/var/tmp` wiped by platform maintenance (documented event class:
   `scripts/build-apk.sh` notes the same wipe on 2026-12-16). Lost JDK, SDK, Gradle
   home, build copy, test results.
2. **Recovered via `ENV-SETUP.md` migration** from durable masters in `/home/user`:
   gradle-home (modules-2 + wrapper) ✓ · JDK 21 ✓ · SDK (build-tools/licenses/
   platform-tools + **android-37.2 complete: 11,405/11,405 files**, aapt2 ✓) ✓ ·
   Robolectric jar ✓ · `/var/tmp/arcproj` copy ✓ (`local.properties` correct).
   `android-36` platform repeatedly failed on JuiceFS FUSE `tar EOF` stalls — **not
   needed** (build requires android-37.2 + build-tools/36.0.0 only).
3. **Cold rebuild OOM saga:** one-shot compile OOM-killed (daemon 1.35 GB vs 1.98 GB
   box, post-restart baseline ~549 MB). Staged recovery green: KSP ✅ 17 s ·
   `compileDebugKotlin` ✅ 37 s · `compileDebugUnitTestKotlin` ✅ 55 s (Phase A).
4. **Test-run wedge:** the first `testDebugUnitTest` retry wedged the whole sandbox
   (orphaned Gradle + memory pressure → command/file-write layer unresponsive for
   ~30 min across turns). Required platform-side workspace restarts.
5. **Final green (00:13):** fresh workspace, all `/var/tmp` pieces survived, stray
   Java processes cleared, baseline memory dropped to ~230 MB (1.75 GB available) —
   `testDebugUnitTest` completed **BUILD SUCCESSFUL in 1 m 39 s**.

### Build gate — ✅ PASSED
| Stage | Result |
|---|---|
| Phase A `compileDebugUnitTestKotlin` | ✅ green (staged recovery) |
| Phase B `testDebugUnitTest` (unfiltered, canonical) | ✅ **142 tests / 0 failures / 23 classes** |
| APK sanity | `Arc-0.1.0-debug.apk` md5 `a353828070647ea2a54f7e08ef496460` intact |

### Standing lessons (carry into chat phases)
- Cold builds on this box must stay **staged** (KSP → compile → test compile → tests,
  separate Gradle invocations); never one-shot after a wipe.
- Run risky/long builds so they are **killable** (background process + stop) — an
  unkillable orphan wedged this sandbox once already.
- `ENV-SETUP.md` remains the recovery bible; masters live in `/home/user` only.

## 4. PO checkpoints — ANSWERED (2026-12-18, verbatim selections)

| # | Question | Answer | Impact |
|---|---|---|---|
| 1 | Voice messaging in V1? | **YES — voice in V1** | Phase 6 stays in the pack and will be built |
| 2 | SEFBubble source location? | **Design from the capability checklist** | No SEFBubble code evidence; §2 column 3 = Phase 1's permanent input |
| 3 | Firebase project + `google-services.json` exists? | **YES — ready** | Phase 7 has no prerequisite blocker |
| 4 | Lock-screen notification privacy default? | **User setting, default hidden** | Phase 7 includes a privacy toggle (default = private/hidden) |
| 5 | Read receipts / typing indicators in V1? | **BOTH in V1** | Phase 1 must design seen-state + typing; Phase 5 ships both realtime events (larger scope than the original PRD) |

## 5. Open items for Phase 1 entry — ALL CLEAR
1. ✅ §3 build gate green (142/142, 23 classes).
2. ✅ §4 answers recorded.
3. ~~SEFBubble sources~~ — resolved by checkpoint 2 (checklist design path).

**→ Phase 0 COMPLETE. Phase 1 may start after PO approval of this report.**
