package com.iruixos.vanillaplussuite;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Shelf;
import org.bukkit.block.Lectern;
import org.bukkit.block.data.type.Light;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Experimental actual block-light backend. LIGHT blocks are temporarily written into AIR only.
 * A write-ahead journal lets us clean up across unexpected shutdowns without force-loading chunks.
 * We never replace water, solid blocks, existing light blocks, or another plugin's changes.
 * This modifies world blocks temporarily; no packet-only light or third-party API is claimed.
 */
final class WelcomeBookLight implements Listener {
    private record Position(UUID world, int x, int y, int z) {
        static Position of(Location location) {
            return new Position(location.getWorld().getUID(), location.getBlockX(), location.getBlockY(), location.getBlockZ());
        }
        String serial() { return world + ":" + x + ":" + y + ":" + z; }
        static Position parse(String line) {
            String[] parts = line.split(":", 4);
            if (parts.length != 4) return null;
            try { return new Position(UUID.fromString(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), Integer.parseInt(parts[3])); }
            catch (IllegalArgumentException ignored) { return null; }
        }
    }

    private final VanillaPlusSuite plugin;
    private final WelcomeBook book;
    private final File journalFile;
    private final Set<Position> owned = new LinkedHashSet<>();
    private final Set<Position> pendingRecovery = new LinkedHashSet<>();
    private BukkitTask task;
    private boolean warned;

    WelcomeBookLight(VanillaPlusSuite plugin, WelcomeBook book) {
        this.plugin = plugin;
        this.book = book;
        journalFile = new File(new File(plugin.getDataFolder(), "welcomebook"), "dynamic-light-recovery.yml");
    }

    void start() {
        readJournal();
        // Register before initial cleanup, to catch chunks that load after startup.
        Bukkit.getPluginManager().registerEvents(this, plugin);
        recoverLoaded();
        reload();
    }

