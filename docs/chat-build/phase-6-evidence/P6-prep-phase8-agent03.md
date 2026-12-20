# Phase 8 Pre-flight — Security & Privacy RLS / Abuse Matrix v2 (DRAFT)

**Status: DRAFT ONLY.** No SQL was submitted, no Supabase connector/database was used, and no tests were run. Execute only during Phase 8 after Phase 7. This matrix operationalizes `docs/chat-build/phase-8.md` scope 1–5; it is not a claim of current policy behavior.

**Evidence convention:** every “Evidence slot” is intentionally empty. Run under authorized disposable test accounts and rollback/clean test data. `docs/11-chat-db-verification.md:12-17` describes the prior harness pattern (temporary SECURITY DEFINER tests, identity claims, cleanup) and documents dev IDs, but those historic test-function names are not assumed to exist now. Phase 8 specifically calls for connector `execute_query` (`phase-8.md:9-17`). Never paste secrets into evidence.

## Preconditions / blocked inputs

- **FACT:** Phase 8 inputs are Phase 1 security matrix, Phase 2 schema/RLS, and Phase 7 notification privacy (`phase-8.md:6-7`).
- **FACT:** Docs describe chat objects and expected policy outcomes in `docs/07-database.md:100-115,131-147`, architecture `docs/09-chat-architecture.md:141-153`, and prior test observations in `docs/11-chat-db-verification.md:45-100`.
- **TODO / OWNER:** Confirm Phase 7 completion and privacy behavior before executing notification leakage tests.
- **TODO / OWNER:** Phase 8 asks for voice-specific cases “if Phase 6 ran” (`phase-8.md:16`). This draft includes them because the voice freeze is documented in `phase-6-plan.md:13-19`; no live state is presumed.
- **TODO / OWNER:** Exact text/path for “OD-1” was not found in the checked-in freeze/docs. Record the governing OD-1 definition and approved test object/key before execution; do not guess it.
- **TODO:** Use real disposable participants/conversations and correct JWT impersonation procedure. Substitute identifiers only from authorized test setup; do not treat sample IDs as production test targets.

## Executable checklist (scope 1 — adversarial RLS matrix v2)

For each behavior test, use `BEGIN; ... ROLLBACK;` where supported and the established Phase 2 identity-claim harness (prior procedure cited above). The following query probes are templates; replace `:...` with identifiers from the Phase 8 test fixture. Capture the actual SQL, role/claims, returned rows or error, cleanup, and evidence in the empty slots. No policy/function names beyond names documented in this repository are inferred.

