package com.iruixos.vanillaplussuite;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.Beehive;
import org.bukkit.entity.Bee;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.event.entity.EntityEnterBlockEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent;

/** Conservative, loaded-chunk-only bee colony assistance. No honey is created directly. */
public final class BeeColonyCooperation implements Listener {
    private final JavaPlugin plugin;
    private BukkitTask task;
    private final NamespacedKey originalHive;
    private final NamespacedKey originalWorld;
    private final NamespacedKey visitStarted;
    private final LinkedHashSet<UUID> deferredRestores = new LinkedHashSet<>();
    private BukkitTask restoreTask;
    private final NamespacedKey guestEntered;
    private final Map<UUID, Long> lastSearch = new HashMap<>();
    private final Map<Location, Integer> observedHoney = new HashMap<>();
    private record ChunkKey(UUID world, int x, int z) {}
    private record HiveIndex(long scanned, Set<Location> hives) {}
    private final Map<ChunkKey, HiveIndex> hiveIndex = new HashMap<>();
    private final LinkedHashSet<ChunkKey> wanted = new LinkedHashSet<>();
    private final Map<UUID, Set<UUID>> loadedBees = new HashMap<>();
    private final LinkedHashSet<UUID> bees = new LinkedHashSet<>();
    private long nextRound;
    private long tick;

    public BeeColonyCooperation(JavaPlugin plugin) {
        this.plugin = plugin;
        originalHive = new NamespacedKey(plugin, "bee_original_hive");
        originalWorld = new NamespacedKey(plugin, "bee_original_world");
        visitStarted = new NamespacedKey(plugin, "bee_visit_started");
        guestEntered = new NamespacedKey(plugin, "bee_guest_entered");
    }
    private boolean setting(String key, boolean def) { return plugin.getConfig().getBoolean("bee-colony-cooperation." + key, def); }
    private int number(String key, int def) { return plugin.getConfig().getInt("bee-colony-cooperation." + key, def); }
    private boolean enabled() { return setting("enabled", false); }

