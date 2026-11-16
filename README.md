![VanillaPlusSuite Banner](assets/header2.png)

# VanillaPlusSuite

**Small quality-of-life improvements. Familiar vanilla survival.**

VanillaPlusSuite is a modular quality-of-life plugin for **Paper Minecraft servers**, developed by **iruixos**. It adds practical conveniences and optional safeguards while keeping survival gameplay recognizable: no free items, teleport-to-grave commands, automatic repairs, or artificially generated honey. This documentation covers **VanillaPlusSuite 1.5.1**.

## Features

| Module | What it does |
| --- | --- |
| **Anvil Preservation** | Warns when a heavily damaged anvil is near an anvil interaction. Does **not** prevent breakage or change vanilla anvil durability. Detection is approximate. |
| **Harvest Indicators** | Shows subtle particles near mature wheat, carrots, potatoes, beetroot, and nether wart. Does not harvest crops. |
| **Pet Protection** | Prevents direct player melee attacks against tamed animals, configurable for owned pets and other players' pets. Does not prevent indirect or environmental damage. |
| **Item Frame Lock** | Requires sneaking to rotate occupied item frames; optionally requires sneaking to break them. |
| **Iron Door & Trapdoor Interaction** | Lets players right-click iron doors and optionally iron trapdoors, with sound effects, redstone safeguards, and optional timed auto-close. |
| **Grave Coordinates** | Privately sends the player's death world and XYZ coordinates after respawn. Does not teleport or recover items. |
| **Tool Durability Warning** | Warns when tool durability drops below a configurable percentage. Does not repair items. |
| **Sign Editing Utilities** | Adds permission-controlled sign colours, RGB hex colours, glow controls, and styling commands, with ownership, waxed-sign, and WayBridge safeguards. |
| **Custom Death Messages** | Replaces vanilla death announcements with configurable, randomized, sometimes context-aware messages. Coordinates remain private. |
| **Bee Colony Cooperation** *(experimental)* | Helps nectar-carrying bees find other hives when their home hive is honey-full, and adds occupancy inspection, activity particles, improved hive selection, relocation assistance, and rain shelter behaviour. |
| **AFK Detection** | Automatically marks inactive players AFK or lets them toggle it using `/afk`, with configurable escalating manual-command cooldowns, Tab-list/overhead nametags, and announcements. No gameplay immunity. |
| **Armored Elytras** | Combine an Elytra and chestplate, keep their armor bonuses, then separate them; supports dropped-item or workstation GUI interactions. |
| **Persistent Passive Animal Drops** | Extend the ground lifetime of naturally produced eggs, armadillo scutes, tamed-cat morning gifts, and panda slimeballs, with an optional indefinite setting. |
| **Unusual Block Breakage** | Recover budding amethyst in Survival using a Silk Touch pickaxe. |
| **Mob Silencing** | Silence or unsilence mobs using specially named Name Tags, with a floating `[SILENCED]` indicator that preserves their real nametags. |
| **Stackable Consumables** | Stack stews and soups, water, lava, milk and powder snow buckets, cake, boats and minecarts; default 16-item stacks, with appropriate bowl and bucket returns. |
| **Welcome Book** | Gives new and existing players a customizable written handbook with clickable navigation, administrator replacements, and protected dropped copies. |

### Sign editing and WayBridge compatibility

Use `/sign glow [colour]` to enable glowing sign text and `/sign unglow` to disable it (see `/sign help` for the installed command syntax). Named dye colours such as `light_purple` and hex colours such as `#FFAAAA` are supported. Glow changes preserve existing sign text styling; vanilla sign glow applies to an entire sign face and does not accept a line number. Hex glow colours are approximated to a vanilla dye colour. Sign ownership and wax protections remain in force.

When **WayBridge** is installed, registered warp signs are protected against `/sign` editing, including administrative edits. VanillaPlusSuite uses WayBridge's registration API when available and fails closed if it cannot verify registration; this does not change ordinary sign styling.

### Iron doors and trapdoors

- **Players only:** right-click with the main hand to open or close an iron door or iron trapdoor; mobs do not gain manual access.
- **Iron doors:** both halves update together.
- **Iron trapdoors:** controlled by `iron-door-interaction.include-trapdoors`.
- **Redstone:** powered blocks are not manually overridden when `respect-redstone` is enabled; vanilla redstone still works.
- **Auto-close:** optionally closes a manually opened door/trapdoor after a configured delay. Manually closing it cancels its pending timer. A powered block is not forced closed by the timer.

### Bee Colony Cooperation — experimental

When a bee carries nectar and its **home hive is already at maximum honey level**, the plugin can temporarily assign it to an eligible nearby hive or nest. It attempts to restore the original home after the visit. This uses vanilla bee pollen-delivery mechanics: **the plugin does not directly increase honey levels or create bees**.

