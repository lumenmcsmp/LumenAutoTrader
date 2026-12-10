# Changelog

## 1.0.1
- Switching on and off is now sneak + right click on the lectern holding an emerald block (item configurable with `toggleItem`); a plain right click shows the status.
- You can pick one specific offer of the villager (`/autotrader trade`, with clickable list); the choice follows the offer if the villager's list changes.
- Interval in seconds and trades per cycle are configurable globally (`intervalSeconds`, `tradesPerCycle`, with `minIntervalSeconds` and `maxTradesPerCycle` as limits) and per lectern (`/autotrader set interval|trades`).

## 1.0.0
- First release: lectern auto-trader with an input chest, an output chest and a villager; right click to switch on or off; optional offer filter; per-player limits; English and Spanish messages.
