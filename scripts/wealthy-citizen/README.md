# Wealthy Citizen

Pickpockets Wealthy citizens in the Bazaar of Civitas illa Fortis (Varlamore). It is built around the Varlamore
mechanics: Wealthy citizen coin pouches have item ID 28822 and are not recognised by `Bank.COIN_POUCH`, so the script
finds and opens them itself. An optional urchin distraction mode clicks the distracted citizen once and lets the game
auto-pickpocket for the whole window (100% success, no stun). High Level Alchemy can fill the waiting time between
distractions.

- **Active:** clicks a nearby Wealthy citizen with "Pickpocket", waits for xp or an inventory change, and recognises the
  4 s stun from chat.
- **AFK distraction (default):** watches chat for *"You notice an urchin distract a wealthy citizen nearby."* Then it
  finds the distracted citizen (emote 857/865, the "What's all the commotion about?" overhead text, or standing next to
  the urchin Leo/Julia/Aurelia), walks to it, clicks it once and lets auto-pickpocket run until the ~24 s window ends.
  It only clicks again if xp and loot stop for more than 2.6 s (for example after opening coin pouches).
- **Hybrid (default):** keeps stealing actively between distractions and switches to auto-pickpocket when one starts.
- **Pure AFK:** turn *Keep pickpocketing between distractions* off. One click per ~90 s, with no food or necklace use.
  *Go active after X s without distraction* falls back to active stealing if no distraction was seen for that long
  (120-150 works well; `0` = never).
- **High alchemy:** in AFK mode, casts High Level Alchemy on the configured item between distractions and stops
  immediately when a distraction starts. The bank keeps the alch item, nature runes and fire runes.
- **Coin pouches:** opens them at the configured count (default 28) with `Open-all` and falls back to `Open`. It also
  opens them during a distraction so the auto-pickpocket does not stall at the pouch limit.
- **Food and necklaces:** eats below the configured HP, equips a Dodgy necklace, and banks to restock food and
  necklaces. There is no Grand Exchange trip: if the bank has no Dodgy necklaces, it warns once and continues without.
- **Loot:** dropping is off by default. With *Drop loot* on, only known pickpocket loot (house keys, easy clue scrolls
  and scroll boxes) that is not in *Keep items* is dropped when the inventory fills up. Gear, alch supplies, runes,
  teleports, food, coins, pouches and necklaces are never dropped.
- **Overlay:** phase, steals, level, xp and xp/h, HP and food, necklaces, pouches, alch status, mode, tile, bank trips
  and the stop reason.

## Requirements
- Members account with access to Varlamore; on the live game you need Children of the Sun to enter Civitas illa Fortis.
- Thieving 50.
- Food in the inventory or bank (Sharks by default). Pure AFK mode takes no damage, so food is optional there.
- Optional: Dodgy necklaces for fewer stuns and less damage.
- Optional for high alchemy: Magic 55, the standard spellbook, nature runes and fire runes (or a fire staff), and the
  alch item in the inventory.

## Options
### General
- **NPC names** - comma-separated NPC names to pickpocket (default `Wealthy citizen`).
- **Pickpocket tile** - tile to walk to before stealing, as `x,y` or `x,y,plane`. Empty or `off` = never walk
  (default `1680,3107`, the Bazaar next to Leo).
- **Search radius** - how many tiles around the player (or the urchin) to look for the NPC (default 8).
- **Target level** - stop at this Thieving level (default 99).
- **Max steals** - safety limit: stop after this many successful steals (default 500000).
- **Stun wait (ms)** - wait after a failed pickpocket, counted from the click. A Wealthy citizen stuns for 4000 ms
  (default 4000).
- **Action cooldown (ms)** - minimum time between pickpocket clicks. A pickpocket is allowed again after 2 ticks
  (1200 ms) (default 1250).

### Distraction
- **AFK distraction mode** - on = use the urchin distraction; off = always steal actively without distraction detection
  (default on).
