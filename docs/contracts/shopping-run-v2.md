# Shopping Run public API, v2

**Owner:** Shopping Run (this repo). Shopping Run owns the lists, the requests and claims, their storage and their
party sync. Other plugins (GIM Utilities' Gear tab and request banners, Quest Route's "add this quest's items") are
callers only. Nothing here needs any other plugin to be installed.

**Transport:** RuneLite `PluginMessage` on the client's `EventBus`, namespace `shopping-run`. For one version
Shopping Run also accepts the previous `group-shopping` namespace as an alias, replies on the namespace the caller
used (with `source` matching that namespace), and posts unsolicited events (`started`, `stopping`, and user or party
`listChanged` / request events) on both namespaces so callers can switch in any order. Both `"shopping-run"` and
`"group-shopping"` are ignored as `source` for loop protection. No reflection, no shared classes, no dependency either
way. The bus posts synchronously on the poster's thread; Shopping Run hops to the client thread before acting, so a
caller must not expect its answer before `eventBus.post` returns.

Fixtures for every message below: `src/test/resources/contracts/shopping-run-v2/`, checked by
`ShoppingRunContractTest` (shape) and `StandaloneTest` (behaviour). A caller's own test should read the same files.

## Envelope

Every message's `data` carries:

| Key | Value |
|---|---|
| `v` | `2` |
| `source` | the sender's id. Shopping Run sends `"shopping-run"` (or `"group-shopping"` when replying on the legacy alias); a caller sends its own (`"gim-utilities"`, `"quest-route"`). Messages with `source: "shopping-run"` or `source: "group-shopping"` are never read as requests, so callers cannot loop them. |
| `ref` | optional, a caller's correlation id (at most 64 chars). Echoed on the event or `refused` its request causes. |

Numbers may arrive as `Integer`, `Long` or `Double` (Gson); both sides read any `Number`.

## Requests in (caller to Shopping Run)

| Name | Data | Effect |
|---|---|---|
| `hello` | envelope | Answered with `started`. Lets a caller that started later find out Shopping Run is running. |
| `open` | envelope | Opens the Shopping Run side panel. |
| `createList` | `name`, `items`, `solo` (default `true`), optional `members` (group lists; default the whole party), optional `preset` (a bundled preset id, instead of `items`) and `picks` | A new list. Answered with `listChanged` (with `ref`). |
| `addItems` | `items`, and either `listId` or `name`; `solo` (default `true`) | Adds to the list `listId`, else to the live custom list of that `name` and kind, else makes one by that name. Quantities of an item already on the list are summed. Answered with `listChanged`. |
| `request` | `items`, optional `name` (blank: "Name's requests") | A request of this player's own, for the party to fill. Answered with `requestMade`. |

`items` is either `{"<itemId>": qty}` or `[{"id": itemId, "qty": qty}, ...]`. Unreadable entries are skipped. Lists hold at
most 60 items, 1,000,000 of each.

**`solo` defaults to `true`.** A solo list is this player's alone, kept on this client and never sent to the party;
the player can share it later from the panel. A caller asks for `solo: false` only when the player asked for a shared
list (GIM's "Ask the group" is a `request`, not a group list).

### Refusals

A request that cannot be done is answered with `refused`: `request` (the request's name), `reason`, `ref`.

| `reason` | When |
|---|---|
| `logged-out` | No character is logged in, so there is no one to own the list. |
| `no-items` | `items` held nothing readable. |
| `no-list` | `listId` names no live custom list (removed, a preset list, or never held). |
| `full` | The book is full (40 lists, 40 requests). |
| `bad-request` | A missing `name`, or an unknown `preset`. |

## Events out (Shopping Run to everyone)

| Name | Data | When |
|---|---|---|
| `started` | `version` | On start, and in answer to `hello`. |
| `stopping` | envelope | On shutdown. |
| `listChanged` | `listId`, `name`, `solo`, `removed`, `action` (`added`, `renamed`, `removed`, `shared`, `changed`), `by`, `rev`, `preset`, `members`, `items` (`{"<id>": qty}`), `ref` when a caller's request caused it | Any list revision Shopping Run keeps: this player's, a caller's or one from the party. Solo lists included (the event stays on this client). |
| `requestMade` | `requestId`, `name`, `member`, `detail` ("50 Shark, 20 Lobster"), `own`, `ref` | This player made a request (`own: true`), or a party member did. |
| `requestClaimed` | as above plus `itemId`; `detail` is "Shark for Ember" | Someone said "I'll get it". |
| `requestDone` | as above, `detail` empty | The owner's request closed because everything is held. |

`own` is `true` for this player's own actions. A caller that shows banners for the party should show only `own: false`
ones, or none: Shopping Run already writes its own chat line for each party member's request event (setting
"Request alerts").

## Party sync (Shopping Run to Shopping Run)

Group lists, requests, claims, quest progress and request events travel as one RuneLite Party message,
`VvgGroupShoppingMessage` (the class name is the wire id; never rename it), with a `payload` string in the same JSON
shapes the lists always used (`{"v":1,"k":"shop"|"qstate"|"req"|"rqc"|"rqev",...}`, `ShoppingCodec`). A member joining
(`UserSync`) or the party changing gets every group list again. Shopping Run never joins or leaves a party: the
player joins one themselves (Plugin Hub rule, no auto-join).

A solo list is never encoded for the party, and one arriving from the party is dropped.

## Storage

Lists, requests, claims, history and quest progress are kept in Shopping Run's own config group, `shoppingrun`,
under key `state` per RuneScape profile (`ShoppingStore`). On `startUp`, when `shoppingrun` has no user keys yet,
every global and per-profile key from the previous `group-shopping` group is copied once without deleting the old keys
(`ConfigMigration`); re-running is a no-op. Written at most once per game tick, on a profile switch and on shutdown.
The panel's open/closed state is `shoppingOpen` per profile, as before.

## One-time import (v1)

Version 1 of the old `group-shopping` namespace was a bridge in which GIM Utilities kept the lists. On the first start
with a profile whose import has not run, Shopping Run posts the v1 `ready` on `group-shopping` (`legacy-ready.json`). A
GIM Utilities still speaking v1 answers with `restore` (`legacy-restore.json`); its `cache` is merged in (newest
revision of each list wins, so nothing duplicates), the profile is marked `imported`, and Shopping Run posts the v1
`bye` on `group-shopping` (`legacy-bye.json`). A v1 `hello` asks again while the import is still due. An empty `restore`
also marks the import done. Nothing is said in game. Every other v1 message is ignored.

Settings: `shoppingShopAlert` and `overlayPathStop` are copied once from `gimutilities` while ours are unset; their
values there are only read (`ConfigMigration`).
