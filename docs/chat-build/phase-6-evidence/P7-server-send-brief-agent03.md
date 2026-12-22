# Phase 7 Server-Side Send — ONE-of Decision Brief (Agent 03)

**Status:** Read-only decision brief for owner approval. No mechanism selected or implemented.
**Publication source reviewed first:** `arena/7c78580b-first-repo` at `27adba6ccbc8cf6cf324ab4d4ba402312ec778b1`, `docs/chat-build/phase-7-plan.md` T1 (§3, lines 27–33), plus `phase-7.md` (§Scope 2, lines 17–20).
**Evidence organization:** four categories below: (1) source-grounded facts, (2) connector capability inventory, (3) design/failure analysis, (4) owner recommendation and decision checklist.

## 1. Source-grounded facts

- **FACT — One-of requirement:** Phase 7 requires choosing one server-side option from database webhook, Edge Function triggered on message insert, or Supabase-native if available; the choice must be documented, with dedup and quiet-hours/privacy handling (`docs/chat-build/phase-7.md:17-20`). T1 also explicitly requests a recommendation table for owner approval, not implementation (`docs/chat-build/phase-7-plan.md:27-33`).
- **FACT — Existing written architecture:** `docs/09-chat-architecture.md:125-127` specifies an Edge Function on `messages` INSERT, message UUID as dedup key, one push per message, and redelivery guarded by function idempotency key. This is existing architecture text, not an Agent 03 decision.
- **FACT — Existing database plan:** `docs/07-database.md:115` describes `push_tokens` and says new-message pushes are sent by an Edge Function on `messages` insert, without a `notifications` row. `docs/07-database.md:176-180` names `send-push`, triggered by a DB webhook on `notifications` INSERT plus `messages` INSERT, mapping to FCM HTTP v1 with a Firebase service-account secret in Supabase secrets; absent secret is specified to no-op silently. This differs in trigger wording from docs/09 and needs owner/architecture reconciliation before implementation.
- **FACT — Privacy and delivery constraints:** payload body is preview text only when `profiles.notifications_private=false`; otherwise sender display name, with default-hidden privacy (`docs/09-chat-architecture.md:128-132`). Never push to sender; suppress when the relevant conversation is foreground-visible; unread count remains server-derived (`docs/09-chat-architecture.md:135-137`). Phase 7 requires the same one-message-id dedup and quiet-hours/privacy handling (`docs/chat-build/phase-7.md:19-27`).
- **FACT — Quiet hours:** the publication-branch Phase 7 prep plan states owner decided **no quiet-hours rule in V1; notifications always send** (`docs/chat-build/phase-7-plan.md:15-16`). Phase 7's generic “per Phase 1” phrase (`phase-7.md:19-20`) should be read alongside this more specific recorded decision, pending owner confirmation if superseded.
- **FACT — Failure pattern / scope distinction:** Phase 6 R1 identifies an upload-then-message-insert orphan risk and proposes same-key retry; optional cleanup needs owner approval (`docs/chat-build/phase-6-plan.md:67-70`). This is a voice-storage risk, not evidence about FCM transport retries. FCM delivery/retry behavior is not specified by these cited sources and must be verified during implementation design.

## 2. Connector capability inventory (observed listing; no calls executed)

**FACT — Supabase tools exposed to this session:** `list_projects`, `create_edge_function`, `create_secrets`, `execute_query`, and other project/DB administration tools were present in the connector tool listing. `docs/09-chat-architecture.md:125-126` independently says `create_edge_function` is available. Tool presence does not prove project configuration, permissions, or runtime delivery behavior.

- The connector listing exposed an Edge Function creation tool and project-secrets tool; this is compatible with an Edge Function implementation path, but neither tool was invoked.
- The connector listing exposed `execute_query` but no dedicated database-webhook management tool and no Supabase-native FCM send tool. This is an inventory of the tools exposed in this session, **not** proof that the Supabase platform itself lacks those features.
- **Not done:** no Supabase project listing, SQL, webhook/function creation, secret access, or FCM send was performed. No connector result has been treated as runtime evidence.

## 3. Option mechanics, trade-offs, and risk (comparison only)

