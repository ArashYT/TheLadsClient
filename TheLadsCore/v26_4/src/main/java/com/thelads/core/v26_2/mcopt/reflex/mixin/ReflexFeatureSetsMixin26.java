package com.thelads.core.v26_2.mcopt.reflex.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.renderpearl.backend.vulkan.VulkanFeatureSets;
import com.mojang.renderpearl.backend.vulkan.init.FeatureSet;
import com.thelads.core.v26_2.mcopt.reflex.Reflex;
import java.util.Set;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(VulkanFeatureSets.class)
public class ReflexFeatureSetsMixin26 {
    @ModifyReturnValue(method = "optionalFeatureSets", at = @At("RETURN"))
    private static Set<FeatureSet> lads$reflexFeatureSets(Set<FeatureSet> original) {
        return Reflex.addFeatureSets(original);
    }
}
