// Derived from the Optimized Cushions mixin plugin by NikitaCartes (MIT); see META-INF/lads-sources/cushions/LICENSE.
package com.thelads.core.v1_21_11.embedded.cushions;

import com.thelads.core.v1_21_11.embedded.EmbeddedMixinPlugin;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.LoggerFactory;

/** Only while Cushion-Backport (whose entities this optimizes) is loaded. */
public final class CushionsMixinPlugin extends EmbeddedMixinPlugin {
    private boolean sodium;

    @Override protected String originalModId() { return "optimizedcushionsbackport"; }

    @Override
    public void onLoad(String mixinPackage) {
        super.onLoad(mixinPackage);
        FabricLoader loader = FabricLoader.getInstance();
        sodium = loader.isModLoaded("sodium") || loader.isModLoaded("embeddium");
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (!super.shouldApplyMixin(targetClassName, mixinClassName)) return false;
        if (!FabricLoader.getInstance().isModLoaded("cushionbackport")) return false;
        if (sodium && (mixinClassName.endsWith(".RenderSectionMixin") || mixinClassName.endsWith(".SectionCompilerMixin"))) {
            String simple = mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1);
            LoggerFactory.getLogger("TheLadsCore").info("[Lads] skipped inert mixin cushions.{} (sodium/embeddium loaded)", simple);
            return false;
        }
        return true;
    }
}