| Candidate | Source-grounded mechanics | Relative effort / risk (assessment, not observed outcome) | Unresolved before owner approval |
|---|---|---|---|
| **Database webhook** | `docs/07-database.md:180` documents `send-push` triggered by DB webhook on `notifications` and `messages` INSERT. Phase 7 lists DB webhook as a candidate (`docs/chat-build/phase-7.md:17-20`). | **Medium / medium-high:** explicit database-to-function trigger is documented, but the exposed connector listing has no dedicated webhook-management tool. Delivery retry/order and dedup persistence behavior are not described in the cited docs; verify before sizing. | Confirm actual webhook platform setup, delivery retry semantics, and how a durable message-id idempotency key is stored/checked. Reconcile `notifications` trigger with chat push-only choice (`docs/09-chat-architecture.md:45-47`; `docs/07-database.md:180`). |
| **Edge Function on `messages` INSERT** | `docs/09-chat-architecture.md:125-127` specifies this option, UUID dedup, and function idempotency key. `docs/07-database.md:115,180` describes Edge Function `send-push` and FCM HTTP v1 via a Supabase secret; connector exposes `create_edge_function` and `create_secrets`. | **Low-medium / medium:** most directly aligned with current chat architecture and available function tooling. Function delivery, secret configuration, FCM API behavior, and durable dedup still require implementation-time validation; no runtime proof was gathered here. | Resolve differing trigger text in `docs/07:180` vs `docs/09:125`; approve owner-managed Firebase service credential handling; define durable idempotency/duplicate-event behavior. |
| **Supabase-native approach (if available)** | Phase 7 permits this only “if available” (`docs/chat-build/phase-7.md:19-20`). No native FCM sending mechanism is specified in the cited docs; no native push-send tool appeared in the session connector listing. | **Unknown / unknown:** cannot estimate or claim feasibility from current documentation/tool inventory. | Owner/implementer must identify the exact Supabase-native product capability, supported FCM integration, retry semantics, secrets path, and message-id dedup mechanism before comparing. |

**Risk note:** all candidate choices must preserve message UUID dedup (exactly one push per message id) (`docs/09-chat-architecture.md:125-127`), sender/foreground suppression (`:135-137`), privacy rendering (`:128-132`), and server-derived unread counts (`:136-137`). The voice-storage R1 orphan pattern (`docs/chat-build/phase-6-plan.md:69`) is not a substitute for specifying FCM event idempotency or delivery retry behavior.

## 4. Owner recommendation and decision record (not a selection)

| Decision item | Recommendation for owner consideration | Owner decision / evidence (leave blank) |
|---|---|---|
| Preferred candidate to evaluate first | **Recommend owner approve Edge Function on `messages` INSERT for detailed implementation planning**, because docs/09 already specifies it with UUID dedup/idempotency (`docs/09-chat-architecture.md:125-127`), docs/07 names `send-push` (`docs/07-database.md:115,180`), and connector exposes `create_edge_function`/`create_secrets`. This is a recommendation only; Agent 03 does not select or implement it. | |
| Reconcile event source | Choose whether chat push is `messages` INSERT only and confirm whether `notifications` INSERT is out of chat scope, resolving docs/07 vs docs/09 wording (`docs/07-database.md:180`; `docs/09-chat-architecture.md:45-47,125-127`). | |
| Dedup | Confirm durable dedup keyed by message UUID and idempotent handling of redelivered trigger events (`docs/09-chat-architecture.md:125-127`; `phase-7.md:19-20`). | |
| Quiet hours | Current publication plan records none in V1; confirm remains current (`docs/chat-build/phase-7-plan.md:15-16`). | |
| Privacy/suppression | Preserve `notifications_private` body selection, sender exclusion and foreground suppression (`docs/09-chat-architecture.md:128-137`). | |
| Failure and secret policy | Specify FCM errors/retries and secret-missing behavior. Existing docs specify silent no-op when secret is absent (`docs/07-database.md:180`); owner should confirm acceptable operational visibility without logging PII. | |

## Scope / execution record

- Work performed: source/document and connector-tool inventory only.
- Not performed: no implementation, function/webhook creation, database query/write, secret access, platform capability experiment, or FCM send.
- Owner decision: **pending**. The ONE-of mechanism remains unselected until owner approval.
