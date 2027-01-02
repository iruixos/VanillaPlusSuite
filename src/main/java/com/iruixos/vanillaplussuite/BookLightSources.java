package com.iruixos.vanillaplussuite;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Lectern;
import org.bukkit.block.Shelf;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntitySpawnEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.LinkedHashSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Discover existing sources over bounded chunk batches. Nearby players share the same index. */
final class BookLightSources implements Listener {
    private static final long REFRESH_NANOS = TimeUnit.SECONDS.toNanos(30);
    private static final String PREFIX = "welcome-book.dropped-book.dynamic-light.";
    private record Key(UUID world, int x, int z) {
        static Key at(Location location) {
            return new Key(location.getWorld().getUID(), location.getBlockX() >> 4, location.getBlockZ() >> 4);
        }
    }
    private record Contents(long checked, List<Location> blocks) { }
    private final VanillaPlusSuite plugin;
    private final WelcomeBook book;
    private final Map<Key, Contents> cached = new HashMap<>();
    private final LinkedHashSet<Key> queue = new LinkedHashSet<>();
    private final Set<UUID> entities = new HashSet<>();
    private final Set<Key> changed = new HashSet<>();
    private boolean enabled;
    private boolean held, dropped, frames, displays, shelves, lecterns;
    private int inspected, chunksPerUpdate;
    BookLightSources(VanillaPlusSuite plugin, WelcomeBook book) { this.plugin = plugin; this.book = book; }

    void configure(boolean enabled) {
        this.enabled = enabled;
        chunksPerUpdate = Math.clamp(plugin.getConfig().getInt(PREFIX+"chunk-scan-budget",3),1,16);
        cached.clear(); queue.clear(); entities.clear(); changed.clear();
        inspected = 0;
        held = option("held"); dropped = option("dropped"); frames = option("item-frames");
        displays = option("item-displays"); shelves = option("shelves"); lecterns = option("lecterns");
    }
    private boolean option(String option) { return plugin.getConfig().getBoolean(PREFIX + option,true); }
    String status() { return "indexed chunks " + cached.size() + ", queued " + queue.size() + ", last scan " + inspected; }

    void collect(int radius, Consumer<Location> add) {
        Map<Key,List<Location>> viewers = new LinkedHashMap<>();
        inspected = 0;
        for (Player player : Bukkit.getOnlinePlayers()) {
            Location loc = player.getLocation();
            if (held && (book.isOfficial(player.getInventory().getItemInMainHand())
                    || book.isOfficial(player.getInventory().getItemInOffHand()))
                    && AfkDetection.publiclyVisible(player)) add.accept(loc.clone().add(0, 0.1, 0));
            if (!(shelves || lecterns || dropped || frames || displays)) continue;
            int x = loc.getBlockX(), z = loc.getBlockZ();
            for (int cx = (x-radius)>>4; cx <= (x+radius)>>4; cx++)
                for (int cz = (z-radius)>>4; cz <= (z+radius)>>4; cz++)
                    if (loc.getWorld().isChunkLoaded(cx, cz))
                        viewers.computeIfAbsent(new Key(loc.getWorld().getUID(),cx,cz),k->new ArrayList<>()).add(loc);
        }
        cached.keySet().retainAll(viewers.keySet());
        // A teleport can invalidate the entire pending scan before its next batch.
        queue.retainAll(viewers.keySet());
        long now = System.nanoTime();
        for (Key key : viewers.keySet()) {
            Contents entry = cached.get(key);
            if (entry == null || changed.contains(key) || now-entry.checked >= REFRESH_NANOS) queue.add(key);
        }
        changed.clear();
        while (!queue.isEmpty() && inspected < chunksPerUpdate) {
            Key key = queue.removeFirst();
            World w = Bukkit.getWorld(key.world());
            if (w == null || !w.isChunkLoaded(key.x(),key.z())) continue;
            Chunk c = w.getChunkAt(key.x(),key.z());
            List<Location> blocks = new ArrayList<>();
            if (lecterns || shelves) {
                for (var state : c.getTileEntities(b -> isHolder(b.getType()), false)) {
                    boolean official = state instanceof Lectern l && lecterns && book.isOfficial(l.getInventory().getItem(0));
                    if (state instanceof Shelf shelf && shelves) for (ItemStack stack : shelf.getInventory().getContents()) {
                        if (book.isOfficial(stack)) { official = true; break; }
                    }
                    if (official) blocks.add(state.getLocation().add(0.5,1,0.5));
                }
            }
            if ((frames || displays || dropped) && c.isEntitiesLoaded()) for (Entity e : c.getEntities()) track(e);
            cached.put(key,new Contents(now,blocks));
            inspected++;
        }
        double squared = radius*(double)radius;
        for (var entry : cached.entrySet()) for (Location loc : entry.getValue().blocks)
            if (visible(loc,viewers,squared)) add.accept(loc);
        for (Iterator<UUID> it = entities.iterator(); it.hasNext();) {
            Entity e = Bukkit.getEntity(it.next());
            if (e == null || !e.isValid() || !matches(e)) { it.remove(); continue; }
            Location loc = e.getLocation();
            if (!viewers.containsKey(Key.at(loc))) { it.remove(); continue; }
            if (visible(loc,viewers,squared)) add.accept(loc);
        }
    }

