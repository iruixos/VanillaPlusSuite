package com.iruixos.vanillaplussuite;

import org.bukkit.Bukkit;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Item;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareGrindstoneEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.io.BukkitObjectInputStream;
import java.io.ObjectInputFilter;
import java.io.InvalidObjectException;

import java.io.ByteArrayInputStream;
import java.util.Set;
import java.util.ArrayDeque;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Clean-room dropped-item workstation feature. No other plugin's implementation is used.
 * The complete original Elytra and chestplate are encoded in item PDC so separation
 * restores enchantments, trims, damage, names, and other supported Bukkit metadata.
 */
public final class ArmoredElytras implements Listener {
    private final JavaPlugin plugin;
    private final NamespacedKey originalElytraKey;
    private final NamespacedKey chestplateKey;
    private final NamespacedKey armorAttributeKey;
    private final NamespacedKey toughnessAttributeKey;
    private final NamespacedKey knockbackAttributeKey;
    private record Drop(UUID player, long time) {}
    private record Station(UUID player, Block support) {}
    private final Map<UUID, Drop> recentDrops = new HashMap<>();
    private BukkitTask task;

    public ArmoredElytras(JavaPlugin plugin) {
        this.plugin = plugin;
        originalElytraKey = new NamespacedKey(plugin, "armored_elytra_original");
        chestplateKey = new NamespacedKey(plugin, "armored_elytra_chestplate");
        armorAttributeKey = new NamespacedKey(plugin, "armored_elytra_armor");
        toughnessAttributeKey = new NamespacedKey(plugin, "armored_elytra_toughness");
        knockbackAttributeKey = new NamespacedKey(plugin, "armored_elytra_knockback");
    }

