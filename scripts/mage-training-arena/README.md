# Mage Training Arena

Earns pizazz points in all four rooms of the Mage Training Arena and spends them on the reward you choose. The points
are kept by the game, so you can stop and start the script whenever you like.

1. **Points and bank:** reads your points in the lobby and checks the bank for what you already own.
2. **Runes:** takes the runes and an elemental staff for the next room, and buys what is missing (optional).
3. **Telekinetic:** recognises which of the ten mazes it is in and solves it with the shortest route.
4. **Alchemist:** works out which cupboard holds the item worth 30 coins and alchs it.
5. **Graveyard:** turns bones into bananas (or peaches when unlocked), eats them when needed and deposits the rest.
6. **Enchantment:** enchants the bonus shape and dragonstones and deposits the orbs.
7. **Reward:** buys it from the Rewards Guardian, takes your own weapon back and stops.

## Requirements
- Members account with Magic 33 for all rooms (Telekinetic Grab). Magic 55 for High Level Alchemy is much faster in the
  Alchemist room, and a higher enchant spell gives more points per shape.
- The standard spellbook.
- Runes in the bank, or coins to buy them.
- Nothing you need in the inventory: the script deposits everything at the bank in the arena.

## Options
- **Save for** – the reward (default Rune pouch). For a wand the lower wands you don't have yet are included.
- **Buy the reward** – off = only earn the points and stop (default on).
- **Own points** – with *Save for* on "Own points (buy nothing)": a total per room, `0` = skip that room.
- **Use staffs** – wields a staff of air, fire, earth or water (or a battle/mystic staff) per room (default on).
- **Buy missing staffs** – buys the basic elemental staffs on the GE (default on).
- **Buy runes** – buys all runes that are still needed on the GE (default on).
- **Keep coins in bank** – cost limit: nothing is bought when the estimated price would leave fewer coins than this
  (default 100,000).
- **Eat below** – eats in the Graveyard below this percentage of hp and goes on until 15% above it (default 60%).

## Good to know
- **Graveyard:** falling bones keep hurting you, also when nothing happens. The script leaves the room before it stops
  because of an error and before a long break, and logs out if it is stopped while inside. According to the wiki a
  death there is safe, but it costs points.
- Enchantment is played last, because the spellbook stays in the enchant menu afterwards. If you start the script with
  that menu open and it can't go back by itself, set the spellbook back to the main menu.

## Known limits
- The cost limit uses guide prices with a 25% margin; the real price can differ.
- Low Level Alchemy (below Magic 55) and Bones to Peaches are supported but not tested.
