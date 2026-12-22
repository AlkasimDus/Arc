# Arc Chat — Phased Build Pack (for AI-agent handoff)

**Created:** 2026-12-17 · **Reference implementation:** SEFBubble chat · **Status:** Phase 5 Steps 1–8 delivered 2026-12-19 — completion report submitted, PO review pending

**Locked scope answers (Phase 0,2026-12-18):** voice **IN V1** (Phase 6 active) ·
SEFBubble = **checklist design path** (no source) · Firebase project **ready** ·
lock-screen privacy = **user setting, default hidden** (Phase 7 adds the toggle) ·
read receipts **+ typing indicators IN V1** (Phases 1/5 include both).

## How to use this pack
1. Give the agent **exactly one phase file per session** (`phase-N.md`), nothing else.
2. The agent must **stop after its report** — the PO reviews and approves before the next phase.
3. A phase is only "done" when its **Gate** passes (build → tests → APK → commit → report).
4. If a phase surfaces a scope question (marked **PO CHECKPOINT**), the agent stops and asks — it never decides scope itself.

## Phase index

| Phase | File | Outcome | Status |
|-------|------|---------|--------|
| 0 | `phase-0.md` | Technical audit: Arc + SEFBubble reference; scope confirmations | ☑ complete 2026-12-18 |
| 1 | `phase-1.md` | Chat system architecture doc (`docs/09-chat-architecture.md`) | ☑ approved 2026-12-18 |
| 2 | `phase-2.md` | DB schema, RPCs, RLS, migrations — applied + verified live | ☑ complete 2026-12-18 |
| 3 | `phase-3.md` | Chat UI/UX component spec (extends docs/04 §E, docs/05) | ☑ approved 2026-12-18 |
| 4 | `phase-4.md` | Core messaging: conversations, send/receive text, inbox, status | ☑ delivered 2026-12-18 |
| 5 | `phase-5.md` | Realtime: live sync, recovery, pagination, typing/delivery | ◐ Steps 1–8 delivered 2026-12-19 — completion report submitted |
| 6 | `phase-6.md` | Voice messages: record → upload → play (**PO-optional**, see Phase 1) | ◐ C1/C2 implementation and current-head tests delivered; C3 handoff and overall Phase 6 acceptance remain gated |
| 7 | `phase-7.md` | Push notifications: FCM, privacy, dedup, tap-to-conversation | ☐ |
| 8 | `phase-8.md` | Security & privacy: RLS test matrix, block/report/abuse enforcement | ☐ |
| 9 | `phase-9.md` | QA: multi-account, offline, slow network, notification matrix | ☐ |
| 10 | `phase-10.md` | Optimization, accessibility, release readiness (→ Stage 10) | ☐ |

## Global scope decisions (binding for every phase)
- **Backend is LIVE Supabase from Phase 2 on** — chat is not mock-first (unlike tournaments).
  The mock pattern still applies only to *UI-state tests* via fake repositories at the VM level.
- **V1 chat scope (locked 2026-12-18):** 1-on-1 text (PRD FR-CH-01..06) + notifications
  + block/report + **voice (Phase 6 active)** + **read receipts & typing indicators**
  (designed Phase 1, delivered Phase 5).
- **SEFBubble is a functional reference, not a code transplant** — same capabilities, Arc's
  architecture, design system and docs discipline.
- **Queue impact:** this track replaces the active queue position; D1 Termux stays parked;
  FCM work happens in Phase 7 (absorbs old D2); admin/Supabase wiring stays a separate track.

## SEFBubble capability checklist (must survive into Arc)
1. One-to-one conversations
2. Text messaging
3. Voice message drafts (→ full voice lifecycle in Arc Phase 6, PO-optional)
4. Conversation & contact management
5. Supabase authentication + Row Level Security
6. Firebase Cloud Messaging notifications
7. Private lock-screen notification content option
8. Notification deduplication
9. Tapping a notification opens the correct conversation

## App facts every phase agent must know
- **Stack:** Android, Jetpack Compose, single `:app` module, package-by-feature
  (`feature/chat/…`), Hilt, MVVM + unidirectional flow, Navigation Compose.
- **Docs drive everything:** PRD `docs/03` §4.4 (FR-CH-01..06), UI/UX `docs/04` §E
  (SCR-16/17), design system `docs/05` (message bubble: navy-700 outgoing / navy-800
  incoming, max width 78%, r=18 tail=4), architecture `docs/06`, DB `docs/07` + `docs/08`.
- **Backend:** Supabase project `eArena` (ref `krqhbunzsyzooghthhwt`). The Arena Supabase
  connector provides `create_migration`, `execute_query`, `get_auth_config` — use it for all
  DB work and RLS verification. Publishable key ships in the APK; service secrets never do.
- **Existing tests:** baseline **142 tests / 23 classes, 0 failures** — every phase must end
  at or above baseline, never below.
- **Navigation:** Chat tab exists (`TopLevelDestination.Chat` → placeholder `ChatScreen`).
  Conversation detail route does NOT exist yet (added in Phase 4).
- **Current chat code:** only `feature/chat/ChatScreen.kt` placeholder.

## Build & verification recipe (every gate — no exceptions)
> **Superseded note (2026-12-18):** `ENV-SETUP.md` is the build authority — its addenda
> override this block (direct builds from `/home/user` work; compile/test daemons now need
> `-D org.gradle.jvmargs="-Xmx768m -XX:MaxMetaspaceSize=512m"`; APK = the manual-d8 ritual).
```bash
# after every source edit: sync workspace → build dir
export JAVA_HOME=/var/tmp/toolchain/jdk-21.0.13.1+2 ANDROID_HOME=/var/tmp/android-sdk GRADLE_USER_HOME=/var/tmp/gradle-home
cd /var/tmp/arcproj
cp -r /home/user/app/src/main/java/. app/src/main/java/ && \
cp -r /home/user/app/src/test/java/. app/src/test/java/ && \
cp /home/user/app/src/main/res/values/strings.xml app/src/main/res/values/strings.xml

# Phase A — compile (NEVER pass -D jvmargs; two-phase is mandatory on this 1.9 GB box)
./gradlew :app:compileDebugUnitTestKotlin --console=plain --offline --no-watch-fs --no-daemon --max-workers=2
# Phase B — tests (unfiltered run = canonical green)
./gradlew :app:testDebugUnitTest --console=plain --offline --no-watch-fs --no-daemon --max-workers=2
# APK
./gradlew :app:assembleDebug --console=plain --offline --no-watch-fs --no-daemon --max-workers=2
# APK lands at /var/tmp/earena-build/app/outputs/apk/debug/app-debug.apk → cp to /home/user/Arc-0.1.0-debug.apk
```
Pre-build sweeps on any new/edited file: compact Kotlin tokens (`in1`→`in 1`, `to2`→`to 2`,
`until3`→`until 3`), `else1.dp`→`else 1.dp`, `drawLine(stop=)`→`drawLine(end=)`.
Validate `strings.xml` with `python3 -c "import xml.dom.minidom; xml.dom.minidom.parse('src/main/res/values/strings.xml')"`.

## Agent report format (end of every phase)
1. What shipped · 2. Design/DB decisions · 3. Test results (counts, classes, log path) ·
4. APK (bytes + md5) · 5. Commit hash + stats · 6. Deviations/risks ·
7. PO checkpoints / next phase readiness.
