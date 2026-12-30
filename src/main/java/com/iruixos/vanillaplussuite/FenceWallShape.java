package com.iruixos.vanillaplussuite;

import java.util.List;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Fence;

import static org.bukkit.block.BlockFace.*;

/** The order of these four bits is part of the chunk journal format. */
final class FenceWallShape {
    static final List<BlockFace> SIDES = List.of(NORTH, EAST, SOUTH, WEST);
    private FenceWallShape() {}

    record Result(int owned, boolean changed) {}

    /**
     * Only claim faces the suite actually adds. Retain the record at unloaded seams.
     * A replacement log, gate or other ordinary neighbour gets vanilla's own result.
     */
    static Result apply(Fence fence, int owned, int walls, int air, int unloaded, boolean enabled) {
        int keep = owned & unloaded;
        boolean changed = false;
        for (int i = 0; i < SIDES.size(); i++) {
            BlockFace side = SIDES.get(i);
            int bit = 1 << i;
            if (enabled && (walls & bit) != 0) {
                if (!fence.hasFace(side)) {
                    fence.setFace(side, true);
                    changed = true;
                    keep |= bit;
                } else keep |= owned & bit;
            } else if ((owned & bit & (walls | air)) != 0 && fence.hasFace(side)) {
                fence.setFace(side, false);
                changed = true;
            }
        }
        return new Result(keep, changed);
    }
}
