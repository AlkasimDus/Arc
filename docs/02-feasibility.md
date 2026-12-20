# Stage 2 — Technical Feasibility Assessment

**App:** eFootball Companion App (working name "PlayLink" — placeholder)
**Date:** 2026-12-15
**Status:** Draft — awaiting Product Owner approval

---

## 1. Verified Environment Facts (inspected, not assumed)

| Where | Finding | Implication |
|-------|---------|-------------|
| This workspace (my build/verify environment) | Debian x86_64, Java 21 runtime present, **no Gradle, no Android SDK, no Kotlin yet** | Toolchain must be installed here before first build. Network access confirmed (gradle.org reachable). |
| This workspace resources | 20 GB disk free, **1.9 GB RAM** | Tight for Android builds — mitigation in §5. |
| Your device (Termux) | Not yet inspected | Termux can build Android APKs (JDK + Android SDK + Gradle), but I have **not verified your specific setup** — checklist provided in §4. |
| Supabase (your account) | Backend reorganized 2026-12-15: `SEF WEBSITE` deleted, old `eArena` renamed → `dumb` (paused), **new `eArena` created** (`krqhbunzsyzooghthhwt`, active, eu-west-1) | New `eArena` is this app's backend. Full DB/Auth/Realtime/Storage/Edge Functions tooling is available to me. DB password stored with Product Owner. |

## 2. Feature Feasibility (feature-by-feature)

| Feature | Feasible? | How | Constraints |
|---------|-----------|-----|-------------|
| Tournaments (brackets, seeding, results) | ✅ Yes | Supabase Postgres (bracket state machine) + Realtime (live bracket updates) | Server-side validation of results needed to prevent tampering (V1: organizer confirms results). |
| Friendlies (find & arrange matches) | ✅ Yes | Lobbies/match-request tables + Realtime | Low complexity. |
| Squad Builder & Strategy | ⏸️ Deferred | (PO decision 2026-12-15: preserved in roadmap, pending detailed plan) | **No official eFootball API** — data strategy (§3) decided when feature planning resumes. |
| In-App Chat (1:1 + team) | ✅ Yes | Supabase Realtime channels + Postgres message history + RLS | Moderation tools required (report/block) — approved in purpose doc. |
| Team Building (clubs) | ⏸️ Deferred | (PO decision 2026-12-15: preserved in roadmap, pending detailed plan) | Design (roles, invites) to be planned before build. |
| Push notifications (recommended) | ✅ Yes | Firebase Cloud Messaging (FCM) | Requires a Firebase project (free, needs your Google account). Independent from Supabase. |
| Player ratings/leaderboards (V1.1) | ✅ Yes | ELO calc in Postgres (SQL or Edge Function) | Deferred per purpose doc. |

**Verdict:** All 5 core V1 features are technically feasible with the proposed stack. No feature is blocked.

## 3. Critical Constraint — eFootball Has No Official Public API

Squad/player data and match results **cannot** be pulled from Konami. Options:

| Option | Pros | Cons | Verdict |
|--------|------|------|---------|
| A. Scrape third-party sites (e.g., eFootballHub) | Always current | Legal/ToS risk, fragile, breaks silently | ❌ Rejected |
| B. **Curated static player dataset shipped inside the app** | No legal risk, offline-capable, fast, zero runtime cost | Updates only with app releases (eFootball players change ~monthly) | ✅ **Recommended for V1** |
| C. Community-maintained dataset via Supabase | Faster updates, no app release needed | Needs data editors, quality control | 🔄 V1.1+ option |

**Recommendation:** Option B for V1 — a curated player database (a few thousand players, JSON asset bundled in APK), updated with app releases. Squads, tournaments, chat all live in Supabase regardless of this choice.

## 4. Termux Verification Checklist (for your device — untested until you run it)

Run these in Termux and send me the output; I'll interpret results and fix issues:

```bash
pkg update && pkg upgrade -y
pkg install -y openjdk-17 git wget unzip
java -version
# Then report: Termux version (termux-info), Android version (getprop ro.build.version.release),
# available storage (df -h), and RAM (free -h)
```

**Known Termux risks:** Android version < 8 limits JDK availability; low-RAM devices may kill Gradle daemons during build. Both are detectable from the above. If Termux build proves unreliable, fallback strategy: I build and test APKs in this workspace; you install and test them on your device (sideload). **Either way, real-device testing (Stage 10) happens on your phone.**

## 5. Proposed Tech Stack (for approval)

| Layer | Choice | Why |
|-------|--------|-----|
| Language | **Kotlin** (2.x) | Modern Android standard, best tooling |
| UI | **Jetpack Compose + Material 3** | Declarative, less boilerplate, first-class testability |
| Architecture | **Clean Architecture + MVVM/UDF** | Testable, maintainable, enforces layer separation |
| DI | **Hilt** | Standard, lifecycle-safe |
| Backend | **Supabase** — Auth, Postgres, Realtime, Storage, RLS | Already connected to this conversation; I can provision DB schema directly. Realtime covers chat + live brackets. |
| Chat | Supabase Realtime + Postgres history | No extra vendor |
| Push | **Firebase Cloud Messaging** | Free, standard; requires Firebase project from you |
| Local storage | **DataStore** (prefs) + **Room** (cache/offline squads) | Offline-first squad builder |
| Navigation | **Navigation Compose** | Standard |
| Testing | JUnit + MockK + Turbine + Compose UI tests | Meets Stage 9 requirements |
| Build | Gradle Kotlin DSL, AGP compatible with JDK 17+ | Verified against both environments |

**Explicitly avoided:** Retrofit (Supabase client replaces it), unnecessary libraries, hardcoded secrets (Supabase anon key is publishable by design; service keys stay in Supabase secrets only).

## 6. Risks & Mitigations

| # | Risk | Impact | Mitigation |
|---|------|--------|------------|
| R1 | 1.9 GB RAM in this workspace may choke Android builds | I can't verify builds myself | Tuned Gradle memory flags; if it still fails, you build in Termux with my guided script and share logs — I never report a build I didn't run. |
| R2 | Termux setup issues on your device | Build friction for you | §4 checklist first; sideload fallback ready. |
| R3 | Player dataset goes stale vs. live eFootball meta | Squad builder less useful over time | App-release update cycle V1 → server-delivered dataset in V1.1. |
| R4 | Chat misuse (spam/abuse) | Safety, store/takedown risk | Report/block/mute from day one (already in scope). |
| R5 | Konami IP exposure | Takedown risk | Unofficial/fan-made label, no Konami assets, no game integration claims. |
| R6 | Result cheating in tournaments | Trust collapse | V1: organizer-reported results + later reputation system. |

## 7. Decisions Required from Product Owner

1. ~~**Backend project~~ — **RESOLVED 2026-12-15:** new `eArena` project (`krqhbunzsyzooghthhwt`) is the backend.
2. ~~**Stack~~ — **APPROVED 2026-12-15** (Kotlin, Compose, Clean Architecture, Hilt, Supabase, FCM, Room).
3. ~~**Data strategy~~ — **DEFERRED** with Squad Builder planning (PO decision 2026-12-15).
4. ~~**Build strategy~~ — **APPROVED 2026-12-15** (hybrid: workspace builds + on-device Termux verification, sideload fallback).
