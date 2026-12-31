# VanillaPlusSuite 1.6.5

![VanillaPlusSuite 1.6.5 Release](assets/releases/vanillaplussuite-1.6.5.png)

## Leave a gap in a fence

**Sneak and right-click a fence with an empty main hand** to disconnect it from every wall touching it. Repeat to reconnect. You can still place blocks normally with a block in your main hand.

| Joined by default | After one click on the middle fence |
| :---: | :---: |
| ![The middle fence joins both stone posts](assets/fence-walls/joined.png) | ![The middle fence stands alone while the outer rails stay connected](assets/fence-walls/detached.png) |

- Players can walk through the new gap. Other fences, gates, logs and walls keep their usual connections.
- Everyone sees the same gap. It survives neighbour changes, chunk unloads, reloads and restarts. Break and replace the fence to start fresh.
- The gesture works in Survival and Creative and respects cancelled interactions.

## Server settings

The existing `fence-wall-connections.enabled` setting controls this feature. Set it to `true` in `plugins/VanillaPlusSuite/config.yml` and run `/vps reload`. New and existing fences join walls automatically. Select gaps individually in game.

The default is `false`. Switching it off restores vanilla connections as chunks load and disables the gesture. Saved choices apply again if you turn it back on.

## Installation

Back up your worlds and plugin data together. Use Courier or stop Paper and replace the previous plugin pair with `vanillaplussuite-1.6.5.jar` and `vanillaplussuite-1.6.5.jar.sig`. Keep your existing configuration. Start Paper and confirm the version.

Paper 26.4.1 · Java 25 · [Fence guide](README.md#fences-and-walls) · [Source tag](https://github.com/iruixos/VanillaPlusSuite/tree/release-1.6.5)
