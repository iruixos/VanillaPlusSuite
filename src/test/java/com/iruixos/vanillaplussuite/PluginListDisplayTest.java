package com.iruixos.vanillaplussuite;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

class PluginListDisplayTest {
    @ParameterizedTest
    @ValueSource(strings = {"/plugins", "/pl"})
    void playerSeesSuperintendentInTheIruixosGroup(String command) {
        var suite = mock(VanillaPlusSuite.class);
        var server = mock(Server.class);
        var manager = mock(PluginManager.class);
        var superintendent = mock(Plugin.class);
        var player = mock(Player.class);
        when(suite.getServer()).thenReturn(server);
        when(server.getPluginManager()).thenReturn(manager);
        when(manager.getPlugins()).thenReturn(new Plugin[]{superintendent});
        when(superintendent.getName()).thenReturn("Superintendent");
        when(player.hasPermission("bukkit.command.plugins")).thenReturn(true);

        var event = new PlayerCommandPreprocessEvent(player, command, Set.of());
        new PluginListDisplay(suite).onPlayerCommand(event);

        assertTrue(event.isCancelled());
        var messages = ArgumentCaptor.forClass(Component.class);
        verify(player, times(3)).sendMessage(messages.capture());
        var lines = messages.getAllValues().stream()
                .map(PlainTextComponentSerializer.plainText()::serialize).toList();
        assertEquals(List.of("ℹ Server Plugins (1):", "iruixos Plugins (1):", " - Superintendent"), lines);
    }
}