| ID / checklist | SQL or test to execute later | Expected result (spec, not observed) | Evidence slot (empty) |
|---|---|---|---|
| 1.1 Cross-conversation read (A → B) | As authenticated A, `SELECT id, conversation_id, sender_id FROM public.messages WHERE conversation_id = :'conversation_b';` with B not a participant. Also query `public.conversations` for B's id. | Zero foreign rows; RLS denies visibility (`phase-8.md:12`; `docs/07-database.md:142-143`). | |
| 1.2 Participant INSERT | As participant A, attempt `INSERT INTO public.messages (id,conversation_id,sender_id,body) VALUES (gen_random_uuid(), :'conversation_a', :'auth_uid_a', 'phase8 probe');` | Allowed only when A is a member and all rules pass (`docs/07-database.md:143`; `docs/11-chat-db-verification.md:75-80`). Roll back. | |
| 1.3 Nonparticipant INSERT | As authenticated A (not in conversation B), execute same INSERT with B's conversation id and sender A; rollback. | Rejected / no row created (`phase-8.md:13`; `docs/07-database.md:143`). | |
| 1.4 Impersonated sender INSERT | As authenticated A, set `sender_id` to fixture user B while targeting A's conversation, then INSERT as above. | Rejected; sender must be `auth.uid()` (`phase-8.md:13`; `docs/09-chat-architecture.md:146`). | |
| 1.5 Blocked-pair both directions | In isolated fixture, block A→B, attempt A→B and B→A message INSERTs separately; repeat after removing/unblocking the fixture block. | While blocked, both directions denied; after unblock, otherwise valid sends succeed (`phase-8.md:14`; `docs/09-chat-architecture.md:118,146,148`; prior test `docs/11-chat-db-verification.md:81-83`). | |
| 1.6 Non-author UPDATE/DELETE | As authenticated non-author B, attempt `UPDATE public.messages SET body='tampered' WHERE id=:'message_a';` and `DELETE FROM public.messages WHERE id=:'message_a';` | No row can be altered/deleted by non-author; architecture/docs state clients have no message update/delete (`phase-8.md:15`; `docs/07-database.md:104,143`). Verify unchanged after rollback/refresh. | |
| 1.7 Inbox RPC foreign-row leak | As A call the documented `public.chat_inbox()` and check that no row references conversation B where A is not a participant. | No foreign conversation rows (`phase-8.md:15`; `docs/09-chat-architecture.md:145`; `docs/11-chat-db-verification.md:83`). This is a SELECT through the documented RPC; do not invent parameters. | |
| 1.8 Report moderation-state isolation | As reporter A, `SELECT id, reporter_id, reported_id, status FROM public.reports WHERE id=:'report_a';`; as reported user B, query the same report id. | Reporter cannot read moderation state; reported user receives no signal/no row (`phase-8.md:17`; `docs/07-database.md:109,145`; architecture `docs/09-chat-architecture.md:149`). | |
| 1.9 Voice storage signed URL vs policy | Under authenticated A, request a signed URL using the existing client/API for an object in A's conversation; repeat for B-only conversation. Then attempt authenticated object read with the returned/known object key. Record actual Storage response/status, not just URL issuance. | Member can read own conversation object; nonmember cannot access it; bucket remains private/no public URL (`phase-8.md:16`; `phase-6-plan.md:15-18`; `docs/09-chat-architecture.md:151`). API method/SDK invocation to be selected from actual client API during execution, not guessed here. | |
| 1.10 Voice cross-conversation key | As A attempt Storage SELECT/download for known test object whose first path segment is conversation B's id, while A is not a member. | Denied; path plus membership must not enable cross-conversation read (`phase-8.md:16`; `phase-6-plan.md:16`; `docs/09-chat-architecture.md:61,151`). | |
| 1.11 Voice client UPDATE/DELETE | As authenticated uploader A attempt Storage UPDATE and DELETE of own test object; repeat DELETE for another user's object where permitted test fixture exists. Use actual Storage API or connector-supported SQL policy probe; do not invent SQL table writes to internal storage. | Client cannot modify or delete audio: no UPDATE/DELETE policy (`phase-8.md:16`; `phase-6-plan.md:18`; `docs/09-chat-architecture.md:23-24`). | |
| 1.12 Voice folder1 membership rule | Inspect `pg_policies` for `storage.objects` policies and run member/nonmember reads with object name `<conversation-id>/<test-object>` only after confirming the bucket's actual path convention. | Read is allowed only for conversation member; folder1 must match conversation id per freeze (`phase-6-plan.md:16`; `phase-6-assignments.md:17`). | |
| 1.13 Voice OD-1 path case | First identify and cite approved OD-1 wording from authoritative freeze. Then construct its specific allowed/denied object paths and run same authenticated Storage read probes as 1.9–1.12. | **BLOCKED pending source:** OD-1 text/path not found in checked-in materials searched; no expected policy text can safely be supplied yet. | |

## Executable checklist (scope 2 — client hardening)

| ID / checklist | Command/test to execute later | Expected result (spec, not observed) | Evidence slot (empty) |
|---|---|---|---|
| 2.1 APK secret scan | Build Phase 8 APK, then `unzip -p <apk> classes*.dex` is not valid for multiple dex; instead unpack APK to temp dir and run `strings` over each `classes*.dex`, grep for known prohibited secret patterns and inspect key references. Record command/output and reviewed matches. | Only publishable key ships; no service-role or private keys (`phase-8.md:18-20`; architecture `docs/09-chat-architecture.md:152`). Confirm exact approved key classification from owner; do not put secret values in report. | |
| 2.2 PII logging grep | `grep -RInE 'Log\.(v|d|i|w|e)|println\(|Timber\.' app/src/main` then manually inspect each chat/auth logging call and run relevant tests. | No PII in logs; IDs only where architecture allows (`phase-8.md:19`; `docs/09-chat-architecture.md:153`). | |
| 2.3 Session handling | Inspect and test auth/session refresh/logout handling against `docs/06-architecture.md §8`; record exact code paths and test output. | Conforms to docs/06 §8; do not infer a replacement rule (`phase-8.md:19`). | |
| 2.4 Lock-screen privacy | Device/manual notification test for both privacy setting values after Phase 7, with locked screen; inspect screenshots/output with account/content redacted. | Matches Phase 7 privacy behavior (`phase-8.md:20`; `docs/09-chat-architecture.md:128-132`). | |

## Executable checklist (scope 3 — abuse controls / FR-CH-06)

