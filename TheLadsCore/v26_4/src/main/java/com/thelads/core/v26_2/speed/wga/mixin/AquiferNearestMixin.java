package com.thelads.core.v26_2.speed.wga.mixin;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.perf.speed.wga.NearestCentres;
import com.thelads.core.v26_2.speed.SpeedMixin;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.NoiseColumn;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import org.apache.commons.lang3.mutable.MutableDouble;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Method by vancevoj (Antimatter), rebuilt for Lads. For every open block below the ground the game measures its distance to
 * twelve water-pocket centres, looking all twelve up again each time. Blocks come in columns, so here the twelve stay at hand
 * for the twelve blocks of a row ({@link NearestCentres}) and the third and fourth are only searched when they can matter.
 *
 * <p>Takes over where the game starts its search: solid blocks, blocks above the pockets and the deep lava never get here.
 * What a pocket holds and the pressure between two of them stay the game's own methods.
 */
@SpeedMixin(feature = "worldgen.aquifer", rivals = {"c2me", "noisium", "lithium"})
@Mixin(Aquifer.NoiseBasedAquifer.class)
abstract class AquiferNearestMixin {
    /** One answer in this many is compared with the game's. */
    @Unique private static final int lads$speed$wga$CHECK_EVERY = 1024;
    /** From this difference of squared distances on, the second centre no longer matters (the game's similarity is 0). */
    @Unique private static final int lads$speed$wga$APART = 25;
    /** Up to this difference water may still flow between two pockets (the game's similarity of 10² and 12²). */
    @Unique private static final int lads$speed$wga$FLOWS = 12 * 12 - 10 * 10;

    @Shadow @Final private PositionalRandomFactory positionalRandomFactory;
    @Shadow @Final private long[] aquiferLocationCache;
    @Shadow @Final private Aquifer.FluidPicker globalFluidPicker;
    @Shadow private boolean shouldScheduleFluidUpdate;

    @Unique private NearestCentres lads$speed$wga$nearest;
    @Unique private int lads$speed$wga$answers;
    @Unique private boolean lads$speed$wga$checking;

    @Shadow
    private int getIndex(int gridX, int gridY, int gridZ) { throw new AssertionError(); }

    @Shadow
    private Aquifer.FluidStatus getAquiferStatus(int index) { throw new AssertionError(); }

    @Shadow
    private double calculatePressure(int x, int y, int z, MutableDouble noise, Aquifer.FluidStatus a, Aquifer.FluidStatus b) {
        throw new AssertionError();
    }

    @Shadow
    public abstract BlockState computeSubstance(int blockX, int blockY, int blockZ, double density);

