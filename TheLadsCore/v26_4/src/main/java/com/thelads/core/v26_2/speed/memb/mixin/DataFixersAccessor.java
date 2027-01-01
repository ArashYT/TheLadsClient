package com.thelads.core.v26_2.speed.memb.mixin;

import com.mojang.datafixers.DataFixerBuilder;
import com.thelads.core.v26_2.speed.SpeedMixin;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.filefix.FileFixerUpper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@SpeedMixin(feature = "mem.fixers", rivals = {"lazydfu", "modernfix", "smoothboot", "datafixerslayer", "dfuoptimizer"})
@Mixin(DataFixers.class)
public interface DataFixersAccessor {
    @Invoker("addFixers")
    static void lads$speed$memb$addFixers(DataFixerBuilder builder, FileFixerUpper.Builder files) {
        throw new AssertionError();
    }
}
