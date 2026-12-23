# Contract documents

- [`friend-match.md`](friend-match.md) is the frozen v0.2 contract for the Friend Match implementation waves. It records wire DTOs/RPCs, state/error/deep-link/overlay behavior, privacy invariants, and provisional Android/Supabase file boundaries.
- The provider-neutral remote-config key names and safe defaults are also packaged in `app/src/main/res/raw/friend_match_remote_config_defaults.json` and mirrored in `com.arc.app.core.config.FriendMatchRemoteConfigKeys`.
- `.github/workflows/friend-match-contract.yml` runs the dependency-free contract, migration-order, added-line secret, and whitespace checks plus Android lint and unit tests.

The source files `feature-design-v0.2.md` and `docs/MULTI_AGENT_PLAYBOOK.md` were not present in the inspected branch or `origin/master`; no exact-title source was found in connected Drive or the Friend Match Linear project documents. The contract records that limitation and the explicit Wave 1 decisions used to unblock implementation.
