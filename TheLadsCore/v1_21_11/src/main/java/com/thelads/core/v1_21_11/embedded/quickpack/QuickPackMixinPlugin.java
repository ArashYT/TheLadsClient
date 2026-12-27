package com.thelads.core.v1_21_11.embedded.quickpack;

import com.thelads.core.v1_21_11.embedded.EmbeddedMixinPlugin;

public final class QuickPackMixinPlugin extends EmbeddedMixinPlugin {
    @Override
    protected String originalModId() {
        return "quick-pack";
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        // Resource Pack Optimizer redirects the same two ZipFile.entries() calls.
        if ("false".equalsIgnoreCase(System.getProperty("lads.quickpack"))
                || net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("resource_pack_optimizer")) {
            return false;
        }
        return super.shouldApplyMixin(targetClassName, mixinClassName);
    }
}
