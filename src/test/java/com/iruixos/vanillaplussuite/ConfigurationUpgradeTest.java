package com.iruixos.vanillaplussuite;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Logger;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ConfigurationUpgradeTest {
    @TempDir Path directory;
    private Path main, messages;
    private DeathMessagesConfig settings;

    @BeforeEach void init() {
        var plugin = mock(VanillaPlusSuite.class);
        when(plugin.getDataFolder()).thenReturn(directory.toFile());
        when(plugin.getLogger()).thenReturn(Logger.getAnonymousLogger());
        when(plugin.getResource(anyString())).thenAnswer(call ->
                getClass().getClassLoader().getResourceAsStream(call.getArgument(0)));
        main = directory.resolve("config.yml");
        messages = directory.resolve("config-deathmessages.yml");
        settings = new DeathMessagesConfig(plugin);
    }

    @ParameterizedTest @ValueSource(strings = {
            "death-chests: false", "harvest-indicators:\n  particle-chance: .NaN",
            "fence-wall-connections:\n  enabled: 'true'", "fence-wall-connections: false",
            "experience-bottle-recipe:\n  enabled: 'false'",
            "inventory-totems:\n  enabled: 'true'", "afk-detection:\n  manual-cooldown:\n    steps-seconds: [1, text]",
            "death-messages:\n  messages: false", "mob-silencing:\n  trigger-names: [x, 0]", ""
    })
    void invalidMappingOrLeafDoesNotReplaceOperatorValues(String input) throws Exception {
        Files.writeString(main, input);
        assertThrows(IOException.class, settings::reloadAndMigrate);
        assertEquals(input, Files.readString(main));
        assertFalse(Files.exists(messages));
        assertNull(settings.getConfig());
    }

    @Test void mixedConnectionsDefaultOffAndCanBeEnabledWithoutLosingOtherSettings() throws Exception {
        String old = "inventory-totems:\n  enabled: true\nexperience-bottle-recipe:\n  enabled: false\n";
        Files.writeString(main, old);
        settings.reloadAndMigrate();
        try (var backups = Files.newDirectoryStream(directory, "config.yml.backup-*")) {
            assertEquals(old, Files.readString(backups.iterator().next()));
        }
        var config = YamlConfiguration.loadConfiguration(main.toFile());
        var section = config.getConfigurationSection("fence-wall-connections");
        assertNotNull(section);
        assertEquals(java.util.Map.of("enabled", false), section.getValues(false));
        assertTrue(config.getBoolean("inventory-totems.enabled"));
        assertFalse(config.getBoolean("experience-bottle-recipe.enabled"));
        section.set("enabled", true);
        config.save(main.toFile());
        settings.reloadAndMigrate();
        assertEquals(true, YamlConfiguration.loadConfiguration(main.toFile()).get("fence-wall-connections.enabled"));
    }

    @Test void experienceBottleRecipeAddsOnlyOneToggleAndPreservesOptOut() throws Exception {
        Files.writeString(main, "inventory-totems:\n  enabled: true\n");
        settings.reloadAndMigrate();
        var config = YamlConfiguration.loadConfiguration(main.toFile());
        var recipe = config.getConfigurationSection("experience-bottle-recipe");
        assertNotNull(recipe);
        assertEquals(java.util.Map.of("enabled", true), recipe.getValues(false));
        assertTrue(config.getBoolean("inventory-totems.enabled"));
        recipe.set("enabled", false);
        config.save(main.toFile());
        settings.reloadAndMigrate();
        assertEquals(false, YamlConfiguration.loadConfiguration(main.toFile()).get("experience-bottle-recipe.enabled"));
    }

    @Test void aBadCategoryKeepsThePreviousMessagesAndLeavesBothFilesAlone() throws Exception {
        Files.writeString(main, "inventory-totems:\n  enabled: true\n");
        settings.reloadAndMigrate();
        var live = settings.getConfig();
        String invalid = "death-messages:\n  messages:\n    fall: {bad: key}\n";
        Files.writeString(messages, invalid);
        Files.writeString(main, "plugin-list: true\n");
        IOException error = assertThrows(IOException.class, settings::reloadAndMigrate);
        assertTrue(error.getMessage().contains("death-messages.messages.fall"));
        assertSame(live, settings.getConfig());
        assertEquals(invalid, Files.readString(messages));
        assertEquals("plugin-list: true\n", Files.readString(main));
    }

    @Test void migrationIsRepeatableAndKeepsExplicitEmptyListsAndUnknownOptions() throws Exception {
        String input = "custom: 8\ndeath-messages:\n  messages:\n    fall: []\n    generic: ['A custom line']\n";
        Files.writeString(main, input);
        settings.reloadAndMigrate();
        assertEquals(List.of(), settings.getConfig().getStringList("death-messages.messages.fall"));
        assertEquals(List.of("A custom line"), settings.getConfig().getStringList("death-messages.messages.generic"));
        assertFalse(settings.getConfig().getStringList("death-messages.messages.mob").isEmpty());
        String first = Files.readString(main), second = Files.readString(messages);
        assertEquals(8, YamlConfiguration.loadConfiguration(main.toFile()).getInt("custom"));
        settings.reloadAndMigrate();
        assertEquals(first, Files.readString(main));
        assertEquals(second, Files.readString(messages));
        try (var backups = Files.newDirectoryStream(directory, "*.backup-*")) {
            var iterator = backups.iterator();
            assertEquals(input, Files.readString(iterator.next()));
            assertFalse(iterator.hasNext());
        }
    }
}
