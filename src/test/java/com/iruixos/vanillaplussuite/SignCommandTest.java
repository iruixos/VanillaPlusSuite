package com.iruixos.vanillaplussuite;

import io.papermc.paper.event.player.PlayerOpenSignEvent;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.DyeColor;
import org.bukkit.NamespacedKey;
import org.bukkit.Server;
import org.bukkit.block.Block;
import org.bukkit.block.HangingSign;
import org.bukkit.block.sign.Side;
import org.bukkit.block.sign.SignSide;
import org.bukkit.command.Command;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

class SignCommandTest {
    public interface RegisteredSigns extends Plugin { boolean isRegisteredSign(Block block); }

    private final VanillaPlusSuite plugin = mock(VanillaPlusSuite.class, CALLS_REAL_METHODS);
    private final Command signCommand = mock(Command.class);
    private final Player player = mock(Player.class);
    private final Block target = mock(Block.class);
    private final HangingSign sign = mock(HangingSign.class);
    private final SignSide front = mock(SignSide.class);
    private final SignSide back = mock(SignSide.class);
    private final PluginManager plugins = mock(PluginManager.class);
    private final PersistentDataContainer data = mock(PersistentDataContainer.class);
    private final NamespacedKey ownerKey = new NamespacedKey("vanillaplussuite", "sign_owner");

    private void expectMessage(String body) {
        verify(player).sendMessage(argThat((Component message) ->
                PlainTextComponentSerializer.plainText().serialize(message).contains(body)));
    }

    @BeforeEach void setUp() throws ReflectiveOperationException {
        FenceWallInteractionTest.insideBorder(target);
        var ownerField = VanillaPlusSuite.class.getDeclaredField("signOwnerKey");
        ownerField.setAccessible(true);
        ownerField.set(plugin, ownerKey);
        var config = new YamlConfiguration();
        config.set("sign-editing.allow-format-codes", true);
        config.set("sign-editing.allow-hex-colors", true);
        doReturn(config).when(plugin).getConfig();
        Server server = mock(Server.class);
        when(server.getPluginManager()).thenReturn(plugins);
        doReturn(server).when(plugin).getServer();
        when(signCommand.getName()).thenReturn("sign");
        when(player.getTargetBlockExact(6)).thenReturn(target);
        when(target.getState()).thenReturn(sign);
        when(sign.getPersistentDataContainer()).thenReturn(data);
        UUID owner = UUID.randomUUID();
        when(player.getUniqueId()).thenReturn(owner);
        when(data.get(ownerKey, PersistentDataType.STRING)).thenReturn(owner.toString());
        when(player.hasPermission(anyString())).thenReturn(true);
        when(player.hasPermission("vanillaplussuite.sign.admin")).thenReturn(false);
        when(sign.getSide(Side.FRONT)).thenReturn(front);
        when(sign.getSide(Side.BACK)).thenReturn(back);
        when(sign.update(false, false)).thenReturn(true);
    }

    @Test void laterEditorsCannotClaimAnUntrackedSign() {
        for (var cause : PlayerOpenSignEvent.Cause.values()) {
            if (cause == PlayerOpenSignEvent.Cause.PLACE) continue;
            plugin.recordSignOwner(new PlayerOpenSignEvent(player, sign, Side.BACK, cause));
        }
        var cancelled = new PlayerOpenSignEvent(player, sign, Side.FRONT, PlayerOpenSignEvent.Cause.PLACE);
        cancelled.setCancelled(true);
        plugin.recordSignOwner(cancelled);
        verify(sign, never()).update(anyBoolean(), anyBoolean());
        verify(data, never()).set(eq(ownerKey), eq(PersistentDataType.STRING), anyString());
    }

    @Test void placementRecordsThePlacerOnlyOnce() {
        when(sign.isPlaced()).thenReturn(true);
        when(sign.getBlock()).thenReturn(target);
        when(data.has(ownerKey)).thenReturn(false, true);
        var event = new PlayerOpenSignEvent(player, sign, Side.FRONT, PlayerOpenSignEvent.Cause.PLACE);
        plugin.recordSignOwner(event);
        plugin.recordSignOwner(event);
        verify(data).set(ownerKey, PersistentDataType.STRING, player.getUniqueId().toString());
        verify(sign).update(false, false);
    }

    @Test void signChangePreservesRichLinesWithoutAnAllowedFormattingCode() {
        var event = mock(org.bukkit.event.block.SignChangeEvent.class);
        when(event.getPlayer()).thenReturn(player);
        when(event.getBlock()).thenReturn(target);
        var rich = Component.text("Coordinates & stones", TextColor.color(0x2acdf3))
                .hoverEvent(Component.text("Guild cartography"));
        when(event.line(0)).thenReturn(rich);
        when(event.line(1)).thenReturn(Component.text("&aGreen"));
        plugin.onSign(event);
        verify(event,never()).line(eq(0),any(Component.class));
        verify(event).line(eq(1),argThat(line -> NamedTextColor.GREEN.equals(line.color())));
    }

    private void run(String... args) {
        assertTrue(plugin.onCommand(player, signCommand, "sign", args));
    }

