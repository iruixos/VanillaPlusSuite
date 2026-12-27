package com.iruixos.vanillaplussuite;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.CauldronLevelChangeEvent;
import org.bukkit.event.Cancellable;
import java.util.*;
import org.bukkit.Location;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.GameMode;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerAttemptPickupItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.UseRemainder;
import org.bukkit.scheduler.BukkitTask;

/**
 * Applies per-item max_stack_size metadata to selected foods, cake, filled buckets, boats, and minecarts.
 *
 * Normal consumables and fluid buckets retain vanilla remainder handling.
 * Powder snow buckets need a narrowly scoped workaround for Minecraft's
 * overstacked solid-bucket replacement logic (MC-279773).
 */
final class StackableConsumables implements Listener {
    private final VanillaPlusSuite plugin;
    private BukkitTask task;
    private final EnumMap<Material, Integer> sizes = new EnumMap<>(Material.class);
    private final Map<Object, DirtyInventory> dirty = new LinkedHashMap<>();
    private final Map<UUID, List<SnowUse>> snowUses = new HashMap<>();

    private static final class DirtyInventory {
        final Inventory inventory;
        final BitSet slots = new BitSet();
        boolean all;
        DirtyInventory(Inventory inventory) { this.inventory = inventory; }
    }
    private static final class SnowUse {
        final Block clicked;
        final Block adjacent;
        final EquipmentSlot hand;
        Cancellable confirmation;
        SnowUse(Block clicked, Block adjacent, EquipmentSlot hand) {
            this.clicked = clicked; this.adjacent = adjacent; this.hand = hand;
        }
    }

    StackableConsumables(VanillaPlusSuite plugin) {
        this.plugin = plugin;
    }

    void restart() {
        stop();
        if (!plugin.getConfig().getBoolean("stackable-consumables.enabled", true)) return;
        // Resolve material families and per-family options once, outside the inventory and hopper listeners.
        for (Material type : Material.values()) {
            int size = configuredSize(type);
            if (size > 0) sizes.put(type, size);
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            queue(player.getInventory(), -1);
            queue(player.getOpenInventory().getTopInventory(), -1);
        }
    }

    void stop() {
        sizes.clear();
        dirty.clear();
        snowUses.clear();
        if (task != null) {
            task.cancel();
            task = null;
        }
    }

    private boolean enabled() {
        return !sizes.isEmpty();
    }

    int stackSize(Material type) {
        return sizes.getOrDefault(type, 0);
    }

    private int configuredSize(Material type) {
        String base = "stackable-consumables.";
        // Check all vanilla boat/raft wood variants (including chest versions),
        // and all vanilla minecart variants without hardcoding future species.
        String name = type.name();
        if (name.endsWith("_BOAT") || name.endsWith("_RAFT"))
            return plugin.getConfig().getBoolean(base + "boats", true) ? boatSize() : 0;
        if (type == Material.MINECART || name.endsWith("_MINECART"))
            return plugin.getConfig().getBoolean(base + "minecarts", true) ? minecartSize() : 0;
        switch (type) {
            case MUSHROOM_STEW:
                return plugin.getConfig().getBoolean(base + "mushroom-stew", true) ? foodSize() : 0;
            case RABBIT_STEW:
                return plugin.getConfig().getBoolean(base + "rabbit-stew", true) ? foodSize() : 0;
            case BEETROOT_SOUP:
                return plugin.getConfig().getBoolean(base + "beetroot-soup", true) ? foodSize() : 0;
            case SUSPICIOUS_STEW:
                return plugin.getConfig().getBoolean(base + "suspicious-stew", true) ? foodSize() : 0;
            case CAKE:
                return plugin.getConfig().getBoolean(base + "cake", true) ? cakeSize() : 0;
            case MILK_BUCKET:
                return plugin.getConfig().getBoolean(base + "milk-buckets", true) ? bucketSize() : 0;
            case POWDER_SNOW_BUCKET:
                return plugin.getConfig().getBoolean(base + "powder-snow-buckets", true) ? bucketSize() : 0;
            case WATER_BUCKET:
                return plugin.getConfig().getBoolean(base + "water-buckets", true) ? bucketSize() : 0;
            case LAVA_BUCKET:
                return plugin.getConfig().getBoolean(base + "lava-buckets", true) ? bucketSize() : 0;
            default:
                return 0;
        }
    }

