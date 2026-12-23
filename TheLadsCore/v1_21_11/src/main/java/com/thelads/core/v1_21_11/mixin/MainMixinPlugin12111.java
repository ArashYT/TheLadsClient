package com.thelads.core.v1_21_11.mixin;

import java.util.List;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Skips mixins in theladscore.v1_21_11.mixins.json that are provably inert on 1.21.11 when replacement mods (Sodium/C2ME) are loaded,
 * while still applying them normally when running without Sodium/C2ME.
 */
public final class MainMixinPlugin12111 implements IMixinConfigPlugin {
    private static final Logger LOGGER = LoggerFactory.getLogger("TheLadsCore");
    private boolean c2me;
    private boolean sodium;

    @Override
    public void onLoad(String mixinPackage) {
        FabricLoader loader = FabricLoader.getInstance();
        c2me = loader.isModLoaded("c2me");
        sodium = loader.isModLoaded("sodium") || loader.isModLoaded("embeddium");
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        String simple = mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1);
        if ("PlayerChunkSenderMixin12111".equals(simple) && c2me) {
            LOGGER.info("[Lads] skipped inert mixin {} (c2me loaded)", simple);
            return false;
        }
        if (("SectionDispatcherMixin12111".equals(simple) || "SectionQueueMixin12111".equals(simple)) && (c2me || sodium)) {
            LOGGER.info("[Lads] skipped inert mixin {} ({} loaded)", simple, sodium ? "sodium/embeddium" : "c2me");
            return false;
        }
        return true;
    }

    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
    @Override public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