    @ParameterizedTest @EnumSource(Side.class)
    void colourAndFormattingEditOnlyTheRequestedLinesOnTheViewedFace(Side side) {
        when(sign.getInteractableSideFor(player)).thenReturn(side);
        SignSide viewed = side == Side.FRONT ? front : back;
        Component original = Component.text("Market");
        when(viewed.line(anyInt())).thenReturn(original);
        run("color", "red", "2");
        verify(viewed).line(1, original.color(NamedTextColor.RED));
        run("color", "#1248AB");
        for (int i = 0; i < 4; i++) verify(viewed).line(i, original.color(TextColor.color(0x1248AB)));
        run("bold", "3");
        verify(viewed).line(2, original.decorate(TextDecoration.BOLD));
        run("italic", "4");
        verify(viewed).line(3, original.decorate(TextDecoration.ITALIC));
        run("reset", "1");
        verify(viewed).line(eq(0), argThat(line -> line.children().size() == 1
                && line.children().getFirst().decoration(TextDecoration.BOLD) == TextDecoration.State.FALSE));
        verify(viewed, times(8)).line(anyInt(), any());
        verifyNoInteractions(side == Side.FRONT ? back : front);
        verify(sign, times(5)).update(false, false);
    }

    @ParameterizedTest @EnumSource(Side.class)
    void glowDyeAndUnglowUseOnlyTheViewedFace(Side side) {
        when(sign.getInteractableSideFor(player)).thenReturn(side);
        SignSide viewed = side == Side.FRONT ? front : back;
        String label = side == Side.FRONT ? "front" : "back";
        when(viewed.getColor()).thenReturn(DyeColor.BLACK);
        Component plain = Component.text("Market");
        Component styled = plain.color(NamedTextColor.RED).decorate(TextDecoration.BOLD);
        when(viewed.line(anyInt())).thenReturn(styled);
        when(viewed.line(0)).thenReturn(plain);
        run("glow");
        expectMessage("enabled on the " + label);
        when(viewed.isGlowingText()).thenReturn(true);
        run("glow");
        expectMessage("already enabled on the " + label);
        run("glow", "light_purple");
        verify(viewed).setColor(DyeColor.MAGENTA);
        verify(viewed).line(0, plain.color(TextColor.color(0)));
        verify(viewed, never()).line(intThat(i -> i != 0), any());
        run("unglow");
        verify(viewed).setGlowingText(false);
        expectMessage("disabled on the " + label);
        verifyNoInteractions(side == Side.FRONT ? back : front);
        verify(sign, times(3)).update(false, false);
    }

    @Test void waxOwnershipAndWayBridgeProtectTheBackAsWell() {
        when(sign.getInteractableSideFor(player)).thenReturn(Side.BACK);
        when(data.get(ownerKey, PersistentDataType.STRING)).thenReturn(UUID.randomUUID().toString());
        run("glow");
        expectMessage("Only the recorded sign owner");
        when(player.hasPermission("vanillaplussuite.sign.admin")).thenReturn(true);
        when(sign.isWaxed()).thenReturn(true);
        run("glow");
        expectMessage("waxed");
        when(sign.isWaxed()).thenReturn(false);
        RegisteredSigns registered = mock(RegisteredSigns.class);
        when(registered.isEnabled()).thenReturn(true);
        when(registered.isRegisteredSign(target)).thenReturn(true);
        when(plugins.getPlugin("WayBridge")).thenReturn(registered);
        run("glow");
        expectMessage("managed by WayBridge");
        verifyNoInteractions(front, back);
        verify(sign, never()).update(anyBoolean(), anyBoolean());
    }

    @Test void disabledWayBridgeDoesNotOpenEditingAndItsRecoveryIsImmediate() {
        var provider = mock(RegisteredSigns.class);
        doReturn(mock(java.util.logging.Logger.class)).when(plugin).getLogger();
        when(plugins.getPlugin("WayBridge")).thenReturn(provider);
        when(sign.getInteractableSideFor(player)).thenReturn(Side.FRONT);
        run("glow");
        verifyNoInteractions(front, back);
        verify(sign, never()).update(anyBoolean(), anyBoolean());
        when(provider.isEnabled()).thenReturn(true);
        when(provider.isRegisteredSign(target)).thenReturn(false);
        run("glow");
        verify(front).setGlowingText(true);
        verify(sign).update(false, false);
    }

    @Test void failedNonForcingUpdateDoesNotReplaceAnotherBlock() {
        when(sign.getInteractableSideFor(player)).thenReturn(Side.FRONT);
        when(sign.update(false, false)).thenReturn(false);
        run("glow");
        expectMessage("Could not update the sign");
        verify(sign, never()).update(eq(true), anyBoolean());
    }

    @Test void disabledProtectionProviderDeniesEvenAdministrativeChanges() {
        when(player.hasPermission("vanillaplussuite.sign.admin")).thenReturn(true);
        when(plugins.getPlugin("LWC")).thenReturn(mock(Plugin.class));
        run("glow");
        expectMessage("Protection at this location");
        verifyNoInteractions(front, back);
        verify(sign, never()).update(anyBoolean(), anyBoolean());
    }
}
