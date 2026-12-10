# Shopping Run: Plugin Hub readiness

Checked 2026-11-29 on branch `staypoint/task-a32c3406` (RUNELITE-592). Shopping Run is now a complete plugin on
its own: it keeps its own lists, runs its own party sync and has a public API (`docs/contracts/shopping-run-v2.md`).
GIM Utilities and Quest Route call it; it needs neither. Nothing was submitted and nobody was contacted.

**Status: not ready to submit.** The code side is done. Still open, and only the Board can do them: the in-game
test, merging this PR, the launch order, and the screenshots.

Legend: **done** = already true, **fixed** = changed in this PR, **BOARD** = only the Board can do it.

## Checklist

| # | Item | State | Evidence |
| --- | --- | --- | --- |
| 1 | `runelite-plugin.properties`: `Shopping Run`, author, description with no other plugin named, tags, `plugins=...ShoppingRunPlugin`, `build=standard` | fixed | file at repo root |
| 2 | One `@PluginDescriptor` class, package `com.vinnyvangogh.shoppingrun`, `internalName = "shopping-run"` | done | `ShoppingRunPlugin` |
| 3 | `icon.png` | done | at repo root. Owned by the icon run; not touched here. |
| 4 | Licence at repo root (`LICENSE`) | done | |
| 5 | Third-party attribution: OSRS Wiki drop table (CC BY-NC-SA), Shortest Path bank tiles (BSD-2) | done | `THIRD_PARTY_NOTICES.md` |
| 6 | No direct file I/O (R02): lists live in the plugin's own config group per RuneScape profile (`ShoppingStore`, key `state`) | fixed | grep of `src/main/java` for `java.nio`, `java.io.File`: none |
| 7 | No reflection, processes, `Desktop`, `Thread.sleep`, constructed Gson/OkHttp, `System.out`, `javax.sound`, `getResource(`, `log.info` | done | grep of `src/main/java` (manual; `scripts/preflight.sh` is refused in the sandbox) |
| 8 | No network calls of its own, so no `warning=` | done | party traffic goes through RuneLite's own `PartyService` |
| 9 | Party: own message `VvgGroupShoppingMessage` registered with `WSClient`; never joins, leaves or switches a party (R24). The player joins a party themselves | fixed | `ShoppingRunPlugin`; no `changeParty` in `src/main` |
| 10 | Other plugins reached only through `PluginMessage` on the injected `EventBus` | done | `ShoppingApi`, `ShortestPathBridge` |
| 11 | No player-facing text names GIM (Board 2026-11-29) | fixed | `NoGimTextTest` scans every string literal under `src/main`; "GIM Utilities needed" card removed |
| 12 | Config group `shoppingrun` (migrated once from `group-shopping`), keys `shoppingShopAlert`, `overlayPathStop`, `requestBanners`; RS-profile `shoppingOpen`, `state`, `imported` | fixed | `ShoppingRunConfig`, `ShoppingStore`, `ConfigMigration` |
| 13 | Settings copied once from `group-shopping` and `gimutilities`, read-only | done | `ConfigMigration`; `ShoppingRunContractTest.olderSettingsAreCopiedOnceAndOursWin` |
| 14 | One-time import of older saved lists, read-only, never duplicates | fixed | `StandaloneTest.theImportRunsOnceAndNeverDuplicates` |
| 15 | Size under the 200k automatic-review limit | done | `python3 tools/tokens.py`: **~53,507** bot estimate (+6,435 vs `origin/main`) |
| 16 | `./gradlew test` | done (sandbox) | below |
| 17 | Screenshots / README images | **BOARD** | One shot (`docs/images/panel-open.png`, the new-list panel) is in; a folded panel and a panel with lists are still to take |
| 18 | Slug `shopping-run` is free in the Hub index | **BOARD** | not checkable offline |
| 19 | Repo `VinnyVanGogh/group-shopping-plugin` is public | **BOARD** | not checkable from here |
| 20 | In-game test | **BOARD** | below |

### Build and test totals

`./gradlew test` in the StayPoint sandbox (RuneLite client 1.13.8): **186 tests, 2 failed, 6 skipped**.

