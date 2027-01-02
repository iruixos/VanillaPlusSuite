package com.iruixos.vanillaplussuite;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.event.world.*;
import org.bukkit.inventory.*;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;

final class DeathChests implements Listener {
    private record Region(UUID world, int x, int z) {
        static Region of(DeathGrave.Site s) {
            return new Region(s.world(), s.x() >> 4, s.z() >> 4);
        }
        static Region of(Chunk c) {
            return new Region(c.getWorld().getUID(), c.getX(), c.getZ());
        }
    }
    private record Capture(UUID id, String previousEmergency, boolean emergency) {}
    private final VanillaPlusSuite plugin;
    private final Clock clock;
    private final DeathGraveStore store;
    private final DeathSites sites;
    private final DeathMarkers markers;
    private final NamespacedKey emergency;
    private final Map<UUID, DeathGrave> graves = new LinkedHashMap<>();
    // Delivery receipts are issued only to the owner. Keep their recovery order stable across updates.
    private final Map<UUID, Set<UUID>> byOwner = new HashMap<>();
    private final Map<Region, Set<UUID>> regions = new HashMap<>();
    // Only loaded physical sites need the one-second reconciliation task.
    private final Set<UUID> loadedSites = new HashSet<>();
    // A chunk may already contain real loot before Paper has saved it. This is separate from the
    // durable released flag so a crash before the chunk save can still replay the escrow.
    private final Set<UUID> liveHandoffs = new HashSet<>();
    private final Map<UUID, DeathChestMenu> recovery = new HashMap<>();
    private final Map<PlayerDeathEvent, Capture> captures = new WeakHashMap<>();
    private DateTimeFormatter date;
    private BukkitTask task;
    private int displayTicks;
    private boolean inventoryFallback;