Other optional behaviours:

- **Hive occupancy inspection:** sneak-right-click a beehive or bee nest with an empty main hand to see occupancy and honey level.
- **Hive activity particles:** nearby players may see subtle particles when a monitored hive's honey level increases.
- **Improved hive selection:** bees without a valid home can seek available nearby hives.
- **Relocation assistance:** helps displaced/homeless bees find another hive.
- **Rain shelter:** allows homeless bees to seek shelter during rain; bees with homes keep their vanilla weather behaviour.

**Limitations:** temporary hive assignment and return-home tracking are best-effort because bees are not present as world entities while inside hives. Only loaded chunks are considered. Other plugins that change bee AI may interfere. Test this module before enabling it on a production server.

### AFK detection

Players automatically enter AFK status after a configurable inactivity period (five minutes by default). `/afk` manually toggles the status, subject to a configurable escalating cooldown intended to discourage chat announcement spam. Actual player movement input, looking around, chatting, commands other than `/afk`, interactions, and inventory activity can clear it. Passive displacement from mob collisions, flowing water, or knockback alone does not count as player activity. While AFK, the player's name is dark grey and `[AFK]` is yellow in the Tab list and, when supported by the viewer's scoreboard, the overhead nametag. The marker can appear as a prefix or suffix.

Public messages announce when someone goes AFK and returns; a separate private return confirmation is optional. Successful manual `/afk` uses increase the cooldown, while blocked attempts neither change AFK status nor broadcast a message. Natural AFK detection and activity-based clearing never use or advance this cooldown. All message strings and announcement toggles are configurable. AFK status **does not** grant damage immunity, prevent mob attacks, alter hunger, or otherwise change survival gameplay. The overhead display uses scoreboard teams and does not overwrite existing teams.

### Armored Elytras

Combine an Elytra with a chestplate on an **anvil**, either by dropping both items on top of it or by placing them into the **anvil GUI** (either slot order). The resulting Armored Elytra is wearable and retains the chestplate's armor properties. Separate it by dropping it onto a **grindstone** or using the **grindstone GUI**; both underlying items are returned. The GUI separation bypasses ordinary disenchanting, so the original enchantments are retained.

The plugin stores the original item data to support reconstruction. A Netherite chestplate can be salvaged if the dropped Armored Elytra is destroyed by fire or lava when the salvage option is enabled. When separating in the GUI, the chestplate goes into the player's inventory, or is dropped nearby if there is no room. The Elytra's durability is carried through separation; other changes made to a combined item may not be reflected in the stored originals.

These mechanics are a **clean-room implementation** and do not incorporate PaperTweaks source code. No special XP cost is charged for the custom anvil GUI combination.

### Persistent Passive Animal Drops

This module extends the time that certain **naturally produced items** stay on the ground: chicken eggs (including blue and brown eggs), armadillo scutes, morning gifts from tamed cats, and slimeballs from pandas. The bundled lifetime is **1,800 seconds (30 minutes)**. An optional indefinite mode overrides that timer, but is disabled by default and logs a server warning because accumulated item entities can affect performance.

Only qualifying item spawns are tracked. Detection uses the presence of an eligible nearby animal rather than a guaranteed producer identity, so an unrelated item that spawns very close to an animal may occasionally match. The plugin stores expiry metadata on tracked items; it does not make them invulnerable to pickup or destruction. Expiry is based on elapsed real-world time, including time when their chunks are unloaded.

### Unusual Block Breakage

In **Survival mode**, a player can harvest and keep **budding amethyst** using a pickaxe enchanted with **Silk Touch**. Without Silk Touch, budding amethyst retains normal break/drop behaviour. The plugin observes the completed, uncancelled break; protection plugins can still prevent collection. Other unusual blocks are not supported by this module yet.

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

### Stackable boats and minecarts

All vanilla **boats, rafts and chest-equipped variants**, plus **regular and specialized minecarts** (chest, hopper, TNT, etc.), can stack up to **16** by default. The two categories have independent limits (`boat-stack-size` and `minecart-stack-size`) and enable switches (`boats` and `minecarts`). Placing one vehicle should remove only one from its stack; vehicle placement, breaking and storage retain vanilla rules. Test stacked placements and breaking before production deployment.

### Welcome Book

The Welcome Book is a customizable Epic written handbook with a clickable table of contents, chapter links, and an alphabetical index with clickable page numbers. With the bundled defaults, the plugin gives each player one copy and queues existing players for delivery when they next join. Administrators can issue replacements with `/vps book give <online-player>`.

Edit the title, cover, and ordered chapter list in `plugins/VanillaPlusSuite/welcomebook/config-welcomebook.yml`. Edit the chapter text in `config-welcomebook-<id>.yml` in the same folder. Chapter IDs use lowercase letters and digits. The bundled examples cover rules, notes, plugins, and frequently asked questions. The editor supports basic Markdown, links to other chapters or pages, and HTTPS links. Reload handbook content with `/vps book reload`. Issued copies refresh in supported loaded inventories and displays, and copies in offline inventories refresh when players return.

