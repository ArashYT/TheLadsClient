package com.thelads.core.v26_2.speed.frame;

import net.minecraft.client.renderer.Projection;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Method by vancevoj (Antimatter), rebuilt for Lads. The game asks for the fluid at the camera and at five points on the near
 * plane. When no block those points can lie in (nearly always a single one) holds a fluid or powder snow, the answer is known.
 */
public final class ClearAir {
    private static final BlockPos.MutableBlockPos POS = new BlockPos.MutableBlockPos();

    private ClearAir() {}

    /** True when the camera surely sees through air; false means the game has to look itself. Render thread. */
    public static boolean around(Level level, Vec3 camera, Projection projection, int fov) {
        double near = Math.abs(projection.zNear());
        double up = Math.abs(Math.tan(fov * 0.017453292F / 2.0)) * near;
        double side = up * projection.width() / projection.height();
        double reach = Math.sqrt(near * near + up * up + side * side) * 1.01 + 1.0E-4; // the farthest corner, and a little
        if (!(reach < 1.0)) return false; // also not a number
        int x1 = Mth.floor(camera.x + reach), y1 = Mth.floor(camera.y + reach), z1 = Mth.floor(camera.z + reach);
        for (int x = Mth.floor(camera.x - reach); x <= x1; x++) {
            for (int z = Mth.floor(camera.z - reach); z <= z1; z++) {
                for (int y = Mth.floor(camera.y - reach); y <= y1; y++) {
                    BlockState state = level.getBlockState(POS.set(x, y, z));
                    if (!state.getFluidState().isEmpty() || state.is(Blocks.POWDER_SNOW)) return false;
                }
            }
        }
        return true;
    }
}
