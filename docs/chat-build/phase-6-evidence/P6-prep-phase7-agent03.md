# Phase 7 Pre-flight — Push Notifications / FCM (Agent 03)

**Status:** READ-ONLY prerequisite and design-prep audit; no Phase 7 implementation performed.  
**Repository evidence scope:** checked this checkout; claims below are not live Firebase/Supabase verification.

## A. Firebase and owner checklist

### FACT

- `google-services.json` is **ABSENT from this repository checkout**: a repository-wide `find . -name google-services.json` returned no path. Phase 7 explicitly requires the file under `app/` and says stop if the prerequisite is missing (`docs/chat-build/phase-7.md` lines 6–15).
- Existing docs conflict on project/config readiness: Phase 0 recorded PO answer “YES — ready” (`docs/chat-build/audit-0.md:133-140`), whereas the current repository contains no JSON. The prior answer does not prove a config file is now present in this checkout.
- `push_tokens` is documented as an existing table from migrations 001–004 (`docs/chat-build/audit-0.md:61-68`; `docs/11-chat-db-verification.md:21-31,45-56`). Phase 7 calls for token upsert on login and delete on logout, but phrases device-token table usage conditionally on Phase 1 design (`docs/chat-build/phase-7.md:14-16`). The audit-0 statement “No device-token table” (`:68`) conflicts with the later `push_tokens` existence evidence. No live query was run for this pre-flight.

### OWNER checklist / TODO (resolve before Phase 7 starts)

1. **Firebase project:** confirm which Firebase project is approved/ready and provide its Android app configuration. The Phase 0 answer says ready, but the file is absent here (`audit-0.md:133-140`; `phase-7.md:6-8`). Do not fabricate or generate configuration.
2. **`google-services.json` placement:** provide the approved file for `app/google-services.json` (`phase-7.md:11-15`).
3. **Commit versus ignore:** obtain and record the PO's explicit decision whether this file may be committed or must be git-ignored; Phase 7 says default commit is acceptable for debug builds, but PO decides (`phase-7.md:12-14`).
4. **Token-table reconciliation:** confirm the actual Phase 1 token-table design and current live state, specifically whether `push_tokens` is the intended device-token table and whether its RLS supports self-owned upsert/delete. Existing docs disagree as noted above. Do not create a table in pre-flight.
5. **Quiet-hours behavior:** Phase 7 requires quiet-hours handling “per Phase 1” (`phase-7.md:19-20`), but no quiet-hours rule was located in `docs/09-chat-architecture.md` §7 or Phase 1 design materials in this repository. OWNER must supply/approve the rule or explicitly state none is in V1. No policy/timezone/window assumed here.

## B. Notification surfaces and requirements

- **SCR-17 / thread:** message thread and route surface are specified in `docs/04-ui-ux-spec.md:87`; Phase 4 registers `chat/{conversationId}` in `ArcAppShell` and explicitly identifies the notification deep-link target (`docs/chat-build/phase-4.md:9-12`).
- **SCR-20 / notification list:** in-app events include new messages, grouped by day, tap deep-links to source screen (`docs/04-ui-ux-spec.md:99`). Architecture makes the product choice that chat creates push only and no `notifications` row (`docs/09-chat-architecture.md:45-47`); do not conflate the generic in-app SCR-20 design with a new chat notification-row write.
- **Dedupe:** architecture specifies message UUID as dedup key and idempotency guard on redelivery (`docs/09-chat-architecture.md:125-127`). Phase 7 requires one notification per message id (`docs/chat-build/phase-7.md:17-20`).
- **Sender suppression:** never push to `sender_id` (`docs/09-chat-architecture.md:135-137`; `docs/chat-build/phase-7.md:24-27`).
- **Foreground suppression:** suppress if the relevant thread is foreground-open/visible (`docs/09-chat-architecture.md:135-137`; Phase 7 calls out thread foreground-visible, `phase-7.md:24-27`).
- **Tap routing:** payload includes conversation id; tap routes to `chat/{conversation_id}` through the app navigation, including cold start, and membership must be validated before render (`docs/09-chat-architecture.md:128,133-134`; `docs/chat-build/phase-7.md:24-26`).
- **Lock-screen privacy:** user setting, default hidden, from the recorded PO answer (`docs/chat-build/audit-0.md:139-140`). When private, architecture says sender display name only; when not private, preview text (`docs/09-chat-architecture.md:128-132`). Phase 7 requires private mode sender-only or nothing and in-app expanded preview (`phase-7.md:21-23`). No alternative behavior is selected here.
- **Unread truth:** unread counts remain server-derived; notifications are not source of truth (`docs/09-chat-architecture.md:135-137`; `docs/chat-build/phase-7.md:26-27`).
- **Channels:** one `messages` channel; no duplicate channels (`docs/09-chat-architecture.md:138`; Phase 7 lines 21-23).

