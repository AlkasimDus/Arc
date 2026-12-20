# Phase 0 — Project inspection & technical audit (NO CODE)

**Goal:** Give the next phases a verified factual base. Read, inspect, ask — write no app code.

## Inputs
- This pack's `README.md` (app facts, build recipe).
- Arc workspace: `docs/01…08`, `app/src/main/java/com/arc/app/**`, `app/build.gradle.kts`,
  `gradle/libs.versions.toml`, `ENV-SETUP.md`.
- **SEFBubble reference:** if the PO provides a path/repo/export, inspect it; if not,
  audit from the SEFBubble capability checklist in the README and list what evidence is
  missing (the PO may paste key files later).

## Tasks
1. **Arc architecture audit (read-only):**
   - Map current navigation (5 tabs, increment routes), DI graph, Supabase client setup
     (`core/data/SupabaseModule.kt`), error-handling (`AppResult`/`AppError`), theme tokens.
   - Inventory anything chat-adjacent: `feature/chat/ChatScreen.kt`, PRD FR-CH-01..06,
     docs/04 SCR-16/17, docs/05 bubble/input specs, existing Realtime/Storage Gradle deps.
   - Confirm what is MISSING: firebase/FCM deps, conversation route, chat tables/migrations.
2. **SEFBubble audit (as available):** for each capability in the checklist, record:
   approach (table/RPC/RLS/channel), table names, message states, notification payload
   shape, dedup key, privacy handling. Produce a **capability → recommended Arc approach**
   table. Explicitly note anything SEFBubble does that the checklist does not mention.
3. **Environment audit:** confirm Supabase connector tools work (one read-only
   `get_auth_config` call is enough), confirm the build recipe runs green at the current
   baseline (**142/142**) — a full Phase A + B run is part of this audit.
4. **PO CHECKPOINT — ask, do not assume:**
   a. Is **voice messaging in V1**? (Phase 6 is optional accordingly.)
   b. Where is the **SEFBubble source** (path/paste/export)?
   c. **FCM project:** does a Firebase project + `google-services.json` exist yet?
      (Phase 7 cannot start without it.)
   d. Notification privacy default: content hidden on lock screen, or shown? (SEFBubble
      had a private option — is a user setting required in V1?)
   e. **Read receipts / typing indicators** in V1? (PRD does not mention them; SEFBubble
      roadmap hints message status — scope must be explicit.)

## Deliverables
- `docs/chat-build/audit-0.md`: the four audits + the capability table + open questions
  with the PO's answers recorded verbatim.

## Out of scope
Any code, schema, or doc edits outside `docs/chat-build/`.

## Gate
- `audit-0.md` complete; all five PO checkpoints answered; baseline build still green
  (142/142); commit `docs/chat-build/` (audit + this pack if not yet committed); report
  in the README format. **STOP — wait for PO approval of Phase 1 entry.**
