package com.thelads.core.v26_2.mcopt.start.mixin;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Sodium Extra rewrites its config with a forced disk flush on every start, also when nothing changed. */
@Pseudo
@Mixin(targets = "me.flashyreese.mods.sodiumextra.client.config.ConfigFileIO", remap = false)
public class SodiumExtraConfigWriteMixin {
    @Unique
    private static final boolean LADS$FLUSH_SKIP =
            Boolean.parseBoolean(System.getProperty("lads.configFlushSkip", "true"));

    @Inject(method = "writeBytesAtomically", at = @At("HEAD"), cancellable = true, require = 0)
    private static void lads$skipUnchangedWrite(Path target, byte[] bytes, CallbackInfo ci) {
        if (!LADS$FLUSH_SKIP) return;
        try {
            if (Files.isRegularFile(target) && Files.size(target) == bytes.length
                    && Arrays.equals(Files.readAllBytes(target), bytes)) {
                ci.cancel();
            }
        } catch (IOException ignored) {
            // unreadable: let Sodium Extra write it as before
        }
    }
}
