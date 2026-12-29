package com.thelads.core.v26_2.mcopt.frame;

import com.thelads.core.v26_2.feature.ParticleCoreMixinPlugin;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Allocation-free variants of our per-frame particle and entity hooks. A gated-off handler would still be applied and still box
 * its arguments, so the switches pick which class is applied: the NoBox one here, or the original (skipped by its own plugin).
 */
public final class FrameMixinPlugin implements IMixinConfigPlugin {
    public static final boolean PARTICLE_NO_BOX = Boolean.parseBoolean(System.getProperty("lads.particleNoBox", "true"));
    public static final boolean ENTITY_CULL_FAST = Boolean.parseBoolean(System.getProperty("lads.entityCullFast", "true"));

    private final ParticleCoreMixinPlugin particles = new ParticleCoreMixinPlugin();

    @Override public void onLoad(String mixinPackage) { particles.onLoad(mixinPackage); }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.endsWith(".EntityCullNoBoxMixin")) return ENTITY_CULL_FAST;
        // The particle hooks keep Particle Core's own conditions (stand down next to the real mod).
        if (mixinClassName.endsWith("NoBoxMixin")) return PARTICLE_NO_BOX && particles.shouldApplyMixin(targetClassName, mixinClassName);
        return true;
    }

    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
    @Override public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
