# VanillaPlusSuite 1.6.7

![VanillaPlusSuite 1.6.7 Release](assets/releases/vanillaplussuite-1.6.7.png)

**Security update for Paper 26.4.1 and Java 25.** Tested on Paper build 88.

## Changes

- A new sign records its placer when Paper opens the placement editor. Later text edits cannot claim an older sign. Untracked signs still require `vanillaplussuite.sign.admin` for styling commands.
- Sign and fence changes check server build limits and available protection providers. Mob tags and book lights respect the relevant WorldGuard checks. Hidden players no longer trigger public AFK markers or name suggestions for viewers who cannot see them.
- Death chests and Armored Elytras validate stored item lengths and structure before decoding. An oversized original item is refused before combining it. Existing supported item formats remain readable.
- Large emergency death receipts can survive a player save. If neither the grave nor its emergency receipt can be saved, the original drops stay with Paper.

Back up player data, worlds and `plugins/VanillaPlusSuite/` together. Keep the death chest records when updating. Existing private timers and items already taken from public chests carry over.

## Manual update

1. Stop Paper and back up the worlds, player data, plugin data and current JAR together.
2. Verify `vanillaplussuite-1.6.7.jar` and its signature. Replace the previous VanillaPlusSuite JAR and keep `vanillaplussuite-1.6.7.jar.sig` beside the new JAR in `plugins/`. Keep the existing data folder.
3. Restart Paper and check for `VanillaPlusSuite v1.6.7` in the console. Review any protection or recovery warnings before players join.

## Verify the download

Compare the SHA-256 fingerprint with a [trusted copy of the VanillaPlusSuite public key](https://github.com/iruixos/Courier/blob/9c3acd9e72a48994c1e4bde52da1ad06f9e169a1/src/main/resources/com/iruixos/courier/keys/VanillaPlusSuite.pem). The expected fingerprint of the DER key is `782d7219c6b7078a891d75deba8d4df2f4efbe226f9de1f18fc312746c059d32`. Use OpenSSL 3 for these checks.

```sh
openssl pkey -pubin -in VanillaPlusSuite.pem -outform DER | openssl dgst -sha256
openssl pkeyutl -verify -rawin -pubin -inkey VanillaPlusSuite.pem -sigfile vanillaplussuite-1.6.7.jar.sig -in vanillaplussuite-1.6.7.jar
```
