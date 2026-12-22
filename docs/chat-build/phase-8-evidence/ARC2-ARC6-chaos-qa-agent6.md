# ARC-2 / ARC-6 — offline/race QA evidence (Agent 6)

Branch: `arena/4e5e1f03-first-repo` · Status: unit-level verification, **no live
multi-device or production-DB tests** (not authorized/performed).

## ARC-6 — simultaneous multi-account sends (`ChatThreadChaosQaTest`)

- Shared in-memory backend with gated inserts: three accounts (a/b/c) send
  concurrently; in-flight overlap asserted server-side (`entered == 3`).
- 10 text inserts all recorded, zero duplicate ids in the insert log.
- Realtime echo storm (every c-ab row delivered twice, reversed) merges to the
  canonical `createdAt` order with no duplicates on both thread views.
- Out-of-order duplicate echo variant yields `[m1, m2, m3]`.
- Read receipts: third-party `PeerRead` does not flip own ticks; peer receipt
  flips SENT → READ; `markRead` invoked for own account only.

## ARC-2 — offline queue + reconnect flush (`ChatThreadChaosQaTest`)

- Link down (`online=false`, sync OFFLINE): three sends stay as failed bubbles
  with the same client uuids; nothing reaches the backend.
- Connection returns LIVE → `retryFailedAfterReconnect` sweep flushes the
  queue **in original order** with identical ids; bubbles clear `isFailed`.
- Post-flush server echoes do not duplicate retried rows.
- Voice coverage: see below; existing `ChatThreadViewModelVoiceTest` covers
  offline-fail → manual retry for voice at the VM level (retryable gating).

## Voice races (`VoiceChaosQaTest`)

- Three accounts uploading voice simultaneously: all `Uploaded`, three uploads,
  one insert per message id.
- Same voice key from three concurrent callers: exactly one `Uploaded`, two
  `InFlight`, one upload, one insert (single-flight dedup).
- Offline upload failure: exception propagates, nothing inserted/uploaded;
  reconnect retry uploads once and inserts once; duplicate retry after success
  reuses the object by content (`Reused`) with no re-upload.

## Verification correction (2026-12-22, Agent 7 follow-up)

The CI run originally cited for this work (Arc App Build Gate 51065367082,
"275/275 @ b717f0e") always checks out pinned commit `6df1452f...` — it never
tested this branch. Branch-head verification was completed later via the
Phase 6 head gate run 51079477850 @ `ee286c00a91e27109abf0af031c5fe020c17de2b`:
files=65 total=434 passed=434 failed=0, including these ARC-2/ARC-6 tests
(adapted to the merged-master ViewModel APIs after syncing this branch with
origin/master). The unit-level scope and limitations below are unchanged.

## Limitations

Unit tests over fakes; no real devices, network fault injection, or live
WebSocket runs. Physical-device / Slow-3G device-lab coverage remains open.
