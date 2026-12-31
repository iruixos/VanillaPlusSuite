package com.iruixos.vanillaplussuite;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class DeathGraveStoreTest {
    @TempDir Path dir;
    private final UUID world = UUID.randomUUID();

    private DeathGrave grave(DeathGrave.Site site) {
        return new DeathGrave(UUID.randomUUID(), UUID.randomUUID(), "042", 123L, 123L + 259200000L,
                "14/05/26 13:09", "Fall", "Saved", site, List.of(), null, false);
    }

    private DeathGrave.Site site() {
        return new DeathGrave.Site(world, -15, -31, -2, 14);
    }

    @Test void existingInventoryAndPhysicalRecordsRoundTripWithoutARunningWorld() throws Exception {
        var store = new DeathGraveStore(dir);
        var inventory = grave(null);
        var chest = grave(site());
        store.save(inventory);
        store.save(chest);
        var loaded = new ArrayList<DeathGrave>();
        store.load(loaded::add, message -> fail(message));
        assertEquals(2, loaded.size());
        assertTrue(loaded.containsAll(List.of(inventory, chest)));
        store.delete(chest.id());
        assertTrue(Files.exists(dir.resolve(inventory.id() + ".yml")));
    }

    @Test void copperFollowsRealElapsedTimeAndTheSavedPublicDeadline() {
        var g = grave(site());
        long day = java.time.Duration.ofDays(1).toMillis();
        assertEquals(Material.COPPER_CHEST, g.copperAt(g.created() - 1));
        assertEquals(Material.COPPER_CHEST, g.copperAt(g.created()));
        assertEquals(Material.COPPER_CHEST, g.copperAt(g.created() + day - 1));
        assertEquals(Material.EXPOSED_COPPER_CHEST, g.copperAt(g.created() + day));
        assertEquals(Material.EXPOSED_COPPER_CHEST, g.copperAt(g.created() + 2 * day - 1));
        assertEquals(Material.WEATHERED_COPPER_CHEST, g.copperAt(g.created() + 2 * day));
        assertEquals(Material.WEATHERED_COPPER_CHEST, g.copperAt(g.expires() - 1));
        assertTrue(g.privateAt(g.expires() - 1));
        assertEquals(Material.OXIDIZED_COPPER_CHEST, g.copperAt(g.expires()));
        assertFalse(g.privateAt(g.expires()));
        assertEquals(Material.OXIDIZED_COPPER_CHEST, g.copperAt(g.expires() + day));
        var released = g.change(g.site(), g.items(), null, true);
        assertEquals(Material.OXIDIZED_COPPER_CHEST, released.copperAt(g.created()));
    }

    private void rejected(String key, Object value) throws Exception {
        var store = new DeathGraveStore(dir);
        var damaged = grave(site());
        var good = grave(null);
        store.save(damaged);
        store.save(good);
        var file = dir.resolve(damaged.id() + ".yml");
        var y = new YamlConfiguration();
        y.load(file.toFile());
        y.set(key, value);
        y.save(file.toFile());
        byte[] original = Files.readAllBytes(file);
        var loaded = new ArrayList<DeathGrave>();
        var messages = new ArrayList<String>();
        store.load(loaded::add, messages::add);
        assertEquals(List.of(good), loaded, key);
        assertEquals(1, messages.size());
        assertTrue(messages.getFirst().contains(file.toString()));
        assertArrayEquals(original, Files.readAllBytes(file));
        store.delete(damaged.id());
        store.delete(good.id());
    }

    @Test void missingDeadlineDoesNotReleaseLoot() throws Exception {
        rejected("expires", null);
        rejected("expires", 122);
        rejected("created", 12.0);
        rejected("released", "false");
        rejected("released", null);
    }

    @Test void malformedSiteCannotBecomeAnInventoryReturnOrChangeLocation() throws Exception {
        rejected("site", "unknown");
        rejected("site.x", null);
        rejected("site.y", 3.5);
        rejected("site.z", 0);
        rejected("site.boxes", 15);
    }

    @Test void invalidDeliveryAndSlotMetadataCannotDisappear() throws Exception {
        rejected("delivery", false);
        rejected("delivery.player", "1-2-3-4-5");
        rejected("loot.slots", Arrays.asList("38", "ignored"));
        rejected("loot.slots", null);
        rejected("loot.slots", List.of(-1));
        rejected("loot.items", Base64.getEncoder().encodeToString(new byte[]{1, 0, 0, 0, 0, 1}));
    }

    @Test void packedLengthsMustFitBeforeCallingPaper() {
        var yaml = new YamlConfiguration();
        yaml.set("return.slots", List.of(-1));
        yaml.set("return.items", Base64.getEncoder().encodeToString(new byte[]{1, 0, 0, 0, 1, 0, 0, 0, 5, 1}));
        var failure = assertThrows(IllegalArgumentException.class, () -> DeathGraveStore.readItems(yaml, "return"));
        assertTrue(failure.getMessage().contains("length"));
    }

    @Test void markersAndOverflowMustFitInOneChunkIncludingAtNegativeCoordinates() {
        assertTrue(DeathGrave.Site.fits(-15, -2, 14));
        assertTrue(DeathGrave.Site.fits(14, 14, 1));
        assertFalse(DeathGrave.Site.fits(-14, -2, 14));
        assertFalse(DeathGrave.Site.fits(-16, -3, 1));
        assertFalse(DeathGrave.Site.fits(13, -1, 1));
        assertFalse(DeathGrave.Site.fits(1, -16, 1));
        assertFalse(DeathGrave.Site.fits(1, 1, 0));
    }
}
