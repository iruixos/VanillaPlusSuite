package com.iruixos.vanillaplussuite;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ItemMergeEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.world.EntitiesUnloadEvent;
import org.bukkit.event.entity.EntityDropItemEvent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

/** Tracks passive animal products only, not dropped inventory items or mob death loot. */
final class PersistentPassiveDrops implements Listener {
    private final JavaPlugin plugin;
    private final NamespacedKey expiryKey;
    private final Map<UUID, Item> tracked = new HashMap<>();
    private BukkitTask timer;
    private BukkitTask bootstrap;

    PersistentPassiveDrops(JavaPlugin plugin) {
        this.plugin = plugin;
        expiryKey = new NamespacedKey(plugin, "passive_drop_expires_at");
    }

    void restart() {
        if (timer != null) timer.cancel();
        tracked.clear();
        boolean enabled = plugin.getConfig().getBoolean("persistent-passive-drops.enabled", true);
        if (enabled && plugin.getConfig().getBoolean("persistent-passive-drops.indefinite", false)) {
            plugin.getLogger().warning("Persistent passive drops: INDEFINITE lifetime is enabled. Accumulated items can cause serious entity lag; consider a finite lifetime.");
        }
        if (bootstrap != null) bootstrap.cancel();
        ArrayDeque<Chunk> pending = new ArrayDeque<>();
        for (World world : Bukkit.getWorlds())
            for (Chunk chunk : world.getLoadedChunks()) if (chunk.isEntitiesLoaded()) pending.add(chunk);
        bootstrap = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (int i = 0; i < 6 && !pending.isEmpty(); i++) {
                Chunk chunk = pending.remove();
                if (!chunk.isLoaded() || !chunk.isEntitiesLoaded()) continue;
                for (Entity entity : chunk.getEntities()) reconcile(entity, enabled);
            }
            if (pending.isEmpty()) { bootstrap.cancel(); bootstrap = null; }
        }, 1, 1);
        if (enabled) timer = Bukkit.getScheduler().runTaskTimer(plugin, this::expireTracked, 20L, 20L);
    }

    void stop() {
        if (timer != null) timer.cancel();
        if (bootstrap != null) bootstrap.cancel();
        bootstrap = null;
        timer = null;
        tracked.clear();
    }

    private boolean enabled() { return plugin.getConfig().getBoolean("persistent-passive-drops.enabled", true); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onAnimalDrop(EntityDropItemEvent event) {
        if (!enabled() || !(event.getEntity() instanceof LivingEntity animal) || animal.getHealth() <= 0) return;
        Item item = event.getItemDrop();
        Material type = item.getItemStack().getType();
        String category = switch (type) {
            case EGG, BLUE_EGG, BROWN_EGG -> animal instanceof Chicken ? "chicken-eggs" : null;
            case ARMADILLO_SCUTE -> animal instanceof Armadillo ? "armadillo-scutes" : null;
            case SLIME_BALL -> animal instanceof Panda ? "panda-slimeballs" : null;
            case FEATHER, PHANTOM_MEMBRANE, RABBIT_FOOT, RABBIT_HIDE, ROTTEN_FLESH, CHICKEN, STRING ->
                    animal instanceof Cat cat && cat.isTamed() ? "cat-morning-gifts" : null;
            default -> null;
        };
        if (category == null || !plugin.getConfig().getBoolean("persistent-passive-drops." + category, true)) return;
        int seconds = Math.max(1, plugin.getConfig().getInt("persistent-passive-drops.lifetime-seconds", 1800));
        long expiry = plugin.getConfig().getBoolean("persistent-passive-drops.indefinite", false)
                ? -1L : System.currentTimeMillis() + seconds * 1000L;
        item.getPersistentDataContainer().set(expiryKey, PersistentDataType.LONG, expiry);
        item.setUnlimitedLifetime(true);
        if (expiry >= 0) tracked.put(item.getUniqueId(), item);
    }

    @EventHandler public void onLoad(EntitiesLoadEvent event) {
        boolean enabled = enabled();
        for (Entity entity : event.getEntities()) reconcile(entity, enabled);
    }

    @EventHandler public void onUnload(EntitiesUnloadEvent event) {
        if (!tracked.isEmpty()) for (Entity entity : event.getEntities()) tracked.remove(entity.getUniqueId());
    }

    private void reconcile(Entity entity, boolean enabled) {
        if (!(entity instanceof Item item)) return;
        PersistentDataContainer data = item.getPersistentDataContainer();
        Long expiry = data.get(expiryKey, PersistentDataType.LONG);
        if (expiry == null) return;
        if (!enabled) {
            data.remove(expiryKey);
            item.setUnlimitedLifetime(false);
        } else if (expiry >= 0 && System.currentTimeMillis() >= expiry) {
            item.remove();
        } else {
            item.setUnlimitedLifetime(true);
            if (expiry >= 0) tracked.put(item.getUniqueId(), item);
        }
    }

    private void expireTracked() {
        long now = System.currentTimeMillis();
        Iterator<Item> iterator = tracked.values().iterator();
        while (iterator.hasNext()) {
            Item item = iterator.next();
            if (!item.isValid()) { iterator.remove(); continue; }
            Long expiry = item.getPersistentDataContainer().get(expiryKey, PersistentDataType.LONG);
            if (expiry == null) { iterator.remove(); continue; }
            if (expiry >= 0 && now >= expiry) {
                item.remove();
                iterator.remove();
            }
        }
    }

    static boolean compatible(Long source, Long target) {
        if (source == null || target == null) return source == target;
        return (source < 0) == (target < 0);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void checkMerge(ItemMergeEvent event) {
        if (!enabled()) return;
        Long source = event.getEntity().getPersistentDataContainer().get(expiryKey, PersistentDataType.LONG);
        Long target = event.getTarget().getPersistentDataContainer().get(expiryKey, PersistentDataType.LONG);
        if (!compatible(source, target)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void mergeExpiry(ItemMergeEvent event) {
        if (!enabled()) return;
        Long source = event.getEntity().getPersistentDataContainer().get(expiryKey, PersistentDataType.LONG);
        Long target = event.getTarget().getPersistentDataContainer().get(expiryKey, PersistentDataType.LONG);
        if (source != null && target != null && source >= 0 && target >= 0) {
            event.getTarget().getPersistentDataContainer().set(expiryKey, PersistentDataType.LONG, Math.min(source, target));
        }
    }
}
