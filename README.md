# LumenAutoTrader

Turn a vanilla lectern into an automatic trader. Link an **input chest**, an **output chest** and a **villager**, then right click the lectern to switch it on or off. It trades with the villager's real offers, so stock, demand, prices and villager levels behave like normal trading.

**Server-side only.** Nobody needs to install anything on the client.

## How to use
1. Place a lectern, two chests (or barrels) and have a villager nearby (16 blocks by default).
2. Put the payment in the input chest.
3. Run `/autotrader link` and right click, in this order: the lectern, the input chest, the output chest, the villager. Wrong clicks are refused and explained; `/autotrader cancel` stops.
4. Right click the lectern to switch it **on** or **off**. The action bar tells you what it is doing. Sneak with an item in hand to place blocks against it as usual.
5. The results appear in the output chest. Optional: look at the lectern and run `/autotrader filter <item>` to only trade offers that give that item (`filter any` to clear).

It works every 3 seconds (up to 4 trades per cycle) and stops by itself, with a reason, when the input has no payment, the output is full, the offer is out of stock, the villager walked too far or a chunk is not loaded. It never loads chunks.

Tip: use a villager that already has a profession and has been traded with (its job is then locked). An unemployed villager next to a lectern will take it as its workplace and become a librarian, as in vanilla.

## Commands
| Command | What it does |
|---|---|
| `/autotrader link` / `cancel` | Start or cancel the linking steps |
| `/autotrader list [page]` | Your auto-traders (ops see all), with a click to prepare the removal |
| `/autotrader info` | Status of the lectern you look at |
| `/autotrader filter <item\|any>` | Only trade offers that give this item |
| `/autotrader remove <n>` / `remove look` / `remove at <pos>` | Remove one |
| `/autotrader reload` | Reload the config (ops) |

Players can manage their own auto-traders; ops can manage all. Breaking the lectern removes the link.

## Config (`config/lumenautotrader.json`)
`enabled`, `intervalTicks` (60), `tradesPerCycle` (4), `range` (16), `maxPerPlayer` (8), `maxTotal` (256), `xpOrbs` (false: no experience orbs per trade, so farms do not pile them up; the villager still gains its own xp), `effects` (villager sound and particles), `linkTimeoutSeconds` (60). Data is saved in the world folder as `lumenautotrader.json`.

Messages come in English and Spanish, picked from each player's client language.

## Requirements
Minecraft 26.3, Fabric Loader 0.19.3+, Fabric API. Java 25.

## License
MIT
