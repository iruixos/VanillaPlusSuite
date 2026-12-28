package com.iruixos.vanillaplussuite;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PingCommandTest {
    private final VanillaPlusSuite plugin = mock(VanillaPlusSuite.class, CALLS_REAL_METHODS);
    private final Command ping = mock(Command.class);
    private final Player player = mock(Player.class);

    @BeforeEach void setUp() {
        when(ping.getName()).thenReturn("ping");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 42, 1200})
    void respondsPrivatelyWithPapersEstimate(int millis) {
        when(player.getPing()).thenReturn(millis);
        assertTrue(plugin.onCommand(player, ping, "ping", new String[0]));
        verify(player).getPing();
        verify(player).sendMessage(PluginMessages.format("Pong! Your estimated latency is " + millis + " ms."));
        verifyNoMoreInteractions(player);
    }

    @Test void handlesMissingEstimatesAndConsole() {
        when(player.getPing()).thenReturn(-1);
        assertTrue(plugin.onCommand(player, ping, "vanillaplussuite:ping", new String[0]));
        verify(player).sendMessage(PluginMessages.format("Pong! Your latency estimate is unavailable."));
        var console = mock(CommandSender.class);
        assertTrue(plugin.onCommand(console, ping, "ping", new String[0]));
        verify(console).sendMessage(PluginMessages.format("Pong! Run /ping in game to see your latency."));
    }

    @Test void takesNoTargetAndSuggestsNoPlayerNames() {
        assertTrue(plugin.onCommand(player, ping, "ping", new String[]{"Alex"}));
        verify(player).sendMessage(PluginMessages.format("Use /ping to check your own latency."));
        verify(player, never()).getPing();
        assertEquals(List.of(), plugin.onTabComplete(player, ping, "ping", new String[]{""}));
    }

    @Test void availableToPlayersByDefaultThroughPaperPermission() throws Exception {
        try (var reader = new InputStreamReader(Objects.requireNonNull(
                getClass().getResourceAsStream("/plugin.yml")), StandardCharsets.UTF_8)) {
            var descriptor = YamlConfiguration.loadConfiguration(reader);
            assertEquals("vanillaplussuite.ping", descriptor.getString("commands.ping.permission"));
            assertEquals(Boolean.TRUE, descriptor.getValues(true).get("permissions.vanillaplussuite.ping.default"));
        }
    }
}
