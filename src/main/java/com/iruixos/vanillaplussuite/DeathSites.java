package com.iruixos.vanillaplussuite;

import java.util.HashSet;
import java.util.Set;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Chest;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.BoundingBox;

final class DeathSites {
    private static final BlockFace[] SIDES = {BlockFace.NORTH, BlockFace.SOUTH, BlockFace.WEST, BlockFace.EAST};
    private static final BlockFace[] ACCESS = {BlockFace.WEST, BlockFace.NORTH, BlockFace.SOUTH};
    private final VanillaPlusSuite plugin;
    private final Set<String> warned = new HashSet<>();
    DeathSites(VanillaPlusSuite plugin) {
        this.plugin = plugin;
    }

    static boolean copper(Material type) {
        return type == Material.COPPER_CHEST || type == Material.EXPOSED_COPPER_CHEST
                || type == Material.WEATHERED_COPPER_CHEST || type == Material.OXIDIZED_COPPER_CHEST;
    }

    DeathGrave.Site find(Player player, int stacks) {
        Location origin = player.getLocation();
        World w = origin.getWorld();
        int boxes = (stacks + 26) / 27;
        if (boxes < 1 || boxes > 14) return null;
        int low = w.getMinHeight() + 2, high = w.getMaxHeight() - 3;
        int centerY = Math.clamp(origin.getBlockY() + 1, low, high);
        boolean surfaceSearch = w.getEnvironment() != World.Environment.NETHER;
        int candidates = 0;
        // Check nearest columns first. The surface option also handles a death far below the world.
        for (int radius = 0; radius <= 12; radius++) {
            for (int dx = -radius; dx <= radius; dx++)
                for (int dz = -radius; dz <= radius; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) continue;
                    int x = origin.getBlockX() + dx, z = origin.getBlockZ() + dz;
                    if (!DeathGrave.Site.fits(x, z, boxes) || !w.isChunkLoaded(x >> 4, z >> 4))
                        continue;
                    for (int step = 0; step <= 12; step++) {
                        int y = centerY + ((step & 1) == 0 ? -(step / 2) : (step + 1) / 2);
                        if (y < low || y > high) continue;
                        var site = new DeathGrave.Site(w.getUID(), x, y, z, boxes);
                        if (free(w, site) && clearOfEntities(w, site, player)) {
                            if (allowed(w, site)) return site;
                            if (++candidates == 64) return null;
                        }
                    }
                    if (!surfaceSearch) continue;
                    int y = w.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES) + 2;
                    if (y < low || y > high || Math.abs(y - centerY) <= 6)
                        continue;
                    var surface = new DeathGrave.Site(w.getUID(), x, y, z, boxes);
                    if (free(w, surface) && clearOfEntities(w, surface, player)) {
                        if (allowed(w, surface)) return surface;
                        if (++candidates == 64) return null;
                    }
                }
        }
        return null;
    }

    private boolean clearOfEntities(World world, DeathGrave.Site site, Player deceased) {
        return world
                .getNearbyEntities(site.bounds(),
                        e
                        -> !e.getUniqueId().equals(deceased.getUniqueId())
                                && (e instanceof org.bukkit.entity.LivingEntity
                                        || e instanceof org.bukkit.entity.Hanging))
                .isEmpty();
    }

    private boolean free(World w, DeathGrave.Site site) {
        for (int i = 0; i < site.boxes(); i++) {
            Block chest = site.chest(w, i);
            Material floor = chest.getRelative(0, -2, 0).getType();
            if (!floor.isOccluding() || floor == Material.MAGMA_BLOCK || !chest.isEmpty()
                    || !chest.getRelative(BlockFace.DOWN).isEmpty() || !chest.getRelative(BlockFace.UP).isEmpty()
                    || !BuildAccess.allowed(plugin.getServer(), null, chest.getLocation()))
                return false;
            for (BlockFace face : SIDES) {
                Block side = chest.getRelative(face);
                if (side.getBlockData() instanceof Chest) return false;
            }
        }
        Block main = site.chest(w, 0);
        for (BlockFace face : ACCESS) {
            Block side = main.getRelative(face);
            if (!side.isEmpty() || !w.getWorldBorder().isInside(side.getLocation())) return false;
        }
        Block approach = main.getRelative(BlockFace.SOUTH);
        return approach.getRelative(BlockFace.DOWN).isEmpty() && approach.getRelative(BlockFace.UP).isEmpty()
                && approach.getRelative(0, -2, 0).getType().isOccluding();
    }

    private boolean allowed(World world, DeathGrave.Site site) {
        BoundingBox box = site.bounds();
        return !plugin.hasProtectedDeathChests(world, box) && externalAccess(world, site);
    }

    boolean externalAccess(World world, DeathGrave.Site site) {
        BoundingBox box = site.bounds();
        for (String name : new String[] {"MarkAndMantle", "WayBridge", "Nexora", "WorldGuard", "LWC"}) {
            Plugin other = plugin.getServer().getPluginManager().getPlugin(name);
            if (other == null) continue;
            if (!other.isEnabled()) return false;
            try {
                switch (name) {
                    case "WorldGuard" -> {
                        if (!WorldGuardAccess.allowsDeathChest(world, box)) return false;
                    }
                    case "LWC" -> {
                        if (locked(other, world, box)) return false;
                    }
                    default -> {
                        String method = name.equals("Nexora") ? "hasRegisteredGates" : "hasProtectedBlocks";
                        if (!Boolean.FALSE.equals(other.getClass()
                                            .getMethod(method, World.class, BoundingBox.class)
                                            .invoke(other, world, box)))
                            return false;
                    }
                }
            } catch (ReflectiveOperationException | LinkageError | RuntimeException ex) {
                if (warned.add(name))
                    plugin.getLogger().warning("Death chest placement could not check " + name + ": " + ex);
                return false;
            }
        }
        return true;
    }

    private boolean locked(Plugin other, World world, BoundingBox box) throws ReflectiveOperationException {
        Object lwc = other.getClass().getMethod("getLWC").invoke(other);
        Object db = lockDatabase(lwc);
        if (db == null) return true;
        var lookup = db.getClass().getMethod("loadProtection", String.class, int.class, int.class, int.class);
        for (int x = (int) box.getMinX(); x < box.getMaxX(); x++)
            for (int y = (int) box.getMinY(); y < box.getMaxY(); y++)
                for (int z = (int) box.getMinZ(); z < box.getMaxZ(); z++)
                    if (lookup.invoke(db, world.getName(), x, y, z) != null) return true;
        return false;
    }

    static Object lockDatabase(Object lwc) throws ReflectiveOperationException {
        Object db = lwc.getClass().getMethod("getPhysicalDatabase").invoke(lwc);
        return db != null && Boolean.TRUE.equals(db.getClass().getMethod("isConnectionUsable").invoke(db)) ? db : null;
    }

    boolean mayClaim(Player player, DeathGrave.Site site) {
        World world = player.getWorld();
        if (!site.world().equals(world.getUID())) return false;
        var providers = plugin.getServer().getPluginManager();
        var guard = providers.getPlugin("WorldGuard");
        var locks = providers.getPlugin("LWC");
        try {
            if (guard != null && (!guard.isEnabled() || !WorldGuardAccess.allowsDeathClaim(player, site)))
                return false;
            if (locks == null) return true;
            if (!locks.isEnabled()) return false;
            Object api = locks.getClass().getMethod("getLWC").invoke(locks);
            if (lockDatabase(api) == null) return false;
            var lookup = api.getClass().getMethod("findProtection", Location.class);
            for (int i = 0; i < site.boxes(); i++) {
                Block chest = site.chest(world, i);
                Object lock = lookup.invoke(api, chest.getLocation());
                if (lock != null && !Boolean.TRUE.equals(api.getClass()
                        .getMethod("canAccessProtection", Player.class, Block.class).invoke(api, player, chest)))
                    return false;
            }
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            if (warned.add("access")) plugin.getLogger().warning("Death chest access check failed: " + failure);
            return false;
        }
    }
}
