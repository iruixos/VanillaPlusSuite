package com.iruixos.vanillaplussuite;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.Chunk;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.persistence.PersistentDataContainer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.bukkit.persistence.PersistentDataType.INTEGER_ARRAY;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class FenceWallJournalTest {
    private final NamespacedKey key = NamespacedKey.fromString("vanillaplussuite:fence_wall_faces");
    private final World world = mock(World.class);
    private final Chunk chunk = mock(Chunk.class);
    private final PersistentDataContainer data = mock(PersistentDataContainer.class);
    private final FenceWallJournal journal = new FenceWallJournal(key);

    @BeforeEach void setup() {
        when(world.getMinHeight()).thenReturn(-64);
        when(world.getMaxHeight()).thenReturn(320);
        when(chunk.getWorld()).thenReturn(world);
        when(chunk.getX()).thenReturn(-1);
        when(chunk.getZ()).thenReturn(1);
        when(chunk.isLoaded()).thenReturn(true);
        when(chunk.getPersistentDataContainer()).thenReturn(data);
    }

    private Block block(int x, int y, int z) {
        Block block = mock(Block.class);
        when(block.getWorld()).thenReturn(world);
        when(block.getChunk()).thenReturn(chunk);
        when(block.getX()).thenReturn(x);
        when(block.getY()).thenReturn(y);
        when(block.getZ()).thenReturn(z);
        when(chunk.getBlock(x & 15, y, z & 15)).thenReturn(block);
        when(world.getBlockAt(x, y, z)).thenReturn(block);
        return block;
    }

    @Test void packedDataSurvivesUnloadAndOfflineOptOutAtBothBuildLimits() {
        var bottom = block(-1, -64, 24);
        var top = block(-16, 319, 31);
        journal.set(bottom, 2);
        journal.set(top, 12);
        journal.set(top, 15);
        journal.flush();
        var saved = ArgumentCaptor.forClass(int[].class);
        verify(data).set(eq(key), eq(INTEGER_ARRAY), saved.capture());
        assertEquals(2, saved.getValue().length);
        journal.close(chunk);
        assertEquals(0, journal.get(bottom));

        when(data.has(key, INTEGER_ARRAY)).thenReturn(true);
        when(data.get(key, INTEGER_ARRAY)).thenReturn(saved.getValue());
        var queued = new ArrayList<Block>();
        journal.open(chunk, queued::add);
        assertEquals(2, queued.size());
        assertTrue(queued.containsAll(List.of(bottom, top)));
        assertEquals(2, journal.get(bottom));
        assertEquals(15, journal.get(top));
        journal.set(bottom, 0);
        journal.set(top, 0);
        journal.flush();
        verify(data).remove(key);
    }

    @Test void neighbouringChunkWakesOnlyPositionsOnItsSharedBorder() {
        var east = block(-1, -4, 18);
        var other = block(-7, -4, 18);
        journal.set(east, 2);
        journal.set(other, 1);
        var next = mock(Chunk.class);
        when(next.getWorld()).thenReturn(world);
        when(next.getZ()).thenReturn(1);
        when(next.getX()).thenReturn(0);
        when(next.getPersistentDataContainer()).thenReturn(mock(PersistentDataContainer.class));
        var queued = new ArrayList<Block>();
        journal.open(next, queued::add);
        assertEquals(List.of(east), queued);
        verify(world, never()).getChunkAt(anyInt(), anyInt());
    }

    @Test void anUnmarkedChunkDoesNotStartWorkOrWriteData() {
        journal.open(chunk, block -> fail("unexpected work"));
        journal.flush();
        verify(data, never()).set(any(), any(), any());
        verify(data, never()).remove(any(NamespacedKey.class));
        verify(chunk, never()).getBlock(anyInt(), anyInt(), anyInt());
    }

    @Test void corruptHeightsAreNeverReadAsBlocks() {
        when(data.has(key, INTEGER_ARRAY)).thenReturn(true);
        when(data.get(key, INTEGER_ARRAY)).thenReturn(new int[]{(320 << 12) | 1, (-65 << 12) | 15, 0});
        journal.open(chunk, block -> fail("invalid position"));
        verify(chunk, never()).getBlock(anyInt(), anyInt(), anyInt());
    }
}
