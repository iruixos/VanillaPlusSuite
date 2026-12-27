package com.iruixos.vanillaplussuite;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.flags.Flags;
import com.sk89q.worldguard.protection.regions.QueryCache;
import com.sk89q.worldguard.protection.regions.RegionQuery;
import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

/** Loaded only when the optional WorldGuard provider is active. */
final class WorldGuardSigns {
    static boolean allowsDeathClaim(Player player, Block chest) {
        return WorldGuardPlugin.inst().createProtectionQuery().testBlockInteract(player, chest);
    }
    static boolean allowsDeathChest(org.bukkit.World world, org.bukkit.util.BoundingBox bounds) {
        var manager = WorldGuard.getInstance().getPlatform().getRegionContainer().get(BukkitAdapter.adapt(world));
        if (manager == null) return false;
        var min = com.sk89q.worldedit.math.BlockVector3.at(bounds.getMinX(), bounds.getMinY(), bounds.getMinZ());
        var max = com.sk89q.worldedit.math.BlockVector3.at(bounds.getMaxX()-1, bounds.getMaxY()-1, bounds.getMaxZ()-1);
        var volume = new com.sk89q.worldguard.protection.regions.ProtectedCuboidRegion("vps_death_query", min, max);
        if (manager.getApplicableRegions(volume).size() > 0) return false;
        var global = manager.getRegion("__global__");
        if (global == null) return true;
        var deny = com.sk89q.worldguard.protection.flags.StateFlag.State.DENY;
        return global.getFlag(Flags.BUILD) != deny && global.getFlag(Flags.BLOCK_PLACE) != deny
                && global.getFlag(Flags.CHEST_ACCESS) != deny && global.getFlag(Flags.BLOCK_BREAK) != deny
                && (global.getOwners().size() + global.getMembers().size() == 0 || global.getFlag(Flags.BUILD)
                == com.sk89q.worldguard.protection.flags.StateFlag.State.ALLOW);
    }

    static boolean allows(Player player, Block sign) {
        var local = WorldGuardPlugin.inst().wrapPlayer(player);
        var platform = WorldGuard.getInstance().getPlatform();
        if (platform.getGlobalStateManager().get(BukkitAdapter.adapt(sign.getWorld())).signChestProtection
                && sign.getState() instanceof org.bukkit.block.Sign state) {
            String marker = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
                    .serialize(state.getSide(org.bukkit.block.sign.Side.FRONT).line(0));
            if ("[Lock]".equalsIgnoreCase(marker)) return false;
        }
        // This command writes the sign immediately, even on the same tick as a region edit.
        return platform.getSessionManager().hasBypass(local, BukkitAdapter.adapt(sign.getWorld()))
                || new RegionQuery(new QueryCache()).testBuild(BukkitAdapter.adapt(sign.getLocation()), local, Flags.BLOCK_PLACE);
    }
    private WorldGuardSigns() {}
}
