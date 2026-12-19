# Phase 3 — Chat UI/UX design (spec + component tests, minimal code)

**Goal:** Approved, testable UI spec for every chat screen — specs first, screens later.

## Inputs
docs/04 §E (SCR-16 Inbox, SCR-17 Thread), docs/05 (message bubble, input, colors),
`docs/09-chat-architecture.md` scope, SEFBubble checklist (voice UI only if voice in scope).

## Deliverables
1. **Extend docs/04 §E rows SCR-16/17** (edit the existing table rows + add rows for any
   new screens: conversation empty-state, voice recorder sheet, message long-press menu,
   block/confirm dialogs) with structure + states — same rigor as the SCR-09/10/11 rewrite.
2. **Component inventory** added to docs/05 if anything is missing: conversation row
   (avatar, name, preview, time, unread pill), message bubble group (day dividers, tail
   direction, status glyph), input bar (send/attach/mic states), voice waveform/scrubber,
   typing indicator (only if in scope), lock-screen notification copy rules.
3. **Compose component tests written against pure stateless composables** (the
   `XxxContent(state, onIntent…)` pattern used by detail/bracket): render fixtures for
   inbox (empty/loading/error/loaded/unread), thread (day groups, outgoing/incoming,
   failed-send retry, pagination spinner), dialogs (block, delete message, discard draft).
   Tests may be written here and made green by minimal composable shells — but full
   wiring is Phase 4/5.

## Rules
- Every visual follows docs/05 tokens (navy-700 outgoing / navy-800 incoming bubbles,
  orange accents for unread/action) — no hardcoded colors.
- Every screen has the four states: loading, content, empty, error (docs/04 principle 4).
- Strings live in `strings.xml` under `chat_*`; validate XML after edits.
- Accessibility baseline from docs/04 §5: TalkBack labels, ≥48 dp targets, contrast.

## Out of scope
Sending/receiving logic, repositories, realtime, FCM.

## Gate
- docs/04 + docs/05 edits committed; component tests included in the suite; full recipe
  green at **≥ baseline (142/142, new tests only add)**; APK builds; commit + report.
  **STOP for PO design approval.**
