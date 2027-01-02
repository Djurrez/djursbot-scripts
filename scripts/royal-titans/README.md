# Royal Titans

Kills Branda the Fire Queen and Eldric the Ice King solo, with your own melee, ranged and magic gear. It loots the titan you
choose, restocks at the bank and goes back.

**You can die with this script.** Do not use it on a hardcore account, and do not bring items you cannot afford to lose.
Stay with it for the first few kills.

## Setting up your gear
1. Put on your **melee set**, with your ranged ammunition in the ammunition slot.
2. Put your **ranged switches, magic switches and special weapon** in the inventory. Other items can stay.
3. Turn on **Scan gear at the start** (tab Gear) and start the script. It fills in the lists, saves them, turns the option
   off and stops.
4. Open the settings again, check the lists and start the script.

You can also type the item names yourself, with the weapon first in every list.

## Requirements
- Members account that can enter the Royal Titans' lair.
- Prayer 43 for Protect from Melee. Without it the stomp does up to 26 damage.
- Magic 59 for both Blast spells. 75 is recommended, so a wave kills an elemental in one cast.
- Melee gear, a ranged weapon with ammunition, and a staff with runes (see below).
- In the bank: food and Prayer potion(4), and optionally Super combat potion(4) and Ranging potion(4). One kill takes about
  20 doses of prayer potion.
- For Ferox Enclave: a Ring of dueling and a teleport back. That is a charged Giantsoul amulet, Teleport to house **with your
  house in Rimmington**, or Falador teleport. Keep teleport tablets in the bank too: the script flees with those.

## Staff and runes
- **Twinflame staff:** set a wave as autocast yourself. One click then kills an elemental.
- **Any other staff:** the script casts from the spellbook, which is slower. One staff is enough for both elements.
- The script brings runes for the best Wave or Blast at your Magic level (Water Wave from 65, Fire Wave from 75) and leaves out
  what your staff provides. A steam battlestaff provides both fire and water.
- Tomes are not counted: the script still brings those runes.

## What it does
- **Phase 1:** attacks with melee when the titan is in reach, otherwise with ranged. Keeps away from walls.
- **Elementals:** kills them with the opposite element, the middle one of the group first.
- **Elemental Blast:** walks to the safe tile and stays there until the hits have landed.
- **Phase 2:** stays on the safe tile with ranged and waves. Melee between blasts is an option, off by default.
- **After a kill:** loots, and leaves when the supplies are too low for another kill.
- **Loot tracker:** the overlay shows the value of the loot this session, per hour, and the last loot. It starts again at zero
  when you restart the script. Untradeable items count as 0 gp.
- **Banking at Ferox Enclave:** bank, pool, and back with a teleport. It never walks through the Wilderness.
- **Fleeing:** leaves without food below the HP you set, or without prayer. Stops after fleeing 3 times without a kill.

## Options
- **Gear** - the gear scan, the lists, the special weapon, and repairing Moon gear at Bob in Lumbridge (off by default; 500 gp
  per lost charge, at most 1.5M per piece).
- **Combat** - target order, elementals, walls, phase 2, prayers, boosts and F-keys.
- **Survival** - when to eat, drink and flee, the emergency teleport, and the minimum supplies per kill.
- **Inventory** - what to bring per trip, and where to bank.
- **Buying** - buying supplies and gear at the Grand Exchange. Everything is off by default, and **Maximum spend** limits the
  total since the start of the script (default 2,000,000 gp).
- **Loot** - Loot, Sacrifice or Take pages, which titan to loot, and a number of kills to stop after.

## Known limits
- A blast that is missed costs 25 to 50% HP. This still happens now and then.
- Does not choose the attack style of your melee weapon: set it yourself (the titans are weak to crush).
- Does not charge the Giantsoul amulet and does not use thralls.
- With only 1 or 2 pieces of food left it can flee or stop earlier than you expect.
