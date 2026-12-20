# Stage 6 — Technical Architecture

**App:** Arc (eFootball Companion App)
**Version:** Draft 0.1 — for Product Owner approval · **Ratified 2026-12-17** (compileSdk 37.2 build stack — every version build-proven)
**Date:** 2026-12-16
**Approved inputs:** PRD (03), UI/UX spec (04), design system (05), feasibility stack (02 §5)

---

## 1. Architecture Style

**Clean Architecture (3 layers) + MVVM/Unidirectional Data Flow**, single Gradle module, package-by-feature.

```
┌────────────────────────────────────────────────────────────┐
│ PRESENTATION   Compose screens · ViewModels · UiState · Nav │
│      ▼ observes StateFlow<UiState>, sends intents           │
├────────────────────────────────────────────────────────────┤
│ DOMAIN         Use cases · business models · repo interfaces│
│      ▼ pure Kotlin — no Android/Supabase imports             │
├────────────────────────────────────────────────────────────┤
│ DATA           Repository impls · Supabase SDK · Room ·      │
│                DataStore · mappers · error mapping           │
└────────────────────────────────────────────────────────────┘
```

**Data flow (unidirectional):** UI event → ViewModel → Use case (if logic exists) → Repository → (Supabase / Room / DataStore) → Flow back up → UiState re-emitted → recomposition.

### Key decisions & rationale

| # | Decision | Why |
|---|----------|-----|
| A1 | **Single `:app` module, package-by-feature** | Multi-module multiplies Gradle memory/time — critical constraint is 1.9 GB RAM here + Termux builds. One module builds fastest and simplest; feature packages keep boundaries visible. *Migration path:* split `:core` and features into modules post-V1 if the team/codebase grows (documented, not premature). |
| A2 | **Domain layer kept light** | Use case class **only** when logic is non-trivial or reusable (bracket generation, result reconciliation, input validation rules). Pass-through reads go ViewModel → Repository directly. Avoids ceremony while preserving testability where it matters. |
| A3 | **MVVM + UDF: one ViewModel per screen**, `UiState` data class + one-off events via `SharedFlow` | Predictable state, lifecycle-safe, first-class testability (assert state transitions without Compose). |
| A4 | **supabase-kt as the only backend SDK** | Replaces Retrofit/OkHttp/Gson/Ktor entirely — auth, queries, realtime, storage in one dependency tree. Less surface area = fewer bugs, smaller APK. |
| A5 | **Room for read-caching + pending writes** | Offline/graceful weak-network per PRD NFR: list screens render from cache instantly, network refreshes in background; failed sends retry from queue. |
| A6 | **Hilt for DI** | Compile-time graph, ViewModel/WorkManager integration, standard. |
| A7 | **Kotlin Coroutines + Flow everywhere** | Structured concurrency; realtime subscriptions and DB streams as Flows. |
| A8 | **Version policy: latest stable, pinned in `gradle.properties` / version catalog** | Exact versions verified at scaffold — no version guessing. **Ratified 2026-12-17 (all build-proven):** minSdk **24** · targetSdk **36** · **compileSdk 37.2** via the AGP9 DSL `compileSdk = release(37) { minorApiLevel = 2 }` (APK badging: `compileSdkVersion='37'`) · Gradle **9.9.4** · AGP **9.5.3** (AGP9 floor: Gradle ≥ 9.6, JDK ≥ 17, max API 37) · Kotlin **2.4.21** through AGP's built-in Kotlin (top-level `kotlin {}`, **KSP 2.3.15** — kapt never) · JDK **21** toolchain on this workspace (Termux path documented in `ENV-SETUP.md`). |

## 2. Project Structure

```
Arc/
├── settings.gradle.kts · build.gradle.kts · gradle/libs.versions.toml
└── app/
    ├── src/main/java/com/earena/app/
    │   ├── EArenaApp.kt              # @HiltAndroidApp
    │   ├── MainActivity.kt           # single activity, Compose host
    │   ├── navigation/               # NavHost, routes (type-safe), deep links
    │   ├── feature/
    │   │   ├── auth/                 # SCR-03..06  (ui/ domain/ data/)
    │   │   ├── home/                 # SCR-07
    │   │   ├── tournaments/          # SCR-08..11  (+ domain/bracket/)
    │   │   ├── friendlies/           # SCR-12..15
    │   │   ├── chat/                 # SCR-16..17
    │   │   ├── profile/              # SCR-06, 18, 19
    │   │   ├── notifications/        # SCR-20
    │   │   └── settings/             # SCR-21
    │   ├── core/
    │   │   ├── designsystem/         # theme, colors, type, components (Stage 5)
    │   │   ├── data/                 # supabase client, Room db, DataStore, repos
    │   │   ├── domain/               # shared models, repo interfaces, AppError
    │   │   ├── common/               # Result wrappers, dispatchers, validators
    │   │   └── notification/         # FCM service, payload mapping
    │   └── res/                      # values (strings/colors), drawable, mipmap
    └── src/test/ · src/androidTest/  # unit + instrumented tests
```

