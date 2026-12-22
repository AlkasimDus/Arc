# Phase 6 — Voice messages (**PO-OPTIMAL — run only if Phase 1 approved voice**)

**Goal:** Record → upload → play voice notes in a thread, with SEFBubble-grade draft
handling. If Phase 1 cut voice, delete this file and remove row 6 from the README index.

## Inputs
Phase 1 voice decision + storage design; Phase 2 storage bucket/policies; docs/04 §E
component specs (recorder sheet, waveform, scrubber).

## Scope
1. **Storage:** bucket `chat-voice` (private) with member-read policies from Phase 2;
   object key convention `conversationId/messageId.m4a` (or ogg); size cap (e.g. ≤1 MB /
   ≤60 s) enforced client-side + documented server limit.
2. **Recording:** `AudioRecord`-based capture with permission flow (mic), max-duration
   auto-stop, amplitude sampling for the waveform, **draft persistence** (SEFBubble
   parity): draft kept per-conversation, survives process death (DataStore/file), discard
   action, and "recording in progress" system behavior (no capture of other audio).
3. **Upload/send:** upload to storage → insert message row with `audio_url`, duration,
   waveform peaks (if captured) — optimistic bubble with upload progress; failure →
   retry with draft intact.
4. **Playback:** inline player in bubble (play/pause, seek scrubber, duration), one
   concurrent playback (pause others), position restore on scroll, no autoplay on open.
   Headphones/Bluetooth routing sane; release resources on leave-screen.
5. **Drafts in UI:** mic button state machine (idle → recording → draft preview → send);
   discard confirm per docs/04 rules.

## Tests
- VM: recording state machine, draft save/restore/discard, upload progress + failure
  retry, playback controller (single-active, pause-on-dispose) with fake media layer.
- Content: recorder sheet states, draft preview row, audio bubble states.
- Manual in report: real device record→send→play, background during upload, permission
  denial path.

## Gate
Recipe green (≥ baseline), APK, commit + report. **STOP for PO review.**
