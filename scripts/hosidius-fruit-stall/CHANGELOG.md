## 1.0.1
- Fixed: noted fruit is never dropped; only unnoted fruit from the fruit list can be dropped.
- Fixed: only the two fixed Fruit Stalls of the Hosidius house at (1801, 3607) and (1795, 3607) are used, so the market stalls with guard dogs can no longer be chosen.
- Added: stops when hitpoints drop to the configured "Stop below HP %" limit or when the player is in combat.
- Fixed: strange fruit is only eaten when "Keep strange fruit" is enabled.

## 1.0.0
- First version: steals fruit from the two Fruit Stalls in the Hosidius house (directly north of the magic trees) and drops the whole inventory at once, with an optional free-slot threshold.
- Stays at one stall and waits for the restock by default, or alternates between both stalls.
- Optionally keeps strange fruit, eats it for run energy when energy is low, and turns run on.
- Can keep chosen fruit names out of the drop.
- Stops safely after repeated click, steal, drop, eat or empty-stall failures.
