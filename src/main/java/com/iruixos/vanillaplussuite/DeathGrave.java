package com.iruixos.vanillaplussuite;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.util.BoundingBox;

record DeathGrave(UUID id, UUID owner, String name, long created, long expires, String date, String cause,
        String message, Site site, List<DeathItems.Drop> items, Delivery delivery, boolean released) {
    private static final long DAY = Duration.ofDays(1).toMillis();
    static final long PROTECTION = 3 * DAY;

    record Delivery(UUID player, UUID receipt, List<DeathItems.Drop> remaining) {}
    record Site(UUID world, int x, int y, int z, int boxes) {
        Site {
            if (!fits(x, z, boxes)) throw new IllegalArgumentException("Invalid death chest footprint");
        }
        // All markers, inventories and the public handoff receipt must share one chunk save.
        static boolean fits(int x, int z, int boxes) {
            return boxes >= 1 && boxes <= 14 && (x & 15) >= 1 && (x & 15) + boxes <= 15
                    && (z & 15) >= 1 && (z & 15) <= 14;
        }
        Block chest(World w, int index) {
            return w.getBlockAt(x + index, y, z);
        }
        BoundingBox bounds() {
            return new BoundingBox(x - 1, y - 1, z - 1, x + boxes, y + 1, z + 1);
        }
        boolean loaded(World w) {
            return w != null && w.isChunkLoaded(x >> 4, z >> 4);
        }
        boolean storage(int bx, int by, int bz) {
            return bx >= x && bx < x + boxes && (by == y || by == y - 1) && bz == z;
        }
        boolean sign(int bx, int by, int bz) {
            return by == y && (bx == x - 1 && bz == z || bx == x && bz == z - 1);
        }
    }

    boolean privateAt(long now) {
        return !released && now < expires;
    }
    // The saved deadline, not random ticks or chunk uptime, decides when the grave is public.
    Material copperAt(long now) {
        if (!privateAt(now)) return Material.OXIDIZED_COPPER_CHEST;
        long age = Math.max(created, now) - created;
        if (age >= 2 * DAY) return Material.WEATHERED_COPPER_CHEST;
        if (age >= DAY) return Material.EXPOSED_COPPER_CHEST;
        return Material.COPPER_CHEST;
    }
    DeathGrave change(Site at, List<DeathItems.Drop> loot, Delivery pending, boolean publicChest) {
        return new DeathGrave(id, owner, name, created, expires, date, cause, message, at, loot, pending, publicChest);
    }
}
