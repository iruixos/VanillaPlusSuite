# VanillaPlusSuite 1.6.0

![VanillaPlusSuite 1.6.0 Release](https://raw.githubusercontent.com/iruixos/VanillaPlusSuite/51a0ab8969590346fff0e500d0f732705ee9d015/assets/releases/vanillaplussuite-1.6.0.png)

This main release targets **Minecraft Java Edition 26.4.1**, **Paper 26.4.1 build 88 beta** and **Java 25**. It includes the changes since the 1.5.8 download and the local 1.5.13 build.

## Before installing

Stop Paper. Back up the worlds, player data and complete VanillaPlusSuite directory together. Replace the previous JAR with `vanillaplussuite-1.6.0.jar` and keep the data directory. Start Paper and review the log. Existing configuration values, issued items and valid death records carry over.

## Death chests

- A chest that has gone public stays public after a clock correction. Claims use the actual items left in the chests, including overflow, so previously collected items stay collected.
- The owner still has 72 real hours. Right-click the chest or its glowstone to recover what fits. `/vps recover` lists chest locations and retries inventory returns. Disabling new graves leaves earlier recoveries available.
- The loader reports incomplete records, malformed item data and invalid chest locations by filename. It preserves the original file. Investigate the logged file before attempting recovery. Restore world, player and plugin data from the same backup.
- Servers configured for holograms get a warning and two waxed signs when DecentHolograms is unavailable. DecentHolograms 2.10.2 disabled itself on Paper 26.4.1 build 88 in testing. Claims and recovery still worked.
- A new WorldGuard denial takes effect even if the same grave was accessible earlier in the tick. A lock on any overflow chest or unavailable LWC storage pauses the whole claim.
- A damaged emergency return leaves other valid claims available. Joins, respawns and commands check the player’s own records. Periodic checks focus on loaded sites and idle hopper checks skip inventory inspection when there are no sites.

## Equipment and survival

- A cancelled Armored Elytra drop leaves the original inputs available. The grindstone checks overflow delivery before taking the combined item. Ingredients from different players stay separate on an anvil. Fire salvage preserves Netherite ownership and waits for lethal damage.
- Stacking rules refresh on reload. Custom container remainders and items with durability are preserved. Powder snow placement checks its actual outcome before correcting a stack.
- AFK cleanup respects other scoreboard teams and later tab-name changes. Sign edits recheck WorldGuard regions immediately and pause if an installed WayBridge cannot verify its registrations.
- The Welcome Book skips unopened loot tables and foreign menus. Invalid chapters retain the previous book. Damaged delivery history pauses automatic issuance. Temporary light recovery is indexed by chunk.

## Changes since 1.5.8

End City shulker repopulation is optional and disabled by default. It respects both spawn rules, Peaceful difficulty, spacing, city budgets and a per-chunk cap. The default cap is eight. The plugin list groups Superintendent with the other iruixos plugins.

Harvest indicators skip most terrain reads before sampling. Bee assistance tracks loaded bees, nearby players share silence indicators, and permanently retained animal drops skip expiry scans.

See the [player guide and installation instructions](README.md) for settings and commands. The release was exercised on disposable Paper servers using simulated players. Check interactions with your own protection, inventory and display plugins before upgrading a live world.
