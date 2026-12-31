# Rogues' Den Cooker

Cooks raw fish and meat on the everlasting fire next to Emerald Benedict in the Rogues' Den, under The Toad and Chicken
in Burthorpe. The banker and the fire are one tile apart, so banking and cooking need no walking at all.

- **Food:** picks the best cookable raw food from the inventory or bank automatically, or uses the raw item you set.
  Cooked food is never chosen, and `Lobster` is looked up as `Raw lobster`.
- **Travel:** teleports to Burthorpe with a games necklace (inventory, equipped or from a nearby bank), walks to the
  trapdoor behind the bar and enters the den. Without a necklace the walker tries to get there, optionally using
  teleports.
- **Banking:** clicks Emerald Benedict to bank; the bank chest and `Bank.open()` are only fallbacks. Keeps games
  necklaces, coins, platinum tokens and the rune pouch.
- **Cooking:** uses the raw food on the fire, or clicks the `Cook` option when the fire has one, handles the
  "How many would you like to cook?" interface (All, Make/Cook, with keyboard fallbacks), and closes level-up windows.
- **Stops** at the target Cooking level, after the maximum number of cooking attempts, when the bank has no cookable raw
  food left, or after repeated failures.
- **Overlay:** status, chosen food, cooked and burnt counts, bank trips, Cooking level and xp, xp/h and location.
- **Diagnose only:** logs nearby NPCs, objects, inventory and interfaces without cooking, to check names and options on
  a private server.

## Requirements
- Members account. No quest or skill requirement to enter the Rogues' Den.
- Raw fish or meat in the bank (or inventory). The script does not buy or fish anything.
- The Cooking level for the food you use (for example 40 for lobster, 80 for shark).
- Optional: a games necklace. Without one the walker tries to walk to Burthorpe.

## Locations (live game)
- Trapdoor: `(2905, 3537)`, plane 0, object 7257, option `Enter`.
- Games necklace: teleports to Burthorpe at about `(2899, 3553)`.
- Emerald Benedict: `(3042, 4972)`, NPC 3194, options `Talk-to` / `Bank` / `Collect`.
- Everlasting fire with `Cook` option: `(3043, 4973)`, plane 1, object 43475.
- Older fire (no `Cook` option): object 26185 at `(3048, 4962)`.

## Options
- **Raw food** - exact raw item name (e.g. `Raw lobster`) or `auto`. `Lobster` is looked up as `Raw lobster`; cooked
  food is never chosen. With `auto` the script takes the highest-level raw food in the bank that your Cooking level
  allows, and never picks raw karambwan (default `auto`).
- **Banker** - name of the banker; in the Rogues' Den that is `Emerald Benedict` (default `Emerald Benedict`).
- **Target level** - stop once this Cooking level is reached, after the current inventory (default 99).
- **Max to cook** - stop after this many cooking attempts. `0` = unlimited (default 0).
- **Per bank trip** - raw food to take per bank trip. `0` = as many as fit in the inventory (default 0).
- **Use games necklace** - teleport to Burthorpe with a games necklace when you are not in the Rogues' Den yet
  (default on).
- **Walker teleports** - let the walker use teleport spells or items too when there is no games necklace (default on).
- **Stop when bank is empty** - stop when there is no cookable raw food left in the bank. Off = wait 10 seconds and
  check the bank again (default on).
- **Diagnose only** - log nearby NPCs, objects, inventory and interfaces for 4 seconds; does not cook (default off).

## Good to know
- **Tested** on a members account in the Rogues' Den on API 148 (DjuRSBot 0.6.3) on 11 and 12 December 2026, in
  several sessions from a few minutes to multi-hour runs, reaching Cooking levels 56 to 73. The script compiles
  against the current SDK (API 257) and needs API 114 or newer.
- **Cooking on a fire** burns more food than a range. Cooking gauntlets help, but the script does not equip them.
- **Stops by itself** after 5 failed bank opens, 5 failed withdrawals, 3 cooking attempts in a row without progress,
  5 failed cooking starts, 5 travel failures or 10 failures to reach the cooking spot.
- **Private servers:** the script searches by name and options first (the banker name or an NPC with option `Bank`; a
  fire, range, stove or vent with preference for a `Cook` option; a trapdoor with `Enter`, `Climb-down` or `Open`). Turn on
  *Diagnose only* and check the `DIAG`, `NPC`, `OBJ` and `INV` lines in the log if something is not found.

## Known limits
- Only fires, ranges and stoves with a name containing fire/range/stove/cook/vent or a `Cook` option are supported; no
  ovens or other cooking interfaces.
- `Raw karambwan` is not picked automatically because it is cooked one at a time. You can set it explicitly.
- The script banks cooked food and burnt food; it does not sell anything.
- Status and log texts are in English only.
