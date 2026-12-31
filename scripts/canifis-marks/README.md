# Canifis Marks + Alch

Runs the Canifis rooftop agility course and uses the 3-minute mark of grace cooldown to collect more marks: it waits
at the final jump (off the bank roof) until the cooldown has passed, optionally casts High Level Alchemy while
waiting, and only then makes the last jump so that jump rolls the 2/3 mark chance again.

## How the mark timer works
- The "3 minutes" is **not** a despawn timer. A mark of grace stays on the ground for **10 minutes**. The 3 minutes is
  the **spawn cooldown**: after a spawn, it takes 3 minutes before the next completed lap can roll a mark.
- On Canifis the chance per completed lap is **2/3** (1/3 on most other rooftops).
- The cooldown works in **whole minutes**. If a lap finishes at `02:15:30`, the next chance starts at the first tick
  of minute `05:15`, not at `05:15:30`. The script therefore rounds back to the start of the minute in which the spawn
  lap finished.
- The timer runs from the **spawn** (completing the lap), not from picking up the mark, and keeps running while logged
  out or hopping worlds.
- The 20-level penalty does not apply on Canifis (a coding error), so the chance stays the same above level 60.
- Only **Gap 3** can fail: 88.28% at level 40, rising linearly to 100% at level 64. A failed jump does not complete
  the lap and does not roll.

The most efficient route is: after a spawn, run the lap up to the final jump, wait there until the cooldown is over
(alching in the meantime), make the final jump to complete the lap and roll, pick up the mark on success, or run a
full lap straight away on a miss. This cuts a normal lap after the cooldown down to a single jump.

## What the script does
- Climbs the Tall tree and follows the obstacle sequence (Gap 1, Gap 2, Gap 3, Gap 4, pole-vault, Gap 5, Gap 6) by
  object id and tile, recognising success from xp or a plane change.
- Waits at the final jump until the cooldown is over (or, with waiting off, only when another full lap no longer
  fits), and alches during the wait.
- Recognises marks on the ground across the whole course, rounds the next roll to the start of the spawn minute plus
  3 minutes (with a 1 second safety margin), and picks up reachable marks.
- Stops at the configured number of marks (default 260 = a full graceful set), at the maximum number of laps, or with
  a clear reason when something keeps failing.
- Shows phase, laps, marks, picked up marks per hour, spawns, cooldown, alchs, alch stock, Agility level and xp and
  the status in the overlay.
- Has a **Diagnose** mode that logs the player position, nearby course objects and marks without clicking.

## Requirements
- Members account with **Agility 40** and **Priest in Peril** completed.
- Start at the **Canifis bank / Tall tree** (within 45 tiles of the tree on plane 0).
- For alching: **Magic 55**, the standard spellbook, nature runes and fire runes (or a fire staff), and alchable
  items. The default alch item is `Yew longbow`.
- Yew longbows must be **unnoted**: noted items cannot be alched in normal OSRS and are skipped automatically. They
  also do not stack, so 24 longbows are gone in about 72 seconds of alching; a stackable item is more practical for
  long sessions.
- The script does not bank and does not buy food or runes; bring enough supplies. At low Agility Gap 3 can still
  fail, so consider taking food.

## Options
- **Stop at marks** - stop when the inventory holds this many marks (a full graceful set = 260). `0` = never
  (default 260).
- **Max laps** - safety limit: stop after this many completed laps (default 10000).
- **Wait for cooldown** - on = wait at the final jump until the 3-minute cooldown has passed (maximum marks). Off =
  only wait when another full lap no longer fits (more Agility xp, slightly fewer marks) (default on).
- **Start cooldown (sec)** - if you picked up a mark just before starting, enter about `180`. `0` = unknown; the script
  synchronises after the first spawn (default 0).
- **Alch while waiting** - cast High Level Alchemy during the idle time at the final jump (default on).
- **Alch item** - exact item name to alch, e.g. `Yew longbow`. Empty = no alching (default `Yew longbow`).
- **Alch noted too** - only enable this if your server allows alching noted items; on normal OSRS it does not
  (default off).
- **Diagnose** - logs the player position and nearby objects and marks; does not click. Useful to check the zones
  (default off).

## Good to know
- **Tested** on a members account on the Canifis rooftop on API 148 (DjuRSBot 0.6.3) on 4, 5 and 10 December 2026,
  in 11 sessions from under a minute to almost 4 hours, about 14.5 hours in total, reaching Agility levels 52 to 57.
  The script compiles against the current SDK (API 257) and needs API 77 or newer.
- **Alching checks:** the script checks the spellbook, runes/staff and the item before casting, and treats mark of
  grace, graceful pieces and nature/fire runes as unsafe alch items. After each cast it checks for Magic xp or the
  item disappearing; three failed casts (for example noted items on a server that does not allow them) disable
  alching and the script keeps waiting without it.
- **Stops by itself** after 8 failed Tall tree searches, 5 failed tree clicks/climbs, 6 failed obstacle lookups,
  options or results, 5 failed mark pickups, 15 seconds of walking towards the tree or an obstacle without arriving,
  or when the player stays in an unknown zone for more than 5 seconds.

## Known limits
- Only the Canifis rooftop course is supported; the obstacle ids, tiles and zones are specific to that course.
- Gap 3 can fail below Agility 64; the script retries, but a failed jump costs time and may cost health.
- The script banks nothing and sells nothing. Marks stay in the inventory until you stop or reach the target.
- Noted items cannot be alched on normal OSRS; the "Alch noted too" option is only for servers that allow it.
- Status and log texts are in English only.

## Sources
- OSRS Wiki: Mark of Grace, Canifis Rooftop Course, Gap (Canifis Rooftop Course), Pole-vault (Canifis Rooftop
  Course), Tall tree.