Dropped official books have damage protection except in the void. To set an age limit, set `welcome-book.dropped-book.extended-despawn.lifetime-seconds` to a positive number. The default of `0` keeps dropped copies from despawning due to age.

Experimental lighting is enabled in the bundled configuration. It uses temporary native `LIGHT` blocks and records them in `welcomebook/dynamic-light-recovery.yml` for cleanup after a restart or chunk load. Set `welcome-book.dropped-book.dynamic-light.enabled` to `false` to disable it. Check region protection and recovery on a staging world before using it in production.

## Requirements

- **Server:** Paper 26.3 (source targets Paper API `26.3.build.244-stable`).
- **Java:** 25 (the Maven project compiles with `--release 25`).
- **Build from source:** Maven, run `mvn clean package`.
- **Runtime dependencies:** None declared; LuckPerms is optional for permissions management.

Folia compatibility is **not** claimed.

## Installation and updating

1. Download a compatible release JAR, or build from source with `mvn clean package`.
2. Place the JAR in `plugins/` on your Paper server.
3. Restart Paper to generate `config.yml` and `config-deathmessages.yml` in `plugins/VanillaPlusSuite/`.
4. Run `/vps reload` to apply config edits. Restart Paper after replacing the JAR.

**Upgrades** — Missing options are added automatically, and existing settings are preserved. The plugin backs up each existing file before rewriting it. Review both YAML files after the first restart, especially if you customized death messages.

## Commands

| Command | Description | Permission |
| --- | --- | --- |
| `/vps reload` | Reload both configuration files, relevant tasks, and Welcome Book content. | `vanillaplussuite.admin` |
| `/vps book` or `/vps book help` | Show available Welcome Book commands. | Everyone |
| `/vps book open` | Open the latest handbook in-game. | `welcome-book.commands.allow-players` or `vanillaplussuite.admin` |
| `/vps book menu` | Open the administrator’s book menu in-game. | `vanillaplussuite.admin` |
| `/vps book give <online-player>` | Give a player an official copy. | `vanillaplussuite.admin` |
| `/vps book reload` | Validate and reload handbook content. A failed reload keeps the previous book. | `vanillaplussuite.admin` |
| `/vps book backfill` | Queue eligible existing players for delivery on their next join. | `vanillaplussuite.admin` |
| `/vps book status` | Show handbook status and delivery counts. | `vanillaplussuite.admin` |
| `/afk` | Manually toggle AFK status (subject to a configurable cooldown). | `vanillaplussuite.afk` |
| `/sign color red [1-4]` | Colour all lines or the specified line on a targeted sign. | `vanillaplussuite.sign.color` |
| `/sign color #FF69B4 [1-4]` | Apply RGB text colour. | `vanillaplussuite.sign.hex` |
| `/sign bold [1-4]` | Toggle bold formatting. | `vanillaplussuite.sign.command`, `vanillaplussuite.sign.format` |
| `/sign italic [1-4]` | Toggle italic formatting. | `vanillaplussuite.sign.command`, `vanillaplussuite.sign.format` |
| `/sign reset [1-4]` | Reset sign line-level styling. | `vanillaplussuite.sign.command` |
| `/sign glow [colour]` | Enable glowing text; optionally select a named dye/hex colour. | `vanillaplussuite.sign.command` and applicable sign styling permission |
| `/sign unglow` | Remove glowing text from the targeted sign. | `vanillaplussuite.sign.command` |

Sign commands target the **front** of the sign you are looking at (default maximum distance: 6 blocks). Omit the optional line number to affect all four lines. Waxed signs and registered WayBridge signs cannot be changed. Normal players may only style recorded signs that they own; legacy/untracked signs require the administrative bypass permission. Sign formatting is not a replacement for a land-claim plugin.

### Sign command tab completion

`/sign` offers context-sensitive tab completion, filtered by the player's permissions and enabled configuration:

- `/sign <Tab>` — available subcommands (`help`, `color`, `bold`, `italic`, `reset`, `glow`, `unglow`).
- `/sign color <Tab>` — available named text colours (and a sample `#RRGGBB` value when hex colours are permitted).
- `/sign color red <Tab>` — line numbers `1`, `2`, `3`, `4` (omit the number to colour the whole sign).
- `/sign bold <Tab>`, `/sign italic <Tab>`, `/sign reset <Tab>` — line numbers `1` to `4`.
- `/sign glow <Tab>` — supported dye names and a sample hex colour. Glow affects the entire front face, so it has no line-number argument.
- `/sign unglow` and `/sign help` — no extra arguments.

Autocomplete does not bypass wax, sign ownership, WayBridge protection or other command checks.

