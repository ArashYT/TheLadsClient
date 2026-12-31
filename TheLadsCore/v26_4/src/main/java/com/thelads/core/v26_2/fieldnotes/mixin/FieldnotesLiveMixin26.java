package com.thelads.core.v26_2.fieldnotes.mixin;

import java.util.Deque;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 100 Million Advancements Mod (Advancement Master) queues every advancement pop-up and replays the backlog long after it was
 * earned, each with its sound. Only the newest few stay, so a pop-up shows when you get it, and sounds cannot pile up.
 */
@Pseudo
@Mixin(targets = "dev.fieldnotes.Live", remap = false)
public abstract class FieldnotesLiveMixin26 {
    @Shadow @Final private static Deque<?> active;

    /** As many cards as vanilla has toast slots. */
    @Unique private static final int lads$CARDS = 5;
    @Unique private static final long lads$SOUND_GAP = 2_000_000_000L;
    @Unique private static long lads$lastSound;

    @Inject(method = "draw", at = @At("HEAD"), require = 0)
    private static void lads$dropBacklog(CallbackInfo ci) {
        while (active.size() > lads$CARDS) active.pollFirst();
    }

    @Inject(method = "sound", at = @At("HEAD"), cancellable = true, require = 0)
    private static void lads$oneSoundAtATime(CallbackInfo ci) {
        long now = System.nanoTime();
        if (lads$lastSound != 0 && now - lads$lastSound < lads$SOUND_GAP) ci.cancel();
        else lads$lastSound = now;
    }
}