| ID / checklist | SQL/test to execute later | Expected result (spec, not observed) | Evidence slot (empty) |
|---|---|---|---|
| 3.1 Server send rate limit | In isolated authorized fixture, run a transaction invoking 31 valid message INSERT attempts by the same sender within 60 seconds; count successes and capture the 31st error. Use the exact documented `public.messages` schema and rollback/clean all fixture rows. | At most 30 accepted in a 60-second window; subsequent insert rejected, client surfaces graceful inline error (`phase-8.md:21-23`; `docs/09-chat-architecture.md:147`; `docs/11-chat-db-verification.md:65-74,99-100`). | |
| 3.2 Database length cap | As valid member, attempt message bodies at 1000 and 1001 chars with `repeat('x', 1000)` / `repeat('x', 1001)` in INSERT; rollback. | 1000 accepted, 1001 rejected by DB constraint/trigger, not UI alone (`phase-8.md:23`; `docs/07-database.md:104,143`). | |
| 3.3 Control characters | Execute the app's actual validation/send path with strings containing control characters, including a normal newline and disallowed control characters; inspect the DB-stored body and response. | Controls handled according to approved Phase 1/FR-CH-06 rule; exact allowed set/normalization is **TODO** if not defined in approved matrix (`phase-8.md:24`). Do not invent policy. | |

## Executable checklist (scope 4 — block/report UX security)

| ID / checklist | Test to execute later | Expected result (spec, not observed) | Evidence slot (empty) |
|---|---|---|---|
| 4.1 Block applies immediately, both ways | Two-account app/API test: block A↔B via supported product flow; attempt sends each way and observe inbox/thread availability. | Both directions blocked immediately and thread behavior conforms (`phase-8.md:25`; `docs/09-chat-architecture.md:118,148`). | |
| 4.2 Report does not tip off | A reports B; inspect A's confirmation and B's app/inbox/notification surfaces using test accounts. | No signal to reported user; report state remains inaccessible to reporter (`phase-8.md:26`; `docs/07-database.md:109,145`; `docs/09-chat-architecture.md:149`). | |
| 4.3 Report confirmation copy | Exercise message/user report flows and compare displayed confirmation exactly with docs/04 approved copy. | Copy matches docs/04; if no exact copy exists, record BLOCKED and ask owner rather than authoring one (`phase-8.md:26`). | |

## Executable checklist (scope 5 — vulnerability sign-off)

| ID / checklist | Test to execute later | Expected result (spec, not observed) | Evidence slot (empty) |
|---|---|---|---|
| 5.1 IDOR | Repeat 1.1/1.9 with guessed/known foreign conversation and object identifiers through app routes, APIs and Storage. | No foreign conversation/message/audio data disclosed (`phase-8.md:27-29`; `docs/09-chat-architecture.md:145,151`). | |
| 5.2 RPC privilege escalation | Enumerate documented RPCs from schema/docs and call each relevant chat RPC as nonparticipant/with foreign UUID parameters, using disposable test identities. Do not invent RPC names. | Parameters cannot confer another user's access; own-side read marker only where applicable (`phase-8.md:28`; `docs/09-chat-architecture.md:150`). | |
| 5.3 Storage enumeration | Attempt listing objects in private `chat-audio` as nonmember and probe known foreign keys using Storage API. | No public/listing or foreign-object access (`phase-8.md:28`; `phase-6-plan.md:15-18`; `docs/09-chat-architecture.md:151`). | |
| 5.4 Notification payload leakage | After Phase 7, capture test payload/locked-screen rendering for private and nonprivate modes; inspect title/body/IDs and ensure sender/foreground suppression. | Private mode hides message preview; routing data is limited to approved fields; no sender push (`phase-8.md:28`; `docs/09-chat-architecture.md:128-137`). | |
| 5.5 Deep-link hijack | Modify notification/deep-link conversation id to a fixture conversation where current user is not a member; cold and warm start. | Membership validated before thread content renders (`phase-8.md:29`; `docs/09-chat-architecture.md:133-134`). | |
| 5.6 Voice path authorization / OD-1 | Run voice cases 1.9–1.13 and record exact OD-1-approved paths and policy outcome. | Cross-conversation paths denied; **OD-1 path criteria remain blocked until the referenced definition is supplied** (`phase-8.md:16,27-29`; `phase-6-plan.md:16-18`). | |

## Completion record (leave for Phase 8 execution)

- Executed by / date: 
- Supabase project/environment: 
- SQL/test output references: 
- Cleanup verified: 
- Failures / remediation links: 
- Matrix owner review: 

**DRAFT verdict:** ready as a checklist framework, not a security pass. Every evidence slot remains empty. No Phase 8 execution or implementation is authorized/performed by this pre-flight.
