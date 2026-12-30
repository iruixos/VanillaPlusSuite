# VanillaPlusSuite 1.6.4

![VanillaPlusSuite 1.6.4 Release](assets/releases/vanillaplussuite-1.6.4.png)

**Fences can now join walls.** The rails extend in the fence’s own material to the stone post. The wall keeps its normal shape, including its connections to other walls, gates and solid blocks.

| Off by default | Enabled |
| :---: | :---: |
| ![Separate Poplar Fence and lantern-topped Stone Brick Wall](assets/fence-walls/disabled.png) | ![The two wooden rails meet the stone post](assets/fence-walls/enabled.png) |

Place either block first or enable the setting for existing builds. All 14 fence types and 37 wall types were tested on Paper 26.4.1 build 88 beta. Players can use the vanilla client.

## Enable or disable

Set `fence-wall-connections.enabled` to `true` in `plugins/VanillaPlusSuite/config.yml` and run `/vps reload`. Set it to `false` and reload to undo the joins. Loaded builds update in batches. Other builds update as their chunks load.

## Installation

Use Courier or stop Paper and replace the previous JAR and signature with `vanillaplussuite-1.6.4.jar` and `vanillaplussuite-1.6.4.jar.sig`. Keep the plugin data folder. Start Paper and check the version. The configuration upgrade backs up changed YAML files and keeps existing settings.

Java 25 · [Fence guide](README.md#fences-and-walls) · [Source tag](https://github.com/iruixos/VanillaPlusSuite/tree/release-1.6.4)
