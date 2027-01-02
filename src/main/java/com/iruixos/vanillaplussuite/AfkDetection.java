package com.iruixos.vanillaplussuite;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Input;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.*;

/** Visual AFK status only; never modifies player invulnerability or game mechanics. */
final class AfkDetection implements Listener {
    private final JavaPlugin plugin;
    private final Map<UUID, Long> lastActivity = new HashMap<>();
    private record TabName(Component before, Component applied) {}

    private record OwnedTeam(Scoreboard board, String id, Team team, String entry) {
        void release() {
            // Bukkit can return a new wrapper for the same team. Compare the underlying team.
            if (!team.equals(board.getTeam(id))) return;
            team.removeEntry(entry);
            if (team.getSize() == 0) team.unregister();
        }
    }

    private final Map<UUID, TabName> tabNames = new HashMap<>();
    private final Map<UUID, OwnedTeam> ownedTeams = new HashMap<>();
    private boolean movement, looking;
    private double movementThresholdSquared;
    private final Set<UUID> afk = new HashSet<>();
    private final Set<UUID> privateAfk = new HashSet<>();
    // Manual /afk history is independent from natural inactivity detection.
    private final Map<UUID, ManualCooldown> manualCooldowns = new HashMap<>();

    private static final class ManualCooldown {
        int uses;
        long lastUseMillis;
        long blockedUntilMillis;
    }

    record ManualAfkResult(boolean accepted, boolean nowAfk, long remainingSeconds) {}

    private BukkitTask checkTask;

    AfkDetection(JavaPlugin plugin) { this.plugin = plugin; }

    void restart() {
        stop();
        if (!plugin.getConfig().getBoolean("afk-detection.enabled", true)) return;
        var config = plugin.getConfig();
        movement = config.getBoolean("afk-detection.activity.movement", true);
        looking = config.getBoolean("afk-detection.activity.look-around", true);
        double threshold = Math.max(0, config.getDouble("afk-detection.movement-threshold", 0.05));
        movementThresholdSquared = threshold * threshold;
        long now = System.currentTimeMillis();
        for (Player player : Bukkit.getOnlinePlayers()) lastActivity.put(player.getUniqueId(), now);
        long interval = Math.max(1, plugin.getConfig().getLong("afk-detection.check-interval-seconds", 5)) * 20L;
        checkTask = Bukkit.getScheduler().runTaskTimer(plugin, this::checkPlayers, interval, interval);
    }

