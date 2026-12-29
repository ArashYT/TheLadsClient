package com.thelads.core.v26_2.mcopt.frame.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.thelads.core.client.ParticleCore;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * ParticleLightMixin without the boxing: the last answer is kept already boxed (a new Integer only when the light changes), and
 * the value to remember arrives as a primitive instead of through a CallbackInfoReturnable.
 */
@Mixin(Particle.class)
public abstract class ParticleLightNoBoxMixin {
    @Shadow protected double x;
    @Shadow protected double y;
    @Shadow protected double z;
    @Shadow protected int age;
    @Unique private long ladsLightBlock = Long.MIN_VALUE;
    @Unique private int ladsLightAge = -1;
    @Unique private Integer ladsLight = 0;

    @Inject(method = "getLightCoords", at = @At("HEAD"), cancellable = true)
    private void ladsLightReuse(float partialTick, CallbackInfoReturnable<Integer> cir) {
        if (!ParticleCore.optimized()) return;
        if (this.age == this.ladsLightAge) { ParticleCore.reused++; cir.setReturnValue(this.ladsLight); return; }
        int since = this.age - this.ladsLightAge;
        if (since >= 0 && since < 4 && BlockPos.asLong(Mth.floor(this.x), Mth.floor(this.y), Mth.floor(this.z)) == this.ladsLightBlock)
            { this.ladsLightAge = this.age; ParticleCore.reused++; cir.setReturnValue(this.ladsLight); }
    }

    @ModifyReturnValue(method = "getLightCoords", at = @At("RETURN"))
    private int ladsLightKeep(int light) {
        if (ParticleCore.optimized()) {
            this.ladsLightBlock = BlockPos.asLong(Mth.floor(this.x), Mth.floor(this.y), Mth.floor(this.z));
            if (this.ladsLight.intValue() != light) this.ladsLight = light;
            this.ladsLightAge = this.age;
        }
        return light;
    }
}
