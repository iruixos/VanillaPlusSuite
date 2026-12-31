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
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import static com.iruixos.vanillaplussuite.FenceWallShape.State;

/** Sparse, per-chunk fence changes. Write each dirty chunk once per batch. */
final class FenceWallJournal {
    private static final int DETACHED = 16;
    private final NamespacedKey faces;
    private final NamespacedKey choices;
    private final Map<Cell, Map<Integer, State>> loaded = new HashMap<>();
    private final Set<Chunk> dirty = new HashSet<>();

    record Cell(World world, int x, int z) {
        Cell(Chunk c) { this(c.getWorld(), c.getX(), c.getZ()); }
        Cell(Block b) { this(b.getWorld(), b.getX() >> 4, b.getZ() >> 4); }
    }

    FenceWallJournal(NamespacedKey faces, NamespacedKey choices) {
        this.faces = faces;
        this.choices = choices;
    }

    // Signed absolute Y, four bits each of local Z and X.
    private static int position(Block b) {
        return (b.getY() << 8) | ((b.getZ() & 15) << 4) | (b.getX() & 15);
    }

    boolean isEmpty() { return loaded.isEmpty(); }

    State get(Block block) {
        if (loaded.isEmpty()) return State.DEFAULT;
        var entries = loaded.get(new Cell(block));
        return entries == null ? State.DEFAULT : entries.getOrDefault(position(block), State.DEFAULT);
    }

    void set(Block block, State state) {
        Cell cell = new Cell(block);
        if (!state.equals(State.DEFAULT)) {
            loaded.computeIfAbsent(cell, k -> new HashMap<>()).put(position(block), state);
        } else {
            var entries = loaded.get(cell);
            if (entries == null || entries.remove(position(block)) == null) return;
            if (entries.isEmpty()) loaded.remove(cell);
        }
        dirty.add(block.getChunk());
    }

    void flush() {
        for (Chunk chunk : dirty) {
            if (chunk.isLoaded()) write(chunk);
        }
        dirty.clear();
    }

    // Keep 1.6.4's four-bit ownership format. Detached fences have their own
    // five-bit record (the choice plus any pre-existing faces to restore).
    private void write(Chunk chunk) {
        var pdc = chunk.getPersistentDataContainer();
        var entries = loaded.getOrDefault(new Cell(chunk), Map.of());
        int owned = 0, saved = 0;
        for (var state : entries.values()) {
            if (state.added() != 0) owned++;
            if (state.detached() || state.hidden() != 0) saved++;
        }
        int[] added = new int[owned], detached = new int[saved];
        int i = 0, j = 0;
        for (var entry : entries.entrySet()) {
            int pos = entry.getKey();
            var state = entry.getValue();
            if (state.added() != 0) added[i++] = (pos << 4) | state.added();
            if (state.detached() || state.hidden() != 0) {
                detached[j++] = (pos << 5) | (state.detached() ? DETACHED : 0) | state.hidden();
            }
        }
        store(pdc, faces, added);
        store(pdc, choices, detached);
    }

    private static void store(PersistentDataContainer pdc, NamespacedKey key, int[] packed) {
        if (packed.length != 0) pdc.set(key, PersistentDataType.INTEGER_ARRAY, packed);
        else if (pdc.has(key, PersistentDataType.INTEGER_ARRAY)) pdc.remove(key);
    }

    private static int[] read(PersistentDataContainer pdc, NamespacedKey key) {
        return pdc.has(key, PersistentDataType.INTEGER_ARRAY) ? pdc.get(key, PersistentDataType.INTEGER_ARRAY) : null;
    }

    void open(Chunk chunk, Consumer<Block> queue) {
        var pdc = chunk.getPersistentDataContainer();
        Cell cell = new Cell(chunk);
        int[] added = read(pdc, faces);
        int[] detached = read(pdc, choices);
        if (added != null || detached != null) {
            var entries = new HashMap<Integer, State>();
            if (added != null) for (int packed : added) {
                int y = packed >> 12;
                if (y >= cell.world.getMinHeight() && y < cell.world.getMaxHeight() && (packed & 15) != 0) {
                    entries.put(packed >> 4, new State(packed & 15, 0, false));
                }
            }
            if (detached != null) for (int packed : detached) {
                int y = packed >> 13;
                if (y >= cell.world.getMinHeight() && y < cell.world.getMaxHeight() && (packed & 31) != 0) {
                    int pos = packed >> 5;
                    var old = entries.getOrDefault(pos, State.DEFAULT);
                    entries.put(pos, new State(old.added(), packed & 15, (packed & DETACHED) != 0));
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
        if (dirty.remove(chunk)) write(chunk);
        loaded.remove(new Cell(chunk));
    }

    void close(World world) {
        flush();
        loaded.keySet().removeIf(cell -> cell.world == world);
    }

    void clear() {
        flush();
        loaded.clear();
    }
}
