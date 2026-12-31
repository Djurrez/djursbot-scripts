# Hosidius Fruit Stall

Steals fruit from the two Fruit Stalls in the house directly north of the magic trees in Hosidius (east of the Hosidius
market). There are no guard dogs there. Stalls have no stun mechanic, so every steal succeeds; the script detects
success from the inventory contents. It keeps stealing until the inventory is full (or the configured free-slot
threshold is reached) and then drops all fruit at once.

- **Stalls:** searches within the configured radius for Fruit Stalls with a `Steal-from` option, skipping decorative
  stalls. It only uses the stalls in the same house (same y and plane, within 10 tiles), so the market stalls with
  guard dogs are never chosen.
- **One stall or both:** by default it stays at one stall and waits for the restock (about 2.4 s, with a 2.3 s safety
  margin from the click). With *Switch between both stalls* it alternates between the two stalls in the house for
  theoretically more xp/h.
- **Dropping:** enables shift-drop when available and drops all droppable fruit in one go with the safe default order.
  If the click budget blocks drops, it waits and tries again. *Drop at free slots <=* drops earlier than a full
  inventory.
- **Strange fruit:** droppable by default. With *Keep strange fruit* it stays in the inventory and is eaten when run
  energy drops below the configured percentage (default 35%), restoring about 30% energy. The script also turns run
  on when energy is above 5% and run is off.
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
- **Keep strange fruit** - on = keep strange fruit and eat it for run energy; off = just drop it (default off).
- **Eat strange fruit** - on = eat kept strange fruit when run energy is low (default on).
- **Eat below energy %** - eat strange fruit when run energy drops below this percentage (default 35).
- **Keep this fruit** - comma-separated names that are never dropped, e.g. `Golovanova fruit top` (default empty).

## Known limits
- Only the fruit in its fruit list is recognised and dropped; other items are left alone and can fill the inventory.
  If the inventory is full of items that must be kept, the script stops.
- Strange fruit is only used for run energy; it is not eaten for hitpoints.
- No banking, selling or buying; you may need to clear kept fruit yourself.
- Status and log texts are in English only.

## Good to know
- **Tested** on a members account at the Hosidius fruit stalls on API 148 (DjuRSBot 0.6.3) on 4 and 11 December 2026:
  16 sessions across the versions up to v0.12, about 7.5 hours in total, reaching Thieving levels 27 to 53. The
  script compiles against the current SDK (API 257) and needs API 87 or newer.
- **Stops by itself** after 10 failed stall clicks, 5 steal timeouts, no Fruit Stall within range for 8 seconds, stalls
  staying empty for 2 minutes, 5 failed drops, 5 failed strange fruit eats, when the inventory is full of kept items,
  or when the target level or maximum number of steals is reached.
- If the stalls are not found, stand in the house directly north of the magic trees in Hosidius and restart; the log
  lists the stalls it found with their ids and options.