    void stop() {
        if (checkTask != null) { checkTask.cancel(); checkTask = null; }
        for (UUID uuid : new HashSet<>(afk)) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null) clearAfk(player, false);
        }
        ownedTeams.values().forEach(OwnedTeam::release);
        ownedTeams.clear(); tabNames.clear(); afk.clear(); privateAfk.clear(); lastActivity.clear();
    }

    private void checkPlayers() {
        long now = System.currentTimeMillis();
        long timeout = Math.max(1, plugin.getConfig().getLong("afk-detection.timeout-seconds", 300)) * 1000L;
        // Avoid retaining offline players' expired cooldown history indefinitely.
        long resetAfter = resetAfterMillis();
        manualCooldowns.entrySet().removeIf(entry ->
                now >= entry.getValue().blockedUntilMillis
                && now - entry.getValue().lastUseMillis >= resetAfter);
        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID uuid = player.getUniqueId();
            lastActivity.putIfAbsent(uuid, now);
            if (!afk.contains(uuid) && now - lastActivity.get(uuid) >= timeout) setAfk(player);
        }
    }

    /** Only successful /afk invocations advance the escalating cooldown. */
    ManualAfkResult toggleManualAfk(Player player) {
        if (checkTask == null) return new ManualAfkResult(false, false, 0);
        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();
        ManualCooldown state = manualCooldowns.computeIfAbsent(uuid, ignored -> new ManualCooldown());

        // Never reset or shorten a cooldown that is already active.
        if (now < state.blockedUntilMillis) {
            long seconds = (state.blockedUntilMillis - now + 999L) / 1000L;
            return new ManualAfkResult(false, afk.contains(uuid), seconds);
        }

        // The escalation resets after the configured idle window since the last
        // successful manual invocation. Natural AFK changes don't affect this.
        if (state.uses > 0 && now - state.lastUseMillis >= resetAfterMillis()) {
            state.uses = 0;
        }
        state.uses++;
        state.lastUseMillis = now;
        long cooldownSeconds = configuredCooldownSeconds(state.uses);
        state.blockedUntilMillis = now + cooldownSeconds * 1000L;

        if (afk.contains(uuid)) {
            clearAfk(player, true);
            lastActivity.put(uuid, now);
        } else {
            lastActivity.putIfAbsent(uuid, now);
            setAfk(player);
        }
        return new ManualAfkResult(true, afk.contains(uuid), 0);
    }

    private long resetAfterMillis() {
        return Math.max(1L, plugin.getConfig().getLong(
                "afk-detection.manual-cooldown.reset-after-seconds", 300L)) * 1000L;
    }

    private long configuredCooldownSeconds(int useCount) {
        List<Integer> steps = plugin.getConfig().getIntegerList("afk-detection.manual-cooldown.steps-seconds");
        if (steps.isEmpty()) steps = List.of(0, 15, 30, 60, 900);
        // Repeated use past the last configured step keeps the final cooldown.
        return Math.max(0L, steps.get(Math.min(useCount, steps.size()) - 1));
    }

    boolean isAfk(UUID id) { return afk.contains(id); }

    boolean isRunning() { return checkTask != null; }

    private boolean enabled(String setting) {
        return checkTask != null && plugin.getConfig().getBoolean("afk-detection.activity." + setting, true);
    }

    private void activity(Player player) {
        if (checkTask == null) return;
        lastActivity.put(player.getUniqueId(), System.currentTimeMillis());
        if (afk.contains(player.getUniqueId())) clearAfk(player, true);
    }

    private boolean prefix() {
        return plugin.getConfig().getString("afk-detection.display.position", "suffix").equalsIgnoreCase("prefix");
    }

    private NamedTextColor color(String key, NamedTextColor fallback) {
        String configured = plugin.getConfig().getString("afk-detection.display." + key, "");
        NamedTextColor result = NamedTextColor.NAMES.value(configured.toLowerCase(Locale.ROOT));
        return result == null ? fallback : result;
    }

    private void setAfk(Player player) {
        UUID uuid = player.getUniqueId();
        if (!afk.add(uuid)) return;
        // The main scoreboard and announcements are global. Neither can safely
        // name someone hidden from even one recipient.
        if (!publiclyVisible(player)) {
            privateAfk.add(uuid);
            return;
        }
        String marker = plugin.getConfig().getString("afk-detection.display.marker", "[AFK]");
        NamedTextColor nameColor = color("name-color", NamedTextColor.DARK_GRAY);
        Component label = Component.text(marker, color("marker-color", NamedTextColor.YELLOW));
        boolean before = prefix();
        if (plugin.getConfig().getBoolean("afk-detection.display.tab-list", true)) {
            Component name = Component.text(player.getName(), nameColor);
            Component applied = before ? label.append(Component.space()).append(name) : name.append(Component.space()).append(label);
            tabNames.put(uuid, new TabName(player.playerListName(), applied));
            player.playerListName(applied);
        }
        if (plugin.getConfig().getBoolean("afk-detection.display.overhead-nametag", true)) {
            Scoreboard board = Bukkit.getScoreboardManager().getMainScoreboard();
            // Never hijack another plugin's existing team.
            String teamName = "vpsafk" + uuid.toString().replace("-", "").substring(0, 10);
            if (board.getEntryTeam(player.getName()) == null && board.getTeam(teamName) == null) {
                Team team = board.registerNewTeam(teamName);
                team.color(nameColor);
                if (before) team.prefix(label.append(Component.space()));
                else team.suffix(Component.space().append(label));
                team.addEntry(player.getName());
                ownedTeams.put(uuid, new OwnedTeam(board, teamName, team, player.getName()));
            }
        }
        announce(player, "broadcast-on-afk", "afk", "&7[Vanilla+] &e{player} &7is now AFK.");
    }

    static boolean publiclyVisible(Player player) {
        return Bukkit.getOnlinePlayers().stream().allMatch(viewer -> viewer == player || viewer.canSee(player));
    }

    @EventHandler public void onHide(PlayerHideEntityEvent event) {
        if (event.getEntity() instanceof Player hidden && afk.contains(hidden.getUniqueId())) {
            privateAfk.add(hidden.getUniqueId());
            removeDisplay(hidden);
        }
    }

    private void removeDisplay(Player player) {
        UUID uuid = player.getUniqueId();
        TabName tab = tabNames.remove(uuid);
        if (tab != null && tab.applied().equals(player.playerListName())) player.playerListName(tab.before());
        OwnedTeam team = ownedTeams.remove(uuid);
        if (team != null) team.release();
    }

    /** Announcements occur only for actual returns, never during cleanup or disconnect. */
    private void clearAfk(Player player, boolean announceReturn) {
        UUID uuid = player.getUniqueId();
        if (!afk.remove(uuid)) return;
        boolean wasPrivate = privateAfk.remove(uuid);
        removeDisplay(player);
        if (announceReturn) {
            if (!wasPrivate && publiclyVisible(player))
                announce(player, "broadcast-on-return", "return", "&7[Vanilla+] &e{player} &7is no longer AFK.");
            if (plugin.getConfig().getBoolean("afk-detection.messages.notify-on-return", true)) {
                String format = plugin.getConfig().getString("afk-detection.messages.private-return", "&7[Vanilla+] &eYour AFK status has been cleared.");
                PluginMessages.send(player, formatMessage(format, player));
            }
        }
    }

    private String formatMessage(String format, Player player) {
        return format.replace("{player}", player.getName());
    }

    private void announce(Player player, String toggle, String path, String fallback) {
        if (!plugin.getConfig().getBoolean("afk-detection.messages." + toggle, true)) return;
        String format = plugin.getConfig().getString("afk-detection.messages." + path, fallback);
        Bukkit.broadcast(PluginMessages.format(formatMessage(format, player)));
    }

    @EventHandler public void onJoin(PlayerJoinEvent event) {
        if (isRunning()) lastActivity.put(event.getPlayer().getUniqueId(), System.currentTimeMillis());
    }
    @EventHandler public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer(); clearAfk(player, false); lastActivity.remove(player.getUniqueId());
    }
    @EventHandler public void onMove(PlayerMoveEvent event) {
        if (!isRunning() || (!movement && !looking)) return;
        Location from = event.getFrom(), to = event.getTo();
        if (to == null) return;
        if (looking && (from.getYaw() != to.getYaw() || from.getPitch() != to.getPitch())) {
            activity(event.getPlayer());
            return;
        }
        // Currents, pistons and collisions can move an idle player without input.
        if (movement && Objects.equals(from.getWorld(), to.getWorld())
                && from.distanceSquared(to) >= movementThresholdSquared
                && moving(event.getPlayer().getCurrentInput())) activity(event.getPlayer());
    }

    private static boolean moving(Input input) {
        return input.isForward() || input.isBackward() || input.isLeft() || input.isRight() || input.isJump();
    }

    // The input event also handles the start of movement and jumping when
    // the player's location has not yet visibly changed (e.g. against a wall).
    @EventHandler public void onInput(PlayerInputEvent event) {
        if (isRunning() && movement && moving(event.getInput())) activity(event.getPlayer());
    }
    @EventHandler public void onInteract(PlayerInteractEvent event) { if (enabled("interactions")) activity(event.getPlayer()); }
    @EventHandler public void onInteractEntity(PlayerInteractEntityEvent event) { if (enabled("interactions")) activity(event.getPlayer()); }
    @EventHandler public void onInventoryClick(InventoryClickEvent event) { if (enabled("inventory") && event.getWhoClicked() instanceof Player player) activity(player); }
    @EventHandler public void onInventoryDrag(InventoryDragEvent event) { if (enabled("inventory") && event.getWhoClicked() instanceof Player player) activity(player); }
    @EventHandler public void onInventoryOpen(InventoryOpenEvent event) { if (enabled("inventory") && event.getPlayer() instanceof Player player) activity(player); }
    @EventHandler public void onCommand(PlayerCommandPreprocessEvent event) {
        if (!enabled("commands")) return;
        // A manual AFK toggle must not clear its own AFK status before execution.
        String command = event.getMessage().trim().split("\\s+", 2)[0];
        if (command.equalsIgnoreCase("/afk") || command.equalsIgnoreCase("/vanillaplussuite:afk")) return;
        activity(event.getPlayer());
    }
    @EventHandler public void onChat(AsyncChatEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        Bukkit.getScheduler().runTask(plugin, () -> {
            // Paper may deliver chat off the server thread while configuration is reloading.
            if (!enabled("chat")) return;
            Player player = Bukkit.getPlayer(uuid);
            if (player != null) activity(player);
        });
    }
}
