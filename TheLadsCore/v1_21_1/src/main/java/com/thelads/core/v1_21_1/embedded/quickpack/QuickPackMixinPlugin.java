package com.thelads.core.v1_21_1.embedded.quickpack;

import com.thelads.core.v1_21_1.embedded.EmbeddedMixinPlugin;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.LoggerFactory;

public final class QuickPackMixinPlugin extends EmbeddedMixinPlugin {
    @Override protected String originalModId() { return "quick-pack"; }

    // Resource Pack Optimizer redirects the same two ZipFile.entries() calls: it keeps them, or the game does not boot.
    @Override public void onLoad(String mixinPackage) {
        if (FabricLoader.getInstance().isModLoaded("resource_pack_optimizer")) {
            LoggerFactory.getLogger("Lads").info("[Lads] skipped quick pack: Resource Pack Optimizer present");
        } else super.onLoad(mixinPackage);
    }
}
