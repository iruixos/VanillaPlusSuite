package com.iruixos.vanillaplussuite;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

/** The death event owns the drops. Inventory slots only identify the equipment the player wore. */
final class DeathItems {
    record Drop(ItemStack item, int slot) {
        Drop {
            if (item == null || item.isEmpty() || slot < -1 || slot > 40 || (slot >= 0 && slot < 36))
                throw new IllegalArgumentException("Invalid death item or equipment slot");
        }
    }

    static List<Drop> capture(List<ItemStack> drops, PlayerInventory inventory) {
        ItemStack[] worn = new ItemStack[5];
        for (int i = 0; i < worn.length; i++) worn[i] = inventory.getItem(36 + i);
        List<Drop> result = new ArrayList<>();
        for (ItemStack item : drops) {
            if (item == null || item.isEmpty()) continue;
            int left = item.getAmount();
            for (int i = 0; i < worn.length && left > 0; i++) {
                if (worn[i] == null || !worn[i].isSimilar(item)) continue;
                int amount = Math.min(worn[i].getAmount(), left);
                result.add(new Drop(item.asQuantity(amount), 36 + i));
                left -= amount;
                worn[i] = null;
            }
            if (left > 0) result.add(new Drop(item.asQuantity(left), -1));
        }
        return List.copyOf(result);
    }

    record Transfer(ItemStack[] contents, List<Drop> remaining, int moved) {}

    // Plan against copies. An occupied equipment slot and an unrelated item in storage always survive.
    static Transfer plan(PlayerInventory inventory, List<Drop> drops, boolean owner) {
        ItemStack[] slots = inventory.getContents().clone();
        for (int i = 0; i < slots.length; i++)
            if (slots[i] != null) slots[i] = slots[i].clone();
        List<Drop> rest = new ArrayList<>();
        int moved = 0;
        for (Drop drop : drops) {
            ItemStack item = drop.item();
            int left = item.getAmount();
            if (owner && drop.slot() >= 36 && empty(slots[drop.slot()])) {
                slots[drop.slot()] = item.clone();
                left = 0;
            }
            int limit = Math.min(item.getMaxStackSize(), inventory.getMaxStackSize());
            for (int i = 0; i < 36 && left > 0; i++) {
                if (empty(slots[i]) || !slots[i].isSimilar(item)) continue;
                int n = Math.min(left, Math.max(0, limit - slots[i].getAmount()));
                slots[i].setAmount(slots[i].getAmount() + n);
                left -= n;
            }
            for (int i = 0; i < 36 && left > 0; i++) {
                if (!empty(slots[i])) continue;
                int n = Math.min(limit, left);
                slots[i] = item.asQuantity(n);
                left -= n;
            }
            if (left > 0) rest.add(new Drop(item.asQuantity(left), drop.slot()));
            moved += item.getAmount() - left;
        }
        return new Transfer(slots, List.copyOf(rest), moved);
    }

    // Manual recovery only moves the selected amount into storage. Keep the original
    // equipment slot on any remainder in case the owner later chooses quick recovery.
    static Transfer take(PlayerInventory inventory, List<Drop> drops, int index, boolean half) {
        var selected = drops.get(index);
        int amount = selected.item().getAmount();
        int requested = half ? amount / 2 + amount % 2 : amount;
        var transfer = plan(inventory, List.of(new Drop(selected.item().asQuantity(requested), -1)), false);
        if (transfer.moved() == 0) return new Transfer(transfer.contents(), drops, 0);
        var rest = new ArrayList<>(drops);
        int left = amount - transfer.moved();
        if (left == 0) rest.remove(index);
        else rest.set(index, new Drop(selected.item().asQuantity(left), selected.slot()));
        return new Transfer(transfer.contents(), List.copyOf(rest), transfer.moved());
    }

    private static boolean empty(ItemStack item) {
        return item == null || item.isEmpty();
    }
    private DeathItems() {}
}
