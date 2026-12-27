package com.iruixos.vanillaplussuite;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class InventoryTotemsConfigTest {
    @Test void upgradeAddsTheVanillaDefaultAndReloadPreservesOptIn(@TempDir Path directory) throws Exception {
        var plugin = mock(VanillaPlusSuite.class);
        when(plugin.getDataFolder()).thenReturn(directory.toFile());
        when(plugin.getLogger()).thenReturn(Logger.getAnonymousLogger());
        when(plugin.getResource(anyString())).thenAnswer(call ->
                getClass().getClassLoader().getResourceAsStream(call.getArgument(0)));
        var file = directory.resolve("config.yml").toFile();
        Files.writeString(file.toPath(), "grave-coordinates:\n  enabled: false\n");
        var settings = new DeathMessagesConfig(plugin);
        settings.reloadAndMigrate();
        var config = YamlConfiguration.loadConfiguration(file);
        assertTrue(config.isBoolean("inventory-totems.enabled"));
        assertFalse(config.getBoolean("inventory-totems.enabled"));
        assertFalse(config.getBoolean("grave-coordinates.enabled"));

        config.set("inventory-totems.enabled", true);
        config.save(file);
        settings.reloadAndMigrate();
        assertTrue(YamlConfiguration.loadConfiguration(file).getBoolean("inventory-totems.enabled"));
    }
}
