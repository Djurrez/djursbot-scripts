# Hosidius Fruit Stall

Steals fruit from the two Fruit Stalls in the house directly north of the magic trees in Hosidius (east of the Hosidius
market). There are no guard dogs there. Stalls have no stun mechanic, so every steal succeeds; the script detects
success from the inventory contents. It keeps stealing until the inventory is full (or the configured free-slot
threshold is reached) and then drops all fruit at once.

- **Stalls:** searches within the configured radius for Fruit Stalls with a `Steal-from` option, skipping decorative
  stalls, and only accepts the two fixed stalls of the house at `(1801, 3607)` and `(1795, 3607)` on plane 0 (live-game
  coordinates from the OSRS wiki). The market stalls with guard dogs can never be chosen, even when starting at the
  market.
- **One stall or both:** by default it stays at one stall and waits for the restock (about 2.4 s, with a 2.3 s safety
  margin from the click). With *Switch between both stalls* it alternates between the two stalls in the house for
  theoretically more xp/h.
- **Dropping:** enables shift-drop when available and drops all droppable fruit in one go with the safe default order.
  **Noted fruit is never dropped**, because noted items share the fruit's name; only unnoted fruit from the fruit list
  is dropped. If the click budget blocks drops, it waits and tries again. *Drop at free slots <=* drops earlier than a
  full inventory.
- **Strange fruit:** droppable by default. With *Keep strange fruit* it stays in the inventory and, when *Eat strange
  fruit* is also on, is eaten when run energy drops below the configured percentage (default 35%), restoring about
  30% energy. With *Keep strange fruit* off it is simply dropped and never eaten. The script also turns run on when
  energy is above 5% and run is off.
- **Safety:** stops when hitpoints drop to or below *Stop below HP %* (default 30%) or when the player is in combat
  (*Stop when in combat*, default on).
- **Keeping fruit:** *Keep this fruit* takes comma-separated fruit names that are never dropped.
- **Overlay:** phase, steals, level, xp, xp/h, energy and run state, free slots and status.

## Requirements
- Members account with **Thieving 25**.
- Stand in the house directly north of the magic trees in Hosidius, within the search radius (default 10 tiles) of the
  stalls.
- Free inventory space. No food is needed because the stalls cannot stun or hurt you.
- The script does not bank, buy or sell anything; it only steals and drops (or keeps) fruit.

## Options
- **Target level** - stop at this Thieving level (default 99).
- **Max steals** - safety limit: stop after this many steals (default 500000).
- **Switch between both stalls** - on = alternate between both stalls (theoretically more xp/h); off = stay at one
  stall and only wait for the restock (default off).
- **Search radius** - how many tiles around the player to look for a Fruit Stall (default 10).
- **Drop at free slots <=** - drop everything at once as soon as there are this many free slots or fewer. `0` = only
  when the inventory is completely full (default 0).
- **Stop below HP %** - stop when hitpoints drop to or below this percentage. `0` = never (default 30).
- **Stop when in combat** - stop when the player is interacting (in combat) with something (default on).
- **Keep strange fruit** - on = keep strange fruit and eat it for run energy; off = just drop it (default off).
- **Eat strange fruit** - on = eat kept strange fruit when run energy is low; only works when *Keep strange fruit* is
  also on (default on).
- **Eat below energy %** - eat strange fruit when run energy drops below this percentage (default 35).
- **Keep this fruit** - comma-separated names that are never dropped, e.g. `Golovanova fruit top` (default empty).

## Known limits
- Only the fruit in its fruit list is recognised and dropped; other items, and noted fruit, are left alone and can
  fill the inventory. If the inventory is full of items that must be kept, the script stops.
- The two house stalls are fixed to the live-game tiles `(1801, 3607)` and `(1795, 3607)` on plane 0. A private server
  with the stalls at other coordinates will report that no Fruit Stall was found.
- Strange fruit is only used for run energy; it is not eaten for hitpoints.
- No banking, selling or buying; you may need to clear kept fruit yourself.
- Status and log texts are in English only.

## Good to know
- **Tested** on a members account at the Hosidius fruit stalls on API 148 (DjuRSBot 0.6.3) on 4 and 11 December 2026:
  16 sessions across the versions up to v0.12, about 7.5 hours in total, reaching Thieving levels 27 to 53. The
  script compiles against the current SDK (API 257) and needs API 87 or newer. The 1.0.1 fixes pass the local
  compile and scan checks; in-game testing of 1.0.1 on API 257 is still to be done.
- **Stops by itself** after 10 failed stall clicks, 5 steal timeouts, no Fruit Stall within range for 8 seconds, stalls
  staying empty for 2 minutes, 5 failed drops, 5 failed strange fruit eats, when hitpoints drop to the HP limit, when
  the player is in combat, when the inventory is full of kept items, or when the target level or maximum number of
  steals is reached.
- If the stalls are not found, stand in the house directly north of the magic trees in Hosidius and restart; the log
  lists the stalls it found with their ids and options.