    private boolean visible(Location loc, Map<Key,List<Location>> viewers, double squared) {
        List<Location> near = viewers.get(Key.at(loc));
        if (near != null) for (Location player : near) if (player.distanceSquared(loc) <= squared) return true;
        return false;
    }
    private boolean matches(Entity e) {
        return dropped && e instanceof Item item && book.isOfficial(item.getItemStack())
                || frames && e instanceof ItemFrame frame && book.isOfficial(frame.getItem())
                || displays && e instanceof ItemDisplay display && book.isOfficial(display.getItemStack());
    }
    private boolean isHolder(Material m) { return lecterns && m==Material.LECTERN || shelves && Tag.WOODEN_SHELVES.isTagged(m); }
    private void track(Entity e) { if (enabled && matches(e)) entities.add(e.getUniqueId()); }
    private void change(Block b) { if (enabled && b!=null && isHolder(b.getType())) changed.add(Key.at(b.getLocation())); }
    private void change(Inventory inventory) {
        if (!enabled || !(shelves || lecterns) || !(inventory.getHolder(false) instanceof org.bukkit.block.BlockState state)) return;
        if (isHolder(state.getType())) changed.add(Key.at(state.getLocation()));
    }
    @EventHandler public void entitiesLoaded(EntitiesLoadEvent e) {
        if (enabled) for (Entity entity : e.getEntities()) track(entity);
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void spawn(EntitySpawnEvent e) { track(e.getEntity()); }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void hang(HangingPlaceEvent e) { track(e.getEntity()); }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void frame(PlayerInteractEntityEvent e) {
        if (enabled && frames && e.getRightClicked() instanceof ItemFrame f) changed.add(Key.at(f.getLocation()));
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void use(PlayerInteractEvent e) { change(e.getClickedBlock()); }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void place(BlockPlaceEvent e) { change(e.getBlock()); }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void remove(BlockBreakEvent e) { change(e.getBlock()); }
    @EventHandler public void inventory(InventoryCloseEvent e) { change(e.getInventory()); }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void move(InventoryMoveItemEvent e) {
        change(e.getSource()); change(e.getDestination());
    }
    @EventHandler public void unload(ChunkUnloadEvent e) {
        if (!enabled) return;
        Chunk c = e.getChunk();
        Key key = new Key(c.getWorld().getUID(), c.getX(), c.getZ());
        cached.remove(key);
        queue.remove(key);
        changed.remove(key);
    }
}
