# Changelog

## 1.3.0
- Commands: everything the mod offers now hangs from the single `/lumen` root (see the table in LumenMC `docs/COMANDOS.md`). The old `/lumen*` roots are gone, with no aliases.

## 1.2.0
- Several input and output chests per trader (`/lumenautotrader add input|output`), emerald packing (`set compress`) and shulker boxes taken from their own chest (`add shulkers`). Old saved traders load unchanged.
- LumenUI panel: speed and trades are dropdowns instead of cycling buttons; new "pack emeralds" switch and a chest summary. The panel channels are now `panel_v2`/`action_v2`: install LumenUI/AutoTrader of the same version on both sides.
- Command is now only `/lumenautotrader` (the short `/autotrader` was removed).

## 1.1.1
- Fix: a panel packet with a NaN interval could make every later save fail; it is now ignored, and saving no longer throws on bad values.
- Linking a lectern again keeps its interval and trades-per-cycle settings.

## 1.1.0
- Optional LumenUI panel (client side, LumenUI 0.4.0+): power, interval, trades per cycle, offer choice with icons, unlink. Opens on a plain right click on the lectern or with `/autotrader panel`; clients without LumenUI keep the action bar and commands.
- New packets `panel_v1` and `action_v1`; the server re-checks owner and distance on every action.

## 1.0.1
- Switching on and off is now sneak + right click on the lectern holding an emerald block (item configurable with `toggleItem`); a plain right click shows the status.
- You can pick one specific offer of the villager (`/autotrader trade`, with clickable list); the choice follows the offer if the villager's list changes.
- Interval in seconds and trades per cycle are configurable globally (`intervalSeconds`, `tradesPerCycle`, with `minIntervalSeconds` and `maxTradesPerCycle` as limits) and per lectern (`/autotrader set interval|trades`).

## 1.0.0
- First release: lectern auto-trader with an input chest, an output chest and a villager; right click to switch on or off; optional offer filter; per-player limits; English and Spanish messages.
