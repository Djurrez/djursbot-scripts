# Pest Control

Plays Pest Control for Void Knight commendation points with melee, ranged or magic. It takes the gear for the chosen style
from your bank, boards the boat, kills the portals and starts again until you have enough points. You buy the rewards
yourself.

1. Hops to the Pest Control world, takes gear from the bank and puts it on.
2. Boards the highest boat your combat level allows.
3. In a game: waits at the portal whose shield can drop next, kills spinners first, then the portal, and fights nearby
   monsters when your activity gets low. It opens the gates it needs and can close them behind you.
4. After every game it checks that there is ammunition, or runes, for another one.

## Requirements
- Members account, combat level 40 or higher.
- Start at the Void Knights' Outpost (squire in Port Sarim).
- Gear for your style in the bank:
  - **Ranged:** a weapon and at least 80 pieces of ammunition. An Ava's device is worn if you have one.
  - **Magic:** a staff that can autocast, runes for at least 80 casts, and the standard spellbook.
  - **Melee:** a melee weapon.
- Nothing you need in the inventory: the script deposits everything at the bank.

## Options
- **Stop at points** - stop at this many commendation points (default 850: top, robe, gloves and one helm).
- **Maximum games** - stop after this many games (default 250).
- **Boat** - AUTO, NOVICE, INTERMEDIATE or VETERAN (default AUTO).
- **World** - 344 is the Pest Control world, 0 stays on the current world (default 344).
- **Combat style** - MELEE, RANGED or MAGIC (default RANGED).
- **Use an offensive prayer** - the best one for your style (default on).
- **Attack monsters below** - activity percentage at which it fights nearby monsters (default 40%).
- **Close gates behind you** - never when a teammate wants to pass (default on).
- **Choose gear for me** - off means fighting with what you wear; for magic, set autocast yourself (default on).
- **Melee weapon**, **Ranged weapon**, **Magic staff** - a name as in the bank, or empty for the best one.
- **Ammunition** - used with the ranged weapon you named, or empty for the best that fits.
- **Amount to take** - ammunition, or runes for this many casts (default 1000).
- **Maximum cost per shot** - it does not pick more expensive ammunition or spells itself (default 200 gp).

## Known limits
- One style for the whole session: it does not switch gear per portal.
- Does not buy gear, ammunition, runes or rewards.
- Does not repair barricades or gates, and does not defend the Void Knight.
- With **Choose gear for me** off it does not watch your ammunition or runes.
- Dying in a game is safe: you restart on the lander.
