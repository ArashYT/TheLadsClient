package com.thelads.core.v26_2.world.mixin;

import com.thelads.core.v26_2.world.MaterialBufferPool26;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * B11 W3a: Routes {@code MaterialRuleContext.getMinSurfaceLevel}'s 2D preliminary-surface
 * {@link DensityBuffer} through {@link MaterialBufferPool26} when inside integrated-server terrain gen.
 */
@Mixin(MaterialRuleContext.class)
public abstract class MaterialRuleContextPoolMixin {
    @Redirect(
            method = "getMinSurfaceLevel",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/levelgen/densityfunction/DensityBuffer;createUnpooled(I)Lnet/minecraft/world/level/levelgen/densityfunction/DensityBuffer;"))
    private DensityBuffer lads$acquirePreliminarySurfaceBuffer(int size) {
        return MaterialBufferPool26.acquireOrUnpooled(size);
    }
}
