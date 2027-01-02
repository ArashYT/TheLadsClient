package com.thelads.core.v26_2.speed.memb.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.datafixers.DSL;
import com.mojang.datafixers.DataFixer;
import com.mojang.datafixers.DataFixerBuilder;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.memb.LazyFixers;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.filefix.FileFixerUpper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The converters for old data are not built at start, see {@link LazyFixers}. */
@SpeedMixin(feature = "mem.fixers", rivals = {"lazydfu", "modernfix", "smoothboot", "datafixerslayer", "dfuoptimizer"})
@Mixin(DataFixers.class)
public abstract class DataFixersMixin {
    @WrapOperation(method = "<clinit>", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/util/datafix/DataFixers;addFixers(Lcom/mojang/datafixers/DataFixerBuilder;Lnet/minecraft/util/filefix/FileFixerUpper$Builder;)V"))
    private static void lads$speed$memb$later(DataFixerBuilder builder, FileFixerUpper.Builder files, Operation<Void> original) {
        if (SpeedFeature.MEM_FIXERS.on()) LazyFixers.markDeferred();
        else original.call(builder, files);
    }

    @Inject(method = "getDataFixer", at = @At("HEAD"), cancellable = true, require = 1)
    private static void lads$speed$memb$data(CallbackInfoReturnable<DataFixer> cir) {
        if (LazyFixers.deferred()) cir.setReturnValue(LazyFixers.data());
    }

    @Inject(method = "getFileFixer", at = @At("HEAD"), cancellable = true, require = 1)
    private static void lads$speed$memb$files(CallbackInfoReturnable<FileFixerUpper> cir) {
        if (LazyFixers.deferred()) cir.setReturnValue(LazyFixers.files());
    }

    /** Warming up converters that are not built would build them. */
    @Inject(method = "optimize", at = @At("HEAD"), cancellable = true, require = 1)
    private static void lads$speed$memb$noWarmUp(Set<DSL.TypeReference> types, CallbackInfoReturnable<CompletableFuture<?>> cir) {
        if (LazyFixers.deferred()) cir.setReturnValue(CompletableFuture.completedFuture(null));
    }
}
