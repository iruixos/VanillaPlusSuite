package com.iruixos.vanillaplussuite;

import java.util.Arrays;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.entity.Player;
import org.bukkit.inventory.DoubleChestInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.MenuType;

/** A read-only projection of one single or double chest. The grave file owns the items. */
final class DeathChestMenu implements InventoryHolder {
    final Player player;
    private final Block chest;
    private final Inventory inventory;
    private final int[] indices;
    private DeathGrave grave;

    // HumanEntity.openInventory(Inventory) disables Paper's reachability checks.
    // Use a chest view bound to the real block for ordinary public transactions.
    static void openPublic(Player player, Chest box) {
        if (box.isBlocked()) return;
        var inventory = box.getInventory();
        if (box.isLocked() || inventory instanceof DoubleChestInventory pair
                && (locked(pair.getLeftSide()) || locked(pair.getRightSide()))) {
            PluginMessages.send(player, "This chest is locked.");
            return;
        }
        var builder = inventory instanceof DoubleChestInventory ? MenuType.GENERIC_9X6.builder()
                                                               : MenuType.GENERIC_9X3.builder();
        var view = builder.location(box.getLocation()).checkReachable(true).build(player);
        if (view.getTopInventory().getLocation() != null) player.openInventory(view);
    }
    private static boolean locked(Inventory half) {
        return half.getHolder(false) instanceof Chest chest && chest.isLocked();
    }

    DeathChestMenu(Player player, Block chest, DeathGrave grave) {
        this.player = player;
        this.chest = chest;
        this.grave = grave;
        int firstBox = (chest.getX() - grave.site().x()) / 2 * 2;
        int slots = firstBox + 1 < grave.site().boxes() ? 54 : 27;
        inventory = Bukkit.createInventory(this, slots, Component.text("Death chest · Recovery"));
        indices = new int[slots];
        Arrays.fill(indices, -1);
        for (int slot = 0, i = firstBox * 27; slot < slots && i < grave.items().size(); slot++, i++) {
            indices[slot] = i;
            inventory.setItem(slot, grave.items().get(i).item().clone());
        }
    }

    @Override public Inventory getInventory() {
        return inventory;
    }
    DeathGrave grave() {
        return grave;
    }
    int index(int slot) {
        return slot < 0 || slot >= indices.length ? -1 : indices[slot];
    }
    boolean open() {
        return player.isOnline() && player.getOpenInventory().getTopInventory().getHolder(false) == this;
    }
    boolean inReach() {
        return !player.isDead() && player.getGameMode() != GameMode.SPECTATOR
                && player.getWorld().equals(chest.getWorld()) && grave.site().loaded(player.getWorld())
                && player.getLocation().distanceSquared(chest.getLocation().add(.5, .5, .5)) <= 64;
    }

    // Leave a gap after a full withdrawal. A second click must never take the next stack.
    void update(int slot, DeathGrave next) {
        int index = indices[slot];
        if (next.items().size() < grave.items().size()) {
            inventory.clear(slot);
            indices[slot] = -1;
            for (int i = 0; i < indices.length; i++)
                if (indices[i] > index) indices[i]--;
        } else {
            inventory.setItem(slot, next.items().get(index).item().clone());
        }
        grave = next;
    }
}
