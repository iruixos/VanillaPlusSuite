package com.iruixos.vanillaplussuite;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DeathChestConfigTest {
    private YamlConfiguration resource(String name) {
        var stream = Objects.requireNonNull(getClass().getResourceAsStream("/" + name));
        return YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
    }

    @Test void defaultsSurviveAnUpgrade() {
        var config = resource("config.yml");
        assertTrue(config.getBoolean("death-chests.enabled"));
        assertEquals("inventory", config.getString("death-chests.fallback"));
        assertEquals("signs", config.getString("death-chests.display"));
        var format = DateTimeFormatter.ofPattern(config.getString("death-chests.timestamp")).withZone(ZoneOffset.UTC);
        assertEquals("30/11/26 05:42", format.format(Instant.parse("2026-11-30T05:13:42Z")));
        assertTrue(resource("plugin.yml").getStringList("softdepend").contains("DecentHolograms"));
    }

    @Test void privateMarkerUsesTheSameExplosionTextEvenWhenChatIsOff() {
        var config = new YamlConfiguration();
        config.set("death-messages.enabled", false);
        config.set("death-messages.environment.enabled", false);
        config.set("death-messages.messages.explosion", List.of("{player} startled a creeper."));
        var player = mock(Player.class);
        when(player.getName()).thenReturn("Rowan");
        var damage = mock(EntityDamageEvent.class);
        when(damage.getCause()).thenReturn(EntityDamageEvent.DamageCause.ENTITY_EXPLOSION);
        when(player.getLastDamageCause()).thenReturn(damage);
        var event = mock(PlayerDeathEvent.class);
        when(event.getEntity()).thenReturn(player);
        var epitaph = DeathMessages.select(config, event, new Random(0));
        assertEquals(new DeathMessages.Epitaph("Explosion", "Rowan startled a creeper."), epitaph);
        DeathMessages.broadcast(config, event, epitaph);
        verify(event, never()).deathMessage(any());
    }
}
