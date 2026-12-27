package com.thelads.core.v1_21_1.world.mixin;

import com.thelads.core.perf.LightPollBudget;
import com.thelads.core.v1_21_1.perf.JoinSmooth121;
import java.util.Deque;
import net.minecraft.client.multiplayer.ClientLevel;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Port of 26.x budgeted light polling to 1.21.1: replaces vanilla's fixed
 * {@code size < 1000 ? max(10, size / 10) : size} light-update drain in {@link ClientLevel#pollLightUpdates()}
 * with a {@link System#nanoTime()}-budgeted drain (default 2.5 ms, floor 10, full flush at {@code >= 1000}).
 *
 * <p>During the 20s post-join window ({@link JoinSmooth121#inJoinWindow()}), initial chunk bursts that exceed
 * 1000 queued updates (up to 16000) are drained with a bounded 4 ms budget (floor 40) instead of freezing
 * a single frame on join. Client-internal only.
 *
 * <p>Kill switch: {@code -Dlads.budgetedLightPoll=false}.
 */
@Mixin(ClientLevel.class)
public abstract class ClientLevelLightPollMixin121 {
    @Shadow @Final private Deque<Runnable> lightUpdateQueue;

    @Unique private static final boolean LADS$LOG = Boolean.getBoolean("lads.logLightPoll");
    @Unique private static boolean lads$loggedInit;

    @Inject(method = "pollLightUpdates", at = @At("HEAD"), cancellable = true)
    private void lads$budgetedPollLightUpdates(CallbackInfo ci) {
        if (!LightPollBudget.isEnabled()) return;
        int before = this.lightUpdateQueue.size();
        if (before == 0) {
            ci.cancel();
            return;
        }
        int ran;
        if (before >= LightPollBudget.VANILLA_FLUSH_THRESHOLD
                && before < JoinSmooth121.JOIN_LIGHT_HARD_CAP
                && JoinSmooth121.inJoinWindow()) {
            ran = lads$drainJoinBurst(this.lightUpdateQueue, before);
        } else {
            ran = LightPollBudget.drain(this.lightUpdateQueue);
        }
        if (LADS$LOG && (!lads$loggedInit || before >= 20)) {
            lads$loggedInit = true;
            LoggerFactory.getLogger("TheLadsCore").info(
                "[Lads] budgetedLightPoll drained={}/{} remaining={} joinWindow={}",
                ran, before, this.lightUpdateQueue.size(), JoinSmooth121.inJoinWindow()
            );
        }
        ci.cancel();
    }

    @Unique
    private static int lads$drainJoinBurst(Deque<Runnable> queue, int size) {
        int floor = Math.min(size, JoinSmooth121.JOIN_LIGHT_MIN_FLOOR);
        long deadline = System.nanoTime() + JoinSmooth121.JOIN_LIGHT_BUDGET_NANOS;
        int ran = 0;
        while (ran < size) {
            if (ran >= floor && (ran & 3) == 0 && System.nanoTime() >= deadline) {
                break;
            }
            Runnable task = queue.poll();
            if (task == null) break;
            task.run();
            ran++;
        }
        return ran;
    }
}
