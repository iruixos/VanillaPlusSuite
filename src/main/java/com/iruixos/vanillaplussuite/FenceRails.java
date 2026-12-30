package com.iruixos.vanillaplussuite;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Fence;
import org.bukkit.block.data.type.Wall;
import org.bukkit.entity.BlockDisplay;
import org.joml.Matrix4f;

import static com.iruixos.vanillaplussuite.FenceWallJournal.Cell;
import static com.iruixos.vanillaplussuite.FenceWallShape.SIDES;

/**
 * Fence rails end at the block boundary. Fill the last four pixels to the
 * stone post with a non-persistent fence model. Never change the wall itself.
 */
final class FenceRails {
    private final Map<Cell, Map<Block, List<Model>>> visible = new HashMap<>();

    private record Model(Fence fence, Matrix4f transform, BlockDisplay display) {}

    void update(Block block, Wall wall, Map<BlockFace, Material> neighbours) {
        if (neighbours.isEmpty()) {
            remove(block);
            return;
        }
        var models = visible.computeIfAbsent(new Cell(block), k -> new HashMap<>())
                .computeIfAbsent(block, k -> new ArrayList<>());
        int count = 0;
        if (wall.isUp()) {
            // All matching directions share a single display. Sink the top and
            // bottom of its hidden centre post just inside the stone to avoid flicker.
            var materials = new LinkedHashMap<Material, Fence>();
            for (var side : SIDES) {
                var type = neighbours.get(side);
                if (type != null) materials.computeIfAbsent(type, t -> (Fence)t.createBlockData()).setFace(side, true);
            }
            for (var fence : materials.values()) {
                Matrix4f transform = new Matrix4f().translation(-.5f, .001f, -.5f).scale(1, .998f, 1);
                show(block, models, count++, fence, transform);
            }
        } else {
            // A straight wall has no post to conceal a fence model. Extend only
            // the 2 x 3 pixel beams to the six-pixel-wide stone, five pixels away.
            for (var side : SIDES) {
                var material = neighbours.get(side);
                if (material == null) continue;
                Fence post = (Fence)material.createBlockData();
                show(block, models, count++, post, beam(side, 6));
                show(block, models, count++, post, beam(side, 12));
            }
        }
        while (models.size() > count) models.removeLast().display.remove();
    }

    static Matrix4f beam(BlockFace face, int y) {
        int dx = face.getModX(), dz = face.getModZ();
        // The model of an isolated fence post is 4 x 16 x 4 pixels.
        return new Matrix4f().translation(dx * 5.5f / 16, y / 16f, dz * 5.5f / 16)
                .scale(dx == 0 ? .5f : 1.25f, 3 / 16f, dz == 0 ? .5f : 1.25f)
                .translate(-.5f, 0, -.5f);
    }

    private static void show(Block wall, List<Model> models, int index, Fence data, Matrix4f transform) {
        var previous = index < models.size() ? models.get(index) : null;
        BlockDisplay display;
        if (previous != null && previous.display.isValid()) {
            if (previous.fence.equals(data) && previous.transform.equals(transform)) return;
            display = previous.display;
            display.setBlock(data);
            display.setTransformationMatrix(transform);
        } else {
            display = wall.getWorld().spawn(wall.getLocation().add(.5, 0, .5), BlockDisplay.class, entity -> {
                entity.setPersistent(false);
                entity.setGravity(false);
                entity.setInvulnerable(true);
                entity.setShadowRadius(0);
                entity.setDisplayWidth(1);
                entity.setDisplayHeight(1);
                entity.setBlock(data);
                entity.setTransformationMatrix(transform);
            });
        }
        var next = new Model(data, transform, display);
        if (previous == null) models.add(next);
        else models.set(index, next);
    }

    void remove(Block block) {
        if (visible.isEmpty()) return;
        Cell cell = new Cell(block);
        var blocks = visible.get(cell);
        if (blocks == null) return;
        var models = blocks.remove(block);
        if (models != null) removeModels(models);
        if (blocks.isEmpty()) visible.remove(cell);
    }

    private static void removeModels(List<Model> models) {
        for (var model : models) model.display.remove();
    }

    void revisit(Consumer<Block> queue) {
        for (var blocks : visible.values()) blocks.keySet().forEach(queue);
    }

    void close(Chunk chunk) {
        var blocks = visible.remove(new Cell(chunk));
        if (blocks != null) blocks.values().forEach(FenceRails::removeModels);
    }

    void close(World world) {
        visible.entrySet().removeIf(entry -> {
            if (entry.getKey().world() != world) return false;
            entry.getValue().values().forEach(FenceRails::removeModels);
            return true;
        });
    }

    void clear() {
        for (var blocks : visible.values()) blocks.values().forEach(FenceRails::removeModels);
        visible.clear();
    }
}
