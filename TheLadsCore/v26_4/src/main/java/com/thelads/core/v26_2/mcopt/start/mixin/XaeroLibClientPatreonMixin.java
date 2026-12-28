package com.thelads.core.v26_2.mcopt.start.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.v26_2.mcopt.start.StartMixinPlugin;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * XaeroLib's Patreon web read, started during mod init, moves off the main thread. checkPatreon is synchronized and runs
 * once: the Minimap / World Map calls on the first client tick still wait for it before they read the result.
 */
@Pseudo
@Mixin(targets = "xaero.lib.client.XaeroLibClient", remap = false)
public class XaeroLibClientPatreonMixin {
    @Unique
    private static final boolean LADS$PATREON_ASYNC =
            Boolean.parseBoolean(System.getProperty("lads.xaeroPatreonAsync", "true"));

    @WrapOperation(method = "load", require = 0,
            at = @At(value = "INVOKE", target = "Lxaero/lib/patreon/Patreon;checkPatreon()V"))
    private void lads$checkPatreonInBackground(Operation<Void> original) {
        if (LADS$PATREON_ASYNC) {
            try { // loads Patreon now, which is when its widget hook lands or does not
                Class.forName("xaero.lib.patreon.Patreon", false, getClass().getClassLoader());
            } catch (Throwable ignored) {
            }
        }
        if (!LADS$PATREON_ASYNC || !StartMixinPlugin.widgetHook) {
            original.call();
            return;
        }
        Thread thread = new Thread(() -> {
            try {
                original.call();
            } catch (Throwable t) {
                LoggerFactory.getLogger("Lads").warn("Xaero Patreon check failed", t);
            }
        }, "Lads-XaeroPatreon");
        thread.setDaemon(true);
        thread.start();
    }
}