**Package rule:** inside each feature — `ui/` (screens, ViewModels, UiState), `domain/` (use cases), `data/` (repository impl, mappers). Dependencies point inward only: `ui → domain ← data`.

## 3. Navigation Architecture

- **Single `NavHost`**, type-safe routes (`kotlinx.serialization`): `object Routes { data class TournamentDetail(val id: String) ... }`.
- Bottom bar visible only on the 5 top-level destinations; hidden on full-screen forms, threads, bracket view (system back = up navigation).
- Auth gate: `startDestination` decided by session state (Splash resolves → Home/Login/Onboarding).
- Deep links: notification taps → `earena://tournament/{id}` etc., handled centrally in `MainActivity`.

## 4. State Management Pattern

```kotlin
// Every screen follows this exact shape:
data class TournamentListUiState(
    val isLoading: Boolean = true,
    val tournaments: List<TournamentCard> = emptyList(),
    val activeFilter: Filter = Filter.OPEN,
    val error: AppError? = null,
)

sealed interface ScreenEvent {            // one-off effects
    data class ShowMessage(val text: String) : ScreenEvent
    data class Navigate(val route: Route) : ScreenEvent
}

@HiltViewModel class TournamentListViewModel(...) : ViewModel() {
    val uiState: StateFlow<TournamentListUiState> = ...
    val events: SharedFlow<ScreenEvent> = ...
    fun onIntent(intent: Intent) { ... }  // single entry point
}
```

- Loading/empty/error **baked into UiState** (PRD §5 "state honesty" enforced by type).
- All flows collected with `repeatOnLifecycle(STARTED)`.

## 5. Backend Integration Design (Supabase `eArena`)

| Concern | Design |
|---------|--------|
| **Auth** | Supabase Auth email+password (PRD default). SDK persists session; `SessionManager` exposes `authState: Flow<AuthState>` driving nav gate. |
| **Queries** | `postgrest-kt` typed reads; every query scoped by RLS (Stage 7 defines policies). |
| **Realtime** | Chat: `postgres_changes` channel per conversation (INSERT on `messages`). Bracket: channel per tournament (INSERT/UPDATE on `matches`). Emitted as Flows → ViewModels. |
| **Storage** | Avatars in `avatars` bucket, path `{user_id}/`, public read, owner-only write. |
| **Offline** | Room mirrors: `cached_tournaments`, `cached_conversations`, `cached_profile`. Pattern: emit cache immediately → refresh from network → update cache. |
| **Push** | FCM token → `push_tokens` table. Server-side: DB webhook → Edge Function → FCM (tournament events, new messages). Client `FirebaseMessagingService` → in-app notification store (FR-X-02 fallback works without push). |
| **Secrets** | Only the **publishable anon key** ships in the APK (safe by design, protected by RLS). Service-role keys exist only in Supabase secrets — never in the app or repo. |

## 6. Domain Logic Centerpiece — Bracket Engine

The only non-trivial pure logic in V1 (FR-TO-03/04) — deliberately **pure Kotlin, zero dependencies**:

```
domain/bracket/
├── BracketGenerator.kt    # participants → round structure, byes for non-power-of-2
├── BracketModels.kt       # Match, Round, Slot (sealed)
└── BracketReducer.kt      # (state, matchResult) → next state; validates legality
```

- Generator seeds by join order (approved default), handles 2–64 players incl. byes.
- Reducer is the **single authority**: rejects double-reporting, results for unpaired matches, post-tournament edits — mirrors the same rules enforced by RLS/database (defense in depth; identical rules tested on both sides).
- 100% JVM-unit-testable (Stage 9 priority target).

## 7. Error Handling Strategy

