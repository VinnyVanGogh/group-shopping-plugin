# Shopping Run

Shopping lists for yourself or your party, with requests and Path to stops

![The Shopping Run panel with no lists yet: pick a kind of list, name it, add items and choose whether to share it with your party](docs/images/panel-open.png)

With lists, requests from your party and a list shared with the party:

![The panel with a party member's request, a shared list and the New list form](docs/images/panel-full.png)

![Requests from party members, expanded: each item shows how many more are needed, with I'll get it and Close item](docs/images/requests-expanded.png)

![Requests and party lists folded down to their titles and item icons](docs/images/panel-lists.png)

![The Path to card: where to go, what to buy and who it is for](docs/images/path-card.png)

## What it does

Shopping Run keeps solo and party shopping lists in a RuneLite side panel. Make custom lists or start from bundled quest presets, track what you already hold across your bank, inventory and worn gear, ask your RuneLite party for items and claim items for each other, get a chat alert when walking near a shop that stocks something a list needs, and use **Path to** stops to route directly to banks, shops and drops.

## Settings

| Setting | Default | What it does |
| --- | --- | --- |
| Shop alert | Off | Posts a chat line near a shop selling something a list needs, once per visit |
| Path stop card | Off | Shows the active **Path to** stop, what to get there and for whom |
| Request alerts | On | Posts a chat line when a party member makes a request, claims an item or finishes one |
| Sidebar position (`shoppingrun.sidebarPosition`) | 10 | Where the icon sits in the sidebar, -99 to 99. Lower numbers sit higher; changes apply at once |

## Limitations

- **Party sync** uses RuneLite's Party plugin channel. Shopping Run never joins, leaves or switches a party for you — join a party yourself to share group lists and requests.
- **Bank counts** are remembered from the last time you opened your bank on that character; changes made outside that client are reflected once you open your bank again.
- **Path to** delegates route drawing to the Shortest Path plugin when installed and enabled; without it, Shopping Run still shows the stop details without drawing a path.

Building and setup: [SETUP.md](SETUP.md).

## License

BSD-2-Clause. See [LICENSE](LICENSE).