    private int foodSize() {
        return Math.max(1, Math.min(99, plugin.getConfig().getInt("stackable-consumables.stew-stack-size", 16)));
    }

    private int cakeSize() {
        return Math.max(1, Math.min(99, plugin.getConfig().getInt("stackable-consumables.cake-stack-size", 16)));
    }

    private int bucketSize() {
        return Math.max(1, Math.min(99, plugin.getConfig().getInt("stackable-consumables.bucket-stack-size", 16)));
    }

    private int boatSize() {
        return Math.max(1, Math.min(99, plugin.getConfig().getInt("stackable-consumables.boat-stack-size", 16)));
    }

    private int minecartSize() {
        return Math.max(1, Math.min(99, plugin.getConfig().getInt("stackable-consumables.minecart-stack-size", 16)));
    }

    private boolean soup(Material type) {
        return type == Material.MUSHROOM_STEW || type == Material.RABBIT_STEW
                || type == Material.BEETROOT_SOUP || type == Material.SUSPICIOUS_STEW;
    }

    ItemStack prepare(ItemStack original) {
        if (original == null) return null;
        Material type = original.getType();
        int size = stackSize(type);
        // Custom items with durability cannot also be stackable. Leave their data to the owner.
        if (size <= 0 || original.isEmpty() || original.hasData(DataComponentTypes.MAX_DAMAGE)) return original;
        Material container = soup(type) ? Material.BOWL : type == Material.MILK_BUCKET ? Material.BUCKET : null;
        boolean addContainer = container != null && !original.hasData(DataComponentTypes.USE_REMAINDER);
        boolean removeLegacyBucket = false;
        if (type == Material.POWDER_SNOW_BUCKET && original.isDataOverridden(DataComponentTypes.USE_REMAINDER)) {
            // 1.4.7 assigned one plain bucket. A named or otherwise customized remainder belongs to another plugin.
            var remainder = original.getData(DataComponentTypes.USE_REMAINDER);
            removeLegacyBucket = remainder != null && ItemStack.of(Material.BUCKET).equals(remainder.transformInto());
        }
        boolean resize = original.getMaxStackSize() != size;
        if (!resize && !addContainer && !removeLegacyBucket) return original;
        ItemStack updated = original.clone();
        if (resize) updated.setData(DataComponentTypes.MAX_STACK_SIZE, size);
        if (addContainer) updated.setData(DataComponentTypes.USE_REMAINDER, UseRemainder.useRemainder(ItemStack.of(container)));
        if (removeLegacyBucket) updated.resetData(DataComponentTypes.USE_REMAINDER);
        return updated;
    }

    private void queue(Inventory inventory, int slot) {
        if (!enabled() || inventory == null) return;
        var holder = inventory.getHolder(false);
        Object key;
        if (inventory instanceof org.bukkit.inventory.PlayerInventory && holder instanceof Player player)
            key = player.getUniqueId();
        else if (holder instanceof org.bukkit.entity.minecart.StorageMinecart cart) key = cart.getUniqueId();
        else if (holder instanceof org.bukkit.inventory.BlockInventoryHolder || holder instanceof org.bukkit.block.DoubleChest) {
            Location location = inventory.getLocation();
            if (location == null) return;
            key = location;
        } else return; // Plugin menus and recipe/result windows own their contents.
        DirtyInventory work = dirty.computeIfAbsent(key, unused -> new DirtyInventory(inventory));
        if (slot < 0) work.all = true;
        else if (slot < inventory.getSize()) work.slots.set(slot);
        if (task == null) task = Bukkit.getScheduler().runTask(plugin, this::flush);
    }

