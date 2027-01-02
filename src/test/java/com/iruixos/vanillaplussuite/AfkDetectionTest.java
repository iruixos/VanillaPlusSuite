package com.iruixos.vanillaplussuite;

import io.papermc.paper.event.player.AsyncChatEvent;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Input;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.ScoreboardManager;
import org.bukkit.scoreboard.Team;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AfkDetectionTest {
    private final JavaPlugin plugin = mock(JavaPlugin.class);
    private final Player player = mock(Player.class);
    private final Scoreboard board = mock(Scoreboard.class);
    private final BukkitScheduler scheduler = mock(BukkitScheduler.class);
    private final UUID id = UUID.randomUUID();
    private final AfkDetection afk = new AfkDetection(plugin);
    private final YamlConfiguration config = new YamlConfiguration();
    private MockedStatic<Bukkit> bukkit;

    @BeforeEach void setup() {
        when(player.getUniqueId()).thenReturn(id);
        when(player.getName()).thenReturn("Rowan");
        var manager = mock(ScoreboardManager.class);
        when(manager.getMainScoreboard()).thenReturn(board);
        when(plugin.getConfig()).thenReturn(config);
        config.set("afk-detection.messages.broadcast-on-afk", false);
        config.set("afk-detection.messages.broadcast-on-return", false);
        config.set("afk-detection.messages.notify-on-return", false);
        bukkit = mockStatic(Bukkit.class);
        bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
        bukkit.when(Bukkit::getScoreboardManager).thenReturn(manager);
        bukkit.when(() -> Bukkit.getPlayer(id)).thenReturn(player);
        when(scheduler.runTaskTimer(eq(plugin), any(Runnable.class), anyLong(), anyLong())).thenReturn(mock(BukkitTask.class));
        afk.restart();
    }

    @AfterEach void close() { bukkit.close(); }

    @Test void hiddenPlayersKeepTheirPreferenceWithoutPublicAnnouncementsOrTeams() {
        Player viewer = mock(Player.class);
        bukkit.when(Bukkit::getOnlinePlayers).thenReturn(java.util.List.of(viewer, player));
        config.set("afk-detection.messages.broadcast-on-afk", true);
        config.set("afk-detection.messages.broadcast-on-return", true);
        assertTrue(afk.toggleManualAfk(player).nowAfk());
        assertTrue(afk.isAfk(id));
        when(viewer.canSee(player)).thenReturn(true);
        assertFalse(afk.toggleManualAfk(player).nowAfk());
        bukkit.verify(() -> Bukkit.broadcast(any(Component.class)), never());
        verify(board, never()).registerNewTeam(anyString());
        verify(player, never()).playerListName(nullable(Component.class));
    }

    @Test void hidingAnAfkPlayerRemovesOnlyTheirPublicDisplay() {
        Team team = mock(Team.class);
        when(board.registerNewTeam(anyString())).thenReturn(team);
        assertTrue(afk.toggleManualAfk(player).nowAfk());
        when(board.getTeam(anyString())).thenReturn(team);
        var event = mock(org.bukkit.event.player.PlayerHideEntityEvent.class);
        when(event.getEntity()).thenReturn(player);
        afk.onHide(event);
        assertTrue(afk.isAfk(id));
        verify(team).removeEntry("Rowan");
    }

    @Test void leavesExistingTeamAndNewerTabNameAloneEvenIfTeamIdCollides() {
        Team foreign = mock(Team.class);
        when(board.getTeam(anyString())).thenReturn(foreign);
        assertTrue(afk.toggleManualAfk(player).nowAfk());
        when(player.playerListName()).thenReturn(Component.text("Other plugin"));
        assertFalse(afk.toggleManualAfk(player).nowAfk());
        verify(player, times(1)).playerListName(nullable(Component.class));
        verify(board, never()).registerNewTeam(anyString());
        verifyNoInteractions(foreign);
        assertFalse(afk.toggleManualAfk(player).accepted());
    }

    @Test void releasesOnlyItsOwnEntryWhenAnotherPlayerJoinedTheTeam() {
        Team team = mock(Team.class);
        when(board.registerNewTeam(anyString())).thenReturn(team);
        afk.toggleManualAfk(player);
        when(board.getTeam(anyString())).thenReturn(team);
        when(team.getSize()).thenReturn(1);
        afk.stop();
        verify(team).removeEntry("Rowan");
        verify(team, never()).unregister();
    }

    @Test void replacementTeamWithSameNameSurvivesStop() {
        Team team = mock(Team.class), replacement = mock(Team.class);
        when(board.registerNewTeam(anyString())).thenReturn(team);
        afk.toggleManualAfk(player);
        when(board.getTeam(anyString())).thenReturn(replacement);
        afk.stop();
        verify(team, never()).unregister();
        verifyNoInteractions(replacement);
    }

    @Test void passiveMovementAndTinyStepsDoNotClearAfkButLookingDoes() {
        config.set("afk-detection.display.overhead-nametag", false);
        var input = mock(Input.class);
        when(player.getCurrentInput()).thenReturn(input);
        afk.toggleManualAfk(player);
        var world = mock(World.class);
        var start = new Location(world, 0, 40, 0);
        afk.onMove(new PlayerMoveEvent(player, start, start.clone().add(1, 0, 0)));
        when(input.isForward()).thenReturn(true);
        afk.onMove(new PlayerMoveEvent(player, start, start.clone().add(.01, 0, 0)));
        assertTrue(afk.isAfk(id));
        var turned = start.clone();
        turned.setYaw(90);
        afk.onMove(new PlayerMoveEvent(player, start, turned));
        assertFalse(afk.isAfk(id));
    }

    @Test void chatSettingsAndPlayerStateAreReadOnlyInsideTheScheduledTask() {
        config.set("afk-detection.display.overhead-nametag", false);
        afk.toggleManualAfk(player);
        var chat = mock(AsyncChatEvent.class);
        when(chat.getPlayer()).thenReturn(player);
        clearInvocations(plugin);
        afk.onChat(chat);
        verify(plugin, never()).getConfig();
        assertTrue(afk.isAfk(id));
        var action = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler).runTask(eq(plugin), action.capture());
        action.getValue().run();
        assertFalse(afk.isAfk(id));
    }
}
