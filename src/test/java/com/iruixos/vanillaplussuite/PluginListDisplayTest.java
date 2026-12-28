package com.iruixos.vanillaplussuite;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Server;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.server.PluginEnableEvent;
import org.bukkit.event.server.ServerCommandEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

class PluginListDisplayTest {
    private PluginListDisplay display() {
        var suite = mock(VanillaPlusSuite.class);
        var server = mock(Server.class);
        var manager = mock(PluginManager.class);
        var superintendent = mock(Plugin.class);
        var courier = mock(Plugin.class);
        var other = mock(Plugin.class);
        var unverified = mock(Plugin.class);
        var signatures = mock(PluginSignatures.class);
        when(suite.getServer()).thenReturn(server);
        when(server.getPluginManager()).thenReturn(manager);
        when(manager.getPlugins()).thenReturn(new Plugin[]{superintendent, other, courier, unverified});
        when(superintendent.getName()).thenReturn("Superintendent");
        when(courier.getName()).thenReturn("iruixosCourier");
        when(other.getName()).thenReturn("iruixosCourierExtras");
        when(unverified.getName()).thenReturn("Reapwright");
        when(signatures.verified(courier)).thenReturn(true);
        when(signatures.verified(superintendent)).thenReturn(true);
        return new PluginListDisplay(suite, signatures);
    }

    private void assertGroups(CommandSender sender, String prefix) {
        var messages = ArgumentCaptor.forClass(Component.class);
        verify(sender, times(5)).sendMessage(messages.capture());
        var lines = messages.getAllValues().stream()
                .map(PlainTextComponentSerializer.plainText()::serialize).toList();
        assertEquals(List.of(prefix + "Server Plugins (4):",
                "iruixos Plugins (2):", " - iruixosCourier, Superintendent",
                "Paper Plugins (2):", " - iruixosCourierExtras, Reapwright"), lines);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/plugins", "/pl"})
    void playerSeesCourierAndSuperintendentInTheIruixosGroup(String command) {
        var player = mock(Player.class);
        when(player.hasPermission("bukkit.command.plugins")).thenReturn(true);
        var event = new PlayerCommandPreprocessEvent(player, command, Set.of());
        display().onPlayerCommand(event);

        assertTrue(event.isCancelled());
        assertGroups(player, "ℹ ");
    }

    @ParameterizedTest
    @ValueSource(strings = {"plugins", "pl"})
    void consoleUsesTheSameGroups(String command) {
        var console = mock(ConsoleCommandSender.class);
        when(console.hasPermission("bukkit.command.plugins")).thenReturn(true);
        var event = mock(ServerCommandEvent.class);
        when(event.getSender()).thenReturn(console);
        when(event.getCommand()).thenReturn(command);
        display().onConsoleCommand(event);

        verify(event).setCancelled(true);
        assertGroups(console, "");
    }

    @Test
    void capturesStartupAndLaterPluginsWithoutRecheckingOnEachCommand() {
        var suite = mock(VanillaPlusSuite.class, RETURNS_DEEP_STUBS);
        var initial = mock(Plugin.class);
        var later = mock(Plugin.class);
        var signatures = mock(PluginSignatures.class);
        when(initial.getName()).thenReturn("VanillaPlusSuite");
        when(suite.getServer().getPluginManager().getPlugins()).thenReturn(new Plugin[]{initial});
        var display = new PluginListDisplay(suite, signatures);
        var event = mock(PluginEnableEvent.class);
        when(event.getPlugin()).thenReturn(later);
        display.onPluginEnable(event);
        var player = mock(Player.class);
        when(player.hasPermission("bukkit.command.plugins")).thenReturn(true);
        for (int i = 0; i < 2; i++) {
            display.onPlayerCommand(new PlayerCommandPreprocessEvent(player, "/pl", Set.of()));
        }
        verify(signatures).observe(initial);
        verify(signatures).observe(later);
        verify(signatures, times(2)).verified(initial);
    }

    @Test
    void leavesPermissionChecksAndNativeCommandsAlone() {
        var player = mock(Player.class);
        var display = display();
        var denied = new PlayerCommandPreprocessEvent(player, "/plugins", Set.of());
        display.onPlayerCommand(denied);
        assertFalse(denied.isCancelled());
        when(player.hasPermission("bukkit.command.plugins")).thenReturn(true);
        var nativeList = new PlayerCommandPreprocessEvent(player, "/bukkit:plugins", Set.of());
        display.onPlayerCommand(nativeList);
        assertFalse(nativeList.isCancelled());
        verify(player, never()).sendMessage(any(Component.class));
    }
}
