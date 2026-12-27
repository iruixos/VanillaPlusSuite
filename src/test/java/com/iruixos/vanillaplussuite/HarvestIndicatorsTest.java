package com.iruixos.vanillaplussuite;

import java.util.Random;
import java.util.random.RandomGenerator;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class HarvestIndicatorsTest {
    final World world = mock(World.class);
    final Player player = mock(Player.class);
    final Block block = mock(Block.class);

    private void center(int y) {
        when(player.getWorld()).thenReturn(world);
        when(player.getLocation()).thenReturn(new Location(world, -1, y, -1));
        when(world.getMinHeight()).thenReturn(-64);
        when(world.getMaxHeight()).thenReturn(320);
        when(world.getBlockAt(anyInt(), anyInt(), anyInt())).thenReturn(block);
    }

    @Test void disabledChanceCostsNoWorldAccess() {
        new HarvestIndicators(8, 300, 0).show(player, new Random(6));
        verifyNoInteractions(player, world);
    }

    @Test void onlyWinningRollsReadTerrainAndStoneNeedsNoBlockData() {
        center(64);
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
        when(block.getType()).thenReturn(Material.STONE);
        var rng = mock(RandomGenerator.class);
        when(rng.nextDouble()).thenReturn(0.099, 0.1, 0.9, 0.0, 1.0);
        new HarvestIndicators(8, 5, 0.1).show(player, rng);
        verify(world, times(2)).getBlockAt(anyInt(), anyInt(), anyInt());
        verify(block, never()).getBlockData();
    }

    @Test void unloadedChunksAndOutOfHeightSamplesNeverReadTerrain() {
        center(-64);
        var rng = mock(RandomGenerator.class);
        // One sample below the world, followed by a valid height in an unloaded negative chunk.
        when(rng.nextInt(7)).thenReturn(0, 3);
        new HarvestIndicators(1, 2, 1).show(player, rng);
        verify(world).isChunkLoaded(-1, -1);
        verify(world, never()).getBlockAt(anyInt(), anyInt(), anyInt());
    }

    @Test void probabilitiesAndBoundsComeFromSettings() {
        var config = new YamlConfiguration();
        assertEquals(new HarvestIndicators(8, 300, .1), HarvestIndicators.read(config));
        config.set("harvest-indicators.radius", 999);
        config.set("harvest-indicators.max-blocks-per-player", 9999);
        config.set("harvest-indicators.particle-chance", -1);
        assertEquals(new HarvestIndicators(16, 1000, 0), HarvestIndicators.read(config));
    }

    @Test void matureCropsEmitAtTheSampleAndYoungCropsDoNot() {
        center(65);
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
        var crop = mock(Ageable.class);
        when(block.getType()).thenReturn(Material.WHEAT);
        when(block.getBlockData()).thenReturn(crop);
        when(crop.getAge()).thenReturn(6, 7);
        when(crop.getMaximumAge()).thenReturn(7);
        new HarvestIndicators(1, 2, 1).show(player, mock(RandomGenerator.class));
        verify(player).spawnParticle(Particle.HAPPY_VILLAGER, -1.5, 62.8, -1.5, 1, .15, .1, .15, 0);
    }
}
