package com.iruixos.vanillaplussuite;

import com.destroystokyo.paper.event.block.BlockDestroyEvent;
import io.papermc.paper.event.entity.ItemTransportingEntitySortEvent;
import io.papermc.paper.event.entity.ItemTransportingEntityValidateTargetEvent;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.type.Chest;
import org.bukkit.entity.CopperGolem;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.event.world.*;
import org.bukkit.inventory.DoubleChestInventory;
import org.bukkit.inventory.Inventory;

/** Protect every part of a private grave, including its signs and glowstone. */
final class DeathChestProtection implements Listener {
    private final DeathChests graves;
    DeathChestProtection(DeathChests graves) {
        this.graves = graves;
    }
    private boolean guarded(Block b) {
        return graves.protectedBlock(b);
    }
    private boolean any(List<BlockState> blocks) {
        return graves.hasSites() && blocks.stream().anyMatch(s -> guarded(s.getBlock()));
    }
    private boolean inventory(Inventory inv) {
        if (inv instanceof DoubleChestInventory d) return inventory(d.getLeftSide()) || inventory(d.getRightSide());
        var at = inv.getLocation();
        return at != null && guarded(at.getBlock());
    }
    // LWC can register a pending /cprivate on either mouse button before normal interact handlers.
    @EventHandler(priority = EventPriority.LOWEST)
    public void lock(PlayerInteractEvent e) {
        if (e.getClickedBlock() == null || !guarded(e.getClickedBlock())) return;
        var lwc = org.bukkit.Bukkit.getPluginManager().getPlugin("LWC");
        if (lwc == null || !lwc.isEnabled()) return;
        try {
            Object api = lwc.getClass().getMethod("getLWC").invoke(lwc);
            Object user = api.getClass()
                                  .getMethod("wrapPlayer", org.bukkit.command.CommandSender.class)
                                  .invoke(api, e.getPlayer());
            if (Boolean.TRUE.equals(user.getClass().getMethod("hasAction", String.class).invoke(user, "create")))
                e.setCancelled(true);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            e.setCancelled(true);
        }
    }
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void breakBlock(BlockBreakEvent e) {
        if (guarded(e.getBlock())) e.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void place(BlockPlaceEvent e) {
        if (!graves.hasSites()) return;
        Block b = e.getBlockPlaced();
        if (guarded(b) || e instanceof BlockMultiPlaceEvent multi && any(multi.getReplacedBlockStates())) {
            e.setCancelled(true);
            return;
        }
        if (b.getBlockData() instanceof Chest) {
            for (BlockFace f : List.of(BlockFace.NORTH, BlockFace.SOUTH, BlockFace.WEST, BlockFace.EAST))
                if (graves.deathContainer(b.getRelative(f)) && b.getRelative(f).getType() == b.getType()
                        && guarded(b.getRelative(f))) {
                    e.setCancelled(true);
                    return;
                }
        }
    }
    @EventHandler(ignoreCancelled = true)
    public void blast(EntityExplodeEvent e) {
        if (!graves.hasSites()) return;
        e.blockList().removeIf(this::guarded);
    }
    @EventHandler(ignoreCancelled = true)
    public void blast(BlockExplodeEvent e) {
        if (!graves.hasSites()) return;
        e.blockList().removeIf(this::guarded);
    }
    @EventHandler(ignoreCancelled = true)
    public void destroy(BlockDestroyEvent e) {
        if (guarded(e.getBlock())) e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled = true)
    public void burn(BlockBurnEvent e) {
        if (guarded(e.getBlock())) e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled = true)
    public void fire(BlockIgniteEvent e) {
        if (guarded(e.getBlock())) e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled = true)
    public void change(EntityChangeBlockEvent e) {
        if (guarded(e.getBlock())) e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled = true)
    public void interact(EntityInteractEvent e) {
        if (guarded(e.getBlock())) e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled = true)
    public void flow(BlockFromToEvent e) {
        if (guarded(e.getToBlock())) e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled = true)
    public void fluid(FluidLevelChangeEvent e) {
        if (guarded(e.getBlock())) e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled = true)
    public void fade(BlockFadeEvent e) {
        if (guarded(e.getBlock())) e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled = true)
    public void form(BlockFormEvent e) {
        var b = e.getBlock();
        if (guarded(b) && !(graves.deathContainer(b) && ages(b.getType(), e.getNewState().getType())))
            e.setCancelled(true);
    }
    static boolean ages(Material before, Material after) {
        return switch (before) {
            case COPPER_CHEST -> after == Material.EXPOSED_COPPER_CHEST;
            case EXPOSED_COPPER_CHEST -> after == Material.WEATHERED_COPPER_CHEST;
            case WEATHERED_COPPER_CHEST -> after == Material.OXIDIZED_COPPER_CHEST;
            default -> false;
        };
    }
    @EventHandler(priority = EventPriority.HIGHEST)
    public void golemTarget(ItemTransportingEntityValidateTargetEvent e) {
        if (!graves.hasSites()) return;
        if (!(e.getEntity() instanceof CopperGolem)) return;
        var b = e.getBlock();
        if (graves.deathContainer(b)
                || b.getBlockData() instanceof Chest data && data.getType() != Chest.Type.SINGLE
                        && b.getState(false) instanceof org.bukkit.block.Chest chest
                        && hasDeathContainer(chest.getInventory()))
            e.setAllowed(false);
    }
    @EventHandler(priority = EventPriority.HIGHEST)
    public void golemSort(ItemTransportingEntitySortEvent e) {
        if (!graves.hasSites()) return;
        if (e.getEntity() instanceof CopperGolem && hasDeathContainer(e.getContainerInventory()))
            e.setResult(Event.Result.DENY);
    }
    private boolean hasDeathContainer(Inventory inv) {
        if (inv instanceof DoubleChestInventory d)
            return hasDeathContainer(d.getLeftSide()) || hasDeathContainer(d.getRightSide());
        var at = inv.getLocation();
        return at != null && graves.deathContainer(at.getBlock());
    }
    @EventHandler(ignoreCancelled = true)
    public void spread(BlockSpreadEvent e) {
        if (guarded(e.getBlock())) e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled = true)
    public void physics(BlockPhysicsEvent e) {
        if (guarded(e.getBlock())) e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled = true)
    public void grow(BlockGrowEvent e) {
        if (guarded(e.getBlock())) e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled = true)
    public void grow(StructureGrowEvent e) {
        if (any(e.getBlocks())) e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled = true)
    public void grow(BlockFertilizeEvent e) {
        if (any(e.getBlocks())) e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled = true)
    public void portal(PortalCreateEvent e) {
        if (any(e.getBlocks())) e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled = true)
    public void sponge(SpongeAbsorbEvent e) {
        if (any(e.getBlocks())) e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled = true)
    public void sign(SignChangeEvent e) {
        if (guarded(e.getBlock())) e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled = true)
    public void bucket(PlayerBucketEmptyEvent e) {
        if (!graves.hasSites()) return;
        if (guarded(e.getBlock()) || guarded(e.getBlockClicked().getRelative(e.getBlockFace()))) e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled = true)
    public void bucket(PlayerBucketFillEvent e) {
        if (!graves.hasSites()) return;
        if (guarded(e.getBlock())) e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled = true)
    public void dispense(BlockDispenseEvent e) {
        if (!graves.hasSites()) return;
        if (e.getBlock().getBlockData() instanceof Directional d && guarded(e.getBlock().getRelative(d.getFacing())))
            e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled = true)
    public void extend(BlockPistonExtendEvent e) {
        if (!graves.hasSites()) return;
        if (guarded(e.getBlock().getRelative(e.getDirection())) || move(e.getBlocks(), e.getDirection()))
            e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled = true)
    public void retract(BlockPistonRetractEvent e) {
        if (!graves.hasSites()) return;
        if (move(e.getBlocks(), e.getDirection())) e.setCancelled(true);
    }
    private boolean move(List<Block> blocks, BlockFace direction) {
        return blocks.stream().anyMatch(b -> guarded(b) || guarded(b.getRelative(direction)));
    }
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void open(InventoryOpenEvent e) {
        if (!graves.hasSites()) return;
        if (inventory(e.getInventory())) e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled = true)
    public void transfer(InventoryMoveItemEvent e) {
        if (!graves.hasSites()) return;
        if (inventory(e.getSource()) || inventory(e.getDestination())) e.setCancelled(true);
    }
    @EventHandler
    public void prepareTransfer(io.papermc.paper.event.inventory.PrepareHopperTransferEvent e) {
        if (!graves.hasSites()) return;
        if (inventory(e.getSource()) || inventory(e.getDestination()))
            for (int slot = 0; slot < e.getSource().getSize(); slot++) e.setSlotAllowed(slot, false);
    }
    @EventHandler
    public void hopper(HopperInventorySearchEvent e) {
        if (!graves.hasSites()) return;
        if (e.getInventory() != null && (guarded(e.getSearchBlock()) || inventory(e.getInventory())))
            e.setInventory(null);
    }
}