    @Inject(
        method = "computeSubstance",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/Aquifer$NoiseBasedAquifer;gridX(I)I", ordinal = 0),
        cancellable = true
    )
    private void lads$speed$wga$search(int x, int y, int z, double density, CallbackInfoReturnable<BlockState> cir) {
        if (lads$speed$wga$checking || !SpeedFeature.WORLDGEN_AQUIFER.on() || SharedConstants.DEBUG_DISABLE_FLUID_GENERATION) return;
        try {
            BlockState mine = lads$speed$wga$answer(x, y, z, density);
            if (lads$speed$wga$answers++ % lads$speed$wga$CHECK_EVERY == 0) {
                boolean flows = shouldScheduleFluidUpdate;
                BlockState games;
                lads$speed$wga$checking = true;
                try {
                    games = computeSubstance(x, y, z, density);
                } finally {
                    lads$speed$wga$checking = false;
                }
                if (games != mine || shouldScheduleFluidUpdate != flows) {
                    SpeedFeature.fail(SpeedFeature.WORLDGEN_AQUIFER, new IllegalStateException(
                        "at " + x + " " + y + " " + z + " got " + mine + "/" + flows + ", the game " + games + "/" + shouldScheduleFluidUpdate));
                }
                mine = games;
            }
            cir.setReturnValue(mine);
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.WORLDGEN_AQUIFER, t);
        }
    }

    @Unique
    private BlockState lads$speed$wga$answer(int x, int y, int z, double density) {
        NearestCentres near = lads$speed$wga$nearest;
        if (near == null) near = lads$speed$wga$nearest = new NearestCentres();
        if (!near.holds(x, y, z)) lads$speed$wga$lookUp(near, x, y, z);
        near.findTwo(y);

        int apart12 = near.distance2() - near.distance1();
        Aquifer.FluidStatus one = getAquiferStatus(near.slot1());
        BlockState fluid = one.at(y);
        if (apart12 >= lads$speed$wga$APART) {
            shouldScheduleFluidUpdate = apart12 <= lads$speed$wga$FLOWS && !one.equals(getAquiferStatus(near.slot2()));
            return fluid;
        }
        if (fluid.is(Blocks.WATER) && globalFluidPicker.computeFluid(x, y - 1, z).at(y - 1).is(Blocks.LAVA)) {
            shouldScheduleFluidUpdate = true;
            return fluid;
        }

        // from here on every number is worked out with the same operations in the same order as the game's
        MutableDouble noise = new MutableDouble(Double.NaN);
        Aquifer.FluidStatus two = getAquiferStatus(near.slot2());
        double alike12 = lads$speed$wga$alike(apart12);
        if (density + alike12 * calculatePressure(x, y, z, noise, one, two) > 0.0) return lads$speed$wga$solid();

        near.findRest();
        int apart13 = near.distance3() - near.distance1();
        int apart23 = near.distance3() - near.distance2();
        Aquifer.FluidStatus three = null;
        if (apart23 <= lads$speed$wga$FLOWS) three = getAquiferStatus(near.slot3());
        if (apart13 < lads$speed$wga$APART
            && density + alike12 * lads$speed$wga$alike(apart13) * calculatePressure(x, y, z, noise, one, three) > 0.0) {
            return lads$speed$wga$solid();
        }
        if (apart23 < lads$speed$wga$APART
            && density + alike12 * lads$speed$wga$alike(apart23) * calculatePressure(x, y, z, noise, two, three) > 0.0) {
            return lads$speed$wga$solid();
        }

        boolean near13 = apart13 <= lads$speed$wga$FLOWS;
        shouldScheduleFluidUpdate = !one.equals(two)
            || apart23 <= lads$speed$wga$FLOWS && !two.equals(three)
            || near13 && !one.equals(three)
            || near13 && near.distance4() - near.distance1() <= lads$speed$wga$FLOWS && !one.equals(getAquiferStatus(near.slot4()));
        return fluid;
    }

    @Unique
    private BlockState lads$speed$wga$solid() {
        shouldScheduleFluidUpdate = false;
        return NoiseColumn.SOLID;
    }

    @Unique
    private static double lads$speed$wga$alike(int apart) { return 1.0 - apart / 25.0; }

    /** Puts the twelve centres around a block into {@code near}, rolling those nobody asked for yet just like the game. */
    @Unique
    private void lads$speed$wga$lookUp(NearestCentres near, int x, int y, int z) {
        int gridX = x - 5 >> 4;
        int gridY = Math.floorDiv(y + 1, NearestCentres.ROW);
        int gridZ = z - 5 >> 4;
        near.start(x, z, gridY * NearestCentres.ROW);
        for (int cx = gridX; cx <= gridX + 1; cx++) {
            for (int cy = gridY - 1; cy <= gridY + 1; cy++) {
                for (int cz = gridZ; cz <= gridZ + 1; cz++) {
                    int slot = getIndex(cx, cy, cz);
                    long centre = aquiferLocationCache[slot];
                    if (centre == Long.MAX_VALUE) {
                        RandomSource random = positionalRandomFactory.at(cx, cy, cz);
                        int px = (cx << 4) + random.nextInt(10);
                        int py = cy * 12 + random.nextInt(9);
                        int pz = (cz << 4) + random.nextInt(10);
                        centre = aquiferLocationCache[slot] = BlockPos.asLong(px, py, pz);
                    }
                    near.add(slot, BlockPos.getX(centre), BlockPos.getY(centre), BlockPos.getZ(centre));
                }
            }
        }
    }
}