    public void restart() {
        stop();
        if (!enabled()) return;
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::processDrops, 10L, 10L);
    }

    public void stop() {
        if (task != null) { task.cancel(); task = null; }
        recentDrops.clear();
    }

    private boolean enabled() { return plugin.getConfig().getBoolean("armored-elytras.enabled", true); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        Item drop = event.getItemDrop();
        Material type = drop.getItemStack().getType();
        if (enabled() && (type == Material.ELYTRA || isChestplate(type)))
            recentDrops.put(drop.getUniqueId(), new Drop(event.getPlayer().getUniqueId(), System.currentTimeMillis()));
    }

    private void processDrops() {
        if (recentDrops.isEmpty()) return;
        long now = System.currentTimeMillis();
        boolean anvil = plugin.getConfig().getBoolean("armored-elytras.anvil-combining", true);
        boolean grindstone = plugin.getConfig().getBoolean("armored-elytras.grindstone-separation", true);
        var waiting = new HashMap<Station, ArrayDeque<Item>>();
        // A spawn handler can drop or remove another item synchronously. Iterate a snapshot.
        for (var entry : List.copyOf(recentDrops.entrySet())) {
            UUID id = entry.getKey();
            Drop drop = entry.getValue();
            if (now - drop.time() > 60_000L || !(Bukkit.getEntity(id) instanceof Item item) || !item.isValid()) {
                recentDrops.remove(id);
                continue;
            }
            if (!item.isOnGround() || !recentDrops.containsKey(id)) continue;
            ItemStack stack = item.getItemStack();
            if (stack.getAmount() != 1 || (item.getOwner() != null && !item.getOwner().equals(drop.player()))) continue;
            Block support = item.getLocation().getBlock().getRelative(0, -1, 0);
            Material type = support.getType();
            if (type == Material.GRINDSTONE && grindstone) {
                split(item);
            } else if (anvil && isAnvil(type) && (stack.getType() == Material.ELYTRA || isChestplate(stack.getType()))
                    && !isCombined(stack)) {
                var queue = waiting.computeIfAbsent(new Station(drop.player(), support), k -> new ArrayDeque<>());
                if (!queue.isEmpty() && validPair(queue.getFirst().getItemStack(), stack))
                    combine(queue.removeFirst(), item);
                else
                    queue.addLast(item);
            }
        }
    }

    private static boolean isAnvil(Material type) {
        return type == Material.ANVIL || type == Material.CHIPPED_ANVIL || type == Material.DAMAGED_ANVIL;
    }

    private void combine(Item first, Item second) {
        if (!first.isValid() || !second.isValid() || !first.getLocation().getBlock().equals(second.getLocation().getBlock()))
            return;
        var left = first.getItemStack().clone();
        var right = second.getItemStack().clone();
        if (!validPair(left, right)) return;
        recentDrops.remove(first.getUniqueId());
        recentDrops.remove(second.getUniqueId());
        try {
            exchange(List.of(first, second), List.of(left, right), makeFromPair(left, right));
        } catch (IOException | RuntimeException ex) {
            plugin.getLogger().warning("Could not combine Elytra and chestplate: " + ex.getMessage());
        }
    }

    // ItemSpawnEvent can veto or replace any output. Keep the originals until the whole operation succeeds.
    static void exchange(List<Item> inputs, List<ItemStack> originals, ItemStack... outputs) {
        if (inputs.isEmpty() || inputs.size() != originals.size() || outputs.length == 0)
            throw new IllegalArgumentException("Missing workstation inputs or outputs");
        Location at = inputs.getFirst().getLocation().add(0, .15, 0);
        var spawned = new ArrayList<Item>(outputs.length);
        boolean complete = false;
        try {
            for (var output : outputs) {
                var drop = at.getWorld().dropItem(at, output.clone());
                spawned.add(drop);
                if (!drop.isValid()) return;
                drop.setPickupDelay(20);
            }
            for (int i = 0; i < outputs.length; i++)
                if (!matches(spawned.get(i), outputs[i])) return;
            for (int i = 0; i < inputs.size(); i++)
                if (!matches(inputs.get(i), originals.get(i))) return;
            inputs.forEach(Item::remove);
            complete = true;
        } finally {
            if (!complete) {
                for (var item : spawned) if (item.isValid()) item.remove();
            }
        }
    }

    private static boolean matches(Item item, ItemStack expected) {
        return item.isValid() && item.getItemStack().equals(expected);
    }

    private ItemStack createCombined(ItemStack elytra, ItemStack chest) throws IOException {
        ItemStack result = elytra.clone();
        ItemMeta meta = result.getItemMeta();
        meta.getPersistentDataContainer().set(originalElytraKey, PersistentDataType.STRING, encode(elytra));
        meta.getPersistentDataContainer().set(chestplateKey, PersistentDataType.STRING, encode(chest));
        // Use chest-slot attributes. The Elytra keeps its normal flight mechanics.
        meta.addAttributeModifier(Attribute.ARMOR, new AttributeModifier(armorAttributeKey,
                armorValue(chest.getType()), AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.CHEST));
        double toughness = toughnessValue(chest.getType());
        if (toughness > 0) meta.addAttributeModifier(Attribute.ARMOR_TOUGHNESS,
                new AttributeModifier(toughnessAttributeKey, toughness,
                        AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.CHEST));
        if (chest.getType() == Material.NETHERITE_CHESTPLATE) meta.addAttributeModifier(
                Attribute.KNOCKBACK_RESISTANCE, new AttributeModifier(knockbackAttributeKey, 0.1,
                        AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.CHEST));
        // Armor enchantments need to be present on the worn Elytra to take effect.
        // The originals stored above are returned verbatim when separating.
        if (chest.hasItemMeta()) {
            chest.getEnchantments().forEach((enchantment, level) -> {
                int current = meta.getEnchantLevel(enchantment);
                if (level > current) meta.addEnchant(enchantment, level, true);
            });
        }
        List<Component> originalLore = meta.lore();
        List<Component> lore = originalLore == null ? new ArrayList<>() : new ArrayList<>(originalLore);
        lore.add(Component.text("Armored Elytra (" + friendlyName(chest.getType()) + ")", NamedTextColor.GOLD));
        lore.add(Component.text("Drop onto a grindstone to separate", NamedTextColor.GRAY));
        meta.lore(lore);
        result.setItemMeta(meta);
        return result;
    }

    private void split(Item entity) {
        if (!entity.isValid() || !isCombinedSafe(entity.getItemStack())) return;
        recentDrops.remove(entity.getUniqueId());
        ItemStack stack = entity.getItemStack().clone();
        try {
            exchange(List.of(entity), List.of(stack), recoverOriginals(stack));
        } catch (Exception ex) {
            plugin.getLogger().warning("Could not separate an Armored Elytra; item left unchanged: " + ex.getMessage());
        }
    }

    // The GUI and dropped-item methods share createCombined() and the same stored originals.
    // GUI results are produced in Prepare events, but *taken* in a cancelled click transaction,
    // to ensure all inputs are consumed exactly once and the grindstone never strips enchantments.
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPrepareAnvil(PrepareAnvilEvent event) {
        if (!enabled() || !plugin.getConfig().getBoolean("armored-elytras.anvil-gui-combining", true)) return;
        Inventory top = event.getInventory();
        ItemStack left = top.getItem(0);
        ItemStack right = top.getItem(1);
        if (!validPair(left, right)) return;
        try {
            ItemStack result = makeFromPair(left, right);
            // A non-negative cost is needed for the server to allow a custom anvil result.
            // No XP is charged: drop-based combining is also free.
            event.getView().setRepairCost(0);
            event.setResult(result);
        } catch (IOException ex) {
            event.setResult(null);
            plugin.getLogger().warning("Unable to prepare Armored Elytra: " + ex.getMessage());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPrepareGrindstone(PrepareGrindstoneEvent event) {
        if (!enabled() || !plugin.getConfig().getBoolean("armored-elytras.grindstone-gui-separation", true)) return;
        Inventory top = event.getInventory();
        ItemStack first = top.getItem(0);
        ItemStack second = top.getItem(1);
        // The second input must be empty, otherwise ordinary grinding can operate normally.
        if (!isCombinedSafe(first) || !empty(second)) return;
        try {
            ItemStack[] originals = recoverOriginals(first);
            event.setResult(originals[0]);
        } catch (Exception ex) {
            event.setResult(null);
            plugin.getLogger().warning("Unable to preview Elytra separation: " + ex.getMessage());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onWorkstationResultClick(InventoryClickEvent event) {
        if (!enabled() || !(event.getWhoClicked() instanceof Player player)
                || event.getRawSlot() != 2) return;
        Inventory top = event.getView().getTopInventory();
        boolean anvil = top.getType() == InventoryType.ANVIL;
        boolean grindstone = top.getType() == InventoryType.GRINDSTONE;
        if (!anvil && !grindstone) return;

        ItemStack a = top.getItem(0);
        ItemStack b = top.getItem(1);
        boolean combine = anvil && plugin.getConfig().getBoolean("armored-elytras.anvil-gui-combining", true)
                && validPair(a, b);
        boolean separate = grindstone && plugin.getConfig().getBoolean("armored-elytras.grindstone-gui-separation", true)
                && isCombinedSafe(a) && empty(b);
        if (!combine && !separate) return;

        // Own the custom result click completely; vanilla transactions would otherwise
        // consume inputs or disenchant the Elytra before the chestplate can be recovered.
        event.setCancelled(true);
        ClickType click = event.getClick();
        boolean shift = click == ClickType.SHIFT_LEFT || click == ClickType.SHIFT_RIGHT;
        if (!shift && click != ClickType.LEFT && click != ClickType.RIGHT) return;
        if (!shift && !empty(event.getCursor())) return;

        try {
            ItemStack result;
            ItemStack chest = null;
            if (combine) {
                result = makeFromPair(a, b);
            } else {
                ItemStack[] originals = recoverOriginals(a);
                result = originals[0];
                chest = originals[1];
            }
            // Never issue an item if another plugin or the server changed the preview.
            ItemStack preview = top.getItem(2);
            if (!result.equals(preview)) return;
            deliverResult(player, top, a.clone(), combine ? b.clone() : null, result, chest, shift);
        } catch (Exception ex) {
            plugin.getLogger().warning("Armored Elytra GUI transaction cancelled: " + ex.getMessage());
        }
    }

    private static boolean empty(ItemStack item) {
        return item == null || item.getType().isAir() || item.getAmount() < 1;
    }

    private boolean isCombinedSafe(ItemStack item) {
        return !empty(item) && isCombined(item) && item.getAmount() == 1;
    }

    private boolean validPair(ItemStack first, ItemStack second) {
        if (empty(first) || empty(second) || first.getAmount() != 1 || second.getAmount() != 1) return false;
        boolean orderA = first.getType() == Material.ELYTRA && isChestplate(second.getType());
        boolean orderB = second.getType() == Material.ELYTRA && isChestplate(first.getType());
        return (orderA || orderB) && !isCombinedSafe(first) && !isCombinedSafe(second);
    }

    private ItemStack makeFromPair(ItemStack first, ItemStack second) throws IOException {
        ItemStack elytra = first.getType() == Material.ELYTRA ? first : second;
        ItemStack chest = first.getType() == Material.ELYTRA ? second : first;
        return createCombined(elytra.clone(), chest.clone());
    }

    private ItemStack[] recoverOriginals(ItemStack combined) throws IOException, ClassNotFoundException {
        ItemMeta meta = combined.getItemMeta();
        ItemStack elytra = decode(meta.getPersistentDataContainer().get(originalElytraKey, PersistentDataType.STRING));
        ItemStack chest = decode(meta.getPersistentDataContainer().get(chestplateKey, PersistentDataType.STRING));
        if (elytra.getType() != Material.ELYTRA || !isChestplate(chest.getType())
                || elytra.getAmount() != 1 || chest.getAmount() != 1) {
            throw new IOException("Invalid original items in Armored Elytra");
        }
        if (meta instanceof org.bukkit.inventory.meta.Damageable currentDamage
                && elytra.getItemMeta() instanceof org.bukkit.inventory.meta.Damageable originalDamage) {
            originalDamage.setDamage(currentDamage.getDamage());
            elytra.setItemMeta(originalDamage);
        }
        return new ItemStack[] {elytra, chest};
    }

    private static int nextEmpty(PlayerInventory inventory, int after) {
        for (int slot = after + 1; slot < 36; slot++) if (empty(inventory.getItem(slot))) return slot;
        return -1;
    }

    private static void deliverResult(Player player, Inventory top, ItemStack first, ItemStack second,
            ItemStack result, ItemStack chest, boolean shift) {
        PlayerInventory inventory = player.getInventory();
        int slot = shift ? nextEmpty(inventory, -1) : -1;
        if (shift && slot < 0) return;
        int armorSlot = chest == null ? -1 : nextEmpty(inventory, slot);
        Item overflow = null;
        boolean complete = false;
        try {
            if (chest != null && armorSlot < 0) {
                overflow = player.getWorld().dropItemNaturally(player.getLocation(), chest.clone());
                // A spawn listener can also change or close the inventory while handling the drop.
                if (!matches(overflow, chest) || !top.equals(player.getOpenInventory().getTopInventory())
                        || !first.equals(top.getItem(0)) || !empty(top.getItem(1)) || !result.equals(top.getItem(2))
                        || !empty(shift ? inventory.getItem(slot) : player.getItemOnCursor())) return;
                overflow.setPickupDelay(20);
            }
            try {
                top.setItem(0, null);
                if (second != null) top.setItem(1, null);
                top.setItem(2, null);
                if (shift) inventory.setItem(slot, result);
                else player.setItemOnCursor(result);
                if (armorSlot >= 0) inventory.setItem(armorSlot, chest);
                complete = true;
            } catch (RuntimeException failure) {
                if (shift) inventory.setItem(slot, null);
                else player.setItemOnCursor(null);
                if (armorSlot >= 0) inventory.setItem(armorSlot, null);
                top.setItem(0, first);
                if (second != null) top.setItem(1, second);
                top.setItem(2, result);
                throw failure;
            }
        } finally {
            if (!complete && overflow != null && overflow.isValid()) overflow.remove();
        }
        player.updateInventory();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDroppedItemBurn(EntityDamageEvent event) {
        if (!enabled() || !plugin.getConfig().getBoolean("armored-elytras.netherite-fire-salvage", true)
                || !(event.getEntity() instanceof Item item)) return;
        if (event.getCause() != EntityDamageEvent.DamageCause.FIRE
                && event.getCause() != EntityDamageEvent.DamageCause.FIRE_TICK
                && event.getCause() != EntityDamageEvent.DamageCause.LAVA) return;
        ItemStack combined = item.getItemStack();
        if (!isCombinedSafe(combined) || (int) (item.getHealth() - event.getFinalDamage()) > 0) return;
        try {
            ItemStack chest = recoverOriginals(combined)[1];
            if (chest.getType() != Material.NETHERITE_CHESTPLATE) return;
            event.setCancelled(true);
            recentDrops.remove(item.getUniqueId());
            // Preserve pickup ownership and avoid a second, cancellable spawn.
            item.setItemStack(chest);
            item.setPickupDelay(Math.max(20, item.getPickupDelay()));
        } catch (Exception ex) {
            event.setCancelled(true); // Preserve a combined item whose originals could not be read.
            plugin.getLogger().warning("Could not recover netherite chestplate: " + ex.getMessage());
        }
    }

    private boolean isCombined(ItemStack item) {
        if (item.getType() != Material.ELYTRA) return false;
        var data = item.getPersistentDataContainer();
        return data.has(originalElytraKey, PersistentDataType.STRING)
                && data.has(chestplateKey, PersistentDataType.STRING);
    }

    private static boolean isChestplate(Material type) {
        return type == Material.COPPER_CHESTPLATE || type == Material.LEATHER_CHESTPLATE || type == Material.CHAINMAIL_CHESTPLATE
                || type == Material.IRON_CHESTPLATE || type == Material.GOLDEN_CHESTPLATE
                || type == Material.DIAMOND_CHESTPLATE || type == Material.NETHERITE_CHESTPLATE;
    }

    private static double armorValue(Material type) {
        return switch (type) {
            case LEATHER_CHESTPLATE -> 3;
            case COPPER_CHESTPLATE -> 4;
            case CHAINMAIL_CHESTPLATE, GOLDEN_CHESTPLATE -> 5;
            case IRON_CHESTPLATE -> 6;
            case DIAMOND_CHESTPLATE, NETHERITE_CHESTPLATE -> 8;
            default -> 0;
        };
    }

    private static double toughnessValue(Material type) {
        return switch (type) {
            case DIAMOND_CHESTPLATE -> 2;
            case NETHERITE_CHESTPLATE -> 3;
            default -> 0;
        };
    }

    private static String friendlyName(Material material) {
        String name = material.name().replace("_CHESTPLATE", "").replace('_', ' ').toLowerCase(java.util.Locale.ROOT);
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    private static final String PAPER_FORMAT = "nbt1:";
    // The prefix and Base64 are ASCII. NBT strings have a 16-bit encoded length.
    static final int MAX_ITEM_BYTES = (65_535 - PAPER_FORMAT.length()) / 4 * 3;
    private static final int MAX_PREVIOUS_ITEM_BYTES = 150_000;
    private static final int MAX_LEGACY_BASE64 = 2_000_000;

    private static String encode(ItemStack stack) throws IOException {
        byte[] bytes = stack.serializeAsBytes();
        StoredItemData.check(bytes, 0, bytes.length);
        return packPaperBytes(bytes);
    }

    static String packPaperBytes(byte[] encoded) throws IOException {
        if (encoded.length > MAX_ITEM_BYTES) throw new IOException("Original item exceeds storage limit");
        return PAPER_FORMAT + Base64.getEncoder().encodeToString(encoded);
    }

    static ItemStack decode(String data) throws IOException, ClassNotFoundException {
        if (data == null) throw new IOException("Missing original item");
        boolean modern = data.startsWith(PAPER_FORMAT);
        String encoded = modern ? data.substring(PAPER_FORMAT.length()) : data;
        if (encoded.length() > (modern ? (MAX_PREVIOUS_ITEM_BYTES + 2) / 3 * 4 : MAX_LEGACY_BASE64))
            throw new IOException("Oversized original item");
        byte[] bytes;
        try { bytes = Base64.getDecoder().decode(encoded); }
        catch (IllegalArgumentException invalid) { throw new IOException("Invalid original item encoding", invalid); }
        if (modern) {
            if (bytes.length > MAX_PREVIOUS_ITEM_BYTES) throw new IOException("Oversized original item");
            StoredItemData.check(bytes, 0, bytes.length);
            try { return ItemStack.deserializeBytes(bytes); }
            catch (RuntimeException invalid) { throw new IOException("Invalid original item data", invalid); }
        }
        return decodeLegacy(bytes);
    }

    @SuppressWarnings("deprecation") // Required only to restore items combined before the Paper byte format.
    private static ItemStack decodeLegacy(byte[] bytes) throws IOException, ClassNotFoundException {
        // Old releases wrote a Bukkit serialization wrapper around a map. Limit both its
        // object graph and allowed configuration aliases before Bukkit resolves that wrapper.
        try (BukkitObjectInputStream stream = new BukkitObjectInputStream(new ByteArrayInputStream(bytes)) {
            @Override protected Object resolveObject(Object object) throws IOException {
                if (object != null && object.getClass().getName().equals("org.bukkit.util.io.Wrapper")) {
                    try {
                        var field = object.getClass().getDeclaredField("map");
                        if (!field.trySetAccessible() || !(field.get(object) instanceof Map<?, ?> map)
                                || !(map.get("==") instanceof String alias)
                                || !Set.of("org.bukkit.inventory.ItemStack", "ItemStack", "ItemMeta",
                                        "Color", "AttributeModifier", "Pattern").contains(alias))
                            throw new InvalidObjectException("Unsupported legacy item wrapper");
                    } catch (ReflectiveOperationException ex) {
                        throw new IOException("Unsupported legacy wrapper", ex);
                    }
                }
                return super.resolveObject(object);
            }
        }) {
            // Charge repeated arrays to one budget for the whole record.
            stream.setObjectInputFilter(new ObjectInputFilter() {
                private long remaining = 1_500_000;

                @Override public Status checkInput(FilterInfo info) {
                    if (info.arrayLength() > 0 && (remaining -= info.arrayLength()) < 0) return Status.REJECTED;
                    return filterLegacy(info);
                }
            });
            Object value = stream.readObject();
            if (!(value instanceof ItemStack stack)) throw new IOException("Invalid legacy item");
            return stack;
        }
    }

    static ObjectInputFilter.Status filterLegacy(ObjectInputFilter.FilterInfo info) {
        if (info.depth() > 48 || info.references() > 40_000 || info.arrayLength() > 1_500_000)
            return ObjectInputFilter.Status.REJECTED;
        Class<?> type = info.serialClass();
        if (type == null) return ObjectInputFilter.Status.UNDECIDED;
        while (type.isArray()) type = type.getComponentType();
        String name = type.getName();
        boolean allowed = type.isPrimitive() || type == Object.class || type == String.class
                || type == Number.class || type == Boolean.class || type == Byte.class || type == Short.class
                || type == Integer.class || type == Long.class || type == Double.class || type == Float.class
                || name.equals("org.bukkit.util.io.Wrapper")
                // Bukkit substitutes the server's non-Serializable item/meta implementation
                // after a checked Wrapper resolves. Such objects cannot be raw stream roots.
                || (ItemStack.class.isAssignableFrom(type) || ItemMeta.class.isAssignableFrom(type))
                    && !java.io.Serializable.class.isAssignableFrom(type)
                || Set.of("java.util.ArrayList", "java.util.LinkedList", "java.util.HashMap",
                        "java.util.LinkedHashMap", "java.util.Map$Entry", "java.util.CollSer",
                        "java.util.ImmutableCollections$MapN","java.util.ImmutableCollections$Map1",
                        "java.util.ImmutableCollections$ListN","java.util.ImmutableCollections$List12").contains(name)
                || name.startsWith("com.google.common.collect.") &&
                        (name.endsWith("ImmutableMap$SerializedForm") || name.endsWith("ImmutableList$SerializedForm")
                        || name.endsWith("RegularImmutableMap") || name.endsWith("RegularImmutableList")
                        || name.endsWith("SingletonImmutableList") || name.endsWith("SingletonImmutableBiMap"));
        return allowed ? ObjectInputFilter.Status.ALLOWED : ObjectInputFilter.Status.REJECTED;
    }
}