    public void restart() {
        boolean active = enabled();
        reset(active);
        if (!active) return;
        nextRound = 1;
        tick = 0;
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::work, 1L, 1L);
    }

    public void stop() {
        reset(false);
    }

    private void reset(boolean track) {
        if (task != null) { task.cancel(); task = null; }
        if (restoreTask != null) { restoreTask.cancel(); restoreTask = null; }
        deferredRestores.clear();
        // Seed once alongside the existing visit restoration. Entity events maintain membership
        // between reloads, including hive entry, world changes and chunk unloads.
        loadedBees.clear();
        for (World world : Bukkit.getWorlds()) {
            for (Bee bee : world.getEntitiesByClass(Bee.class)) {
                restore(bee, true);
                if (track) track(world, bee);
            }
        }
        hiveIndex.clear(); wanted.clear(); bees.clear(); lastSearch.clear(); observedHoney.clear();
    }

    private static boolean loaded(Location location) {
        return location != null && location.isWorldLoaded()
                && location.getWorld().isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4);
    }

    private static boolean hiveType(Material type) { return type == Material.BEEHIVE || type == Material.BEE_NEST; }
    private boolean validHive(Location location) { return loaded(location) && hiveType(location.getBlock().getType()); }

    private boolean restore(Bee bee, boolean forced) {
        var data = bee.getPersistentDataContainer();
        int[] coords = data.get(originalHive, PersistentDataType.INTEGER_ARRAY);
        String previousWorld = data.get(originalWorld, PersistentDataType.STRING);
        if (coords == null || coords.length != 3 || previousWorld == null) return false;
        World world;
        try { world = Bukkit.getWorld(UUID.fromString(previousWorld)); }
        catch (IllegalArgumentException invalid) { return false; }
        Location home = world == null ? null : new Location(world, coords[0], coords[1], coords[2]);
        if (!loaded(home)) {
            if (forced && !enabled() && plugin.isEnabled()) retryRestoration(bee.getUniqueId());
            return true;
        }
        Long started = data.get(visitStarted, PersistentDataType.LONG);
        if (!forced && !data.has(guestEntered) && started != null && System.currentTimeMillis() - started < 120_000) return true;
        if (world.equals(bee.getWorld()) && validHive(home)) bee.setHive(home);
        data.remove(originalHive); data.remove(originalWorld); data.remove(visitStarted); data.remove(guestEntered);
        return true;
    }

    private void retryRestoration(UUID id) {
        deferredRestores.add(id);
        if (restoreTask != null) return;
        restoreTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            int count = Math.min(8, deferredRestores.size());
            while (count-- > 0) {
                if (Bukkit.getEntity(deferredRestores.removeFirst()) instanceof Bee bee) restore(bee,true);
            }
            if (deferredRestores.isEmpty()) { restoreTask.cancel(); restoreTask = null; }
        }, 40,40);
    }

    private void startVisit(Bee bee, Location home, Location guest) {
        var data = bee.getPersistentDataContainer();
        data.set(originalHive, PersistentDataType.INTEGER_ARRAY, new int[]{
                home.getBlockX(), home.getBlockY(), home.getBlockZ()});
        data.set(originalWorld, PersistentDataType.STRING, home.getWorld().getUID().toString());
        data.set(visitStarted, PersistentDataType.LONG, System.currentTimeMillis());
        bee.setHive(guest);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void entering(EntityEnterBlockEvent event) {
        if (event.getEntity() instanceof Bee bee && hiveType(event.getBlock().getType())
                && bee.getPersistentDataContainer().has(originalHive))
            bee.getPersistentDataContainer().set(guestEntered, PersistentDataType.BYTE, (byte) 1);
    }

    private void track(World world, Bee bee) {
        loadedBees.computeIfAbsent(world.getUID(), ignored -> new HashSet<>()).add(bee.getUniqueId());
    }

    @EventHandler public void added(EntityAddToWorldEvent event) {
        if (!(event.getEntity() instanceof Bee bee)) return;
        if (task != null) track(event.getWorld(), bee);
        if (bee.getPersistentDataContainer().has(originalHive))
            Bukkit.getScheduler().runTask(plugin, () -> { if (bee.isValid()) restore(bee, !enabled()); });
    }

    @EventHandler public void removed(EntityRemoveFromWorldEvent event) {
        if (!(event.getEntity() instanceof Bee bee)) return;
        UUID id = bee.getUniqueId(), world = event.getWorld().getUID();
        var active = loadedBees.get(world);
        if (active != null && active.remove(id) && active.isEmpty()) loadedBees.remove(world);
        bees.remove(id);
        deferredRestores.remove(id);
        lastSearch.remove(id);
    }

    private Set<Location> hives(World world, int cx, int cz) {
        if (!world.isChunkLoaded(cx, cz)) return Set.of();
        ChunkKey key = new ChunkKey(world.getUID(), cx, cz);
        HiveIndex entry = hiveIndex.get(key);
        if (entry == null || tick - entry.scanned() >= 1200) wanted.add(key);
        return entry == null ? Set.of() : entry.hives();
    }

    private void indexChunk(ChunkKey key) {
        World world = Bukkit.getWorld(key.world());
        if (world == null || !world.isChunkLoaded(key.x(), key.z())) return;
        Set<Location> hives = new HashSet<>();
        for (var state : world.getChunkAt(key.x(), key.z()).getTileEntities(b -> hiveType(b.getType()), false))
            hives.add(state.getLocation());
        hiveIndex.put(key, new HiveIndex(tick, hives));
    }

    private void invalidate(Block block) {
        if (!hiveType(block.getType())) return;
        hiveIndex.remove(new ChunkKey(block.getWorld().getUID(), block.getX() >> 4, block.getZ() >> 4));
    }
    @EventHandler(priority=EventPriority.MONITOR, ignoreCancelled=true)
    public void placed(BlockPlaceEvent event) { invalidate(event.getBlockPlaced()); }
    @EventHandler(priority=EventPriority.MONITOR, ignoreCancelled=true)
    public void broken(BlockBreakEvent event) { invalidate(event.getBlock()); }
    @EventHandler public void unloaded(ChunkUnloadEvent event) {
        Chunk chunk = event.getChunk();
        ChunkKey key = new ChunkKey(chunk.getWorld().getUID(), chunk.getX(), chunk.getZ());
        hiveIndex.remove(key); wanted.remove(key);
    }

    private boolean eligible(Block block, boolean requireEmpty) {
        if (!validHive(block.getLocation())) return false;
        if (block.getType() == Material.BEEHIVE && !setting("include-beehives", true)) return false;
        if (block.getType() == Material.BEE_NEST && !setting("include-bee-nests", true)) return false;
        if (!(block.getState(false) instanceof Beehive hive)) return false;
        if (hive.getEntityCount() >= hive.getMaxEntities()) return false;
        if (requireEmpty && hive.getEntityCount() != 0) return false;
        if (setting("ignore-full-hives", true) && block.getBlockData() instanceof org.bukkit.block.data.type.Beehive data
                && data.getHoneyLevel() >= data.getMaximumHoneyLevel()) return false;
        return true;
    }

    private Location findHive(Bee bee, Location excluded, boolean emptyOnly) {
        int radius = Math.max(2, Math.min(16, number("search-radius", 12)));
        Location base = bee.getLocation(); World world = bee.getWorld();
        Location best = null; double bestDistance = Double.MAX_VALUE;
        int x = base.getBlockX(), z = base.getBlockZ();
        for (int cx = (x-radius)>>4; cx <= (x+radius)>>4; cx++)
            for (int cz = (z-radius)>>4; cz <= (z+radius)>>4; cz++)
                for (Location candidate : hives(world,cx,cz)) {
                    if (Math.abs(candidate.getBlockY()-base.getBlockY()) > 5 || Math.abs(candidate.getBlockX()-x) > radius
                            || Math.abs(candidate.getBlockZ()-z) > radius || candidate.equals(excluded)) continue;
                    if (!eligible(candidate.getBlock(), emptyOnly)) continue;
                    double distance = base.distanceSquared(candidate);
                    if (distance < bestDistance) { bestDistance = distance; best = candidate; }
                }
        return best;
    }

    private void work() {
        tick++;
        if (tick >= nextRound) {
            nextRound = tick + Math.max(40, number("scan-interval-ticks", 100));
            Set<UUID> worlds = new HashSet<>();
            for (Player player : Bukkit.getOnlinePlayers()) {
                UUID world = player.getWorld().getUID();
                if (worlds.add(world)) bees.addAll(loadedBees.getOrDefault(world, Set.of()));
            }
            long cutoff = System.currentTimeMillis() - Math.max(60_000L, number("search-cooldown-seconds", 30) * 2000L);
            lastSearch.values().removeIf(at -> at < cutoff);
            if (setting("activity-particles",true)) showActivity();
        }
        for (int i=0; i<3 && !wanted.isEmpty(); i++) indexChunk(wanted.removeFirst());
        for (int i=0; i<8 && !bees.isEmpty(); i++)
            if (Bukkit.getEntity(bees.removeFirst()) instanceof Bee bee && bee.isValid()) assist(bee);
    }

    private void assist(Bee bee) {
        if (restore(bee, false) || bee.isDead() || bee.getAnger() > 0) return;
        long now = System.currentTimeMillis();
        UUID id = bee.getUniqueId();
        if (now - lastSearch.getOrDefault(id, 0L) < Math.max(5, number("search-cooldown-seconds",30))*1000L) return;
        lastSearch.put(id, now);
        Location home = bee.getHive();
        if (home != null && !loaded(home)) return;
        if (validHive(home)) {
            if (!setting("share-honey", true) || !bee.hasNectar()
                    || !(home.getBlock().getBlockData() instanceof org.bukkit.block.data.type.Beehive data)
                    || data.getHoneyLevel() < data.getMaximumHoneyLevel()) return;
            Location guest = findHive(bee, home, setting("empty-hives-only",true));
            if (guest != null) startVisit(bee, home, guest);
            return;
        }
        boolean raining = bee.getWorld().hasStorm() || bee.getWorld().isThundering();
        if (raining && !setting("rain-shelter",true)) return;
        if (!setting("improved-hive-selection",true) && !setting("relocation-assistance",true)
                && !(raining && setting("rain-shelter",true))) return;
        Location replacement = findHive(bee,null,false);
        if (replacement != null) bee.setHive(replacement);
    }

    private void showActivity() {
        int radius = Math.max(2, Math.min(12, number("activity-radius",8)));
        Map<Location, List<Player>> viewers = new HashMap<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            Location base = player.getLocation();
            int x = base.getBlockX(), z = base.getBlockZ();
            for (int cx=(x-radius)>>4; cx<=(x+radius)>>4; cx++)
                for (int cz=(z-radius)>>4; cz<=(z+radius)>>4; cz++)
                    for (Location hive : hives(player.getWorld(),cx,cz))
                        if (Math.abs(hive.getBlockY()-base.getBlockY())<=3 && hive.distanceSquared(base)<=radius*radius)
                            viewers.computeIfAbsent(hive, ignored -> new ArrayList<>()).add(player);
        }
        observedHoney.keySet().retainAll(viewers.keySet());
        viewers.forEach((loc, players) -> {
            if (!(loc.getBlock().getBlockData() instanceof org.bukkit.block.data.type.Beehive hive)) return;
            int honey = hive.getHoneyLevel();
            Integer previous = observedHoney.put(loc,honey);
            if (previous != null && honey > previous)
                for (Player player : players) player.spawnParticle(Particle.HAPPY_VILLAGER, loc.clone().add(.5,.8,.5),4,.2,.2,.2,0);
        });
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInspect(PlayerInteractEvent event) {
        if (!enabled() || !setting("occupancy-inspection", true)
                || event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND
                || !event.getPlayer().isSneaking()
                || !event.getPlayer().getInventory().getItemInMainHand().getType().isAir()) return;
        Block block = event.getClickedBlock();
        if (block == null || !hiveType(block.getType()) || !(block.getState(false) instanceof Beehive hive)) return;
        int honey = block.getBlockData() instanceof org.bukkit.block.data.type.Beehive data ? data.getHoneyLevel() : 0;
        PluginMessages.send(event.getPlayer(), "Hive: " + hive.getEntityCount() + "/" + hive.getMaxEntities()
                + " bees inside | Honey: " + honey + "/5");
        event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
    }
}
