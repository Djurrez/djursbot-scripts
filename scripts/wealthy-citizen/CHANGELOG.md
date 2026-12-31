## 1.0.1
- Fixed: "Drop loot" could drop alch supplies, runes, gear and teleports. It now only drops known pickpocket loot (house keys, easy clue scrolls and scroll boxes) that is not in "Keep items".
- Fixed: banking could loop forever when alch supplies and necklaces left no free inventory slot for food; it now stops with a clear message.
- Fixed: "Keep items" now matches the start of the item name, so all easy clue scrolls and scroll boxes are kept.
- Fixed: the food search no longer picks a partial name such as Raw shark when Shark is gone from the bank.

## 1.0.0
- First version: pickpockets Wealthy citizens in the Bazaar of Civitas illa Fortis (Varlamore), with coin pouch detection for item 28822 and a 1250 ms action cooldown.
- AFK distraction mode: recognises the urchin distraction, clicks the distracted citizen once and lets the game auto-pickpocket for the ~24 s window.
- Hybrid stealing between distractions, or pure AFK waiting with an optional active fallback after X seconds without a distraction.
- Optional High Level Alchemy between distractions.
- Eats, wears and restocks Dodgy necklaces, banks for food and necklaces, opens coin pouches and can drop loot.
- Stops safely after repeated failed pickpockets or clicks without any result.