```
Supabase/IO exception → repository maps to AppError (sealed)
    NetworkUnavailable · Timeout · Unauthorized · Forbidden · NotFound ·
    Conflict(validation) · RateLimited · Server(code) · Unknown(cause)
→ ViewModel converts to UiState.error / ScreenEvent.ShowMessage
→ design-system ErrorState composable renders consistently
```

- No swallowed exceptions; every repository call returns `Flow`/`Result` carrying `AppError`.
- Global coroutine exception handler logs to local file (V1 crash log; no third-party crash SDK yet — privacy-friendly, revisit post-V1).
- Retries: exponential backoff (1s → 30s, jitter) for transient network errors on critical writes (message send, result report).

## 8. Security Architecture

| Control | Implementation |
|---------|----------------|
| Authentication | Supabase Auth; tokens managed by SDK; session expiry handled by nav gate |
| Authorization | **RLS on every table** (Stage 7) — client-side checks are UX only, never security |
| Data in transit | HTTPS/WSS only (enforced by Supabase endpoints) |
| Secrets | No credentials in code/repo (master-instruction rule); CI/local config uses BuildConfig fields; `.gitignore` covers `google-services.json`? — **no**: that file is publishable by Google's design, but DB passwords/service keys never enter the repo |
| Input validation | Client (forms) + server (CHECK constraints, RLS, Edge Function validation for tournament ops) |
| Injection | No raw SQL from app; parameterized queries via postgrest-kt |
| Screenshot/leak | Chat may show sensitive content — V1: normal flags; `FLAG_SECURE` evaluation post-V1 |
| Abuse | Rate limiting via Edge Functions on message insert (V1.1 if abused; V1 relies on client throttle + report/block) |

## 9. Testing Architecture (detail → Stage 9)

| Layer | Tool | Target |
|-------|------|--------|
| Domain (bracket, validators) | JUnit5 + kotlinx-coroutines-test | **Branch-cover critical paths** — pure logic |
| ViewModels | JUnit5 + MockK + Turbine | State transitions, event emission, error paths |
| Repositories | Fake Supabase/Room fixtures | Mapping, cache-vs-network precedence |
| UI | Compose UI test + Robolectric where cheaper | Navigation flows, form validation, key user journeys |
| Backend | SQL tests via `execute_query` (RLS policy tests) | User A cannot read/write User B data |

**Gate:** every feature ships with its tests in the same task (PRD §6.1) — no "test later".

## 10. Build & Environments

- **Gradle Kotlin DSL + version catalog**; one `:app` module; configuration cache on; memory flags tuned for 1.9 GB (`-Xmx` capped for Gradle + Kotlin daemons).
- **Pinned build stack — ratified 2026-12-17, every version proven by green builds + shipped APKs in this workspace:** Gradle **9.9.4** · AGP **9.5.3** · Kotlin **2.4.21** (AGP built-in, `kotlin {}` top-level block) · **KSP 2.3.15** (no kapt) · **compileSdk = release(37) { minorApiLevel = 2 }** ("compileSdk 37.2") · minSdk 24 / targetSdk 36 · JDK 21 (AGP9 requires ≥ 17). CLI must never pass `-Dorg.gradle.jvmargs` (it overrides the tuned `gradle.properties` and OOMs the daemon — see `ENV-SETUP.md`).
- **Two build environments** (approved hybrid strategy): this workspace (CI-style build/test, APK assembly) ↔ your Termux (on-device verification) ↔ sideload fallback.
- **Build types:** `debug` (direct Supabase), `release` (minified via R8, signed with keystore you generate and keep — never committed).
- **No hardcoded environment switching** — single backend (`eArena`); flavor machinery deferred until a real second environment exists.

## 11. What Is Explicitly NOT Built (V1)

Multi-module split · offline-first chat writes · ELO/ratings · round-robin formats · group chat · image messages · deep-link shortening · custom fonts · Wear/TV targets · dynamic delivery · analytics SDK (privacy: none until PO approves one).

## 12. Risks Introduced by This Architecture

| Risk | Mitigation |
|------|------------|
| Single module grows messy | Package-by-feature + lint rule: no cross-feature imports except via `core/`; revisit split at V1.1 |
| Realtime reconnection gaps on mobile networks | supabase-kt auto-rejoin + refetch-on-resume pattern in ViewModels |
| Room/Supabase data divergence | Cache is read-model only for V1; writes always go to Supabase first |
| Hilt build time on low-RAM | KAPT avoided (KSP only); incremental compile verified at Stage 8 |
