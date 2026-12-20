# Phase 10 — Optimization, accessibility & release readiness

**Goal:** Chat is fast, accessible, and shippable — closing the track and feeding
Stage 10.

## Inputs
QA report (`qa-9.md`), docs/04 §5 accessibility baseline, docs/06 risks, existing
benchmarks (two-phase build timings, APK size ~20.7 MB).

## Scope
1. **Performance:**
   - Inbox/thread query plans: confirm indexes used (`EXPLAIN` via connector), N+1
     eliminated (profiles fetched in one query), pagination windowing bounded (no
     full-history loads — LazyColumn/`LazyColumn` keying correct).
   - Realtime: subscription churn measured (open/close thread repeatedly → no leaked
     channels), event merge CPU on large threads acceptable.
   - Startup: chat adds no measurable app-start cost (Hilt graph eager-init audit).
2. **Memory:** audio resources (Phase 6) released; bitmap/none in V1 chat; leak check
   on thread open/close cycles (report manual leak-canary-style observation or
   profiler notes if available).
3. **UI polish:** motion per docs/04 §4.6 (send micro-animation, respects system
   "remove animations"), empty/error illustrations consistent with app, dark theme
   correctness if toggled (tokens only — no hardcoded colors).
4. **Accessibility:** TalkBack on all controls (send, mic, retry, menu items), bubble
   content announced sensibly (sender + time + body), contrast ≥4.5:1 (bubble pairs are
   docs/05-verified), font-scale200% without clipping, ≥48 dp targets (input bar,
   conversation rows).
5. **Release readiness:** proguard/R8 pass for chat classes (build `release` compile
   check if configured), version notes, `google-services`/FCM key hygiene, final APK
   badging + md5 recorded, update docs/04 statuses (SCR-16/17 → implemented), README
   index all ☑, queue state documented (what remains: admin/Supabase wiring,9d
   instrumented per original Stage 10 plan — note overlap with this track's QA).
6. **Handback:** `docs/chat-build/` final index + `docs/09-chat-architecture.md`
   "as-built" amendments (any deviations recorded, not silently absorbed).

## Gate
- Perf/a11y checklist executed with recorded results; full suite green (≥ baseline);
  release build compiles; APK + docs committed; final report.
- **Track complete** — PO decides what enters the global Stage 10 queue next
  (D1 Termux, admin wiring, instrumented tests).
