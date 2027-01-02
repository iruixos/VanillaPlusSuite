package com.iruixos.vanillaplussuite;

import io.papermc.paper.event.player.PlayerOpenSignEvent;
import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.type.Door;
import org.bukkit.block.data.type.TrapDoor;
import org.bukkit.block.sign.Side;
import org.bukkit.block.sign.SignSide;
import org.bukkit.command.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.Plugin;
import java.lang.reflect.Method;
import java.lang.reflect.InvocationTargetException;
import org.bukkit.scheduler.BukkitTask;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class VanillaPlusSuite extends JavaPlugin implements Listener, CommandExecutor, TabCompleter {
    private NamespacedKey graveKey;
    private final Set<String> unavailableProtection = new HashSet<>();
    private final Map<String, Long> notices = new HashMap<>();
    private long nextNoticeSweep;
    private BukkitTask harvestTask;
    private final Map<Location, BukkitTask> ironDoorCloseTasks = new HashMap<>();
    private final Random random = new Random();
    private NamespacedKey signOwnerKey;
    private boolean wayBridgeMissingApiWarned;
    private BeeColonyCooperation beeColony;
    private AfkDetection afkDetection;
    private ArmoredElytras armoredElytras;
    private PersistentPassiveDrops persistentPassiveDrops;
    private MobSilencing mobSilencing;
    private EndCityShulkers endCityShulkers;
    private StackableConsumables stackableConsumables;
    private ExperienceBottleRecipe experienceBottleRecipe;
    private FenceWallConnections fenceWallConnections;
    private WelcomeBook welcomeBook;
    private DeathMessagesConfig deathMessagesConfig;
    private DeathChests deathChests;
    private final Map<PlayerDeathEvent, DeathMessages.Epitaph> deathText = new WeakHashMap<>();

    @Override public void onEnable() {
        printStartupBanner();
        saveDefaultConfig();
        deathMessagesConfig = new DeathMessagesConfig(this);
        try {
            deathMessagesConfig.reloadAndMigrate();
            reloadConfig();
        } catch (Exception e) {
            getLogger().severe("Cannot load VanillaPlusSuite configuration: " + e.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        graveKey = new NamespacedKey(this, "pending_grave");
        signOwnerKey = new NamespacedKey(this, "sign_owner");
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getPluginManager().registerEvents(new PluginListDisplay(this), this);
        getServer().getPluginManager().registerEvents(new InventoryTotems(this), this);
        deathChests = new DeathChests(this, java.time.Clock.systemDefaultZone());
        getServer().getPluginManager().registerEvents(deathChests, this);
        getServer().getPluginManager().registerEvents(new DeathChestProtection(deathChests), this);
        deathChests.start();
        Objects.requireNonNull(getCommand("vps")).setExecutor(this);
        Objects.requireNonNull(getCommand("vps")).setTabCompleter(this);
        Objects.requireNonNull(getCommand("sign")).setExecutor(this);
        Objects.requireNonNull(getCommand("sign")).setTabCompleter(this);
        Objects.requireNonNull(getCommand("afk")).setExecutor(this);
        Objects.requireNonNull(getCommand("ping")).setExecutor(this);
        startHarvestTask();
        beeColony = new BeeColonyCooperation(this);
        getServer().getPluginManager().registerEvents(beeColony, this);
        beeColony.restart();
        afkDetection = new AfkDetection(this);
        getServer().getPluginManager().registerEvents(afkDetection, this);
        afkDetection.restart();
        armoredElytras = new ArmoredElytras(this);
        getServer().getPluginManager().registerEvents(armoredElytras, this);
        armoredElytras.restart();
        persistentPassiveDrops = new PersistentPassiveDrops(this);
        getServer().getPluginManager().registerEvents(persistentPassiveDrops, this);
        persistentPassiveDrops.restart();
        getServer().getPluginManager().registerEvents(new UnusualBlockBreakage(this), this);
        mobSilencing = new MobSilencing(this);
        getServer().getPluginManager().registerEvents(mobSilencing, this);
        mobSilencing.restart();
        endCityShulkers = new EndCityShulkers(this);
        endCityShulkers.restart();
        stackableConsumables = new StackableConsumables(this);
        getServer().getPluginManager().registerEvents(stackableConsumables, this);
        stackableConsumables.restart();
        experienceBottleRecipe = new ExperienceBottleRecipe(this);
        getServer().getPluginManager().registerEvents(experienceBottleRecipe, this);
        experienceBottleRecipe.refresh();
        fenceWallConnections = new FenceWallConnections(this);
        getServer().getPluginManager().registerEvents(fenceWallConnections, this);
        fenceWallConnections.refresh();
        welcomeBook = new WelcomeBook(this);
        getServer().getPluginManager().registerEvents(welcomeBook, this);
        welcomeBook.start();
        verifyWayBridgeIntegration();
    }
    /** Always prints a compact banner when the plugin is enabled. */
    private void printStartupBanner() {
        String pluginVersion = getPluginMeta().getVersion();
        String minecraftVersion = Bukkit.getMinecraftVersion();
        String[] lines = {
                "[V+] VanillaPlusSuite v" + pluginVersion,
                "     by iruixos",
                "     Paper " + minecraftVersion + " / MC " + minecraftVersion
        };
        int width = 0;
        for (String line : lines) width = Math.max(width, line.length());
        String border = "+" + "-".repeat(width + 2) + "+";

        getLogger().info("");
        getLogger().info("  " + border);
        for (String line : lines) {
            getLogger().info("  | " + String.format(Locale.ROOT, "%-" + width + "s", line) + " |");
        }
        getLogger().info("  " + border);
        getLogger().info("");
    }

    @Override public void onDisable() {
        if (deathChests != null) deathChests.stop();
        if (harvestTask != null) harvestTask.cancel();
        cancelAllIronDoorTimers();
        if (beeColony != null) beeColony.stop();
        if (afkDetection != null) afkDetection.stop();
        if (armoredElytras != null) armoredElytras.stop();
        if (persistentPassiveDrops != null) persistentPassiveDrops.stop();
        if (mobSilencing != null) mobSilencing.stop();
        if (endCityShulkers != null) endCityShulkers.stop();
        if (stackableConsumables != null) stackableConsumables.stop();
        if (experienceBottleRecipe != null) experienceBottleRecipe.stop();
        if (fenceWallConnections != null) fenceWallConnections.stop();
        if (welcomeBook != null) welcomeBook.stop();
    }

    private void cancelAllIronDoorTimers() {
        for (BukkitTask task : ironDoorCloseTasks.values()) task.cancel();
        ironDoorCloseTasks.clear();
    }

    private void cancelIronDoorTimer(Location location) {
        BukkitTask previous = ironDoorCloseTasks.remove(location);
        if (previous != null) previous.cancel();
    }

    private boolean on(String module) { return getConfig().getBoolean(module + ".enabled", true); }
    private void message(Player p, String text) { PluginMessages.send(p, text); }
    private boolean cooldown(String key, int seconds) {
        long now = System.currentTimeMillis();
        if (now >= nextNoticeSweep) {
            notices.values().removeIf(until -> until <= now);
            nextNoticeSweep = now + 60_000;
        }
        if (now < notices.getOrDefault(key, 0L)) return false;
        if (seconds > 0) notices.put(key, now + seconds * 1000L);
        return true;
    }
    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("ping")) {
            if (args.length != 0) {
                PluginMessages.send(sender, "Use /ping to check your own latency.");
            } else if (sender instanceof Player player) {
                int latency = player.getPing();
                PluginMessages.send(player, latency < 0
                        ? "Pong! Your latency estimate is unavailable."
                        : "Pong! Your estimated latency is " + latency + " ms.");
            } else {
                PluginMessages.send(sender, "Pong! Run /ping in game to see your latency.");
            }
            return true;
        }
        if (command.getName().equalsIgnoreCase("afk")) {
            if (!(sender instanceof Player player)) {
                PluginMessages.send(sender, "Only players can use /afk.");
                return true;
            }
            if (args.length != 0) {
                message(player, "Usage: /afk");
                return true;
            }
            if (afkDetection == null || !afkDetection.isRunning()) {
                message(player, "AFK detection is disabled.");
                return true;
            }
            AfkDetection.ManualAfkResult result = afkDetection.toggleManualAfk(player);
            if (!result.accepted()) {
                message(player, "Please wait " + result.remainingSeconds() + " second(s) before using /afk again.");
                return true;
            }
            if (result.nowAfk()) message(player, "You are now marked as AFK.");
            return true;
        }
        if (command.getName().equalsIgnoreCase("sign")) return signCommand(sender, args);
        if (args.length == 1 && args[0].equalsIgnoreCase("recover") && sender instanceof Player player) {
            deathChests.recover(player, true);
            return true;
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("book")) {
            if (welcomeBook != null) welcomeBook.command(sender, args);
            return true;
        }
        if (!sender.hasPermission("vanillaplussuite.admin")) { PluginMessages.send(sender, "No permission."); return true; }
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            try {
                deathMessagesConfig.reloadAndMigrate();
            } catch (Exception e) {
                PluginMessages.send(sender, "Reload aborted. Check config.yml and config-deathmessages.yml in the console.");
                getLogger().severe("Configuration reload failed: " + e.getMessage());
                return true;
            }
            reloadConfig();
            startHarvestTask();
            deathChests.reload();
            cancelAllIronDoorTimers();
            beeColony.restart();
            afkDetection.restart();
            armoredElytras.restart();
            persistentPassiveDrops.restart();
            mobSilencing.restart();
            endCityShulkers.restart();
            stackableConsumables.restart();
            experienceBottleRecipe.refresh();
            fenceWallConnections.refresh();
            boolean bookReady = welcomeBook.reload();
            PluginMessages.send(sender, bookReady ? "VanillaPlusSuite configuration reloaded."
                    : "VanillaPlusSuite reloaded. The Welcome Book chapter configuration was rejected; check the console.");
            return true;
        }
        PluginMessages.send(sender, "Usage: /vps reload | /vps book | /vps recover"); return true;
    }
    // Context-aware /sign completions. Suggestions mirror the permissions and
    // config checks made by signCommand; the command handler remains authoritative.
    private static final List<String> SIGN_TEXT_COLORS = List.of(
            "black", "dark_blue", "dark_green", "dark_aqua", "dark_red",
            "dark_purple", "gold", "gray", "dark_gray", "blue", "green",
            "aqua", "red", "light_purple", "yellow", "white");
    private static final List<String> SIGN_GLOW_COLORS = List.of(
            "white", "orange", "magenta", "light_blue", "yellow", "lime",
            "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown",
            "green", "red", "black", "light_purple", "dark_purple", "gold",
            "aqua", "dark_aqua", "dark_blue", "dark_green", "dark_red", "dark_gray");
    private static final List<String> SIGN_LINES = List.of("1", "2", "3", "4");

    private static List<String> matchingCompletions(Collection<String> options, String input) {
        String prefix = input.toLowerCase(Locale.ROOT);
        return options.stream().filter(option -> option.toLowerCase(Locale.ROOT).startsWith(prefix))
                .distinct().sorted().toList();
    }

    @Override public List<String> onTabComplete(CommandSender sender, Command command,
                                                  String alias, String[] args) {
        if (command.getName().equalsIgnoreCase("vps")) {
            if (args.length == 1) {
                List<String> options = new ArrayList<>();
                if (sender instanceof Player) options.add("recover");
                if (sender.hasPermission("vanillaplussuite.admin")) options.add("reload");
                if (sender.hasPermission("vanillaplussuite.admin") || (sender instanceof Player && getConfig().getBoolean("welcome-book.commands.allow-players", true))) options.add("book");
                return matchingCompletions(options, args[0]);
            }
            if (args.length >= 2 && args[0].equalsIgnoreCase("book") && welcomeBook != null) return welcomeBook.tab(sender, args);
            return Collections.emptyList();
        }
        if (!command.getName().equalsIgnoreCase("sign")) return Collections.emptyList();
        if (!(sender instanceof Player player) || args.length == 0
                || !on("sign-editing")
                || !getConfig().getBoolean("sign-editing.commands.enabled", true)) {
            return Collections.emptyList();
        }
        boolean named = getConfig().getBoolean("sign-editing.allow-color-codes", true)
                && player.hasPermission("vanillaplussuite.sign.color");
        boolean hex = getConfig().getBoolean("sign-editing.allow-hex-colors", false)
                && player.hasPermission("vanillaplussuite.sign.hex");
        boolean signCommand = player.hasPermission("vanillaplussuite.sign.command");
        boolean format = signCommand && getConfig().getBoolean("sign-editing.allow-format-codes", false)
                && player.hasPermission("vanillaplussuite.sign.format");
        boolean glow = signCommand && getConfig().getBoolean("sign-editing.allow-glowing-text", true);

        if (args.length == 1) {
            List<String> actions = new ArrayList<>();
            actions.add("help");
            if (named || hex) actions.add("color");
            if (format) { actions.add("bold"); actions.add("italic"); }
            if (signCommand) actions.add("reset");
            if (glow) { actions.add("glow"); actions.add("unglow"); }
            return matchingCompletions(actions, args[0]);
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        if (action.equals("color")) {
            if (!named && !hex) return Collections.emptyList();
            if (args.length == 2) {
                List<String> colors = new ArrayList<>();
                if (named) colors.addAll(SIGN_TEXT_COLORS);
                if (hex) colors.add("#FF69B4"); // Example of supported #RRGGBB input.
                return matchingCompletions(colors, args[1]);
            }
            if (args.length == 3 && isUsableTextColor(args[1], named, hex)) {
                return matchingCompletions(SIGN_LINES, args[2]);
            }
        } else if (action.equals("glow") && glow) {
            if (args.length == 2) {
                List<String> colors = new ArrayList<>();
                if (named) colors.addAll(SIGN_GLOW_COLORS);
                if (hex) colors.add("#FFAAAA"); // Approximate to nearest dye.
                return matchingCompletions(colors, args[1]);
            }
            // Glow is per-face, not per-line; no line-number suggestions.
        } else if ((action.equals("bold") || action.equals("italic")) && format
                || action.equals("reset") && signCommand) {
            if (args.length == 2) return matchingCompletions(SIGN_LINES, args[1]);
        }
        return Collections.emptyList();
    }

    private static boolean isUsableTextColor(String input, boolean named, boolean hex) {
        if (hex && input.matches("(?i)#[0-9a-f]{6}")) return true;
        return named && SIGN_TEXT_COLORS.contains(input.toLowerCase(Locale.ROOT).replace('-', '_'));
    }

    /**
     * Optional WayBridge read-only contract:
     * public boolean isRegisteredSign(org.bukkit.block.Block block)
     *
     * We never inspect sign text, guess PDC keys, or read WayBridge's database.
     * If an installed provider cannot answer, leave its signs alone.
     */
    private boolean canModifyWithWayBridge(Block target, Player player, boolean notify) {
        Plugin wayBridge = getServer().getPluginManager().getPlugin("WayBridge");
        if (wayBridge == null) return true;
        if (!wayBridge.isEnabled()) return rejectUnknownWayBridgeState(player, notify, "Provider disabled");

        try {
            Method lookup = wayBridge.getClass().getMethod("isRegisteredSign", Block.class);
            if (lookup.getReturnType() != boolean.class && lookup.getReturnType() != Boolean.class) {
                return rejectUnknownWayBridgeState(player, notify, "Unexpected return type");
            }
            Object result = lookup.invoke(wayBridge, target);
            if (!(result instanceof Boolean registered)) {
                return rejectUnknownWayBridgeState(player, notify, "Missing registration result");
            }
            wayBridgeMissingApiWarned = false;
            if (registered) {
                if (notify && player != null) {
                    message(player, "This sign is managed by WayBridge and cannot be modified.");
                }
                return false;
            }
            return true;
        } catch (NoSuchMethodException ex) {
            return rejectUnknownWayBridgeState(player, notify, "WayBridge has no public isRegisteredSign(Block) method");
        } catch (IllegalAccessException | InvocationTargetException | SecurityException | LinkageError ex) {
            return rejectUnknownWayBridgeState(player, notify, "WayBridge registration check failed: " + ex.getClass().getSimpleName());
        }
    }

    private boolean rejectUnknownWayBridgeState(Player player, boolean notify, String reason) {
        if (!wayBridgeMissingApiWarned) {
            getLogger().warning("WayBridge sign-registration integration unavailable (" + reason
                    + "). VanillaPlusSuite sign edits are blocked until the check is available.");
            wayBridgeMissingApiWarned = true;
        }
        if (notify && player != null) {
            message(player, "Sign editing is unavailable while WayBridge's registration check is not accessible.");
        }
        return false;
    }

    private void verifyWayBridgeIntegration() {
        Plugin wayBridge = getServer().getPluginManager().getPlugin("WayBridge");
        if (wayBridge == null || !wayBridge.isEnabled()) return;
        try {
            Method lookup = wayBridge.getClass().getMethod("isRegisteredSign", Block.class);
            if (lookup.getReturnType() != boolean.class && lookup.getReturnType() != Boolean.class) {
                rejectUnknownWayBridgeState(null, false, "Unexpected return type");
            } else {
                getLogger().info("WayBridge registered-sign checks enabled.");
            }
        } catch (NoSuchMethodException | SecurityException ex) {
            rejectUnknownWayBridgeState(null, false, "Missing public isRegisteredSign(Block) method");
        }
    }

    boolean allowsBookLight(Block block) {
        return BuildAccess.allowed(getServer(), null, block.getLocation())
                && worldGuardAllows(() -> WorldGuardAccess.allowsBookLight(block));
    }

    boolean allowsMobTag(Player player, org.bukkit.entity.LivingEntity mob) {
        return worldGuardAllows(() -> WorldGuardAccess.allowsEntityUse(player, mob));
    }

    private boolean worldGuardAllows(java.util.function.BooleanSupplier query) {
        var guard = getServer().getPluginManager().getPlugin("WorldGuard");
        if (guard == null) return true;
        try {
            return guard.isEnabled() && query.getAsBoolean();
        } catch (RuntimeException | LinkageError error) {
            if (unavailableProtection.add("WorldGuard")) getLogger().warning("WorldGuard check failed: " + error);
            return false;
        }
    }

    boolean allowsBlockEdit(Player player, Block block) {
        if (!BuildAccess.allowed(getServer(), player, block.getLocation())) return false;
        for (String provider : List.of("WorldGuard", "LWC")) {
            Plugin installed = getServer().getPluginManager().getPlugin(provider);
            if (installed == null) continue;
            if (!installed.isEnabled()) return false;
            try {
                if (provider.equals("WorldGuard")) {
                    if (!WorldGuardAccess.allowsBlockEdit(player, block)) return false;
                } else {
                    Object lwc = installed.getClass().getMethod("getLWC").invoke(installed);
                    if (DeathSites.lockDatabase(lwc) == null) return false;
                    Object protection = lwc.getClass().getMethod("findProtection", Location.class).invoke(lwc, block.getLocation());
                    if (protection != null && !Boolean.TRUE.equals(lwc.getClass()
                            .getMethod("canAccessProtection", Player.class, Block.class).invoke(lwc, player, block))) return false;
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                if (unavailableProtection.add(provider)) getLogger().warning("Block edits blocked: " + provider + " check failed: " + error);
                return false;
            }
        }
        return true;
    }

    private static final List<Component> SIGN_HELP = List.of(
            "&8──────── &6VanillaPlusSuite &eSign Commands&8 ────────",
            "&e/sign color <color> [line]&7 - Set a named or hex text colour.",
            "&7  Examples: &f/sign color red&8 | &f/sign color #FF69B4 2",
            "&e/sign bold [line]&7 - Toggle bold text.",
            "&e/sign italic [line]&7 - Toggle italic text.",
            "&e/sign reset [line]&7 - Reset text styling.",
            "&e/sign glow [color]&7 - Enable glow, optionally set outline dye.",
            "&7  Examples: &f/sign glow light_purple&8 | &f/sign glow #FFAAAA",
            "&e/sign unglow&7 - Disable glowing text.",
            "&e/sign help&7 - Show this command list.",
            "&8[line] &7is optional (1-4). Omit it to style all four lines. Glow affects the whole face.",
            "&8Look at the face you want to edit on an unwaxed sign you own."
    ).stream().map(PluginMessages::format).toList();

    private void sendSignHelp(Player player) {
        SIGN_HELP.forEach(player::sendMessage);
    }

    private boolean signCommand(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) { PluginMessages.send(sender, "Only players can edit signs."); return true; }
        if (!on("sign-editing") || !getConfig().getBoolean("sign-editing.commands.enabled", true)) {
            message(player, "Sign commands are disabled."); return true;
        }
        if (args.length == 0 || (args.length == 1 && args[0].equalsIgnoreCase("help"))) {
            sendSignHelp(player); return true;
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        boolean colorAction = action.equals("color");
        boolean glowAction = action.equals("glow") || action.equals("unglow");
        if (!colorAction && !glowAction && !Set.of("bold", "italic", "reset").contains(action)) {
            sendSignHelp(player); return true;
        }
        // Glow is a per-side property. /sign glow optionally takes a dye name or RGB
        // colour approximation for the outline; text styles are preserved.
        if (glowAction && (args.length > (action.equals("glow") ? 2 : 1))) {
            message(player, "Glow usage: /sign glow [dye_color|#RRGGBB] or /sign unglow");
            sendSignHelp(player);
            return true;
        }
        int lineIndex = -1;
        int lineArg = colorAction || glowAction ? 2 : 1;
        if (args.length > lineArg + 1 || (colorAction && args.length < 2)) {
            message(player, "Invalid arguments. Optional line number must be 1-4."); return true;
        }
        if (args.length == lineArg + 1) {
            try { lineIndex = Integer.parseInt(args[lineArg]) - 1; }
            catch (NumberFormatException ex) { message(player, "Line must be a number from 1 to 4."); return true; }
            if (lineIndex < 0 || lineIndex > 3) { message(player, "Line must be from 1 to 4."); return true; }
        }
        TextColor chosenColor = null;
        DyeColor glowDye = null;
        if (colorAction) {
            String colorInput = args[1];
            boolean hex = colorInput.matches("(?i)#[0-9a-f]{6}");
            if (hex) {
                if (!getConfig().getBoolean("sign-editing.allow-hex-colors", false)
                        || !player.hasPermission("vanillaplussuite.sign.hex")) {
                    message(player, "You cannot use hexadecimal sign colors."); return true;
                }
                chosenColor = TextColor.fromHexString(colorInput);
            } else {
                if (!getConfig().getBoolean("sign-editing.allow-color-codes", true)
                        || !player.hasPermission("vanillaplussuite.sign.color")) {
                    message(player, "You cannot use standard sign colors."); return true;
                }
                chosenColor = NamedTextColor.NAMES.value(colorInput.toLowerCase(Locale.ROOT).replace('-', '_'));
                if (chosenColor == null) { message(player, "Unknown color. Use a name like red, dark_blue, or #FF69B4."); return true; }
            }
        } else if (!player.hasPermission("vanillaplussuite.sign.command")) {
            message(player, "You do not have permission to edit sign styling."); return true;
        } else if (glowAction && !getConfig().getBoolean("sign-editing.allow-glowing-text", true)) {
            message(player, "Glowing sign text is disabled."); return true;
        } else if (!glowAction && !action.equals("reset") && (!getConfig().getBoolean("sign-editing.allow-format-codes", false)
                || !player.hasPermission("vanillaplussuite.sign.format"))) {
            message(player, "Sign text formatting is disabled or not permitted."); return true;
        }
        if (action.equals("glow") && args.length == 2) {
            String input = args[1].toLowerCase(Locale.ROOT);
            if (input.matches("#[0-9a-f]{6}")) {
                if (!getConfig().getBoolean("sign-editing.allow-hex-colors", false)
                        || !player.hasPermission("vanillaplussuite.sign.hex")) {
                    message(player, "You cannot use hexadecimal sign colors."); return true;
                }
                int rgb = Integer.parseInt(input.substring(1), 16);
                // Native sign glow outlines are restricted to the sixteen dye colors.
                // Use the nearest dye for the outline; existing text is untouched.
                glowDye = nearestSignDye(rgb);
            } else {
                if (!getConfig().getBoolean("sign-editing.allow-color-codes", true)
                        || !player.hasPermission("vanillaplussuite.sign.color")) {
                    message(player, "You cannot use standard sign colors."); return true;
                }
                glowDye = signDyeByName(input);
                if (glowDye == null) {
                    message(player, "Unknown dye color. Try magenta, light_purple, pink, or #FFAAAA.");
                    return true;
                }
            }
        }
        Block block = player.getTargetBlockExact(Math.max(1, Math.min(12, getConfig().getInt("sign-editing.commands.max-distance", 6))));
        if (block == null || !(block.getState() instanceof Sign sign)) {
            message(player, "Look directly at a sign within range."); return true;
        }
        // WayBridge's immutable registered warp signs take precedence over
        // VanillaPlusSuite ownership and even its administrative override.
        if (!canModifyWithWayBridge(block, player, true)) return true;
        if (!allowsBlockEdit(player, block)) {
            message(player, "Protection at this location does not allow you to edit the sign."); return true;
        }
        if (sign.isWaxed()) { message(player, "This sign is waxed and cannot be edited."); return true; }
        // Fail closed on untracked signs to avoid bypassing protection plugins.
        String owner = sign.getPersistentDataContainer().get(signOwnerKey, PersistentDataType.STRING);
        if (!player.hasPermission("vanillaplussuite.sign.admin")
                && (owner == null || !owner.equals(player.getUniqueId().toString()))) {
            message(player, "Only the recorded sign owner may use this command. Existing untracked signs require an administrator."); return true;
        }
        Side side = sign.getInteractableSideFor(player);
        SignSide signSide = sign.getSide(side);
        String face = side.name().toLowerCase(Locale.ROOT);
        if (glowAction) {
            boolean enableGlow = action.equals("glow");
            boolean recolor = glowDye != null;
            if (signSide.isGlowingText() == enableGlow && !recolor) {
                message(player, "Glowing text is already " + (enableGlow ? "enabled" : "disabled") + " on the " + face + ".");
                return true;
            }
            if (recolor) {
                // The vanilla glow outline derives from the sign face's dye colour.
                // Preserve the existing effective colour of any otherwise uncoloured
                // text by making the old base colour explicit before changing dye.
                // Text already carrying Adventure colours, bold, italic, etc. is
                // never recoloured or reconstructed.
                TextColor previousBaseColor = TextColor.color(signDyeRgb(signSide.getColor()));
                for (int i = 0; i < 4; i++) {
                    Component line = signSide.line(i);
                    if (line.color() == null) {
                        signSide.line(i, line.color(previousBaseColor));
                    }
                }
                signSide.setColor(glowDye);
            }
            signSide.setGlowingText(enableGlow);
            if (!sign.update(false, false)) {
                message(player, "Could not update the sign.");
                return true;
            }
            if (recolor) {
                message(player, "Glowing outline set to " + glowDye.name().toLowerCase(Locale.ROOT)
                        + " on the " + face + " of this sign.");
            } else {
                message(player, "Glowing text " + (enableGlow ? "enabled" : "disabled") + " on the " + face + " of this sign.");
            }
            return true;
        }
        for (int i = 0; i < 4; i++) {
            if (lineIndex != -1 && i != lineIndex) continue;
            Component original = signSide.line(i);
            Component updated;
            switch (action) {
                case "color" -> updated = original.color(chosenColor);
                case "bold" -> updated = original.decoration(TextDecoration.BOLD,
                        original.decoration(TextDecoration.BOLD) == TextDecoration.State.TRUE
                                ? TextDecoration.State.FALSE : TextDecoration.State.TRUE);
                case "italic" -> updated = original.decoration(TextDecoration.ITALIC,
                        original.decoration(TextDecoration.ITALIC) == TextDecoration.State.TRUE
                                ? TextDecoration.State.FALSE : TextDecoration.State.TRUE);
                default -> updated = Component.text().append(original.color(null)
                        .decoration(TextDecoration.BOLD, TextDecoration.State.FALSE)
                        .decoration(TextDecoration.ITALIC, TextDecoration.State.FALSE)
                        .decoration(TextDecoration.UNDERLINED, TextDecoration.State.FALSE)
                        .decoration(TextDecoration.STRIKETHROUGH, TextDecoration.State.FALSE)
                        .decoration(TextDecoration.OBFUSCATED, TextDecoration.State.FALSE)).build();
            }
            signSide.line(i, updated);
        }
        if (sign.update(false, false)) {
            message(player, "Sign " + action + " applied to " + (lineIndex == -1 ? "all lines" : "line " + (lineIndex + 1))
                    + " on the " + face + ".");
        } else {
            message(player, "Could not update the sign.");
        }
        return true;
    }

    private static DyeColor signDyeByName(String name) {
        // Legacy formatting names are accepted as friendly aliases to dye colors.
        String mapped = switch (name.replace('-', '_')) {
            case "light_purple" -> "MAGENTA";
            case "dark_purple" -> "PURPLE";
            case "gold" -> "ORANGE";
            case "aqua", "dark_aqua" -> "CYAN";
            case "dark_blue" -> "BLUE";
            case "dark_green" -> "GREEN";
            case "dark_red" -> "RED";
            case "dark_gray" -> "GRAY";
            default -> name.toUpperCase(Locale.ROOT);
        };
        try { return DyeColor.valueOf(mapped); }
        catch (IllegalArgumentException ex) { return null; }
    }

    /** Approximate Minecraft's standard sign-dye palette (not Adventure RGB). */
    private static int signDyeRgb(DyeColor dye) {
        return switch (dye) {
            case BLACK -> 0x000000;
            case RED -> 0xFF0000;
            case GREEN -> 0x00FF00;
            case BROWN -> 0x8B4513;
            case BLUE -> 0x0000FF;
            case PURPLE -> 0xA020F0;
            case CYAN -> 0x00FFFF;
            case LIGHT_GRAY -> 0xD3D3D3;
            case GRAY -> 0x808080;
            case PINK -> 0xFF69B4;
            case LIME -> 0xBFFF00;
            case YELLOW -> 0xFFFF00;
            case LIGHT_BLUE -> 0x9AC0CD;
            case MAGENTA -> 0xFF00FF;
            case ORANGE -> 0xFF681F;
            case WHITE -> 0xFFFFFF;
        };
    }

    private static DyeColor nearestSignDye(int rgb) {
        DyeColor nearest = DyeColor.WHITE;
        long distance = Long.MAX_VALUE;
        for (DyeColor candidate : DyeColor.values()) {
            int sample = signDyeRgb(candidate);
            int dr = ((rgb >>> 16) & 255) - ((sample >>> 16) & 255);
            int dg = ((rgb >>> 8) & 255) - ((sample >>> 8) & 255);
            int db = (rgb & 255) - (sample & 255);
            // A simple weighted RGB distance, preferring perceived green accuracy.
            long score = 3L * dr * dr + 4L * dg * dg + 2L * db * db;
            if (score < distance) { distance = score; nearest = candidate; }
        }
        return nearest;
    }

    @EventHandler(ignoreCancelled=true) public void onAnvil(InventoryClickEvent e) {
        if (!on("anvil-preservation") || !getConfig().getBoolean("anvil-preservation.warn-on-use")) return;
        if (!(e.getWhoClicked() instanceof Player p) || e.getView().getTopInventory().getType() != InventoryType.ANVIL) return;
        if (e.getRawSlot() != 2 || e.getCurrentItem() == null || e.getCurrentItem().getType().isAir()) return;
        if (nearDamagedAnvil(p.getLocation())
                && cooldown("anvil:" + p.getUniqueId(), getConfig().getInt("anvil-preservation.cooldown-seconds", 30)))
            message(p, "Warning: a nearby anvil is heavily damaged and may break during use.");
    }

    private static boolean nearDamagedAnvil(Location origin) {
        World world = origin.getWorld();
        int low = Math.max(world.getMinHeight(), origin.getBlockY() - 2);
        int high = Math.min(world.getMaxHeight() - 1, origin.getBlockY() + 2);
        for (int x = origin.getBlockX() - 3; x <= origin.getBlockX() + 3; x++) {
            for (int z = origin.getBlockZ() - 3; z <= origin.getBlockZ() + 3; z++) {
                if (!world.isChunkLoaded(x >> 4, z >> 4)) continue;
                for (int y = low; y <= high; y++)
                    if (world.getBlockAt(x, y, z).getType() == Material.DAMAGED_ANVIL) return true;
            }
        }
        return false;
    }

    private void startHarvestTask() {
        if (harvestTask != null) harvestTask.cancel();
        harvestTask = null;
        if (!on("harvest-indicators")) return;
        var indicators = HarvestIndicators.read(getConfig());
        if (indicators.chance() == 0) return;
        long period = Math.max(20L, getConfig().getLong("harvest-indicators.interval-ticks", 60));
        harvestTask = Bukkit.getScheduler().runTaskTimer(this, () -> {
            var rng = ThreadLocalRandom.current();
            for (Player player : Bukkit.getOnlinePlayers()) indicators.show(player, rng);
        }, period, period);
    }

    @EventHandler(ignoreCancelled=true, priority=EventPriority.HIGH) public void onPetAttack(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player attacker) || !(e.getEntity() instanceof Tameable pet)
                || !pet.isTamed() || !on("pet-protection")) return;
        UUID owner = pet.getOwnerUniqueId();
        if (owner == null) return;
        boolean own = owner.equals(attacker.getUniqueId());
        if ((own && getConfig().getBoolean("pet-protection.protect-own",true)) || (!own && getConfig().getBoolean("pet-protection.protect-others",false))) {
            e.setCancelled(true);
            if (getConfig().getBoolean("pet-protection.notify-attacker",true) && cooldown("pet:"+attacker.getUniqueId(),10)) message(attacker,"Direct attacks on this tamed animal are protected.");
        }
    }
    // Manual iron-door interaction; vanilla redstone updates remain untouched.
    @EventHandler(priority=EventPriority.HIGHEST, ignoreCancelled=true)
    public void onIronDoorInteract(PlayerInteractEvent event) {
        if (!on("iron-door-interaction") || event.getAction() != Action.RIGHT_CLICK_BLOCK
                || event.getHand() != EquipmentSlot.HAND) return;
        Block clicked = event.getClickedBlock();
        if (clicked == null || clicked.getType() != Material.IRON_DOOR
                || !(clicked.getBlockData() instanceof Door clickedData)) return;

        Block lower = clickedData.getHalf() == Bisected.Half.BOTTOM
                ? clicked : clicked.getRelative(BlockFace.DOWN);
        Block upper = lower.getRelative(BlockFace.UP);
        if (lower.getType() != Material.IRON_DOOR || upper.getType() != Material.IRON_DOOR
                || !(lower.getBlockData() instanceof Door door)) return;

        // A powered door is always controlled by redstone, not manual clicks.
        if (getConfig().getBoolean("iron-door-interaction.respect-redstone", true)
                && (lower.isBlockPowered() || lower.isBlockIndirectlyPowered()
                || upper.isBlockPowered() || upper.isBlockIndirectlyPowered()
                || door.isPowered())) return;

        // Synchronize the two halves. Setting only the lower block data can
        // leave the upper half visually closed on clients.
        if (!(upper.getBlockData() instanceof Door upperDoor)
                || upperDoor.getHalf() != Bisected.Half.TOP
                || door.getHalf() != Bisected.Half.BOTTOM) return;

        boolean opening = !door.isOpen();
        door.setOpen(opening);
        upperDoor.setOpen(opening);
        lower.setBlockData(door, false);
        upper.setBlockData(upperDoor, false);
        if (getConfig().getBoolean("iron-door-interaction.play-sound", true)) {
            lower.getWorld().playSound(lower.getLocation(),
                    opening ? Sound.BLOCK_IRON_DOOR_OPEN : Sound.BLOCK_IRON_DOOR_CLOSE,
                    1.0f, 1.0f);
        }
        event.setUseInteractedBlock(Event.Result.DENY);

        // Only manually opened doors receive a timer. Manual closing cancels it.
        Location key = lower.getLocation();
        cancelIronDoorTimer(key);
        if (opening && getConfig().getBoolean("iron-door-interaction.auto-close.enabled", false)) {
            long seconds = Math.max(1L, Math.min(86400L,
                    getConfig().getLong("iron-door-interaction.auto-close.delay-seconds", 5L)));
            // A scheduler tick is 1/20 second. Work only on the main thread.
            BukkitTask task = Bukkit.getScheduler().runTaskLater(this, () -> {
                ironDoorCloseTasks.remove(key);
                if (!key.isWorldLoaded() || !key.getWorld().isChunkLoaded(key.getBlockX() >> 4, key.getBlockZ() >> 4)
                        || !on("iron-door-interaction")
                        || !getConfig().getBoolean("iron-door-interaction.auto-close.enabled", false)) return;
                Block bottomBlock = key.getBlock();
                Block topBlock = bottomBlock.getRelative(BlockFace.UP);
                if (bottomBlock.getType() != Material.IRON_DOOR
                        || topBlock.getType() != Material.IRON_DOOR
                        || !(bottomBlock.getBlockData() instanceof Door bottomDoor)
                        || !(topBlock.getBlockData() instanceof Door topDoor)
                        || bottomDoor.getHalf() != Bisected.Half.BOTTOM
                        || topDoor.getHalf() != Bisected.Half.TOP
                        || !bottomDoor.isOpen() || !topDoor.isOpen()) return;
                // Do not override active redstone, even if the door was opened manually.
                if (bottomBlock.isBlockPowered() || bottomBlock.isBlockIndirectlyPowered()
                        || topBlock.isBlockPowered() || topBlock.isBlockIndirectlyPowered()
                        || bottomDoor.isPowered() || topDoor.isPowered()) return;
                bottomDoor.setOpen(false);
                topDoor.setOpen(false);
                bottomBlock.setBlockData(bottomDoor, false);
                topBlock.setBlockData(topDoor, false);
                if (getConfig().getBoolean("iron-door-interaction.play-sound", true)) {
                    bottomBlock.getWorld().playSound(bottomBlock.getLocation(),
                            Sound.BLOCK_IRON_DOOR_CLOSE, 1.0f, 1.0f);
                }
            }, seconds * 20L);
            ironDoorCloseTasks.put(key, task);
        }
    }

    // Player-only iron trapdoor interaction; uses the same auto-close settings as iron doors.
    @EventHandler(priority=EventPriority.HIGHEST, ignoreCancelled=true)
    public void onIronTrapdoorInteract(PlayerInteractEvent event) {
        if (!on("iron-door-interaction")
                || !getConfig().getBoolean("iron-door-interaction.include-trapdoors", true)
                || event.getAction() != Action.RIGHT_CLICK_BLOCK
                || event.getHand() != EquipmentSlot.HAND) return;

        Block block = event.getClickedBlock();
        if (block == null || block.getType() != Material.IRON_TRAPDOOR
                || !(block.getBlockData() instanceof TrapDoor trapdoor)) return;

        if (getConfig().getBoolean("iron-door-interaction.respect-redstone", true)
                && (block.isBlockPowered() || block.isBlockIndirectlyPowered()
                || trapdoor.isPowered())) return;

        boolean opening = !trapdoor.isOpen();
        trapdoor.setOpen(opening);
        block.setBlockData(trapdoor, false);
        if (getConfig().getBoolean("iron-door-interaction.play-sound", true)) {
            block.getWorld().playSound(block.getLocation(),
                    opening ? Sound.BLOCK_IRON_TRAPDOOR_OPEN : Sound.BLOCK_IRON_TRAPDOOR_CLOSE,
                    1.0f, 1.0f);
        }
        event.setUseInteractedBlock(Event.Result.DENY);

        Location key = block.getLocation();
        cancelIronDoorTimer(key);
        if (opening && getConfig().getBoolean("iron-door-interaction.auto-close.enabled", false)) {
            long seconds = Math.max(1L, Math.min(86400L,
                    getConfig().getLong("iron-door-interaction.auto-close.delay-seconds", 5L)));
            BukkitTask task = Bukkit.getScheduler().runTaskLater(this, () -> {
                ironDoorCloseTasks.remove(key);
                if (!key.isWorldLoaded() || !key.getWorld().isChunkLoaded(key.getBlockX() >> 4, key.getBlockZ() >> 4)
                        || !on("iron-door-interaction")
                        || !getConfig().getBoolean("iron-door-interaction.include-trapdoors", true)
                        || !getConfig().getBoolean("iron-door-interaction.auto-close.enabled", false)) return;
                Block current = key.getBlock();
                if (current.getType() != Material.IRON_TRAPDOOR
                        || !(current.getBlockData() instanceof TrapDoor currentData)
                        || !currentData.isOpen()) return;
                if (current.isBlockPowered() || current.isBlockIndirectlyPowered()
                        || currentData.isPowered()) return;
                currentData.setOpen(false);
                current.setBlockData(currentData, false);
                if (getConfig().getBoolean("iron-door-interaction.play-sound", true)) {
                    current.getWorld().playSound(current.getLocation(),
                            Sound.BLOCK_IRON_TRAPDOOR_CLOSE, 1.0f, 1.0f);
                }
            }, seconds * 20L);
            ironDoorCloseTasks.put(key, task);
        }
    }

    @EventHandler(ignoreCancelled=true) public void onFrameRotate(PlayerInteractEntityEvent e) {
        if (!(e.getRightClicked() instanceof ItemFrame frame) || e.getPlayer().isSneaking()) return;
        if (!on("item-frame-lock") || !getConfig().getBoolean("item-frame-lock.require-sneak-to-rotate",true)) return;
        if (!frame.getItem().getType().isAir()) e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled=true) public void onFrameRemove(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof ItemFrame) || !(e.getDamager() instanceof Player p) || p.isSneaking()) return;
        if (on("item-frame-lock") && getConfig().getBoolean("item-frame-lock.require-sneak-to-remove",false)) e.setCancelled(true);
    }
    /** Read on the Paper main thread. Consumers can distinguish a disabled service. */
    public boolean isAfk(UUID uuid) {
        return isAfkDetectionEnabled() && afkDetection.isAfk(uuid);
    }

    public boolean isAfkDetectionEnabled() {
        return afkDetection != null && afkDetection.isRunning();
    }

    @EventHandler(priority=EventPriority.HIGH, ignoreCancelled=true)
    public void onDeathMessage(PlayerDeathEvent event) {
        var config = deathMessagesConfig.getConfig();
        if (config.getBoolean("death-messages.enabled", true) && event.getShowDeathMessages() && event.deathMessage() != null)
            DeathMessages.broadcast(config, event, deathEpitaph(event));
    }

    DeathMessages.Epitaph deathEpitaph(PlayerDeathEvent event) {
        return deathText.computeIfAbsent(event, e -> DeathMessages.select(deathMessagesConfig.getConfig(), e, random));
    }

    /** Main-thread reservation query for companion editors. Does not load chunks or query other plugins. */
    public boolean hasProtectedDeathChests(World world, org.bukkit.util.BoundingBox bounds) {
        return !Bukkit.isPrimaryThread() || deathChests == null || deathChests.intersects(world, bounds);
    }

    @EventHandler(priority=EventPriority.MONITOR, ignoreCancelled=true)
    public void rememberDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        var data = player.getPersistentDataContainer();
        if (!on("grave-coordinates") || !getConfig().getBoolean("grave-coordinates.send-on-respawn", true)) {
            data.remove(graveKey);
            return;
        }
        Location chest = deathChests.location(event);
        Location location = chest != null ? chest : player.getLocation();
        data.set(graveKey, PersistentDataType.STRING, location.getWorld().getName() + " | X: "
                + location.getBlockX() + " Y: " + location.getBlockY() + " Z: " + location.getBlockZ());
    }

    @EventHandler(priority=EventPriority.MONITOR)
    public void deliverGrave(PlayerRespawnEvent event) {
        if (event.getRespawnReason() != PlayerRespawnEvent.RespawnReason.DEATH) return;
        Player player = event.getPlayer();
        var data = player.getPersistentDataContainer();
        String text = data.get(graveKey, PersistentDataType.STRING);
        if (text == null) return;
        if (on("grave-coordinates") && getConfig().getBoolean("grave-coordinates.send-on-respawn", true))
            message(player, "Death location: " + text);
        data.remove(graveKey);
    }

    @EventHandler(priority=EventPriority.MONITOR, ignoreCancelled=true)
    public void onItemDamage(PlayerItemDamageEvent e) {
        if (!on("tool-durability-warning")) return;
        ItemStack item=e.getItem();
        if (!(item.getItemMeta() instanceof Damageable d) || d.isUnbreakable() || e.getDamage() <= 0) return;
        int max=d.hasMaxDamage() ? d.getMaxDamage() : item.getType().getMaxDurability();
        if(max<=0) return;
        int remaining=max-d.getDamage()-e.getDamage();
        int threshold=Math.max(1,Math.min(99,getConfig().getInt("tool-durability-warning.threshold-percent",10)));
        if (remaining>0 && remaining*100.0/max<=threshold && cooldown("durability:"+e.getPlayer().getUniqueId()+":"+item.getType(),getConfig().getInt("tool-durability-warning.cooldown-seconds",45)))
            message(e.getPlayer(),"Low durability: "+item.getType().name().toLowerCase(Locale.ROOT).replace('_',' ')+" ("+remaining+"/"+max+").");
    }
    @EventHandler(priority=EventPriority.MONITOR, ignoreCancelled=true)
    public void recordSignOwner(PlayerOpenSignEvent event) {
        // SignChangeEvent also fires for later edits on either face. Only Paper's
        // placement editor establishes who placed the sign. Never adopt old signs.
        if (event.getCause() != PlayerOpenSignEvent.Cause.PLACE || event.isCancelled() || !on("sign-editing")) return;
        Sign placed = event.getSign();
        if (!placed.isPlaced() || placed.isWaxed()) return;
        Block block = placed.getBlock();
        if (!canModifyWithWayBridge(block, null, false) || !allowsBlockEdit(event.getPlayer(), block)
                || !(block.getState() instanceof Sign sign) || sign.isWaxed()) return;
        var data = sign.getPersistentDataContainer();
        if (data.has(signOwnerKey)) return;
        data.set(signOwnerKey, PersistentDataType.STRING, event.getPlayer().getUniqueId().toString());
        sign.update(false, false);
    }

    private static final LegacyComponentSerializer SIGN_TEXT = LegacyComponentSerializer.builder()
            .character('§').hexColors().useUnusualXRepeatedCharacterHexFormat().build();

    @EventHandler(ignoreCancelled=true) public void onSign(SignChangeEvent e) {
        if (!on("sign-editing")) return;
        // Do not stamp/modify WayBridge-managed signs on sign-change events.
        if (!canModifyWithWayBridge(e.getBlock(), null, false)) return;
        boolean colors = getConfig().getBoolean("sign-editing.allow-color-codes", true)
                && e.getPlayer().hasPermission("vanillaplussuite.sign.color");
        boolean format = getConfig().getBoolean("sign-editing.allow-format-codes", false)
                && e.getPlayer().hasPermission("vanillaplussuite.sign.format");
        boolean hex = getConfig().getBoolean("sign-editing.allow-hex-colors", false)
                && e.getPlayer().hasPermission("vanillaplussuite.sign.hex");
        if (!colors && !format && !hex) return;
        for (int i = 0; i < 4; i++) {
            Component original=e.line(i);
            if (original == null) continue;
            String line=SIGN_TEXT.serialize(original);
            if (line.indexOf('&') < 0) continue;
            StringBuilder out = new StringBuilder();
            for (int j = 0; j < line.length(); j++) {
                if (line.charAt(j) == '&') {
                    // Custom RGB syntax: &#RRGGBB (six hexadecimal digits).
                    if (hex && j + 8 <= line.length() && line.charAt(j + 1) == '#') {
                        String rgb = line.substring(j + 2, j + 8);
                        if (rgb.matches("(?i)[0-9a-f]{6}")) {
                            out.append('§').append('x');
                            for (char digit : rgb.toCharArray()) out.append('§').append(digit);
                            j += 7;
                            continue;
                        }
                    }
                    if (j + 1 < line.length()) {
                        char code = Character.toLowerCase(line.charAt(j + 1));
                        if ((colors && "0123456789abcdef".indexOf(code) >= 0)
                                || (format && "klmnor".indexOf(code) >= 0)) {
                            out.append('§').append(code);
                            j++;
                            continue;
                        }
                    }
                }
                out.append(line.charAt(j));
            }
            if (!line.contentEquals(out)) e.line(i, SIGN_TEXT.deserialize(out.toString()));
        }
    }
}
