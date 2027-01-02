package com.thelads.core.v26_2.speed.simb;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.perf.speed.simb.Sample;
import com.thelads.core.perf.speed.simb.UnitCubes;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Collects the blocks a moving box can hit, in the game's order. As long as all of them are full cubes (or there are
 * none) no shape objects are made. One object per thread.
 */
public final class BlockSweep {
    public static final Sample CHECK = new Sample(64, 1024);
    private static final ThreadLocal<BlockSweep> SWEEPS = ThreadLocal.withInitial(BlockSweep::new);
    private static final double FAR = 3.2E7;
    private static final int MOST_CELLS = 4096;

    /** Runs the game's own stop rule for shapes that are not full cubes. */
    public interface ShapeStop {
        Vec3 stop(Vec3 movement, AABB box, List<VoxelShape> shapes);
    }

    private final SectionGrid grid = new SectionGrid();
    private final UnitCubes cubes = new UnitCubes();
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private boolean busy;

    private BlockSweep() {}

    /** @return the movement that is left, or null when the game has to work it out */
    public static Vec3 collide(Entity source, Vec3 movement, AABB box, Level level, ShapeStop shapeStop) {
        if (!near(movement.x, movement.y, movement.z) || !near(box.minX, box.minY, box.minZ) || !near(box.maxX, box.maxY, box.maxZ)) return null;
        BlockSweep sweep = SWEEPS.get();
        if (sweep.busy) return null;
        sweep.busy = true;
        try {
            return sweep.run(source, movement, box, level, shapeStop);
        } finally {
            sweep.grid.clear();
            sweep.busy = false;
        }
    }

    private static boolean near(double x, double y, double z) {
        return Math.abs(x) < FAR && Math.abs(y) < FAR && Math.abs(z) < FAR; // false for NaN
    }

    private Vec3 run(Entity source, Vec3 movement, AABB box, Level level, ShapeStop shapeStop) {
        AABB sweep = box.expandTowards(movement);
        if (source != null && level.getWorldBorder().isInsideCloseToBorder(source, sweep)) return null;
        // One cell more on every side: fences and moving pistons reach out of their own cell.
        int x0 = Mth.floor(sweep.minX - 1.0E-7) - 1, x1 = Mth.floor(sweep.maxX + 1.0E-7) + 1;
        int y0 = Mth.floor(sweep.minY - 1.0E-7) - 1, y1 = Mth.floor(sweep.maxY + 1.0E-7) + 1;
        int z0 = Mth.floor(sweep.minZ - 1.0E-7) - 1, z1 = Mth.floor(sweep.maxZ + 1.0E-7) + 1;
        if (x1 < x0 || y1 < y0 || z1 < z0) return null;
        if ((double) (x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1) > MOST_CELLS) return null;
        if (!grid.fetch(level, x0, y0, z0, x1, y1, z1)) return null;
        if (grid.onlyAir()) return movement;
        int rim = SpeedFeature.SIM_SECTION_MASK.on() && !grid.mayReachOut() ? 1 : 0;

        cubes.clear();
        List<VoxelShape> shapes = null;
        CollisionContext context = null;
        VoxelShape sweepShape = null;
        VoxelShape full = Shapes.block();
        for (int z = z0 + rim; z <= z1 - rim; z++) {
            int edgeZ = z == z0 || z == z1 ? 1 : 0;
            for (int y = y0 + rim; y <= y1 - rim; y++) {
                int edgeYZ = y == y0 || y == y1 ? edgeZ + 1 : edgeZ;
                for (int x = x0 + rim; x <= x1 - rim; x++) {
                    int edges = x == x0 || x == x1 ? edgeYZ + 1 : edgeYZ;
                    if (edges == 3) continue;
                    BlockState state = grid.at(x, y, z);
                    if (state == null || edges == 1 && !state.hasLargeCollisionShape() || edges == 2 && !state.is(Blocks.MOVING_PISTON)) continue;
                    if (context == null) context = source == null ? CollisionContext.empty() : CollisionContext.of(source);
                    VoxelShape shape = context.getCollisionShape(state, level, pos.set(x, y, z));
                    if (shape == full) {
                        if (!sweep.intersects(x, y, z, x + 1.0, y + 1.0, z + 1.0)) continue;
                        if (shapes == null) {
                            cubes.add(x, y, z);
                        } else {
                            shapes.add(full.move(pos));
                        }
                        continue;
                    }
                    if (shape.isEmpty()) continue;
                    shape = shape.move(pos);
                    if (sweepShape == null) sweepShape = Shapes.create(sweep);
                    if (!Shapes.joinIsNotEmpty(shape, sweepShape, BooleanOp.AND)) continue;
                    if (shapes == null) {
                        shapes = new ArrayList<>(cubes.count() + 8);
                        for (int i = 0; i < cubes.count(); i++) {
                            shapes.add(full.move(new BlockPos(cubes.get(i, 0), cubes.get(i, 1), cubes.get(i, 2))));
                        }
                    }
                    shapes.add(shape);
                }
            }
        }
        if (shapes != null) return shapeStop.stop(movement, box, shapes);
        if (cubes.count() == 0) return movement;
        cubes.stop(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ, movement.x, movement.y, movement.z);
        return new Vec3(cubes.left[0], cubes.left[1], cubes.left[2]);
    }

    /** Equal to the last bit. */
    public static boolean same(Vec3 a, Vec3 b) {
        return Double.doubleToRawLongBits(a.x) == Double.doubleToRawLongBits(b.x)
                && Double.doubleToRawLongBits(a.y) == Double.doubleToRawLongBits(b.y)
                && Double.doubleToRawLongBits(a.z) == Double.doubleToRawLongBits(b.z);
    }
}