- **Keep pickpocketing between distractions** - only in AFK mode: on = keep stealing actively while waiting for the
  next distraction (hybrid); off = wait quietly between distractions (default on).
- **Go active after X s without distraction** - only in AFK mode with the option above off: start stealing actively
  after this many seconds without a distraction. `0` = never (default 0).

### High alchemy
- **High alch while waiting** - only in AFK mode: alch between distractions instead of stealing actively while the
  supplies last (default on).
- **Alch item** - exact item name to alch (default `Yew longbow`).
- **Alch noted too** - only enable if your server allows alching noted items; in normal OSRS noted items cannot be
  alched (default off).

### Food and banking
- **Eat below HP %** - eat food when HP drops below this percentage. `0` = never eat (default 55).
- **Auto-bank when out of food** - walk to the nearest bank, deposit loot, restock food and return to the pickpocket
  tile when the food runs out (default on).
- **Food from bank** - exact food name to withdraw, e.g. `Shark` or `Jug of wine`; multiple names separated by commas.
  Empty = the food you started with. If none of the named foods are in the bank, the best food in the bank is used;
  partial names are not matched, so `Shark` never picks `Raw shark` (default `Shark`).
- **Food to restock to** - fill up to this many food items after a bank trip. `0` = fill every free slot (default 8).
- **Dodgy necklace target** - keep this many Dodgy necklaces on you (one is worn); the script banks to restock when
  they run out. `0` = no automatic restocking (default 15).
- **Stop without food** - only when auto-banking is off: stop when HP drops below the eat threshold and no food is left
  (default on).
- **Wear Dodgy necklace** - automatically equip a Dodgy necklace from the inventory (default on).

### Loot
- **Open coin pouches at** - open coin pouches automatically when you carry this many. `28` is the default limit; with
  the Ardougne diary it can be 56, 84 or 140. `0` = never open automatically (default 28).
- **Drop loot** - drop known pickpocket loot when the inventory fills up; off = keep house keys and clues and bank them.
  Only house keys, easy clue scrolls and scroll boxes can be dropped, and only when they are not in *Keep items*
  (default off).
- **Drop at free slots <=** - drop loot as soon as there are this many free slots or fewer. `0` = only when the
  inventory is completely full (default 0).
- **Keep items** - comma-separated item names that are never dropped; an item is kept when its name starts with one of
  these names (default `Clue scroll (easy),Scroll box (easy),House keys`).

## Good to know
- **Tested** in the Bazaar of Civitas illa Fortis (world 445) on a members account with API 257 (DjuRSBot 0.6.15).
  The distraction target was followed with the distracted citizen walking to the urchin, and up to ~19 automatic
  pickpockets per distraction were measured there.
- **Steal count** is worked out from Thieving xp / 96, so the automatic pickpockets during a distraction count too. If
  your server gives different xp per steal, the counter and the overlay will differ; the rest works on xp and inventory
  detection.
- **Distraction window** is fixed at 24 s (the wiki maximum). A shorter or longer distraction on your server costs at
  most some waiting time or one extra click.
- **Chat messages:** the script expects the normal OSRS messages for the distraction, failed pickpockets
  ("fail" + "pick"/"pocket", or "stunned"), the distraction being missed ("sweaty" + "citizen") and an unreachable NPC
  ("can't reach"). On a private server with other messages it falls back to the 3 s click timeout and can be slower.
- **Unreachable NPCs:** after "I can't reach that!" the NPC is skipped for 6 minutes in active mode (5 s during a
  distraction), and NPCs that the API Reach layer marks as unreachable are not clicked.
- **Stops by itself** after 12 failed pickpockets in a row, 12 clicks in a row without any xp, loot or chat result, 5
  failed coin pouch opens, 5 failed drops, 3 failed eats or 3 failed bank visits. High alchemy is disabled after 5
  failed clicks.
- **No Grand Exchange** restocking; put food and necklaces in the bank beforehand.
- Status and log texts are in English only.
