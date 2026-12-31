package com.iruixos.vanillaplussuite;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Chunk;
import org.bukkit.ChunkSnapshot;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Fence;
import org.bukkit.block.data.type.Wall;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPhysicsEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.event.world.WorldUnloadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.scheduler.BukkitTask;

import static com.iruixos.vanillaplussuite.FenceWallShape.SIDES;
import static com.iruixos.vanillaplussuite.FenceWallShape.State;

/** Recheck live neighbours after vanilla has finished the block update. */
final class FenceWallConnections implements Listener {
    private static final long BUDGET_NANOS = 1_500_000L;
    private final VanillaPlusSuite plugin;
    private final FenceWallJournal journal;
    private final FenceRails rails = new FenceRails();
    private final Changes changes = new Changes();
    private final Set<Material> fences = EnumSet.noneOf(Material.class);
    private final Set<Material> walls = EnumSet.noneOf(Material.class);
    private final LinkedHashSet<Block> pending = new LinkedHashSet<>();
    private final LinkedHashSet<Chunk> waiting = new LinkedHashSet<>();
    private Scan scan;
    private BukkitTask worker;
    private boolean enabled;

    FenceWallConnections(VanillaPlusSuite plugin) {
        this.plugin = plugin;
        // Use the actual block data interfaces. Datapacks can redefine material tags.
        for (var type : Registry.BLOCK) {
            if (Fence.class.isAssignableFrom(type.getBlockDataClass())) fences.add(type.createBlockData().getMaterial());
            if (Wall.class.isAssignableFrom(type.getBlockDataClass())) walls.add(type.createBlockData().getMaterial());
        }
        journal = new FenceWallJournal(new NamespacedKey(plugin, "fence_wall_faces"),
                new NamespacedKey(plugin, "fence_wall_detached"));
    }

    void refresh() {
        journal.flush();
        boolean next = plugin.getConfig().getBoolean("fence-wall-connections.enabled", false);
        if (enabled != next) {
            stop();
            enabled = next;
            if (enabled) plugin.getServer().getPluginManager().registerEvents(changes, plugin);
        } else if (enabled) {
            // Recheck edits made without physics, keeping unchanged displays in place.
            rails.revisit(pending::add);
        }
        for (var world : plugin.getServer().getWorlds()) {
            for (Chunk chunk : world.getLoadedChunks()) open(chunk);
        }
    }

