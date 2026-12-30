# Vale Totems

Trains Fletching with the Vale Totems in Auburnvale (Varlamore). It walks the eight totem sites clockwise, builds,
carves and decorates each totem, and fletches the decorations while running to the next site. Every step is worked out
from the game state, so you can start it anywhere on the route, or halfway through a totem.

- **Logs:** oak, willow, maple, yew, magic or redwood. By default it uses the best logs your level allows and the bank has.
- **Decorations:** shortbows or longbows (unstrung) of the same wood; hiking staves for redwood.
- **Banking:** tops up on logs at the banks on the route, normally once every four totems.
- **Offerings:** claims the vale offerings at each site and keeps the stack in the inventory. It does not open them.
- **Ent trails:** steps on ent trails close to the route (optional).
- **Miniquest:** does the Vale Totems miniquest first if it is not finished yet.
- **Combat:** turns auto retaliate off and never fights.

## Requirements
- Members account with access to Varlamore.
- Fletching 20 for oak totems, 35 willow, 50 maple, 65 yew, 80 magic, 90 redwood.
- A knife, in the inventory or the bank.
- Logs in the bank, or coins to buy them. At least 5 logs per totem.
- Optional: strange fruit or energy potions in the bank. A ring of wealth or Varrock teleport tablet helps on buying trips.

## Options
- **Upgrade logs automatically** - use the best logs your Fletching level allows (default on). Off: always the logs below.
- **Logs** - the wood to use when automatic upgrading is off (default yew).
- **Use ent trails** - turn aside for ent trails near the route (default on). In one measured lap each, Fletching xp per
  hour was about 9% higher with this off, with nearly the same number of offerings.
- **Restock logs from the Grand Exchange** - buy logs when the bank runs out, or when a better type is unlocked (default on).
  Off: use only the bank and stop when it is empty.
- **Logs per purchase** - how many logs to buy at a time (default 600).
- **Most to spend per purchase** - cost limit for one purchase, not for the whole session (default 750,000 gp).
- **Restore run energy below** - eat strange fruit or drink an energy potion below this percentage, `0` = never (default 40).
- **Stop at level** - stop at this Fletching level, `0` = never (default 0).
- **Stop after totems** - stop after this many totems, `0` = no limit (default 0).

## Known limits
- **The Grand Exchange trip has not been tested in game yet**, including the automatic upgrade to better logs. Turn the
  restock option off if you do not want to try it.
- Tested in game with yew logs only. The numbers for the other woods come from game data and the wiki.
- Some ent trails give no bonus even when both flowers are stepped on; the script then carries on.
- No log basket and no fletching knife support; it uses a normal knife.
- Status and log texts are in English only.
