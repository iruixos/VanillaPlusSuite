package com.iruixos.vanillaplussuite;

import java.util.*;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.type.Chest.Type;
import org.bukkit.block.sign.Side;
import org.bukkit.inventory.Inventory;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

final class DeathMarkers {
    private final VanillaPlusSuite plugin;
    private final NamespacedKey marker;
    private final Set<UUID> holograms = new HashSet<>();
    private boolean hologramDisplay;
    private boolean fallbackReported;
    private boolean warned;
    DeathMarkers(VanillaPlusSuite plugin) {
        this.plugin = plugin;
        marker = new NamespacedKey(plugin, "death_chest_id");
    }

    void reload(boolean active) {
        hologramDisplay = "hologram".equalsIgnoreCase(plugin.getConfig().getString("death-chests.display", "signs"));
        boolean fallback = active && hologramDisplay && provider() == null;
        if (fallback && !fallbackReported)
            plugin.getLogger().warning("Death chests will use signs because DecentHolograms is missing or disabled. "
                    + "Set death-chests.display to signs or enable a compatible provider.");
        fallbackReported = fallback;
    }

    boolean owned(Block block, DeathGrave grave) {
        return block.getState(false) instanceof TileState state && owned(state, grave);
    }
    boolean owned(TileState state, DeathGrave grave) {
        return grave.id().toString().equals(state.getPersistentDataContainer().get(marker, PersistentDataType.STRING));
    }
    private void stamp(TileState state, DeathGrave grave) {
        state.getPersistentDataContainer().set(marker, PersistentDataType.STRING, grave.id().toString());
        if (!state.update(false, false)) throw new IllegalStateException("Could not mark " + state.getLocation());
    }
    void place(World world, DeathGrave grave) {
        List<BlockState> originals = new ArrayList<>();
        var s = grave.site();
        try {
            for (int i = 0; i < s.boxes(); i++) {
                Block chest = s.chest(world, i);
                setNew(chest.getRelative(BlockFace.DOWN), Material.GLOWSTONE.createBlockData(), originals);
                var data = Material.COPPER_CHEST.createBlockData();
                orient(data, i, s.boxes());
                setNew(chest, data, originals);
                stamp((Container) chest.getState(), grave);
            }
            display(world, grave, false);
        } catch (RuntimeException failure) {
            hide(grave.id());
            removeSigns(world, grave);
            for (var state : originals.reversed()) state.update(true, false);
            throw failure;
        }
    }
    // Face the clear approach to the south, away from the signs. Minecraft's RIGHT
    // half then connects east, and LEFT connects west. Both blocks keep their own IDs.
    private static void orient(BlockData data, int index, int boxes) {
        var chest = (org.bukkit.block.data.type.Chest) data;
        chest.setFacing(BlockFace.SOUTH);
        if (index % 2 == 1) chest.setType(Type.LEFT);
        else chest.setType(index + 1 < boxes ? Type.RIGHT : Type.SINGLE);
    }
    private void setNew(Block b, BlockData data, List<BlockState> originals) {
        if (!b.isEmpty()) throw new IllegalStateException("Death chest site occupied");
        originals.add(b.getState());
        b.setBlockData(data, false);
    }

    // Copper variants share their block entity. Copy the state's facing, half and
    // waterlogging, suppressing neighbour updates while the pair changes together.
    void syncStage(World w, DeathGrave g, Material stage) {
        for (int i = 0; i < g.site().boxes(); i++) {
            Block b = g.site().chest(w, i);
            if (b.getType() == stage || !DeathSites.copper(b.getType()) || !owned(b, g)) continue;
            var target = stage.createBlockData();
            b.getBlockData().copyTo(target);
            b.setBlockData(target, false);
        }
    }

    // Older releases placed two independent singles. Never connect by proximity alone.
    void joinLegacyPairs(World w, DeathGrave g, DeathSites sites) {
        var s = g.site();
        for (int i = 0; i + 1 < s.boxes(); i += 2) {
            Block west = s.chest(w, i), east = s.chest(w, i + 1);
            if (!DeathSites.copper(west.getType()) || west.getType() != east.getType()
                    || !(west.getBlockData() instanceof org.bukkit.block.data.type.Chest a)
                    || !(east.getBlockData() instanceof org.bukkit.block.data.type.Chest b)
                    || a.getType() != Type.SINGLE || b.getType() != Type.SINGLE
                    || !canJoin(west, g) || !canJoin(east, g) || !sites.externalAccess(w, s)) continue;
            orient(a, i, s.boxes());
            orient(b, i + 1, s.boxes());
            west.setBlockData(a, false);
            east.setBlockData(b, false);
        }
    }
    private boolean canJoin(Block block, DeathGrave grave) {
        return block.getRelative(BlockFace.DOWN).getType() == Material.GLOWSTONE
                && block.getState(false) instanceof Chest chest && owned(chest, grave)
                && !chest.isLocked() && chest.getBlockInventory().getViewers().isEmpty();
    }

