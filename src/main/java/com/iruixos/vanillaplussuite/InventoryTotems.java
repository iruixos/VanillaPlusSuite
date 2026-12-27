package com.iruixos.vanillaplussuite;

import io.papermc.paper.datacomponent.DataComponentTypes;
import java.util.IdentityHashMap;
import java.util.Map;
import org.bukkit.GameEvent;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Statistic;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityResurrectEvent;
import org.bukkit.inventory.ItemStack;

final class InventoryTotems implements Listener {
    private static final NamespacedKey POSTMORTAL = NamespacedKey.minecraft("adventure/totem_of_undying");
    private record Reserved(int slot, ItemStack totem) {}

    private final VanillaPlusSuite plugin;
    private final Map<EntityResurrectEvent, Reserved> reserved = new IdentityHashMap<>();

    InventoryTotems(VanillaPlusSuite plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void offerTotem(EntityResurrectEvent event) {
        // Paper initially cancels a resurrection when neither hand supplies death protection.
        if (event.getHand() != null || !event.isCancelled() || !(event.getEntity() instanceof Player player)
                || !plugin.getConfig().getBoolean("inventory-totems.enabled", false)) return;

        var inventory = player.getInventory();
        var storage = inventory.getStorageContents();
        int held = inventory.getHeldItemSlot();
        for (int slot = 0; slot < storage.length; slot++) {
            var stack = storage[slot];
            if (slot == held || stack == null || stack.getType() != Material.TOTEM_OF_UNDYING
                    || stack.isEmpty() || !stack.hasData(DataComponentTypes.DEATH_PROTECTION)) continue;

            var totem = stack.asOne();
            inventory.setItem(slot, stack.getAmount() == 1 ? null : stack.asQuantity(stack.getAmount() - 1));
            reserved.put(event, new Reserved(slot, totem));
            event.setCancelled(false);
            return;
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void finishResurrection(EntityResurrectEvent event) {
        var payment = reserved.remove(event);
        if (payment == null) return;
        var player = (Player) event.getEntity();
        if (event.isCancelled()) {
            refund(player, payment);
            return;
        }

        // Paper handles health, effects and the totem animation. Its item-use hooks require a held stack.
        player.incrementStatistic(Statistic.USE_ITEM, Material.TOTEM_OF_UNDYING);
        var advancement = plugin.getServer().getAdvancement(POSTMORTAL);
        if (advancement != null && advancement.getCriteria().contains("used_totem"))
            player.getAdvancementProgress(advancement).awardCriteria("used_totem");
        var use = payment.totem().getData(DataComponentTypes.USE_EFFECTS);
        if (use != null && use.interactVibrations())
            player.getWorld().sendGameEvent(player, GameEvent.ITEM_INTERACT_FINISH, player.getLocation().toVector());
    }

    private static void refund(Player player, Reserved payment) {
        var inventory = player.getInventory();
        var current = inventory.getItem(payment.slot());
        if (current == null || current.isEmpty()) {
            inventory.setItem(payment.slot(), payment.totem());
        } else if (current.isSimilar(payment.totem()) && current.getAmount() < current.getMaxStackSize()) {
            inventory.setItem(payment.slot(), current.asQuantity(current.getAmount() + 1));
        } else {
            // Another listener filled the original slot during the event.
            for (var leftover : inventory.addItem(payment.totem()).values())
                player.getWorld().dropItemNaturally(player.getLocation(), leftover);
        }
    }
}
