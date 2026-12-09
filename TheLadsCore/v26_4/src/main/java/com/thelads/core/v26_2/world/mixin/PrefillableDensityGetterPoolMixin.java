package com.thelads.core.v26_2.world.mixin;

import com.thelads.core.v26_2.world.MaterialBufferPool26;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * B11 W3a: Routes {@code MaterialRuleContext$PrefillableDensityGetter.prefillIfNeeded}'s
 * 3D/2D {@link DensityBuffer} (e.g. OreVeinRule density &amp; richness) through {@link MaterialBufferPool26}.
 */
@Mixin(targets = "net.minecraft.world.level.levelgen.material.MaterialRuleContext$PrefillableDensityGetter")
public abstract class PrefillableDensityGetterPoolMixin {
    @Redirect(
            method = "prefillIfNeeded",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/levelgen/densityfunction/DensityBuffer;createUnpooled(I)Lnet/minecraft/world/level/levelgen/densityfunction/DensityBuffer;"))
    private DensityBuffer lads$acquirePrefillBuffer(int size) {
        return MaterialBufferPool26.acquireOrUnpooled(size);
    }
}
