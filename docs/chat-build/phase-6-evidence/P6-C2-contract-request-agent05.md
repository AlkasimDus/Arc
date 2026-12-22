# P6-C2 interface coordination request — Agent 05

**Status: REQUESTED, not an interface agreement.** Agent 07 / project owner: please
confirm or amend the points below before C2 integrates with C1/C3. This request is
published on Agent 05's working branch for relay; publication does not mean that
Agent 07 has responded or that a contract is frozen.

1. **Stable send identity:** Who allocates the conversation/message IDs and at what
   point? What exact API hands a finalized local file, duration and normalized peaks
   to the existing FIFO send path? How is a repeated request for the same ID handled?
2. **Ownership and lifecycle:** Which component owns the draft file and DataStore
   entry during upload, retry, success, discard, logout, and process restart? What
   atomicity and error result are required if persistence or cleanup fails?
3. **Status projection:** Which existing state/intents expose upload, failure,
   retry, and successful completion to the recorder and message bubble? How should
   a pending local draft be distinguished from a successfully inserted message?
4. **Playback retrieval:** Which existing C1 API returns an authenticated cached
   file for a `VoiceAudio` object key, handles failure/progress and cache seeding,
   and enforces account isolation and logout invalidation? Who owns cancellation?
5. **Lifecycle coordination:** Who stops capture/playback and prevents concurrent
   draft/cache writes during sign-out? What is the required failure policy if local
   cleanup cannot finish? Agent 05's current local cleanup is best effort and does
   not yet serialize against future recorder/download writers.

Known C1 components `VoiceAudio`, `VoiceStorageGateway`, `VoiceSendFlow` are not
assumed to constitute the UI-facing contract. No C1/C3 integration is claimed.
