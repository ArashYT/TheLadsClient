package com.thelads.core.v26_2.mcopt.sodium;

import java.util.List;
import java.util.Set;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

public final class SodiumMixinPlugin implements IMixinConfigPlugin {
    private static final boolean BIOME_FAST = Boolean.parseBoolean(System.getProperty("lads.sodiumBiomeFast", "true"));
    private static final boolean CACHE_SWEEP = Boolean.parseBoolean(System.getProperty("lads.sodiumCacheSweep", "true"));

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.endsWith(".BiomeSliceLazyMixin")) return BIOME_FAST && biomeSliceAsExpected(targetClassName);
        if (mixinClassName.endsWith(".SectionCacheSweepMixin")) return CACHE_SWEEP;
        return true;
    }

    /** The biome hooks only work together: one of them missing after a Sodium update would give wrong tints. */
    private static boolean biomeSliceAsExpected(String targetClassName) {
        ClassNode target;
        try {
            target = MixinService.getService().getBytecodeProvider().getClassNode(targetClassName);
        } catch (Exception e) {
            return false;
        }
        boolean read = false;
        int fills = 0;
        int unpacks = 0;
        for (MethodNode method : target.methods) {
            if (method.name.equals("getBiome") && method.desc.equals("(III)Lnet/minecraft/core/Holder;")) read = true;
            if (!method.name.equals("copySectionBiomeData") || !method.desc.endsWith(";IIILnet/minecraft/core/Holder;)V")) continue;
            for (AbstractInsnNode insn : method.instructions) {
                if (!(insn instanceof MethodInsnNode call)) continue;
                if (call.owner.equals("java/util/Arrays") && call.name.equals("fill")
                    && call.desc.equals("([Ljava/lang/Object;Ljava/lang/Object;)V")) fills++;
                if (call.owner.equals("net/caffeinemc/mods/sodium/client/world/PalettedContainerROExtension")
                    && call.name.equals("sodium$unpack") && call.desc.equals("([Ljava/lang/Object;)V")) unpacks++;
            }
        }
        return read && fills == 1 && unpacks == 1;
    }

    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
    @Override public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
