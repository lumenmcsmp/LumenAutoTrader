# Changelog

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
