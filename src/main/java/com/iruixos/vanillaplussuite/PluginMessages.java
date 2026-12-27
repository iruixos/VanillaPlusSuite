package com.iruixos.vanillaplussuite;

import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.command.CommandSender;

/** Consistent player-facing chat identity, including configurable AFK strings. */
final class PluginMessages {
    private PluginMessages() {}

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();
    private static final String PREFIX = "&7[Vanilla+] &e";
    private static final Pattern LEADING_PREFIX = Pattern.compile(
            "^(?:&[0-9a-fk-or])*\\[Vanilla\\+\\](?:(?:&[0-9a-fk-or])|\\s)*", Pattern.CASE_INSENSITIVE);

    static Component format(String message) {
        // Older configs can use either § or & codes and already contain the plugin prefix.
        String normalized = message.replace('§', '&');
        return LEGACY.deserialize(PREFIX + LEADING_PREFIX.matcher(normalized).replaceFirst(""));
    }

    static void send(CommandSender recipient, String message) {
        recipient.sendMessage(format(message));
    }
}
