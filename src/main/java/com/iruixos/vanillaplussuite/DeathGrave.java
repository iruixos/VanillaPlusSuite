package com.iruixos.vanillaplussuite;

import java.util.List;
import java.util.UUID;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.util.BoundingBox;

record DeathGrave(UUID id, UUID owner, String name, long created, long expires, String date, String cause,
        String message, Site site, List<DeathItems.Drop> items, Delivery delivery, boolean released) {
    record Delivery(UUID player, UUID receipt, List<DeathItems.Drop> remaining) {}
    record Site(UUID world, int x, int y, int z, int boxes) {
        Site {
            if (boxes < 1 || boxes > 14) throw new IllegalArgumentException("Invalid death chest footprint");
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
    DeathGrave change(Site at, List<DeathItems.Drop> loot, Delivery pending, boolean publicChest) {
        return new DeathGrave(id, owner, name, created, expires, date, cause, message, at, loot, pending, publicChest);
    }
}