    DeathChests(VanillaPlusSuite plugin, Clock clock) {
        this.plugin = plugin;
        this.clock = clock;
        store = new DeathGraveStore(plugin.getDataFolder().toPath().resolve("death-chests"));
        markers = new DeathMarkers(plugin);
        sites = new DeathSites(plugin);
        emergency = new NamespacedKey(plugin, "death_return");
    }
    void start() {
        try {
            store.load(this::index, s -> plugin.getLogger().severe(s));
        } catch (IOException e) {
            error("Loading death chests", e);
        }
        reload();
        task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            // A /dh reload can clear temporary holograms without disabling the provider.
            boolean refreshDisplays = ++displayTicks % 30 == 0;
            if (loadedSites.isEmpty()) return;
            for (var id : List.copyOf(loadedSites)) refresh(graves.get(id), false, refreshDisplays);
        }, 1L, 20L);
    }
    void reload() {
        closeRecoveries();
        var config = plugin.getConfig();
        markers.reload(enabled() || hasSites());
        inventoryFallback = !"vanilla-drops".equalsIgnoreCase(config.getString("death-chests.fallback", "inventory"));
        try {
            date = DateTimeFormatter.ofPattern(config.getString("death-chests.timestamp", "dd/MM/yy HH:ss"))
                           .withZone(clock.getZone());
        } catch (IllegalArgumentException e) {
            date = DateTimeFormatter.ofPattern("dd/MM/yy HH:ss").withZone(clock.getZone());
        }
        for (var g : List.copyOf(graves.values())) refresh(g, false, true);
    }
    void stop() {
        if (task != null) task.cancel();
        closeRecoveries();
        markers.stop();
    }
    boolean enabled() {
        return plugin.getConfig().getBoolean("death-chests.enabled", true);
    }
    private void error(String action, Exception e) {
        plugin.getLogger().severe(action + ": " + e);
    }

    private void index(DeathGrave g) {
        var old = graves.put(g.id(), g);
        if (old == null) byOwner.computeIfAbsent(g.owner(), k -> new LinkedHashSet<>()).add(g.id());
        if (old != null && old.site() != null && !old.site().equals(g.site())) unindex(old);
        if (g.site() != null) {
            regions.computeIfAbsent(Region.of(g.site()), k -> new HashSet<>()).add(g.id());
            // At startup reload() immediately removes sites whose chunks have not loaded yet.
            if (old == null || !g.site().equals(old.site())) loadedSites.add(g.id());
        }
    }
    private void unindex(DeathGrave g) {
        loadedSites.remove(g.id());
        var key = Region.of(g.site());
        var set = regions.get(key);
        if (set != null) {
            set.remove(g.id());
            if (set.isEmpty()) regions.remove(key);
        }
    }
    private void save(DeathGrave g) throws IOException {
        store.save(g);
        index(g);
    }
    private void forget(DeathGrave g) throws IOException {
        store.delete(g.id());
        graves.remove(g.id());
        var owned = byOwner.get(g.owner());
        owned.remove(g.id());
        if (owned.isEmpty()) byOwner.remove(g.owner());
        liveHandoffs.remove(g.id());
        if (g.site() != null) unindex(g);
    }
    private static boolean owner(Player p, DeathGrave g) {
        return p.getUniqueId().equals(g.owner());
    }
    private NamespacedKey receipt(DeathGrave g) {
        return new NamespacedKey(plugin, "death_" + g.id());
    }
    private static Chunk chunk(World w, DeathGrave g) {
        return g.site().chest(w, 0).getChunk();
    }
    private boolean handedOff(World world, DeathGrave g) {
        return g.released() || chunk(world, g).getPersistentDataContainer().has(receipt(g), PersistentDataType.BYTE);
    }
    private boolean reserved(DeathGrave g, long now) {
        return g.privateAt(now) && !liveHandoffs.contains(g.id());
    }
    boolean hasSites() {
        return !regions.isEmpty();
    }
    DeathGrave at(Block block) {
        if (block == null || regions.isEmpty()) return null;
        int x = block.getX(), y = block.getY(), z = block.getZ();
        var ids = regions.get(new Region(block.getWorld().getUID(), x >> 4, z >> 4));
        if (ids != null)
            for (var id : ids) {
                var g = graves.get(id);
                if (g.site().storage(x, y, z) || g.site().sign(x, y, z)) return g;
            }
        return null;
    }
    /** The companion query never loads chunks, invokes another plugin, or changes the world. */
    boolean intersects(World world, BoundingBox box) {
        if (regions.isEmpty()) return false;
        UUID id = world.getUID();
        long now = clock.millis();
        int x0 = (int) Math.floor(box.getMinX()) >> 4, x1 = (int) Math.floor(Math.nextDown(box.getMaxX())) >> 4;
        int z0 = (int) Math.floor(box.getMinZ()) >> 4, z1 = (int) Math.floor(Math.nextDown(box.getMaxZ())) >> 4;
        // Use the existing chunk index for local edits. A world-sized query must stay bounded by grave count.
        if ((long) (x1 - x0 + 1) * (z1 - z0 + 1) > regions.size()) {
            for (var g : graves.values())
                if (g.site() != null && g.site().world().equals(id) && reserved(g, now) && g.site().bounds().overlaps(box))
                    return true;
            return false;
        }
        for (int x = x0; x <= x1; x++)
            for (int z = z0; z <= z1; z++) {
                var ids = regions.get(new Region(id, x, z));
                if (ids == null) continue;
                for (var graveId : ids) {
                    var g = graves.get(graveId);
                    if (reserved(g, now) && g.site().bounds().overlaps(box)) return true;
                }
            }
        return false;
    }
    boolean deathContainer(Block block) {
        if (block == null) return false;
        var grave = at(block);
        return grave != null && block.getY() == grave.site().y() && block.getState(false) instanceof Chest chest
                && markers.owned(chest, grave);
    }
    boolean protectedBlock(Block block) {
        DeathGrave g = at(block);
        if (g == null) return false;
        if (reserved(g, clock.millis())) return true;
        if (handedOff(block.getWorld(), g)) return false;
        // Make the contents ordinary native loot before the first explosion, piston, break or hopper at the deadline.
        refresh(g, false, false);
        var current = graves.get(g.id());
        return current != null && current.site() != null && !handedOff(block.getWorld(), current);
    }
    Location location(PlayerDeathEvent event) {
        var c = captures.get(event);
        var g = c == null ? null : graves.get(c.id());
        return g == null || g.site() == null ? null : g.site().chest(event.getEntity().getWorld(), 0).getLocation();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void death(PlayerDeathEvent event) {
        if (!enabled() || event.getKeepInventory() || event.getDrops().isEmpty()) return;
        Player p = event.getEntity();
        // Paper exposes kept items separately. A cooperating plugin can keep one of two identical pieces.
        var drops = event.getDrops();
        if (!event.getItemsToKeep().isEmpty()) {
            Set<ItemStack> retained = Collections.newSetFromMap(new IdentityHashMap<>());
            retained.addAll(event.getItemsToKeep());
            drops = drops.stream().filter(item -> !retained.contains(item)).toList();
        }
        var items = DeathItems.capture(drops, p.getInventory());
        if (items.isEmpty()) return;
        var line = plugin.deathEpitaph(event);
        DeathGrave.Site site = null;
        try {
            site = sites.find(p, items.size());
        } catch (RuntimeException e) {
            error("Finding a death chest site", e);
        }
        if (site == null && !inventoryFallback) return;
        long now = clock.millis();
        var g = new DeathGrave(UUID.randomUUID(), p.getUniqueId(), p.getName(), now,
                now + DeathGrave.PROTECTION, date.format(Instant.ofEpochMilli(now)), line.cause(),
                line.text(), site, items, null, false);
        try {
            save(g); // Escrow exact Paper item bytes before consuming even one event drop.
        } catch (IOException | RuntimeException e) {
            error("Saving death loot", e);
            if (!inventoryFallback || !emergencyReturn(event, g)) return;
            event.getDrops().clear();
            return;
        }
        if (site != null) {
            try {
                markers.place(p.getWorld(), g);
            } catch (RuntimeException failure) {
                error("Placing death chest", failure);
                try {
                    if (!inventoryFallback) {
                        forget(g);
                        return;
                    }
                    save(g.change(null, items, null, false));
                } catch (IOException e) {
                    error("Updating saved death loot", e);
                }
            }
        }
        captures.put(event, new Capture(g.id(), null, false));
        event.getDrops().clear();
    }
    private boolean emergencyReturn(PlayerDeathEvent event, DeathGrave g) {
        try {
            String previous = emergencyData(event.getEntity().getPersistentDataContainer(), emergency);
            List<DeathItems.Drop> all = new ArrayList<>(readEmergency(previous));
            all.addAll(g.items());
            writeEmergency(event.getEntity(), all);
            captures.put(event, new Capture(g.id(), previous, true));
            return true;
        } catch (Exception e) {
            error("Saving death loot in player data", e);
            return false;
        }
    }
    private List<DeathItems.Drop> readEmergency(String value) throws InvalidConfigurationException {
        if (value == null) return List.of();
        var y = new YamlConfiguration();
        y.loadFromString(value);
        return DeathGraveStore.readItems(y, "return");
    }
    private void writeEmergency(Player p, List<DeathItems.Drop> items) {
        if (items.isEmpty()) {
            p.getPersistentDataContainer().remove(emergency);
            return;
        }
        var y = new YamlConfiguration();
        DeathGraveStore.writeItems(y, "return", items);
        setEmergency(p.getPersistentDataContainer(), emergency, y.saveToString());
    }

    // Earlier versions stored ASCII YAML as an NBT string. Longer strings do not survive a save.
    // Refuse unreadable or excessive records before replacing a receipt or consuming death drops.
    private static final int MAX_EMERGENCY = 2 * 1024 * 1024;

    static String emergencyData(PersistentDataContainer data, NamespacedKey key) {
        if (!data.has(key)) return null;
        if (data.has(key, PersistentDataType.STRING)) {
            String value = data.get(key, PersistentDataType.STRING);
            if (value != null && !value.isBlank() && value.length() <= MAX_EMERGENCY) return value;
        } else if (data.has(key, PersistentDataType.BYTE_ARRAY)) {
            byte[] bytes = data.get(key, PersistentDataType.BYTE_ARRAY);
            if (bytes != null && bytes.length > 0 && bytes.length <= MAX_EMERGENCY)
                return new String(bytes, StandardCharsets.UTF_8);
        }
        throw new IllegalStateException("Invalid emergency death record");
    }

    static void setEmergency(PersistentDataContainer data, NamespacedKey key, String value) {
        if (value == null) {
            data.remove(key);
        } else if (value.length() <= 65_535 && value.chars().allMatch(c -> c > 0 && c < 128)) {
            data.set(key, PersistentDataType.STRING, value);
        } else {
            byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
            if (bytes.length > MAX_EMERGENCY) throw new IllegalArgumentException("Emergency death record too large");
            data.set(key, PersistentDataType.BYTE_ARRAY, bytes);
        }
    }
    @EventHandler(priority = EventPriority.MONITOR)
    public void finalDeath(PlayerDeathEvent event) {
        // Later HIGHEST listeners may revive the player or take ownership of inventory retention.
        if (!event.isCancelled() && !event.getKeepInventory()) return;
        var c = captures.remove(event);
        if (c == null) return;
        if (c.emergency()) {
            setEmergency(event.getEntity().getPersistentDataContainer(), emergency, c.previousEmergency());
        } else {
            var g = graves.get(c.id());
            try {
                save(g.change(g.site(), List.of(), null, false));
                finish(graves.get(g.id()));
            } catch (IOException e) {
                error("Withdrawing a cancelled death", e);
            }
        }
    }

    private void refresh(DeathGrave g, boolean diskChunk, boolean display) {
        if (g == null || graves.get(g.id()) != g || g.site() == null) return;
        World w = Bukkit.getWorld(g.site().world());
        if (!g.site().loaded(w)) {
            closeRecovery(g.id());
            loadedSites.remove(g.id());
            return;
        }
        loadedSites.add(g.id());
        try {
            if (g.delivery() != null) {
                Player recipient = Bukkit.getPlayer(g.delivery().player());
                if (recipient != null)
                    g = settle(g, recipient);
                else {
                    // At the public deadline a disconnected claimant's saved player data settles the same receipt.
                    if (reserved(g, clock.millis())) return;
                    var offline = Bukkit.getOfflinePlayer(g.delivery().player());
                    boolean received = g.delivery().receipt().toString().equals(
                            offline.getPersistentDataContainer().get(receipt(g), PersistentDataType.STRING));
                    g = completeDelivery(g, received);
                }
            }
            long now = clock.millis();
            boolean published = handedOff(w, g);
            boolean expired = !reserved(g, now);
            var menu = recovery.get(g.id());
            if (menu != null && (menu.grave() != g || published || expired
                    || !menu.open() || !menu.inReach())) {
                closeRecovery(g.id());
                if (graves.get(g.id()) != g) return;
            }
            if (published) {
                if (!g.released()) liveHandoffs.add(g.id());
                // A receipt read from disk proves that vanilla saved both the item inventories and their receipt in
                // this chunk.
                if (diskChunk && !g.released()) {
                    g = g.change(g.site(), g.items(), null, true);
                    save(g);
                    liveHandoffs.remove(g.id());
                }
                if (markers.inventories(w, g).stream().allMatch(Inventory::isEmpty)) {
                    finish(g);
                    return;
                }
                // Also repair marked public chests written by older versions. Real
                // inventories and the chunk receipt remain the source of truth.
                if (display && markers.intact(w, g)) {
                    markers.syncStage(w, g, Material.OXIDIZED_COPPER_CHEST);
                    markers.joinLegacyPairs(w, g, sites);
                }
            } else if (g.items().isEmpty()) {
                finish(g);
                return;
            } else if (!markers.intact(w, g)) {
                returnToOwner(w, g);
                return;
            } else {
                markers.syncStage(w, g, g.copperAt(now));
                if (display || expired) markers.joinLegacyPairs(w, g, sites);
                if (graves.get(g.id()) != g) return;
                if (expired) {
                    release(w, g);
                    if (graves.get(g.id()) != g) return;
                    if (menu != null && menu.player.isOnline())
                        PluginMessages.send(menu.player, "Protection has ended. Reopen the chest to use it normally.");
                }
            }
            if (display) markers.display(w, g, handedOff(w, g));
        } catch (IOException | RuntimeException e) {
            error("Reconciling death chest " + g.id(), e);
        }
    }
    private void returnToOwner(World w, DeathGrave g) throws IOException {
        closeRecovery(g.id());
        markers.clean(w, g, false);
        save(g.change(null, g.items(), null, false));
        Player p = Bukkit.getPlayer(g.owner());
        if (p != null) soon(p);
    }
    private void release(World w, DeathGrave g) throws IOException {
        List<Inventory> boxes = markers.inventories(w, g);
        if (boxes.size() != g.site().boxes() || boxes.stream().anyMatch(b -> !b.isEmpty())) {
            returnToOwner(w, g);
            return;
        }
        // The inventories and this receipt share one chunk save. A restart before that save replays from escrow.
        List<ItemStack[]> before = boxes.stream().map(Inventory::getContents).toList();
        try {
            int n = 0;
            for (var drop : g.items()) {
                boxes.get(n / 27).setItem(n % 27, drop.item().clone());
                n++;
            }
            chunk(w, g).getPersistentDataContainer().set(receipt(g), PersistentDataType.BYTE, (byte) 1);
            liveHandoffs.add(g.id());
        } catch (RuntimeException e) {
            for (int i = 0; i < boxes.size(); i++) boxes.get(i).setContents(before.get(i));
            throw e;
        }
    }
    private void finish(DeathGrave g) throws IOException {
        closeRecovery(g.id());
        World w = g.site() == null ? null : Bukkit.getWorld(g.site().world());
        if (g.site() != null) {
            if (!g.site().loaded(w)) return;
            markers.clean(w, g, handedOff(w, g));
        }
        forget(g);
        if (w != null) chunk(w, g).getPersistentDataContainer().remove(receipt(g));
    }
    @EventHandler
    public void load(ChunkLoadEvent e) {
        if (regions.isEmpty()) return;
        for (var id : Set.copyOf(regions.getOrDefault(Region.of(e.getChunk()), Set.of())))
            refresh(graves.get(id), true, true);
    }
    @EventHandler
    public void unload(ChunkUnloadEvent e) {
        if (regions.isEmpty()) return;
        for (var id : regions.getOrDefault(Region.of(e.getChunk()), Set.of())) {
            loadedSites.remove(id);
            closeRecovery(id);
            markers.hide(id);
        }
    }
    @EventHandler
    public void providerStarted(org.bukkit.event.server.PluginEnableEvent e) {
        providerChanged(e.getPlugin());
    }
    @EventHandler
    public void providerStopped(org.bukkit.event.server.PluginDisableEvent e) {
        providerChanged(e.getPlugin());
    }
    private void providerChanged(org.bukkit.plugin.Plugin other) {
        if (other.getName().equals("DecentHolograms") && plugin.isEnabled())
            Bukkit.getScheduler().runTask(plugin, () -> {
                markers.reload(enabled() || hasSites());
                for (var id : List.copyOf(loadedSites)) refresh(graves.get(id), false, true);
            });
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void click(PlayerInteractEvent e) {
        if (e.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK
                || e.useInteractedBlock() == Event.Result.DENY)
            return;
        Block b = e.getClickedBlock();
        DeathGrave g = at(b);
        if (g == null || g.site() == null) return;
        boolean sign = g.site().sign(b.getX(), b.getY(), b.getZ());
        boolean ours = sign ? markers.owned(b, g)
                            : markers.owned(b.getY() == g.site().y() ? b : b.getRelative(BlockFace.UP), g);
        if (!ours) return;
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND || e.getPlayer().isDead()
                || e.getPlayer().getGameMode() == GameMode.SPECTATOR) return;
        Player p = e.getPlayer();
        if (sign) {
            PluginMessages.send(p, g.name() + " · " + g.date() + " · " + g.cause() + "\n" + g.message());
            return;
        }
        // Never claim the original escrow after a public handoff, even if the clock moves backwards.
        boolean privateClaim = reserved(g, clock.millis()) && !handedOff(b.getWorld(), g);
        if (!owner(p, g) && privateClaim) {
            PluginMessages.send(p, "These belongings are reserved for " + g.name() + ".");
            return;
        }
        if (!sites.mayClaim(p, g.site())) {
            PluginMessages.send(p, "You do not have access to this container here.");
            return;
        }
        // A protection listener can synchronously change the record while checking access.
        if (graves.get(g.id()) != g || !p.getWorld().getUID().equals(g.site().world())) return;
        try {
            Block chest = b.getY() == g.site().y() ? b : b.getRelative(BlockFace.UP);
            if (!privateClaim || !reserved(g, clock.millis()) || handedOff(b.getWorld(), g)) {
                if (!handedOff(b.getWorld(), g)) {
                    refresh(g, false, false);
                    g = graves.get(g.id());
                }
                // Use the actual chest menu on either half, even while sneaking with an
                // item in hand. Paper checks locks and fires the regular inventory events.
                if (g != null && g.site() != null && handedOff(b.getWorld(), g)
                        && chest.getState(false) instanceof Chest box && markers.owned(box, g))
                    DeathChestMenu.openPublic(p, box);
            } else if (g.delivery() == null || p.getUniqueId().equals(g.delivery().player())) {
                if (p.isSneaking()) openRecovery(p, chest, settle(g, p));
                else claim(p, g);
            }
        } catch (IOException | RuntimeException ex) {
            error("Claiming death chest", ex);
        }
    }

    private DeathGrave settle(DeathGrave g, Player p) throws IOException {
        var pending = g.delivery();
        if (pending == null) return g;
        if (!p.getUniqueId().equals(pending.player()))
            throw new IllegalStateException("Delivery belongs to another player");
        var data = p.getPersistentDataContainer();
        boolean received = pending.receipt().toString().equals(data.get(receipt(g), PersistentDataType.STRING));
        if (received) p.saveData(); // Inventory and delivery receipt are persisted in the same player save.
        var settled = completeDelivery(g, received);
        data.remove(receipt(g));
        return settled;
    }
    private DeathGrave completeDelivery(DeathGrave g, boolean received) throws IOException {
        var settled = g.change(g.site(), received ? g.delivery().remaining() : g.items(), null, false);
        save(settled);
        return settled;
    }
    private void claim(Player p, DeathGrave g) throws IOException {
        g = settle(g, p);
        if (g.items().isEmpty()) {
            finish(g);
            return;
        }
        var transfer = DeathItems.plan(p.getInventory(), g.items(), owner(p, g));
        if (transfer.moved() == 0) {
            PluginMessages.send(p, g.site() == null
                    ? "Make room and use /vps recover for your saved items."
                    : "Your inventory is full. Make room and right-click the death chest again.");
            return;
        }
        g = deliver(p, g, transfer);
        if (g.site() != null) celebrate(p, g);
        PluginMessages.send(p,
                g.items().isEmpty()        ? "Your death items have been recovered."
                        : g.site() == null ? "Recovered what fits. Make room and use /vps recover for the rest."
                                           : "Recovered what fits. Right-click the chest again when you have room.");
        if (g.items().isEmpty()) finish(g);
    }

    // Quick and selective recovery share the same crash-safe inventory receipt.
    private DeathGrave deliver(Player p, DeathGrave g, DeathItems.Transfer transfer) throws IOException {
        var delivery = new DeathGrave.Delivery(p.getUniqueId(), UUID.randomUUID(), transfer.remaining());
        g = g.change(g.site(), g.items(), delivery, false);
        save(g);
        var old = p.getInventory().getContents();
        try {
            p.getInventory().setContents(transfer.contents());
            p.getPersistentDataContainer().set(receipt(g), PersistentDataType.STRING, delivery.receipt().toString());
        } catch (RuntimeException e) {
            p.getInventory().setContents(old);
            p.getPersistentDataContainer().remove(receipt(g));
            throw e;
        }
        return settle(g, p);
    }

    private void openRecovery(Player p, Block chest, DeathGrave g) throws IOException {
        if (g.items().isEmpty()) {
            finish(g);
            return;
        }
        if (!markers.intact(p.getWorld(), g)) return;
        closeRecovery(g.id());
        var menu = new DeathChestMenu(p, chest, g);
        if (menu.getInventory().isEmpty()) {
            PluginMessages.send(p, "The remaining items are in the earlier chests.");
            return;
        }
        if (p.openInventory(menu.getInventory()) == null || !menu.open()) return;
        recovery.put(g.id(), menu);
        PluginMessages.send(p, "Left-click to take a stack or right-click for half. You can’t deposit items here.");
    }
    private void closeRecoveries() {
        for (var id : Set.copyOf(recovery.keySet())) closeRecovery(id);
    }
    private void closeRecovery(UUID id) {
        var menu = recovery.remove(id);
        if (menu == null) return;
        menu.getInventory().clear();
        if (menu.open()) menu.player.closeInventory();
    }
    @EventHandler
    public void close(InventoryCloseEvent e) {
        if (!recovery.isEmpty() && e.getInventory().getHolder(false) instanceof DeathChestMenu menu
                && menu.player == e.getPlayer()) {
            recovery.remove(menu.grave().id(), menu);
            menu.getInventory().clear();
        }
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void drag(InventoryDragEvent e) {
        if (recovery.isEmpty()) return;
        var top = e.getInventory();
        if (top.getHolder(false) instanceof DeathChestMenu
                && e.getRawSlots().stream().anyMatch(slot -> slot < top.getSize()))
            e.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void select(InventoryClickEvent e) {
        if (recovery.isEmpty()) return;
        var top = e.getInventory();
        if (!(top.getHolder(false) instanceof DeathChestMenu menu)) return;
        int slot = e.getRawSlot();
        var click = e.getClick();
        boolean simple = click == ClickType.LEFT || click == ClickType.RIGHT;
        // Allow ordinary rearrangement below. Block shift deposits, hotbar swaps,
        // double-click collection, drops, creative cloning and all direct edits above.
        if (slot >= top.getSize() && simple && e.getAction() != InventoryAction.COLLECT_TO_CURSOR
                && e.getAction() != InventoryAction.MOVE_TO_OTHER_INVENTORY) return;
        e.setCancelled(true);
        int index = menu.index(slot);
        if (index < 0 || !simple || menu.player != e.getWhoClicked() || !e.getCursor().isEmpty()) return;
        var selected = menu.grave().items().get(index);
        // Finish Paper's cancelled inventory transaction before writing player data or
        // closing the screen. Revalidate the specific stack when this callback runs.
        Bukkit.getScheduler().runTask(plugin, () -> withdraw(menu, slot, selected, click == ClickType.RIGHT));
    }
    private void withdraw(DeathChestMenu menu, int slot, DeathItems.Drop selected, boolean half) {
        var g = menu.grave();
        var p = menu.player;
        int index = menu.index(slot);
        if (recovery.get(g.id()) != menu || !menu.open() || index < 0
                || g.items().get(index) != selected || !p.getItemOnCursor().isEmpty()) return;
        try {
            if (!owner(p, g) || !menu.inReach() || !sites.mayClaim(p, g.site())
                    || recovery.get(g.id()) != menu || graves.get(g.id()) != g
                    || !reserved(g, clock.millis()) || handedOff(p.getWorld(), g) || !markers.intact(p.getWorld(), g)) {
                closeRecovery(g.id());
                return;
            }
            var transfer = DeathItems.take(p.getInventory(), g.items(), index, half);
            if (transfer.moved() == 0) {
                PluginMessages.send(p, "Make room in your inventory to take this stack.");
                return;
            }
            var next = deliver(p, g, transfer);
            menu.update(slot, next);
            if (next.items().isEmpty()) {
                finish(next);
                celebrate(p, next);
                PluginMessages.send(p, "Your death items have been recovered.");
            } else if (menu.getInventory().isEmpty()) {
                closeRecovery(g.id());
                PluginMessages.send(p, "Reopen the first chest to recover the rest.");
            }
        } catch (IOException | RuntimeException ex) {
            closeRecovery(g.id());
            error("Recovering a death chest stack", ex);
        }
    }
    private void celebrate(Player player, DeathGrave grave) {
        var site = grave.site();
        var at = new Location(player.getWorld(), site.x() + .5, site.y() + 1.1, site.z() + .5);
        player.spawnParticle(Particle.HAPPY_VILLAGER, at, 16, .35, .25, .35, 0);
        player.playSound(at, Sound.BLOCK_NOTE_BLOCK_CHIME, SoundCategory.PLAYERS, .65f, 1.0f);
        for (int beat = 1; beat <= 2; beat++) {
            float pitch = beat == 1 ? 1.26f : 1.5f;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline() && player.getWorld().equals(at.getWorld()))
                    player.playSound(at, Sound.BLOCK_NOTE_BLOCK_CHIME, SoundCategory.PLAYERS, .65f, pitch);
            }, beat * 3L);
        }
    }
    private void soon(Player p) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (p.isOnline() && !p.isDead()) recover(p, false);
        });
    }
    @EventHandler(priority = EventPriority.MONITOR)
    public void join(PlayerJoinEvent e) {
        soon(e.getPlayer());
    }
    @EventHandler(priority = EventPriority.MONITOR)
    public void respawn(PlayerRespawnEvent e) {
        soon(e.getPlayer());
    }
    private boolean recoverEmergency(Player p) throws InvalidConfigurationException {
        var playerData = p.getPersistentDataContainer();
        String extra = emergencyData(playerData, emergency);
        if (extra == null) return false;
        var plan = DeathItems.plan(p.getInventory(), readEmergency(extra), true);
        if (plan.moved() > 0) {
            var old = p.getInventory().getContents();
            try {
                p.getInventory().setContents(plan.contents());
                writeEmergency(p, plan.remaining());
            } catch (RuntimeException failure) {
                p.getInventory().setContents(old);
                setEmergency(playerData, emergency, extra);
                throw failure;
            }
            p.saveData();
        }
        PluginMessages.send(p, plan.remaining().isEmpty()
                ? "Recovered your saved death items." : "Make room and use /vps recover for the rest.");
        return true;
    }

    void recover(Player p, boolean command) {
        if (p.isDead()) return;
        boolean found = false, failed = false;
        try {
            found = recoverEmergency(p);
        } catch (InvalidConfigurationException | RuntimeException e) {
            failed = true;
            error("Recovering emergency death items for " + p.getName(), e);
        }
        // Settling or claiming can remove a grave. Snapshot just this owner's IDs, then read each live record.
        for (var id : List.copyOf(byOwner.getOrDefault(p.getUniqueId(), Set.of()))) {
            var g = graves.get(id);
            if (g == null || !owner(p, g)) continue;
            try {
                if (g.delivery() != null) {
                    g = settle(g, p);
                    if (g.items().isEmpty()) {
                        finish(g);
                        continue;
                    }
                }
                found = true;
                var site = g.site();
                if (site == null) {
                    claim(p, g);
                } else if (command) {
                    var world = Bukkit.getWorld(site.world());
                    PluginMessages.send(p, "Death chest in " + (world == null ? site.world() : world.getName())
                            + " at " + site.x() + ", " + site.y() + ", " + site.z() + "."
                            + (reserved(g, clock.millis()) ? " Sneak and right-click to choose items."
                                                         : " Protection has ended."));
                }
            } catch (IOException | RuntimeException e) {
                failed = true;
                error("Recovering death chest " + id + " for " + p.getName(), e);
            }
        }
        if (!command) return;
        if (failed) PluginMessages.send(p, "Some death items could not be recovered. Ask an admin to check the log.");
        else if (!found) PluginMessages.send(p, "You have no death items awaiting an inventory return.");
    }
}
