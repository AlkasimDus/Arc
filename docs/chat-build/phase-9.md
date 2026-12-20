# Phase 9 — Testing & quality assurance (chat-wide)

**Goal:** Evidence that chat survives real conditions — a QA report with results, not
checklist ticks.

## Inputs
Phases 4–8 complete; docs/08 test-evidence style; test identities `alice_dev`/`bob_dev`
(docs/08) + PO accounts.

## Scope
1. **Multi-account suite (two devices or device + emulator):** A↔B messaging, inbox
   unread accuracy after open (FR-CH-03), block mid-conversation, report flow, delete
   (if in scope), conversation created-on-first-message uniqueness (two rapid first
   messages → one conversation).
2. **Concurrency:** rapid alternating sends A→B, messages crossing in flight, ordering
   holds on both sides; duplicate-event injection (if test hook exists).
3. **Offline / degraded network:** offline send → queued/failed state, no data loss on
   reconnect; app killed mid-send; history loads after fresh login (FR-CH-02);
   airplane-mode resubscribe (Phase 5 recovery).
4. **Slow network:**3G-throttled send + FCM delay; optimistic UI never lies (failed
   state appears within bounded time).
5. **Notification matrix (from Phase 7) re-run end-to-end** with final builds — dedup,
   privacy, routing, badge sync.
6. **Lifecycle/rotation:** process death with draft (voice, Phase 6) restores; rotation
   and back-navigation don't leak subscriptions or audio focus.
7. **Regression:** full existing suite stays green (all features, not just chat).
8. **Edge cases:** empty conversation states, very long messages at the1000-char cap,
   unicode/emoji/RTL text, user deleted while conversation open, expired session (reauth)
   mid-thread.

## Deliverables
- `docs/chat-build/qa-9.md`: environment matrix (devices, accounts, network profiles),
  every case with PASS/FAIL + evidence (log excerpts, screenshots by the PO),
  defect list with fixes and the regression test added for each fix.

## Gate
Zero open Critical/High defects; recipe green (≥ baseline); APK; commit + report.
**STOP for PO sign-off.**
