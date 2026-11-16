package com.iruixos.vanillaplussuite;

import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import java.util.regex.Pattern;

/** Consistent player-facing chat identity, including configurable AFK strings. */
final class PluginMessages {
    private PluginMessages() {}

    private static final String PREFIX = ChatColor.GRAY + "[Vanilla+] " + ChatColor.YELLOW;
    private static final Pattern LEADING_PREFIX = Pattern.compile(
            "^(?:§[0-9a-fk-or])*\\[Vanilla\\+\\](?:(?:§[0-9a-fk-or])|\\s)*", Pattern.CASE_INSENSITIVE);

    static String format(String message) {
        // A configurable message might already start with a styled [Vanilla+] prefix.
        // Replace just that prefix so it cannot be duplicated or differently coloured.
        String coloured = ChatColor.translateAlternateColorCodes('&', message);
        return PREFIX + LEADING_PREFIX.matcher(coloured).replaceFirst("");
    }

    static void send(CommandSender recipient, String message) {
        recipient.sendMessage(format(message));
    }

    static void sendStyled(CommandSender recipient, String styledBody) {
        recipient.sendMessage(PREFIX + styledBody);
    }
}