    void stop() {
        if (enabled) HandlerList.unregisterAll(changes);
        changes.pairedHands.clear();
        enabled = false;
        if (worker != null) worker.cancel();
        worker = null;
        pending.clear();
        waiting.clear();
        scan = null;
        rails.clear();
        journal.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void load(ChunkLoadEvent event) { open(event.getChunk()); }

    private void open(Chunk chunk) {
        journal.open(chunk, pending::add);
        if (enabled) waiting.add(chunk);
        if (!waiting.isEmpty() || !pending.isEmpty()) schedule();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void unload(ChunkUnloadEvent event) {
        Chunk chunk = event.getChunk();
        waiting.remove(chunk);
        if (scan != null && scan.chunk.equals(chunk)) scan = null;
        rails.close(chunk);
        journal.close(chunk);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void unload(WorldUnloadEvent event) {
        World world = event.getWorld();
        pending.removeIf(block -> block.getWorld() == world);
        waiting.removeIf(chunk -> chunk.getWorld() == world);
        if (scan != null && scan.chunk.getWorld() == world) scan = null;
        rails.close(world);
        journal.close(world);
    }

    private void schedule() {
        if (worker == null) worker = plugin.getServer().getScheduler().runTask(plugin, this::drain);
    }

    private void drain() {
        long start = System.nanoTime();
        try {
            do {
                if (!pending.isEmpty()) {
                    Block root = pending.removeFirst();
                    update(root);
                    if (enabled) for (var side : SIDES) update(root.getRelative(side));
                } else if (scan != null) {
                    if (!scan.nextSection()) scan = null;
                } else if (!waiting.isEmpty()) {
                    Chunk chunk = waiting.removeFirst();
                    if (chunk.isLoaded()) scan = new Scan(chunk);
                } else break;
            } while (System.nanoTime() - start < BUDGET_NANOS);
        } finally {
            journal.flush();
            worker = null;
            if (!pending.isEmpty() || !waiting.isEmpty() || scan != null) schedule();
        }
    }

    private static boolean loaded(Block block) {
        return block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4);
    }

    private void update(Block block) {
        if (!loaded(block)) return;
        State old = journal.get(block);
        Material type = block.getType();
        if (!fences.contains(type)) {
            if (!old.equals(State.DEFAULT)) journal.set(block, State.DEFAULT);
            if (enabled && walls.contains(type) && block.getBlockData() instanceof Wall wall) {
                updateRails(block, wall);
            } else rails.remove(block);
            return;
        }

        rails.remove(block);
        if (!enabled && !old.hasChanges()) return;
        int mixed = 0, empty = 0, unavailable = 0;
        for (int i = 0; i < SIDES.size(); i++) {
            int bit = 1 << i;
            Block neighbour = block.getRelative(SIDES.get(i));
            if (!loaded(neighbour)) {
                unavailable |= bit;
                continue;
            }
            Material adjacent = neighbour.getType();
            if (walls.contains(adjacent)) mixed |= bit;
            else if (adjacent.isAir() || adjacent == Material.WATER || adjacent == Material.LAVA) empty |= bit;
        }
        if (mixed == 0 && !old.hasChanges()) return;
        if (!(block.getBlockData() instanceof Fence fence)) return;
        var result = FenceWallShape.apply(fence, old, mixed, empty, unavailable, enabled);
        if (result.changed()) block.setBlockData(fence, false);
        if (!old.equals(result.state())) journal.set(block, result.state());
    }

    private void updateRails(Block block, Wall wall) {
        var neighbours = new EnumMap<BlockFace, Material>(BlockFace.class);
        for (var side : SIDES) {
            Block adjacent = block.getRelative(side);
            if (wall.getHeight(side) != Wall.Height.NONE || !loaded(adjacent)) continue;
            Material type = adjacent.getType();
            if (fences.contains(type) && !journal.get(adjacent).detached()) neighbours.put(side, type);
        }
        rails.update(block, wall, neighbours);
    }

    /** A single detached, unlit snapshot at a time. Skip air sections and revisit candidates live. */
    private final class Scan {
        private final Chunk chunk;
        private final ChunkSnapshot snapshot;
        private final int bottom;
        private int y;

        Scan(Chunk chunk) {
            this.chunk = chunk;
            snapshot = chunk.getChunkSnapshot(false, false, false, false);
            bottom = y = chunk.getWorld().getMinHeight();
        }

        boolean nextSection() {
            if (!chunk.isLoaded()) return false;
            int top = chunk.getWorld().getMaxHeight();
            while (y < top && snapshot.isSectionEmpty((y - bottom) >> 4)) y += 16;
            int end = Math.min(y + 16, top);
            for (; y < end; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        Material type = snapshot.getBlockType(x, y, z);
                        boolean edge = x == 0 || z == 0 || x == 15 || z == 15;
                        // Either half can load last at a seam. Inside a chunk one end is enough.
                        if (fences.contains(type) ? edge || nearWall(x, z) : edge && walls.contains(type)) {
                            pending.add(chunk.getBlock(x, y, z));
                        }
                    }
                }
            }
            return y < top;
        }

        private boolean nearWall(int x, int z) {
            return walls.contains(snapshot.getBlockType(x - 1, y, z)) || walls.contains(snapshot.getBlockType(x + 1, y, z))
                    || walls.contains(snapshot.getBlockType(x, y, z - 1)) || walls.contains(snapshot.getBlockType(x, y, z + 1));
        }
    }

    private boolean relevant(Material type) { return fences.contains(type) || walls.contains(type); }

