# Nightmare Zone

Earns Nightmare Zone reward points in customisable hard rumbles, for example to imbue rings, a salve amulet or a slayer
helmet. You choose the gear: ranged, melee (Dharok's set for example, which hits hardest at 1 HP) or magic. The script never
buys the imbue itself: you do that at the rewards chest.

1. **Start phase:** melee bosses only, with Protect from Melee, prayer potions, boost potions and some food. It leaves
   the dream as soon as you have enough points for the first load of potions.
2. **Absorption phase:** buys overloads and absorptions with points, takes them from the barrels, and fights at 1 HP with
   an overload active. When the absorptions run out it leaves, buys new ones and starts the next dream.
3. Stops at the number of points you chose, or after the maximum number of dreams.

## Requirements
- Members account with enough quests done to use the Nightmare Zone, and the bosses listed below unlocked.
- Prayer 43 for the start phase.
- Hitpoints above 50 for overloads.
- **Coins in Dominic's coffer:** 26,000 per dream. Put them in yourself; the script never does.
- **Your own gear already on**, with ammunition or an autocast spell if you need it, and the attack style you want set. The
  script fights with what you wear and changes neither. With ranged, an Ava's device saves ammunition.
- **Ice gloves on** in the absorption phase if you fight Fareed with ranged or melee.
- In the bank for the start phase: Super restore(4) or Prayer potion(4), and optionally food and boost potions
  for your weapon: Super combat potion(4), Ranging potion(4) or Magic potion(4).
- In the bank for the absorption phase: a Locator orb or Dwarven rock cake, and one prayer potion for Rapid Heal.
- Nothing you need in the inventory: the script deposits everything at the bank.

## Bosses
The game remembers which bosses you switched on. The first time in each phase the script waits in the boss menu, shows
the list and lets you set them and accept. After that it accepts the menu itself.

- **Start phase:** Count Draynor, King Roald, The Kendal, Me, Skeleton Hellhound, Tree spirit, Khazard warlord, Bouncer,
  Black demon, Jungle Demon.
- **Absorption phase:** the same, plus The Inadequacy, The Everlasting, The Untouchable, Dessous, Damis, Fareed, Kamil,
  Nezikchened. Leave the four Desert Treasure I bosses on: without them you get far fewer points.

## Options
- **Stop at points** - stop at this many reward points (default 650,000).
- **Maximum dreams** - cost limit, 26,000 coins per dream (default 8).
- **Phase** - AUTO, or always START or ABSORPTION (default AUTO).
- **Accept the bosses right away** - do not wait for you to set the bosses (default off).
- **Take power-ups** - Zapper and Recurrent damage, never Ultimate force (default on).
- **Use an offensive prayer** - the best one for your weapon, in the start phase (default on).
- **Eat below** - in the start phase (default 45%).
- **Refill absorption below** - then drinks up to about 900 (default 250).
- **Prayer potions**, **Boost potions**, **Food**, **Amount of food** - supplies for the start phase (default 14, 3,
  Shark and 6).
- **Overloads**, **Absorptions** - potions per dream in the absorption phase (default 6 and 14, which costs 92,000 points
  if you have none left).

## Known limits
- Does not set the bosses for you, put coins in the coffer, change your gear or buy the imbues.
- Stops when no points came in for 5 minutes, for example when your ammunition is gone or your gear is broken. It does not
  repair Barrows gear.
- Dying in a dream is safe, but it ends that dream.
