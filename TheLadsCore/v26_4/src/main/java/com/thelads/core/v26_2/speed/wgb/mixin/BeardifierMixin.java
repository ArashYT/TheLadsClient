package com.thelads.core.v26_2.speed.wgb.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.perf.speed.wgb.BeardSum;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.wgb.RegionFit;
import java.util.List;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/** Ground shaped around structures: every piece only at the cells it reaches, see {@link BeardSum}. */
@SpeedMixin(feature = "worldgen.region", rivals = {"c2me", "noisium", "noisiumed", "moonrise", "vmp", "lithium"})
@Mixin(Beardifier.class)
public abstract class BeardifierMixin {
    /** Only picks the cell to check; threads may lose a count. */
    @Unique private static int lads$speed$wgb$checks;

    @Shadow @Final private List<Beardifier.Rigid> pieces;
    @Shadow @Final private List<JigsawJunction> junctions;
    @Shadow @Final private BoundingBox affectedBox;

    @Shadow private float sampleValueUnchecked(int blockX, int blockY, int blockZ) { throw new AssertionError(); }

    @Shadow private static float getBuryContribution(float dx, float dy, float dz) { throw new AssertionError(); }

    @Shadow private static float getBeardContribution(int dx, int dy, int dz, int yToGround) { throw new AssertionError(); }

    @WrapMethod(method = "sampleVolume")
    private void lads$speed$wgb$sum(SamplerContext context, DensityBuffer out, DensityVolume volume, Operation<Void> original) {
        if (this.affectedBox != null && RegionFit.beard() && volume.intersects(this.affectedBox)) {
            try {
                if (this.lads$speed$wgb$add(out, volume)) return;
                throw new IllegalStateException("ground around structures differs from the game's");
            } catch (Throwable t) {
                SpeedFeature.fail(SpeedFeature.WORLDGEN_REGION, t);
            }
        }
        original.call(context, out, volume); // clears the buffer first
    }

    /** False when a checked cell is not what the game gets. */
    @Unique
    private boolean lads$speed$wgb$add(DensityBuffer out, DensityVolume volume) {
        BoundingBox area = this.affectedBox;
        int[] min = {volume.minBlockX(), volume.minBlockY(), volume.minBlockZ()};
        int[] step = {volume.stepBlockX(), volume.stepBlockY(), volume.stepBlockZ()};
        int[] stride = {volume.strideX(), volume.strideY(), volume.strideZ()};
        int[] from = {
                Math.floorDiv(Math.max(0, area.minX() - min[0]), step[0]),
                Math.floorDiv(Math.max(0, area.minY() - min[1]), step[1]),
                Math.floorDiv(Math.max(0, area.minZ() - min[2]), step[2])};
        int[] to = {
                Math.min(volume.sizeX() - 1, Math.floorDiv(area.maxX() - min[0], step[0])),
                Math.min(volume.sizeY() - 1, Math.floorDiv(area.maxY() - min[1], step[1])),
                Math.min(volume.sizeZ() - 1, Math.floorDiv(area.maxZ() - min[2], step[2]))};
        out.fill(0.0F);
        if (from[0] > to[0] || from[1] > to[1] || from[2] > to[2]) return true;
        BeardSum sum = new BeardSum(out.asArrayUnsafe(), min, step, stride, from, to,
                (dx, dy, dz) -> getBuryContribution(dx, dy, dz),
                (dx, dy, dz, toGround) -> getBeardContribution(dx, dy, dz, toGround));
        for (Beardifier.Rigid piece : this.pieces) {
            BoundingBox box = piece.box();
            TerrainAdjustment kind = piece.terrainAdjustment();
            int ground = box.minY() + piece.groundLevelDelta();
            if (kind == TerrainAdjustment.BURY) sum.bury(box.minX(), box.minZ(), box.maxX(), box.maxZ(), ground);
            else if (kind == TerrainAdjustment.BEARD_THIN) sum.beardThin(box.minX(), box.minZ(), box.maxX(), box.maxZ(), ground);
            else if (kind == TerrainAdjustment.BEARD_BOX) sum.beardBox(box.minX(), box.minZ(), box.maxX(), box.maxY(), box.maxZ(), ground);
            else if (kind == TerrainAdjustment.ENCAPSULATE) sum.encapsulate(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ());
            else if (kind != TerrainAdjustment.NONE) throw new IllegalStateException("unknown kind " + kind);
        }
        for (JigsawJunction junction : this.junctions) {
            sum.junction(junction.getSourceX(), junction.getSourceGroundY(), junction.getSourceZ());
        }
        int pick = (lads$speed$wgb$checks++ * 7919) & Integer.MAX_VALUE;
        int x = from[0] + pick % (to[0] - from[0] + 1);
        int y = from[1] + pick / 3 % (to[1] - from[1] + 1);
        int z = from[2] + pick / 7 % (to[2] - from[2] + 1);
        return out.get(volume.indexUnchecked(x, y, z)) == this.sampleValueUnchecked(volume.blockX(x), volume.blockY(y), volume.blockZ(z));
    }
}
