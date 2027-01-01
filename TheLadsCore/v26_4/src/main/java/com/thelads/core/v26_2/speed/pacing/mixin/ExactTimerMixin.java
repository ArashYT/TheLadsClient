package com.thelads.core.v26_2.speed.pacing.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.pacing.ExactTimer;
import com.thelads.core.v26_2.speed.pacing.MotionMath;
import it.unimi.dsi.fastutil.floats.FloatUnaryOperator;
import net.minecraft.client.DeltaTracker;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/** Lends the tick remainder a finer value for one frame; the game's own is back before it counts on. */
@SpeedMixin(feature = "pacing.exactClock", rivals = {"flashback", "replaymod"})
@Mixin(DeltaTracker.Timer.class)
abstract class ExactTimerMixin implements ExactTimer {
    @Shadow private float deltaTicks;
    @Shadow private float deltaTickResidual;
    @Shadow private float realtimeDeltaTicks;
    @Shadow private long lastMs;
    @Shadow @Final private float msPerTick;
    @Shadow @Final private FloatUnaryOperator targetMsptProvider;

    /** What we lent (NaN: nothing) and the game's own value behind it. */
    @Unique private float lads$speed$pacing$lent = Float.NaN;
    @Unique private float lads$speed$pacing$own;
    @Unique private double lads$speed$pacing$lastGame = Double.NaN;
    @Unique private double lads$speed$pacing$lastReal = Double.NaN;

    @Override
    public void lads$speed$pacing$restore() {
        // Another value than ours was set since (a resumed game): that one counts.
        if (deltaTickResidual == lads$speed$pacing$lent) deltaTickResidual = lads$speed$pacing$own;
        lads$speed$pacing$lent = Float.NaN;
    }

    @Override
    public void lads$speed$pacing$showGame(double gameMs) {
        float mspt = targetMsptProvider.apply(msPerTick);
        lads$speed$pacing$own = deltaTickResidual;
        deltaTickResidual = lads$speed$pacing$lent = MotionMath.between(deltaTickResidual, gameMs - lastMs, mspt);
        deltaTicks = MotionMath.step(gameMs - lads$speed$pacing$lastGame, mspt, deltaTicks);
        lads$speed$pacing$lastGame = gameMs;
    }

    @Override
    public void lads$speed$pacing$showReal(double gameMs) {
        realtimeDeltaTicks = MotionMath.step(gameMs - lads$speed$pacing$lastReal, msPerTick, realtimeDeltaTicks);
        lads$speed$pacing$lastReal = gameMs;
    }
}
