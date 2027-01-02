package com.thelads.core.v26_2.speed.simb.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.simb.ReachMark;
import java.util.function.Predicate;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Looks through the section's palette once, at the first question. Placing such a block marks the section at once; taking
 * it away does not unmark it. Marks are kept up even while the switch is off, so it can be turned on at any time.
 */
@SpeedMixin(feature = "sim.sectionMask", rivals = {"lithium", "moonrise", "c2me", "noisium"})
@Mixin(LevelChunkSection.class)
public abstract class ReachMarkMixin implements ReachMark {
    @Unique private static final int lads$speed$simb$NONE = 1, lads$speed$simb$SOME = 2;
    @Unique private static final Predicate<BlockState> lads$speed$simb$LARGE =
            state -> state.hasLargeCollisionShape() || state.is(Blocks.MOVING_PISTON);

    @Shadow @Final private PalettedContainer<BlockState> states;

    /** NONE, SOME, or a multiple of 4: not looked at yet. Each new unknown value differs, so a look at old blocks is dropped. */
    @Unique private volatile int lads$speed$simb$reach;
    @Unique private int lads$speed$simb$lastUnknown;

    @Override
    public boolean lads$speed$simb$mayReachOut() {
        int before = lads$speed$simb$reach;
        if (before == lads$speed$simb$NONE) return false;
        if (before == lads$speed$simb$SOME) return true;
        boolean some = states.maybeHas(lads$speed$simb$LARGE);
        synchronized (this) {
            if (lads$speed$simb$reach == before) lads$speed$simb$reach = some ? lads$speed$simb$SOME : lads$speed$simb$NONE;
            return some || lads$speed$simb$reach == lads$speed$simb$SOME;
        }
    }

    @Inject(method = "setBlockState(IIILnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;",
            at = @At("RETURN"))
    private void lads$speed$simb$placed(int x, int y, int z, BlockState state, boolean checkThreading, CallbackInfoReturnable<BlockState> cir) {
        if (lads$speed$simb$LARGE.test(state) && lads$speed$simb$reach != lads$speed$simb$SOME) {
            synchronized (this) {
                lads$speed$simb$reach = lads$speed$simb$SOME;
            }
        }
    }

    @Inject(method = {"recalcBlockCounts()V", "read(Lnet/minecraft/network/FriendlyByteBuf;)V"}, at = @At("RETURN"))
    private void lads$speed$simb$replaced(CallbackInfo ci) {
        synchronized (this) {
            lads$speed$simb$reach = lads$speed$simb$lastUnknown += 4;
        }
    }
}
