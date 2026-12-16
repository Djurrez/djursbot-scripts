# Prayer - Libation bowl

Trains Prayer with blessed bone shards at the libation bowl in the Teomat (Varlamore). It turns all chosen bones from
your bank into shards first, and then makes bank trips with jugs of wine until every shard is sacrificed.

1. **Buying (optional):** bones, and the jugs of wine, chisel, sunfire splinters and pestle and mortar you are missing.
2. **Bones:** takes all bones noted, has Virilis un-note them (10 coins each), blesses them on the exposed altar and
   breaks them with a chisel.
3. **Wine:** takes all shards and an inventory of wine, blesses the wine, fills the libation bowl (1 jug = 400 shards)
   and sacrifices the shards.
4. **Prayer points:** restores them at the Shrine of Ralos when they run out.
5. Goes back to the bank for more wine and stops when the bones and shards are used up.

## Requirements
- Members account with Prayer 30 (Prayer 70 for superior dragon bones).
- The quest Children of the Sun. Twilight's Promise is recommended: the quetzal then brings you close to the Teomat.
- Bones or blessed bone shards in the bank, or coins to buy bones.
- 10 coins per bone for Virilis.
- Nothing you need in the inventory: the script deposits everything at the bank and drops empty jugs.

## Options
- **Bones** – which bones to use, and to buy if buying is on (default Big bones).
- **Second type of bones** – another type to use from the bank (default None).
- **Stop at level** – stop once Prayer reaches this level, `0` = until everything is used (default 0).
- **Buy bones** – buy the first type of bones on the GE, once per start, when the bank is nearly out of them
  (default off).
- **Bones to buy** – how many (default 500).
- **Buy supplies** – buy missing wine, chisel, splinters and pestle and mortar (default on).
- **Keep coins in bank** – cost limit: nothing is bought when the estimated price would leave fewer coins than this
  (default 100,000).
- **Use sunfire wine** – 2 sunfire splinters per jug, 6 instead of 5 xp per shard (default off).

## Known limits
- Does not do any quests.
- The cost limit uses guide prices with a 25% margin; the real price can differ.
- Blessed or sunfire wine that is put back in the bank is not used again.
