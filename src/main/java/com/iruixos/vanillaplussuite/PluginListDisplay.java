package com.iruixos.vanillaplussuite;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.server.PluginEnableEvent;
import org.bukkit.event.server.ServerCommandEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginDescriptionFile;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

final class PluginListDisplay implements Listener {
    private static final String PERMISSION = "bukkit.command.plugins";
    private static final TextColor PAPER_COLOR = TextColor.color(2, 136, 209);
    private static final TextColor BUKKIT_COLOR = TextColor.color(237, 129, 6);
    private static final int PLUGINS_PER_ROW = 10;

    private final VanillaPlusSuite suite;
    private final PluginSignatures signatures;

    PluginListDisplay(VanillaPlusSuite suite) {
        this(suite, PluginSignatures.load(suite));
    }

    PluginListDisplay(VanillaPlusSuite suite, PluginSignatures signatures) {
        this.suite = suite;
        this.signatures = signatures;
        for (Plugin plugin : suite.getServer().getPluginManager().getPlugins()) {
            signatures.observe(plugin);
        }
    }

    @EventHandler
    public void onPluginEnable(PluginEnableEvent event) {
        signatures.observe(event.getPlugin());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerCommand(PlayerCommandPreprocessEvent event) {
        if (shouldDisplay(event.getPlayer(), event.getMessage())) {
            event.setCancelled(true);
            display(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onConsoleCommand(ServerCommandEvent event) {
        if (event.getSender() instanceof ConsoleCommandSender console && shouldDisplay(console, event.getCommand())) {
            event.setCancelled(true);
            display(console);
        }
    }

    private boolean shouldDisplay(CommandSender sender, String command) {
        String label = command.strip();
        if (label.startsWith("/")) {
            label = label.substring(1);
        }
        return (label.equalsIgnoreCase("plugins") || label.equalsIgnoreCase("pl"))
                && sender.hasPermission(PERMISSION);
    }

    @SuppressWarnings("deprecation") // Bukkit-format plugins expose PluginDescriptionFile as their metadata.
    private void display(CommandSender sender) {
        Plugin[] plugins = suite.getServer().getPluginManager().getPlugins();
        Arrays.sort(plugins, Comparator.comparing(Plugin::getName, String.CASE_INSENSITIVE_ORDER));
        List<Plugin> inHouse = new ArrayList<>();
        List<Plugin> paper = new ArrayList<>();
        List<Plugin> bukkit = new ArrayList<>();
        for (Plugin plugin : plugins) {
            if (signatures.verified(plugin)) {
                inHouse.add(plugin);
            } else if (plugin.getPluginMeta() instanceof PluginDescriptionFile) {
                bukkit.add(plugin);
            } else {
                paper.add(plugin);
            }
        }

        boolean colored = sender instanceof Player;
        String total = "Server Plugins (" + plugins.length + "):";
        sender.sendMessage(Component.text(colored ? "ℹ " + total : total));
        sendGroup(sender, "iruixos Plugins", NamedTextColor.LIGHT_PURPLE, inHouse, colored);
        sendGroup(sender, "Paper Plugins", PAPER_COLOR, paper, colored);
        sendGroup(sender, "Bukkit Plugins", BUKKIT_COLOR, bukkit, colored);
    }

    private void sendGroup(CommandSender sender, String title, TextColor color, List<Plugin> plugins, boolean colored) {
        if (plugins.isEmpty()) {
            return;
        }
        sender.sendMessage(Component.text(title + " (" + plugins.size() + "):", colored ? color : null));
        for (int start = 0; start < plugins.size(); start += PLUGINS_PER_ROW) {
            TextComponent.Builder row = Component.text().append(start == 0
                    ? Component.text(" - ", colored ? NamedTextColor.DARK_GRAY : null)
                    : Component.space());
            int end = Math.min(start + PLUGINS_PER_ROW, plugins.size());
            for (int index = start; index < end; index++) {
                if (index > start) {
                    row.append(Component.text(", "));
                }
                Plugin plugin = plugins.get(index);
                TextColor status = plugin.isEnabled() ? NamedTextColor.GREEN : NamedTextColor.RED;
                Component name = Component.text(plugin.getName(), colored ? status : null);
                if (colored) {
                    name = name.clickEvent(ClickEvent.runCommand("/version " + plugin.getName()));
                }
                row.append(name);
            }
            sender.sendMessage(row.build());
        }
    }
}
