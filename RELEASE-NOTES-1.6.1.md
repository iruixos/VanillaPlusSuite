# VanillaPlusSuite 1.6.1

![VanillaPlusSuite 1.6.1 Release](assets/releases/vanillaplussuite-1.6.1.png)

**Verified plugin list.** Both `/plugins` and `/pl` recognise `iruixosCourier` and group authenticated builds under **iruixos Plugins** for players and the console. Other builds stay visible in their usual Paper or Bukkit group.

VanillaPlusSuite checks signatures locally with the plugin’s own pinned public key. Selected older builds, including Superintendent, qualify by exact SHA-256 checksum. A familiar name alone is insufficient. The check runs in the background and affects only the display.

For manual installs and upgrades through Courier 0.1.0, place `vanillaplussuite-1.6.1.jar.sig` beside the matching JAR so the suite can verify itself. Courier 0.1.1 retains signatures for the updates it stages.

## Installation

For **Paper 26.4.1** on **Java 25**. Back up your server and stop Paper before a manual update. Replace the previous JAR with `vanillaplussuite-1.6.1.jar` and keep `vanillaplussuite-1.6.1.jar.sig` beside it in `plugins/`. Keep your existing data and configuration. Start Paper and check `/version VanillaPlusSuite`.

The detached signature covers the exact JAR. The release includes the public key `VanillaPlusSuite.pem` and `SHA256SUMS`. Keep the public key, source ZIP and checksum file outside the plugin directory.

## Verify the download

Compare the public key’s SHA-256 fingerprint in DER format with a [trusted copy of the VanillaPlusSuite public key](https://github.com/iruixos/Courier/blob/9c3acd9e72a48994c1e4bde52da1ad06f9e169a1/src/main/resources/com/iruixos/courier/keys/VanillaPlusSuite.pem). The expected fingerprint is `782d7219c6b7078a891d75deba8d4df2f4efbe226f9de1f18fc312746c059d32`.

```sh
openssl pkey -pubin -in VanillaPlusSuite.pem -outform DER | openssl dgst -sha256
openssl pkeyutl -verify -rawin -pubin -inkey VanillaPlusSuite.pem -sigfile vanillaplussuite-1.6.1.jar.sig -in vanillaplussuite-1.6.1.jar
```