    void reload() {
        if (task != null) { task.cancel(); task = null; }
        restoreOwned();
        if (!enabled()) return;
        if (!warned) {
            warned = true;
            plugin.getLogger().warning("Welcome Book dynamic lighting uses temporary native LIGHT blocks in empty air. "
                    + "World state is journaled for recovery; test with region plugins and keep backups.");
        }
        long ticks = Math.max(2, Math.min(40, plugin.getConfig().getLong(
                "welcome-book.dropped-book.dynamic-light.update-interval-ticks", 4L)));
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 10L, ticks);
    }

    void stop() {
        if (task != null) { task.cancel(); task = null; }
        restoreOwned();
    }

    private boolean enabled() {
        return book.active() && plugin.getConfig().getBoolean("welcome-book.dropped-book.dynamic-light.enabled", false);
    }

    private int level() {
        return Math.max(1, Math.min(15, plugin.getConfig().getInt("welcome-book.dropped-book.dynamic-light.level", 14)));
    }

    private boolean option(String name, boolean fallback) {
        return plugin.getConfig().getBoolean("welcome-book.dropped-book.dynamic-light." + name, fallback);
    }

    private void tick() {
        if (!enabled()) { restoreOwned(); return; }
        Set<Position> desired = new LinkedHashSet<>();
        int limit = Math.max(1, Math.min(256, plugin.getConfig().getInt(
                "welcome-book.dropped-book.dynamic-light.max-sources", 64)));
        int radius = Math.max(8, Math.min(48, plugin.getConfig().getInt(
                "welcome-book.dropped-book.dynamic-light.search-radius", 24)));

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (desired.size() >= limit) break;
            if (option("held", true) && (book.isOfficial(player.getInventory().getItemInMainHand())
                    || book.isOfficial(player.getInventory().getItemInOffHand()))) {
                addCandidate(desired, player.getLocation().add(0, 0.1, 0), limit);
            }
            for (Entity entity : player.getNearbyEntities(radius, radius, radius)) {
                if (desired.size() >= limit) break;
                if (option("dropped", true) && entity instanceof Item drop && book.isOfficial(drop.getItemStack()))
                    addCandidate(desired, entity.getLocation(), limit);
                else if (option("item-frames", true) && entity instanceof ItemFrame frame && book.isOfficial(frame.getItem()))
                    addCandidate(desired, frame.getLocation(), limit);
                else if (option("item-displays", true) && entity instanceof ItemDisplay display && book.isOfficial(display.getItemStack()))
                    addCandidate(desired, display.getLocation(), limit);
            }
            if (option("shelves", true) && desired.size() < limit) {
                World world = player.getWorld();
                int cx = player.getLocation().getBlockX() >> 4, cz = player.getLocation().getBlockZ() >> 4;
                int chunkRadius = (radius + 15) / 16;
                for (int dx = -chunkRadius; dx <= chunkRadius && desired.size() < limit; dx++) {
                    for (int dz = -chunkRadius; dz <= chunkRadius && desired.size() < limit; dz++) {
                        if (!world.isChunkLoaded(cx + dx, cz + dz)) continue;
                        Chunk chunk = world.getChunkAt(cx + dx, cz + dz);
                        for (BlockState state : chunk.getTileEntities()) {
                            if (desired.size() >= limit) break;
                            if (option("lecterns", true) && state instanceof Lectern lectern
                                    && book.isOfficial(lectern.getInventory().getItem(0))) {
                                addCandidate(desired, lectern.getLocation().add(0.5, 1, 0.5), limit);
                                continue;
                            }
                            if (!(state instanceof Shelf shelf)) continue;
                            if (shelf.getLocation().distanceSquared(player.getLocation()) > radius * radius) continue;
                            for (ItemStack item : shelf.getInventory().getContents()) {
                                if (book.isOfficial(item)) {
                                    addCandidate(desired, shelf.getLocation().add(0.5, 1, 0.5), limit);
                                    break;
                                }
                            }
                        }
                    }
                }
            }
        }

        // Remove stale lights before placing new ones; overlapping sources use one light block.
        for (Position pos : new ArrayList<>(owned)) if (!desired.contains(pos)) {
            owned.remove(pos);
            // Keep the location journaled until the block is actually cleaned.
            if (!restore(pos)) pendingRecovery.add(pos);
            saveJournal();
        }
        for (Position pos : desired) {
            if (owned.size() >= limit) break;
            if (owned.contains(pos) || pendingRecovery.contains(pos)) continue;
            Block block = loadedBlock(pos);
            if (block == null || block.getType() != Material.AIR) continue;
            // Write-ahead: persist the pending location BEFORE changing the world.
            owned.add(pos);
            if (!saveJournal()) {
                owned.remove(pos);
                break;
            }
            if (block.getType() == Material.AIR) {
                Light data = (Light) Bukkit.createBlockData(Material.LIGHT);
                data.setLevel(level());
                block.setBlockData(data, false);
            }
        }
    }

    private void addCandidate(Set<Position> out, Location where, int limit) {
        if (out.size() >= limit || where.getWorld() == null) return;
        // Use empty air only; never replace water, foliage, solid blocks, or other light blocks.
        Position primary = Position.of(where);
        if (available(primary)) { out.add(primary); return; }
        Position above = Position.of(where.clone().add(0, 1, 0));
        if (available(above)) out.add(above);
    }

    private boolean available(Position pos) {
        if (owned.contains(pos)) return true;
        if (pendingRecovery.contains(pos)) return false;
        Block b = loadedBlock(pos);
        return b != null && b.getType() == Material.AIR;
    }

    private Block loadedBlock(Position pos) {
        World world = Bukkit.getWorld(pos.world());
        if (world == null || pos.y() < world.getMinHeight() || pos.y() >= world.getMaxHeight()) return null;
        if (!world.isChunkLoaded(pos.x() >> 4, pos.z() >> 4)) return null;
        return world.getBlockAt(pos.x(), pos.y(), pos.z());
    }

    /** Restore only our own unoccupied LIGHT blocks. Never overwrite a later player edit. */
    private boolean restore(Position pos) {
        Block block = loadedBlock(pos);
        if (block == null) return false;
        if (block.getType() == Material.LIGHT) block.setType(Material.AIR, false);
        return true;
    }

    private void restoreOwned() {
        for (Position pos : new ArrayList<>(owned)) {
            owned.remove(pos);
            if (!restore(pos)) pendingRecovery.add(pos);
        }
        saveJournal();
    }

    private void readJournal() {
        pendingRecovery.clear();
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(journalFile);
        for (String encoded : yaml.getStringList("locations")) {
            Position pos = Position.parse(encoded);
            if (pos != null) pendingRecovery.add(pos);
        }
    }

    private void recoverLoaded() {
        boolean changed = false;
        for (Position pos : new ArrayList<>(pendingRecovery)) {
            if (restore(pos)) { pendingRecovery.remove(pos); changed = true; }
        }
        if (changed) saveJournal();
    }

    @EventHandler public void onChunkLoad(ChunkLoadEvent event) {
        // Deferred recovery only. The normal tick will discover new visible sources.
        Chunk chunk = event.getChunk();
        boolean changed = false;
        for (Position pos : new ArrayList<>(pendingRecovery)) {
            if (!pos.world().equals(chunk.getWorld().getUID()) || (pos.x() >> 4) != chunk.getX()
                    || (pos.z() >> 4) != chunk.getZ()) continue;
            if (restore(pos)) { pendingRecovery.remove(pos); changed = true; }
        }
        if (changed) saveJournal();
    }

    private boolean saveJournal() {
        List<String> positions = new ArrayList<>();
        for (Position pos : owned) positions.add(pos.serial());
        for (Position pos : pendingRecovery) if (!owned.contains(pos)) positions.add(pos.serial());
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("locations", positions);
        try {
            journalFile.getParentFile().mkdirs();
            yaml.save(journalFile);
            return true;
        } catch (IOException error) {
            // Fail closed: stop creating new block sources if safe recovery can't be persisted.
            plugin.getLogger().severe("Unable to journal Welcome Book light blocks: " + error.getMessage());
            if (task != null) { task.cancel(); task = null; }
            return false;
        }
    }
}
