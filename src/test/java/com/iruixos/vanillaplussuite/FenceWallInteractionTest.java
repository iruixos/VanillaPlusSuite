package com.iruixos.vanillaplussuite;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static com.iruixos.vanillaplussuite.FenceWallConnections.toggleGesture;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class FenceWallInteractionTest {
    private final PlayerInteractEvent event = mock(PlayerInteractEvent.class);
    private final Player player = mock(Player.class);
    private final PlayerInventory inventory = mock(PlayerInventory.class);
    private final ItemStack hand = mock(ItemStack.class);

    @BeforeEach void sneaking() {
        when(event.getAction()).thenReturn(Action.RIGHT_CLICK_BLOCK);
        when(event.getPlayer()).thenReturn(player);
        when(event.getHand()).thenReturn(EquipmentSlot.HAND);
        when(event.useInteractedBlock()).thenReturn(Event.Result.ALLOW);
        when(event.useItemInHand()).thenReturn(Event.Result.DEFAULT);
        when(player.isSneaking()).thenReturn(true);
        when(player.getGameMode()).thenReturn(GameMode.SURVIVAL);
        when(player.getInventory()).thenReturn(inventory);
        when(inventory.getItemInMainHand()).thenReturn(hand);
        when(hand.isEmpty()).thenReturn(true);
    }

    @ParameterizedTest @EnumSource(GameMode.class)
    void onlyBuildersMayToggle(GameMode mode) {
        when(player.getGameMode()).thenReturn(mode);
        assertEquals(mode == GameMode.SURVIVAL || mode == GameMode.CREATIVE, toggleGesture(event));
        verify(inventory, never()).getItemInOffHand();
    }

    @Test void leavePlacementAndItemUseAlone() {
        when(event.hasItem()).thenReturn(true);
        assertFalse(toggleGesture(event));
        when(event.hasItem()).thenReturn(false);
        when(hand.isEmpty()).thenReturn(false);
        assertFalse(toggleGesture(event));
    }

    @Test void ignoreBothFormsOfInteractionDenial() {
        when(event.useInteractedBlock()).thenReturn(Event.Result.DENY);
        assertFalse(toggleGesture(event));
        when(event.useInteractedBlock()).thenReturn(Event.Result.ALLOW);
        when(event.useItemInHand()).thenReturn(Event.Result.DENY);
        assertFalse(toggleGesture(event));
    }

    @Test void offhandPacketCannotUndoMainHandClick() {
        assertTrue(toggleGesture(event));
        when(event.getHand()).thenReturn(EquipmentSlot.OFF_HAND);
        assertFalse(toggleGesture(event));
        when(event.getHand()).thenReturn(null);
        assertFalse(toggleGesture(event));
    }

    @Test void ordinaryRightClickIsUnaffected() {
        when(player.isSneaking()).thenReturn(false);
        assertFalse(toggleGesture(event));
    }

    public interface LockPlugin extends Plugin { Locks getLWC(); }
    public interface LockDatabase { boolean isConnectionUsable(); }
    public interface Locks {
        LockDatabase getPhysicalDatabase();
        Object findProtection(Location where);
        boolean canAccessProtection(Player who, Block block);
    }

    @Test void optionalProtectionChecksApplyToTheClickedFence() {
        var target = mock(Block.class);
        insideBorder(target);
        var server = mock(Server.class);
        var plugins = mock(PluginManager.class);
        var suite = mock(VanillaPlusSuite.class, CALLS_REAL_METHODS);
        doReturn(server).when(suite).getServer();
        when(server.getPluginManager()).thenReturn(plugins);
        assertTrue(suite.allowsBlockEdit(player, target));

        var provider = mock(LockPlugin.class);
        var locks = mock(Locks.class);
        when(plugins.getPlugin("LWC")).thenReturn(provider);
        assertFalse(suite.allowsBlockEdit(player, target));
        when(provider.isEnabled()).thenReturn(true);
        when(provider.getLWC()).thenReturn(locks);
        assertFalse(suite.allowsBlockEdit(player, target));
        var database = mock(LockDatabase.class);
        when(locks.getPhysicalDatabase()).thenReturn(database);
        assertFalse(suite.allowsBlockEdit(player, target));
        verify(locks, never()).findProtection(any());
        when(database.isConnectionUsable()).thenReturn(true);
        assertTrue(suite.allowsBlockEdit(player, target));
        when(locks.findProtection(target.getLocation())).thenReturn(new Object());
        assertFalse(suite.allowsBlockEdit(player, target));
        when(locks.canAccessProtection(player, target)).thenReturn(true);
        assertTrue(suite.allowsBlockEdit(player, target));

        var guard = mock(Plugin.class);
        when(plugins.getPlugin("WorldGuard")).thenReturn(guard);
        assertFalse(suite.allowsBlockEdit(player, target));
        when(guard.isEnabled()).thenReturn(true);
        try (var access = mockStatic(WorldGuardAccess.class)) {
            access.when(() -> WorldGuardAccess.allowsBlockEdit(player, target)).thenReturn(false, true);
            assertFalse(suite.allowsBlockEdit(player, target));
            assertTrue(suite.allowsBlockEdit(player, target));
        }
    }

    @ParameterizedTest @EnumSource(Action.class)
    void ignoreAirPhysicalAndLeftClicks(Action action) {
        when(event.getAction()).thenReturn(action);
        assertEquals(action == Action.RIGHT_CLICK_BLOCK, toggleGesture(event));
    }

    @Test void lightPlacementAndMobTagsFailClosedWhenInstalledGuardIsUnavailable() {
        var server = mock(Server.class);
        var plugins = mock(PluginManager.class);
        var guard = mock(Plugin.class);
        var block = mock(Block.class);
        insideBorder(block);
        var mob = mock(org.bukkit.entity.LivingEntity.class);
        var suite = mock(VanillaPlusSuite.class, CALLS_REAL_METHODS);
        doReturn(server).when(suite).getServer();
        when(server.getPluginManager()).thenReturn(plugins);
        assertTrue(suite.allowsBookLight(block));
        assertTrue(suite.allowsMobTag(player, mob));
        when(plugins.getPlugin("WorldGuard")).thenReturn(guard);
        assertFalse(suite.allowsBookLight(block));
        assertFalse(suite.allowsMobTag(player, mob));
        when(guard.isEnabled()).thenReturn(true);
        try (var access = mockStatic(WorldGuardAccess.class)) {
            access.when(() -> WorldGuardAccess.allowsBookLight(block)).thenReturn(false, true);
            access.when(() -> WorldGuardAccess.allowsEntityUse(player, mob)).thenReturn(false, true);
            assertFalse(suite.allowsBookLight(block));
            assertFalse(suite.allowsMobTag(player, mob));
            assertTrue(suite.allowsBookLight(block));
            assertTrue(suite.allowsMobTag(player, mob));
        }
    }

    static void insideBorder(Block block) {
        var world = mock(org.bukkit.World.class);
        var border = mock(org.bukkit.WorldBorder.class);
        when(block.getLocation()).thenReturn(new Location(world, 0, 70, 0));
        when(world.getWorldBorder()).thenReturn(border);
        when(border.isInside(any())).thenReturn(true);
    }
}