    private void flush() {
        task = null;
        int budget = 24;
        while (enabled() && budget-- > 0 && !dirty.isEmpty()) {
            var first = dirty.entrySet().iterator().next();
            var key = first.getKey();
            var work = first.getValue();
            dirty.remove(key);
            if (key instanceof Location loc && (!loc.isWorldLoaded()
                    || !loc.getWorld().isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4))) continue;
            if (work.inventory.getHolder(false) instanceof Player player && !player.isOnline()) continue;
            if (work.all) work.slots.set(0, work.inventory.getSize());
            for (int slot = work.slots.nextSetBit(0); slot >= 0; slot = work.slots.nextSetBit(slot + 1)) {
                ItemStack old = work.inventory.getItem(slot);
                ItemStack updated = prepare(old);
                if (old != updated) work.inventory.setItem(slot, updated);
            }
        }
        if (!enabled()) dirty.clear();
        if (!dirty.isEmpty() && task == null) task = Bukkit.getScheduler().runTask(plugin, this::flush);
    }

    private void nextTick(Player player) { queue(player.getInventory(), -1); }

    @EventHandler
    public void onSlotChanged(io.papermc.paper.event.player.PlayerInventorySlotChangeEvent event) {
        if (stackSize(event.getNewItemStack().getType()) <= 0) return;
        var view = event.getPlayer().getOpenInventory();
        int raw = event.getRawSlot();
        if (raw >= 0 && raw < view.countSlots()) queue(view.getInventory(raw), event.getSlot());
    }

    @EventHandler public void onJoin(PlayerJoinEvent event) { nextTick(event.getPlayer()); }

    @EventHandler(ignoreCancelled = true) public void onOpen(InventoryOpenEvent event) {
        queue(event.getInventory(), -1);
    }

    @EventHandler(ignoreCancelled = true) public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        // Transfers and hotbar swaps can affect several destination slots.
        if (event.isShiftClick() || event.getClick().isKeyboardClick()
                || event.getAction() == org.bukkit.event.inventory.InventoryAction.COLLECT_TO_CURSOR) {
            nextTick(player);
            queue(event.getView().getTopInventory(), -1);
        } else queue(event.getClickedInventory(), event.getSlot());
    }

    @EventHandler(ignoreCancelled = true) public void onDrag(InventoryDragEvent event) {
        for (int raw : event.getRawSlots()) queue(event.getView().getInventory(raw), event.getView().convertSlot(raw));
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCraft(PrepareItemCraftEvent event) {
        ItemStack result = event.getInventory().getResult();
        ItemStack changed = prepare(result);
        if (result != changed) event.getInventory().setResult(changed);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onSpawn(ItemSpawnEvent event) {
        Item item = event.getEntity();
        ItemStack old = item.getItemStack();
        ItemStack updated = prepare(old);
        if (old != updated) item.setItemStack(updated);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPickup(PlayerAttemptPickupItemEvent event) {
        Item item = event.getItem();
        ItemStack old = item.getItemStack();
        ItemStack updated = prepare(old);
        if (old != updated) item.setItemStack(updated);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHopper(InventoryMoveItemEvent event) {
        if (stackSize(event.getItem().getType()) <= 0) return;
        // Never change event.setItem(): Bukkit keeps the original item in the
        // source inventory if an event changes its item, causing duplication.
        // Normalize both inventories after the vanilla transfer completes.
        queue(event.getSource(), -1);
        queue(event.getDestination(), -1);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onUse(PlayerInteractEvent event) {
        EquipmentSlot slot = event.getHand();
        if (slot == null) return;
        Player player = event.getPlayer();
        ItemStack held = slot == EquipmentSlot.HAND
                ? player.getInventory().getItemInMainHand()
                : player.getInventory().getItemInOffHand();
        ItemStack updated = prepare(held);
        if (updated != held) {
            if (slot == EquipmentSlot.HAND) player.getInventory().setItemInMainHand(updated);
            else player.getInventory().setItemInOffHand(updated);
        }

        // Powder snow is a placeable solid, unlike water/lava. Its placement
        // is not reliably repaired using PlayerBucketEmptyEvent. Snapshot the
        // stack BEFORE vanilla handles the click, then confirm a real block
        // transition on the following tick before restoring any items.
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || updated == null
                || updated.getType() != Material.POWDER_SNOW_BUCKET || updated.getAmount() <= 1
                || player.getGameMode() == GameMode.CREATIVE
                || stackSize(Material.POWDER_SNOW_BUCKET) <= 1
                || event.useItemInHand() == org.bukkit.event.Event.Result.DENY) return;
        Block clicked = event.getClickedBlock();
        if (clicked == null) return;
        Block adjacent = clicked.getRelative(event.getBlockFace());
        if (!loaded(adjacent)) return;
        Material clickedBefore = clicked.getType();
        Material adjacentBefore = adjacent.getType();
        final int originalSlot = player.getInventory().getHeldItemSlot();
        final ItemStack remainder = updated.clone();
        remainder.setAmount(updated.getAmount() - 1);
        final java.util.UUID playerId = player.getUniqueId();

        SnowUse use = new SnowUse(clicked, adjacent, slot);
        snowUses.computeIfAbsent(playerId, ignored -> new ArrayList<>()).add(use);
        Bukkit.getScheduler().runTask(plugin, () -> {
            List<SnowUse> pending = snowUses.get(playerId);
            if (pending == null || !pending.remove(use)) return;
            if (pending.isEmpty()) snowUses.remove(playerId);
            if (use.confirmation == null || use.confirmation.isCancelled()
                    || use.confirmation instanceof BlockPlaceEvent placement && !placement.canBuild()) return;
            Player live = Bukkit.getPlayer(playerId);
            if (live == null || !live.isOnline() || !enabled() || !live.getWorld().equals(clicked.getWorld())
                    || !loaded(clicked) || !loaded(adjacent)) return;
            // Only repair a COMPLETED placement. This also prevents adding
            // filled buckets after a protection plugin cancels the action.
            boolean placed = (clickedBefore != Material.POWDER_SNOW
                    && clicked.getType() == Material.POWDER_SNOW)
                    || (adjacentBefore != Material.POWDER_SNOW
                    && adjacent.getType() == Material.POWDER_SNOW)
                    || (clickedBefore == Material.CAULDRON
                    && clicked.getType() == Material.POWDER_SNOW_CAULDRON);
            if (!placed) return;
            ItemStack actual = slot == EquipmentSlot.HAND
                    ? live.getInventory().getItem(originalSlot)
                    : live.getInventory().getItemInOffHand();
            // When vanilla has replaced the entire overstacked solid bucket
            // with ONE empty bucket, relocate that one real bucket to the
            // inventory and restore only the filled buckets that were lost.
            if (actual == null || actual.getType() != Material.BUCKET || actual.getAmount() != 1
                    || actual.hasItemMeta()) return;
            if (slot == EquipmentSlot.HAND) live.getInventory().setItem(originalSlot, remainder);
            else live.getInventory().setItemInOffHand(remainder);
            for (ItemStack overflow : live.getInventory()
                    .addItem(new ItemStack(Material.BUCKET)).values()) {
                live.getWorld().dropItemNaturally(live.getLocation(), overflow);
            }
            live.updateInventory();
        });
    }

    private static boolean loaded(Block block) {
        return block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4);
    }

    private void confirmSnow(Player player, Block target, EquipmentSlot hand, Cancellable event) {
        List<SnowUse> pending = snowUses.get(player.getUniqueId());
        if (pending == null) return;
        for (int i = pending.size() - 1; i >= 0; i--) {
            SnowUse use = pending.get(i);
            if ((hand == null || use.hand == hand) && (target.equals(use.clicked) || target.equals(use.adjacent))) {
                use.confirmation = event;
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void snowPlaced(BlockPlaceEvent event) {
        if (event.canBuild() && event.getBlockPlaced().getType() == Material.POWDER_SNOW)
            confirmSnow(event.getPlayer(), event.getBlockPlaced(), event.getHand(), event);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void snowCauldron(CauldronLevelChangeEvent event) {
        if (event.getEntity() instanceof Player player && event.getNewState().getType() == Material.POWDER_SNOW_CAULDRON)
            confirmSnow(player, event.getBlock(), null, event);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEat(PlayerItemConsumeEvent event) {
        nextTick(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEmpty(PlayerBucketEmptyEvent event) {
        if (event.getBucket() == Material.POWDER_SNOW_BUCKET) confirmSnow(event.getPlayer(), event.getBlock(), event.getHand(), event);
        nextTick(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFill(PlayerBucketFillEvent event) {
        nextTick(event.getPlayer());
    }
}
