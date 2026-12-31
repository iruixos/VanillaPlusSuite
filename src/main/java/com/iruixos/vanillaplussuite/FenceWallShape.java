package com.iruixos.vanillaplussuite;

import java.util.List;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Fence;

import static org.bukkit.block.BlockFace.*;

/** The order of these four bits is part of the chunk journal format. */
final class FenceWallShape {
    static final List<BlockFace> SIDES = List.of(NORTH, EAST, SOUTH, WEST);
    private FenceWallShape() {}

    // A player can also detach a face placed by a map maker. Remember it separately
    // so reconnecting or disabling never transfers its ownership to the suite.
    record State(int added, int hidden, boolean detached) {
        static final State DEFAULT = new State(0, 0, false);

        boolean hasChanges() { return (added | hidden) != 0; }

        State toggle() {
            return new State(added, hidden, !detached);
        }
    }

    record Result(State state, boolean changed) {}

    /**
     * Retain both kinds of changes at unloaded seams. A replacement log, gate
     * or other ordinary neighbour gets vanilla's own result.
     */
    static Result apply(Fence fence, State previous, int walls, int air, int unloaded, boolean enabled) {
        if (!enabled && !previous.hasChanges()) return new Result(previous, false);
        int added = previous.added & unloaded;
        int hidden = previous.hidden & unloaded;
        boolean changed = false;
        for (int i = 0; i < SIDES.size(); i++) {
            BlockFace side = SIDES.get(i);
            int bit = 1 << i;
            if ((walls & bit) != 0) {
                boolean present = fence.hasFace(side);
                boolean original = (previous.hidden & bit) != 0 || (present && (previous.added & bit) == 0);
                boolean wanted = enabled ? !previous.detached : original;
                if (wanted && !original) added |= bit;
                if (!wanted && original) hidden |= bit;
                if (present != wanted) {
                    fence.setFace(side, wanted);
                    changed = true;
                }
            } else if ((previous.added & bit & air) != 0 && fence.hasFace(side)) {
                fence.setFace(side, false);
                changed = true;
            }
        }
        return new Result(new State(added, hidden, previous.detached), changed);
    }
}
