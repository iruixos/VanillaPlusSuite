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

    private State owned(int faces) { return new State(faces, 0, false); }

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
                var first = apply(fence, owned(0), mixed, 0, 0, true);
                int added = mixed & ~initial;
                assertEquals(new Result(owned(added), added != 0), first);
                for (int i = 0; i < 4; i++) {
                    assertEquals(((initial | mixed) & 1 << i) != 0, present.contains(SIDES.get(i)));
                }
                assertEquals(new Result(owned(added), false), apply(fence, owned(added), mixed, 0, 0, true));
                assertEquals(new Result(owned(0), added != 0), apply(fence, owned(added), mixed, 0, 0, false));
                assertEquals(before, present);
            }
        }
        verify(fence, never()).setWaterlogged(anyBoolean());
    }

    @Test void whenOffAnOrdinaryFenceIsNeverChanged() {
        assertEquals(new Result(owned(0), false), apply(fence, owned(0), 15, 0, 0, false));
        verifyNoInteractions(fence);
    }

    @Test void airClearsOnlyOurOwnFaceAndVanillaKeepsTheLogConnection() {
        present.add(WEST);
        var joined = apply(fence, owned(0), 7, 0, 0, true);
        assertEquals(7, joined.state().added());
        // North is air, east is now a log, south remains a wall, west was already connected.
        assertEquals(new Result(owned(4), true), apply(fence, joined.state(), 4, 1, 0, true));
        assertEquals(EnumSet.of(EAST, SOUTH, WEST), present);
        assertEquals(new Result(owned(0), true), apply(fence, owned(4), 4, 0, 0, false));
        assertEquals(EnumSet.of(EAST, WEST), present);
    }

    @Test void repairsOnlyTheFaceLostToPhysics() {
        present.add(NORTH);
        assertEquals(new Result(owned(3), true), apply(fence, owned(3), 3, 0, 0, true));
        verify(fence, times(1)).setFace(EAST, true);
        verify(fence, times(1)).setFace(any(), anyBoolean());
    }

    @Test void waitsForMissingNeighbourBeforeUndoingAcrossChunkBoundary() {
        present.add(NORTH);
        assertEquals(new Result(owned(1), false), apply(fence, owned(1), 0, 0, 1, false));
        assertEquals(EnumSet.of(NORTH), present);
        assertEquals(new Result(owned(0), true), apply(fence, owned(1), 1, 0, 0, false));
        assertTrue(present.isEmpty());
    }

    @Test void oneToggleDisconnectsAllWallsAndPreservesEveryUnrelatedFace() {
        for (int initial = 0; initial < 16; initial++) {
            for (int walls = 1; walls < 16; walls++) {
                present.clear();
                for (int i = 0; i < 4; i++) if ((initial & 1 << i) != 0) present.add(SIDES.get(i));
                var original = present.clone();
                var connected = apply(fence, State.DEFAULT, walls, 0, 0, true).state();
                var joined = present.clone();
                var off = apply(fence, connected.toggle(), walls, 0, 0, true);
                assertEquals(new Result(new State(0, walls & initial, true), true), off);
                for (int i = 0; i < 4; i++) {
                    assertEquals(((initial & ~walls) & 1 << i) != 0, present.contains(SIDES.get(i)));
                }
                assertEquals(new Result(off.state(), false), apply(fence, off.state(), walls, 0, 0, true));
                assertEquals(new Result(connected, true), apply(fence, off.state().toggle(), walls, 0, 0, true));
                assertEquals(joined, present);
                apply(fence, connected, walls, 0, 0, false);
                assertEquals(original, present);
            }
        }
        verify(fence, never()).setWaterlogged(anyBoolean());
    }

    @Test void disablingRestoresPreExistingArmsAndRemembersTheFenceChoice() {
        present.add(EAST);
        var on = apply(fence, State.DEFAULT, 3, 0, 0, true);
        var hidden = apply(fence, on.state().toggle(), 3, 0, 0, true);
        assertTrue(present.isEmpty());
        var off = apply(fence, hidden.state(), 3, 0, 0, false);
        assertEquals(new State(0, 0, true), off.state());
        assertEquals(EnumSet.of(EAST), present);
        assertEquals(hidden, apply(fence, off.state(), 3, 0, 0, true));
        assertTrue(present.isEmpty());
    }

    @Test void newWallsStaySeparateButAReplacementLogKeepsItsVanillaJoin() {
        var detached = new State(0, 2, true);
        present.add(EAST); // A log now occupies the eastern wall position.
        var change = apply(fence, detached, 1, 0, 0, true);
        assertEquals(new State(0, 0, true), change.state());
        assertEquals(EnumSet.of(EAST), present);
        apply(fence, change.state().toggle(), 1, 0, 0, true);
        assertEquals(EnumSet.of(NORTH, EAST), present);
    }

    @Test void detachedFenceDefersBothKindsOfWorkAtAChunkSeam() {
        present.add(EAST);
        var waiting = apply(fence, new State(2, 1, true), 0, 0, 3, true);
        assertEquals(new Result(new State(2, 1, true), false), waiting);
        var unseen = apply(fence, waiting.state().toggle(), 2, 0, 1, true);
        assertEquals(new Result(new State(2, 1, false), false), unseen);
        var restored = apply(fence, unseen.state(), 3, 0, 0, true);
        assertEquals(new Result(owned(2), true), restored);
        assertEquals(EnumSet.of(EAST, NORTH), present);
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
