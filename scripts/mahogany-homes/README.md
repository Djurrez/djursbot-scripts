# Mahogany Homes

Plays Mahogany Homes contracts for Construction xp. On the first run it buys everything it needs on the Grand
Exchange (planks, steel bars, hammer, saw and teleport tablets), keeps the loadout topped up from the bank, then takes
contracts and repairs the client's furniture until the chosen stop level.

- **Route:** Beginner contracts from level 1, Novice from level 20. Adept and Expert are not used.
- **Travel:** uses teleport tablets when it has them and otherwise walks with the walker. Ardougne is reached with a
  charged skills necklace (Fishing Guild) when the account does not have Plague City, because the Ardougne tablet
  needs that quest.

## Requirements
- Members account.
- Coins in the bank for planks, bars and tablets (the script buys on the GE). A chain of teleport items is optional:
  the script walks when a tablet is missing instead of stopping.
- Nothing in the inventory; the script arranges its own tools and supplies.

## Options
- **Stop at level** – stop once Construction reaches this level (default 50).
- **Max contract tier** – `1` = Beginner only, `2` = Beginner + Novice (default 2).
- **Planks target in bank** – planks of the current tier to keep after a GE trip (default 100).
- **Bars target** – steel bars to keep after a GE trip (default 20).
- **Tablets per city** – teleport tablets per city to keep (default 8).
- **Keep coins in bank** – never spend below this many coins on the GE (cost limit, default 50,000).
- **Max contracts** – stop after this many contracts, `0` = until the stop level (default 0).
- **Debug log** – extra log lines for troubleshooting (default off).

## Known limits
- Only Beginner and Novice contracts.
- Repairs use the plank type of the chosen tier; if the bank runs out it buys more on the GE.
- No support for other Mahogany Homes rewards (plank sack, Hosidius favour bonuses) beyond what the contracts give.