## C. Server-side send mechanism — decision left open

Phase 7 requires choosing exactly ONE, documenting it, and adding dedup plus quiet-hours/privacy handling (`docs/chat-build/phase-7.md:17-20`). The listed candidates are:

1. Database webhook triggered on message insert.
2. Edge Function triggered on message insert.
3. Supabase-native approach, **if available**.

No option is selected in this pre-flight. Architecture currently describes an Edge Function on `messages` INSERT, message UUID dedup, and redelivery idempotency (`docs/09-chat-architecture.md:125-127`); this is recorded as existing design text, not a decision by this agent. Phase 1 quiet-hours requirements were not found; see OWNER checklist.

## D. Phase 7 manual test-matrix skeleton

Gate requires a report with a manual matrix (`docs/chat-build/phase-7.md:31-40`). **Results intentionally blank; these are not executed.**

| Case | Setup/action to execute later | Expected result from source requirement | Actual result / evidence (leave blank until Phase 7) |
|---|---|---|---|
| Background receive | Deliver a new message while app is backgrounded | Recipient gets one notification (`phase-7.md:35-37`) | |
| Cold-start route | Tap notification with app process stopped | Opens `chat/{conversationId}` through `ArcAppShell`; membership validated (`phase-7.md:24-26`; `docs/09-chat-architecture.md:133-134`) | |
| Warm route | Tap notification while app remains running | Correct thread opens (`phase-7.md:35-36`) | |
| Foreground suppression | Receive message while that thread is visible | No push/notification for foreground-visible thread (`phase-7.md:24-27`) | |
| Sender suppression | Send a message as the sender | Sender receives no push (`phase-7.md:24-27`) | |
| Lock-screen private | Set private mode, receive message with device locked | Sender-only or no content; no preview text (`phase-7.md:21-23`; `docs/09-chat-architecture.md:128-132`) | |
| Lock-screen content enabled | Disable private mode and receive while locked | Preview may show message content as approved (`docs/09-chat-architecture.md:128-132`) | |
| Duplicate delivery | Redeliver same message event / exercise server retry | Exactly one push for message UUID (`docs/09-chat-architecture.md:125-127`; `phase-7.md:19-20`) | |
| Rapid messages | Send several distinct messages rapidly | No duplicate notification per message id (`phase-7.md:35-37`) | |
| Quiet hours | Execute once OWNER has specified policy/timezone/window | Complies with approved rule; currently blocked on missing rule | |
| Unknown conversation / malformed payload | Unit/service test valid, missing, unknown conversation fields | Parser handles valid/missing/unknown cases safely (`phase-7.md:31-33`) | |

## Limitations and verdict

No Firebase console/API access, config, live database query, device run, implementation, or notification send was performed. Phase 7 has an **OWNER/BLOCKED input**: repository config is absent despite the older “ready” answer, token-table notes conflict, and quiet-hours policy is missing. This is a pre-flight artifact only; no send mechanism chosen and no Phase 7 work started.
