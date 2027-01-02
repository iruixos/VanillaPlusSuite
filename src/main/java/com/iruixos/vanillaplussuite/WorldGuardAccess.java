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
final class WorldGuardAccess {
    static boolean allowsBookLight(Block block) {
        // Shelved and dropped books have no authenticated actor. Never borrow a nearby player's rights.
        var visitor = com.sk89q.worldguard.protection.association.Associables.constant(
                com.sk89q.worldguard.domains.Association.NON_MEMBER);
        return new RegionQuery(new QueryCache()).testBuild(
                BukkitAdapter.adapt(block.getLocation()), visitor, Flags.BLOCK_PLACE);
    }

    static boolean allowsEntityUse(Player player, org.bukkit.entity.LivingEntity target) {
        return WorldGuardPlugin.inst().createProtectionQuery().testEntityInteract(player, target);
    }

    static boolean allowsDeathClaim(Player player, DeathGrave.Site site) {
        var provider = WorldGuardPlugin.inst();
        var local = provider.wrapPlayer(player);
        var world = player.getWorld();
        var sessions = WorldGuard.getInstance().getPlatform().getSessionManager();
        boolean bypass = sessions.hasBypass(local, BukkitAdapter.adapt(world));
        // The shared cache can predate a region edit. Query the entire site in this claim,
        // including overflow chests, even when the player clicked the glowstone.
        var current = new RegionQuery(new QueryCache());
        var interactions = provider.createProtectionQuery();
        for (int i = 0; i < site.boxes(); i++) {
            Block chest = site.chest(world, i);
            if (!bypass && !current.testBuild(BukkitAdapter.adapt(chest.getLocation()), local, Flags.CHEST_ACCESS))
                return false;
            // Respect other protection listeners and WorldGuard's sign locks as well.
            if (!interactions.testBlockInteract(player, chest)) return false;
        }
        return true;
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

    static boolean allowsBlockEdit(Player player, Block block) {
        var local = WorldGuardPlugin.inst().wrapPlayer(player);
        var platform = WorldGuard.getInstance().getPlatform();
        var world = BukkitAdapter.adapt(block.getWorld());
        boolean fence = block.getBlockData() instanceof org.bukkit.block.data.type.Fence;
        if (!fence && platform.getGlobalStateManager().get(world).signChestProtection
                && block.getState() instanceof org.bukkit.block.Sign state) {
            String marker = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
                    .serialize(state.getSide(org.bukkit.block.sign.Side.FRONT).line(0));
            if ("[Lock]".equalsIgnoreCase(marker)) return false;
        }
        // Check current build rights, including region edits made this tick.
        if (platform.getSessionManager().hasBypass(local, world)) return true;
        var query = new RegionQuery(new QueryCache());
        var location = BukkitAdapter.adapt(block.getLocation());
        // Opening a passable gap also needs permission to remove part of a barrier.
        return query.testBuild(location, local, Flags.BLOCK_PLACE)
                && (!fence || query.testBuild(location, local, Flags.BLOCK_BREAK));
    }
    private WorldGuardAccess() {}
}
