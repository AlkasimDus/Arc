# Friend Match — performance and lifecycle (ARC-31, ARC-33, ARC-40)

What exists, how to plug into it, and what has not been verified yet. The security view of the
overlay is in [`docs/security/overlay-audit.md`](../security/overlay-audit.md).

## Plugging in

| You are building | Use | Notes |
|---|---|---|
| Lobby or overlay UI | `FriendMatchSessionRepository.observe(sessionId)` | Inject it; never open a second channel. Every collector shares one subscription, which closes 5 s after the last one leaves |
| Any session action | `repository.perform(sessionId, SessionAction…)` | Adds the idempotency key, retries network failures with the same key and rolls back optimistic flags |
| Showing a code | `repository.revealCode(sessionId)`, then collect `GameCodeVault.revealed` | Never copy the code into UI state. Call `vault.clear()` when the user hides it |
| Room or request board | `BoardList(items, key, onLoadMore) { RoomCard(it, now) }` | `row` must call one card composable that takes the item |
| Any countdown | `val now = rememberBoardClock(clock::nowMs)`, then `CountdownText(expiresAtMs, now)` | Pass `now` down unread |
| Avatars | `PlayerAvatar(displayName, avatarUrl)` | Loads from Arc's own `avatars` bucket only |
| Starting the overlay | `OverlayServiceStarter.start(sessionId)` from a tap | Returns why it did not start |
| Overlay UI | `overlay/ui`, bound in `OverlayContentModule.kt` | Every state has a sample in `OverlayPreviews.kt`, which the previews and a render test share. Drag: `controls.startDrag()`. Bubble or panel: `controls.setExpanded(…)`. Text field: `controls.setTextInputActive(true)` while it is open. No dialogs or popups: they open a window without the protections |
| Real remote config | Replace the binding in `FriendMatchConfigModule.kt` | Until then the overlay and the game launch stay off, by contract §9 |

## Board with 600 listings (ARC-31)

`BoardListTest`, 411 × 891 dp, counting how often each card runs:

| Situation | Cards that recompose |
|---|---|
| Opening the board | One screenful (at most 25 of 600) |
| 61 seconds of countdown ticks | 0 |
| Refresh with 600 new objects and one real change | 1, the changed one |
| Three new listings above while reading at 300 | 0 visible; the position holds |
| Scrolling from top to bottom | About once each (at most 660 in total) |

Passing the current time to each card as a number would recompose every visible card on every
tick. Caches: 16 MB memory (over 250 avatars at 3x density) and 32 MB disk; pictures are decoded at
the size they are shown.

These are counts on the JVM. **Frame times have not been measured**; that needs a phone and a
Macrobenchmark or `dumpsys gfxinfo` run on the finished board screen.

## Session lifecycle (ARC-40)

- **Order.** Snapshots are applied in the order they arrive, not by `updated_at`: Postgres `now()` is
  the start of the transaction, so a commit that waited on a lock carries an older time than the one
  before it.
- **Recovery.** Reconnects wait 1 s to 30 s, doubling, with jitter. The wait resets only after 10 s of
  stable connection, and is skipped when Arc returns to the foreground or a network appears. Each
  subscribe refetches, and an open session also refetches every 30 s.
- **Time.** Deadlines come from server timestamps on a clock corrected by the server's `Date` header.
- **End.** Logout, a terminal state or lost membership closes the channel, the timers and the code.

**Open, for the schema owner:** no migration adds `fm_sessions` to the `supabase_realtime`
publication, so Postgres sends no change events. The app stays correct through the 30 s refetch,
but an opponent's action can take that long to show. The fix is one statement in a new migration:

```sql
alter publication supabase_realtime add table public.fm_sessions;
```

## Overlay service (ARC-33)

It stops when the session ends. If the player is in the game and has the overlay in front of them, it
first shows the result for up to 60 seconds. It also stops when the user logs out, the permission or
the config is withdrawn, the window is refused, or nothing happened for 20 minutes. The longest timed
stage is 15 minutes.

The overlay sits on top of a running game, so it does as little as it can: a closed bubble has no
timer except for the result countdown, the live halo pulses three times and then rests, and an open
panel folds after 15 idle seconds. All motion follows Android's animation setting.

Play Console, before release: the `specialUse` service type needs a declaration of what the service
does, what the user loses when it is delayed or interrupted, and a video of the user starting it. The
manifest already carries the matching description.

### To check on a phone

- [ ] Overlay above the real game, in landscape, on Android 8, 12, 14 and 16
- [ ] Keyboard and paste in the overlay on a Samsung, a Xiaomi and a Tecno or Infinix phone
- [ ] The restyled panel over bright and dark pitches, and with the largest font size
- [ ] Battery savers of the same vendors during a full match
- [ ] Launching the game, once the package id is verified
- [ ] Frame times of the finished board screen, on a mid-range phone
