package com.iruixos.vanillaplussuite;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Shulker;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.bukkit.generator.structure.GeneratedStructure;
import org.bukkit.generator.structure.StructurePiece;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EndCityShulkersTest {
    private static final String OPTION = "end-city-shulker-respawning.enabled";

    @Test void configIsOptInAndReloadReplacesOrStopsTheTimer() throws Exception {
        try (var stream = Objects.requireNonNull(getClass().getResourceAsStream("/config.yml"))) {
            var defaults = YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
            assertTrue(defaults.isBoolean(OPTION));
            assertFalse(defaults.getBoolean(OPTION));
            assertEquals(4, defaults.getInt("end-city-shulker-respawning.max-spawns-per-city"));
            assertEquals(4, defaults.getInt("end-city-shulker-respawning.minimum-spacing-blocks"));
            assertEquals(8, defaults.getInt("end-city-shulker-respawning.max-shulkers-per-chunk"));
        }
        var config = new YamlConfiguration(); // An existing installation can lack the key.
        var plugin = mock(JavaPlugin.class);
        var server = mock(Server.class);
        var scheduler = mock(BukkitScheduler.class);
        var first = mock(BukkitTask.class);
        var second = mock(BukkitTask.class);
        when(plugin.getConfig()).thenReturn(config);
        when(plugin.getServer()).thenReturn(server);
        when(server.getScheduler()).thenReturn(scheduler);
        when(scheduler.runTaskTimer(eq(plugin), any(Runnable.class), eq(6000L), eq(6000L)))
                .thenReturn(first, second);
        var module = new EndCityShulkers(plugin);
        module.restart();
        verifyNoInteractions(scheduler);
        config.set(OPTION, true);
        module.restart();
        module.restart();
        verify(first).cancel();
        verifyNoInteractions(second);
        config.set(OPTION, false);
        module.restart();
        module.stop();
        verify(second).cancel();
        verify(scheduler, times(2)).runTaskTimer(eq(plugin), any(Runnable.class), eq(6000L), eq(6000L));
    }

    private static class Room {
        final World world = mock(World.class);
        final Chunk chunk = mock(Chunk.class);
        final GeneratedStructure city = mock(GeneratedStructure.class);
        final EndCityShulkers module = new EndCityShulkers(mock(JavaPlugin.class));
        final Location visitor = new Location(world, 0.5, 65, -16.5);
        final Location spot = new Location(world, 32.5, 65, -16.5);
        final Block air = mock(Block.class);
        final Block floor = mock(Block.class);

        final List<StructurePiece> pieces = new ArrayList<>();
        final List<Shulker> residents = new ArrayList<>();

        Room() {
            when(city.getPieces()).thenReturn(pieces);
            when(world.isChunkLoaded(2, -2)).thenReturn(true);
            when(world.getChunkAt(2, -2)).thenReturn(chunk);
            when(chunk.isEntitiesLoaded()).thenReturn(true);
            when(chunk.getEntities()).thenAnswer(call -> residents.stream()
                    .filter(s -> (s.getLocation().getBlockX() >> 4) == 2 && (s.getLocation().getBlockZ() >> 4) == -2)
                    .toArray(Entity[]::new));
            when(world.getMaxHeight()).thenReturn(256);
            var border = mock(WorldBorder.class);
            when(world.getWorldBorder()).thenReturn(border);
            when(border.isInside(any(Location.class))).thenReturn(true);
            var airType = mock(Material.class);
            when(airType.isAir()).thenReturn(true);
            when(air.getType()).thenReturn(airType);
            when(floor.getType()).thenReturn(Material.PURPUR_BLOCK);
            when(world.getNearbyEntities(any(Location.class), eq(4.0), eq(4.0), eq(4.0), any())).thenAnswer(call -> {
                Predicate<? super Entity> filter = call.getArgument(4);
                return residents.stream().filter(filter).toList();
            });
            addFloor(65);
        }

        void addFloor(int feetY) {
            // Single-column pieces keep randomized sampling deterministic, even when pieces overlap.
            var piece = mock(StructurePiece.class);
            when(piece.getBoundingBox()).thenReturn(new BoundingBox(32, feetY - 1, -17, 32, feetY, -17));
            pieces.add(piece);
            when(world.getBlockAt(32, feetY - 1, -17)).thenReturn(floor);
            when(world.getBlockAt(32, feetY, -17)).thenReturn(air);
            when(world.getBlockAt(32, feetY + 1, -17)).thenReturn(air);
        }

        void addResident(double x, double y, double z, boolean dead) {
            var resident = mock(Shulker.class);
            when(resident.getLocation()).thenReturn(new Location(world, x, y, z));
            when(resident.isDead()).thenReturn(dead);
            residents.add(resident);
        }

        void fillChunk(int count) {
            // High floors are in the candidate's chunk but outside the sampled structure piece and spacing radius.
            for (int i = 0; i < count; i++) addResident(39.5, 140 + i, -23.5, false);
        }

        void attempt() { module.replenish(world, city, List.of(visitor)); }
        void verifyNoSpawn() { verify(world, never()).spawn(any(), eq(Shulker.class), any(SpawnReason.class)); }
    }

    @Test void suitableClearedPieceMakesOneNaturalSpawnAttempt() {
        var room = new Room();
        room.attempt();
        verify(room.world).spawn(room.spot, Shulker.class, SpawnReason.NATURAL);
    }

    @Test void targetChunkMustBeLoadedWithEntitiesReady() {
        var room = new Room();
        when(room.world.isChunkLoaded(2, -2)).thenReturn(false);
        room.attempt();
        verify(room.world, never()).getChunkAt(anyInt(), anyInt());
        when(room.world.isChunkLoaded(2, -2)).thenReturn(true);
        when(room.chunk.isEntitiesLoaded()).thenReturn(false);
        room.attempt();
        verify(room.world, never()).getBlockAt(anyInt(), anyInt(), anyInt());
        room.verifyNoSpawn();
    }

    @Test void livingShulkerJustAcrossTheChunkEdgeBlocksANearbySpot() {
        var room = new Room();
        room.addResident(31.5, 65, -16.5, false);
        room.attempt();
        room.verifyNoSpawn();
    }

    @Test void fourBlockVerticalSeparationAndSufficientDiagonalSpacingQualify() {
        var room = new Room();
        room.addResident(32.5, 69, -16.5, false);
        room.addResident(35.5, 68, -16.5, false);
        room.addResident(32.5, 67, -16.5, true);
        room.attempt();
        verify(room.world).spawn(room.spot, Shulker.class, SpawnReason.NATURAL);
    }

    @Test void fullOrOverfullChunkWaitsUntilItsLivePopulationDropsBelowTheLimit() {
        var room = new Room();
        room.fillChunk(9);
        room.attempt();
        room.residents.removeLast();
        room.attempt();
        room.verifyNoSpawn();
        room.residents.removeLast();
        room.addResident(39.5, 160, -23.5, true);
        room.addResident(31.5, 150, -23.5, false); // Adjacent chunk.
        room.attempt();
        verify(room.world).spawn(room.spot, Shulker.class, SpawnReason.NATURAL);
    }

    @Test void aFullChunkIsCountedOncePerSurveyAndIsReconsideredNextTime() {
        var room = new Room();
        for (int y = 69; y < 100; y += 4) room.addFloor(y);
        room.fillChunk(8);
        room.attempt();
        room.verifyNoSpawn();
        verify(room.chunk).getEntities();
        room.residents.removeLast();
        room.attempt();
        verify(room.world, atLeastOnce()).spawn(any(), eq(Shulker.class), eq(SpawnReason.NATURAL));
    }

    @Test void multipleFloorAttemptsCannotOvershootTheLastChunkSlot() {
        var room = new Room();
        room.fillChunk(7);
        room.addFloor(69);
        room.addFloor(73);
        when(room.world.spawn(any(Location.class), eq(Shulker.class), eq(SpawnReason.NATURAL))).thenAnswer(call -> {
            Location where = call.getArgument(0);
            room.addResident(where.getX(), where.getY(), where.getZ(), false);
            return room.residents.getLast();
        });
        room.module.replenish(room.world, room.city, List.of(room.visitor, room.visitor.clone().add(1, 0, 0)));
        assertEquals(8, room.residents.size());
        verify(room.world).spawn(any(Location.class), eq(Shulker.class), eq(SpawnReason.NATURAL));
    }

    @Test void manyEligibleFloorsShareTheCityAttemptBudgetEvenWhenSpawnsAreVetoed() {
        var room = new Room();
        room.fillChunk(7);
        for (int y = 69; y <= 85; y += 4) room.addFloor(y);
        // No entity is added by the mocked world, as with a vetoed spawn.
        room.attempt();
        verify(room.world, times(4)).spawn(any(Location.class), eq(Shulker.class), eq(SpawnReason.NATURAL));
    }

    @Test void insufficientHeadroomOrAnotherVisitorAtTheSpotPreventsSpawn() {
        var room = new Room();
        room.module.replenish(room.world, room.city, List.of(room.visitor, room.spot));
        var ceiling = mock(Block.class);
        // A non-air block above the feet blocks the shell from opening.
        var solid = mock(Material.class);
        when(ceiling.getType()).thenReturn(solid);
        when(room.world.getBlockAt(32, 66, -17)).thenReturn(ceiling);
        room.attempt();
        room.verifyNoSpawn();
    }

    @Test void aHardCollisionInTheOpenShellBlocksSpawningEvenWhenNoLivingEntityIsNearby() {
        var room = new Room();
        var obstruction = new BoundingBox(32.25, 66.25, -16.75, 32.75, 66.75, -16.25);
        when(room.world.hasCollisionsIn(any(BoundingBox.class))).thenAnswer(call -> {
            BoundingBox shell = call.getArgument(0);
            assertTrue(shell.getMinY() > 65 && shell.getMaxY() < 67);
            return shell.overlaps(obstruction);
        });
        room.attempt();
        room.verifyNoSpawn();
    }
}