### Sign formatting syntax

When the corresponding settings and permissions allow it, the sign editor accepts standard colour codes (`&aWelcome`), formatting (`&lImportant`), and RGB colours (`&#FF69B4Pink`). This module does not increase the vanilla sign character limit.

## Permissions

| Node | Purpose | Default |
| --- | --- | --- |
| `vanillaplussuite.admin` | Reload configuration and manage the Welcome Book | OP |
| `vanillaplussuite.afk` | `/afk` | Everyone |
| `vanillaplussuite.sign.color` | Named colours / legacy colour codes | Everyone |
| `vanillaplussuite.sign.hex` | RGB sign colours | Everyone |
| `vanillaplussuite.sign.format` | Text formatting | OP |
| `vanillaplussuite.sign.command` | Sign styling commands | Everyone |
| `vanillaplussuite.sign.admin` | Bypass sign ownership check | OP |

Permissions can be managed with LuckPerms. They do not override a disabled module.

## Configuration

Most module settings are in [`config.yml`](src/main/resources/config.yml). Death announcements use [`config-deathmessages.yml`](src/main/resources/config-deathmessages.yml). The examples below use the bundled defaults.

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

### Persistent passive animal drops

```yaml
persistent-passive-drops:
  enabled: true
  chicken-eggs: true
  armadillo-scutes: true
  cat-morning-gifts: true
  panda-slimeballs: true
  animal-detection-radius: 1.75
  lifetime-seconds: 1800
  # WARNING: Unlimited item lifetimes may cause server lag.
  # Overrides lifetime-seconds; disabled by default.
  indefinite: false
```

The animal-detection radius helps identify natural item spawns; it is not a guarantee of exact producer attribution. A finite lifetime is recommended on busy survival servers.

### Unusual block breakage

```yaml
unusual-block-breakage:
  enabled: true
  budding-amethyst: true
```

Only Silk Touch **pickaxes** in Survival can retrieve budding amethyst with this option enabled.

### Other module settings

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

Death coordinates are sent privately upon respawn and are held in memory only. The `grave-coordinates.send-on-death` key remains in the config but is not currently used to send a second message on death. Anvil preservation only *warns*; it does not prevent breaking. Tool durability warnings do not repair items.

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

> [!IMPORTANT]
> **Automatic migration from earlier releases:** On server startup (and `/vps reload`), VanillaPlusSuite checks for the legacy `death-messages` section in `config.yml`. If no separate death-messages file exists, it copies the existing enable/replace/environment values and **all custom lists** to `config-deathmessages.yml`, filling missing categories with bundled defaults. It then removes the legacy section from `config.yml` and adds any missing main-config options without changing values already set by administrators. **Existing lists are preserved, not silently replaced by the larger default library.** To adopt the new default messages for an existing category, edit that category in the external file explicitly. If the external file already exists, it takes precedence; the legacy section is backed up before removal. Existing files are backed up as `config.yml.backup-YYYYMMDD-HHMMSS-SSS` (and similarly for the separate file if updated). Both YAML files reload with `/vps reload`; `/vps book reload` reloads handbook content only.

Migration stops rather than overwriting invalid YAML, and the last backup can be restored manually if necessary. Bukkit's YAML writer attempts to preserve comments, although it may normalize YAML formatting when adding missing settings.

## Design and compatibility notes

- Intended for near-vanilla **Hard Survival**: AFK status is cosmetic/social, while Armored Elytras and Silk Touch budding-amethyst harvesting are explicit gameplay exceptions.
- Other plugins managing scoreboards, custom inventories, item metadata, signs, display entities, or bee AI may cause conflicts. Test changes on a staging server.
- The Mob Silencing indicator uses independent text displays and updates their positions each tick near players; monitor performance with unusually large numbers of silenced mobs.
- Stacked foods, filled buckets, cakes, boats, and minecarts need compatibility testing with other item-modifying plugins and automated inventory systems. Powder snow placement from a stack was verified after the v1.4.7 correction; full-inventory and cauldron cases still warrant testing.
- Experimental bee behaviour has not been fully validated over long periods, but looks good so far after a week or so.
- Passive item lifetimes may increase entity counts; indefinite preservation should be used cautiously. Passive drop attribution is proximity-based.
- Using workstations for Armored Elytras supports normal clicks and shift-clicks; test unusual third-party inventory interactions before production use.

## Project information

- **Plugin:** VanillaPlusSuite
- **Author:** iruixos
- **Platform:** Paper
- **Package:** `com.iruixos.vanillaplussuite`
- **Help website** [help.iruixos.com](https://help.iruixos.com)
- **Notes:** This project contains AI-generated code, but was tested by a human in a real PaperMC server :)

## License

VanillaPlusSuite is licensed under the MIT License. See [LICENSE](LICENSE) for details.
