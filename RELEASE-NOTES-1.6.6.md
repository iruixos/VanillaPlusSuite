# VanillaPlusSuite 1.6.6

![VanillaPlusSuite 1.6.6 Release](assets/releases/vanillaplussuite-1.6.6.png)

## One large chest for a full inventory

A full inventory now leaves **one double chest** on glowstone. Either half opens the same 54 slots. Up to 27 stacks fit in a single chest. Larger drops use pairs, with a single chest at the end if needed.

## Read the copper

| At death · Copper | 24 hours · Exposed |
| :---: | :---: |
| ![Fresh copper double chest with one latch](assets/death-chests/copper.png) | ![Exposed copper after 24 hours](assets/death-chests/exposed.png) |
| **48 hours · Weathered** | **72 hours · Oxidized and public** |
| ![Weathered copper after 48 hours](assets/death-chests/weathered.png) | ![Fully oxidized public chest after 72 hours](assets/death-chests/oxidized.png) |

The first three stages are private. Both halves change together based on **real time since death**. Time away from the server counts. The chest catches up when its chunk loads, even with random ticks switched off.

## Choose what to take

During the first 72 hours, only the owner can recover items. Right-click the chest or its glowstone.

- **Standing** recovers everything that fits and restores worn gear to free equipment slots.
- **Sneaking** opens a recovery screen. Left-click a stack to take it or right-click for half, rounded up. Items go into your inventory. Anything that doesn't fit stays in the chest. You can't deposit items.

| After opening the recovery screen | After taking half the diamonds and the pickaxe |
| :---: | :---: |
| ![Nine diamonds, a pickaxe and the player's other drops above an empty inventory](assets/death-chests/recovery.png) | ![Five diamonds and a pickaxe in the hotbar, with four diamonds left in the chest](assets/death-chests/selected.png) |

## After 72 hours

The recovery screen closes at expiry. **Everyone with access, including the owner, gets the normal chest screen** whether standing or sneaking. Opening it leaves your inventory untouched. Take or deposit items as usual.

![The public Large Chest with the same four diamonds remaining and the player's hotbar unchanged](assets/death-chests/public.png)

## Updating from 1.6.5

Existing graves keep their original deadlines. The suite joins eligible adjacent singles when both still belong to the same grave. It checks protection, locks and viewers first. Items already taken from a public chest stay taken.

Back up the worlds, player data and plugin data together. Use Courier or stop Paper and replace the old pair with `vanillaplussuite-1.6.6.jar` and `vanillaplussuite-1.6.6.jar.sig`. Keep your existing configuration and `death-chests/` directory. Start Paper and confirm the version. No new settings are required.

Paper 26.4.1 · Java 25 · [Death chest guide](README.md#death-chests) · [Source tag](https://github.com/iruixos/VanillaPlusSuite/tree/release-1.6.6)
