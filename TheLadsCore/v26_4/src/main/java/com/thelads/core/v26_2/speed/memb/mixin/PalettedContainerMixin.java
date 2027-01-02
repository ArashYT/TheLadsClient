package com.thelads.core.v26_2.speed.memb.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.memb.ContainerShared;
import com.thelads.core.v26_2.speed.memb.WriterGate;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import net.minecraft.util.ThreadingDetector;
import net.minecraft.util.ZeroBitStorage;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Every chunk section has two containers, each with its own semaphore and lock objects for noticing two writers. One
 * field does the noticing ({@link WriterGate}), and one-value containers share their empty storage.
 */
@SpeedMixin(feature = "mem.containerLocks", rivals = {"lithium", "c2me", "ferritecore", "moonrise"})
@Mixin(PalettedContainer.class)
public abstract class PalettedContainerMixin {
    @Unique private volatile Object lads$speed$memb$writer;
    @Unique private static final VarHandle lads$speed$memb$WRITER;

    static {
        try {
            lads$speed$memb$WRITER = MethodHandles.lookup().findVarHandle(PalettedContainer.class, "lads$speed$memb$writer", Object.class);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    @WrapOperation(method = "<init>*", at = @At(value = "NEW", target = "net/minecraft/util/ThreadingDetector"))
    private ThreadingDetector lads$speed$memb$noDetector(String name, Operation<ThreadingDetector> original) {
        return SpeedFeature.MEM_CONTAINER_LOCKS.on() ? ContainerShared.NO_DETECTOR : original.call(name);
    }

    @WrapOperation(method = "acquire", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/ThreadingDetector;checkAndLock()V"))
    private void lads$speed$memb$enter(ThreadingDetector detector, Operation<Void> original) {
        if (detector == ContainerShared.NO_DETECTOR) WriterGate.enter(lads$speed$memb$WRITER, this);
        else original.call(detector);
    }

    @WrapOperation(method = "release", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/ThreadingDetector;checkAndUnlock()V"))
    private void lads$speed$memb$leave(ThreadingDetector detector, Operation<Void> original) {
        if (detector == ContainerShared.NO_DETECTOR) {
            WriterGate.leave(lads$speed$memb$WRITER, this, other -> ThreadingDetector.makeThreadingException("PalettedContainer", other));
        } else {
            original.call(detector);
        }
    }

    @WrapOperation(method = "createOrReuseData", at = @At(value = "NEW", target = "net/minecraft/util/ZeroBitStorage"))
    private ZeroBitStorage lads$speed$memb$emptyData(int size, Operation<ZeroBitStorage> original) {
        ZeroBitStorage shared = SpeedFeature.MEM_CONTAINER_LOCKS.on() ? ContainerShared.empty(size) : null;
        return shared != null ? shared : original.call(size);
    }

    @WrapOperation(method = "unpack", at = @At(value = "NEW", target = "net/minecraft/util/ZeroBitStorage"))
    private static ZeroBitStorage lads$speed$memb$emptyRead(int size, Operation<ZeroBitStorage> original) {
        ZeroBitStorage shared = SpeedFeature.MEM_CONTAINER_LOCKS.on() ? ContainerShared.empty(size) : null;
        return shared != null ? shared : original.call(size);
    }
}
