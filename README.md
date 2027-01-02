<p align="center">
  <img src="assets/icon2.png" alt="VanillaPlusSuite handbook icon" width="180" height="180" />
</p>

<h1 align="center">VanillaPlusSuite</h1>

<p align="center">
  <strong>Small conveniences for vanilla survival.</strong>
</p>

<p align="center">
  <a href="https://iruixos.com/#plugins/vanillaplussuite"><img src="https://flat.badgen.net/badge/website/iruixos.com/00a884" alt="Visit VanillaPlusSuite on iruixos.com" /></a>
  <a href="https://github.com/iruixos/VanillaPlusSuite/releases/latest"><img src="https://flat.badgen.net/github/release/iruixos/VanillaPlusSuite/latest?color=00a884&amp;label=release" alt="Latest published release" /></a>
  <a href="LICENSE"><img src="https://flat.badgen.net/github/license/iruixos/VanillaPlusSuite?color=f07832" alt="MIT license" /></a>
  <a href="https://github.com/iruixos/VanillaPlusSuite/releases"><img src="https://flat.badgen.net/github/assets-dl/iruixos/VanillaPlusSuite/total?color=00a884&amp;label=downloads" alt="GitHub release asset downloads" /></a>
</p>

<p align="center">
  <img src="assets/header2.png" alt="A glowing handbook above a lectern in a village of cherry trees and wheat fields at dusk." width="100%" />
</p>

Recover equipment from a private copper chest, spot ripe crops, protect pets and give new players a clickable handbook. Server owners can configure these features individually.

**VanillaPlusSuite 1.6.7** runs on **Paper 26.4.1** with **Java 25**. Tested on build 88 beta. Players can use a vanilla **Minecraft Java Edition 26.4.1** client.

