// Derived from the Optimized Cushions mixin plugin by NikitaCartes (MIT); see META-INF/lads-sources/cushions/LICENSE.
package com.thelads.core.v26_2.embedded.cushions;

import com.thelads.core.v26_2.embedded.EmbeddedMixinPlugin;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.LoggerFactory;

/** Client mixins stand down while OBE is loaded: it bakes cushions itself (upstream rule); the server half always applies. */
public final class CushionsMixinPlugin extends EmbeddedMixinPlugin {
    private boolean obe;
    private boolean sodium;

    @Override protected String originalModId() { return "optimizedcushions"; }

    @Override
    public void onLoad(String mixinPackage) {
        super.onLoad(mixinPackage);
        FabricLoader loader = FabricLoader.getInstance();
        obe = loader.isModLoaded("obe");
        sodium = loader.isModLoaded("sodium") || loader.isModLoaded("embeddium");
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (!super.shouldApplyMixin(targetClassName, mixinClassName)) return false;
        if (mixinClassName.contains(".mixin.server.")) return true;
        if (obe) return false;
        if (sodium && (mixinClassName.endsWith(".RenderSectionMixin") || mixinClassName.endsWith(".SectionCompilerMixin"))) {
            String simple = mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1);
            LoggerFactory.getLogger("TheLadsCore").info("[Lads] skipped inert mixin cushions.{} (sodium/embeddium loaded)", simple);
            return false;
        }
        return true;
    }
}
