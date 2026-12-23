# Repository scripts

`validate_friend_match_contract.py` is the dependency-free CI validator for the Friend Match v0.2 contract. It checks the exact Linear task map and stable error-code set, required RPC/route markers, remote-config key names and fail-closed defaults, timestamped migration ordering, and secret-like values in added lines.

Run the local contract checks with:

```bash
python3 scripts/validate_friend_match_contract.py
```

In CI, pass the base commit with `--base <sha>` to scan changed files and added lines. The Friend Match workflow also runs Android lint and `:app:testDebugUnitTest` with the repository's Robolectric offline-cache convention.
