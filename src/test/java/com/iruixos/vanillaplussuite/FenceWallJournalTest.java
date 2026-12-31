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

import static com.iruixos.vanillaplussuite.FenceWallShape.State;
import static org.bukkit.persistence.PersistentDataType.INTEGER_ARRAY;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.AdditionalMatchers.aryEq;
import static org.mockito.Mockito.*;

class FenceWallJournalTest {
    private final NamespacedKey key = NamespacedKey.fromString("vanillaplussuite:fence_wall_faces");
    private final NamespacedKey choices = NamespacedKey.fromString("vanillaplussuite:fence_wall_detached");
    private final World world = mock(World.class);
    private final Chunk chunk = mock(Chunk.class);
    private final PersistentDataContainer data = mock(PersistentDataContainer.class);
    private final FenceWallJournal journal = new FenceWallJournal(key, choices);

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
        journal.set(bottom, new State(2, 0, false));
        journal.set(top, new State(12, 0, false));
        journal.set(top, new State(15, 0, false));
        journal.flush();
        var saved = ArgumentCaptor.forClass(int[].class);
        verify(data).set(eq(key), eq(INTEGER_ARRAY), saved.capture());
        assertEquals(2, saved.getValue().length);
        journal.close(chunk);
        assertEquals(State.DEFAULT, journal.get(bottom));

        when(data.has(key, INTEGER_ARRAY)).thenReturn(true);
        when(data.get(key, INTEGER_ARRAY)).thenReturn(saved.getValue());
        var queued = new ArrayList<Block>();
        journal.open(chunk, queued::add);
        assertEquals(2, queued.size());
        assertTrue(queued.containsAll(List.of(bottom, top)));
        assertEquals(new State(2, 0, false), journal.get(bottom));
        assertEquals(new State(15, 0, false), journal.get(top));
        journal.set(bottom, State.DEFAULT);
        journal.set(top, State.DEFAULT);
        journal.flush();
        verify(data).remove(key);
    }

    @Test void legacyFacesAndNewChoicesRoundTripAtSignedHeights() {
        var low = block(-1, -64, 31);
        var high = block(-16, 319, 16);
        var legacy = block(-8, 0, 22);
        var hidden = new State(2, 9, true);
        var saved = new State(0, 0, true);
        int legacyEntry = ((22 & 15) << 8) | (8 << 4) | 13;
        when(data.has(key, INTEGER_ARRAY)).thenReturn(true);
        when(data.get(key, INTEGER_ARRAY)).thenReturn(new int[]{legacyEntry});
        journal.open(chunk, b -> assertSame(legacy, b));
        assertEquals(new State(13, 0, false), journal.get(legacy));
        journal.set(low, hidden);
        journal.set(high, saved);
        journal.close(chunk); // Unload before the next scheduled batch.
        assertTrue(journal.isEmpty());

        var old = ArgumentCaptor.forClass(int[].class);
        var next = ArgumentCaptor.forClass(int[].class);
        verify(data).set(eq(key), eq(INTEGER_ARRAY), old.capture());
        verify(data).set(eq(choices), eq(INTEGER_ARRAY), next.capture());
        assertEquals(2, old.getValue().length);
        assertEquals(2, next.getValue().length);
        when(data.get(key, INTEGER_ARRAY)).thenReturn(old.getValue());
        when(data.has(choices, INTEGER_ARRAY)).thenReturn(true);
        when(data.get(choices, INTEGER_ARRAY)).thenReturn(next.getValue());
        var queued = new ArrayList<Block>();
        journal.open(chunk, queued::add);
        assertEquals(3, queued.size());
        assertTrue(queued.containsAll(List.of(low, high, legacy)));
        assertEquals(hidden, journal.get(low));
        assertEquals(saved, journal.get(high));
        assertEquals(new State(13, 0, false), journal.get(legacy));
        journal.set(low, State.DEFAULT);
        journal.set(high, State.DEFAULT);
        journal.flush();
        verify(data).remove(choices);
        verify(data).set(eq(key), eq(INTEGER_ARRAY), aryEq(new int[]{legacyEntry}));
    }

    @Test void neighbouringChunkWakesOnlyPositionsOnItsSharedBorder() {
        var east = block(-1, -4, 18);
        var other = block(-7, -4, 18);
        journal.set(east, new State(2, 0, false));
        journal.set(other, new State(1, 0, false));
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
        when(data.has(choices, INTEGER_ARRAY)).thenReturn(true);
        when(data.get(choices, INTEGER_ARRAY)).thenReturn(new int[]{(320 << 13) | 16, (-65 << 13) | 31, 0});
        journal.open(chunk, block -> fail("invalid position"));
        verify(chunk, never()).getBlock(anyInt(), anyInt(), anyInt());
    }
}