    private void queue(Block block) {
        // A player's edit takes priority over the existing-build scan.
        pending.addFirst(block);
        schedule();
    }

    static boolean toggleGesture(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND
                || event.useInteractedBlock() == Event.Result.DENY || event.useItemInHand() == Event.Result.DENY
                || event.hasItem()) return false;
        var player = event.getPlayer();
        var mode = player.getGameMode();
        return player.isSneaking() && (mode == GameMode.SURVIVAL || mode == GameMode.CREATIVE)
                && player.getInventory().getItemInMainHand().isEmpty();
    }

    private boolean besideWall(Block fence) {
        for (var side : SIDES) {
            Block other = fence.getRelative(side);
            if (loaded(other) && walls.contains(other.getType())) return true;
        }
        return false;
    }

    /** No interaction or physics listener and no block scan when the module is off. */
    private final class Changes implements Listener {
        private final Map<UUID, Block> pairedHands = new HashMap<>();

        @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
        public void interact(PlayerInteractEvent event) {
            if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
            Block block = event.getClickedBlock();
            var player = event.getPlayer();
            // A vanilla client can send a second use for the same click. Consume
            // only its companion, so a torch or block in the other hand stays put.
            if (!pairedHands.isEmpty()) {
                Block first = pairedHands.remove(player.getUniqueId());
                if (first != null && event.getHand() == EquipmentSlot.OFF_HAND && first.equals(block)) {
                    event.setCancelled(true);
                    return;
                }
            }
            if (!toggleGesture(event)) return;
            if (block == null || !fences.contains(block.getType()) || !besideWall(block)
                    || !plugin.allowsBlockEdit(player, block)) return;
            event.setCancelled(true);
            if (!player.getInventory().getItemInOffHand().isEmpty()) {
                UUID id = player.getUniqueId();
                pairedHands.put(id, block);
                plugin.getServer().getScheduler().runTaskLater(plugin, () -> pairedHands.remove(id, block), 2);
            }
            journal.set(block, journal.get(block).toggle());
            queue(block);
        }

        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        public void physics(BlockPhysicsEvent event) {
            if (relevant(event.getChangedType())) queue(event.getBlock());
        }
    }

    // A choice belongs to this fence, even if a wall is removed or the feature
    // is temporarily off. A new fence in the same space starts with no choice.
    private void replaced(Block block) {
        if (!enabled && journal.isEmpty()) return;
        Material type = block.getType();
        if (!relevant(type)) return;
        if (fences.contains(type) && !journal.get(block).equals(State.DEFAULT)) {
            journal.set(block, State.DEFAULT);
            schedule();
        }
        if (enabled) queue(block);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void place(BlockPlaceEvent event) {
        if ((!enabled && journal.isEmpty()) || !event.canBuild()) return;
        Block block = event.getBlockPlaced();
        if (block.getType() != event.getBlockReplacedState().getType()) replaced(block);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void destroy(BlockBreakEvent event) { replaced(event.getBlock()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void burn(BlockBurnEvent event) { replaced(event.getBlock()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void explode(BlockExplodeEvent event) { event.blockList().forEach(this::replaced); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void explode(EntityExplodeEvent event) { event.blockList().forEach(this::replaced); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void change(EntityChangeBlockEvent event) {
        if (!enabled && journal.isEmpty()) return;
        if (event.getTo() != event.getBlock().getType()) replaced(event.getBlock());
        if (enabled && relevant(event.getTo())) queue(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void extend(BlockPistonExtendEvent event) { move(event.getBlocks(), event.getDirection()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void retract(BlockPistonRetractEvent event) { move(event.getBlocks(), event.getDirection()); }

    private void move(List<Block> blocks, BlockFace direction) {
        if (!enabled && journal.isEmpty()) return;
        for (var block : blocks) {
            if (relevant(block.getType())) {
                replaced(block);
                if (enabled) queue(block.getRelative(direction));
            }
        }
    }
}
