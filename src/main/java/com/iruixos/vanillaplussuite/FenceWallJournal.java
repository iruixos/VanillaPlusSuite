package com.iruixos.vanillaplussuite;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import org.bukkit.Chunk;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.persistence.PersistentDataType;

/** Only chunks with suite-added faces get a record. Write each dirty chunk once per batch. */
final class FenceWallJournal {
    private final NamespacedKey key;
    private final Map<Cell, Map<Integer, Integer>> loaded = new HashMap<>();
    private final Set<Chunk> dirty = new HashSet<>();

    record Cell(World world, int x, int z) {
        Cell(Chunk c) { this(c.getWorld(), c.getX(), c.getZ()); }
        Cell(Block b) { this(b.getWorld(), b.getX() >> 4, b.getZ() >> 4); }
    }

    FenceWallJournal(NamespacedKey key) {
        this.key = key;
    }

    // Signed absolute Y, four bits each of local Z and X, then the four fence sides.
    private static int position(Block b) {
        return (b.getY() << 8) | ((b.getZ() & 15) << 4) | (b.getX() & 15);
    }

    int get(Block block) {
        var entries = loaded.get(new Cell(block));
        return entries == null ? 0 : entries.getOrDefault(position(block), 0);
    }

    void set(Block block, int flags) {
        Cell cell = new Cell(block);
        if (flags != 0) {
            loaded.computeIfAbsent(cell, k -> new HashMap<>()).put(position(block), flags);
        } else {
            var entries = loaded.get(cell);
            if (entries == null || entries.remove(position(block)) == null) return;
            if (entries.isEmpty()) loaded.remove(cell);
        }
        dirty.add(block.getChunk());
    }

    void flush() {
        for (Chunk chunk : dirty) {
            if (!chunk.isLoaded()) continue;
            var pdc = chunk.getPersistentDataContainer();
            var entries = loaded.get(new Cell(chunk));
            if (entries == null) {
                pdc.remove(key);
            } else {
                int[] packed = new int[entries.size()];
                int i = 0;
                for (var face : entries.entrySet()) packed[i++] = (face.getKey() << 4) | face.getValue();
                pdc.set(key, PersistentDataType.INTEGER_ARRAY, packed);
            }
        }
        dirty.clear();
    }

    void open(Chunk chunk, Consumer<Block> queue) {
        var pdc = chunk.getPersistentDataContainer();
        Cell cell = new Cell(chunk);
        if (pdc.has(key, PersistentDataType.INTEGER_ARRAY)) {
            var entries = new HashMap<Integer, Integer>();
            for (int packed : pdc.get(key, PersistentDataType.INTEGER_ARRAY)) {
                int y = packed >> 12;
                if (y >= cell.world.getMinHeight() && y < cell.world.getMaxHeight() && (packed & 15) != 0) {
                    entries.put(packed >> 4, packed & 15);
                }
            }
            if (!entries.isEmpty()) {
                loaded.put(cell, entries);
                entries.keySet().forEach(pos -> queue.accept(chunk.getBlock(pos & 15, pos >> 8, (pos >> 4) & 15)));
            }
        }
        // A previously loaded neighbour may have postponed a change across this seam.
        if (loaded.isEmpty()) return;
        for (var side : FenceWallShape.SIDES) {
            int dx = side.getModX(), dz = side.getModZ();
            Cell other = new Cell(cell.world, cell.x + dx, cell.z + dz);
            var neighbour = loaded.get(other);
            if (neighbour == null) continue;
            for (int pos : neighbour.keySet()) {
                int x = pos & 15, z = (pos >> 4) & 15;
                if (x - dx < 0 || x - dx > 15 || z - dz < 0 || z - dz > 15) {
                    queue.accept(other.world.getBlockAt((other.x << 4) + x, pos >> 8, (other.z << 4) + z));
                }
            }
        }
    }

    void close(Chunk chunk) {
        loaded.remove(new Cell(chunk));
        dirty.remove(chunk);
    }

    void close(World world) {
        loaded.keySet().removeIf(cell -> cell.world == world);
        dirty.removeIf(chunk -> chunk.getWorld() == world);
    }

    void clear() {
        loaded.clear();
        dirty.clear();
    }
}
