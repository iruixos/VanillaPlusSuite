package com.iruixos.vanillaplussuite;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Light;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.IOException;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static com.iruixos.vanillaplussuite.BookLightJournal.Cell;

/** Every world access is on the server thread. The writer only sees immutable coordinate snapshots. */
final class WelcomeBookLight implements Listener {
    private static final String CONFIG = "welcome-book.dropped-book.dynamic-light.";
    private final VanillaPlusSuite plugin;
    private final WelcomeBook book;
    private final BookLightJournal journal;
    private final BookLightSources sources;
    private final NamespacedKey markers;
    private final ExecutorService writer = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r,"VanillaPlusSuite-book-light-journal"); t.setDaemon(true); return t;
    });
    private final Map<Cell,Integer> tracked = new HashMap<>();
    private final Set<Cell> owned = new HashSet<>();
    private final Map<ChunkRef, Set<Cell>> recovery = new HashMap<>();
    private Map<Cell,Integer> durable = Map.of(), writing = Map.of();
    private Set<Cell> desiredNow = Set.of();
    private volatile boolean stopping;
    private CompletableFuture<Void> outstanding;
    private record ChunkRef(java.util.UUID world, int x, int z) {
        static ChunkRef of(Chunk chunk) {
            return new ChunkRef(chunk.getWorld().getUID(), chunk.getX(), chunk.getZ());
        }
        static ChunkRef of(Cell cell) {
            return new ChunkRef(cell.world(), cell.x() >> 4, cell.z() >> 4);
        }
    }
    private final ArrayDeque<ChunkRef> startupSweep = new ArrayDeque<>();
    private boolean healthy, enabled, portalWarning;
    private int level, limit, radius;
    private long saves;
    private BukkitTask task;
    private Plugin portalPlugin;
    private Method portalInterior;
    private Plugin guildPlugin;
    private Method guildProtection;
    private boolean guildWarning;

    WelcomeBookLight(VanillaPlusSuite plugin, WelcomeBook book) {
        this.plugin = plugin; this.book = book;
        journal = new BookLightJournal(plugin.getDataFolder().toPath().resolve("welcomebook/dynamic-light-recovery.yml"));
        markers = new NamespacedKey(plugin,"book_light_ownership");
        sources = new BookLightSources(plugin,book);
    }

    void start() {
        Bukkit.getPluginManager().registerEvents(this,plugin);
        Bukkit.getPluginManager().registerEvents(sources,plugin);
        reload();
    }

    void reload() {
        desiredNow=Set.of();
        if (task != null) task.cancel();
        level = Math.clamp(plugin.getConfig().getInt(CONFIG+"level",14),1,15);
        limit = Math.clamp(plugin.getConfig().getInt(CONFIG+"max-sources",64),1,256);
        radius = Math.clamp(plugin.getConfig().getInt(CONFIG+"search-radius",24),8,48);
        if (!healthy) {
            try {
                durable = journal.read();
                tracked.clear(); tracked.putAll(durable);
                recovery.clear(); durable.keySet().forEach(this::defer); owned.clear(); healthy = true;
            } catch (IOException error) { failed(error); return; }
        }
        // An unloaded chunk can still own a light. Its chunk marker travels with the block save.
        for (Cell pos : List.copyOf(tracked.keySet())) retire(pos);
        enabled = book.active() && plugin.getConfig().getBoolean(CONFIG+"enabled",false);
        sources.configure(enabled);
        startupSweep.clear();
        for (World world : Bukkit.getWorlds()) for (Chunk chunk : world.getLoadedChunks())
            startupSweep.add(ChunkRef.of(chunk));
        long interval = Math.clamp(plugin.getConfig().getLong(CONFIG+"update-interval-ticks",4),2,40);
        task = Bukkit.getScheduler().runTaskTimer(plugin,this::tick,1,interval);
    }

    void stop() {
        stopping=true; desiredNow=Set.of();
        if (task != null) task.cancel();
        sources.configure(false);
        if (healthy) {
            finishWrite(true);
            if (healthy) {
                for (Cell cell : List.copyOf(tracked.keySet())) retire(cell);
                submit(); finishWrite(true);
            }
        }
        writer.shutdown();
    }

    String status() { return (healthy ? (enabled ? "enabled" : "disabled") : "suspended (journal error)")
            + ", active " + owned.size() + ", pending recovery " + recovery.values().stream().mapToInt(Set::size).sum()
            + ", committed writes " + saves + ", " + sources.status(); }

    private void tick() {
        finishWrite(false);
        if (!healthy) return;
        for (int i=0; i<8 && !startupSweep.isEmpty(); i++) {
            ChunkRef ref=startupSweep.remove(); World w=Bukkit.getWorld(ref.world());
            if (w!=null && w.isChunkLoaded(ref.x(),ref.z())) recoverChunk(w.getChunkAt(ref.x(),ref.z()));
        }
        if (!enabled && desiredNow.isEmpty()) {
            submit();
            return;
        }
        Set<Cell> desired = new LinkedHashSet<>();
        if (enabled) sources.collect(radius,loc -> {
            if (desired.size() >= limit) return;
            Cell base = at(loc);
            if (available(base)) desired.add(base);
            else {
                Cell above = new Cell(base.world(),base.x(),base.y()+1,base.z());
                if (available(above)) desired.add(above);
            }
        });
        // Deferred recovery belongs to chunk load. Only the previous bounded set of active or
        // pending sources can need retiring on a normal tick.
        for (Cell cell : desiredNow)
            if (!pending(cell) && (!desired.contains(cell) || !Integer.valueOf(level).equals(tracked.get(cell))))
                retire(cell);
        for (Cell cell : desired) if (!pending(cell)) tracked.putIfAbsent(cell,level);
        desiredNow=desired;
        applyReady();
        submit();
    }

    private void applyReady() {
        if (!healthy || !enabled || stopping) return;
        for (Cell cell : desiredNow) {
            if (pending(cell) || !Integer.valueOf(level).equals(tracked.get(cell))) continue;
            if (owned.contains(cell) || !Integer.valueOf(level).equals(durable.get(cell))
                    || (outstanding!=null && !Integer.valueOf(level).equals(writing.get(cell)))) continue;
            Block b = block(cell);
            if (b == null || b.getType()!=Material.AIR || excluded(b) || !plugin.allowsBookLight(b)) continue;
            Light data = (Light)Bukkit.createBlockData(Material.LIGHT);
            data.setLevel(level);
            mark(b,level);
            b.setBlockData(data,false);
            owned.add(cell);
        }
    }

    private boolean available(Cell cell) {
        if (pending(cell)) return false;
        Block b = block(cell);
        if (b == null || excluded(b)) return false;
        if (owned.contains(cell)) return matches(b,level);
        return b.getType() == Material.AIR;
    }

    private boolean excluded(Block b) {
        if (inPortal(b)) return true;
        Plugin current = Bukkit.getPluginManager().getPlugin("MarkAndMantle");
        if (current != guildPlugin) {
            guildPlugin = current;
            guildWarning = false;
            guildProtection = null;
            if (current != null) try {
                guildProtection = current.getClass().getMethod("hasProtectedBlocks", World.class, org.bukkit.util.BoundingBox.class);
            } catch (ReflectiveOperationException | RuntimeException ignored) { }
        }
        if (current == null) return false;
        if (current.isEnabled() && guildProtection != null) try {
            return !Boolean.FALSE.equals(guildProtection.invoke(current, b.getWorld(), org.bukkit.util.BoundingBox.of(b)));
        } catch (ReflectiveOperationException | RuntimeException ignored) { }
        if (!guildWarning) {
            guildWarning = true;
            plugin.getLogger().warning("Book lights paused while the installed Mark & Mantle protection API is unavailable.");
        }
        return true;
    }

    private boolean inPortal(Block b) {
        Plugin current = Bukkit.getPluginManager().getPlugin("Nexora");
        if (current != portalPlugin) {
            portalPlugin = current; portalInterior = null; portalWarning = false;
            if (current != null) try { portalInterior = current.getClass().getMethod("isGateInterior",Block.class); }
            catch (NoSuchMethodException ignored) { }
        }
        if (current == null) return false;
        if (current.isEnabled() && portalInterior != null) {
            try { return !Boolean.FALSE.equals(portalInterior.invoke(current,b)); }
            catch (ReflectiveOperationException | RuntimeException ignored) { }
        }
        if (!portalWarning) {
            portalWarning = true;
            plugin.getLogger().warning("Book lights paused while the installed Nexora gate-interior API is unavailable.");
        }
        return true;
    }

    private static Cell at(Location l) { return new Cell(l.getWorld().getUID(),l.getBlockX(),l.getBlockY(),l.getBlockZ()); }
    private static Block block(Cell p) {
        World w = Bukkit.getWorld(p.world());
        if (w == null || p.y()<w.getMinHeight() || p.y()>=w.getMaxHeight() || !w.isChunkLoaded(p.x()>>4,p.z()>>4)) return null;
        return w.getBlockAt(p.x(),p.y(),p.z());
    }
    private NamespacedKey cellKey(Block b) {
        return new NamespacedKey(plugin,"b_"+(b.getX()&15)+"_"+b.getY()+"_"+(b.getZ()&15));
    }
    private PersistentDataContainer metadata(Chunk chunk) {
        return chunk.getPersistentDataContainer().get(markers,PersistentDataType.TAG_CONTAINER);
    }
    private void mark(Block b, int value) {
        PersistentDataContainer chunk = b.getChunk().getPersistentDataContainer();
        PersistentDataContainer cells = chunk.get(markers,PersistentDataType.TAG_CONTAINER);
        if (cells==null) {
            if (value==0) return;
            cells = chunk.getAdapterContext().newPersistentDataContainer();
        }
        if (value==0) cells.remove(cellKey(b)); else cells.set(cellKey(b),PersistentDataType.INTEGER,value);
        if (cells.isEmpty()) chunk.remove(markers); else chunk.set(markers,PersistentDataType.TAG_CONTAINER,cells);
    }
    private static boolean matches(Block b, int level) {
        return b.getType()==Material.LIGHT && b.getBlockData() instanceof Light light && !light.isWaterlogged() && light.getLevel()==level;
    }
    private void defer(Cell cell) {
        recovery.computeIfAbsent(ChunkRef.of(cell), ignored -> new HashSet<>()).add(cell);
    }
    private boolean pending(Cell cell) {
        return !recovery.isEmpty() && recovery.getOrDefault(ChunkRef.of(cell), Set.of()).contains(cell);
    }
    private void resolved(Cell cell) {
        if (recovery.isEmpty()) return;
        var key = ChunkRef.of(cell);
        var cells = recovery.get(key);
        if (cells != null && cells.remove(cell) && cells.isEmpty()) recovery.remove(key);
    }
    private void retire(Cell cell) {
        Integer expected = tracked.get(cell);
        if (expected == null) return;
        Block b = block(cell);
        if (b == null) {
            if (owned.remove(cell) || pending(cell)) defer(cell);
            else tracked.remove(cell); // pending intent whose block was never written
            return;
        }
        PersistentDataContainer cells = metadata(b.getChunk());
        Integer marked = cells==null ? null : cells.get(cellKey(b),PersistentDataType.INTEGER);
        // Legacy journals recorded positions only. Limit cleanup to the operator's configured light level.
        boolean legacy = expected==BookLightJournal.LEGACY_LEVEL;
        if ((legacy || expected.equals(marked)) && matches(b,legacy ? level : expected)) b.setType(Material.AIR,false);
        if (marked!=null) mark(b,0);
        tracked.remove(cell); owned.remove(cell); resolved(cell);
    }
    private void relinquish(Block b) {
        Cell cell=at(b.getLocation());
        if (!healthy || !tracked.containsKey(cell)) return;
        mark(b,0); tracked.remove(cell); owned.remove(cell); resolved(cell);
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void place(BlockPlaceEvent e) { relinquish(e.getBlockPlaced()); }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void breakBlock(BlockBreakEvent e) { relinquish(e.getBlock()); }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void interact(PlayerInteractEvent e) {
        // A player holding a LIGHT item can change the level by right-clicking.
        if (e.getClickedBlock()!=null && e.getClickedBlock().getType()==Material.LIGHT && e.getItem()!=null
                && e.getItem().getType()==Material.LIGHT && e.getAction().isRightClick()) relinquish(e.getClickedBlock());
    }
    @EventHandler public void unload(ChunkUnloadEvent e) {
        Chunk c=e.getChunk();
        for (Cell cell : List.copyOf(owned)) if (inside(cell,c)) { owned.remove(cell); defer(cell); }
    }
    private static boolean inside(Cell p,Chunk c) {
        return p.world().equals(c.getWorld().getUID()) && (p.x()>>4)==c.getX() && (p.z()>>4)==c.getZ();
    }
    @EventHandler public void load(ChunkLoadEvent e) { if (healthy) recoverChunk(e.getChunk()); }
    private void recoverChunk(Chunk chunk) {
        // The marker and LIGHT are saved in the same chunk. This also recovers a stale chunk snapshot
        // written before a previous cleanup, even if the file journal has since retired the record.
        PersistentDataContainer cells=metadata(chunk);
        if (cells!=null) for (NamespacedKey key : cells.getKeys()) {
            String[] parts=key.getKey().split("_");
            if (parts.length!=4 || !parts[0].equals("b")) continue;
            try {
                int x=Integer.parseInt(parts[1]), y=Integer.parseInt(parts[2]), z=Integer.parseInt(parts[3]);
                Integer saved=cells.get(key,PersistentDataType.INTEGER);
                if (x<0 || x>15 || z<0 || z>15 || y<chunk.getWorld().getMinHeight() || y>=chunk.getWorld().getMaxHeight()
                        || saved==null || saved<1 || saved>15) continue;
                Cell cell=new Cell(chunk.getWorld().getUID(),(chunk.getX()<<4)+x,y,(chunk.getZ()<<4)+z);
                if (!owned.contains(cell)) { tracked.put(cell,saved); defer(cell); }
            } catch (NumberFormatException ignored) { }
        }
        var pending = recovery.get(ChunkRef.of(chunk));
        if (pending != null) for (Cell cell : List.copyOf(pending)) retire(cell);
    }
    private void submit() {
        if (!healthy || outstanding!=null || tracked.equals(durable)) return;
        Map<Cell,Integer> snapshot=Map.copyOf(tracked);
        writing=snapshot;
        outstanding=CompletableFuture.runAsync(()->{
            try { journal.write(snapshot); }
            catch(IOException e) { throw new CompletionException(e); }
        },writer);
        CompletableFuture<Void> submitted=outstanding;
        submitted.whenComplete((ignored,error) -> {
            if (stopping) return;
            try {
                Bukkit.getScheduler().runTask(plugin,() -> {
                    if (outstanding!=submitted || stopping) return;
                    finishWrite(false);
                    applyReady();
                });
            } catch (org.bukkit.plugin.IllegalPluginAccessException disabled) {
                // stop() also drains and observes the future during plugin disable.
            }
        });
    }
    private void finishWrite(boolean wait) {
        if (outstanding==null || (!wait && !outstanding.isDone())) return;
        try { outstanding.join(); durable=writing; saves++; }
        catch (CompletionException e) { failed(e.getCause()); }
        finally { outstanding=null; writing=Map.of(); }
    }
    private void failed(Throwable error) {
        healthy=false; enabled=false; sources.configure(false);
        if (task!=null) task.cancel();
        plugin.getLogger().severe("Welcome Book lights suspended. Preserve dynamic-light-recovery.yml and its .last-good backup: "+error.getMessage());
    }
}
