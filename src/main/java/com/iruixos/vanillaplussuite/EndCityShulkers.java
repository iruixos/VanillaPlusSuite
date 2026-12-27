package com.iruixos.vanillaplussuite;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Chunk;
import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.bukkit.GameRules;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Shulker;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.bukkit.generator.structure.GeneratedStructure;
import org.bukkit.generator.structure.Structure;
import org.bukkit.generator.structure.StructurePiece;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;

final class EndCityShulkers {
    private static final long INTERVAL_TICKS = 5 * 60 * 20;
    private static final int MAX_PIECES = 16;
    private static final int COLUMNS_PER_PIECE = 2;
    private static final int DEFAULT_MAX_SPAWNS = 4;
    private static final int DEFAULT_CHUNK_CAP = 8;
    private static final int DEFAULT_SPACING = 4;
    private static final String CONFIG = "end-city-shulker-respawning.";
    private final JavaPlugin plugin;
    private int maxSpawnsPerCity = DEFAULT_MAX_SPAWNS;
    private int maxShulkersPerChunk = DEFAULT_CHUNK_CAP;
    private int minimumSpacing = DEFAULT_SPACING;
    private BukkitTask task;

    EndCityShulkers(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    void restart() {
        stop();
        var config = plugin.getConfig();
        if (config.getBoolean(CONFIG + "enabled", false)) {
            maxSpawnsPerCity = Math.clamp(config.getInt(CONFIG + "max-spawns-per-city", DEFAULT_MAX_SPAWNS),
                    1, MAX_PIECES * COLUMNS_PER_PIECE);
            maxShulkersPerChunk = Math.max(1, config.getInt(CONFIG + "max-shulkers-per-chunk", DEFAULT_CHUNK_CAP));
            minimumSpacing = Math.clamp(config.getInt(CONFIG + "minimum-spacing-blocks", DEFAULT_SPACING), 0, 16);
            task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, INTERVAL_TICKS, INTERVAL_TICKS);
        }
    }

    void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
    }

    void tick() {
        for (World world : plugin.getServer().getWorlds()) {
            if (world.getEnvironment() != World.Environment.THE_END || world.getDifficulty() == Difficulty.PEACEFUL
                    || !world.getAllowMonsters()
                    || !Boolean.TRUE.equals(world.getGameRuleValue(GameRules.SPAWN_MOBS))
                    || !Boolean.TRUE.equals(world.getGameRuleValue(GameRules.SPAWN_MONSTERS))) continue;

            List<Location> visitors = new ArrayList<>();
            for (Player player : world.getPlayers()) {
                GameMode mode = player.getGameMode();
                if (!player.isDead() && (mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE)) {
                    visitors.add(player.getLocation());
                }
            }
            Set<Chunk> checkedChunks = new HashSet<>();
            Set<BoundingBox> checkedCities = new HashSet<>();
            for (Location visitor : visitors) {
                int cx = visitor.getBlockX() >> 4;
                int cz = visitor.getBlockZ() >> 4;
                if (!world.isChunkLoaded(cx, cz)) continue;
                Chunk chunk = world.getChunkAt(cx, cz);
                if (!checkedChunks.add(chunk) || !chunk.isEntitiesLoaded()) continue;
                for (GeneratedStructure city : chunk.getStructures(Structure.END_CITY)) {
                    if (checkedCities.add(city.getBoundingBox())) replenish(world, city, visitors);
                }
            }
        }
    }

    void replenish(World world, GeneratedStructure city, List<Location> visitors) {
        List<StructurePiece> pieces = new ArrayList<>(city.getPieces());
        Collections.shuffle(pieces);
        var random = ThreadLocalRandom.current();
        Set<Location> attempted = new HashSet<>();
        Set<Chunk> full = new HashSet<>();
        for (int i = 0; i < Math.min(MAX_PIECES, pieces.size()); i++) {
            BoundingBox piece = pieces.get(i).getBoundingBox();
            for (int sample = 0; sample < COLUMNS_PER_PIECE; sample++) {
                // Structure piece bounds are inclusive block coordinates.
                int x = random.nextInt((int) piece.getMinX(), (int) piece.getMaxX() + 1);
                int z = random.nextInt((int) piece.getMinZ(), (int) piece.getMaxZ() + 1);
                if (!world.isChunkLoaded(x >> 4, z >> 4)) continue;
                Chunk chunk = world.getChunkAt(x >> 4, z >> 4);
                if (!chunk.isEntitiesLoaded() || full.contains(chunk)) continue;
                Location spot = findSpot(world, x, z, piece, visitors, attempted);
                if (spot == null) continue;
                // Cache only a rejection, and only for this survey. A successful spawn can
                // fill the last slot, so never reuse an earlier count for another attempt.
                if (atPopulationCap(chunk)) {
                    full.add(chunk);
                    continue;
                }
                attempted.add(spot);
                world.spawn(spot, Shulker.class, SpawnReason.NATURAL);
                if (attempted.size() >= maxSpawnsPerCity) return;
            }
        }
    }

    private boolean atPopulationCap(Chunk chunk) {
        int living = 0;
        for (Entity entity : chunk.getEntities()) {
            if (entity instanceof Shulker && !entity.isDead()) {
                living++;
                if (living >= maxShulkersPerChunk) return true;
            }
        }
        return false;
    }

    private boolean hasNearbyShulker(World world, Location spot) {
        if (minimumSpacing == 0) return false;
        int rangeSquared = minimumSpacing * minimumSpacing;
        return !world.getNearbyEntities(spot, minimumSpacing, minimumSpacing, minimumSpacing,
                entity -> entity instanceof Shulker && !entity.isDead()
                        && entity.getLocation().distanceSquared(spot) < rangeSquared).isEmpty();
    }

    private Location findSpot(World world, int x, int z, BoundingBox piece, List<Location> visitors,
                              Set<Location> attempted) {
        int bottom = Math.max((int) piece.getMinY(), world.getMinHeight()) + 1;
        int top = Math.min((int) piece.getMaxY(), world.getMaxHeight() - 2);
        for (int y = bottom; y <= top; y++) {
            Material floor = world.getBlockAt(x, y - 1, z).getType();
            if (floor != Material.PURPUR_BLOCK && floor != Material.PURPUR_PILLAR && floor != Material.END_STONE_BRICKS) continue;
            if (!world.getBlockAt(x, y, z).getType().isAir() || !world.getBlockAt(x, y + 1, z).getType().isAir()) continue;
            Location spot = new Location(world, x + 0.5, y, z + 0.5);
            if (attempted.contains(spot) || !world.getWorldBorder().isInside(spot) || !inRange(spot, visitors)) continue;
            // Match the fully open shell, excluding faces that only touch its floor or walls.
            BoundingBox shell = new BoundingBox(x, y, z, x + 1, y + 2, z + 1).expand(-1.0e-6);
            if (world.hasCollisionsIn(shell) || !world.getNearbyEntities(shell, e -> e instanceof LivingEntity).isEmpty()) continue;
            if (!hasNearbyShulker(world, spot)) return spot;
        }
        return null;
    }

    private static boolean inRange(Location spot, List<Location> visitors) {
        double nearest = Double.POSITIVE_INFINITY;
        for (Location visitor : visitors) nearest = Math.min(nearest, spot.distanceSquared(visitor));
        return nearest >= 16 * 16 && nearest <= 96 * 96;
    }
}
