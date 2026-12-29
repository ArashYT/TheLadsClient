package com.thelads.core.v26_2.mcopt.io.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.nio.channels.FileChannel;
import net.minecraft.util.DirectoryLock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** The OS file lock is what protects a world; session.lock's 3 marker bytes are never read back, so they need no forced flush. */
@Mixin(DirectoryLock.class)
abstract class DirectoryLockNoSyncMixin {
    @Unique
    private static final boolean LADS$SESSION_LOCK_NO_SYNC =
            Boolean.parseBoolean(System.getProperty("lads.sessionLockNoSync", "true"));

    @WrapOperation(method = "create", at = @At(value = "INVOKE", target = "Ljava/nio/channels/FileChannel;force(Z)V"))
    private static void lads$skipMarkerFlush(FileChannel channel, boolean metaData, Operation<Void> original) {
        if (!LADS$SESSION_LOCK_NO_SYNC) original.call(channel, metaData);
    }
}
