package com.thelads.core.v26_2.mcopt.gen;

import java.util.List;
import java.util.Set;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** World generation switches. A switched-off piece is not applied at all, so the vanilla code runs untouched. */
public final class GenMixinPlugin implements IMixinConfigPlugin {
    /**
     * Opt-in: terrain stays bit-identical and about 3.5 % more chunks come out of a long flight, but on a 6-core laptop the
     * frame rate during that flight measured 8 to 10 % lower (docs/research/mcopt-2026-12-28/RESULTS.md).
     */
    public static final boolean RULE_FOLD = Boolean.parseBoolean(System.getProperty("lads.gen.ruleFold", "false"));
    public static final boolean BIOME_ZOOM = Boolean.parseBoolean(System.getProperty("lads.gen.biomeZoom", "true"));
    /** Output file of the identity checker, or null (the normal case). */
    public static final String HASH_FILE = System.getProperty("lads.genHash");

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        String name = mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1);
        if (name.startsWith("GenHash")) return HASH_FILE != null && !HASH_FILE.isBlank();
        if (name.startsWith("RuleFold")) return RULE_FOLD;
        if (name.startsWith("BiomeZoom")) return BIOME_ZOOM;
        return true;
    }

    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
    @Override public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
