package com.thelads.core.v26_2.speed.part;

import com.mojang.blaze3d.systems.RenderSystem;
import com.thelads.core.perf.speed.simb.Sample;
import com.thelads.core.perf.speed.simb.UnitCubes;
import com.thelads.core.v26_2.speed.part.mixin.ShapeStopInvoker;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.EmptyLevelChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Stops a particle at the same blocks, tested in the same order, as the game's collision code, which makes an iterator,
 * a cursor, a list and a shape for every particle that moves. In open air nothing is left but a few section lookups.
 * Render thread only, so the work space is shared.
 */
public final class ParticleSweep {
    public static final Sample CHECK = new Sample(512, 1024);
    private static final double FAR = 3.0E7;
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    /** At most two sections along each axis; null for only air. Bit 0 is x, bit 1 z, bit 2 y. */
    private static final LevelChunkSection[] SECTIONS = new LevelChunkSection[8];
    private static final UnitCubes CUBES = new UnitCubes();
    private static final BlockPos.MutableBlockPos POS = new BlockPos.MutableBlockPos();

    private ParticleSweep() {}

    /** @return the movement that is left, or null when the game has to work it out */
    public static Vec3 collide(CollisionContext context, Vec3 movement, AABB box, Level level) {
        if (!RenderSystem.isOnRenderThread() || !near(movement.x, movement.y, movement.z)
                || !near(box.minX, box.minY, box.minZ) || !near(box.maxX, box.maxY, box.maxZ)) return null;
        try {
            return run(context, movement, box, level);
        } finally {
            Arrays.fill(SECTIONS, null);
        }
    }

    private static boolean near(double x, double y, double z) {
        return Math.abs(x) < FAR && Math.abs(y) < FAR && Math.abs(z) < FAR; // false for NaN
    }

    private static Vec3 run(CollisionContext context, Vec3 movement, AABB box, Level level) {
        AABB sweep = box.expandTowards(movement.x, movement.y, movement.z);
        // One cell more on every side: fences and moving pistons reach out of their own cell.
        int x0 = Mth.floor(sweep.minX - 1.0E-7) - 1, x1 = Mth.floor(sweep.maxX + 1.0E-7) + 1;
        int y0 = Mth.floor(sweep.minY - 1.0E-7) - 1, y1 = Mth.floor(sweep.maxY + 1.0E-7) + 1;
        int z0 = Mth.floor(sweep.minZ - 1.0E-7) - 1, z1 = Mth.floor(sweep.maxZ + 1.0E-7) + 1;
        int sectionX = x0 >> 4, sectionY = y0 >> 4, sectionZ = z0 >> 4;
        int lastX = x1 >> 4, lastY = y1 >> 4, lastZ = z1 >> 4;
        if (lastX - sectionX > 1 || lastY - sectionY > 1 || lastZ - sectionZ > 1) return null;

        boolean anything = false;
        for (int z = sectionZ; z <= lastZ; z++) {
            for (int x = sectionX; x <= lastX; x++) {
                Object got = level.getChunkForCollisions(x, z);
                if (got == null) continue; // not loaded: the game skips it too
                if (got.getClass() != LevelChunk.class && got.getClass() != EmptyLevelChunk.class) return null;
                LevelChunk chunk = (LevelChunk) got;
                LevelChunkSection[] column = chunk.getSections();
                for (int y = sectionY; y <= lastY; y++) {
                    int index = chunk.getSectionIndexFromSectionY(y);
                    if (index < 0 || index >= column.length || column[index].hasOnlyAir()) continue;
                    SECTIONS[y - sectionY << 2 | z - sectionZ << 1 | x - sectionX] = column[index];
                    anything = true;
                }
            }
        }
        if (!anything) return movement;

        CUBES.clear();
        List<VoxelShape> shapes = null; // stays null while only full cubes are in the way
        VoxelShape sweepShape = null;
        VoxelShape full = Shapes.block();
        for (int z = z0; z <= z1; z++) {
            int edgeZ = z == z0 || z == z1 ? 1 : 0;
            for (int y = y0; y <= y1; y++) {
                int edgeYZ = y == y0 || y == y1 ? edgeZ + 1 : edgeZ;
                int row = (y >> 4) - sectionY << 2 | (z >> 4) - sectionZ << 1;
                LevelChunkSection west = SECTIONS[row], east = SECTIONS[row | 1];
                if (west == null && east == null) continue;
                for (int x = x0; x <= x1; x++) {
                    int edges = x == x0 || x == x1 ? edgeYZ + 1 : edgeYZ;
                    if (edges == 3) continue;
                    LevelChunkSection section = x >> 4 == sectionX ? west : east;
                    if (section == null) continue;
                    BlockState state = section.getBlockState(x & 15, y & 15, z & 15);
                    if (state == AIR || edges == 1 && !state.hasLargeCollisionShape() || edges == 2 && !state.is(Blocks.MOVING_PISTON)) continue;
                    VoxelShape shape = context.getCollisionShape(state, level, POS.set(x, y, z));
                    if (shape == full) {
                        if (!sweep.intersects(x, y, z, x + 1.0, y + 1.0, z + 1.0)) continue;
                        if (shapes == null) {
                            CUBES.add(x, y, z);
                        } else {
                            shapes.add(full.move(POS));
                        }
                        continue;
                    }
                    if (shape.isEmpty()) continue;
                    shape = shape.move(POS);
                    if (sweepShape == null) sweepShape = Shapes.create(sweep);
                    if (!Shapes.joinIsNotEmpty(shape, sweepShape, BooleanOp.AND)) continue;
                    if (shapes == null) {
                        shapes = new ArrayList<>(CUBES.count() + 8);
                        for (int i = 0; i < CUBES.count(); i++) {
                            shapes.add(full.move(new BlockPos(CUBES.get(i, 0), CUBES.get(i, 1), CUBES.get(i, 2))));
                        }
                    }
                    shapes.add(shape);
                }
            }
        }
        if (shapes != null) return ShapeStopInvoker.lads$speed$part$collideWithShapes(movement, box, shapes);
        if (CUBES.count() == 0) return movement;
        CUBES.stop(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ, movement.x, movement.y, movement.z);
        return new Vec3(CUBES.left[0], CUBES.left[1], CUBES.left[2]);
    }

    /** Equal to the last bit. */
    public static boolean same(Vec3 a, Vec3 b) {
        return Double.doubleToRawLongBits(a.x) == Double.doubleToRawLongBits(b.x)
                && Double.doubleToRawLongBits(a.y) == Double.doubleToRawLongBits(b.y)
                && Double.doubleToRawLongBits(a.z) == Double.doubleToRawLongBits(b.z);
    }
}
