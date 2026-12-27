package com.iruixos.vanillaplussuite;

import java.util.random.RandomGenerator;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.block.data.Ageable;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

/** One immutable set of options per reload. Visual hints never need to load terrain. */
record HarvestIndicators(int radius, int samples, double chance) {
    static HarvestIndicators read(ConfigurationSection config) {
        return new HarvestIndicators(
                Math.clamp(config.getInt("harvest-indicators.radius", 8), 1, 16),
                Math.clamp(config.getInt("harvest-indicators.max-blocks-per-player", 300), 1, 1000),
                Math.clamp(config.getDouble("harvest-indicators.particle-chance", 0.1), 0, 1));
    }

    void show(Player viewer, RandomGenerator random) {
        if (chance <= 0) return;
        var center = viewer.getLocation();
        var world = viewer.getWorld();
        int x0 = center.getBlockX(), y0 = center.getBlockY(), z0 = center.getBlockZ();
        int bottom = world.getMinHeight(), top = world.getMaxHeight();
        int width = 2 * radius + 1;
        for (int i = 0; i < samples; i++) {
            // The independent particle roll can reject a sample before any world access.
            if (chance < 1 && random.nextDouble() >= chance) continue;
            int x = x0 + random.nextInt(width) - radius;
            int y = y0 + random.nextInt(7) - 3;
            int z = z0 + random.nextInt(width) - radius;
            if (y < bottom || y >= top || !world.isChunkLoaded(x >> 4, z >> 4)) continue;
            var block = world.getBlockAt(x, y, z);
            if (crop(block.getType()) && block.getBlockData() instanceof Ageable age
                    && age.getAge() == age.getMaximumAge()) {
                viewer.spawnParticle(Particle.HAPPY_VILLAGER, x + .5, y + .8, z + .5, 1, .15, .1, .15, 0);
            }
        }
    }

    private static boolean crop(Material type) {
        return switch (type) {
            case WHEAT, CARROTS, POTATOES, BEETROOTS, NETHER_WART -> true;
            default -> false;
        };
    }
}