[Published downloads](https://github.com/iruixos/VanillaPlusSuite/releases) · [Installation](#installation-and-updating) · [Fences and walls](#fences-and-walls) · [Bottle recipe](#bottles-o-enchanting) · [Death chests](#death-chests) · [Commands](#commands) · [Release notes](RELEASE-NOTES-1.6.7.md)

**Security update.** Only a new sign placement can establish an owner for `/sign`. Editing either face of an untracked sign leaves it untracked. Check your backup before upgrading a server with active death chests.

<img src="assets/section-divider.svg" alt="" width="100%" />

## Features

| Module | What it does |
| --- | --- |
| **Anvil Preservation** | Warns when a heavily damaged anvil is near an anvil interaction. Does **not** prevent breakage or change vanilla anvil durability. Detection is approximate. |
| **Harvest Indicators** | Shows subtle particles near mature wheat, carrots, potatoes, beetroot, and nether wart. Does not harvest crops. |
| **Pet Protection** | Prevents direct player melee attacks against tamed animals, configurable for owned pets and other players' pets. Does not prevent indirect or environmental damage. |
| **Item Frame Lock** | Requires sneaking to rotate occupied item frames; optionally requires sneaking to break them. |
| **Iron Door & Trapdoor Interaction** | Lets players right-click iron doors and optionally iron trapdoors, with sound effects, redstone safeguards, and optional timed auto-close. |
| **Grave Coordinates** | Privately sends the player's death world and XYZ coordinates after respawn. Does not teleport or recover items. |
| **Death Chests** | Keeps drops private for 72 hours. Right-click for quick recovery or sneak and right-click to choose stacks. The copper shows how much time has passed. |
| **Inventory Totems** | Optionally lets a spare Totem of Undying in the hotbar or main inventory save a player when neither hand holds one. |
| **Tool Durability Warning** | Warns when tool durability drops below a configurable percentage. Does not repair items. |
| **Sign Editing Utilities** | Adds permission-controlled sign colours, RGB hex colours, glow controls, and styling commands, with ownership, waxed-sign, and WayBridge safeguards. |
| **Custom Death Messages** | Replaces vanilla death announcements with configurable, randomized, sometimes context-aware messages. Coordinates remain private. |
| **Bee Colony Cooperation** *(experimental)* | Helps nectar-carrying bees find other hives when their home hive is honey-full, and adds occupancy inspection, activity particles, improved hive selection, relocation assistance, and rain shelter behaviour. |
| **Connection check** | Get your estimated latency privately with `/ping`. |
| **AFK Detection** | Automatically marks inactive players AFK or lets them toggle it using `/afk`, with configurable escalating manual-command cooldowns, Tab-list/overhead nametags, and announcements. No gameplay immunity. |
| **Armored Elytras** | Combine an Elytra and chestplate, keep their armor bonuses, then separate them; supports dropped-item or workstation GUI interactions. |
| **Persistent Passive Animal Drops** | Extend the ground lifetime of naturally produced eggs, armadillo scutes, tamed-cat morning gifts, and panda slimeballs, with an optional indefinite setting. |
| **End City Shulker Respawning** | Lets shulkers return to generated End Cities when Survival or Adventure players visit, including cities cleared before the module was enabled. Off by default. |
| **Unusual Block Breakage** | Recover budding amethyst in Survival using a Silk Touch pickaxe. |
| **Mob Silencing** | Silence or unsilence mobs using specially named Name Tags, with a floating `[SILENCED]` indicator that preserves their real nametags. |
| **Fences and walls** | Join fences to walls automatically. Sneak and right-click a fence with an empty main hand to toggle its wall connections. Off by default. |
| **Bottles o' Enchanting** | Collect sculk, glowstone and a glass bottle to discover a recipe that yields six bottles at a crafting table or in a Crafter. |
| **Stackable Consumables** | Stack stews and soups, water, lava, milk and powder snow buckets, cake, boats and minecarts; default 16-item stacks, with appropriate bowl and bucket returns. |
| **Welcome Book** *(experimental)* | Gives new and existing players an Epic, clickable YAML-managed handbook with backfill, administrator replacements and protected dropped copies. |
| **Plugin List** | Groups verified builds, including `iruixosCourier`, under **iruixos Plugins** in `/plugins` and `/pl`. Players see a light purple heading. The console uses plain text. |

The custom plugin list is always active and uses the existing `bukkit.command.plugins` permission. Use `/bukkit:plugins` for Paper's original list.

VanillaPlusSuite checks the installed JAR against the plugin’s pinned public key in the background. It reads a matching `.jar.sig` beside the JAR or the signature retained by Courier 0.1.1 and later. This build also includes signatures for its companion releases and exact SHA-256 checksums for selected older builds, including the three original Superintendent development builds. Signed Superintendent releases use their own public key. A name alone never qualifies. While verification is pending, or if it fails, the plugin stays in its normal Paper or Bukkit group.

For manual installs, keep a matching `.jar.sig` beside each JAR, including VanillaPlusSuite itself. If you rename the JAR, rename its signature to match. Restart Paper after adding signatures. Verification is local and affects only the list. It does not control which plugins Paper loads.

<img src="assets/subsection-divider.svg" alt="" width="100%" />

### Death chests

When a player dies with item drops, the suite looks for a clear, loaded site nearby. A single copper chest on glowstone holds up to 27 stacks. A full inventory, including worn gear and the offhand, fits in one double chest. Both halves open the same 54 slots. Extra drops use additional pairs and a final single chest if needed. Two waxed signs show the player, server time, cause and matching epitaph. Right-click a sign to read the full message.

| At death | 24 hours | 48 hours | 72 hours |
| :---: | :---: | :---: | :---: |
| ![Copper](assets/death-chests/copper.png) | ![Exposed](assets/death-chests/exposed.png) | ![Weathered](assets/death-chests/weathered.png) | ![Oxidized](assets/death-chests/oxidized.png) |
| Copper · Private | Exposed · Private | Weathered · Private | Oxidized · Public |

Both halves follow real time since death. The stage catches up when a chunk loads or the server restarts. Random ticks have no effect on marked chests. An upgrade preserves the original deadline and joins eligible matching singles from the same grave. [See the recovery screens](RELEASE-NOTES-1.6.6.md#choose-what-to-take).

| Situation | How to recover items |
| --- | --- |
| Owner · Quick recovery | While standing during the first 72 real hours, right-click either half or the glowstone below it. Recover everything that fits. Previously worn armor and offhand items return to free equipment slots. Existing equipment stays in place. |
| Owner · Choose items | Sneak and right-click the chest or its glowstone. Left-click a stack to take it or right-click to take half, rounded up. These items go to storage. The screen accepts withdrawals only and closes when protection expires. |
| Inventory full | Make room and click again. The grave keeps the remainder. After the last private claim the markers disappear. |
| No safe site | By default, items return after respawn or the next living login. Make room and use `/vps recover` to collect anything left. |
| Chest location forgotten | `/vps recover` lists your physical graves privately. Travel to the chest to claim it. |
| At or after 72 hours | The remaining items move into ordinary chests when the chunk is loaded. Right-clicking opens the normal chest screen for everyone with access, standing or sneaking. Opening it never moves or equips items. Players can take or deposit items, and hoppers can transfer them. Empty public chests and their glowstone remain as ordinary blocks. |

Experience stays under Paper's control. The suite respects cancelled deaths and keep-inventory. Copper golems skip marked chests. Disabling the module stops new captures while outstanding claims remain available. A public chest stays public if the server clock moves backwards.

```yaml
death-chests:
  enabled: true
  display: signs
  fallback: inventory
  timestamp: 'dd/MM/yy HH:ss'
```

- Set `display` to `hologram` to use [DecentHolograms](https://github.com/DecentSoftware-eu/DecentHolograms). If the provider is missing or disabled, the suite logs a warning and displays signs. Both [DecentHolograms 2.10.2](https://github.com/DecentSoftware-eu/DecentHolograms/releases/tag/2.10.2) and [development build f7823d6](https://github.com/DecentSoftware-eu/DecentHolograms/actions/runs/49795933430) disabled themselves on Paper 26.4.1 build 88 in testing. Use the default signs until your provider supports this server version.
- Set `fallback` to `vanilla-drops` to leave the normal item drops when no safe site is available.
- The existing timestamp format shows hours and seconds in server time. Use `dd/MM/yy HH:mm` for hours and minutes. Apply changes with `/vps reload`.

Placement checks existing grave reservations, Mark & Mantle sites, WayBridge registrations, Nexora gates, WorldGuard regions and LWC locks. A provider that cannot confirm a safe site prevents placement. Claims check WorldGuard and LWC access to every chest, even when you click the glowstone. If one chest is locked or the LWC database is unavailable, wait for access to be restored before trying again. Recover outstanding graves from any previous death chest plugin and turn it off before using this module.

**Keep the world, player data and entire plugin directory in the same backup.** Private items are saved in `plugins/VanillaPlusSuite/death-chests/`. The visible chest is empty until public release. A malformed grave file is reported by filename and left untouched. If the emergency return in a player’s data is damaged, the other valid returns still run. Ask an administrator to review the log if the command reports an incomplete recovery. Stop Paper before investigating it. Preserve the affected file and use a matching backup for recovery. Restoring an old grave file alone can reintroduce items that have already been claimed.

<img src="assets/subsection-divider.svg" alt="" width="100%" />

### Sign editing and WayBridge compatibility

Use `/sign glow [colour]` to enable glowing sign text and `/sign unglow` to disable it (see `/sign help` for the installed command syntax). Named dye colours such as `light_purple` and hex colours such as `#FFAAAA` are supported. Glow changes preserve existing sign text styling; vanilla sign glow applies to an entire sign face and does not accept a line number. Hex glow colours are approximated to a vanilla dye colour. Sign ownership and wax protections remain in force.

When **WayBridge** is installed, registered warp signs are protected against `/sign` editing, including administrative edits. If WayBridge is installed but disabled or its registration API is unavailable, VanillaPlusSuite pauses its sign edits. WorldGuard and LWC checks still apply.

<img src="assets/subsection-divider.svg" alt="" width="100%" />

### Iron doors and trapdoors

- **Players only:** right-click with the main hand to open or close an iron door or iron trapdoor; mobs do not gain manual access.
- **Iron doors:** both halves update together.
- **Iron trapdoors:** controlled by `iron-door-interaction.include-trapdoors`.
- **Redstone:** powered blocks are not manually overridden when `respect-redstone` is enabled; vanilla redstone still works.
- **Auto-close:** optionally closes a manually opened door/trapdoor after a configured delay. Manually closing it cancels its pending timer. A powered block is not forced closed by the timer.

<img src="assets/subsection-divider.svg" alt="" width="100%" />

### Bee Colony Cooperation — experimental

When a bee carries nectar and its **home hive is already at maximum honey level**, the plugin can temporarily assign it to an eligible nearby hive or nest. It attempts to restore the original home after the visit. This uses vanilla bee pollen-delivery mechanics: **the plugin does not directly increase honey levels or create bees**.

Other optional behaviours:

- **Hive occupancy inspection:** sneak-right-click a beehive or bee nest with an empty main hand to see occupancy and honey level.
- **Hive activity particles:** nearby players may see subtle particles when a monitored hive's honey level increases.
- **Improved hive selection:** bees without a valid home can seek available nearby hives.
- **Relocation assistance:** helps displaced/homeless bees find another hive.
- **Rain shelter:** allows homeless bees to seek shelter during rain; bees with homes keep their vanilla weather behaviour.

**Limitations:** temporary hive assignment and return-home tracking are best-effort because bees are not present as world entities while inside hives. Only loaded chunks are considered. Other plugins that change bee AI may interfere. Test this module before enabling it on a production server.

<img src="assets/subsection-divider.svg" alt="" width="100%" />

### AFK detection

Players automatically enter AFK status after a configurable inactivity period (five minutes by default). `/afk` manually toggles the status, subject to a configurable escalating cooldown intended to discourage chat announcement spam. Actual player movement input, looking around, chatting, commands other than `/afk`, interactions, and inventory activity can clear it. Passive displacement from mob collisions, flowing water, or knockback alone does not count as player activity. While AFK, the player's name is dark grey and `[AFK]` is yellow in the Tab list and, when supported by the viewer's scoreboard, the overhead nametag. The marker can appear as a prefix or suffix.

Public messages announce when someone goes AFK and returns; a separate private return confirmation is optional. Successful manual `/afk` uses increase the cooldown, while blocked attempts neither change AFK status nor broadcast a message. Natural AFK detection and activity-based clearing never use or advance this cooldown. All message strings and announcement toggles are configurable. AFK status **does not** grant damage immunity, prevent mob attacks, alter hunger, or otherwise change survival gameplay. The overhead display respects existing scoreboard teams. Leaving AFK preserves a newer tab name set by another plugin.

<img src="assets/subsection-divider.svg" alt="" width="100%" />

### Armored Elytras

Combine an Elytra with a chestplate on an **anvil**, either by dropping both items on top of it or by placing them into the **anvil GUI** (either slot order). The resulting Armored Elytra is wearable and retains the chestplate's armor properties. Separate it by dropping it onto a **grindstone** or using the **grindstone GUI**; both underlying items are returned. The GUI separation bypasses ordinary disenchanting, so the original enchantments are retained.

Use the same player to drop both ingredients onto one anvil. If a plugin cancels an output, pick up the original ingredients and try again. The plugin saves both original items for separation. A Netherite chestplate can be salvaged if the dropped Armored Elytra is destroyed by fire or lava when the salvage option is enabled. When separating in the GUI, the chestplate goes into the player's inventory, or is dropped nearby if there is no room. The Elytra's durability is carried through separation; other changes made to a combined item may not be reflected in the stored originals.

These mechanics are a **clean-room implementation** and do not incorporate PaperTweaks source code. No special XP cost is charged for the custom anvil GUI combination.

<img src="assets/subsection-divider.svg" alt="" width="100%" />

### Persistent Passive Animal Drops

This module extends the time that certain **naturally produced items** stay on the ground: chicken eggs (including blue and brown eggs), armadillo scutes, morning gifts from tamed cats, and slimeballs from pandas. The bundled lifetime is **1,800 seconds (30 minutes)**. An optional indefinite mode overrides that timer, but is disabled by default and logs a server warning because accumulated item entities can affect performance.

Only qualifying item spawns are tracked. Detection uses the presence of an eligible nearby animal rather than a guaranteed producer identity, so an unrelated item that spawns very close to an animal may occasionally match. The plugin stores expiry metadata on tracked items; it does not make them invulnerable to pickup or destruction. Expiry is based on elapsed real-world time, including time when their chunks are unloaded.

<img src="assets/subsection-divider.svg" alt="" width="100%" />

### Unusual Block Breakage

In **Survival mode**, a player can harvest and keep **budding amethyst** using a pickaxe enchanted with **Silk Touch**. Without Silk Touch, budding amethyst retains normal break/drop behaviour. The plugin observes the completed, uncancelled break; protection plugins can still prevent collection. Other unusual blocks are not supported by this module yet.

<img src="assets/subsection-divider.svg" alt="" width="100%" />

### Mob Silencing

Use a Name Tag renamed to any of the following **case-insensitive** values on a mob. The mob's custom name is preserved, including when an ordinary Name Tag is used to rename it later.

| Silence | Unsilence |
| --- | --- |
| `silence` | `unsilence` |
| `silence me` | `unsilence me` |
| `silence-me` | `unsilence-me` |
| `silence_me` | `unsilence_me` |
| `silenceme` | `unsilenceme` |

A successful silence or unsilence operation consumes one triggering Name Tag in Survival by default, but not in Creative. No extra Name Tag is consumed if the operation does not change the mob's state. Silencing persists between restarts; unsilencing removes the stored silence state and restores the mob's normal sounds. Optional private feedback confirms successful changes.

A configurable floating `[SILENCED]` text indicator follows silenced mobs with **independent per-tick tracking**, without becoming a passenger or replacing the mob's actual nametag. It can appear on unnamed mobs and is maintained near players within the configured visibility range. It does not change mob movement, damage, or normal rider/passenger behaviour.

<img src="assets/subsection-divider.svg" alt="" width="100%" />

### Fences and walls

With this option enabled, any fence beside a wall grows matching rails all the way to the stone. Walls keep their vanilla shape.

**Want a gap?** Empty your main hand, sneak and right-click the **fence**. Every wall connection on that fence comes off together. Repeat the gesture to reconnect them. Other fences on the same wall stay connected, and the clicked fence still joins logs, gates and other fences normally.

The choice belongs to the fence. All players see it, and the gap survives neighbour changes, chunk unloads, `/vps reload` and restarts. Replacing the fence restores automatic joins. Keep a block in your main hand to build as usual.

| Automatic connections | After toggling the middle fence |
| :---: | :---: |
| ![A poplar fence between two lantern-topped walls with rails on both sides](assets/fence-walls/joined.png) | ![The middle post stands alone and both outer fences still meet the walls](assets/fence-walls/detached.png) |

To enable the feature, change the existing section in `plugins/VanillaPlusSuite/config.yml` and run `/vps reload`.

```yaml
fence-wall-connections:
  enabled: true
```

- Place any fence beside any wall at the same height, in either order. Nether Brick Fences work too. Diagonal and vertical neighbours stay separate.
- Players in Survival or Creative can toggle a fence. The suite respects denied interactions, LWC locks and WorldGuard placement and break restrictions at the fence. The gap is wide enough for a player to walk through.
- Existing builds update in small batches as their chunks load. After an editor changes blocks without physics, run `/vps reload` to recheck loaded builds.
- Set `enabled` back to `false` and run `/vps reload` to restore vanilla behaviour. The suite clears its own joins in loaded areas and handles other areas when their chunks next load. Keep the plugin installed during this step. The gesture is inactive while disabled. Existing fences remember their choices for the next time the feature is enabled.
- Players need only the ordinary client. The real fence arm blocks player movement. Temporary block displays fill the last few pixels to the wall, so those pixels have no separate hitbox. Entity visibility settings can affect them at a distance.

<img src="assets/subsection-divider.svg" alt="" width="100%" />

### Bottles o' Enchanting

Collect **one sculk block, one glowstone block and one glass bottle** in any order. The recipe appears in your recipe book when you collect the last ingredient. You can put the others away between trips. Your progress survives logouts and server restarts.

Use this 3×3 layout to make **six [Bottles o' Enchanting](https://minecraft.wiki/w/Bottle_o%27_Enchanting)**.

<p align="center">
  <img src="assets/recipes/experience-bottle.png" alt="Craft six Bottles o' Enchanting with sculk in all four corners, glowstone in the four edge slots and a glass bottle in the centre." width="704" />
</p>

Each craft consumes four sculk blocks, four glowstone blocks and one empty glass bottle. A [Crafter](https://minecraft.wiki/w/Crafter) with all nine slots enabled uses the same layout and makes one batch per redstone pulse. Automation works independently of players' recipe books.

<img src="assets/subsection-divider.svg" alt="" width="100%" />

### Stackable Consumables

The following items can stack to **16 by default**, with separate configurable maximums for stews and soups, filled buckets, cake, boats, and minecarts:

| Item | Default maximum | Container returned after use |
| --- | ---: | --- |
| Mushroom Stew | 16 | Wooden Bowl |
| Rabbit Stew | 16 | Wooden Bowl |
| Beetroot Soup | 16 | Wooden Bowl |
| Suspicious Stew | 16 | Wooden Bowl |
| Water Bucket | 16 | Empty Iron Bucket when placed |
| Lava Bucket | 16 | Empty Iron Bucket when placed |
| Milk Bucket | 16 | Empty Iron Bucket when drunk |
| Powder Snow Bucket | 16 | Empty Iron Bucket when placed |
| Cake | 16 | None; one cake is placed as a block |
| All vanilla Boats and Rafts (including chest variants) | 16 | None; one vehicle is placed |
| Minecarts (regular and specialized variants) | 16 | None; one minecart is placed |

Each item type can be enabled or disabled separately. Suspicious Stews with different effects remain distinct because their item metadata differs. The plugin applies Paper's per-item stack limit; when a stew or soup is consumed, one wooden bowl should return to the inventory, or drop on the ground if no space is available. The equivalent rule applies to empty iron buckets after using filled buckets.

**Powder snow bucket placement:** Minecraft can replace an entire stack of powder snow buckets with an empty bucket when placing a block. VanillaPlusSuite captures the filled stack before the interaction and, after successful placement, restores the unused powder snow buckets and accounts for the returned empty bucket. For example, placing powder snow from a stack of five should leave **four filled powder snow buckets and one empty iron bucket**, alongside the placed block. This specific case was confirmed in-game after the fix, which is retained in this release.

Cake remains a normal placeable cake block, eaten one slice at a time after placement. **Inventory-full cases, cauldron interactions, hopper/container automation, and lava buckets used as furnace fuel** merit additional testing. Existing items may need to be processed by the plugin before their new stack limits appear.

<img src="assets/subsection-divider.svg" alt="" width="100%" />

### Stackable boats and minecarts

All vanilla **boats, rafts and chest-equipped variants**, plus **regular and specialized minecarts** (chest, hopper, TNT, etc.), can stack up to **16** by default. The two categories have independent limits (`boat-stack-size` and `minecart-stack-size`) and enable switches (`boats` and `minecarts`). Placing one vehicle should remove only one from its stack; vehicle placement, breaking and storage retain vanilla rules. Test stacked placements and breaking before production deployment.

<img src="assets/subsection-divider.svg" alt="" width="100%" />

### Consistent chat message prefix

Plugin-originated instructional, status and help messages consistently use a **grey `[Vanilla+]` prefix** followed by **yellow text**. Custom AFK messages keep their configurable wording and internal formatting but their leading prefix is normalized. Public custom death announcements are intentionally unaffected.

<img src="assets/subsection-divider.svg" alt="" width="100%" />

### Welcome Book

VanillaPlusSuite can issue a customizable **Epic** written handbook to new players and existing players. The generated book contains a cover, clickable table of contents, separately configured chapters, clickable previous/next chapter links, and a dynamically generated alphabetical index at the back with grouped keywords and individually clickable page numbers. It uses Paper/Adventure `change_page` links, requiring no client mod. Use Minecraft's native book GUI arrows to turn adjacent pages; the plugin adds no redundant previous/next page links. Clickable chapter, contents and index shortcuts remain available.

- Enable with `welcome-book.enabled: true` in the main `config.yml`.
- The plugin creates `plugins/VanillaPlusSuite/welcomebook/config-welcomebook.yml` and four example chapter files: `config-welcomebook-rules.yml`, `config-welcomebook-notes.yml`, `config-welcomebook-plugins.yml`, and `config-welcomebook-faq.yml`.
- The main book YAML specifies title, author, lore, cover and ordered chapter IDs. Chapter filenames must use **lowercase letters and digits only**. **On startup and `/vps book reload` (or `/vps reload`), the ordered `chapters` list controls the chapter files:** a missing declared chapter is generated as an editable starter YAML; a previously removed chapter is restored from its `config-welcomebook-<id>.yml-BACKUP` file; and an unlisted chapter YAML is renamed to `config-welcomebook-<id>.yml-BACKUP` after the book compiles successfully. Existing backup files are never overwritten. Any backup-name collision aborts the reload with a console warning. Unlisted backups are ignored, and `deliveries.yml` is unaffected. Each file defines `chapter.title`, optional `chapter.index`, and `chapter.pages` containing `title`, `content` and optional per-page `index` terms.
- Supported limited Markdown: headings (`#`/`##`), paragraphs, line breaks, lists (`- `), bold, italic, strikethrough, inline code, `[text](chapter:rules)`, `[text](page:rules/2)` and HTTPS links. HTML, images, full GitHub Markdown tables and automatic smart layout are **not supported**.
- Chapter content is split at roughly 170 source characters per page, subject to Minecraft rendering limits; keep pages concise and test layout with the client. A chapter link resolves to its first physical page; index entries can reference specific chapter pages. Repeated terms are consolidated as `LWC [15, 33, 41]`, where each page number is independently clickable; very long reference lists continue onto the next line.
- At first startup, the module scans existing player history and queues UUIDs for backfill. **Offline inventories are never edited.** Books are handed to players when online, with delivery state in `welcomebook/deliveries.yml`. By default a full inventory causes the book to drop at the player’s location. If the drop is cancelled, delivery stays pending. Automatic issuance occurs once per UUID; losing a book never automatically issues another.
- Dropped official books are protected against normal damage, including lava, fire, cacti and explosions; **void damage remains permitted**. By default, dropped books **do not despawn from age** (`extended-despawn.lifetime-seconds: 0`), though void damage and administrator removal can still destroy them. A positive lifetime in seconds enables timed despawning; for example, `1800` gives 30 minutes. They show a glowing **entity outline** to help locate them. The experimental dynamic-light module can also place temporary native `LIGHT` blocks near held, dropped, or displayed official books; test on a backup world because temporary block changes and crash recovery require validation.
- Replace the sample rules and text before inviting players. Both `/vps reload` and `/vps book reload` regenerate the book and refresh official copies in online player inventories, ender chests, dropped items, item frames and currently loaded containers. Copies in offline player inventories and unloaded containers update when their owners join or their chunks/inventories are accessed. The book currently open in a player’s UI may need to be closed and reopened to show new pages. Only marked official books are changed. Standard written books, custom menu previews and unopened loot tables are skipped. Nested shulker inventories are checked up to eight levels deep.

If automatic delivery is suspended, check the console and `welcomebook/deliveries.yml`. Keep a copy before repairing malformed records. Restart Paper after restoring a valid history.

**Dropped-book lifetime:** Under `welcome-book.dropped-book.extended-despawn`, set `lifetime-seconds: 0` (default) to prevent normal age-based despawning, or specify a positive number of seconds to expire dropped copies. Existing dropped books are evaluated against the current setting after `/vps reload`. Indefinite retention may increase the number of loaded item entities; void loss remains permanent, and administrators control replacement copies.

**Welcome Book commands** (tab-completable):

| Command | Access | Purpose |
| --- | --- | --- |
| `/vps book` or `/vps book help` | Everyone | Display the permission-aware Welcome Book command help. |
| `/vps book open` | Players (configurable) | Open the latest handbook without issuing a copy. |
| `/vps book menu` | `vanillaplussuite.admin` | Open the book menu; click the preview to obtain a copy. |
| `/vps book give <online-player>` | `vanillaplussuite.admin` | Give an administrator-authorized replacement. |
| `/vps book reload` | `vanillaplussuite.admin` | Reload and validate the chapter files, retaining the previous compiled book if invalid. |
| `/vps book backfill` | `vanillaplussuite.admin` | Add missing historic player UUIDs to the one-time delivery queue. |
| `/vps book status` | `vanillaplussuite.admin` | Show eligibility and delivery counts. |

The administrator command `/vps reload` also reloads the Welcome Book. A malformed chapter keeps the last working edition active.

<img src="assets/subsection-divider.svg" alt="" width="100%" />

### Welcome Book dynamic lighting (experimental)

The `welcome-book.dropped-book.dynamic-light` section enables **actual level-14 light** from
held official Welcome Books (main or off hand), dropped official books, item frames,
item display entities, lecterns, and occupied shelves. Dynamic light sources are managed near online players
in loaded chunks. Only empty air blocks are temporarily changed to native invisible `LIGHT` blocks.
The server retains a recovery journal at `welcomebook/dynamic-light-recovery.yml` so orphaned
lights can be removed on restart or later chunk load. **Do not delete that file until cleanup has completed.**
Lights follow movement with the configured update interval, but lighting recalculation may look
less smooth than a client-side dynamic-light mod. The feature temporarily changes world data;
it does not use packets or claim WorldGuard integration. Test on staging and keep backups.
No light is placed if suitable empty air is unavailable. Excess sources are limited by `max-sources`.
A server crash, hard kill or plugin conflict may leave light blocks until journal recovery;
an unloaded chunk is cleaned only after it loads. This is not intended for Folia.

<img src="assets/section-divider.svg" alt="" width="100%" />

## Requirements

Use Paper 26.4.1 and Java 25. The build targets Paper API `26.4.1.build.88-beta`. Players need no client mods. Folia support is unverified.

The suite runs on its own. It integrates with WayBridge, Nexora, Mark & Mantle, WorldGuard, LWC and DecentHolograms when present. A permissions manager such as LuckPerms is optional.

<img src="assets/section-divider.svg" alt="" width="100%" />

## Installation and updating

This release includes a detached Ed25519 signature. For a manual install, keep `vanillaplussuite-1.6.7.jar.sig` beside `vanillaplussuite-1.6.7.jar` in `plugins/` for VanillaPlusSuite’s verified plugin list. [iruixos Courier](https://github.com/iruixos/Courier) verifies and retains the signature when it stages an update.

1. Stop Paper and back up the worlds, player data and complete `plugins/VanillaPlusSuite/` directory together. Keep the previous JAR outside the plugins folder.
2. Put **one** copy of `vanillaplussuite-1.6.7.jar` in `plugins/`. Keep the existing data directory on upgrades.
3. Start Paper. Confirm the startup banner reports 1.6.7 and review any warnings before admitting players.
4. Review `config.yml`, `config-deathmessages.yml` and the sample chapters under `welcomebook/`. Use `/vps reload` after changing settings. Restart Paper for JAR upgrades.

Existing values and custom death messages carry forward. Missing options are added during migration. Existing YAML files are backed up before a migration changes them. If a reload rejects either configuration file, correct the reported setting and try again. The previous working settings remain active.

<img src="assets/subsection-divider.svg" alt="" width="100%" />

### Build and verify

Use JDK 25 and Maven 3.9 or later. From the project root run

```bash
mvn clean verify
python3 tools/verify-release.py
```

For release preparation, run the following in a clean checkout of `main` with Python 3.10 or later.

```bash
python3 tools/verify-release.py --build --tag release-1.6.7
```

This creates the source ZIP from the current commit, builds that ZIP and verifies the packaged resources, Java target and version. It prints the commit and SHA-256 digests for `target/vanillaplussuite-1.6.7.jar` and `target/vanillaplussuite-1.6.7-source.zip`. A conflicting local tag fails the check. Publish the verified commit and matching files together. The command leaves Git refs and the server unchanged.

<img src="assets/section-divider.svg" alt="" width="100%" />

## Commands

Use `/ping` for a private reply such as `Pong! Your estimated latency is 42 ms.` This reads [Paper’s existing estimate](https://jd.papermc.io/paper/26.4.1/org/bukkit/entity/Player.html#getPing()) without sending a new probe. Under normal [Velocity forwarding](https://github.com/PaperMC/Velocity/blob/5138b837334144ed45e0584ac96f87c174b7883d/proxy/src/main/java/com/velocitypowered/proxy/connection/client/ConnectedPlayer.java#L1243-L1267), it reflects the route through the proxy. The value can take a few seconds to settle. If another plugin takes the command, try `/vanillaplussuite:ping`.

| Command | Description | Permission |
| --- | --- | --- |
| `/vps recover` | Retry an inventory return and list your death chest locations. | Players |
| `/vps reload` | Reload the configuration and relevant tasks. | `vanillaplussuite.admin` |
| `/ping` | Show your own estimated latency in milliseconds. | `vanillaplussuite.ping` |
| `/afk` | Manually toggle AFK status (subject to a configurable cooldown). | `vanillaplussuite.afk` |
| `/sign color red [1-4]` | Colour all lines or the specified line on a targeted sign. | `vanillaplussuite.sign.color` |
| `/sign color #FF69B4 [1-4]` | Apply RGB text colour. | `vanillaplussuite.sign.hex` |
| `/sign bold [1-4]` | Toggle bold formatting. | `vanillaplussuite.sign.command`, `vanillaplussuite.sign.format` |
| `/sign italic [1-4]` | Toggle italic formatting. | `vanillaplussuite.sign.command`, `vanillaplussuite.sign.format` |
| `/sign reset [1-4]` | Reset sign line-level styling. | `vanillaplussuite.sign.command` |
| `/sign glow [colour]` | Enable glowing text; optionally select a named dye/hex colour. | `vanillaplussuite.sign.command` and applicable sign styling permission |
| `/sign unglow` | Remove glowing text from the targeted sign. | `vanillaplussuite.sign.command` |

Stand on the side you want to style and aim at the sign within the configured range (6 blocks by default). All `/sign` edits apply to that face. For example, walk behind a hanging sign and run `/sign color red 2` to colour its second line, or `/sign glow` to light up the back. Omit the line number to style all four lines on that face.

Waxed signs and registered WayBridge signs cannot be changed. Players may style recorded signs they own. Legacy or untracked signs require the administrative bypass permission. WorldGuard region rules and LWC locks still apply.

<img src="assets/subsection-divider.svg" alt="" width="100%" />

### Sign command tab completion

`/sign` offers context-sensitive tab completion, filtered by the player's permissions and enabled configuration:

- `/sign <Tab>` — available subcommands (`help`, `color`, `bold`, `italic`, `reset`, `glow`, `unglow`).
- `/sign color <Tab>` — available named text colours (and a sample `#RRGGBB` value when hex colours are permitted).
- `/sign color red <Tab>` — line numbers `1`, `2`, `3`, `4` (omit the number to colour the whole face).
- `/sign bold <Tab>`, `/sign italic <Tab>`, `/sign reset <Tab>` — line numbers `1` to `4`.
- `/sign glow <Tab>` — supported dye names and a sample hex colour. Glow affects the entire targeted face.
- `/sign unglow` and `/sign help` — no extra arguments.

Autocomplete does not bypass wax, sign ownership, WayBridge protection or other command checks.

<img src="assets/subsection-divider.svg" alt="" width="100%" />

### Sign formatting syntax

When the corresponding settings and permissions allow it, the sign editor accepts standard colour codes (`&aWelcome`), formatting (`&lImportant`), and RGB colours (`&#FF69B4Pink`). This module does not increase the vanilla sign character limit.

<img src="assets/section-divider.svg" alt="" width="100%" />

## Permissions

| Node | Purpose | Default |
| --- | --- | --- |
| `vanillaplussuite.admin` | `/vps reload` | OP |
| `vanillaplussuite.ping` | `/ping` | Everyone |
| `vanillaplussuite.afk` | `/afk` | Everyone |
| `vanillaplussuite.sign.color` | Named colours / legacy colour codes | Everyone |
| `vanillaplussuite.sign.hex` | RGB sign colours | Everyone |
| `vanillaplussuite.sign.format` | Text formatting | OP |
| `vanillaplussuite.sign.command` | Sign styling commands | Everyone |
| `vanillaplussuite.sign.admin` | Bypass sign ownership check | OP |

Permissions can be managed with LuckPerms. They do not override a disabled module.

<img src="assets/section-divider.svg" alt="" width="100%" />

## Configuration

See [module defaults](src/main/resources/config.yml), [death messages](src/main/resources/config-deathmessages.yml) and [starter handbook chapters](src/main/resources/welcomebook/). Most modules have an `enabled` toggle. The examples below use the bundled defaults except where an opt-in example is marked.

<img src="assets/subsection-divider.svg" alt="" width="100%" />

### Sign glow controls

```yaml
sign-editing:
  enabled: true
  commands:
    enabled: true
    max-distance: 6
  allow-color-codes: true
  allow-format-codes: true
  allow-hex-colors: true
```

Use `/sign glow` or `/sign unglow` to change the glow state of an eligible sign. Sign colouring and glowing also respect WayBridge protection when that plugin is installed.

<img src="assets/subsection-divider.svg" alt="" width="100%" />

### AFK detection

```yaml
afk-detection:
  enabled: true
  timeout-seconds: 300
  check-interval-seconds: 5
  movement-threshold: 0.05

  # Manual /afk command only; automatic AFK detection is unaffected.
  manual-cooldown:
    # Cooldown after successful uses: 1st, 2nd, 3rd, 4th, 5th+.
    steps-seconds: [0, 15, 30, 60, 900]
    # Reset escalation after 5 minutes since last successful /afk.
    # Does not shorten an already active cooldown.
    reset-after-seconds: 300

  activity:
    movement: true
    look-around: true
    chat: true
    commands: true
    interactions: true
    inventory: true
  display:
    marker: '[AFK]'
    position: suffix
    name-color: dark_gray
    marker-color: yellow
    tab-list: true
    overhead-nametag: true
  messages:
    broadcast-on-afk: true
    broadcast-on-return: true
    notify-on-return: false
    afk: '&7[Vanilla+] &e{player} &7is now AFK.'
    return: '&7[Vanilla+] &e{player} &7is no longer AFK.'
    private-return: '&7[Vanilla+] &eYour AFK status has been cleared.'
```

`manual-cooldown.steps-seconds` sets the cooldown **after each successful `/afk` use**: the first use has no delay, the second applies 15 seconds, the third 30 seconds, the fourth 60 seconds, and the fifth and later uses 900 seconds (15 minutes). You can change the number of steps and their durations; once the last step is reached, its delay continues to apply. Blocked attempts show the remaining time privately and do not advance the escalation. `reset-after-seconds` resets the escalation count after five minutes without a successful manual `/afk`, but never cancels a cooldown that is still running. Automatic AFK detection and activity-based status clearing are unaffected. The manual cooldown history is kept in memory, not persisted across server restarts.

`position` supports `suffix` (`Steve [AFK]`) or `prefix` (`[AFK] Steve`). The example above uses a dark grey name and yellow marker. `notify-on-return: false` disables the *private* confirmation, while the two public messages remain enabled.

<img src="assets/subsection-divider.svg" alt="" width="100%" />

### Armored Elytras

```yaml
armored-elytras:
  enabled: true
  anvil-combining: true
  grindstone-separation: true
  anvil-gui-combining: true
  grindstone-gui-separation: true
  netherite-fire-salvage: true
```

The `anvil-combining` and `grindstone-separation` switches control **dropping items on blocks**; the `*-gui-*` switches independently control inventory GUI interactions.

<img src="assets/subsection-divider.svg" alt="" width="100%" />

### Iron doors and trapdoors

```yaml
iron-door-interaction:
  enabled: true
  include-trapdoors: true
  play-sound: true
  respect-redstone: true
  auto-close:
    enabled: true
    delay-seconds: 2
```

In this example, iron doors and trapdoors automatically close **two seconds** after a player opens them. Both door halves stay synchronized, and powered blocks are not forcibly overridden when redstone protection is enabled. Mobs cannot manually right-click them via this module.

<img src="assets/subsection-divider.svg" alt="" width="100%" />

### Bee Colony Cooperation (experimental)

```yaml
bee-colony-cooperation:
  enabled: true
  share-honey: true
  search-radius: 12
  scan-interval-ticks: 100
  search-cooldown-seconds: 30
  empty-hives-only: true
  include-bee-nests: true
  include-beehives: true
  ignore-full-hives: true
  occupancy-inspection: true
  activity-particles: true
  activity-radius: 8
  improved-hive-selection: true
  relocation-assistance: true
  rain-shelter: true
```

Sharing uses vanilla pollen delivery rather than artificially generating honey; temporary home-hive redirection and return tracking are best-effort. Only loaded chunks are considered. Test with real bees before relying on it in production.

<img src="assets/subsection-divider.svg" alt="" width="100%" />

### Persistent passive animal drops

```yaml
persistent-passive-drops:
  enabled: true
  chicken-eggs: true
  armadillo-scutes: true
  cat-morning-gifts: true
  panda-slimeballs: true
  lifetime-seconds: 1800
  # WARNING: Unlimited item lifetimes may cause server lag.
  # Overrides lifetime-seconds; disabled by default.
  indefinite: false
```

The animal drop event identifies the producer. Finite stacks merge using the earlier expiry. Indefinite stacks merge only with other indefinite stacks. A finite lifetime is recommended on busy survival servers.

<img src="assets/subsection-divider.svg" alt="" width="100%" />

### End City shulker respawning

Respawning is off by default. The example below opts in. To enable it, set `enabled: true` in `plugins/VanillaPlusSuite/config.yml` and run `/vps reload`. The numeric settings are optional.

```yaml
end-city-shulker-respawning:
  enabled: true
  max-spawns-per-city: 4
  max-shulkers-per-chunk: 8
  minimum-spacing-blocks: 4
```

Every 6,000 server ticks (five minutes at 20 TPS), the plugin checks generated End Cities where a living Survival or Adventure player occupies a city chunk. Previously cleared cities qualify. Each city gets up to `max-spawns-per-city` attempts per check (1–32), shared by all visitors. A spawn cancelled by another plugin counts as an attempt.

Before a respawn, VanillaPlusSuite counts every living shulker in the destination chunk, at every height and regardless of its origin. A chunk with at least `max-shulkers-per-chunk` shulkers (default 8, minimum 1) is skipped until its population falls below the cap. Other eligible chunks in that city can still gain shulkers. For example, a chunk with seven shulkers has room for one more at the default cap.

This limit applies only to respawns initiated by VanillaPlusSuite. Vanilla generates shulkers normally in newly discovered End Cities, even when that puts a chunk above the configured cap.

The default spacing allows shulkers four or more blocks apart, including directly above one another and across chunk boundaries. `minimum-spacing-blocks` accepts 0–16 blocks. Set it to 0 to turn off the distance check.

The End world must allow monster spawning. Both `SPAWN_MOBS` and `SPAWN_MONSTERS` must be available and enabled, and the difficulty must permit monsters. Each spot must be inside a loaded city piece and the world border, 16–96 blocks from the nearest eligible player. A purpur block, purpur pillar or end stone bricks must support two clear blocks of air so the shell can open.

<img src="assets/subsection-divider.svg" alt="" width="100%" />

### Unusual block breakage

```yaml
unusual-block-breakage:
  enabled: true
  budding-amethyst: true
```

Only Silk Touch **pickaxes** in Survival can retrieve budding amethyst with this option enabled.

<img src="assets/subsection-divider.svg" alt="" width="100%" />

### Other module settings

Set `inventory-totems.enabled` to `true` in `plugins/VanillaPlusSuite/config.yml` and run `/vps reload` to let players carry a spare totem. A held totem takes priority. On an eligible fatal hit, one spare is consumed and Paper applies the vanilla revival effects. Totems inside bundles, shulker boxes and ender chests stay in storage. The default `false` requires the player to hold the totem in either hand.

```yaml
anvil-preservation:
  enabled: true
  warn-on-use: true
  cooldown-seconds: 30
harvest-indicators:
  enabled: true
  interval-ticks: 60
  radius: 8
  max-blocks-per-player: 300
  particle-chance: 0.1
pet-protection:
  enabled: true
  protect-own: true
  protect-others: false
  notify-attacker: true
item-frame-lock:
  enabled: true
  require-sneak-to-rotate: true
  require-sneak-to-remove: true
grave-coordinates:
  enabled: true
  send-on-respawn: true
  send-on-death: false
inventory-totems:
  enabled: false
tool-durability-warning:
  enabled: true
  threshold-percent: 10
  cooldown-seconds: 45
sign-editing:
  enabled: true
  commands:
    enabled: true
    max-distance: 6
  allow-color-codes: true
  allow-format-codes: true
  allow-hex-colors: true
```

Death or chest coordinates are stored in player data for private delivery on respawn. The `grave-coordinates.send-on-death` key remains in the config but is not currently used to send a second message on death. Anvil preservation only *warns*; it does not prevent breaking. Tool durability warnings do not repair items.

<img src="assets/subsection-divider.svg" alt="" width="100%" />

### Mob silencing

```yaml
mob-silencing:
  enabled: true
  trigger-names:
    - "silence"
    - "silence me"
    - "silence-me"
    - "silence_me"
    - "silenceme"
  unsilence-names:
    - "unsilence"
    - "unsilence me"
    - "unsilence-me"
    - "unsilence_me"
    - "unsilenceme"
  indicator:
    enabled: true
    text: "[SILENCED]"
    color: gray
    visible-range: 16
    show-on-unnamed-mobs: true
  consume-name-tag: true
  notify-player: true
```

<img src="assets/subsection-divider.svg" alt="" width="100%" />

### Experience bottle recipe

```yaml
experience-bottle-recipe:
  enabled: true
```

Set `enabled` to `false` and run `/vps reload` to disable the recipe at crafting tables and in Crafters. Players keep the progress they earned while the recipe was enabled. The plugin checks items already in a player's inventory on join and when you enable the recipe.

<img src="assets/subsection-divider.svg" alt="" width="100%" />

### Stackable consumables

```yaml
stackable-consumables:
  enabled: true
  # Separate size limits, valid range: 1-99.
  stew-stack-size: 16
  bucket-stack-size: 16
  cake-stack-size: 16
  boat-stack-size: 16
  minecart-stack-size: 16
  mushroom-stew: true
  rabbit-stew: true
  beetroot-soup: true
  suspicious-stew: true
  water-buckets: true
  lava-buckets: true
  milk-buckets: true
  powder-snow-buckets: true
  cake: true
  boats: true
  minecarts: true
```

Existing `config.yml` files receive **missing configuration keys automatically** during startup and `/vps reload`; administrator-defined values are not replaced. The migration makes a dated backup before modifying an existing file. The stack size override is an item metadata feature; test compatibility with other inventory plugins.

<img src="assets/subsection-divider.svg" alt="" width="100%" />

### Custom death messages (`config-deathmessages.yml`)

```yaml
death-messages:
  enabled: true
  replace-vanilla: true
  environment:
    enabled: true
    chance: 0.30
  messages:
    fall:
      - "{player} attempted to negotiate with gravity. Gravity declined."
    lava:
      - "{player} discovered that lava is not, in fact, a hot tub."
    pvp:
      - "{killer} sent {player} back to the respawn screen."
    generic:
      - "{player} discovered that Hard difficulty is aptly named."
```

This is a **shortened example**, not the full configurable library. The complete **164 bundled default messages across 19 categories** live in [`src/main/resources/config-deathmessages.yml`](src/main/resources/config-deathmessages.yml) and are loaded from `plugins/VanillaPlusSuite/config-deathmessages.yml` at runtime. The `{player}` placeholder identifies the deceased; `{killer}` is for PvP messages. Grave coordinates remain private.

**Automatic migration from earlier releases:** On server startup (and `/vps reload`), VanillaPlusSuite checks for the legacy `death-messages` section in `config.yml`. If no separate death-messages file exists, it copies the existing enable/replace/environment values and **all custom lists** to `config-deathmessages.yml`, filling missing categories with bundled defaults. It then removes the legacy section from `config.yml` and adds any missing main-config options without changing values already set by administrators. **Existing lists are preserved, not silently replaced by the larger default library.** To adopt the new default messages for an existing category, edit that category in the external file explicitly. If the external file already exists, it takes precedence; the legacy section is backed up before removal. Existing files are backed up as `config.yml.backup-YYYYMMDD-HHMMSS-SSS` (and similarly for the separate file if updated). Both YAML files reload with `/vps reload`; `/vps book reload` reloads handbook content only.

Migration stops rather than overwriting invalid YAML, and the last backup can be restored manually if necessary. Bukkit's YAML writer attempts to preserve comments, although it may normalize YAML formatting when adding missing settings.

<img src="assets/section-divider.svg" alt="" width="100%" />

## Design and compatibility notes

- Intended for near-vanilla **Hard Survival**: AFK status is cosmetic/social, while Armored Elytras and Silk Touch budding-amethyst harvesting are explicit gameplay exceptions.
- Other plugins managing scoreboards, custom inventories, item metadata, signs, display entities, or bee AI may cause conflicts. Test changes on a staging server.
- The Mob Silencing indicator uses independent text displays and updates their positions each tick near players; monitor performance with unusually large numbers of silenced mobs.
- Stacked foods, filled buckets, cakes, boats and minecarts need compatibility testing with other item-modifying plugins and automated inventory systems. Paper 26.4.1 tests covered powder snow placement, cancellation, an offhand stack with a full inventory and cauldrons.
- Experimental bee behaviour has not been fully validated over long periods.
- Passive item lifetimes may increase entity counts; indefinite preservation should be used cautiously. Only the configured animals’ own product drops qualify.
- Using workstations for Armored Elytras supports normal clicks and shift-clicks; test unusual third-party inventory interactions before production use.

<img src="assets/section-divider.svg" alt="" width="100%" />

## Project information

- **Plugin:** VanillaPlusSuite
- **Author:** iruixos
- **Platform:** Paper
- **Package:** `com.iruixos.vanillaplussuite`
- This project includes AI-assisted code. Version 1.6.0 was checked on disposable Paper servers with simulated players. Test your own production settings on a staging server.

<img src="assets/section-divider.svg" alt="" width="100%" />

## License

VanillaPlusSuite is licensed under the MIT License. See [LICENSE](LICENSE) for details.
