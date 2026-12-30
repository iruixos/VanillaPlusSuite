package com.iruixos.vanillaplussuite;

import java.util.EnumSet;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Fence;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static com.iruixos.vanillaplussuite.FenceWallShape.*;
import static org.bukkit.block.BlockFace.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class FenceWallShapeTest {
    private final Fence fence = mock(Fence.class);
    private final EnumSet<BlockFace> present = EnumSet.noneOf(BlockFace.class);

    @BeforeEach void model() {
        when(fence.hasFace(any())).thenAnswer(c -> present.contains(c.getArgument(0)));
        doAnswer(c -> {
            BlockFace side = c.getArgument(0);
            if ((boolean)c.getArgument(1)) present.add(side);
            else present.remove(side);
            return null;
        }).when(fence).setFace(any(), anyBoolean());
    }

    @Test void everyCombinationRoundTripsWithoutOwningExistingFaces() {
        for (int initial = 0; initial < 16; ++initial) {
            for (int mixed = 0; mixed < 16; ++mixed) {
                present.clear();
                for (int i = 0; i < 4; i++) if ((initial & 1 << i) != 0) present.add(SIDES.get(i));
                var before = present.clone();
                var first = apply(fence, 0, mixed, 0, 0, true);
                int added = mixed & ~initial;
                assertEquals(new Result(added, added != 0), first);
                for (int i = 0; i < 4; i++) {
                    assertEquals(((initial | mixed) & 1 << i) != 0, present.contains(SIDES.get(i)));
                }
                assertEquals(new Result(added, false), apply(fence, added, mixed, 0, 0, true));
                assertEquals(new Result(0, added != 0), apply(fence, added, mixed, 0, 0, false));
                assertEquals(before, present);
            }
        }
        verify(fence, never()).setWaterlogged(anyBoolean());
    }

    @Test void whenOffAnOrdinaryFenceIsNeverChanged() {
        assertEquals(new Result(0, false), apply(fence, 0, 15, 0, 0, false));
        verifyNoInteractions(fence);
    }

    @Test void airClearsOnlyOurOwnFaceAndVanillaKeepsTheLogConnection() {
        present.add(WEST);
        var joined = apply(fence, 0, 7, 0, 0, true);
        assertEquals(7, joined.owned());
        // North is air, east is now a log, south remains a wall, west was already connected.
        assertEquals(new Result(4, true), apply(fence, joined.owned(), 4, 1, 0, true));
        assertEquals(EnumSet.of(EAST, SOUTH, WEST), present);
        assertEquals(new Result(0, true), apply(fence, 4, 4, 0, 0, false));
        assertEquals(EnumSet.of(EAST, WEST), present);
    }

    @Test void repairsOnlyTheFaceLostToPhysics() {
        present.add(NORTH);
        assertEquals(new Result(3, true), apply(fence, 3, 3, 0, 0, true));
        verify(fence, times(1)).setFace(EAST, true);
        verify(fence, times(1)).setFace(any(), anyBoolean());
    }

    @Test void waitsForMissingNeighbourBeforeUndoingAcrossChunkBoundary() {
        present.add(NORTH);
        assertEquals(new Result(1, false), apply(fence, 1, 0, 0, 1, false));
        assertEquals(EnumSet.of(NORTH), present);
        assertEquals(new Result(0, true), apply(fence, 1, 1, 0, 0, false));
        assertTrue(present.isEmpty());
    }

    @ParameterizedTest @EnumSource(value = BlockFace.class, names = {"NORTH", "EAST", "SOUTH", "WEST"})
    void beamsMeetStraightWallsWithoutRaisingAPost(BlockFace side) {
        for (int y : new int[]{6, 12}) {
            var matrix = FenceRails.beam(side, y);
            var min = matrix.transformPosition(new Vector3f(6 / 16f, 0, 6 / 16f)).mul(16);
            var max = matrix.transformPosition(new Vector3f(10 / 16f, 1, 10 / 16f)).mul(16);
            assertEquals(y, min.y);
            assertEquals(y + 3, max.y);
            assertEquals(side == WEST ? -8 : side == EAST ? 3 : -1, min.x);
            assertEquals(side == EAST ? 8 : side == WEST ? -3 : 1, max.x);
            assertEquals(side == NORTH ? -8 : side == SOUTH ? 3 : -1, min.z);
            assertEquals(side == SOUTH ? 8 : side == NORTH ? -3 : 1, max.z);
        }
    }
}
