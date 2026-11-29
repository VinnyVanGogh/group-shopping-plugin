# Group Shopping: Plugin Hub readiness

Checked 2026-11-29 on branch `staypoint/task-c2dd7a5e`. Contract: GIM Utilities
`docs/contracts/group-shopping-v1.md` (GIM `main`, plus PR #148 for the split).
Nothing was submitted and nobody was contacted.

**Status: not ready to submit.** The code side is done. Still open, and only the Board can
do them: the in-game test with GIM, merging this PR, the GIM split PR, and the screenshots.

Legend: **done** = already true, **fixed** = changed in this PR, **BOARD** = only the Board can do it.

## Checklist

| # | Item | State | Evidence |
| --- | --- | --- | --- |
| 1 | `runelite-plugin.properties`: `Group Shopping`, author, description, tags, `plugins=com.vinnyvangogh.groupshopping.GroupShoppingPlugin`, `build=standard` | done | file at repo root |
| 2 | One `@PluginDescriptor` class, package `com.vinnyvangogh.groupshopping`, `internalName = "group-shopping"` | done | `GroupShoppingPlugin` |
| 3 | `icon.png` | done | at repo root. Owned by the icon run; not touched here. |
| 4 | Licence at repo root (`LICENSE`) | done | |
| 5 | Third-party attribution: OSRS Wiki drop table (CC BY-NC-SA), Shortest Path bank tiles (BSD-2) | fixed | `THIRD_PARTY_NOTICES.md` (new) |
| 6 | No direct file I/O (R02): the scaffold's `GroupShoppingFiles` (`java.nio` imports) is gone. The plugin writes no files: its saved state lives in GIM's cache via `store`/`restore` | fixed | grep of `src/main/java` for `java.nio`, `java.io.File`: none |
| 7 | No reflection, processes, `Desktop`, `Thread.sleep`, constructed Gson/OkHttp, `System.out`, `javax.sound`, `getResource(` | done | grep of `src/main/java` (manual; `scripts/preflight.sh` could not run in the sandbox) |
| 8 | `log.info` per event (R21) | fixed | `ShortestPathBridge` now `log.debug` |
| 9 | No network calls of its own, so no `warning=` | done | no OkHttp or URLs in `src/main` |
| 10 | Talks to GIM and Shortest Path only through RuneLite's `PluginMessage` on the injected `EventBus` | done | `ShoppingBridge`, `ShortestPathBridge` |
| 11 | No party join, world hop or synthetic input (R13/R24): GIM owns the party; this plugin only posts `send` | done | `ShoppingService` |
| 12 | Config group `group-shopping`, keys `shoppingShopAlert`, `overlayPathStop`, RS-profile `shoppingOpen` | done | `GroupShoppingConfig`, `ConfigMigration` |
| 13 | Migration from `gimutilities`: read-only, only while our key is unset, GIM's value never changed | fixed | `ConfigMigration.copy`; `shoppingOpen` falls back to GIM's per-character value until we save our own. Test: `GroupShoppingContractTest.gimsSettingsAreCopiedOnceAndOursWin` |
| 14 | Contract fixtures byte-identical to GIM's | fixed | `src/test/resources/contracts/group-shopping-v1/*` checked out from GIM `main`; `GroupShoppingContractTest` round-trips them (13 tests) |
| 15 | Size under the 200k automatic-review limit | done | `python3 tools/tokens.py`: **~47,047** bot estimate |
| 16 | `./gradlew build` and tests | done, with sandbox failures | below |
| 17 | Screenshots / README images | **BOARD** | `docs/images` is owned by the icon run; not touched here |
| 18 | Slug `group-shopping` is free in the Hub index | **BOARD** | not checkable offline |
| 19 | Repo `VinnyVanGogh/group-shopping-plugin` is public | **BOARD** | not checkable from here |
| 20 | In-game test with GIM | **BOARD** | below |

### Build and test totals

`./gradlew test` (StayPoint sandbox, RuneLite client 1.13.8): first run **165 tests, 2 failed, 5 skipped**;
the final run, after the last edit, was **BUILD SUCCESSFUL** with no failures.

- The 2 failures in the first run were in `SwingDriverTest` (`stackPadsAndCropStartsLower`,
  `typingFiresDocumentListenersAndPickingSelects`). These testkit rendering tests don't touch plugin
  code and pass on some sandbox runs but not others.
- 5 skipped: the restored `ShoppingTabUiTest`, which skips itself when fonts or the Mockito inline
  mock maker can't load (as GIM's UI tests do).
- **Not yet run on a real Mac.** Run `./gradlew test` there and record the totals here; the expected
  result is 0 failed and 0 skipped.

## How it fits with GIM

- On start-up it posts `ready`. GIM answers with `snapshot` (who is in the group, what they hold,
  whether the party is connected) and `restore` (the saved lists).
- List, request, claim and quest-progress payloads go out as `send` and come back as `party`, the
  same JSON GIM 1.x sent, so mixed groups keep working.
- `store` is only sent after `restore` has arrived, so an early change can't overwrite the lists
  GIM still holds.
- Request events go to GIM as `event`, made, claimed or done, for this player only.
- Without GIM, the panel shows "GIM Utilities needed".

## Blockers

1. **Order (Board 2026-11-29):** Group Shopping and Discord Runner go on the Hub first; GIM's split
   ships after them.
2. **This PR is not merged.** The manifest commit must be the `main` commit that contains it.

## In-game test (Board, before submitting)

`./gradlew run`, with a dev build of GIM Utilities from the split branch, two clients in one group.

1. Group Shopping alone (GIM off): the sidebar panel says *GIM Utilities needed*. No errors.
2. Turn GIM on and join group sync: the panel shows the lists. Lists saved before the split are back.
3. Make a custom list on client A. It shows on client B. Rename it, then remove it: B follows.
4. Make a request on A: GIM shows the "Shopping requests" banner. Claim an item on B: a claimed banner appears.
   Put the items in the bank: A closes them by itself and posts "done" once.
5. *Path to* an item with Shortest Path installed: the path draws and the path stop card shows
   (turn on *Path stop card* first). Right-click the card and pick *Stop path*: it clears.
6. Turn on *Shop alert* and walk to a shop that sells something a list needs: one chat line per visit.
7. If GIM had *Shop alert* or the path card on before, they start on here too.
8. Gear tab in GIM: *Add to shopping list* makes a list for you alone; *Ask the group* makes a request.
9. GIM's Shopping tab: *Open shopping lists* opens this panel.
10. Turn Group Shopping off: GIM's Shopping tab goes back to the install card. Turn it on: lists return.

## Hub manifest (to use when the Board submits)

File `plugins/group-shopping` in a fork of `runelite/plugin-hub`:

```
repository=https://github.com/VinnyVanGogh/group-shopping-plugin.git
commit=<40-character sha of main after this PR is merged>
```

No `warning=` line: the plugin makes no network calls.

## What I could not check

- `scripts/preflight.sh` (the sandbox blocks it); I checked the rules with greps instead.
- Hub slug, whether the repo is public, how it behaves in game.
