package com.thelads.core.v26_2.speed.simb;

import com.thelads.core.perf.speed.simb.Sample;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** "Is the head in a block?" as a plain loop; asked by every living thing in every tick. */
public final class WallScan {
    public static final Sample CHECK = new Sample(64, 1024);

    private WallScan() {}

    public static boolean inWall(Entity entity) {
        if (entity.noPhysics) return false;
        float width = entity.getBbWidth() * 0.8F;
        AABB eyes = AABB.ofSize(entity.getEyePosition(), width, 1.0E-6, width);
        int x0 = Mth.floor(eyes.minX), x1 = Mth.floor(eyes.maxX);
        int y0 = Mth.floor(eyes.minY), y1 = Mth.floor(eyes.maxY);
        int z0 = Mth.floor(eyes.minZ), z1 = Mth.floor(eyes.maxZ);
        Level level = entity.level();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        VoxelShape eyeShape = null;
        for (int z = z0; z <= z1; z++) {
            for (int y = y0; y <= y1; y++) {
                for (int x = x0; x <= x1; x++) {
                    BlockState state = level.getBlockState(pos.set(x, y, z));
                    if (state.isAir() || !state.isSuffocating(level, pos)) continue;
                    if (eyeShape == null) eyeShape = Shapes.create(eyes);
                    if (Shapes.joinIsNotEmpty(state.getCollisionShape(level, pos).move(pos), eyeShape, BooleanOp.AND)) return true;
                }
            }
        }
        return false;
    }
}
