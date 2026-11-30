# Third-party notices

These tables moved here from GIM Utilities with the Shopping tab, and carry the
notices they had there.

## Old School RuneScape Wiki: item drops

`src/main/resources/com/vinnyvangogh/groupshopping/item-drops.txt` lists which
monsters drop some items and at what rate, read from the Old School RuneScape
Wiki (<https://oldschool.runescape.wiki>, its `dropsline` and `infobox_item`
data, 2026-11-14). Wiki content is under the Creative Commons
Attribution-NonCommercial-ShareAlike 3.0 license
(<https://creativecommons.org/licenses/by-nc-sa/3.0/>); the table is a small
adaptation of it, shared under the same license.

## Shortest Path: bank tiles

`src/main/resources/com/vinnyvangogh/groupshopping/banks.tsv` lists one tile
per bank with no skill, quest or varbit requirement, taken from Shortest
Path's `src/main/resources/destinations/game_features/bank.tsv`
(<https://github.com/Skretzo/shortest-path>, master, read 2026-11-14), and
renames Varrock's and Falador's two banks East and West. No code was copied;
"Path to" talks to Shortest Path only through RuneLite's `PluginMessage`.
Shortest Path is under the BSD 2-Clause license; its `LICENSE` file carries the
template line "Copyright (c) <YEAR>, <COPYRIGHT HOLDER>" rather than a name:

```
Redistribution and use in source and binary forms, with or without
modification, are permitted provided that the following conditions are met:

1. Redistributions of source code must retain the above copyright notice, this
   list of conditions and the following disclaimer.
2. Redistributions in binary form must reproduce the above copyright notice,
   this list of conditions and the following disclaimer in the documentation
   and/or other materials provided with the distribution.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
(INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
(INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
```
