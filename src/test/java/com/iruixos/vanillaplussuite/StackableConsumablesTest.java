package com.iruixos.vanillaplussuite;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class StackableConsumablesTest {
    @Test void usesCachedSettingsUntilRestartThenAppliesTheNewLimits() {
        var plugin = mock(VanillaPlusSuite.class);
        var config = new YamlConfiguration();
        when(plugin.getConfig()).thenReturn(config);
        var listener = new StackableConsumables(plugin);
        try (var ignored = mockStatic(Bukkit.class)) {
            listener.restart();
            clearInvocations(plugin);
            for (var type : new Material[]{Material.CAKE, Material.MUSHROOM_STEW, Material.BAMBOO_CHEST_RAFT,
                    Material.OAK_BOAT, Material.MINECART, Material.HOPPER_MINECART, Material.POWDER_SNOW_BUCKET})
                assertEquals(16, listener.stackSize(type));
            assertEquals(0, listener.stackSize(Material.BUCKET));
            assertEquals(0, listener.stackSize(Material.COD_BUCKET));
            var stone = mock(ItemStack.class);
            when(stone.getType()).thenReturn(Material.STONE);
            assertSame(stone, listener.prepare(stone));
            verify(stone, never()).getItemMeta();
            verify(plugin, never()).getConfig();

            config.set("stackable-consumables.boats", false);
            config.set("stackable-consumables.cake-stack-size", 120);
            config.set("stackable-consumables.bucket-stack-size", 0);
            listener.restart();
            assertEquals(0, listener.stackSize(Material.BAMBOO_CHEST_RAFT));
            assertEquals(99, listener.stackSize(Material.CAKE));
            assertEquals(1, listener.stackSize(Material.LAVA_BUCKET));
            config.set("stackable-consumables.enabled", false);
            listener.restart();
            assertEquals(0, listener.stackSize(Material.CAKE));
        }
    }
}