- New: `StandaloneTest` 21/21 (persistence across restart, profiles, two-member party sync, solo lists never sent,
  share, banners, spoofed events, API round trip for every request and event, the import), `ShoppingRunContractTest`
  10/10 (v2 fixtures), `NoGimTextTest` 2/2.
- The 2 failures are `SwingDriverTest` (the test kit, not touched by this PR): the sandbox has no RuneLite look and
  feel, so a `JComboBox` has no editor. The 6 skips are `ShoppingTabUiTest`, which skips itself without fonts or the
  Mockito inline mock maker. Both ran clean on the Board's Mac before (165/0/0); rerun there before submitting.

## How it works on its own

- **Solo lists** are the player's alone: kept on this client, never sent, and work with no party. *Share* on a solo
  list makes it a group list for the party.
- **Group lists, requests, claims** go over RuneLite Party as `VvgGroupShoppingMessage`, in the same JSON payload
  shapes as before. Everyone gets every group list again when someone joins (`UserSync`) or the party changes.
- **Request alerts**: a chat line when a party member makes a request, claims an item, or a request is done.
- **Who has it?** counts this player's own bank, inventory and worn items.
- **Path to**, *Stop path* and the shop alert work with nothing else installed (Shortest Path for the path itself).
- **API** for GIM's Gear tab and Quest Route: `open`, `createList`, `addItems`, `request` in; `listChanged`,
  `requestMade`, `requestClaimed`, `requestDone` (and `started`, `stopping`, `refused`) out.

## Blockers

1. **Order (Board 2026-11-29):** Shopping Run and Discord Runner go on the Hub first; GIM's split ships after them.
2. **GIM and Quest Route caller changes** are follow-up tasks: until GIM moves to the v2 API, its Gear tab
   "Add to shopping list" / "Ask the group" do nothing here (v1 `add` is no longer read).
3. **This PR is not merged.** The manifest commit must be the `main` commit that contains it.
4. **Renamed to Shopping Run (Board 2026-11-30 / 2026-12-03).** Package is `com.vinnyvangogh.shoppingrun`, config
   group is `shoppingrun` (migrated once from `group-shopping`), and the API namespace is `shopping-run` (accepting
   `group-shopping` as a one-version alias so GIM Utilities and Quest Route can switch in any order). `internalName`
   is `shopping-run`, the same as the Hub slug. The GitHub repo is still `group-shopping-plugin`: the Board renames it (Settings > Rename)
   after merge, and the Hub manifest must use the new URL.

## In-game test (Board, before submitting)

`./gradlew run`, two clients.

1. Shopping Run alone (no other plugin, no party): make a custom list; it says *Just you, not shared*. Restart the
   client: it is still there. Log in on another account: that account has its own lists.
2. Both clients join one RuneLite party (Party panel, the player's own click). Make a list with *Share with my party*
   ticked on A: it shows on B. Rename it on B: A follows. Remove it: both drop it.
3. Make a solo list on A and confirm B never sees it; choose *Share with party* from its `...` menu and B gets it.
4. Make a request on A: B gets a chat line "A made a request...". Claim an item on B: A gets a line. Put the items in
   A's bank: A closes them and both see "done" once.
5. *Path to* an item with Shortest Path installed; right-click the path stop card, *Stop path*: it clears.
6. Turn on *Shop alert* and walk to a shop that sells something a list needs: one chat line per visit.
7. With the old GIM Utilities (v1 bridge) installed and holding lists: on first start those lists appear once,
   silently; restart: no duplicates.

## Hub manifest (to use when the Board submits)

File `plugins/shopping-run` in a fork of `runelite/plugin-hub`:

```
repository=https://github.com/VinnyVanGogh/group-shopping-plugin.git
commit=<40-character sha of main after this PR is merged>
```

No `warning=` line: the plugin makes no network calls of its own.

## What I could not check

- `scripts/preflight.sh` (refused in the sandbox); I checked the rules with greps instead.
- The UI tests and the test kit on a host with fonts and a look and feel.
- Hub slug, whether the repo is public, how it behaves in game.
