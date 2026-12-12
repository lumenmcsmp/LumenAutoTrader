# LumenAutoTrader

Turn a vanilla lectern into an automatic trader. Link an **input chest**, an **output chest** and a **villager**, then sneak and right click the lectern with an emerald block to switch it on or off. It trades with the villager's real offers, so stock, demand, prices and villager levels behave like normal trading.

**Server-side.** Nobody needs to install anything on the client; players with LumenUI get an optional panel.

## How to use
1. Place a lectern, two chests (or barrels) and have a villager nearby (16 blocks by default).
2. Put the payment in the input chest.
3. Run `/lumen autotrader link` and right click, in this order: the lectern, the input chest, the output chest, the villager. Wrong clicks are refused and explained; `/lumen autotrader cancel` stops.
4. Hold an **emerald block** and **sneak + right click** the lectern to switch it **on** or **off** (the block is not used up; the item is configurable). A plain right click only shows what it is doing. Sneaking with any other item is vanilla, so you can still build against it.
5. The results appear in the output chest. Optional: look at the lectern and run `/lumen autotrader trade` to list the villager's offers and click the one it should do (`trade any` to go back to every offer), or `/lumen autotrader filter <item>` to only trade offers that give that item.
6. Speed is yours to set: `/lumen autotrader set interval <seconds>` and `/lumen autotrader set trades <count>` (limited by the server's config).

By default it works every 3 seconds (up to 4 trades per cycle) and stops by itself, with a reason, when the input has no payment, the output is full, the offer is out of stock, the villager walked too far or a chunk is not loaded. It never loads chunks.

Tip: use a villager that already has a profession and has been traded with (its job is then locked). An unemployed villager next to a lectern will take it as its workplace and become a librarian, as in vanilla.

## Several chests, emerald blocks and shulker boxes (1.2.0)
- **More chests:** look at the lectern and run `/lumen autotrader add input` (or `add output`), then right click the chest. Payment is taken from all input chests; results go to the first output chest with room. Up to `maxExtraChests` (6) of each. `/lumen autotrader clear extras` removes them.
- **Emerald blocks:** `/lumen autotrader set compress true` (or the button in the panel) turns every 9 emeralds in the output into an emerald block.
- **Shulker boxes:** `/lumen autotrader add shulkers` links a chest that holds **empty shulker boxes**. Emerald blocks are packed into one box at a time (a box is only ever filled, never emptied); when it is full it moves to the output chest. Without empty boxes the blocks just stay in the output. `/lumen autotrader clear shulkers` unlinks it.

## LumenUI panel (optional)
Players who have the [LumenUI](https://github.com/lumenmcsmp/LumenUI) mod (0.4.0+) get a panel when they right click the lectern: power switch, seconds between cycles and trades per cycle (dropdowns), pack emeralds, add chests and shulker chest, which offer to do (with item icons), and unlink. The server checks ownership and distance on every click. Without LumenUI nothing changes: a plain click shows the status in the action bar and everything works with commands. `/lumen autotrader panel` opens it while looking at the lectern.

## Commands
| Command | What it does |
|---|---|
| `/lumen autotrader link` / `cancel` | Start or cancel the linking steps |
| `/lumen autotrader list [page]` | Your auto-traders (ops see all), with a click to prepare the removal |
| `/lumen autotrader info` | Status of the lectern you look at |
| `/lumen autotrader panel` | Open the LumenUI panel (needs LumenUI on your client) |
| `/lumen autotrader trade [n\|any]` | List the villager's offers / do only offer n |
| `/lumen autotrader set interval <s\|default>` | Seconds between cycles for this lectern |
| `/lumen autotrader set trades <n\|default>` | Trades per cycle for this lectern |
| `/lumen autotrader filter <item\|any>` | Only trade offers that give this item |
| `/lumen autotrader remove <n>` / `remove look` / `remove at <pos>` | Remove one |
| `/lumen autotrader reload` | Reload the config (ops) |

Players can manage their own auto-traders; ops can manage all. Breaking the lectern removes the link.

## Config (`config/lumenautotrader.json`)
`enabled`, `intervalSeconds` (3.0), `minIntervalSeconds` (0.5), `tradesPerCycle` (4), `maxTradesPerCycle` (64), `toggleItem` (`minecraft:emerald_block`), `range` (16), `maxPerPlayer` (8), `maxTotal` (256), `xpOrbs` (false: no experience orbs per trade, so farms do not pile them up; the villager still gains its own xp), `effects` (villager sound and particles), `linkTimeoutSeconds` (60). Data is saved in the world folder as `lumenautotrader.json`.

Messages come in English and Spanish, picked from each player's client language.

## Requirements
Minecraft 26.3, Fabric Loader 0.19.3+, Fabric API. Java 25.

## License
MIT
