# Shopping Run: setup and development

The README is for players and stays short. Everything else lives here.

## Building

```sh
./gradlew build         # compiles and runs the tests, including HubRulesTest
./gradlew run           # launches a developer client with the plugin side-loaded
python3 tools/tokens.py # Plugin Hub token count (automatic review skips > 200k)
scripts/preflight.sh    # mechanical Plugin Hub checks before a PR
```

Logging in to the developer client uses a Jagex account:
<https://github.com/runelite/runelite/wiki/Using-Jagex-Accounts>

## Files on disk

The plugin keeps its files in its own data directory through RuneLite's
Filepath API (see `AGENTS.md`, File I/O). Nothing is written anywhere else.

## Sidebar position

There is no setting for it. The NavigationButton priority is fixed at 10
(`SidebarButton`); players reorder the icon by dragging it in RuneLite. A
leftover `shoppingrun.sidebarPosition` value in an old config is ignored.

## Screenshots

README images live in `docs/images/`. Use placeholder account names
(`Player 1`, `Member 1`), never a real player's name.