    // Escrow and public handoff always count physical 27-slot halves exactly once.
    List<Inventory> inventories(World w, DeathGrave g) {
        List<Inventory> result = new ArrayList<>();
        for (int i = 0; i < g.site().boxes(); i++) {
            Block b = g.site().chest(w, i);
            if (b.getState(false) instanceof Container c && owned(c, g)) {
                result.add(c instanceof Chest chest ? chest.getBlockInventory() : c.getInventory());
            }
        }
        return result;
    }
    boolean intact(World w, DeathGrave g) {
        for (int i = 0; i < g.site().boxes(); i++) {
            Block chest = g.site().chest(w, i);
            if (!DeathSites.copper(chest.getType()) || !owned(chest, g)
                    || chest.getRelative(BlockFace.DOWN).getType() != Material.GLOWSTONE)
                return false;
        }
        return true;
    }
    void clean(World w, DeathGrave g, boolean ordinary) {
        hide(g.id());
        removeSigns(w, g);
        for (int i = 0; i < g.site().boxes(); i++) {
            Block b = g.site().chest(w, i);
            if (!(b.getState() instanceof Container container) || !owned(container, g)) continue;
            Inventory local = container instanceof Chest chest ? chest.getBlockInventory() : container.getInventory();
            if (ordinary || !local.isEmpty()) {
                container.getPersistentDataContainer().remove(marker);
                container.update(false, false);
            } else {
                b.setType(Material.AIR, false);
                Block base = b.getRelative(BlockFace.DOWN);
                if (base.getType() == Material.GLOWSTONE) base.setType(Material.AIR, false);
            }
        }
    }
    void display(World w, DeathGrave g, boolean publicChest) {
        var main = g.site().chest(w, 0);
        if (!owned(main, g)) {
            hide(g.id());
            return;
        }
        if (hologramDisplay && show(g, main.getLocation().add(g.site().boxes() * .5, 3, .5))) {
            removeSigns(w, g);
        } else {
            boolean hadHologram = holograms.contains(g.id());
            hide(g.id());
            if (!publicChest || hadHologram) {
                // The north sign identifies the death. The west sign carries the matching epitaph.
                sign(main, BlockFace.NORTH, List.of(g.name(), g.date(), "Cause of death", g.cause()), g);
                sign(main, BlockFace.WEST, wrap(g.message(), 16), g);
            }
        }
    }
    private void sign(Block main, BlockFace face, List<String> lines, DeathGrave g) {
        Block target = main.getRelative(face);
        if (owned(target, g) || !target.isEmpty()) return;
        var wall = (Directional) Material.OAK_WALL_SIGN.createBlockData();
        wall.setFacing(face);
        target.setBlockData(wall, false);
        try {
            Sign sign = (Sign) target.getState();
            sign.setWaxed(true);
            for (Side side : Side.values()) {
                int start = side == Side.BACK && lines.size() > 4 ? 4 : 0;
                for (int i = 0; i < 4 && start + i < lines.size(); i++)
                    sign.getSide(side).line(i, Component.text(lines.get(start + i)));
            }
            stamp(sign, g);
        } catch (RuntimeException error) {
            target.setType(Material.AIR, false);
            throw error;
        }
    }
    static List<String> wrap(String text, int width) {
        List<String> lines = new ArrayList<>();
        String rest = text.strip();
        while (rest.length() > width) {
            int end = rest.lastIndexOf(' ', width);
            if (end <= 0) end = width;
            lines.add(rest.substring(0, end));
            rest = rest.substring(end).stripLeading();
        }
        if (!rest.isEmpty()) lines.add(rest);
        return lines;
    }
    private void removeSigns(World world, DeathGrave g) {
        for (BlockFace face : List.of(BlockFace.NORTH, BlockFace.WEST)) {
            Block b = g.site().chest(world, 0).getRelative(face);
            if (b.getState(false) instanceof Sign sign && owned(sign, g)) b.setType(Material.AIR, false);
        }
    }
    private Plugin provider() {
        Plugin dh = plugin.getServer().getPluginManager().getPlugin("DecentHolograms");
        return dh != null && dh.isEnabled() ? dh : null;
    }
    private Class<?> api() throws ClassNotFoundException {
        Plugin dh = provider();
        return dh == null ? null : dh.getClass().getClassLoader().loadClass("eu.decentsoftware.holograms.api.DHAPI");
    }
    private static String label(UUID id) {
        return "vps_grave_" + id.toString().replace("-", "");
    }
    private boolean show(DeathGrave g, Location at) {
        try {
            Class<?> api = api();
            if (api == null) return false;
            String name = label(g.id());
            if (api.getMethod("getHologram", String.class).invoke(null, name) == null) {
                List<String> lines = new ArrayList<>(List.of(g.name(), g.date() + " · " + g.cause()));
                lines.addAll(wrap(g.message(), 40));
                Object hologram = api.getMethod("createHologram", String.class, Location.class, boolean.class, List.class)
                        .invoke(null, name, at, false, lines);
                if (hologram == null) return false;
            }
            holograms.add(g.id());
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            if (!warned) {
                warned = true;
                plugin.getLogger().warning("Death chest hologram unavailable. Using signs. " + error);
            }
            return false;
        }
    }
    void hide(UUID id) {
        if (!holograms.remove(id)) return;
        try {
            var api = api();
            if (api != null) api.getMethod("removeHologram", String.class).invoke(null, label(id));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            plugin.getLogger().warning("Could not remove death chest hologram " + id + ": " + error);
        }
    }
    void stop() {
        for (UUID id : Set.copyOf(holograms)) hide(id);
    }
}
