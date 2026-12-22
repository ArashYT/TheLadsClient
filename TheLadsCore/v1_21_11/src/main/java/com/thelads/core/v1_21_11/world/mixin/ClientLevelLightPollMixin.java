package com.thelads.core.v1_21_11.world.mixin;

import com.thelads.core.perf.LightPollBudget;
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
 * Replaces vanilla's fixed {@code size < 1000 ? max(10, size / 10) : size} light-update drain in
 * {@link ClientLevel#pollLightUpdates()} with a {@link System#nanoTime()}-budgeted drain (default
 * 2.5 ms, floor 10, full flush at {@code >= 1000}). Client-internal only.
 *
 * <p>Kill switch: {@code -Dlads.budgetedLightPoll=false}.
 */
@Mixin(ClientLevel.class)
public abstract class ClientLevelLightPollMixin {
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
        int ran = LightPollBudget.drain(this.lightUpdateQueue);
        if (LADS$LOG && (!lads$loggedInit || before >= 20)) {
            lads$loggedInit = true;
            LoggerFactory.getLogger("TheLadsCore").info(
                "[Lads] budgetedLightPoll drained={}/{} remaining={}",
                ran, before, this.lightUpdateQueue.size()
            );
        }
        ci.cancel();
    }
}
