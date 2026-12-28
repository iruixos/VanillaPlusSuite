# VanillaPlusSuite 1.6.2

![VanillaPlusSuite 1.6.2 Release](assets/releases/vanillaplussuite-1.6.2.png)

**Players can now use `/ping`** to see a private reply such as `Pong! Your estimated latency is 42 ms.` It reads Paper’s existing estimate in milliseconds. Players on Velocity can use the same command. A proxy, the client and server load can all influence the number.

The permission `vanillaplussuite.ping` is enabled for players by default. The command only shows your own connection. If another plugin owns `/ping`, use `/vanillaplussuite:ping`.

**Verified plugin list** now recognises signed Superintendent releases. The three exact development builds remain recognised by their previous checksums. This release includes the detached signatures for Superintendent 0.1.0 and Courier 0.1.2 for installations without their sidecar files.

## Installation

No configuration changes are needed. Let Courier stage the update, or stop Paper and replace the old JAR with `vanillaplussuite-1.6.2.jar` and its matching `vanillaplussuite-1.6.2.jar.sig`. Keep the plugin data directory. Start Paper and confirm the version.

Paper 26.4.1 build 88 beta and Java 25. [Commands](README.md#commands) · [Source tag](https://github.com/iruixos/VanillaPlusSuite/tree/release-1.6.2)
